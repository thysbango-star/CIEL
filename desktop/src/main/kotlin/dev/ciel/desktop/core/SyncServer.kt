package dev.ciel.desktop.core

import com.sun.net.httpserver.HttpServer
import dev.ciel.memory.MemorySync
import dev.ciel.memory.SyncCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.NetworkInterface

/**
 * Receives a sync from Ciel on the phone over the home network. It listens only while the user
 * has turned it on, closes after 10 minutes, and closes for good after 5 wrong pairing codes.
 * Everything that crosses the network is encrypted with the pairing code (see [SyncCrypto]).
 */
class SyncServer(private val sync: MemorySync, private val scope: CoroutineScope) {
    data class State(val running: Boolean = false, val code: String? = null, val addresses: List<String> = emptyList(),
                     val message: String? = null, val until: Long? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var server: HttpServer? = null
    private var timer: Job? = null
    @Volatile private var failures = 0

    @Synchronized fun start() {
        stop(null)
        val code = SyncCrypto.newPairingCode()
        failures = 0
        val s = try { HttpServer.create(InetSocketAddress(MemorySync.PORT), 0) } catch (e: Exception) {
            _state.value = State(message = "Couldn't open port ${MemorySync.PORT}: ${e.message}"); return
        }
        s.createContext(MemorySync.PATH) { ex ->
            try {
                val remote = ex.remoteAddress.address.hostAddress
                if (ex.requestMethod != "POST" || !MemorySync.isPrivate(remote)) { ex.sendResponseHeaders(404, -1); return@createContext }
                val body = ex.requestBody.readBytes().decodeToString().take(8_000_000)
                val reply = runBlocking { sync.answer(code, body) }
                if (reply == null) {
                    failures++
                    ex.sendResponseHeaders(403, -1)
                    if (failures >= 5) scope.launch { stop("Stopped after 5 wrong pairing codes. Start again for a new code.") }
                    return@createContext
                }
                val bytes = reply.toByteArray()
                ex.responseHeaders.add("Content-Type", "text/plain")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
                _state.value = _state.value.copy(message = "Synced with $remote at ${java.time.LocalTime.now().withNano(0)}.")
            } catch (e: Exception) {
                runCatching { ex.sendResponseHeaders(500, -1) }
            } finally { ex.close() }
        }
        s.start()
        server = s
        val until = System.currentTimeMillis() + 10 * 60_000L
        _state.value = State(true, code, localAddresses(), "Waiting for your phone…", until)
        timer = scope.launch { delay(10 * 60_000L); stop("Closed after 10 minutes.") }
    }

    @Synchronized fun stop(message: String? = null) {
        server?.stop(0); server = null
        timer?.cancel(); timer = null
        _state.value = State(message = message)
    }

    companion object {
        /** This PC's addresses on the home network (what the phone should type). */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.toList() }.filterIsInstance<java.net.Inet4Address>()
                .map { it.hostAddress }.filter { MemorySync.isPrivate(it) }.distinct()
        }.getOrDefault(emptyList())
    }
}

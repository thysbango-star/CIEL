package dev.ciel.memory

import dev.ciel.core.http.HttpRequest
import dev.ciel.core.http.HttpTransport
import dev.ciel.core.json.Json
import dev.ciel.core.json.json
import kotlinx.coroutines.flow.first
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for phone ⇄ PC sync: AES-256-GCM with a key derived from the
 * pairing code (PBKDF2-SHA256, 120 000 rounds, random salt per message). Anyone on the network
 * without the code sees only random bytes; a wrong code fails to decrypt.
 */
object SyncCrypto {
    private val random = SecureRandom()

    private fun key(code: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(code.trim().toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypt(code: String, plain: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(salt + iv + ct)
    }

    /** Returns null when the code is wrong or the message was tampered with. */
    fun decrypt(code: String, envelope: String): String? = try {
        val all = Base64.getDecoder().decode(envelope.trim())
        if (all.size < 16 + 12 + 16) null else {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(code, all.copyOfRange(0, 16)), GCMParameterSpec(128, all.copyOfRange(16, 28)))
            String(c.doFinal(all.copyOfRange(28, all.size)), Charsets.UTF_8)
        }
    } catch (_: AEADBadTagException) { null } catch (_: IllegalArgumentException) { null } catch (_: java.security.GeneralSecurityException) { null }

    fun newPairingCode(): String = (100_000 + random.nextInt(900_000)).toString()
}

/**
 * Two-way memory sync between Ciel on the phone and on the PC. Only memories travel — never API
 * keys, passwords or settings. Both sides import through [MemoryManager.remember], so the
 * sensitive-data rules, the sensitive-topics setting and de-duplication apply on arrival.
 */
class MemorySync(private val memory: MemoryManager) {
    /** [sent] = memories new to the PC, [received] = memories new to this device. */
    data class Report(val sent: Int, val received: Int, val skipped: Int, val notes: List<String>)

    private suspend fun export(): Pair<String, Int> {
        val items = memory.observe().first().filter { it.category != MemoryCategory.TASK && it.category != MemoryCategory.CONVERSATION }
        return MemoryBackup.export(items) to items.size
    }

    /** Server side (PC): answers one sync request. Returns null when the code is wrong. */
    suspend fun answer(code: String, requestBody: String): String? {
        val plain = SyncCrypto.decrypt(code, requestBody) ?: return null
        val req = Json.parseOrNull(plain) ?: return null
        if (req["format"]?.string != FORMAT) return null
        val before = memory.observe().first().size
        val incoming = req["memories"]?.string?.let { MemoryBackup.import(it, memory) }
        val added = memory.observe().first().size - before
        val (mine, count) = export()
        return SyncCrypto.encrypt(code, json {
            "format" to FORMAT; "device" to "pc"; "memories" to mine; "count" to count
            "imported" to (incoming?.imported ?: 0); "new" to added.coerceAtLeast(0); "skipped" to (incoming?.skipped ?: 0)
        }.toString())
    }

    /** Client side (phone): sends its memories, imports the PC's. */
    suspend fun syncWith(http: HttpTransport, address: String, code: String): Report {
        val url = normalise(address)
        val (mine, count) = export()
        val body = SyncCrypto.encrypt(code, json { "format" to FORMAT; "device" to "phone"; "memories" to mine; "count" to count }.toString())
        val res = http.execute(HttpRequest(url, headers = mapOf("Content-Type" to "text/plain"), body = body, timeoutMillis = 30_000))
        if (res.code == 403) throw IllegalStateException("The PC refused the pairing code. Check the 6 digits shown on the PC.")
        if (!res.isSuccess) throw IllegalStateException("The PC answered ${res.code}. Is \"Sync with phone\" open on the PC?")
        val plain = SyncCrypto.decrypt(code, res.body) ?: throw IllegalStateException("Couldn't read the PC's reply (wrong code?).")
        val reply = Json.parseOrNull(plain) ?: throw IllegalStateException("The PC's reply was damaged.")
        val before = memory.observe().first().size
        val got = reply["memories"]?.string?.let { MemoryBackup.import(it, memory) } ?: MemoryBackup.ImportResult(0, 0, emptyList())
        val added = memory.observe().first().size - before
        return Report(sent = reply["new"]?.int ?: reply["imported"]?.int ?: 0, received = added.coerceAtLeast(0), skipped = got.skipped + (reply["skipped"]?.int ?: 0), notes = got.reasons)
    }

    companion object {
        const val FORMAT = "ciel-sync-v1"
        const val PORT = 8765
        const val PATH = "/ciel-sync"

        /** "192.168.1.20" → "http://192.168.1.20:8765/ciel-sync". Only private network addresses are allowed. */
        fun normalise(address: String): String {
            var a = address.trim().removePrefix("http://").removePrefix("https://").substringBefore('/')
            if (!a.contains(':')) a = "$a:$PORT"
            val host = a.substringBefore(':')
            require(isPrivate(host)) { "Enter the PC's address on your home network, like 192.168.1.20." }
            return "http://$a$PATH"
        }

        fun isPrivate(host: String): Boolean {
            val p = host.split('.').mapNotNull { it.toIntOrNull() }
            if (p.size != 4 || p.any { it !in 0..255 }) return host.endsWith(".local")
            return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) || p[0] == 127
        }
    }
}

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.ciel.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ciel.app.CielApplication
import dev.ciel.app.security.KeyVault
import dev.ciel.app.ui.components.CielPanel
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.comms.BoardItem
import dev.ciel.comms.RequestKind
import dev.ciel.comms.RequestStatus
import kotlinx.coroutines.launch

/** Things people asked of you when they @mentioned you on Discord. */
@Composable
fun DiscordBoardScreen() {
    val graph = CielApplication.graph
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val items by graph.discordBoard.items.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(RequestStatus.OPEN) }
    var replying by remember { mutableStateOf<BoardItem?>(null) }
    var names by remember(s.discordMentions.names) { mutableStateOf(s.discordMentions.names.joinToString(", ")) }
    val access = graph.capabilities.notificationAccess()
    val shown = items.filter { it.status == filter }

    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Discord requests", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
            Text("When someone @mentions you on Discord, Ciel puts it here. She reads only Discord's notifications on this phone — no Discord login, nothing leaves the phone.", color = CielColors.Muted)
        }
        if (!access) item {
            CielPanel(title = "Allow notification access", accent = CielColors.Amber) {
                Text("Ciel needs notification access to see Discord mentions. Discord's own notifications must be on for the servers you care about.", color = CielColors.Text)
                Button(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open settings") }
            }
        }
        item {
            CielPanel(title = "Your Discord names") {
                OutlinedTextField(names, { names = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Username and display names, comma separated") }, placeholder = { Text("e.g. thysbango, Simon") })
                TextButton(onClick = {
                    val list = names.split(',').map { it.trim().removePrefix("@") }.filter { it.isNotBlank() }.distinct()
                    scope.launch { graph.settings.update { it.copy(discordMentions = it.discordMentions.copy(names = list)) } }
                }) { Text("Save names") }
                Toggle("Direct messages count as requests", s.discordMentions.includeDirectMessages) { v -> scope.launch { graph.settings.update { it.copy(discordMentions = it.discordMentions.copy(includeDirectMessages = v)) } } }
                Toggle("Include @everyone and @here", s.discordMentions.includeEveryone) { v -> scope.launch { graph.settings.update { it.copy(discordMentions = it.discordMentions.copy(includeEveryone = v)) } } }
                Toggle("Notify me straight away", s.discordNotify) { v -> scope.launch { graph.settings.update { it.copy(discordNotify = v) } } }
                if (s.discordMentions.names.isEmpty()) Text("Add your names so Ciel knows which @mentions are you.", color = CielColors.Amber)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RequestStatus.values().forEach { st ->
                    FilterChip(selected = filter == st, onClick = { filter = st }, label = { Text("${st.name.lowercase().replaceFirstChar { it.uppercase() }} (${items.count { it.status == st }})") })
                }
                if (items.any { it.status != RequestStatus.OPEN }) TextButton(onClick = { graph.discordBoard.clearFinished() }) { Text("Clear finished") }
            }
        }
        if (shown.isEmpty()) item { Text(if (filter == RequestStatus.OPEN) "Nothing waiting. Ask \"Ciel, what do people want from me on Discord?\" any time." else "Nothing here.", color = CielColors.Muted) }
        items(shown, key = { it.id }) { r -> RequestCard(r, onReply = { replying = r }) }
    }

    replying?.let { r ->
        var text by remember { mutableStateOf("") }
        var note by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { replying = null }, title = { Text("Reply to ${r.from}") },
            text = {
                Column {
                    Text(r.message, color = CielColors.Muted)
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Your reply") })
                    note?.let { Text(it, color = CielColors.Amber) }
                }
            },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = {
                scope.launch {
                    val key = r.conversationKey
                    val ok = key != null && dev.ciel.app.platform.DiscordWatcher.reply(key, text)
                    if (ok) { graph.discordBoard.setStatus(r.id, RequestStatus.DONE, "Replied: ${text.take(80)}"); replying = null }
                    else note = "The Discord notification is gone, so Ciel can't reply from here. Open Discord to answer."
                }
            }) { Text("Send") } },
            dismissButton = { TextButton(onClick = { replying = null }) { Text("Cancel") } })
    }
}

@Composable
private fun RequestCard(r: BoardItem, onReply: () -> Unit) {
    val graph = CielApplication.graph
    val context = LocalContext.current
    val ago = remember(r.receivedAt) {
        val m = (System.currentTimeMillis() - r.receivedAt) / 60_000L
        when { m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
    }
    CielPanel(title = "${r.from} · ${r.where}", accent = if (r.kind == RequestKind.REQUEST && r.status == RequestStatus.OPEN) CielColors.Cyan else CielColors.PanelBorder) {
        Text("${r.kind.label} · $ago", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(r.message, color = CielColors.Text)
        r.note?.let { Text(it, color = CielColors.Muted, style = MaterialTheme.typography.labelSmall) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (r.status == RequestStatus.OPEN) {
                TextButton(onClick = { graph.discordBoard.setStatus(r.id, RequestStatus.DONE) }) { Text("Done", color = CielColors.Green) }
                if (r.conversationKey != null) TextButton(onClick = onReply) { Text("Reply") }
                TextButton(onClick = { graph.discordBoard.setStatus(r.id, RequestStatus.DISMISSED) }) { Text("Dismiss", color = CielColors.Muted) }
            } else TextButton(onClick = { graph.discordBoard.setStatus(r.id, RequestStatus.OPEN) }) { Text("Reopen") }
            TextButton(onClick = { runCatching { context.packageManager.getLaunchIntentForPackage("com.discord")?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }) { Text("Open Discord") }
        }
    }
}

/** Spotify and YouTube keys (the user's own developer keys; stored encrypted on the phone). */
@Composable
fun MusicVideoPanel() {
    val graph = CielApplication.graph
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var spotifyId by remember { mutableStateOf("") }
    var spotifySecret by remember { mutableStateOf("") }
    var yt by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val hasSpotify = remember(refresh) { graph.vault.has(KeyVault.SPOTIFY_ID) && graph.vault.has(KeyVault.SPOTIFY_SECRET) }
    val hasYt = remember(refresh) { graph.vault.has(KeyVault.YOUTUBE_KEY) }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    CielPanel(title = "Music & videos") {
        Text("Without keys Ciel opens Spotify or YouTube searches for you. With your own free developer keys she finds the exact songs and videos herself.", color = CielColors.Muted)
        Text("Spotify " + if (hasSpotify) "— connected" else "", color = CielColors.Text, style = MaterialTheme.typography.titleSmall)
        Text("1. Create an app at developer.spotify.com (any name; redirect URI http://127.0.0.1). 2. Copy its Client ID and Client secret here.", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
        TextButton(onClick = { open("https://developer.spotify.com/dashboard") }) { Text("Open Spotify developer dashboard ↗") }
        OutlinedTextField(spotifyId, { spotifyId = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (hasSpotify) "Client ID (saved — paste to replace)" else "Client ID") })
        OutlinedTextField(spotifySecret, { spotifySecret = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("Client secret") })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = spotifyId.isNotBlank() && spotifySecret.isNotBlank(), onClick = {
                graph.vault.put(KeyVault.SPOTIFY_ID, spotifyId); graph.vault.put(KeyVault.SPOTIFY_SECRET, spotifySecret)
                spotifyId = ""; spotifySecret = ""; refresh++
                scope.launch { status = try { "Spotify works: found \"" + (graph.spotify.tracks("Daft Punk", 1).firstOrNull()?.name ?: "?") + "\"." } catch (e: Exception) { e.message } }
            }) { Text("Save & test") }
            if (hasSpotify) TextButton(onClick = { graph.vault.delete(KeyVault.SPOTIFY_ID); graph.vault.delete(KeyVault.SPOTIFY_SECRET); refresh++ }) { Text("Remove", color = CielColors.Danger) }
        }
        Text("YouTube " + if (hasYt) "— connected" else "", color = CielColors.Text, style = MaterialTheme.typography.titleSmall)
        Text("Google Cloud console → enable \"YouTube Data API v3\" → Credentials → Create API key.", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
        TextButton(onClick = { open("https://console.cloud.google.com/apis/library/youtube.googleapis.com") }) { Text("Open YouTube Data API ↗") }
        OutlinedTextField(yt, { yt = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text(if (hasYt) "API key (saved — paste to replace)" else "YouTube API key") })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = yt.isNotBlank(), onClick = {
                graph.vault.put(KeyVault.YOUTUBE_KEY, yt); yt = ""; refresh++
                scope.launch { status = try { "YouTube works: found \"" + (graph.youtube.search("lofi", 1).firstOrNull()?.title ?: "?") + "\"." } catch (e: Exception) { e.message } }
            }) { Text("Save & test") }
            if (hasYt) TextButton(onClick = { graph.vault.delete(KeyVault.YOUTUBE_KEY); refresh++ }) { Text("Remove", color = CielColors.Danger) }
        }
        status?.let { Text(it, color = CielColors.Text) }
        OutlinedButton(onClick = { scope.launch { graph.mediaLauncher.control(dev.ciel.skills.builtin.MediaAction.PLAY_PAUSE) } }) { Text("Test play/pause") }
        Text("Keys are encrypted on this phone and sent only to Spotify or Google.", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

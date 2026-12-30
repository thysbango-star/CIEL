package dev.ciel.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Face
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import dev.ciel.app.CielApplication
import dev.ciel.app.data.ConversationSummary
import dev.ciel.app.ui.components.CielPanel
import dev.ciel.app.ui.components.HeyCielCard
import dev.ciel.app.ui.go
import dev.ciel.app.ui.theme.CielColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Conversations: previous chats, open one, start a new one, delete. */
@Composable
fun ChatsScreen(onOpened: () -> Unit) {
    val graph = CielApplication.graph
    val conv = graph.conversation
    val scope = rememberCoroutineScope()
    val list by conv.conversations.collectAsStateWithLifecycle(emptyList<ConversationSummary>())
    val current by conv.currentConversation.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Conversations", style = MaterialTheme.typography.titleLarge, color = CielColors.Text, modifier = Modifier.weight(1f))
                Button(onClick = { conv.newConversation(); onOpened() }) { Text("New") }
            }
        }
        if (list.isEmpty()) item { Text("No conversations yet. Say \"Hey Ciel\" or type on the home screen.", color = CielColors.Muted) }
        items(list, key = { it.conversationId }) { c ->
            CielPanel(accent = if (c.conversationId == current) CielColors.Cyan else CielColors.PanelBorder) {
                Column(Modifier.fillMaxWidth().clickable { conv.open(c.conversationId); onOpened() }) {
                    Text(c.title?.take(80) ?: "Conversation", color = CielColors.Text, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    Text("${c.count} messages · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(c.lastAt))}",
                        color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { scope.launch { conv.delete(c.conversationId) } }) { Text("Delete", color = CielColors.Danger) }
            }
        }
    }
}

@Composable
private fun HubRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            androidx.compose.foundation.layout.Box(Modifier.size(38.dp).background(CielColors.Cyan.copy(alpha = 0.13f), androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center) { Icon(icon, null, tint = CielColors.Cyan, modifier = Modifier.size(20.dp)) }
            androidx.compose.foundation.layout.Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = CielColors.Text, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = CielColors.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = CielColors.Muted)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = CielColors.Muted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp, top = 8.dp))
}

/** Settings, grouped: Ciel herself, look & feel, voice, connections, privacy & system. */
@Composable
fun SettingsHub(nav: NavHostController) {
    val s by CielApplication.graph.settings.flow.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, color = CielColors.Text)
        SectionLabel("Ciel")
        CielPanel {
            HubRow("Personality & replies", "Calls you ${s.engine.persona.formOfAddress} · ${s.engine.persona.replyLength.label.lowercase()} replies · ${s.engine.persona.language}", Icons.Filled.Face) { nav.go("preferences") }
            HubRow("Voice & Hey Ciel", if (s.wakeWordEnabled) "Hey Ciel is on · voice and speed" else "Turn on \"Hey Ciel\" · voice and speed", Icons.Filled.RecordVoiceOver) { nav.go("voice") }
        }
        SectionLabel("Look & feel")
        CielPanel {
            HubRow("Theme gallery", "${s.appearance.theme.title} · 20 themes", Icons.Filled.Palette) { nav.go("themes") }
            HubRow("Appearance", "${s.appearance.design.title} layout · colours and effects", Icons.Filled.Tune) { nav.go("appearance") }
            HubRow("Motion & performance", "${s.appearance.prefs.preset.label} · reduced motion, high contrast", Icons.Filled.Speed) { nav.go("themesettings") }
        }
        SectionLabel("Connections")
        CielPanel {
            HubRow("AI connection", if (s.providers.isEmpty()) "Not connected yet" else "${s.providers.map { it.id.substringBefore(':') }.distinct().size} provider(s) connected", Icons.Filled.Cloud) { nav.go("connect") }
            HubRow("Internet & research", "Web search, page reading, search keys", Icons.Filled.Language) { nav.go("preferences") }
        }
        SectionLabel("Privacy & system")
        CielPanel {
            HubRow("Permissions", "Microphone, notifications, floating window, screen control", Icons.Filled.Shield) { nav.go("permissions") }
            HubRow("Privacy & data", "History, keys, messaging, automation", Icons.Filled.Lock) { nav.go("preferences") }
            HubRow("System status", "Provider, model, network, voice, tasks", Icons.Filled.MonitorHeart) { nav.go("status") }
            HubRow("Developer", if (s.developerMode) "On — advanced provider settings" else "Off", Icons.Filled.Code) { nav.go("developer") }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(80.dp))
    }
}

/** Explore: everything Ciel can do, in one tidy place. */
@Composable
fun ExploreScreen(nav: NavHostController) {
    val graph = CielApplication.graph
    val context = androidx.compose.ui.platform.LocalContext.current
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    val open = graph.discordBoard.open().size
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Explore", style = MaterialTheme.typography.headlineSmall, color = CielColors.Text)
        Text("Everything Ciel can do for you.", style = MaterialTheme.typography.bodyMedium, color = CielColors.Muted)
        SectionLabel("Every day")
        TileRow(
            Tile(Icons.Filled.WbSunny, "Briefing", if (s.briefing.enabled) "Daily at %02d:%02d".format(s.briefing.hour, s.briefing.minute) else "Off") { nav.go("briefing") },
            Tile(Icons.Filled.Forum, "Discord", if (open == 0) "No open requests" else "$open open") { nav.go("discord") },
        )
        TileRow(
            Tile(Icons.Filled.MusicNote, "Music & video", "Spotify and YouTube") { nav.go("connect") },
            Tile(Icons.Filled.Psychology, "Memory", "What Ciel knows") { nav.go("memory") },
        )
        SectionLabel("Do more")
        TileRow(
            Tile(Icons.Filled.Apps, "Skills", "Research, apps, messages") { nav.go("skills") },
            Tile(Icons.Filled.SportsEsports, "Games", "Profiles and auto-play") { nav.go("games") },
        )
        TileRow(
            Tile(Icons.Filled.Link, "Connections", "AI, apps and keys") { nav.go("connect") },
            Tile(Icons.Filled.PictureInPicture, "Floating Ciel", if (s.floatingEnabled) "On" else "Off") { dev.ciel.app.ui.toggleFloating(context) },
        )
        SectionLabel("Make it yours")
        TileRow(
            Tile(Icons.Filled.Palette, "Themes", s.appearance.theme.title) { nav.go("themes") },
            Tile(Icons.Filled.Dashboard, "Layouts", s.appearance.design.title) { nav.go("designs") },
        )
        androidx.compose.foundation.layout.Spacer(Modifier.height(80.dp))
    }
}

private class Tile(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val sub: String, val onClick: () -> Unit)

@Composable
private fun TileRow(a: Tile, b: Tile) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(a, b).forEach { t ->
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
            Column(Modifier.weight(1f).heightIn(min = 108.dp).background(dev.ciel.app.ui.components.modernCard(), shape)
                .clickable(onClick = t.onClick).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.size(36.dp).background(CielColors.Cyan.copy(alpha = 0.13f), androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) { Icon(t.icon, null, tint = CielColors.Cyan, modifier = Modifier.size(20.dp)) }
                androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                Text(t.title, style = MaterialTheme.typography.titleSmall, color = CielColors.Text)
                Text(t.sub, style = MaterialTheme.typography.bodySmall, color = CielColors.Muted, maxLines = 1)
            }
        }
    }
}

/** Developer: toggle and the full provider editor (URLs, headers, models). */
@Composable
fun DeveloperScreen(nav: NavHostController) {
    val graph = CielApplication.graph
    val scope = rememberCoroutineScope()
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CielPanel(title = "Developer") {
            Toggle("Developer mode", s.developerMode) { v -> scope.launch { graph.settings.update { it.copy(developerMode = v) } } }
            Text("Shows base URLs, headers, model ids, tiers and limits. Normal use never needs this.", color = CielColors.Muted)
            if (s.developerMode) TextButton(onClick = { nav.go("providers") }) { Text("Advanced provider editor") }
            TextButton(onClick = { scope.launch { graph.settings.update { it.copy(onboardingDone = false) } } }) { Text("Run first-time setup again") }
        }
    }
}

/** First run: choose a design → connect AI → enable Hey Ciel. Every step can be skipped. */
@Composable
fun OnboardingScreen() {
    val graph = CielApplication.graph
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    val finish = { scope.launch { graph.settings.update { it.copy(onboardingDone = true) } }; Unit }
    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(listOf("1 · Design", "2 · Connect", "3 · Hey Ciel")[step], color = CielColors.Cyan, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (step < 2) step++ else finish() }) { Text(if (step < 2) "Skip" else "Finish") }
        }
        LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        Box(Modifier.weight(1f)) {
            when (step) {
                0 -> DesignPickerScreen(onChosen = { step = 1 })
                1 -> Column {
                    Box(Modifier.weight(1f)) { ConnectionsScreen(onDeveloper = {}) }
                    Button(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth().padding(12.dp)) { Text("Next") }
                }
                else -> Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                    Text("Talk to Ciel", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
                    Spacer(Modifier.height(8.dp))
                    HeyCielCard()
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = finish, modifier = Modifier.fillMaxWidth()) { Text("Start using Ciel") }
                }
            }
        }
    }
}

/** Voice settings entry: Hey Ciel first, then the rest of the voice preferences. */
@Composable
fun VoiceScreen(nav: NavHostController) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HeyCielCard()
        CielPanel(title = "Voice") {
            Text("Choose Ciel's voice, speaking speed and continuous conversation in Voice & preferences.", color = CielColors.Muted)
            TextButton(onClick = { nav.go("preferences") }) { Text("Voice & preferences") }
            TextButton(onClick = { nav.go("permissions") }) { Text("Microphone permission") }
        }
    }
}

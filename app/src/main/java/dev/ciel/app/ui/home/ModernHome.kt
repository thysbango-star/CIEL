package dev.ciel.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ciel.app.CielApplication
import dev.ciel.app.data.MessageEntity
import dev.ciel.app.ui.components.CielVisual
import dev.ciel.app.ui.components.imeVisible
import dev.ciel.app.ui.components.modernCard
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.engine.CielState
import java.time.LocalTime

/**
 * Modern home: a calm welcome (orb, greeting, four suggestions) that gives way to the
 * conversation as soon as there is one. One ask bar at the bottom; status lives in a small chip.
 */
@Composable
fun ModernHome(m: HomeModel, actions: HomeActions, modifier: Modifier = Modifier) {
    val settings by CielApplication.graph.settings.flow.collectAsStateWithLifecycle()
    val address = settings.engine.persona.formOfAddress.ifBlank { null }
    val keyboard = imeVisible()
    val talking = m.messages.isNotEmpty() || m.streaming.isNotEmpty()
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        TopBar(m, actions, compactOrb = talking || keyboard)
        AnimatedContent(talking, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }, label = "home") { chat ->
            if (chat) Column(Modifier.fillMaxSize()) {
                if (!keyboard) Notices(m, actions, max = 1)
                MessageList(m, Modifier.weight(1f).fillMaxWidth())
            } else Welcome(m, actions, address, keyboard)
        }
        if (m.activeTasks.isNotEmpty()) StopChip(m, actions)
        m.partial?.let { Text("“$it”", color = CielColors.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp)) }
        InputBar(actions, Modifier.padding(bottom = 8.dp), placeholder = "Ask anything…")
    }
}

@Composable
private fun TopBar(m: HomeModel, actions: HomeActions, compactOrb: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // While chatting the orb lives up here so Ciel's state is always visible.
        AnimatedVisibility(compactOrb) {
            Box(Modifier.padding(end = 8.dp)) {
                CielVisual(m.state, m.level, Modifier.size(34.dp).clickable(onClick = actions.onTapVisual)
                    .semantics { contentDescription = "Ciel, ${stateText(m.state)}. Tap to speak." }, offline = !m.online)
            }
        }
        Text("Ciel", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
        Spacer(Modifier.weight(1f))
        StatusChip(m, actions)
        if (m.messages.isNotEmpty()) IconButton(onClick = { CielApplication.graph.conversation.newConversation() }) {
            Icon(Icons.Filled.Add, "New chat", tint = CielColors.Text)
        }
        IconButton(onClick = { actions.onOpen("settings") }) { Icon(Icons.Filled.MoreHoriz, "Settings", tint = CielColors.Text) }
    }
}

@Composable
private fun StatusChip(m: HomeModel, actions: HomeActions) {
    val (dot, text) = when {
        !m.connected -> CielColors.Amber to "Connect AI"
        !m.online -> CielColors.Amber to "Offline"
        m.state != CielState.IDLE -> CielColors.forState(m.state) to stateText(m.state)
        else -> CielColors.Green to (m.providerLine ?: "Ready")
    }
    Row(Modifier.background(modernCard(), CircleShape).clickable { if (!m.connected) actions.onConnect() else actions.onOpen("connect") }
        .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        AnimatedContent(text, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) }, label = "chip") { t ->
            Text(t, style = MaterialTheme.typography.labelMedium, color = CielColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 7.dp).widthIn(max = 130.dp))
        }
    }
}

private fun greeting(address: String?): String {
    val h = LocalTime.now().hour
    val part = when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello" }
    return if (address != null) "$part, $address" else part
}

@Composable
private fun Welcome(m: HomeModel, actions: HomeActions, address: String?, keyboard: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxHeight = maxHeight
        val orb by animateDpAsState(if (keyboard) 72.dp else minOf(150.dp, boxHeight * 0.26f), tween(300), label = "orb")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(if (keyboard) 8.dp else maxOf(12.dp, boxHeight * 0.06f)))
            CielVisual(m.state, m.level, Modifier.size(orb).clickable(onClick = actions.onTapVisual)
                .semantics { contentDescription = "Ciel, ${stateText(m.state)}. Tap to speak." },
                offline = !m.online, progress = m.activeTasks.firstOrNull()?.progress)
            Spacer(Modifier.height(18.dp))
            Text(greeting(address), style = MaterialTheme.typography.headlineMedium, color = CielColors.Text, textAlign = TextAlign.Center)
            AnimatedContent(if (m.state == CielState.IDLE) "How can I help today?" else stateText(m.state) + "…",
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }, label = "sub") { t ->
                Text(t, style = MaterialTheme.typography.bodyLarge, color = CielColors.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
            if (!keyboard) {
                Spacer(Modifier.height(28.dp))
                Notices(m, actions, max = 1)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Suggestion(Icons.Filled.WbSunny, "Today's briefing", "Plans, reminders, events", Modifier.weight(1f)) { actions.onOpen("briefing") }
                    Suggestion(Icons.Filled.MusicNote, "Play music", "Ciel picks songs for you", Modifier.weight(1f)) {
                        actions.onSend("Pick some songs for me that suit right now and play one.", null, dev.ciel.engine.ReasoningMode.CONVERSE)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Suggestion(Icons.Filled.SmartDisplay, "Find videos", "In a genre you like", Modifier.weight(1f)) {
                        actions.onSend("Find me a few good videos I might enjoy and list them.", null, dev.ciel.engine.ReasoningMode.CONVERSE)
                    }
                    Suggestion(Icons.Filled.Forum, "Discord requests", "What people asked you", Modifier.weight(1f)) { actions.onOpen("discord") }
                }
                Spacer(Modifier.height(14.dp))
                QuickSkillRow(actions, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Suggestion(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.heightIn(min = 104.dp).background(modernCard(), shape).border(0.5.dp, CielColors.PanelBorder.copy(alpha = 0.4f), shape)
        .clickable(onClick = onClick).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(34.dp).background(CielColors.Cyan.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = CielColors.Cyan, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = CielColors.Muted, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = CielColors.Text)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = CielColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StopChip(m: HomeModel, actions: HomeActions) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.Center) {
        Row(Modifier.background(CielColors.Danger, CircleShape).clickable(onClick = actions.onStop).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Stop, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp))
            Text("Stop ${m.activeTasks.size} running task" + if (m.activeTasks.size == 1) "" else "s", color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** Modern message: your words in a soft accent bubble on the right; Ciel's reply as clean text under a small label. */
@Composable
fun ModernBubble(msg: MessageEntity) {
    if (msg.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(Modifier.widthIn(max = 320.dp).background(CielColors.Cyan.copy(alpha = 0.16f), RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                .padding(horizontal = 16.dp, vertical = 11.dp)) {
                SelectionContainer { Text(msg.text, color = CielColors.Text, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    } else Column(Modifier.fillMaxWidth().padding(end = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
            Box(Modifier.size(16.dp).background(Brush.linearGradient(listOf(CielColors.Cyan, CielColors.Ice)), CircleShape))
            Text(if (msg.offline) "Ciel · offline" else "Ciel", style = MaterialTheme.typography.labelMedium, color = CielColors.Muted, modifier = Modifier.padding(start = 6.dp))
        }
        Box(Modifier.background(modernCard(), RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
            SelectionContainer { Text(msg.text, color = CielColors.Text, style = MaterialTheme.typography.bodyLarge) }
        }
        // Finished replies (not the one still streaming) can be read aloud or copied.
        if (msg.id >= 0) {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Row {
                IconButton(onClick = { CielApplication.graph.voice.speak(msg.text) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, "Read aloud", tint = CielColors.Muted, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(msg.text)) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.ContentCopy, "Copy", tint = CielColors.Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}


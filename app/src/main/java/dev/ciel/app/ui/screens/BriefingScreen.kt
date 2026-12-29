package dev.ciel.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ciel.app.CielApplication
import dev.ciel.app.ui.components.CielPanel
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.engine.Briefing
import kotlinx.coroutines.launch

/** Today at a glance (the same briefing the morning notification shows), plus its settings. */
@Composable
fun BriefingScreen() {
    val graph = CielApplication.graph
    val scope = rememberCoroutineScope()
    val s by graph.settings.flow.collectAsStateWithLifecycle()
    var briefing by remember { mutableStateOf<Briefing?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++; graph.capabilitiesChanged() }
    LaunchedEffect(refresh) { briefing = graph.briefing.briefing() }
    val b = s.briefing
    fun update(f: (dev.ciel.engine.BriefingSettings) -> dev.ciel.engine.BriefingSettings) =
        scope.launch { graph.settings.update { it.copy(briefing = f(it.briefing)) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CielPanel(title = "Today") {
            val br = briefing
            if (br == null) LinearProgressIndicator()
            else {
                Text(br.title, color = CielColors.Cyan, style = MaterialTheme.typography.titleMedium)
                br.lines.forEach { Text(it, color = CielColors.Text) }
            }
            Row {
                TextButton(onClick = { refresh++ }) { Text("Refresh") }
                TextButton(onClick = { br?.let { graph.voice.speak(it.text) } }) { Text("Read aloud") }
            }
            if (!graph.calendarStore.canRead) {
                Text("Allow calendar access to include your events.", color = CielColors.Amber)
                Button(onClick = { permissions.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }) { Text("Allow calendar") }
            }
        }
        CielPanel(title = "Morning briefing") {
            Toggle("Send my briefing each morning", b.enabled) { v -> update { it.copy(enabled = v) } }
            if (b.enabled) {
                Text("At %02d:%02d".format(b.hour, b.minute), color = CielColors.Text)
                Slider(value = (b.hour * 60 + b.minute).toFloat(), onValueChange = { v ->
                    val m = (v.toInt() / 15) * 15
                    update { it.copy(hour = m / 60, minute = m % 60) }
                }, valueRange = 0f..(23 * 60 + 45).toFloat())
            }
            if (Build.VERSION.SDK_INT >= 33 && !graph.capabilities.has(Manifest.permission.POST_NOTIFICATIONS)) {
                Text("Notifications are off, so the briefing can't appear.", color = CielColors.Amber)
                OutlinedButton(onClick = { permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }) { Text("Allow notifications") }
            }
        }
        CielPanel(title = "Nudges") {
            Toggle("Warn me when something matters", b.nudges) { v -> update { it.copy(nudges = v) } }
            Text("An event about to start, a double booking, a game event ending, or a task that needs you. Each is sent once.", color = CielColors.Muted)
            if (b.nudges) {
                Text("Quiet hours: %02d:00 – %02d:00".format(b.quietStartHour, b.quietEndHour), color = CielColors.Text)
                Slider(value = b.quietStartHour.toFloat(), onValueChange = { v -> update { it.copy(quietStartHour = v.toInt()) } }, valueRange = 0f..23f, steps = 22)
                Slider(value = b.quietEndHour.toFloat(), onValueChange = { v -> update { it.copy(quietEndHour = v.toInt()) } }, valueRange = 0f..23f, steps = 22)
                Text("At most ${b.maxNudgesPerDay} a day", color = CielColors.Text)
                Slider(value = b.maxNudgesPerDay.toFloat(), onValueChange = { v -> update { it.copy(maxNudgesPerDay = v.toInt()) } }, valueRange = 1f..15f, steps = 13)
                Text("Muted topics", color = CielColors.Text)
                if (b.mutedTopics.isEmpty()) Text("None. Say \"Ciel, mute nudges about Cookie Run\" or add one here.", color = CielColors.Muted)
                b.mutedTopics.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t, Modifier.weight(1f), color = CielColors.Text)
                        TextButton(onClick = { update { it.copy(mutedTopics = it.mutedTopics - t) } }) { Text("Unmute") }
                    }
                }
                var add by remember { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(add, { add = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("e.g. calendar") })
                    TextButton(enabled = add.isNotBlank(), onClick = { val t = add.trim().lowercase(); update { it.copy(mutedTopics = it.mutedTopics + t) }; add = "" }) { Text("Mute") }
                }
            }
        }
    }
}

package dev.ciel.app.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ciel.app.CielApplication
import dev.ciel.app.ui.MainActivity
import dev.ciel.app.ui.home.imageFromUri
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.app.ui.theme.CielTheme
import dev.ciel.engine.EngineEvent
import dev.ciel.engine.PromptGuard
import dev.ciel.engine.ReasoningMode
import kotlinx.coroutines.launch

/**
 * Two ways into Ciel from any app:
 *  - Share (text, a link or an image) → opens Ciel and asks her about it.
 *  - Select text → "Ask Ciel" in the text menu → proofread, rewrite, change tone, shorten or explain,
 *    then replace the selection (where the app allows) or copy the result.
 * Shared content is wrapped as untrusted data, so it can't give Ciel instructions.
 */
class ShareToCielActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent?.action) {
            Intent.ACTION_SEND -> { handleShare(); finish() }
            Intent.ACTION_PROCESS_TEXT -> showWritingHelp()
            else -> finish()
        }
    }

    private fun handleShare() {
        val graph = CielApplication.graph
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(20_000)
        @Suppress("DEPRECATION")
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)
        val image = if (uri != null && intent.type?.startsWith("image/") == true) imageFromUri(this, uri) else null
        val prompt = when {
            image != null -> "I shared this image with you. Tell me what matters in it, and pull out any dates, events, addresses or to-dos I might want to save." +
                (text?.let { "\n\nIt came with this text:\n" + PromptGuard.wrap("shared text", it) } ?: "")
            text != null -> "I shared this with you. Summarise it, tell me anything useful, and point out anything I should act on.\n\n" + PromptGuard.wrap("shared text", text)
            else -> return
        }
        graph.conversation.send(prompt, listOfNotNull(image), ReasoningMode.CONVERSE)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    @OptIn(ExperimentalLayoutApi::class)
    private fun showWritingHelp() {
        val original = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.take(12_000).orEmpty()
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        if (original.isBlank()) { finish(); return }
        val actions = listOf(
            "Proofread" to "Fix spelling, grammar and punctuation only. Return just the corrected text.",
            "Rewrite" to "Rewrite this to be clearer and read more naturally. Return just the new text.",
            "Friendlier" to "Rewrite this in a warmer, friendlier tone. Return just the new text.",
            "More formal" to "Rewrite this in a polite, professional tone. Return just the new text.",
            "Shorter" to "Make this shorter while keeping the meaning. Return just the new text.",
            "Explain" to "Explain what this means in plain language.",
        )
        setContent {
            val settings by CielApplication.graph.settings.flow.collectAsStateWithLifecycle()
            CielTheme(settings.appearance) {
                val scope = rememberCoroutineScope()
                var busy by remember { mutableStateOf(false) }
                var result by remember { mutableStateOf<String?>(null) }
                var replaceable by remember { mutableStateOf(false) }
                AlertDialog(
                    onDismissRequest = { finish() },
                    containerColor = CielColors.Deep,
                    title = { Text(if (result == null) "Ciel — writing help" else "Here you go", color = CielColors.Text) },
                    text = {
                        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            when {
                                busy -> CircularProgressIndicator(color = CielColors.Cyan)
                                result != null -> Text(result!!, color = CielColors.Text)
                                else -> {
                                    Text(original.take(240) + if (original.length > 240) "…" else "", color = CielColors.Muted)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        actions.forEach { (label, instruction) ->
                                            AssistChip(onClick = {
                                                busy = true
                                                scope.launch {
                                                    var out: String? = null
                                                    CielApplication.graph.engine.respond(emptyList(), instruction + "\n\n" + PromptGuard.wrap("selected text", original), mode = ReasoningMode.WRITE)
                                                        .collect { e -> when (e) { is EngineEvent.Final -> out = e.text; is EngineEvent.Failure -> out = "Couldn't do that: ${e.message}"; else -> Unit } }
                                                    result = out ?: "No reply came back."
                                                    replaceable = !readOnly && label != "Explain" && out != null
                                                    busy = false
                                                }
                                            }, label = { Text(label) })
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        val r = result
                        if (r != null && replaceable) TextButton(onClick = {
                            setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, r)); finish()
                        }) { Text("Replace") }
                        else if (r != null) TextButton(onClick = { copy(r); finish() }) { Text("Copy") }
                    },
                    dismissButton = {
                        val r = result
                        if (r != null && replaceable) TextButton(onClick = { copy(r); finish() }) { Text("Copy") }
                        else TextButton(onClick = { finish() }) { Text("Close") }
                    },
                )
            }
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Ciel", text))
    }
}

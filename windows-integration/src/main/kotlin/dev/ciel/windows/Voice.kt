package dev.ciel.windows

/**
 * Push-to-talk voice input with Windows' own offline speech recognition (System.Speech).
 * The microphone is open only while one recognition runs (up to [maxSeconds]); nothing is
 * recorded or sent anywhere — only the recognised text comes back.
 */
class VoiceInput(private val shell: Shell) {
    sealed class Result {
        data class Heard(val text: String) : Result()
        object Nothing : Result()
        data class Unavailable(val reason: String) : Result()
    }

    suspend fun listenOnce(maxSeconds: Int = 15, culture: String? = null): Result {
        if (!isWindows) return Result.Unavailable("Voice input uses Windows speech recognition, so it only works on Windows.")
        val r = shell.powershell(script(maxSeconds, culture), (maxSeconds + 20) * 1000L)
        return parse(r)
    }

    companion object {
        /** PowerShell for one recognition. § stands for PowerShell's dollar sign. */
        fun script(maxSeconds: Int, culture: String?): String {
            val engine = if (culture != null) "§ci = New-Object System.Globalization.CultureInfo(${psQuote(culture)}); §r = New-Object System.Speech.Recognition.SpeechRecognitionEngine(§ci)"
                else "§r = New-Object System.Speech.Recognition.SpeechRecognitionEngine"
            return listOf(
                "Add-Type -AssemblyName System.Speech",
                "try {",
                "  $engine",
                "  §r.SetInputToDefaultAudioDevice()",
                "  §r.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))",
                "  §r.InitialSilenceTimeout = [TimeSpan]::FromSeconds(6)",
                "  §r.EndSilenceTimeout = [TimeSpan]::FromSeconds(1.2)",
                "  §res = §r.Recognize([TimeSpan]::FromSeconds($maxSeconds))",
                "  §r.Dispose()",
                "  if (§res -and §res.Text) { 'HEARD:' + §res.Text } else { 'NOTHING' }",
                "} catch { 'ERROR:' + §_.Exception.Message }",
            ).joinToString("\n").replace('§', '$')
        }

        fun parse(r: ShellResult): Result {
            val line = r.out.lines().map { it.trim() }.lastOrNull { it.startsWith("HEARD:") || it == "NOTHING" || it.startsWith("ERROR:") }
            return when {
                line == null -> Result.Unavailable(r.err.ifBlank { "Windows speech recognition did not answer." }.take(200))
                line.startsWith("HEARD:") -> line.removePrefix("HEARD:").trim().let { if (it.isEmpty()) Result.Nothing else Result.Heard(it) }
                line == "NOTHING" -> Result.Nothing
                else -> {
                    val msg = line.removePrefix("ERROR:").trim()
                    Result.Unavailable(when {
                        msg.contains("recognizer", true) || msg.contains("culture", true) ->
                            "Windows speech recognition isn't installed for your language. Settings → Time & language → Speech → add a speech language."
                        msg.contains("audio", true) || msg.contains("device", true) -> "No microphone found. Check Settings → Privacy & security → Microphone."
                        else -> msg.take(200)
                    })
                }
            }
        }
    }
}

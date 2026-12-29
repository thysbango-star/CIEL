package dev.ciel.desktop.core

import dev.ciel.skills.builtin.MediaAction
import dev.ciel.skills.builtin.MediaLauncher

/** Opens spotify:… links in the Spotify app (browser otherwise) and presses the media keys. */
class DesktopMediaLauncher(private val shell: dev.ciel.windows.Shell) : MediaLauncher {
    override suspend fun open(appUri: String?, webUrl: String): Boolean {
        // Spotify for Windows registers spotify: links; YouTube opens in the browser.
        val target = if (appUri != null && appUri.startsWith("spotify:") && spotifyInstalled()) appUri else webUrl
        if (!target.startsWith("spotify:") && !target.startsWith("https://")) return false
        return runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(target)); true }.getOrElse {
            shell.run(listOf("cmd", "/c", "start", "", target), 10_000).ok
        }
    }

    private fun spotifyInstalled(): Boolean = runCatching {
        val appData = System.getenv("APPDATA") ?: return false
        java.io.File(appData, "Spotify/Spotify.exe").exists() || java.io.File(System.getenv("LOCALAPPDATA") ?: "", "Microsoft/WindowsApps/Spotify.exe").exists()
    }.getOrDefault(false)

    override suspend fun control(action: MediaAction): Boolean {
        if (!dev.ciel.windows.isWindows) return false
        val vk = when (action) { MediaAction.PLAY_PAUSE -> 179; MediaAction.NEXT -> 176; MediaAction.PREVIOUS -> 177 }
        // WScript.Shell sends the virtual media key, which every player listens to.
        return shell.powershell("(New-Object -ComObject WScript.Shell).SendKeys([char]$vk)", 10_000).ok
    }
}

package dev.ciel.desktop.core

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser

/**
 * A system-wide shortcut (Ctrl+Alt+C) that brings Ciel up from any app. Registered with
 * Windows' RegisterHotKey on a background thread that owns the message loop; it only receives
 * that one key combination — Ciel never sees any other keystrokes.
 */
class GlobalHotkey(private val onPressed: () -> Unit) {
    @Volatile private var thread: Thread? = null
    @Volatile private var threadId: Int = 0
    @Volatile var registered: Boolean = false
        private set
    @Volatile var error: String? = null
        private set

    fun start() {
        if (!dev.ciel.windows.isWindows || thread != null) return
        thread = Thread({
            threadId = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId()
            val ok = User32.INSTANCE.RegisterHotKey(null, HOTKEY_ID, MOD_CONTROL or MOD_ALT or MOD_NOREPEAT, VK_C)
            registered = ok
            if (!ok) { error = "Ctrl+Alt+C is already used by another app."; return@Thread }
            val msg = WinUser.MSG()
            try {
                while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                    if (msg.message == WM_HOTKEY && msg.wParam.toInt() == HOTKEY_ID) runCatching { onPressed() }
                }
            } finally {
                User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID)
                registered = false
            }
        }, "ciel-hotkey").apply { isDaemon = true; start() }
    }

    fun stop() {
        val id = threadId
        if (id != 0) User32.INSTANCE.PostThreadMessage(id, 0x0012 /* WM_QUIT */, WinDefParams.zeroW(), WinDefParams.zeroL())
        thread = null; threadId = 0
    }

    private object WinDefParams {
        fun zeroW() = com.sun.jna.platform.win32.WinDef.WPARAM(0)
        fun zeroL() = com.sun.jna.platform.win32.WinDef.LPARAM(0)
    }

    companion object {
        private const val HOTKEY_ID = 0x4349 // "CI"
        private const val MOD_ALT = 0x0001
        private const val MOD_CONTROL = 0x0002
        private const val MOD_NOREPEAT = 0x4000
        private const val VK_C = 0x43
        private const val WM_HOTKEY = 0x0312
    }
}

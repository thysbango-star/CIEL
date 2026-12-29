package dev.ciel.app.platform

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import dev.ciel.comms.BoardStore
import dev.ciel.comms.BoardItem
import dev.ciel.comms.DiscordNotification
import dev.ciel.comms.MentionDetector
import dev.ciel.comms.MentionSettings
import dev.ciel.comms.NotificationReplier
import dev.ciel.comms.RequestBoard
import dev.ciel.skills.builtin.MediaAction
import dev.ciel.skills.builtin.MediaLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Opens Spotify / YouTube in their apps (or the browser) and sends media keys. */
class AndroidMediaLauncher(private val context: Context) : MediaLauncher {
    override fun hasSpotifyApp(): Boolean = runCatching { context.packageManager.getPackageInfo("com.spotify.music", 0); true }.getOrDefault(false)

    override suspend fun open(appUri: String?, webUrl: String): Boolean = withContext(Dispatchers.Main) {
        val launcher = CielAccessibilityService.instance ?: context
        val tries = listOfNotNull(appUri?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }, Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
        for (i in tries) {
            val ok = runCatching { launcher.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            if (ok) return@withContext true
        }
        false
    }

    override suspend fun control(action: MediaAction): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        val code = when (action) { MediaAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT; MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            true
        }.getOrDefault(false)
    }
}

/** The request board, kept in a private file on the phone. */
class FileBoardStore(context: Context) : BoardStore {
    private val file = File(context.filesDir, "discord-board.json")
    override fun load(): List<BoardItem> = runCatching { RequestBoard.decode(file.readText()) }.getOrDefault(emptyList())
    override fun save(items: List<BoardItem>) { runCatching { file.writeText(RequestBoard.encode(items)) } }
}

/**
 * Discord notifications → the request board. Uses only what Discord shows in its notifications
 * (no Discord login). Keeps each conversation's reply button while its notification exists, so
 * Ciel can answer through it after the user approves.
 */
object DiscordWatcher : NotificationReplier {
    private val replyActions = ConcurrentHashMap<String, Notification.Action>()

    fun onPosted(context: Context, sbn: StatusBarNotification, settings: () -> MentionSettings, board: RequestBoard, onNew: (BoardItem) -> Unit) {
        if (sbn.packageName != "com.discord") return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString() ?: return
        val key = sbn.key
        n.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true }?.let { replyActions[key] = it }
        // Messaging-style notifications carry each message with its sender.
        val msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { it as? Bundle }.orEmpty()
        val group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, title.contains('#'))
        val list = if (msgs.isNotEmpty()) msgs.takeLast(3).mapNotNull { b ->
            val text = b.getCharSequence("text")?.toString() ?: return@mapNotNull null
            val person = if (android.os.Build.VERSION.SDK_INT >= 28) {
                @Suppress("DEPRECATION") (b.get("sender_person") as? android.app.Person)?.name
            } else null
            val sender = (b.getCharSequence("sender") ?: person)?.toString()
            DiscordNotification(title, text, b.getLong("time", sbn.postTime), sender, group, key)
        } else {
            val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
            listOf(DiscordNotification(title, text, sbn.postTime, null, group, key))
        }
        for (d in list) {
            val item = MentionDetector.detect(d, settings()) ?: continue
            if (board.add(item)) onNew(item)
        }
    }

    fun onRemoved(sbn: StatusBarNotification) { replyActions.remove(sbn.key) }

    override suspend fun reply(conversationKey: String, text: String): Boolean = withContext(Dispatchers.Main) {
        val action = replyActions[conversationKey] ?: return@withContext false
        val input = action.remoteInputs?.firstOrNull() ?: return@withContext false
        val ctx = dev.ciel.app.CielApplication.graph.context
        val intent = Intent()
        val results = Bundle().apply { putCharSequence(input.resultKey, text) }
        RemoteInput.addResultsToIntent(arrayOf(input), intent, results)
        runCatching { action.actionIntent.send(ctx, 0, intent); true }.getOrDefault(false)
    }
}

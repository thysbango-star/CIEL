package dev.ciel.comms

import dev.ciel.ai.ToolSpec
import dev.ciel.core.json.Json
import dev.ciel.core.json.JsonObject
import dev.ciel.core.json.json
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.reqStr
import dev.ciel.skills.str
import dev.ciel.task.ConfirmationRequest
import dev.ciel.task.Risk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A Discord notification as the phone shows it. */
data class DiscordNotification(
    /** Usually "Server #channel", "#channel", or the sender's name for a direct message. */
    val title: String,
    val text: String,
    val postedAt: Long,
    /** Sender when the notification carries it separately (messaging style). */
    val sender: String? = null,
    val isGroup: Boolean = true,
    /** Identifies the conversation, so a reply can go back through the notification. */
    val conversationKey: String? = null,
)

enum class RequestKind(val label: String) { REQUEST("Request"), QUESTION("Question"), MENTION("Mention") }
enum class RequestStatus { OPEN, DONE, DISMISSED }

data class BoardItem(
    val id: String,
    val from: String,
    val where: String,
    val message: String,
    val kind: RequestKind,
    val receivedAt: Long,
    val status: RequestStatus = RequestStatus.OPEN,
    val conversationKey: String? = null,
    val note: String? = null,
)

data class MentionSettings(
    /** Your Discord username and display names, as others type them after @. */
    val names: List<String> = emptyList(),
    /** Also collect @everyone and @here. */
    val includeEveryone: Boolean = false,
    /** Treat every direct message as addressed to you. */
    val includeDirectMessages: Boolean = true,
)

/**
 * Finds messages addressed to you in Discord notifications: an @mention of one of your names,
 * optionally @everyone/@here and direct messages. Works only from what Discord already shows in
 * your notifications — no Discord login or token is used.
 */
object MentionDetector {
    fun detect(n: DiscordNotification, s: MentionSettings): BoardItem? {
        val (from, message) = splitSender(n)
        val mentionsMe = s.names.map { it.trim().removePrefix("@") }.filter { it.length >= 2 }.any { name ->
            Regex("(?i)(^|[^\\w])@" + Regex.escape(name) + "\\b").containsMatchIn(message)
        }
        val everyone = s.includeEveryone && Regex("(?i)@(everyone|here)\\b").containsMatchIn(message)
        val dm = s.includeDirectMessages && !n.isGroup && !n.title.contains('#')
        if (!mentionsMe && !everyone && !dm) return null
        val where = when {
            dm -> "Direct message"
            n.title.contains('#') -> n.title.trim()
            else -> n.title.trim()
        }
        return BoardItem(
            id = idFor(from, message, n.postedAt), from = from, where = where, message = message.take(1500),
            kind = classify(message), receivedAt = n.postedAt, conversationKey = n.conversationKey,
        )
    }

    /** "Sam: can you…" → ("Sam", "can you…"). Direct messages use the title as the sender. */
    fun splitSender(n: DiscordNotification): Pair<String, String> {
        n.sender?.takeIf { it.isNotBlank() }?.let { return it.trim() to n.text.trim() }
        val m = Regex("^([^:\\n]{1,40}):\\s+(.+)$", RegexOption.DOT_MATCHES_ALL).find(n.text.trim())
        if (m != null && n.isGroup) return m.groupValues[1].trim() to m.groupValues[2].trim()
        return n.title.substringBefore(" #").trim() to n.text.trim()
    }

    fun classify(message: String): RequestKind {
        val t = message.lowercase()
        val ask = listOf("can you", "could you", "would you", "will you", "please", "pls", "plz", "need you", "can u", "could u", "help me",
            "send me", "remind", "don't forget", "dont forget", "make sure", "let me know", "lmk", "check ", "review", "fix ")
        return when {
            ask.any { t.contains(it) } -> RequestKind.REQUEST
            t.contains('?') -> RequestKind.QUESTION
            else -> RequestKind.MENTION
        }
    }

    private fun idFor(from: String, message: String, at: Long) = (from + "|" + message.take(200)).hashCode().toUInt().toString(36) + (at / 60_000L).toString(36).takeLast(3)
}

/** Keeps the board on the device (Android: a private JSON file). */
interface BoardStore {
    fun load(): List<BoardItem>
    fun save(items: List<BoardItem>)
}

class InMemoryBoardStore : BoardStore {
    private var items = emptyList<BoardItem>()
    override fun load() = items
    override fun save(items: List<BoardItem>) { this.items = items }
}

/** The board of things people asked of you on Discord. */
class RequestBoard(private val store: BoardStore, private val clock: () -> Long = System::currentTimeMillis) {
    private val _items = MutableStateFlow(store.load())
    val items: StateFlow<List<BoardItem>> = _items.asStateFlow()

    /** Adds an item unless the same sender sent the same text in the last 15 minutes (Discord re-posts notifications). */
    @Synchronized fun add(item: BoardItem): Boolean {
        val dup = _items.value.any { it.from == item.from && it.message == item.message && kotlin.math.abs(it.receivedAt - item.receivedAt) < 15 * 60_000L }
        if (dup) return false
        commit((listOf(item) + _items.value).take(500))
        return true
    }

    @Synchronized fun setStatus(id: String, status: RequestStatus, note: String? = null): BoardItem? {
        val found = find(id) ?: return null
        val updated = found.copy(status = status, note = note ?: found.note)
        commit(_items.value.map { if (it.id == found.id) updated else it })
        return updated
    }

    /** Matches a full id or a unique prefix. */
    fun find(id: String): BoardItem? = _items.value.firstOrNull { it.id == id } ?: _items.value.filter { it.id.startsWith(id) }.singleOrNull()

    fun open(): List<BoardItem> = _items.value.filter { it.status == RequestStatus.OPEN }

    @Synchronized fun clearFinished() = commit(_items.value.filter { it.status == RequestStatus.OPEN })
    @Synchronized fun clearAll() = commit(emptyList())

    private fun commit(list: List<BoardItem>) { _items.value = list; store.save(list) }

    companion object {
        fun encode(items: List<BoardItem>): String = json {
            "items" to items.map { b -> json {
                "id" to b.id; "from" to b.from; "where" to b.where; "message" to b.message; "kind" to b.kind.name
                "at" to b.receivedAt; "status" to b.status.name; opt("key", b.conversationKey); opt("note", b.note)
            } }
        }.toString()

        fun decode(text: String): List<BoardItem> = Json.parseOrNull(text)?.get("items")?.array.orEmpty().mapNotNull { o ->
            BoardItem(o["id"]?.string ?: return@mapNotNull null, o["from"]?.string ?: "", o["where"]?.string ?: "", o["message"]?.string ?: "",
                runCatching { RequestKind.valueOf(o["kind"]?.string ?: "") }.getOrDefault(RequestKind.MENTION), o["at"]?.long ?: 0,
                runCatching { RequestStatus.valueOf(o["status"]?.string ?: "") }.getOrDefault(RequestStatus.OPEN), o["key"]?.string, o["note"]?.string)
        }
    }
}

/** Replies through the notification's own reply button (Android RemoteInput), when it still exists. */
fun interface NotificationReplier { suspend fun reply(conversationKey: String, text: String): Boolean }

class DiscordBoardSkill(private val board: RequestBoard, private val replier: NotificationReplier?, private val clock: () -> Long = System::currentTimeMillis) : Skill {
    override val id = "discord_board"
    override val displayName = "Discord requests"
    override val description = "Things people asked of the user when they @mentioned them on Discord."
    override val worksOffline = true
    override val tools = listOf(
        ToolSpec("discord_requests", "List what people asked of the user on Discord (their @mentions). Report only what this returns.",
            Schema.obj(emptyList(), "status" to Schema.str("open (default), done, dismissed or all", listOf("open", "done", "dismissed", "all")))),
        ToolSpec("update_discord_request", "Mark a Discord request done or dismissed.",
            Schema.obj(listOf("id", "status"), "id" to Schema.str("Request id from discord_requests"), "status" to Schema.str("done, dismissed or open", listOf("done", "dismissed", "open")),
                "note" to Schema.str("Optional note"))),
        ToolSpec("reply_discord_request", "Reply on Discord to a request, through its notification. The user approves the exact text first.",
            Schema.obj(listOf("id", "text"), "id" to Schema.str("Request id"), "text" to Schema.str("Reply text"))),
    )

    private fun ago(at: Long): String {
        val m = (clock() - at) / 60_000L
        return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
    }

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome { return when (tool) {
        "discord_requests" -> {
            val st = args.str("status") ?: "open"
            val list = board.items.value.filter { st == "all" || it.status.name.equals(st, true) }
            ToolOutcome.external(if (list.isEmpty()) "No $st Discord requests." else list.joinToString("\n") {
                "[${it.id}] ${it.kind.label} from ${it.from} in ${it.where} (${ago(it.receivedAt)}, ${it.status.name.lowercase()}): ${it.message.take(300)}"
            }, "Discord notifications")
        }
        "update_discord_request" -> {
            val status = runCatching { RequestStatus.valueOf(args.reqStr("status").uppercase()) }.getOrNull() ?: return ToolOutcome.fail("Status must be done, dismissed or open.")
            val r = board.setStatus(args.reqStr("id"), status, args.str("note"))
            if (r == null) ToolOutcome.fail("No request with that id.") else ToolOutcome.ok("Marked ${r.from}'s request ${status.name.lowercase()}.", verified = true)
        }
        "reply_discord_request" -> {
            val item = board.find(args.reqStr("id")) ?: return ToolOutcome.fail("No request with that id.")
            val key = item.conversationKey
            if (replier == null || key == null) return ToolOutcome.fail("Ciel can't reply to this one from here — the Discord notification is gone. Open Discord to reply.")
            val text = args.reqStr("text").take(1800)
            if (!ctx.confirm.confirm(ConfirmationRequest("Reply on Discord?", "To ${item.from} (${item.where}):\n\n$text", Risk.CONSEQUENTIAL, "Send Discord reply"))) {
                return ToolOutcome.fail("The user declined; nothing was sent.")
            }
            if (replier.reply(key, text)) {
                board.setStatus(item.id, RequestStatus.DONE, "Replied: ${text.take(80)}")
                ToolOutcome.ok("Reply handed to Discord through its notification (Discord sends it; Ciel can't confirm delivery).")
            } else ToolOutcome.fail("Discord's notification no longer accepts replies. Open Discord to reply.")
        }
        else -> ToolOutcome.fail("Unknown tool $tool")
    } }
}

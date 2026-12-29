package dev.ciel.engine

import dev.ciel.ai.ToolSpec
import dev.ciel.core.json.JsonObject
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.reqStr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What a briefing or nudge can be about. */
enum class BriefKind { CALENDAR, REMINDER, TASK, GAME_EVENT, PC, OTHER }

/**
 * One thing worth knowing today, from any source (calendar, reminders, tasks, game events, the PC).
 * [at] is when it starts or is due; [endsAt] when it ends (calendar) or expires (game events).
 */
data class BriefItem(
    val kind: BriefKind,
    val title: String,
    val at: Long? = null,
    val endsAt: Long? = null,
    val allDay: Boolean = false,
    /** Words a user can mute it by, e.g. "calendar", "cookie run". Lower case. */
    val topic: String = kind.name.lowercase(),
    val detail: String? = null,
    /** True when it needs the user (failed task, something only they can fix). */
    val needsAttention: Boolean = false,
    val key: String = "$kind|$title|${at ?: endsAt ?: 0}",
)

/** Supplies today's items. Each platform registers the sources it has. */
fun interface BriefingSource { suspend fun items(now: Long): List<BriefItem> }

/** User settings for the morning briefing and nudges. */
data class BriefingSettings(
    val enabled: Boolean = true,
    val hour: Int = 7,
    val minute: Int = 30,
    val nudges: Boolean = true,
    /** No nudges between these hours (start inclusive, end exclusive; may wrap midnight). */
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    val mutedTopics: Set<String> = emptySet(),
    val maxNudgesPerDay: Int = 6,
    /** Warn this long before a calendar event starts. */
    val eventLeadMinutes: Int = 60,
    /** Warn when a game event ends within this many hours. */
    val gameEventLeadHours: Int = 3,
)

data class Briefing(val title: String, val lines: List<String>, val itemCount: Int) {
    val text: String get() = (listOf(title) + lines).joinToString("\n")
}

/** Finds overlapping timed events (double bookings). */
object ConflictDetector {
    fun conflicts(items: List<BriefItem>): List<Pair<BriefItem, BriefItem>> {
        val timed = items.filter { it.kind == BriefKind.CALENDAR && !it.allDay && it.at != null && it.endsAt != null && it.endsAt > it.at }
            .sortedBy { it.at }
        val out = mutableListOf<Pair<BriefItem, BriefItem>>()
        for (i in timed.indices) for (j in i + 1 until timed.size) {
            val a = timed[i]; val b = timed[j]
            if (b.at!! >= a.endsAt!!) break
            out += a to b
        }
        return out
    }
}

/** True when [item] matches a muted topic (by topic words or title). */
fun BriefingSettings.isMuted(item: BriefItem): Boolean = mutedTopics.any { m ->
    val t = m.trim().lowercase()
    t.isNotEmpty() && (item.topic.lowercase().contains(t) || item.title.lowercase().contains(t))
}

/**
 * Builds the morning briefing on the device, without any AI, so it works offline and never
 * invents anything: every line comes from an item a source reported.
 */
object BriefingComposer {
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    fun compose(now: Long, items: List<BriefItem>, zone: ZoneId, address: String = "Master"): Briefing {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(hm)
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
        val lines = mutableListOf<String>()

        val events = items.filter { it.kind == BriefKind.CALENDAR && (it.allDay || (it.at != null && it.at in dayStart until dayEnd)) }
            .sortedWith(compareBy({ !it.allDay }, { it.at ?: 0 }))
        val conflicts = ConflictDetector.conflicts(events)
        if (events.isEmpty()) lines += "Calendar: nothing scheduled today."
        else {
            lines += "Calendar (${events.size}):"
            events.forEach { e ->
                val clash = conflicts.any { it.first == e || it.second == e }
                lines += "• " + (if (e.allDay) "All day" else time(e.at!!)) + " " + e.title + (e.detail?.let { " — $it" } ?: "") + (if (clash) " (overlaps another event)" else "")
            }
        }
        conflicts.firstOrNull()?.let { (a, b) -> lines += "Notice: ${a.title} and ${b.title} overlap at ${time(b.at!!)}." }

        val reminders = items.filter { it.kind == BriefKind.REMINDER && it.at != null && it.at in now until dayEnd }.sortedBy { it.at }
        if (reminders.isNotEmpty()) {
            lines += "Reminders (${reminders.size}):"
            reminders.forEach { lines += "• ${time(it.at!!)} ${it.title}" }
        }

        val game = items.filter { it.kind == BriefKind.GAME_EVENT && it.endsAt != null && it.endsAt > now && it.endsAt - now <= 36 * 3_600_000L }.sortedBy { it.endsAt }
        if (game.isNotEmpty()) {
            lines += "Game events ending soon:"
            game.forEach { lines += "• ${it.title} — ends in about ${hoursLeft(it.endsAt!! - now)}" }
        }

        val attention = items.filter { it.needsAttention }
        val tasks = items.filter { it.kind == BriefKind.TASK && !it.needsAttention }
        if (attention.isNotEmpty()) {
            lines += "Needs you:"
            attention.forEach { lines += "• ${it.title}" + (it.detail?.let { d -> " — $d" } ?: "") }
        }
        if (tasks.isNotEmpty()) lines += "Tasks: " + tasks.joinToString("; ") { it.title + (it.detail?.let { d -> " ($d)" } ?: "") }

        items.filter { it.kind == BriefKind.PC || it.kind == BriefKind.OTHER }.forEach { lines += "• ${it.title}" + (it.detail?.let { d -> " — $d" } ?: "") }

        val count = events.size + reminders.size + game.size + attention.size + tasks.size
        val title = "$greeting, $address. " + when {
            count == 0 -> "A clear day — nothing needs you yet."
            attention.isNotEmpty() -> "${attention.size} thing(s) need you today."
            else -> "Here is your day."
        }
        return Briefing(title, lines, count)
    }

    fun hoursLeft(ms: Long): String {
        val h = ms / 3_600_000L
        return if (h >= 1) "$h h" else "${(ms / 60_000L).coerceAtLeast(1)} min"
    }
}

/** Remembers which nudges were sent, so each fires once. */
interface NudgeStore {
    fun wasSent(key: String): Boolean
    fun markSent(key: String, at: Long)
    fun sentSince(since: Long): Int
}

class InMemoryNudgeStore : NudgeStore {
    private val sent = LinkedHashMap<String, Long>()
    override fun wasSent(key: String) = synchronized(sent) { key in sent }
    override fun markSent(key: String, at: Long) { synchronized(sent) { sent[key] = at; if (sent.size > 500) sent.remove(sent.keys.first()) } }
    override fun sentSince(since: Long) = synchronized(sent) { sent.values.count { it >= since } }
    fun snapshot(): Map<String, Long> = synchronized(sent) { LinkedHashMap(sent) }
    fun restore(m: Map<String, Long>) { synchronized(sent) { sent.clear(); sent.putAll(m) } }
}

data class Nudge(val key: String, val title: String, val text: String, val topic: String)

/**
 * Decides which warnings are worth interrupting for: an event about to start, a double booking,
 * a game event about to end, or something that needs the user. Stays quiet otherwise: once per
 * item, never in quiet hours, never for muted topics, at most [BriefingSettings.maxNudgesPerDay].
 */
class NudgeEngine(private val store: NudgeStore) {
    fun due(now: Long, items: List<BriefItem>, s: BriefingSettings, zone: ZoneId): List<Nudge> {
        if (!s.nudges) return emptyList()
        val local = Instant.ofEpochMilli(now).atZone(zone)
        if (inQuietHours(local.hour, s.quietStartHour, s.quietEndHour)) return emptyList()
        val dayStart = local.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        var budget = s.maxNudgesPerDay - store.sentSince(dayStart)
        if (budget <= 0) return emptyList()
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(hm)
        val candidates = mutableListOf<Pair<BriefItem, Nudge>>()

        for (e in items.filter { it.kind == BriefKind.CALENDAR && !it.allDay && it.at != null }) {
            val until = e.at!! - now
            if (until in 0..s.eventLeadMinutes * 60_000L)
                candidates += e to Nudge("soon|${e.key}", "Coming up at ${time(e.at)}", e.title + (e.detail?.let { " — $it" } ?: ""), e.topic)
        }
        for ((a, b) in ConflictDetector.conflicts(items.filter { it.at != null && it.at > now && it.at - now <= 24 * 3_600_000L }))
            candidates += a to Nudge("clash|${a.key}|${b.key}", "Double-booked at ${time(b.at!!)}", "${a.title} overlaps ${b.title}.", a.topic)
        for (g in items.filter { it.kind == BriefKind.GAME_EVENT && it.endsAt != null }) {
            val left = g.endsAt!! - now
            if (left in 1..s.gameEventLeadHours * 3_600_000L)
                candidates += g to Nudge("ending|${g.key}", "Ending soon", "${g.title} ends in about ${BriefingComposer.hoursLeft(left)}.", g.topic)
        }
        for (x in items.filter { it.needsAttention })
            candidates += x to Nudge("attn|${x.key}", "Needs you", x.title + (x.detail?.let { " — $it" } ?: ""), x.topic)

        val out = mutableListOf<Nudge>()
        for ((item, n) in candidates) {
            if (budget <= 0) break
            if (s.isMuted(item) || store.wasSent(n.key)) continue
            store.markSent(n.key, now); out += n; budget--
        }
        return out
    }

    companion object {
        fun inQuietHours(hour: Int, start: Int, end: Int): Boolean = when {
            start == end -> false
            start < end -> hour in start until end
            else -> hour >= start || hour < end
        }
    }
}

/** Gathers every source, skipping any that fails, so one broken source never blocks the rest. */
class BriefingService(
    private val sources: () -> List<BriefingSource>,
    private val settings: () -> BriefingSettings,
    private val address: () -> String = { "Master" },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    store: NudgeStore = InMemoryNudgeStore(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val nudges = NudgeEngine(store)

    suspend fun gather(now: Long = clock()): List<BriefItem> = sources().flatMap { src ->
        try { src.items(now) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    suspend fun briefing(now: Long = clock()): Briefing = BriefingComposer.compose(now, gather(now), zone(), address())

    suspend fun dueNudges(now: Long = clock()): List<Nudge> = nudges.due(now, gather(now), settings(), zone())
}

/** Lets Ciel give the briefing on request and mute or unmute nudge topics. */
class BriefingSkill(
    private val service: BriefingService,
    private val muted: () -> Set<String>,
    private val setMuted: (Set<String>) -> Unit,
) : Skill {
    override val id = "briefing"
    override val displayName = "Briefing"
    override val description = "Daily briefing of calendar, reminders, tasks and game events; nudge topics."
    override val worksOffline = true
    override val tools = listOf(
        ToolSpec("daily_briefing", "Get today's briefing: calendar, reminders, tasks needing attention and game events ending soon. Read it to the user faithfully; do not add events.", Schema.obj()),
        ToolSpec("mute_nudges", "Stop proactive nudges about a topic (e.g. 'cookie run', 'calendar').", Schema.obj(listOf("topic"), "topic" to Schema.str("Topic words to mute"))),
        ToolSpec("unmute_nudges", "Allow nudges about a previously muted topic again.", Schema.obj(listOf("topic"), "topic" to Schema.str("Topic words to unmute"))),
        ToolSpec("list_muted_nudges", "List muted nudge topics.", Schema.obj()),
    )

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome = when (tool) {
        "daily_briefing" -> ToolOutcome.ok(service.briefing().text, verified = true)
        "mute_nudges" -> {
            val t = args.reqStr("topic").trim().lowercase()
            setMuted(muted() + t)
            ToolOutcome.ok("Muted nudges about \"$t\". Muted topics: ${muted().joinToString()}", verified = t in muted())
        }
        "unmute_nudges" -> {
            val t = args.reqStr("topic").trim().lowercase()
            val before = muted()
            setMuted(before.filterNot { it == t || it.contains(t) }.toSet())
            if (before == muted()) ToolOutcome.fail("\"$t\" was not muted. Muted: ${before.joinToString().ifEmpty { "none" }}")
            else ToolOutcome.ok("Nudges about \"$t\" are back on.", verified = true)
        }
        "list_muted_nudges" -> ToolOutcome.ok(muted().joinToString().ifEmpty { "No topics are muted." }, verified = true)
        else -> ToolOutcome.fail("Unknown tool $tool")
    }
}

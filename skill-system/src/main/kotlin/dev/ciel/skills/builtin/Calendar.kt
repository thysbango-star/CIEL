package dev.ciel.skills.builtin

import dev.ciel.ai.ToolSpec
import dev.ciel.core.json.JsonObject
import dev.ciel.skills.Capability
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.bool
import dev.ciel.skills.int
import dev.ciel.skills.reqStr
import dev.ciel.skills.str
import dev.ciel.task.ConfirmationRequest
import dev.ciel.task.Risk
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class CalendarEvent(
    val id: String,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val location: String? = null,
    val calendar: String? = null,
)

/** The device calendar (CalendarContract on Android). Reads stay on the device. */
interface CalendarStore {
    val canWrite: Boolean
    suspend fun events(from: Long, to: Long): List<CalendarEvent>
    /** Returns the new event as read back from the calendar, or null if it could not be added. */
    suspend fun add(title: String, start: Long, end: Long, allDay: Boolean, location: String?): CalendarEvent?
}

class InMemoryCalendarStore(initial: List<CalendarEvent> = emptyList(), override val canWrite: Boolean = true) : CalendarStore {
    val all = initial.toMutableList()
    override suspend fun events(from: Long, to: Long) = all.filter { it.end > from && it.start < to }.sortedBy { it.start }
    override suspend fun add(title: String, start: Long, end: Long, allDay: Boolean, location: String?): CalendarEvent {
        val e = CalendarEvent("e${all.size + 1}", title, start, end, allDay, location)
        all += e
        return e
    }
}

/** Turns "today", "tomorrow", "monday", "2026-12-31" into a date. */
object DayParser {
    fun parse(text: String?, today: LocalDate): LocalDate? {
        val t = text?.trim()?.lowercase().orEmpty()
        if (t.isEmpty() || t == "today") return today
        if (t == "tomorrow") return today.plusDays(1)
        if (t == "yesterday") return today.minusDays(1)
        java.time.DayOfWeek.values().firstOrNull { it.name.lowercase() == t || it.name.lowercase().take(3) == t }?.let { dow ->
            var d = today
            while (d.dayOfWeek != dow) d = d.plusDays(1)
            return d
        }
        return runCatching { LocalDate.parse(t) }.getOrNull()
    }

    /** "2026-12-31 14:30", "2026-12-31T14:30", or "tomorrow 09:00". */
    fun parseDateTime(text: String, today: LocalDate): LocalDateTime? {
        val t = text.trim().replace('T', ' ')
        runCatching { return LocalDateTime.parse(t, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) }
        val parts = t.split(' ').filter { it.isNotBlank() }
        if (parts.size == 2) {
            val day = parse(parts[0], today) ?: return null
            val time = runCatching { java.time.LocalTime.parse(parts[1].padStart(5, '0')) }.getOrNull() ?: return null
            return day.atTime(time)
        }
        return null
    }
}

class CalendarSkill(
    private val store: CalendarStore,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
) : Skill {
    override val id = "calendar"
    override val displayName = "Calendar"
    override val description = "Read the user's calendar and add events (with their approval)."
    override val worksOffline = true
    override val requiredCapabilities = setOf(Capability.CALENDAR)
    override val tools = listOf(
        ToolSpec("calendar_events", "List calendar events for a day or a few days. Report only events this returns.",
            Schema.obj(emptyList(),
                "day" to Schema.str("today, tomorrow, a weekday, or YYYY-MM-DD (default today)"),
                "days" to Schema.int("How many days from that day, 1–14 (default 1)"))),
        ToolSpec("calendar_free_time", "Find free gaps between events on a day (between 08:00 and 20:00).",
            Schema.obj(emptyList(), "day" to Schema.str("today, tomorrow, a weekday, or YYYY-MM-DD"))),
        ToolSpec("add_calendar_event", "Add an event to the user's calendar. The user is asked to approve it first.",
            Schema.obj(listOf("title", "start"),
                "title" to Schema.str("Event title"),
                "start" to Schema.str("Local start, e.g. 2026-12-31 14:30 or 'tomorrow 09:00'"),
                "duration_minutes" to Schema.int("Length in minutes (default 60)"),
                "all_day" to Schema.bool("All-day event"),
                "location" to Schema.str("Optional place"))),
    )

    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    private fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()
    private fun ms(d: LocalDateTime) = d.atZone(zone()).toInstant().toEpochMilli()
    private fun fmt(e: CalendarEvent): String {
        val z = zone()
        val s = Instant.ofEpochMilli(e.start).atZone(z)
        val when_ = if (e.allDay) "${s.format(dayFmt)}, all day" else "${s.format(dayFmt)} ${s.format(hm)}–${Instant.ofEpochMilli(e.end).atZone(z).format(hm)}"
        return "$when_ — ${e.title}" + (e.location?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: "")
    }

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome = when (tool) {
        "calendar_events" -> {
            val day = DayParser.parse(args.str("day"), today()) ?: return ToolOutcome.fail("I couldn't read the day \"${args.str("day")}\". Use today, tomorrow, a weekday or YYYY-MM-DD.")
            val n = (args.int("days") ?: 1).coerceIn(1, 14)
            val from = ms(day.atStartOfDay()); val to = ms(day.plusDays(n.toLong()).atStartOfDay())
            val list = store.events(from, to)
            ToolOutcome.ok(if (list.isEmpty()) "No events from ${day.format(dayFmt)}${if (n > 1) " for $n days" else ""}." else list.joinToString("\n") { fmt(it) }, verified = true)
        }
        "calendar_free_time" -> {
            val day = DayParser.parse(args.str("day"), today()) ?: return ToolOutcome.fail("I couldn't read that day.")
            val open = ms(day.atTime(8, 0)); val close = ms(day.atTime(20, 0))
            val busy = store.events(open, close).filter { !it.allDay }.sortedBy { it.start }
            val gaps = mutableListOf<Pair<Long, Long>>()
            var cursor = open
            for (e in busy) { if (e.start > cursor) gaps += cursor to e.start; cursor = maxOf(cursor, e.end) }
            if (cursor < close) gaps += cursor to close
            val z = zone()
            val text = gaps.filter { it.second - it.first >= 15 * 60_000L }.joinToString("\n") {
                "${Instant.ofEpochMilli(it.first).atZone(z).format(hm)}–${Instant.ofEpochMilli(it.second).atZone(z).format(hm)}"
            }
            ToolOutcome.ok(if (text.isEmpty()) "No free time between 08:00 and 20:00 on ${day.format(dayFmt)}." else "Free on ${day.format(dayFmt)}:\n$text", verified = true)
        }
        "add_calendar_event" -> addEvent(args, ctx)
        else -> ToolOutcome.fail("Unknown tool $tool")
    }

    private suspend fun addEvent(args: JsonObject, ctx: SkillContext): ToolOutcome {
        if (!store.canWrite) return ToolOutcome.fail("Ciel can read your calendar but hasn't been allowed to add events. Allow calendar access in Settings → Permissions.")
        val title = args.reqStr("title").take(200)
        val allDay = args.bool("all_day") == true
        val startText = args.reqStr("start")
        val start: Long; val end: Long
        if (allDay) {
            val d = DayParser.parse(startText.substringBefore(' '), today()) ?: return ToolOutcome.fail("I couldn't read the date \"$startText\".")
            start = ms(d.atStartOfDay()); end = ms(d.plusDays(1).atStartOfDay())
        } else {
            val dt = DayParser.parseDateTime(startText, today()) ?: return ToolOutcome.fail("I couldn't read \"$startText\". Use a form like 2026-12-31 14:30 or 'tomorrow 09:00'.")
            start = ms(dt); end = start + (args.int("duration_minutes") ?: 60).coerceIn(5, 24 * 60) * 60_000L
        }
        if (end <= clock()) return ToolOutcome.fail("That time has already passed.")
        val location = args.str("location")
        val preview = CalendarEvent("new", title, start, end, allDay, location)
        val clashes = store.events(start, end).filter { !it.allDay && !allDay }
        val detail = fmt(preview) + if (clashes.isNotEmpty()) "\n\nOverlaps: " + clashes.joinToString("; ") { it.title } else ""
        if (!ctx.confirm.confirm(ConfirmationRequest("Add to your calendar?", detail, Risk.CONSEQUENTIAL, "Add calendar event"))) {
            return ToolOutcome.fail("The user declined; nothing was added.")
        }
        val added = store.add(title, start, end, allDay, location) ?: return ToolOutcome.fail("The calendar refused the event.")
        val confirmed = store.events(start - 1, end + 1).any { it.id == added.id || (it.title == title && it.start == start) }
        return ToolOutcome.ok("Added: ${fmt(added)}" + if (confirmed) " (confirmed in the calendar)" else " (could not read it back)", verified = confirmed)
    }
}

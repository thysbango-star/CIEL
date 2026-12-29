package dev.ciel.testing

import dev.ciel.core.json.json
import dev.ciel.engine.BriefItem
import dev.ciel.engine.BriefKind
import dev.ciel.engine.BriefingComposer
import dev.ciel.engine.BriefingService
import dev.ciel.engine.BriefingSettings
import dev.ciel.engine.BriefingSkill
import dev.ciel.engine.BriefingSource
import dev.ciel.engine.ConflictDetector
import dev.ciel.engine.ErrandSplitter
import dev.ciel.engine.InMemoryNudgeStore
import dev.ciel.engine.NudgeEngine
import dev.ciel.memory.InMemoryMemoryRepository
import dev.ciel.memory.MemoryCategory
import dev.ciel.memory.MemoryManager
import dev.ciel.memory.MemorySettings
import dev.ciel.memory.SensitiveTopics
import dev.ciel.skills.SkillContext
import dev.ciel.skills.builtin.CalendarEvent
import dev.ciel.skills.builtin.CalendarSkill
import dev.ciel.skills.builtin.DayParser
import dev.ciel.skills.builtin.InMemoryCalendarStore
import dev.ciel.task.ConfirmationGate
import dev.ciel.task.EmergencyStop
import dev.ciel.task.TaskManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.time.LocalDate
import java.time.ZoneId

private val zone: ZoneId = ZoneId.of("Africa/Johannesburg")
private fun at(date: String, time: String): Long = java.time.LocalDateTime.parse("${date}T$time").atZone(zone).toInstant().toEpochMilli()
private fun skillCtx(confirm: ConfirmationGate = ConfirmationGate { true }) =
    SkillContext(null, TaskManager(CoroutineScope(Dispatchers.Default), EmergencyStop()), confirm, { true }, generation = 0)

fun featureTests() = T.suite("features") {
    val day = "2026-12-30"
    val now = at(day, "07:30")
    val items = listOf(
        BriefItem(BriefKind.CALENDAR, "Dentist", at(day, "09:00"), at(day, "10:00"), detail = "Main Rd"),
        BriefItem(BriefKind.CALENDAR, "Call with Sam", at(day, "09:30"), at(day, "10:15")),
        BriefItem(BriefKind.CALENDAR, "Public holiday", at(day, "00:00"), at("2026-12-31", "00:00"), allDay = true),
        BriefItem(BriefKind.CALENDAR, "Tomorrow's thing", at("2026-12-31", "09:00"), at("2026-12-31", "10:00")),
        BriefItem(BriefKind.REMINDER, "Pay rent", at(day, "17:00")),
        BriefItem(BriefKind.GAME_EVENT, "Guild Battle", endsAt = now + 2 * 3_600_000L, topic = "cookie run kingdom"),
        BriefItem(BriefKind.TASK, "Daily rewards failed", needsAttention = true, detail = "game asked for a login"),
    )

    T.test("briefing: today's events in order, all-day first, clash flagged, reminders, game events, needs-you") {
        val b = BriefingComposer.compose(now, items, zone, "Master")
        val text = b.text
        check(b.title.startsWith("Good morning, Master.")) { b.title }
        check(text.indexOf("All day Public holiday") < text.indexOf("09:00 Dentist")) { text }
        check("09:00 Dentist — Main Rd (overlaps another event)" in text) { text }
        check("Tomorrow's thing" !in text) { "tomorrow leaked: $text" }
        check("17:00 Pay rent" in text && "Guild Battle — ends in about 2 h" in text && "Daily rewards failed" in text) { text }
        check("1 thing(s) need you today." in b.title) { b.title }
    }

    T.test("briefing: empty day says so, never invents") {
        val b = BriefingComposer.compose(now, emptyList(), zone)
        eq("Calendar: nothing scheduled today.", b.lines.single())
        check("clear day" in b.title)
    }

    T.test("conflicts: overlapping timed events only") {
        val c = ConflictDetector.conflicts(items)
        eq(1, c.size); eq("Dentist", c[0].first.title); eq("Call with Sam", c[0].second.title)
    }

    T.test("nudges: event soon, clash, game event, needs-you; once each; muted and quiet hours respected") {
        val store = InMemoryNudgeStore()
        val engine = NudgeEngine(store)
        val s = BriefingSettings()
        val first = engine.due(at(day, "08:15"), items, s, zone)
        val keys = first.map { it.key.substringBefore('|') }
        check("soon" in keys && "clash" in keys && "ending" in keys && "attn" in keys) { keys.toString() }
        eq(emptyList(), engine.due(at(day, "08:20"), items, s, zone), "repeat")
        val muted = NudgeEngine(InMemoryNudgeStore()).due(at(day, "08:15"), items, s.copy(mutedTopics = setOf("cookie run")), zone)
        check(muted.none { it.text.contains("Guild Battle") }) { muted.toString() }
        eq(emptyList(), NudgeEngine(InMemoryNudgeStore()).due(at(day, "23:00"), items, s, zone), "quiet hours")
        eq(2, NudgeEngine(InMemoryNudgeStore()).due(at(day, "08:15"), items, s.copy(maxNudgesPerDay = 2), zone).size, "daily cap")
        check(NudgeEngine.inQuietHours(23, 22, 7) && NudgeEngine.inQuietHours(3, 22, 7) && !NudgeEngine.inQuietHours(12, 22, 7))
    }

    T.test("briefing service: a failing source is skipped; skill mutes topics") {
        var muted = setOf<String>()
        val service = BriefingService({ listOf(BriefingSource { items }, BriefingSource { error("calendar unavailable") }) },
            { BriefingSettings(mutedTopics = muted) }, { "Master" }, { zone }, clock = { now })
        check("Dentist" in service.briefing().text)
        val skill = BriefingSkill(service, { muted }, { muted = it })
        check(skill.invoke("mute_nudges", json { "topic" to "Cookie Run" }, skillCtx()).success)
        eq(setOf("cookie run"), muted)
        check(skill.invoke("unmute_nudges", json { "topic" to "cookie run" }, skillCtx()).success)
        eq(emptySet<String>(), muted)
    }

    T.test("calendar: reads days, finds free time, adds only after approval and verifies") {
        val store = InMemoryCalendarStore(listOf(
            CalendarEvent("1", "Standup", at(day, "09:00"), at(day, "09:30")),
            CalendarEvent("2", "Lunch", at(day, "12:00"), at(day, "13:00"), location = "Café"),
        ))
        val skill = CalendarSkill(store, { zone }, { now })
        val list = skill.invoke("calendar_events", json { "day" to "today" }, skillCtx())
        check(list.success && "09:00–09:30 — Standup" in list.content && "Lunch @ Café" in list.content) { list.content }
        val free = skill.invoke("calendar_free_time", json { "day" to day }, skillCtx())
        check("08:00–09:00" in free.content && "09:30–12:00" in free.content && "13:00–20:00" in free.content) { free.content }
        var asked = 0
        val declined = skill.invoke("add_calendar_event", json { "title" to "Gym"; "start" to "$day 18:00" }, skillCtx(ConfirmationGate { asked++; false }))
        check(!declined.success && store.all.size == 2 && asked == 1) { declined.content }
        val added = skill.invoke("add_calendar_event", json { "title" to "Gym"; "start" to "tomorrow 18:00"; "duration_minutes" to 45 }, skillCtx())
        check(added.success && added.verified && store.all.size == 3) { added.content }
        eq(at("2026-12-31", "18:45"), store.all.last().end)
        check(!skill.invoke("add_calendar_event", json { "title" to "Past"; "start" to "$day 06:00" }, skillCtx()).success)
    }

    T.test("day parser: words, weekdays and dates") {
        val today = LocalDate.parse(day) // a Wednesday
        eq(LocalDate.parse("2026-12-31"), DayParser.parse("tomorrow", today))
        eq(LocalDate.parse("2027-01-04"), DayParser.parse("monday", today))
        eq(LocalDate.parse("2027-02-01"), DayParser.parse("2027-02-01", today))
        eq(null, DayParser.parse("someday", today))
        eq(java.time.LocalDateTime.parse("2026-12-31T09:00"), DayParser.parseDateTime("tomorrow 9:00", today))
    }

    T.test("memory: sensitive topics kept out unless allowed, and flagged when saved") {
        check(SensitiveTopics.check("I was diagnosed with diabetes") == "health")
        check(SensitiveTopics.check("I go to church on Sundays") == "beliefs")
        eq(null, SensitiveTopics.check("I prefer metric units"))
        val m = MemoryManager(InMemoryMemoryRepository())
        val r = m.remember("I take medication for anxiety", MemoryCategory.PREFERENCE)
        check(r is MemoryManager.SaveResult.Rejected && "sensitive" in r.reason) { r.toString() }
        m.updateSettings(MemorySettings(includeSensitiveTopics = true))
        val saved = m.remember("I take medication for anxiety", MemoryCategory.PREFERENCE)
        check(saved is MemoryManager.SaveResult.Saved && saved.sensitiveTopic == "health") { saved.toString() }
    }

    T.test("errands: split lines, numbered lists and joined sentences") {
        eq(listOf("Research flights to Cape Town", "Remind me at 5pm to call Mom"), ErrandSplitter.split("1. Research flights to Cape Town\n2) Remind me at 5pm to call Mom"))
        eq(listOf("check the weather", "draft a reply to Sam", "save it as a note"), ErrandSplitter.split("check the weather and then draft a reply to Sam; save it as a note."))
        eq(listOf("just one job"), ErrandSplitter.split("just one job"))
    }

    T.test("windows voice: recognised text, silence and missing speech language are reported plainly") {
        fun r(out: String, err: String = "") = dev.ciel.windows.VoiceInput.parse(dev.ciel.windows.ShellResult(0, out, err))
        eq(dev.ciel.windows.VoiceInput.Result.Heard("open storage"), r("HEARD:open storage"))
        eq(dev.ciel.windows.VoiceInput.Result.Nothing, r("NOTHING"))
        val missing = r("ERROR:No recognizer of the required ID found.")
        check(missing is dev.ciel.windows.VoiceInput.Result.Unavailable && "speech language" in missing.reason) { missing.toString() }
        check(r("", "boom") is dev.ciel.windows.VoiceInput.Result.Unavailable)
        val script = dev.ciel.windows.VoiceInput.script(10, null)
        check("\$r.Recognize([TimeSpan]::FromSeconds(10))" in script && "§" !in script) { script }
    }
}

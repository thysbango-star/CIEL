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
    T.test("persona: reply length guidance; detailed by default asks for full sentences") {
        val d = dev.ciel.engine.PersonaSettings()
        eq(dev.ciel.engine.ReplyLength.DETAILED, d.replyLength)
        val p = dev.ciel.engine.CielPersona.systemPrompt(d, dev.ciel.engine.ReasoningMode.CONVERSE, true, emptyList(), "now", null, null)
        check(p.contains("complete sentences") && !p.contains("§LENGTH§"))
        val short = dev.ciel.engine.CielPersona.systemPrompt(d.copy(replyLength = dev.ciel.engine.ReplyLength.SHORT), dev.ciel.engine.ReasoningMode.STUDY, true, emptyList(), "now", null, null)
        check(short.contains("brief") && short.contains("quiz"))
    }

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

    T.test("images: OpenAI picture saved and verified; Ollama-only setups get a clear explanation") {
        val png = byteArrayOf(1, 2, 3, 4)
        val http = FakeTransport { req ->
            check(req.url == "https://api.openai.com/v1/images/generations" && req.headers["Authorization"] == "Bearer sk-test") { req.toString() }
            dev.ciel.core.http.HttpResponse(200, "{\"data\":[{\"b64_json\":\"" + java.util.Base64.getEncoder().encodeToString(png) + "\"}]}")
        }
        fun source(vararg c: dev.ciel.ai.ProviderConfig) = object : dev.ciel.engine.ProviderSource {
            override fun configs() = c.toList()
            override fun apiKey(providerId: String) = "sk-test"
        }
        val openai = dev.ciel.ai.ProviderConfig("openai:1", "OpenAI", dev.ciel.ai.ProtocolKind.OPENAI_CHAT_COMPLETIONS, "https://api.openai.com/v1", "gpt-5")
        val ollama = dev.ciel.ai.ProviderConfig("ollama:1", "Ollama", dev.ciel.ai.ProtocolKind.OPENAI_CHAT_COMPLETIONS, "http://localhost:11434/v1", "llama3")
        var saved: ByteArray? = null
        val store = object : dev.ciel.engine.ImageStore {
            override suspend fun saveImage(fileName: String, mimeType: String, bytes: ByteArray): String { saved = bytes; return "Pictures/Ciel/$fileName" }
        }
        val skill = dev.ciel.engine.ImageSkill(dev.ciel.engine.ImageGenerator(source(ollama, openai), http), store) { 42L }
        val out = skill.invoke("generate_image", json { "prompt" to "a crystal" }, skillCtx())
        check(out.success && "Pictures/Ciel/ciel-42.png" in out.content && saved.contentEquals(png)) { out.content }
        val none = dev.ciel.engine.ImageSkill(dev.ciel.engine.ImageGenerator(source(ollama), http), store).invoke("generate_image", json { "prompt" to "x" }, skillCtx())
        check(!none.success && "OpenAI or Google Gemini" in none.content) { none.content }
    }

    T.test("game progress: streaks, totals and achievements from verified runs; round-trips") {
        val recs = listOf(
            dev.ciel.game.RunRecord(at("2026-12-26", "10:00"), 3, 4, 10),
            dev.ciel.game.RunRecord(at("2026-12-27", "10:00"), 4, 4, 12),
            dev.ciel.game.RunRecord(at("2026-12-28", "10:00"), 2, 4, 5),
            dev.ciel.game.RunRecord(at("2026-12-30", "06:00"), 4, 4, 9),
        )
        val p = dev.ciel.game.ProgressTracker.compute(recs, now, zone)
        eq(3, p.bestStreakDays, "best"); eq(1, p.currentStreakDays, "current")
        eq(2, p.fullQueues); eq(13, p.tasksDone); eq(36, p.verifiedRuns)
        val ids = p.unlocked.map { it.id }
        check("first_run" in ids && "first_full" in ids && "streak_3" in ids && "streak_7" !in ids) { ids.toString() }
        eq(at("2026-12-27", "10:00"), p.achievements.first { it.id == "first_full" }.unlockedAt)
        eq(recs, dev.ciel.game.ProgressTracker.decode(dev.ciel.game.ProgressTracker.encode(recs)))
        eq(0, dev.ciel.game.ProgressTracker.compute(emptyList(), now, zone).runs)
    }

    T.test("sync: encrypted with the pairing code; wrong code refused; memories merge both ways; keys never travel") {
        val env = dev.ciel.memory.SyncCrypto.encrypt("123456", "hello")
        eq("hello", dev.ciel.memory.SyncCrypto.decrypt("123456", env))
        eq(null, dev.ciel.memory.SyncCrypto.decrypt("654321", env))
        check("hello" !in env)
        val phone = MemoryManager(InMemoryMemoryRepository()); val pc = MemoryManager(InMemoryMemoryRepository())
        phone.remember("User prefers metric units", MemoryCategory.PREFERENCE)
        pc.remember("Favourite game is Minecraft on the PC", MemoryCategory.GAME)
        val pcSync = dev.ciel.memory.MemorySync(pc)
        var lastBody = ""
        val http = FakeTransport { req ->
            lastBody = req.body ?: ""
            val reply = kotlinx.coroutines.runBlocking { pcSync.answer("123456", req.body ?: "") }
            if (reply == null) dev.ciel.core.http.HttpResponse(403, "") else dev.ciel.core.http.HttpResponse(200, reply)
        }
        val report = dev.ciel.memory.MemorySync(phone).syncWith(http, "192.168.1.20", "123456")
        eq(1, report.sent); eq(1, report.received)
        check("metric" !in lastBody) { "plain text on the wire" }
        check(phone.search("Minecraft").isNotEmpty() && pc.search("metric units").isNotEmpty())
        val wrong = throws<IllegalStateException> { kotlinx.coroutines.runBlocking { dev.ciel.memory.MemorySync(phone).syncWith(http, "192.168.1.20", "000000") } }
        check("pairing code" in (wrong.message ?: "")) { wrong.message ?: "" }
        eq("http://192.168.1.20:8765/ciel-sync", dev.ciel.memory.MemorySync.normalise("192.168.1.20"))
        throws<IllegalArgumentException> { dev.ciel.memory.MemorySync.normalise("example.com") }
    }
}

package dev.ciel.game

import dev.ciel.core.json.Json
import dev.ciel.core.json.json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One finished gameplay-manager run, as verified on screen. */
data class RunRecord(val at: Long, val tasksDone: Int, val tasksTotal: Int, val verifiedRuns: Int)

data class Achievement(val id: String, val title: String, val detail: String, val unlockedAt: Long?)

/** Totals, streak and achievements for one game, computed only from verified runs. */
data class GameProgress(
    val runs: Int,
    val fullQueues: Int,
    val tasksDone: Int,
    val verifiedRuns: Int,
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val achievements: List<Achievement>,
) {
    val unlocked get() = achievements.filter { it.unlockedAt != null }
}

object ProgressTracker {
    private data class Rule(val id: String, val title: String, val detail: String, val test: (List<RunRecord>, Int) -> Boolean)

    private val rules = listOf(
        Rule("first_run", "First run", "Finished a gameplay-manager run") { r, _ -> r.isNotEmpty() },
        Rule("first_full", "Clean sweep", "Every selected task done in one run") { r, _ -> r.any { it.tasksTotal > 0 && it.tasksDone == it.tasksTotal } },
        Rule("tasks_50", "Fifty done", "50 tasks completed") { r, _ -> r.sumOf { it.tasksDone } >= 50 },
        Rule("tasks_250", "Quarter thousand", "250 tasks completed") { r, _ -> r.sumOf { it.tasksDone } >= 250 },
        Rule("runs_100", "Hundred verified", "100 runs verified on screen") { r, _ -> r.sumOf { it.verifiedRuns } >= 100 },
        Rule("streak_3", "Three-day streak", "Played on 3 days in a row") { _, best -> best >= 3 },
        Rule("streak_7", "Week streak", "Played every day for a week") { _, best -> best >= 7 },
        Rule("streak_30", "Month streak", "Played every day for 30 days") { _, best -> best >= 30 },
    )

    fun compute(records: List<RunRecord>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): GameProgress {
        val sorted = records.sortedBy { it.at }
        val days = sorted.map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.distinct()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in days) { run = if (prev != null && d == prev.plusDays(1)) run + 1 else 1; best = maxOf(best, run); prev = d }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val current = if (prev != null && (prev == today || prev == today.minusDays(1))) run else 0
        // Unlock time = the first record at which the rule became true.
        val achievements = rules.map { rule ->
            var unlocked: Long? = null
            for (i in sorted.indices) {
                val upTo = sorted.subList(0, i + 1)
                if (rule.test(upTo, bestStreak(upTo, zone))) { unlocked = sorted[i].at; break }
            }
            Achievement(rule.id, rule.title, rule.detail, unlocked)
        }
        return GameProgress(sorted.size, sorted.count { it.tasksTotal > 0 && it.tasksDone == it.tasksTotal }, sorted.sumOf { it.tasksDone },
            sorted.sumOf { it.verifiedRuns }, current, best, achievements)
    }

    private fun bestStreak(records: List<RunRecord>, zone: ZoneId): Int {
        val days = records.map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.distinct().sorted()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in days) { run = if (prev != null && d == prev.plusDays(1)) run + 1 else 1; best = maxOf(best, run); prev = d }
        return best
    }

    fun encode(records: List<RunRecord>): String = json {
        "runs" to records.takeLast(2000).map { json { "at" to it.at; "done" to it.tasksDone; "total" to it.tasksTotal; "verified" to it.verifiedRuns } }
    }.toString()

    fun decode(text: String): List<RunRecord> = Json.parseOrNull(text)?.get("runs")?.array.orEmpty().mapNotNull {
        RunRecord(it["at"]?.long ?: return@mapNotNull null, it["done"]?.int ?: 0, it["total"]?.int ?: 0, it["verified"]?.int ?: 0)
    }
}

package dev.ciel.engine

import dev.ciel.ai.ToolSpec
import dev.ciel.core.json.JsonObject
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.reqStr
import dev.ciel.task.TaskResult
import dev.ciel.task.TaskManager

/** Splits "do A, then B; also C" or a numbered list into separate jobs. */
object ErrandSplitter {
    fun split(text: String): List<String> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val parts = if (lines.size > 1) lines else text.split(Regex("(?i);|\\band then\\b|\\bthen also\\b|\\band also\\b|\\balso,|\\bafter that\\b"))
        return parts.map { it.trim().trimStart('-', '•', '*').replace(Regex("^\\d+[.)]\\s*"), "").trim().trimEnd('.', ',').trim() }
            .filter { it.length >= 3 }
            .take(10)
    }
}

data class ErrandOutcome(val job: String, val success: Boolean, val summary: String)

/**
 * Runs several jobs one after another in the background, each through the full engine (so each
 * can use any skill), and reports every one as it finishes. One background task holds them all,
 * so the emergency stop and the Tasks screen cover them. Errands cannot start more errands.
 */
class ErrandRunner(
    private val engine: () -> CielEngine,
    private val tasks: TaskManager,
    /** Called as each job finishes, e.g. to post a notification. */
    private val onDone: (ErrandOutcome) -> Unit = {},
) {
    fun start(jobs: List<String>): String {
        val title = if (jobs.size == 1) jobs[0].take(60) else "${jobs.size} errands"
        return tasks.start(jobs.joinToString("; "), "errand", title = title) { handle ->
            handle.plan(jobs, "Every job attempted and reported")
            val results = mutableListOf<ErrandOutcome>()
            for ((i, job) in jobs.withIndex()) {
                if (!handle.checkpoint()) break
                handle.step("Errand ${i + 1}/${jobs.size}: $job")
                var final: String? = null; var failure: String? = null
                engine().respond(emptyList(), job, excludeTools = ERRAND_TOOLS).collect { ev ->
                    when (ev) {
                        is EngineEvent.Final -> final = ev.text
                        is EngineEvent.Failure -> failure = ev.message
                        else -> Unit
                    }
                }
                val ok = failure == null && final != null && !final!!.startsWith("Notice.")
                val outcome = ErrandOutcome(job, ok, (failure ?: final ?: "No answer.").take(600))
                results += outcome
                handle.markStepDone(i)
                if (!ok) handle.error("$job: ${outcome.summary.take(120)}")
                onDone(outcome)
            }
            val done = results.count { it.success }
            TaskResult(done == jobs.size,
                "$done of ${jobs.size} errands done.\n" + results.joinToString("\n") { (if (it.success) "✓ " else "✗ ") + it.job + " — " + it.summary.lineSequence().first().take(160) },
                false)
        }
    }

    companion object { val ERRAND_TOOLS = setOf("run_errands") }
}

class ErrandSkill(private val runner: ErrandRunner) : Skill {
    override val id = "errands"
    override val displayName = "Errands"
    override val description = "Hand Ciel several jobs at once; she works through them in the background and reports each."
    override val tools = listOf(
        ToolSpec("run_errands",
            "Start several independent jobs in the background (e.g. 'research flights to Cape Town', 'draft a reply to Sam', 'set a reminder for 5pm'). " +
                "Use when the user gives two or more separate jobs, or says to do something in the background. Each job is reported with a notification when done. " +
                "Tell the user they have started — never that they are finished.",
            Schema.obj(listOf("jobs"), "jobs" to Schema.str("One job per line, each a complete instruction"))),
    )

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome {
        val jobs = ErrandSplitter.split(args.reqStr("jobs"))
        if (jobs.isEmpty()) return ToolOutcome.fail("No jobs found. Give one job per line.")
        val id = runner.start(jobs)
        return ToolOutcome.ok("Started ${jobs.size} errand(s) in the background (task ${id.take(8)}): " + jobs.joinToString("; ") +
            ". Not finished yet — each is reported when done.")
    }
}

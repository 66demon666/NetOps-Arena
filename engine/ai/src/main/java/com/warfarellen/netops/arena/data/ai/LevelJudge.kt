package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.TopologyObjective
import org.json.JSONArray

/** Measures the real level (1..3) of generated tasks: the author model tends to label any long story "Senior". */
object LevelJudge {

    data class Item(val type: String, val title: String, val scenario: String, val output: String, val key: String)
    data class Verdict(val level: Int, val reason: String, val duplicate: Boolean = false)

    const val SYSTEM = "You are a strict examiner who grades how hard tasks for network engineers really are. Reply with JSON only."

    fun item(q: ChallengeQuestion) = Item(
        q.challengeType.name, q.title, q.scenario, q.cliOutput.orEmpty(),
        when {
            q.matchPairs.isNotEmpty() -> q.matchPairs.joinToString("; ") { (l, r) -> "$l = $r" }
            q.correctOrderIndices.isNotEmpty() -> q.correctOrderIndices.mapNotNull { q.options.getOrNull(it) }.joinToString(" -> ")
            q.topologyHops.isNotEmpty() -> q.topologyHops.joinToString(" -> ") { "${it.label} [${it.status.name}]" }
            else -> q.expectedAnswers.firstOrNull().orEmpty()
        }
    )

    fun prompt(items: List<Item>): String = buildString {
        appendLine("Find out how much reasoning every task really needs. Long stories, vendor names, scary words (cascade, SLA, change window) and exotic surroundings add NO difficulty.")
        appendLine("For every task fill these fields in this order:")
        appendLine("- core: the bare question without the story, at most 15 words.")
        appendLine("- shortcut: the one memorised fact, definition, standard order or textbook association (\"symptom X means cause Y\") that gives the key to someone who skips the story, for example \"EXSTART means MTU mismatch\" or a plain subnet calculation. Empty string only if no single fact is enough.")
        appendLine("- basic: true only if the shortcut is a definition, a standard order, a common command, a plain calculation, or the key is read directly from one line of the data. false if the solver must recognise a cause from symptoms or compare pieces of data.")
        appendLine("- facts: the separate pieces of the given data that are ALL necessary to reach the key (short list; leave out decoration).")
        appendLine("- interacting: true only if two causes, layers or protocols influence each other so that looking at one of them alone gives a wrong key, or if a wrong order of the asked actions would break the network.")
        appendLine("- sameAs: the number of an earlier task here that has practically the same core or key, otherwise 0.")
        items.forEachIndexed { i, t ->
            appendLine()
            appendLine("Task ${i + 1} (${t.type}): ${t.title}")
            appendLine(t.scenario.take(1500))
            if (t.output.isNotBlank()) appendLine("Output:\n${t.output.take(1500)}")
            appendLine("Key: ${t.key.take(700)}")
        }
        appendLine()
        append("""Reply JSON: {"tasks":[{"n":1,"core":"...","shortcut":"...","basic":true,"facts":["..."],"interacting":false,"sameAs":0}]} with one entry per task.""")
    }

    /** The judge describes the task, code derives the level: asked for a number directly, small models trust the story. */
    internal fun level(shortcut: String, basic: Boolean, facts: Int, interacting: Boolean): Int = when {
        basic && shortcut.isNotBlank() -> 1
        interacting && facts >= 2 -> 3
        shortcut.isNotBlank() || facts >= 2 -> 2
        else -> 1
    }

    /** Verdicts by task index; tasks the judge skipped are absent. */
    fun parse(raw: String, count: Int): Map<Int, Verdict> {
        // Models often return the bare array without the "tasks" wrapper.
        val from = raw.indexOf('[')
        val to = raw.lastIndexOf(']')
        if (from < 0 || to < from) return emptyMap()
        val arr = runCatching { JSONArray(raw.substring(from, to + 1)) }.getOrNull() ?: return emptyMap()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optInt("n") in 1..count && it.has("basic") }
            .associate { o ->
                val n = o.optInt("n")
                val shortcut = o.optString("shortcut").trim()
                val facts = o.optJSONArray("facts")?.length() ?: 0
                val level = level(shortcut, o.optBoolean("basic"), facts, o.optBoolean("interacting"))
                n - 1 to Verdict(
                    level,
                    if (shortcut.isNotEmpty()) "one known fact is enough: $shortcut" else "needs $facts facts" + if (o.optBoolean("interacting")) " that interact" else "",
                    duplicate = o.optInt("sameAs") in 1 until n
                )
            }
    }

    /** Asks the author to replace tasks of the wrong level, with the examiner's reasons. */
    fun replacementNote(level: Int, rejected: List<Pair<String, Verdict>>): String = buildString {
        appendLine()
        appendLine("An examiner rejected your previous tasks because their real level is not $level or they repeat each other:")
        rejected.forEach { (title, v) -> appendLine("- \"$title\": ${if (v.duplicate) "repeats another task" else "level ${v.level}"}; ${v.reason}") }
        appendLine("Write NEW tasks about different facts that really are level $level. The examiner accepts:")
        append(
            when (level) {
                1 -> "a task solved in one step: a definition, a standard order, a common command or one line of the data."
                2 -> "a task where the cause is recognised from symptoms or at least two pieces of the data are compared; a definition or a standard order is too easy."
                else -> "a task where at least two facts of the data influence each other, so that the textbook answer to either one alone is wrong. Put both facts into cliOutput."
            }
        )
    }
}

/** Generated tasks split by measured level; [others] keep their real difficulty and are used only when nothing fits. */
data class LeveledTasks(val fitting: List<ChallengeQuestion>, val others: List<ChallengeQuestion>)

/** Level of a topology task, measured by code: how many independent requirements the diagram has to meet. */
object TopologyLevel {
    fun requirements(o: TopologyObjective): Int = listOf(
        o.requiredReachablePairs.isNotEmpty(), o.forbiddenReachablePairs.isNotEmpty(), o.forbidCycles,
        o.minLinkDisjointPaths > 1, o.requiredIntermediateNodeId != null, o.maxPathCost != null,
        o.maxActiveLinks != null, o.requiredActiveLinkCountMin != null
    ).count { it } + o.requiredNodeConfigs.size

    private fun range(level: Int): IntRange = when (level) { 1 -> 1..2; 2 -> 2..4; else -> 4..Int.MAX_VALUE }

    /** The requested level when the task fits it, otherwise the level it really has. */
    fun actual(o: TopologyObjective, requested: Int): Int {
        val n = requirements(o)
        return if (n in range(requested)) requested else when { n <= 2 -> 1; n <= 4 -> 2; else -> 3 }
    }

    fun problem(o: TopologyObjective, requested: Int): String? =
        if (actual(o, requested) == requested) null
        else "the objective has ${requirements(o)} requirements, but this level needs " + when (requested) {
            1 -> "1-2"; 2 -> "2-4"; else -> "at least 4"
        }
}

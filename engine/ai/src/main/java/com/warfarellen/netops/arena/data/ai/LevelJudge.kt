package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.TopologyObjective
import org.json.JSONArray

/** Measures the real level (1..3) of generated tasks: the author model tends to label any long story "Senior". */
object LevelJudge {

    data class Item(val type: String, val title: String, val scenario: String, val output: String, val key: String)
    data class Verdict(val level: Int, val reason: String, val duplicate: Boolean = false)

    fun item(q: ChallengeQuestion) = Item(
        q.challengeType.name, q.title, q.scenario, q.cliOutput.orEmpty(),
        when {
            q.matchPairs.isNotEmpty() -> q.matchPairs.joinToString("; ") { (l, r) -> "$l = $r" }
            q.correctOrderIndices.isNotEmpty() -> q.correctOrderIndices.mapNotNull { q.options.getOrNull(it) }.joinToString(" -> ")
            q.topologyHops.isNotEmpty() -> q.topologyHops.joinToString(" -> ") { "${it.label} [${it.status.name}]" }
            else -> q.expectedAnswers.firstOrNull().orEmpty()
        }
    )

    fun prompt(items: List<Item>): String = AiPrompt.LEVEL_JUDGE.text(
        "tasks" to items.mapIndexed { i, t ->
            listOfNotNull(
                "Task ${i + 1} (${t.type}): ${t.title}",
                t.scenario.take(1500),
                t.output.takeIf { it.isNotBlank() }?.let { "Output:\n${it.take(1500)}" },
                "Key: ${t.key.take(700)}"
            ).joinToString("\n")
        }.joinToString("\n\n")
    )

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
    fun replacementNote(level: Int, rejected: List<Pair<String, Verdict>>): String = "\n" + AiPrompt.LEVEL_REPLACE.text(
        "level" to level,
        "rejected" to rejected.joinToString("\n") { (title, v) -> "- \"$title\": ${if (v.duplicate) "repeats another task" else "level ${v.level}"}; ${v.reason}" },
        "junior" to (level == 1), "middle" to (level == 2), "senior" to (level >= 3)
    )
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

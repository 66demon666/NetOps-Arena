package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Independent-solver check for tasks the app grades by an answer key. The solver sees the task WITHOUT the key;
 * a mismatch means the author's key (or the task) is probably wrong. Pure functions: prompts, parsing, comparison.
 */
object QuizSolver {
    /** Types a solver can check (SUBNET_CALC answers come from the engine, TOPOLOGY_BUILD is checked by code). */
    fun canSolve(q: ChallengeQuestion): Boolean = when (q.challengeType) {
        ChallengeType.EXACT_INPUT -> q.expectedAnswers.isNotEmpty() && !q.id.startsWith("gen_ai_calc_")
        ChallengeType.ORDERED_SEQUENCE -> q.options.size >= 3 && q.correctOrderIndices.size == q.options.size
        ChallengeType.MATCH_PAIRS -> q.matchPairs.size >= 2
        ChallengeType.TOPOLOGY_FAULT_TAP -> q.topologyHops.size >= 3 && q.faultHopIndex in q.topologyHops.indices
        else -> false
    }

    /** The task text as the solver sees it: never the answer key. */
    fun userPrompt(q: ChallengeQuestion, rightsOrder: List<Int> = q.matchPairs.indices.toList()): String {
        val type = q.challengeType
        return AiPrompt.QUIZ_SOLVER.text(
            "title" to q.title,
            "scenario" to q.scenario,
            "output" to q.cliOutput,
            "answer_format" to q.inputHint,
            "steps" to if (type == ChallengeType.ORDERED_SEQUENCE) q.options.mapIndexed { i, s -> "$i. $s" }.joinToString("\n") else "",
            "left" to if (type == ChallengeType.MATCH_PAIRS) q.matchPairs.mapIndexed { i, p -> "L$i. ${p.first}" }.joinToString("\n") else "",
            "right" to if (type == ChallengeType.MATCH_PAIRS) rightsOrder.mapIndexed { pos, src -> "R$pos. ${q.matchPairs[src].second}" }.joinToString("\n") else "",
            "hops" to if (type == ChallengeType.TOPOLOGY_FAULT_TAP) q.topologyHops.mapIndexed { i, h -> "$i. ${h.label} (${h.role}) status: ${h.status}" }.joinToString("\n") else ""
        )
    }

    /** Answers to a set of tasks, by index of the task. An answer without any of the known fields does not count. */
    fun parseSet(raw: String, count: Int): Map<Int, String> {
        val list = runCatching { JSONObject(raw) }.getOrNull()?.optJSONArray("answers") ?: return emptyMap()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { o -> o.optInt("task") in 1..count && listOf("answer", "order", "pairs", "faultHop").any { !o.isNull(it) } }
            .associate { it.optInt("task") - 1 to it.toString() }
    }

    /** True when the solver's [raw] reply agrees with the key of [q]. [rightsOrder] is the order of rights shown to the solver. */
    fun agrees(q: ChallengeQuestion, raw: String, rightsOrder: List<Int> = q.matchPairs.indices.toList()): Boolean {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        return when (q.challengeType) {
            ChallengeType.EXACT_INPUT -> {
                val a = json.optString("answer")
                a.isNotBlank() && QuizVerifier.matches(a, q.expectedAnswers)
            }
            ChallengeType.ORDERED_SEQUENCE -> ints(json.optJSONArray("order")) == q.correctOrderIndices
            ChallengeType.MATCH_PAIRS -> {
                val arr = json.optJSONArray("pairs") ?: return false
                val solved = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                    .associate { it.optInt("left", -1) to it.optInt("right", -1) }
                // R<pos> shows pair rightsOrder[pos]; the key says left i matches the right of pair i.
                q.matchPairs.indices.all { i -> solved[i]?.let { pos -> rightsOrder.getOrNull(pos) } == i }
            }
            ChallengeType.TOPOLOGY_FAULT_TAP -> json.optInt("faultHop", -1) == q.faultHopIndex
            else -> true
        }
    }

    private fun ints(a: JSONArray?): List<Int> = if (a == null) emptyList() else (0 until a.length()).map { a.optInt(it, -1) }
}

/** Extra passes of the DEEP quiz pipeline: a director that plans the set before writing, and a critic that reviews each task. */
object QuizDeepPrompts {
    fun directorPrompt(count: Int, focus: String, levelRules: String?, playerContext: String, avoidTitles: List<String>): String = AiPrompt.QUIZ_DIRECTOR.text(
        "count" to count, "topic" to focus, "level_rules" to levelRules, "player" to playerContext, "avoid" to avoidTitles.take(40).joinToString(" | ")
    )

    /** Turns the parsed director reply into text lines for the author prompt; empty when the plan is unusable. */
    fun planLines(raw: String): List<String> {
        val arr = runCatching { JSONObject(raw).optJSONArray("plan") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("skill").isNotBlank() }
            .mapIndexed { i, o ->
                "Task ${i + 1}: type ${o.optString("type")}; tests: ${o.optString("skill")}; genre: ${o.optString("genre")}; trap: ${o.optString("trap")}"
            }
    }

    fun criticPrompt(q: ChallengeQuestion, levelNumber: Int?): String = AiPrompt.QUIZ_CRITIC.text(
        "level" to (levelNumber ?: "any"), "title" to q.title, "scenario" to q.scenario, "output" to q.cliOutput, "hint" to q.inputHint,
        "options" to q.options.joinToString(" | "), "explanation" to q.postMortem, "key" to q.expectedAnswers.joinToString(" | ")
    )

    /** A task is dropped when the critic found a leak or an ambiguity; an unreadable reply keeps it. */
    fun criticAccepts(raw: String): Boolean {
        val j = runCatching { JSONObject(raw) }.getOrNull() ?: return true
        return !j.optBoolean("leaksAnswer", false) && !j.optBoolean("ambiguous", false)
    }
}

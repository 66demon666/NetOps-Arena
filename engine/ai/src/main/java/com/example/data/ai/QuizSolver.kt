package com.example.data.ai

import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Independent-solver check for tasks the app grades by an answer key. The solver sees the task WITHOUT the key;
 * a mismatch means the author's key (or the task) is probably wrong. Pure functions: prompts, parsing, comparison.
 */
object QuizSolver {
    const val SYSTEM = "You are a network engineer. Solve the task independently and reply with the JSON asked for. No explanations."

    /** Types a solver can check (SUBNET_CALC answers come from the engine, TOPOLOGY_BUILD is checked by code). */
    fun canSolve(q: ChallengeQuestion): Boolean = when (q.challengeType) {
        ChallengeType.EXACT_INPUT -> q.expectedAnswers.isNotEmpty() && !q.id.startsWith("gen_ai_calc_")
        ChallengeType.ORDERED_SEQUENCE -> q.options.size >= 3 && q.correctOrderIndices.size == q.options.size
        ChallengeType.MATCH_PAIRS -> q.matchPairs.size >= 2
        ChallengeType.TOPOLOGY_FAULT_TAP -> q.topologyHops.size >= 3 && q.faultHopIndex in q.topologyHops.indices
        else -> false
    }

    /** The task text as the solver sees it: never the answer key. */
    fun userPrompt(q: ChallengeQuestion, rightsOrder: List<Int> = q.matchPairs.indices.toList()): String = buildString {
        appendLine("Task: ${q.title}")
        appendLine(q.scenario)
        q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("Output:\n$it") }
        when (q.challengeType) {
            ChallengeType.EXACT_INPUT -> {
                if (q.inputHint.isNotBlank()) appendLine("Answer format: ${q.inputHint}")
                append("""Reply JSON: {"answer": "the single exact answer"}""")
            }
            ChallengeType.ORDERED_SEQUENCE -> {
                appendLine("Steps (numbered from 0, in arbitrary order):")
                q.options.forEachIndexed { i, s -> appendLine("$i. $s") }
                append("""Reply JSON: {"order": [step numbers in the correct order]}""")
            }
            ChallengeType.MATCH_PAIRS -> {
                appendLine("Left items:")
                q.matchPairs.forEachIndexed { i, p -> appendLine("L$i. ${p.first}") }
                appendLine("Right items:")
                rightsOrder.forEachIndexed { pos, src -> appendLine("R$pos. ${q.matchPairs[src].second}") }
                append("""Reply JSON: {"pairs": [{"left": left number, "right": right number}]} (one right item for each left item)""")
            }
            ChallengeType.TOPOLOGY_FAULT_TAP -> {
                appendLine("Hops of the path (numbered from 0):")
                q.topologyHops.forEachIndexed { i, h -> appendLine("$i. ${h.label} (${h.role}) status: ${h.status}") }
                append("""Reply JSON: {"faultHop": number of the faulty hop}""")
            }
            else -> Unit
        }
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
    const val DIRECTOR_SYSTEM =
        "You are the editor of a network-engineering task bank. You plan a set of tasks; you do not write them. Reply with JSON only."

    fun directorPrompt(count: Int, focus: String, levelRules: String?, playerContext: String, avoidTitles: List<String>): String = buildString {
        appendLine("Plan $count tasks on the starting topic \"$focus\".")
        levelRules?.let { appendLine("Level rules:\n$it") }
        appendLine("Player context: $playerContext")
        if (avoidTitles.isNotEmpty()) appendLine("Do not repeat: ${avoidTitles.take(40).joinToString(" | ")}.")
        appendLine("Every task must test a different fact or skill, use a different genre, and (for 3+ tasks) at least two task types.")
        appendLine("Allowed types: EXACT_INPUT, ORDERED_SEQUENCE, MATCH_PAIRS, TOPOLOGY_FAULT_TAP, SUBNET_CALC.")
        append("""Reply JSON: {"plan":[{"type":"...","skill":"what exactly is tested","genre":"situation","trap":"the typical mistake the task must expose"}]}""")
    }

    /** Turns the parsed director reply into text lines for the author prompt; empty when the plan is unusable. */
    fun planLines(raw: String): List<String> {
        val arr = runCatching { JSONObject(raw).optJSONArray("plan") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("skill").isNotBlank() }
            .mapIndexed { i, o ->
                "Task ${i + 1}: type ${o.optString("type")}; tests: ${o.optString("skill")}; genre: ${o.optString("genre")}; trap: ${o.optString("trap")}"
            }
    }

    const val CRITIC_SYSTEM = "You are a strict reviewer of training tasks for network engineers. Reply with JSON only."

    fun criticPrompt(q: ChallengeQuestion, levelNumber: Int?): String = buildString {
        appendLine("Review this task. Intended difficulty: ${levelNumber ?: "any"} (1 junior, 2 middle, 3 senior).")
        appendLine("Title: ${q.title}")
        appendLine("Scenario: ${q.scenario}")
        q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("Output:\n$it") }
        if (q.inputHint.isNotBlank()) appendLine("Input hint: ${q.inputHint}")
        if (q.options.isNotEmpty()) appendLine("Options: ${q.options.joinToString(" | ")}")
        appendLine("Post-mortem: ${q.postMortem}")
        appendLine("Answer key: ${q.expectedAnswers.joinToString(" | ")}")
        append(
            """Reply JSON: {"leaksAnswer": true if the scenario, output, hint or title gives the answer away,
            |"ambiguous": true if a correct answer other than the key is possible or the statement is unclear,
            |"levelOk": true if the difficulty fits the intended level, "reason": "one sentence"}""".trimMargin()
        )
    }

    /** A task is dropped when the critic found a leak or an ambiguity; an unreadable reply keeps it. */
    fun criticAccepts(raw: String): Boolean {
        val j = runCatching { JSONObject(raw) }.getOrNull() ?: return true
        return !j.optBoolean("leaksAnswer", false) && !j.optBoolean("ambiguous", false)
    }
}

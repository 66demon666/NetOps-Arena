package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject

/** Independent check of a live incident: did the engineer's own changes remove the hidden root cause? */
object IncidentJudge {
    fun prompt(hiddenState: String, engineerMessages: List<String>, lastOutput: String): String = AiPrompt.INCIDENT_JUDGE.text(
        "hidden_cause" to hiddenState,
        "actions" to engineerMessages.takeLast(30).mapIndexed { i, m -> "${i + 1}. ${m.take(400)}" }.joinToString("\n"),
        "output" to lastOutput.take(600)
    )

    /** null when the judge's reply cannot be read. */
    fun parse(raw: String): Boolean? {
        val j = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return if (j.has("fixed")) j.optBoolean("fixed") else null
    }
}

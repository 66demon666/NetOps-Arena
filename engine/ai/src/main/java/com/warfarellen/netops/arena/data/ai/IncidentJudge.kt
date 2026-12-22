package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject

/** Independent check of a live incident: did the engineer's own changes remove the hidden root cause? */
object IncidentJudge {
    const val SYSTEM = "You are a strict network-incident judge. You never play the network, you only judge. Reply with JSON only."

    fun prompt(hiddenState: String, engineerMessages: List<String>, lastOutput: String): String = buildString {
        appendLine("Hidden truth of the incident (the engineer has not seen it): $hiddenState")
        appendLine("Everything the engineer did, oldest first (commands and diagram edits):")
        engineerMessages.takeLast(30).forEachIndexed { i, m -> appendLine("${i + 1}. ${m.take(400)}") }
        appendLine("Last network output: ${lastOutput.take(600)}")
        appendLine("Question: did the engineer's OWN configuration change or diagram edit remove the root cause (not only read commands, not a guess in a ticket)?")
        append("""Reply JSON: {"fixed": true|false, "reason": "one sentence"}""")
    }

    /** null when the judge's reply cannot be read. */
    fun parse(raw: String): Boolean? {
        val j = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return if (j.has("fixed")) j.optBoolean("fixed") else null
    }
}

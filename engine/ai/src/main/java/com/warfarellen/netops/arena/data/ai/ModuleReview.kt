package com.warfarellen.netops.arena.data.ai

import org.json.JSONArray
import org.json.JSONObject

/** The check of the tasks of a lesson: the reviewer names only what has to change, and code puts it in. */
internal object ModuleReview {
    /** The [module] as the reviewer sees it: without line breaks, every question under its number. */
    fun numbered(module: JSONObject): String {
        val questions = JSONArray()
        questionsOf(module).forEachIndexed { i, q ->
            val shown = JSONObject().put("n", i + 1)
            q.keys().forEach { if (it != "id" && it != "n") shown.put(it, q.get(it)) }
            questions.put(shown)
        }
        return JSONObject().put("topic", module.optJSONObject("topic")?.optString("titleRu").orEmpty()).put("questions", questions)
            .apply { module.optJSONObject("anatomyEmbed")?.let { put("anatomyEmbed", it) } }.toString()
    }

    /**
     * [module] with the corrections of [reply], or null when there are none. A correction that would make its question
     * unusable is skipped. The player's own version of the prompt may still ask for the whole module.
     */
    fun corrected(module: JSONObject, reply: String): JSONObject? {
        val answer = runCatching { JSONObject(reply) }.getOrNull() ?: return null
        if (!answer.has("fixes")) return answer.takeIf { it.optJSONArray("questions") != null }
        val questions = questionsOf(module).toMutableList()
        var changed = false
        val fixes = answer.optJSONArray("fixes") ?: JSONArray()
        for (i in 0 until fixes.length()) {
            val fix = fixes.optJSONObject(i) ?: continue
            val index = fix.optInt("n") - 1
            val change = fix.optJSONObject("change") ?: continue
            val old = questions.getOrNull(index) ?: continue
            val fixed = JSONObject(old.toString())
            // The place and the number of a question are not the reviewer's to change.
            change.keys().forEach { if (it !in KEPT && !change.isNull(it)) fixed.put(it, change.get(it)) }
            if (!isUsable(fixed)) continue
            questions[index] = fixed
            changed = true
        }
        val result = JSONObject(module.toString()).put("questions", JSONArray(questions))
        answer.optJSONObject("anatomyEmbed")?.takeIf { it.length() > 0 && module.optJSONObject("anatomyEmbed") != null }?.let {
            result.put("anatomyEmbed", it)
            changed = true
        }
        return result.takeIf { changed }
    }

    private val KEPT = setOf("id", "n", "section")

    private fun questionsOf(module: JSONObject): List<JSONObject> =
        module.optJSONArray("questions")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

    private fun isUsable(question: JSONObject): Boolean = CurriculumTransfer.parseCurriculumPackJson(
        JSONObject().put("topic", JSONObject().put("titleRu", "T")).put("questions", JSONArray().put(question)).toString()
    ).getOrNull()?.questions?.size == 1
}

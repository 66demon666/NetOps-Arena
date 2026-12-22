package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.data.ai.DesignReview
import org.json.JSONArray
import org.json.JSONObject

/** JSON codecs for AI results kept in the persistent cache (AiConfigStore.readCache/writeCache). */
object AiResultCodec {
    const val CHAT = "assistant_chat"
    const val MODELS_PREFIX = "models_"
    const val REVIEWS = "design_reviews"
    private const val MAX_CHAT = 60
    private const val MAX_REVIEWS = 12

    fun encodeChat(messages: List<ChatMessage>): String = JSONArray().apply {
        messages.takeLast(MAX_CHAT).forEach { m ->
            put(JSONObject().apply {
                put("id", m.id)
                put("u", m.fromUser)
                put("t", m.text)
                put("e", m.isError)
                put("applied", JSONArray(m.appliedActions.toList()))
                put("actions", JSONArray().apply {
                    m.actions.forEach { a -> put(JSONObject().put("tool", a.tool).put("label", a.label).put("args", a.args)) }
                })
            })
        }
    }.toString()

    fun decodeChat(raw: String): List<ChatMessage> = runCatching {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val acts = o.optJSONArray("actions") ?: JSONArray()
            val applied = o.optJSONArray("applied") ?: JSONArray()
            ChatMessage(
                id = o.optLong("id"),
                fromUser = o.optBoolean("u"),
                text = o.optString("t"),
                isError = o.optBoolean("e"),
                appliedActions = (0 until applied.length()).map { applied.optInt(it) }.toSet(),
                actions = (0 until acts.length()).mapNotNull { j ->
                    acts.optJSONObject(j)?.let { a ->
                        AssistantAction(a.optString("tool"), a.optString("label"), a.optJSONObject("args") ?: JSONObject())
                    }
                }
            )
        }
    }.getOrDefault(emptyList())

    /** Cache key of a model list: provider + a short hash of the key (the key itself is never stored here). */
    fun modelsKey(provider: String, apiKey: String): String =
        MODELS_PREFIX + provider + "_" + Integer.toHexString(apiKey.trim().hashCode())

    fun encodeModels(models: List<String>, atMillis: Long): String =
        JSONObject().put("at", atMillis).put("models", JSONArray(models)).toString()

    fun decodeModels(raw: String): Pair<Long, List<String>>? = runCatching {
        if (raw.isBlank()) return null
        val o = JSONObject(raw)
        val arr = o.getJSONArray("models")
        o.optLong("at") to (0 until arr.length()).map { arr.getString(it) }
    }.getOrNull()

    fun reviewKey(graphJson: String, requirements: String, level: String): String =
        Integer.toHexString("$graphJson|${requirements.trim()}|$level".hashCode())

    fun findReview(raw: String, key: String): DesignReview? = runCatching {
        if (raw.isBlank()) return null
        val o = JSONObject(raw).optJSONObject(key) ?: return null
        decodeReview(o)
    }.getOrNull()

    fun putReview(raw: String, key: String, review: DesignReview): String {
        val root = runCatching { if (raw.isBlank()) JSONObject() else JSONObject(raw) }.getOrDefault(JSONObject())
        root.put(key, encodeReview(review).put("at", System.currentTimeMillis()))
        // Keep only the newest reviews.
        val keys = root.keys().asSequence().toList()
        if (keys.size > MAX_REVIEWS) {
            keys.sortedBy { root.optJSONObject(it)?.optLong("at") ?: 0L }
                .take(keys.size - MAX_REVIEWS)
                .forEach { root.remove(it) }
        }
        return root.toString()
    }

    private fun encodeReview(r: DesignReview): JSONObject = JSONObject().apply {
        put("score", r.score)
        put("verdict", r.verdict)
        put("risks", JSONArray(r.risks))
        put("improvements", JSONArray(r.improvements))
        put("criteria", JSONArray().apply {
            r.criteria.forEach { c -> put(JSONObject().put("name", c.name).put("score", c.score).put("comment", c.comment)) }
        })
    }

    private fun decodeReview(o: JSONObject): DesignReview {
        fun list(name: String): List<String> = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val crit = o.optJSONArray("criteria") ?: JSONArray()
        return DesignReview(
            score = o.optInt("score"),
            verdict = o.optString("verdict"),
            criteria = (0 until crit.length()).mapNotNull { i ->
                crit.optJSONObject(i)?.let { DesignReview.Criterion(it.optString("name"), it.optInt("score"), it.optString("comment")) }
            },
            risks = list("risks"),
            improvements = list("improvements")
        )
    }
}

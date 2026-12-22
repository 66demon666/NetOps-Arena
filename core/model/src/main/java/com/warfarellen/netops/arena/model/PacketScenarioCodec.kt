package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON form of [PacketScenario]: what the AI returns and what is stored for custom tasks.
 * Parsing never trusts the model: [PacketScenarioGuard] repairs and checks the result before it is used.
 */
object PacketScenarioCodec {

    fun encode(s: PacketScenario): JSONObject = JSONObject()
        .put("id", s.id).put("title", s.titleRu).put("task", s.taskRu)
        .put("layers", JSONArray(s.layers.map(::encodeLayer)))
        .put("distractors", JSONArray(s.distractors.map(::encodeLayer)))

    fun encodeAll(list: List<PacketScenario>): String = JSONArray(list.map(::encode)).toString()

    fun decodeAll(raw: String): List<PacketScenario> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::decode) }
    }

    fun decode(o: JSONObject): PacketScenario? {
        val layers = o.optJSONArray("layers").objects().mapNotNull(::decodeLayer)
        val distractors = o.optJSONArray("distractors").objects().mapNotNull(::decodeLayer)
        val id = o.optString("id").trim()
        if (id.isEmpty() || layers.isEmpty()) return null
        return PacketScenario(id, o.optString("title").trim(), o.optString("task").trim(), layers, distractors)
    }

    private fun encodeLayer(l: BuilderLayer): JSONObject = JSONObject()
        .put("id", l.id).put("name", l.name).put("role", l.roleRu).put("whyNot", l.whyNotRu)
        .put("fields", JSONArray(l.fields.map { f ->
            JSONObject().put("id", f.id).put("name", f.nameRu).put("options", JSONArray(f.options))
                .put("correct", f.correct).put("why", f.whyRu)
        }))

    private fun decodeLayer(o: JSONObject): BuilderLayer? {
        val id = o.optString("id").trim().lowercase()
        val name = o.optString("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null
        val fields = o.optJSONArray("fields").objects().mapNotNull { f ->
            val fid = f.optString("id").trim()
            val opts = f.optJSONArray("options")?.let { a -> (0 until a.length()).map { a.optString(it).trim() } }.orEmpty()
            if (fid.isEmpty() || opts.isEmpty()) null
            else BuilderField(fid, f.optString("name").trim().ifEmpty { fid }, opts, f.optString("correct").trim(), f.optString("why").trim())
        }
        return BuilderLayer(id, name, o.optString("role").trim(), fields, o.optString("whyNot").trim())
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

/**
 * Code-side truth for AI-written packet tasks. The model picks the situation, the layers and the wording; protocol facts
 * (EtherType, IP protocol number, well-known ports) come from this table and silently override the model.
 */
object PacketScenarioGuard {

    private val ethertypeByNext = mapOf("ip4" to "0x0800", "ip6" to "0x86DD", "arp" to "0x0806")
    private val ipProtoByNext = mapOf("tcp" to "6", "udp" to "17", "icmp" to "1")
    private val ip6NextByNext = mapOf("tcp" to "6", "udp" to "17", "icmp6" to "58")
    private val portByApp = mapOf("http" to "80", "tls" to "443", "https" to "443", "dns" to "53", "ntp" to "123", "ssh" to "22", "dhcp" to "67")
    private val portDecoys = listOf("21", "22", "25", "53", "67", "80", "110", "123", "443", "8080")

    /** Replaces model-written values of facts the table knows; adds the right value to the options when it is missing. */
    fun repair(s: PacketScenario): PacketScenario {
        val layers = s.layers.mapIndexed { i, layer ->
            val next = s.layers.getOrNull(i + 1)?.id
            layer.copy(fields = layer.fields.map { f -> fixField(layer, f, next) })
        }
        return s.copy(layers = layers)
    }

    private fun fixField(layer: BuilderLayer, f: BuilderField, next: String?): BuilderField {
        val truth = when {
            layer.id == "eth" && f.id == "ethertype" -> ethertypeByNext[next]
            layer.id == "ip4" && f.id == "protocol" -> ipProtoByNext[next]
            layer.id == "ip6" && f.id in setOf("nexthdr", "next_header", "protocol") -> ip6NextByNext[next]
            (layer.id == "tcp" || layer.id == "udp") && f.id == "dport" -> next?.let { portByApp[it] }
            else -> null
        } ?: return f
        // DHCP goes both ways: 67 towards the server, 68 towards the client. Both are facts, the task decides which.
        if (next == "dhcp" && f.correct == "68" && "68" in f.options) return f
        if (f.correct == truth && truth in f.options) return f
        val decoys = f.options.filter { it != truth }.distinct().ifEmpty { portDecoys.filter { it != truth }.take(2) }
        return f.copy(correct = truth, options = (decoys.take(2) + truth).distinct())
    }

    /** Structural problems (empty list = the task can be played). Run after [repair]. */
    fun problems(s: PacketScenario): List<String> = buildList {
        if (s.id.isBlank() || s.titleRu.isBlank() || s.taskRu.isBlank()) add("id, title and task must be filled")
        if (s.layers.size !in 3..7) add("the packet needs 3-7 layers, got ${s.layers.size}")
        if (s.layers.map { it.id }.toSet().size != s.layers.size) add("layer ids must be unique")
        if (s.distractors.size !in 1..3) add("1-3 distractor layers are required, got ${s.distractors.size}")
        s.distractors.forEach { d ->
            if (d.id in s.layers.map { it.id }) add("distractor ${d.id} has the same id as a real layer")
            if (d.fields.isNotEmpty()) add("distractor ${d.id} must have no fields")
            if (d.whyNotRu.isBlank()) add("distractor ${d.id} needs whyNot")
        }
        if (s.layers.sumOf { it.fields.size } < 2) add("at least 2 fields are needed in total")
        s.layers.forEach { l ->
            if (l.roleRu.isBlank() && l.fields.isNotEmpty()) add("layer ${l.id} with fields needs a role")
            if (l.fields.size > 2) add("layer ${l.id} has more than 2 fields")
            l.fields.forEach { f ->
                if (f.options.size !in 2..4 || f.options.toSet().size != f.options.size) add("field ${l.id}.${f.id}: 2-4 distinct options required")
                if (f.correct !in f.options) add("field ${l.id}.${f.id}: correct value must be one of the options")
                if (f.whyRu.isBlank()) add("field ${l.id}.${f.id}: why is empty")
            }
        }
    }
}

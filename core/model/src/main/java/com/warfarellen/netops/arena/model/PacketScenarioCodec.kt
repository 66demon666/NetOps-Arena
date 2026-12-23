package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON form of [PacketScenario]: what the AI returns and what is stored for custom tasks.
 * Parsing never trusts the model: [PacketScenarioGuard] repairs and checks the result before it is used.
 */
object PacketScenarioCodec {

    fun encode(s: PacketScenario): JSONObject = JSONObject()
        .put("id", s.id).put("title", s.titleRu).put("task", s.taskRu).put("spec", JSONArray(s.spec))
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
        val spec = o.optJSONArray("spec").strings()
        return PacketScenario(id, o.optString("title").trim(), o.optString("task").trim(), layers, distractors, spec)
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
            val opts = f.optJSONArray("options").strings()
            if (fid.isEmpty()) null
            else BuilderField(fid, f.optString("name").trim().ifEmpty { fid }, opts, f.optString("correct").trim(), f.optString("why").trim())
        }
        return BuilderLayer(id, name, o.optString("role").trim(), fields, o.optString("whyNot").trim())
    }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it).trim() }.filter { it.isNotEmpty() }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

/**
 * Code-side truth for AI-written packet tasks. The model picks the situation, the layers and the wording; protocol facts
 * (EtherType, IP protocol number, well-known ports) come from this table and silently override the model.
 */
object PacketScenarioGuard {

    private val ethertypeByNext = mapOf("ip4" to "0x0800", "ip6" to "0x86DD", "arp" to "0x0806", "vlan" to "0x8100", "mpls" to "0x8847")
    private val ipProtoByNext = mapOf("tcp" to "6", "udp" to "17", "icmp" to "1")
    private val ip6NextByNext = mapOf("tcp" to "6", "udp" to "17", "icmp6" to "58")
    private val portByApp = mapOf("http" to "80", "tls" to "443", "https" to "443", "dns" to "53", "ntp" to "123", "ssh" to "22", "dhcp" to "67", "vxlan" to "4789")
    private val portDecoys = listOf("21", "22", "25", "53", "67", "80", "110", "123", "443", "8080")

    /** Replaces model-written values of facts the table knows; adds the right value to the options when it is missing. */
    fun repair(scenario: PacketScenario): PacketScenario {
        val s = scenario.copy(layers = numberRepeated(scenario.layers))
        val layers = s.layers.mapIndexed { i, layer ->
            val next = s.layers.getOrNull(i + 1)?.id?.let(PacketHeaders::protocol)
            layer.copy(fields = layer.fields.map { f -> fixField(layer, f, next, brief(s)) })
        }
        return stateUnknownValues(s.copy(layers = layers))
    }

    /** A typed value the brief forgot to give goes into the brief: the learner could not find it out otherwise. */
    private fun stateUnknownValues(s: PacketScenario): PacketScenario {
        val brief = brief(s)
        val missing = PacketBuilder.cells(s).mapNotNull { c ->
            c.cell.field?.takeIf { it.options.isEmpty() && FieldFormat.fits(c.cell, it.correct) && !canBeFound(c.cell, it, brief) }
                ?.let { "${c.layer.name}, ${c.cell.name}: ${it.correct}" }
        }
        return s.copy(spec = s.spec + missing)
    }

    /** A tunnel carries a second Ethernet or IP header; models give it the same id as the outer one. */
    private fun numberRepeated(layers: List<BuilderLayer>): List<BuilderLayer> {
        val seen = mutableMapOf<String, Int>()
        return layers.map { l ->
            val count = (seen[l.id] ?: 0) + 1
            seen[l.id] = count
            if (count == 1) l else l.copy(id = "${l.id}_$count")
        }
    }

    private fun brief(s: PacketScenario) = (listOf(s.taskRu) + s.spec).joinToString("\n")

    private fun fixField(layer: BuilderLayer, f: BuilderField, next: String?, brief: String): BuilderField {
        val id = PacketHeaders.protocol(layer.id)
        val truth = when {
            (id == "eth" || id == "vlan") && f.id == "ethertype" -> ethertypeByNext[next]
            id == "ip4" && f.id == "protocol" -> ipProtoByNext[next]
            id == "ip6" && f.id in setOf("nexthdr", "next_header", "protocol") -> ip6NextByNext[next]
            (id == "tcp" || id == "udp") && f.id == "dport" -> next?.let { portByApp[it] }
            else -> null
        } ?: return f
        // DHCP goes both ways: 67 towards the server, 68 towards the client. Both are facts, the task decides which.
        if (next == "dhcp" && f.correct == "68" && "68" in f.options) return f
        // A port the brief names wins over the well-known one: replies go to the client's port, a service may listen elsewhere.
        if (f.id == "dport" && Regex("(?<!\\d)${Regex.escape(f.correct)}(?!\\d)").containsMatchIn(brief)) return f
        if (f.options.isEmpty()) return f.copy(correct = truth)
        if (f.correct == truth && truth in f.options) return f
        val decoys = f.options.filter { it != truth }.distinct().ifEmpty { portDecoys.filter { it != truth }.take(2) }
        return f.copy(correct = truth, options = (decoys.take(2) + truth).distinct())
    }

    /** Structural problems (empty list = the task can be played). Run after [repair]. */
    fun problems(s: PacketScenario): List<String> = buildList {
        if (s.id.isBlank() || s.titleRu.isBlank() || s.taskRu.isBlank()) add("id, title and task must be filled")
        if (s.layers.size !in 2..7) add("the packet needs 2-7 layers, got ${s.layers.size}")
        if (s.layers.map { it.id }.toSet().size != s.layers.size) add("layer ids must be unique")
        if (s.layers.map { it.name.lowercase() }.toSet().size != s.layers.size) add("layer names must be unique: tell the inner header from the outer one")
        if (s.distractors.size !in 1..3) add("1-3 distractor layers are required, got ${s.distractors.size}")
        s.distractors.forEach { d ->
            if (d.id in s.layers.map { it.id }) add("distractor ${d.id} has the same id as a real layer")
            if (d.fields.isNotEmpty()) add("distractor ${d.id} must have no fields")
            if (d.whyNotRu.isBlank()) add("distractor ${d.id} needs whyNot")
        }
        if (s.layers.sumOf { it.fields.size } < 2) add("at least 2 fields are needed in total")
        val brief = brief(s)
        val cells = PacketBuilder.cells(s)
        val asked = cells.filter { it.cell.field != null }.map { it.cell.id }.toSet()
        cells.filter { it.cell.field == null && it.cell.id !in asked }.forEach { c ->
            // Otherwise a learner who follows the brief would be told that the cell should have stayed as it was.
            val words = briefWords[c.cell.id].orEmpty()
            if (c.cell.default.isNotEmpty() && words.any { Regex("(?<![\\p{L}\\d])" + it + "(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(brief) }) {
                add("the spec mentions ${c.cell.id}, so layer ${c.layer.id} needs the field ${c.cell.id}, or the spec must not mention it")
            }
        }
        s.layers.forEach { l ->
            if (l.roleRu.isBlank() && l.fields.isNotEmpty()) add("layer ${l.id} with fields needs a role")
            if (l.fields.size > MAX_LAYER_FIELDS) add("layer ${l.id} has more than $MAX_LAYER_FIELDS fields")
            if (l.fields.map { it.id }.toSet().size != l.fields.size) add("field ids of layer ${l.id} must be unique")
            l.fields.filter { it.options.isEmpty() }.forEach { f -> typedProblem(l, f, brief)?.let(::add) }
            l.fields.forEach { f ->
                if (f.options.isNotEmpty() && f.options.size !in 2..4 || f.options.toSet().size != f.options.size) add("field ${l.id}.${f.id}: 2-4 distinct options required")
                if (f.options.isNotEmpty() && f.correct !in f.options) add("field ${l.id}.${f.id}: correct value must be one of the options")
                if (f.whyRu.isBlank()) add("field ${l.id}.${f.id}: why is empty")
            }
        }
    }

    private fun typedProblem(l: BuilderLayer, f: BuilderField, brief: String): String? {
        val cell = PacketHeaders.rows(l).flatten().first { it.field === f }
        return when {
            !FieldFormat.fits(cell, f.correct) || f.correct == PacketHeaders.AUTO ->
                "field ${l.id}.${f.id}: '${f.correct}' is not a valid value for this header field"
            !canBeFound(cell, f, brief) ->
                "field ${l.id}.${f.id}: the value ${f.correct} is not in the spec, so the learner can't know it; state it in the spec or give options"
            else -> null
        }
    }

    /** Whether the learner can work the typed value out: from the brief, or because it is a fact or a special address. */
    private fun canBeFound(cell: HeaderCell, f: BuilderField, brief: String): Boolean = when {
        f.id in knownWithoutBrief || cell.kind == FieldKind.FLAGS || FieldFormat.same(cell, f.correct, cell.default) -> true
        cell.kind == FieldKind.MAC && f.correct.filter { it.isLetterOrDigit() }.lowercase().toSet().singleOrNull() in setOf('f', '0') -> true
        f.id == "code" && f.correct == "0" -> true
        f.correct == "0.0.0.0" || f.correct == "255.255.255.255" -> true
        else -> FieldFormat.mentioned(cell, f.correct, brief)
    }

    private const val MAX_LAYER_FIELDS = 8
    private val knownWithoutBrief = setOf("ethertype", "protocol", "nexthdr", "dport")

    /** Words a brief uses for cells that have a usual value. */
    private val briefWords = mapOf(
        "ttl" to listOf("ttl"), "hoplimit" to listOf("hop limit"), "dscp" to listOf("dscp", "traffic class"),
        "pcp" to listOf("pcp"), "window" to listOf("window", "окно", "окном"), "fragmentoffset" to listOf("fragment offset", "смещение")
    )
}

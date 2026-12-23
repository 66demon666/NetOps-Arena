package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/** One header field the learner must set by choosing a value from [options]. */
@Immutable
data class BuilderField(
    val id: String,
    val nameRu: String,
    val options: List<String>,
    val correct: String,
    val whyRu: String
)

/** A protocol layer (header) that can be placed in the packet. Distractors have no fields. */
@Immutable
data class BuilderLayer(
    val id: String,
    val name: String,
    val roleRu: String,
    val fields: List<BuilderField> = emptyList(),
    /** Shown when a distractor was put into the packet: why it does not belong to this scenario. */
    val whyNotRu: String = ""
)

@Immutable
data class PacketScenario(
    val id: String,
    val titleRu: String,
    val taskRu: String,
    /** Layers of the finished packet, outermost (closest to the wire) first. */
    val layers: List<BuilderLayer>,
    val distractors: List<BuilderLayer>
)

/** Result of checking the layer order. */
@Immutable
data class OrderCheck(
    val complete: Boolean,
    /** Positions (0-based) whose layer is a real layer of the packet but sits in the wrong place. */
    val misplaced: Set<Int>,
    /** Positions holding a layer that does not belong to the packet at all. */
    val foreign: Set<Int>,
    val missingCount: Int
)

/** Pure logic of the packet builder, kept out of the UI so it can be unit-tested. */
object PacketBuilder {

    /** All layers offered to the learner, in a stable pseudo-random order (so the answer is not given by position). */
    fun pool(s: PacketScenario): List<BuilderLayer> =
        (s.layers + s.distractors).sortedBy { stableKey(s.id + it.id) }

    /** Options of a field in a stable pseudo-random order. */
    fun options(s: PacketScenario, layer: BuilderLayer, field: BuilderField): List<String> =
        field.options.sortedBy { stableKey(s.id + layer.id + field.id + it) }

    /** Puts [id] at [slot] (0 = outermost). A layer already in the packet is moved there: [slot] counts it in its old place. */
    fun place(chosen: List<String>, id: String, slot: Int): List<String> {
        val from = chosen.indexOf(id)
        val at = if (from in 0 until slot) slot - 1 else slot
        val rest = chosen - id
        return rest.toMutableList().apply { add(at.coerceIn(0, rest.size), id) }
    }

    /** Whether dropping [id] at [slot] would change the packet. */
    fun changesPacket(chosen: List<String>, id: String, slot: Int): Boolean = place(chosen, id, slot) != chosen

    /** Keys of every field to set, in the order they appear in the packet. */
    fun fieldKeys(s: PacketScenario): List<String> = s.layers.flatMap { l -> l.fields.map { fieldKey(l.id, it.id) } }

    /** The next field without a value, looking forward from [after] and then from the start; null when all are set. */
    fun nextEmptyField(s: PacketScenario, answers: Map<String, String>, after: String?): String? {
        val keys = fieldKeys(s)
        val start = keys.indexOf(after) + 1
        return (keys.drop(start) + keys.take(start)).firstOrNull { it !in answers }
    }

    fun checkOrder(s: PacketScenario, chosen: List<String>): OrderCheck {
        val real = s.layers.map { it.id }
        val misplaced = mutableSetOf<Int>()
        val foreign = mutableSetOf<Int>()
        chosen.forEachIndexed { i, id ->
            when {
                id !in real -> foreign += i
                real.getOrNull(i) != id -> misplaced += i
            }
        }
        val missing = real.count { it !in chosen }
        return OrderCheck(chosen == real, misplaced, foreign, missing)
    }

    /** fieldId -> true if the chosen value is the right one; unanswered fields are false. */
    fun checkFields(layer: BuilderLayer, answers: Map<String, String>): Map<String, Boolean> =
        layer.fields.associate { it.id to (answers[it.id] == it.correct) }

    fun fieldKey(layerId: String, fieldId: String) = "$layerId.$fieldId"

    fun totalFields(s: PacketScenario) = s.layers.sumOf { it.fields.size }

    fun correctFields(s: PacketScenario, answers: Map<String, String>): Int =
        s.layers.sumOf { l -> l.fields.count { answers[fieldKey(l.id, it.id)] == it.correct } }

    // Deterministic (not String.hashCode-dependent across JVMs: it is specified, so this is stable).
    private fun stableKey(text: String): Int = text.hashCode().let { (it xor (it ushr 15)) * 0x2c1b3c6d }
}

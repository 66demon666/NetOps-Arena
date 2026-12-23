package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/** One header field the task asks for. The learner picks from [options], or types the value when there are none. */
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
    val distractors: List<BuilderLayer>,
    /** The brief: addresses, ports and other requirements the header fields must follow, one per line. */
    val spec: List<String> = emptyList()
)

/** An editable cell of the packet with its key in the learner's answers. */
@Immutable
data class PacketCell(val key: String, val layer: BuilderLayer, val cell: HeaderCell)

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

    /** Every editable cell of the finished packet, in the order they are drawn. */
    fun cells(s: PacketScenario): List<PacketCell> = s.layers.flatMap { l ->
        PacketHeaders.rows(l).flatten().filter { it.editable }.map { PacketCell(fieldKey(l.id, it.id), l, it) }
    }

    /** What the cell holds now: the learner's value or the usual one. */
    fun value(c: PacketCell, answers: Map<String, String>): String? = answers[c.key] ?: c.cell.default.ifEmpty { null }

    /**
     * Whether the cell follows the brief. Null when there is nothing to judge: the task says nothing about the cell,
     * and it either has no usual value or still holds it.
     */
    fun verdict(c: PacketCell, answers: Map<String, String>): Boolean? {
        val value = value(c, answers)
        val field = c.cell.field
        return when {
            field != null -> value != null && FieldFormat.same(c.cell, value, field.correct)
            value == null -> null
            !FieldFormat.fits(c.cell, value) -> false
            c.cell.default.isEmpty() || FieldFormat.same(c.cell, value, c.cell.default) -> null
            else -> false
        }
    }

    fun solved(s: PacketScenario, answers: Map<String, String>): Boolean = cells(s).none { verdict(it, answers) == false }

    /** Cells that must get a value before the check, because they have no usual one. */
    fun emptyCells(s: PacketScenario, answers: Map<String, String>): List<String> =
        cells(s).filter { it.cell.field != null && value(it, answers) == null }.map { it.key }

    /** The next cell without a value, looking forward from [after] and then from the start; null when all are set. */
    fun nextEmptyField(s: PacketScenario, answers: Map<String, String>, after: String?): String? {
        val keys = cells(s).map { it.key }
        val empty = emptyCells(s, answers).toSet()
        val start = keys.indexOf(after) + 1
        return (keys.drop(start) + keys.take(start)).firstOrNull { it in empty }
    }

    /** Ready values for a cell: the options of the field, or every address of that kind the task names. */
    fun suggestions(s: PacketScenario, c: PacketCell): List<String> {
        val field = c.cell.field
        if (field != null && field.options.isNotEmpty()) return options(s, c.layer, field)
        val named = FieldFormat.addresses(c.cell.kind, (listOf(s.taskRu) + s.spec).joinToString("\n"))
        // Always offered, so that seeing them says nothing about the task.
        val special = when (c.cell.kind) {
            FieldKind.MAC -> listOf("FF:FF:FF:FF:FF:FF", "00:00:00:00:00:00")
            FieldKind.IP4 -> listOf("255.255.255.255", "0.0.0.0")
            else -> emptyList()
        }
        return (named + special).distinctBy { it.lowercase() }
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

    fun fieldKey(layerId: String, fieldId: String) = "$layerId.$fieldId"

    fun totalFields(s: PacketScenario) = s.layers.sumOf { it.fields.size }

    fun correctFields(s: PacketScenario, answers: Map<String, String>): Int =
        cells(s).count { it.cell.field != null && verdict(it, answers) == true }

    // Deterministic (not String.hashCode-dependent across JVMs: it is specified, so this is stable).
    private fun stableKey(text: String): Int = text.hashCode().let { (it xor (it ushr 15)) * 0x2c1b3c6d }
}

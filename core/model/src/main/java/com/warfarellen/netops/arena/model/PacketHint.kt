package com.warfarellen.netops.arena.model

/** What to reconsider in the learner's packet. It never carries the right order or a right value. */
sealed interface PacketHint {
    data class Foreign(val layer: String) : PacketHint
    data class Misplaced(val layer: String, val role: String) : PacketHint
    /** [role] is empty if it would name the missing layer. */
    data class Missing(val count: Int, val role: String) : PacketHint
    data class NotSet(val field: String, val isInBrief: Boolean) : PacketHint
    /** The cell still holds its usual value, but the task needs another one. */
    data class LeftUsual(val field: String, val value: String, val isInBrief: Boolean) : PacketHint
    data class Wrong(val field: String, val value: String, val isInBrief: Boolean) : PacketHint
    data class Needless(val field: String, val value: String) : PacketHint
    data object NoMistakes : PacketHint

    companion object {
        /** All hints for the packet as it is now, the outermost layer first. */
        fun all(s: PacketScenario, chosen: List<String>, isOrderLocked: Boolean, answers: Map<String, String>): List<PacketHint> =
            (if (isOrderLocked) fields(s, answers) else order(s, chosen)).ifEmpty { listOf(NoMistakes) }

        private fun order(s: PacketScenario, chosen: List<String>): List<PacketHint> {
            val byId = (s.layers + s.distractors).associateBy { it.id }
            val real = s.layers.map { it.id }
            val foreign = chosen.filter { it !in real }.mapNotNull { byId[it] }.map { Foreign(it.name) }
            // Positions shift with every missing or foreign layer, so only the order among the right ones is judged.
            val placed = chosen.filter { it in real }
            val misplaced = placed.zipWithNext().filter { (a, b) -> real.indexOf(a) > real.indexOf(b) }.mapNotNull { (_, b) -> byId[b] }.map { Misplaced(it.name, it.roleRu) }
            val absent = s.layers.filter { it.id !in chosen }
            val missing = absent.map { l -> Missing(absent.size, l.roleRu.takeUnless { names(it, l) }.orEmpty()) }.distinct()
            return foreign + misplaced + missing
        }

        private fun names(role: String, layer: BuilderLayer): Boolean =
            Regex("[\\p{L}\\p{N}]{2,}").findAll(layer.name + " " + layer.id.substringBefore('_')).any { role.contains(it.value, ignoreCase = true) }

        private fun fields(s: PacketScenario, answers: Map<String, String>): List<PacketHint> = PacketBuilder.cells(s).mapNotNull { c ->
            if (PacketBuilder.verdict(c, answers) != false) return@mapNotNull null
            val name = "${c.layer.name}.${c.cell.name}"
            val value = PacketBuilder.value(c, answers)
            val field = c.cell.field ?: return@mapNotNull Needless(name, value.orEmpty())
            val isInBrief = (s.spec + s.taskRu).any { it.contains(field.correct, ignoreCase = true) }
            when {
                value == null -> NotSet(name, isInBrief)
                c.key !in answers -> LeftUsual(name, value, isInBrief)
                else -> Wrong(name, value, isInBrief)
            }
        }
    }
}

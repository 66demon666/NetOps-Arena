package com.warfarellen.netops.arena.data.ai

/** What is wrong with an edited prompt. [isFatal]: such a text cannot be used at all, the others are warnings. */
sealed interface PromptProblem {
    val isFatal: Boolean

    data object Empty : PromptProblem { override val isFatal get() = true }

    /** The app has no value under this name. */
    data class UnknownPlaceholder(val name: String) : PromptProblem { override val isFatal get() = true }

    /** `{{#if}}`, `{{else}}` or `{{/if}}` without its pair. */
    data class BrokenCondition(val tag: String) : PromptProblem { override val isFatal get() = true }

    /** The standard text uses this value, the edited one does not. */
    data class MissingPlaceholder(val name: String) : PromptProblem { override val isFatal get() = false }

    /** The standard text names this JSON field; the app may be unable to read a reply without it. */
    data class MissingField(val name: String) : PromptProblem { override val isFatal get() = false }
}

/**
 * Text with values: `{{name}}` is replaced by a value, `{{#if name}}...{{else}}...{{/if}}` depends on whether the value is
 * empty. A condition alone on its line leaves no empty line behind. Values are inserted as they are and never parsed.
 */
class PromptTemplate(text: String) {
    private sealed interface Part
    private class Text(val text: String) : Part
    private class Value(val name: String) : Part
    private class Condition(val name: String, val then: MutableList<Part> = mutableListOf(), val otherwise: MutableList<Part> = mutableListOf(), var inElse: Boolean = false) : Part

    private val parts = mutableListOf<Part>()

    /** Names of all values and conditions. */
    val names: Set<String>

    /** The first condition tag without a pair, or null. */
    val brokenTag: String?

    init {
        val source = text.replace("\r\n", "\n").replace(OWN_LINE, "$1").trim('\n')
        val used = LinkedHashSet<String>()
        val open = ArrayDeque<Condition>()
        var broken: String? = null
        fun add(part: Part) {
            val c = open.lastOrNull()
            (if (c == null) parts else if (c.inElse) c.otherwise else c.then).add(part)
        }
        var position = 0
        for (m in TAG.findAll(source)) {
            if (m.range.first > position) add(Text(source.substring(position, m.range.first)))
            position = m.range.last + 1
            val tag = m.groupValues[1].trim()
            when {
                tag.startsWith("#if") -> {
                    val name = tag.removePrefix("#if").trim()
                    used += name
                    Condition(name).let { add(it); open.addLast(it) }
                }
                tag == "else" -> if (open.isEmpty() || open.last().inElse) broken = broken ?: m.value else open.last().inElse = true
                tag == "/if" -> if (open.isEmpty()) broken = broken ?: m.value else open.removeLast()
                tag.startsWith("#") || tag.startsWith("/") -> broken = broken ?: m.value
                else -> { used += tag; add(Value(tag)) }
            }
        }
        if (position < source.length) add(Text(source.substring(position)))
        names = used
        brokenTag = broken ?: open.lastOrNull()?.let { "{{#if ${it.name}}}" }
    }

    fun render(values: Map<String, String>): String = buildString { append(parts, values) }.trimEnd()

    private fun StringBuilder.append(parts: List<Part>, values: Map<String, String>) {
        parts.forEach { p ->
            when (p) {
                is Text -> append(p.text)
                is Value -> append(values[p.name].orEmpty())
                is Condition -> append(if (values[p.name].isNullOrBlank()) p.otherwise else p.then, values)
            }
        }
    }

    companion object {
        /** Braces of JSON samples are not tags: a tag holds only a name and the condition words. */
        val TAG = Regex("\\{\\{([#/]?[\\p{L}\\p{N}_ ]+)\\}\\}")
        private val OWN_LINE = Regex("(?m)^[ \\t]*(\\{\\{(?:#if[^{}\\n]*|else|/if)\\}\\})[ \\t]*\\n")
        private val FIELD = Regex("\"([A-Za-z][A-Za-z0-9_]*)\"\\s*:")

        internal fun fields(text: String): Set<String> = FIELD.findAll(text).map { it.groupValues[1] }.toSet()
    }
}

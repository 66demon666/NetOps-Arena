package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject

/** Gets the JSON object out of a model's reply and mends the syntax errors models typically make. */
internal object ModelJson {
    private val thoughts = Regex("<think(?:ing)?>.*?</think(?:ing)?>", RegexOption.DOT_MATCHES_ALL)

    fun isObject(text: String): Boolean = text.trimStart().startsWith("{") && runCatching { JSONObject(text) }.isSuccess

    /** A valid JSON object if the reply has one or can be mended; otherwise the part of the reply that looks most like it. */
    fun clean(raw: String): String {
        val text = raw.replace(thoughts, "").trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0) return text
        val cut = if (end > start) text.substring(start, end + 1) else text
        // Android's parser takes a stray backslash and a trailing comma without an error, but reads them wrong:
        // `\d` becomes `d` and `[1,]` gets a null. So the text is mended even when it parses; valid JSON does not change.
        return mend(cut).takeIf(::isObject) ?: cut
    }

    /** Escapes stray quotes, line breaks and backslashes inside strings and drops commas before a closing bracket. */
    internal fun mend(json: String): String {
        val out = StringBuilder(json.length + 16)
        // Open brackets, and whether the current string is a key: both decide which character may follow a string.
        val open = ArrayDeque<Char>()
        var afterColon = false
        var isKey = false
        var inString = false
        var i = 0
        while (i < json.length) {
            val c = json[i]
            if (!inString) {
                val isTrailingComma = c == ',' && json.nextMark(i + 1).let { it == '}' || it == ']' }
                if (!isTrailingComma) out.append(c)
                when (c) {
                    '{', '[' -> { open.addLast(c); afterColon = false }
                    '}', ']' -> { open.removeLastOrNull(); afterColon = false }
                    ':' -> afterColon = true
                    ',' -> afterColon = false
                    '"' -> { inString = true; isKey = open.lastOrNull() == '{' && !afterColon }
                }
            } else when {
                c == '\\' -> {
                    val next = json.getOrNull(i + 1)
                    val isEscape = when (next) {
                        null -> false
                        'u' -> i + 6 <= json.length && json.substring(i + 2, i + 6).all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                        else -> next in "\"\\/bfnrt"
                    }
                    if (isEscape) {
                        out.append(c).append(next)
                        i++
                    } else out.append("\\\\")
                }
                c == '"' && !closesString(json, i, isKey, open.lastOrNull() == '[') -> out.append("\\\"")
                c == '"' -> {
                    out.append(c)
                    inString = false
                }
                c == '\n' -> out.append("\\n")
                c == '\t' -> out.append("\\t")
                c < ' ' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    /** A quote ends the string only if the JSON goes on after it; `the "root", then` inside a text does not. */
    private fun closesString(json: String, quote: Int, isKey: Boolean, inList: Boolean): Boolean {
        val at = json.nextMarkIndex(quote + 1)
        val mark = json.getOrNull(at) ?: return true
        if (isKey) return mark == ':'
        if (mark != ',') return mark == '}' || mark == ']'
        val next = json.nextMarkIndex(at + 1)
        val following = json.getOrNull(next) ?: return true
        return when {
            following == '}' || following == ']' -> true
            inList -> following in "\"{[-" || following.isDigit() || json.startsWithLiteral(next)
            // In an object only another key can follow.
            following == '"' -> json.stringEnd(next + 1).let { it > 0 && json.nextMark(it + 1) == ':' }
            else -> false
        }
    }

    /** The next quote that is not escaped, or -1. */
    private fun String.stringEnd(from: Int): Int {
        var i = from
        while (i < length && this[i] != '"') i += if (this[i] == '\\') 2 else 1
        return if (i < length) i else -1
    }

    private fun String.startsWithLiteral(at: Int) = listOf("true", "false", "null").any { startsWith(it, at) }

    private fun String.nextMarkIndex(from: Int): Int {
        var i = from
        while (i < length && this[i].isWhitespace()) i++
        return i
    }

    private fun String.nextMark(from: Int): Char? = getOrNull(nextMarkIndex(from))
}

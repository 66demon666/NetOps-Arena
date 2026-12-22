package com.warfarellen.netops.arena.ui

/**
 * Hides an input hint that gives away the answer. Authored, imported and AI-generated hints
 * sometimes contain the expected answer verbatim (e.g. "Формат: OSPF"), which defeats the question.
 */
object HintSanitizer {
    private fun norm(s: String) = s.lowercase().trim().trim('.', '!', '?', ';', ',')

    fun leaks(hint: String, expectedAnswers: List<String>): Boolean {
        val h = hint.lowercase()
        if (h.isBlank()) return false
        return expectedAnswers.any { raw ->
            val a = norm(raw)
            if (a.isEmpty()) return@any false
            if (a == h.trim()) return@any true
            var from = 0
            while (true) {
                val i = h.indexOf(a, from)
                if (i < 0) break
                val before = if (i == 0) ' ' else h[i - 1]
                val end = i + a.length
                val after = if (end >= h.length) ' ' else h[end]
                // match as a whole token, so "Формат /XX" does not hide a hint for answer "x"
                if (!before.isLetterOrDigit() && !after.isLetterOrDigit()) return@any true
                from = i + 1
            }
            false
        }
    }

    /** Returns the hint, or an empty string when it would reveal one of the expected answers. */
    fun safe(hint: String, expectedAnswers: List<String>): String =
        if (leaks(hint, expectedAnswers)) "" else hint
}

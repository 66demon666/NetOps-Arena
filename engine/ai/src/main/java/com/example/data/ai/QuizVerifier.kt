package com.example.data.ai

/** Compares an independently solved answer with the author's answer key (same normalisation as the quiz engine). */
object QuizVerifier {
    private val spaces = Regex("\\s+")

    fun normalize(raw: String): String = raw.trim().lowercase().replace(spaces, " ")

    fun matches(solved: String, expected: List<String>): Boolean {
        val s = normalize(solved)
        return expected.any { normalize(it) == s }
    }
}

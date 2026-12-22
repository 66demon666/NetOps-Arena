package com.warfarellen.netops.arena.data.ai

/** Compares an independently solved answer with the author's answer key (same normalisation as the quiz engine). */
object QuizVerifier {
    fun normalize(raw: String): String = com.warfarellen.netops.arena.model.AnswerNormalizer.normalize(raw)

    fun matches(solved: String, expected: List<String>): Boolean {
        val s = normalize(solved)
        return expected.any { normalize(it) == s }
    }
}

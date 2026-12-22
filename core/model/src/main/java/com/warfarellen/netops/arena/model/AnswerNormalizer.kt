package com.warfarellen.netops.arena.model

/** One normalisation for typed answers, shared by the quiz engine and the AI answer check. */
object AnswerNormalizer {
    private val SPACES = Regex("[\\s\\u00A0]+")
    private val DASHES = Regex("[\\u2010-\\u2015\\u2212]")
    private val DOUBLE_QUOTES = Regex("[\\u201C\\u201D\\u201E\\u00AB\\u00BB]")
    private val SINGLE_QUOTES = Regex("[\\u2018\\u2019]")

    fun normalize(raw: String): String = raw
        .replace(DASHES, "-")
        .replace(DOUBLE_QUOTES, "\"")
        .replace(SINGLE_QUOTES, "'")
        .replace(SPACES, " ")
        .trim()
        .removeSuffix(".")
        .trimEnd()
        .lowercase()
}

package com.warfarellen.netops.arena.data.ai

/**
 * Titles of all RFCs in `resources/rfc-titles.txt`, one "number title" per line, made from https://www.rfc-editor.org/rfc-index.txt
 * (2026-12-24). It catches invented numbers without a request to a model.
 */
internal object RfcIndex {
    sealed interface Check {
        data class Right(val source: String) : Check
        data object Wrong : Check
        /** Not an RFC, newer than the list, or the words next to the number do not look like its title: [source] is for a model. */
        data class Unknown(val source: String) : Check
    }

    private val titles: Map<Int, String> by lazy {
        checkNotNull(RfcIndex::class.java.classLoader?.getResourceAsStream("rfc-titles.txt")) { "No rfc-titles.txt" }
            .bufferedReader().useLines { lines -> lines.filter { it.isNotBlank() }.associate { it.substringBefore(' ').toInt() to it.substringAfter(' ') } }
    }
    private val newest by lazy { titles.keys.max() }

    private val NUMBER = Regex("\\bRFC[\\s-]*(\\d{1,5})\\b", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[A-Za-z][A-Za-z0-9]+")
    private val COMMON = setOf(
        "rfc", "ietf", "org", "www", "https", "http", "html", "datatracker", "editor", "doc", "the", "for", "and", "of", "in", "to", "an", "on", "with", "over",
        "protocol", "specification", "standard", "section", "sections", "version", "internet", "official", "updated", "by", "obsoletes", "bis"
    )

    fun title(number: Int): String? = titles[number]

    fun check(source: String): Check {
        val numbers = NUMBER.findAll(source).map { it.groupValues[1].toInt() }.distinct().toList()
        if (numbers.isEmpty() || numbers.any { it > newest }) return Check.Unknown(source)
        val official = numbers.map { titles[it] ?: return Check.Wrong }
        if (numbers.size > 1) return Check.Right(source)
        val title = official.single()
        if (source.contains(title, ignoreCase = true)) return Check.Right(source)
        val said = words(source.replace(NUMBER, " ").replace(Regex("https?://\\S+"), " "))
        if (said.isEmpty() || resemble(said, title)) return Check.Right("RFC ${numbers.single()}: $title")
        return Check.Unknown("$source (the title of RFC ${numbers.single()} is \"$title\")")
    }

    private fun words(text: String) = WORD.findAll(text).map { it.value.lowercase() }.filter { it !in COMMON }.toList()

    /** One common word is enough; "OSPF" also stands for "Open Shortest Path First" and the other way round. */
    private fun resemble(said: List<String>, title: String): Boolean {
        val real = words(title)
        fun initials(text: List<String>) = text.joinToString("") { it.take(1) }
        fun shortens(short: List<String>, long: List<String>) = short.any { it.length in 3..6 && it in initials(long) }
        return said.any { s -> real.any { it == s || (s.length >= 5 && it.length >= 5 && it.take(5) == s.take(5)) } } || shortens(said, real) || shortens(real, said)
    }
}

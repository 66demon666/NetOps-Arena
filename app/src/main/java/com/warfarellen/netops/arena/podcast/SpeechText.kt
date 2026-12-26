package com.warfarellen.netops.arena.podcast

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.components.LessonVisuals
import com.warfarellen.netops.arena.ui.components.MarkdownLite
import com.warfarellen.netops.arena.ui.components.MdBlock
import com.warfarellen.netops.arena.ui.components.CalloutKind

/**
 * Turns lesson markdown into short phrases a phone TTS voice reads well: markup removed,
 * acronyms spelled the way engineers say them (only for a Russian voice, an English one knows them), diagrams and tables retold in words, code skipped.
 */
object SpeechText {
    /**
     * Length of one request to the engine. Neural engines on the phone voice a whole request before the first sound,
     * so short requests start sooner; the limit of Android itself is 4000.
     */
    const val MAX_CHUNK = 350
    /**
     * The same for a neural voice behind an API: enough for a whole built-in lesson, because free plans count requests,
     * not characters. Such a piece takes about 10 seconds to make.
     */
    const val MODEL_CHUNK = 1500
    val KEY_POINTS_TITLE = AppText.get(R.string.speech_key_points)

    /**
     * Words read as words rather than letter by letter, and the names of the letters. Empty in English: its voices read
     * abbreviations properly by themselves.
     */
    private val WORDS = AppText.array(R.array.speech_words).associate { it.substringBefore('=') to it.substringAfter('=') }
    private val SPACES = Regex("""\s+""")
    private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val ITALIC = Regex("""(?<![\p{L}\d*])\*([\p{L}\d«“"(][^*]*[^\s*(,])\*(?![\p{L}\d*])""")
    private val IPV4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    private val ACRONYM = Regex("""\b[A-Z]{2,6}\b""")
    private val WORD_TOKEN = Regex("""[A-Za-z][A-Za-z0-9-]*""")

    /** Said before the first episode of the next topic, so that a mixed queue stays clear without the screen. */
    fun topicIntro(topicTitle: String): String = spoken(AppText.get(R.string.speech_topic, end(topicTitle)))

    /** Phrases of one episode: title first, then the body. */
    fun episode(title: String, body: String): List<String> = listOf(spoken(end(title))) + chunks(body)

    /**
     * The same for a neural voice behind an API. It reads abbreviations, numbers and English words by itself, and
     * spelled-out ones would only confuse it.
     */
    fun modelEpisode(title: String, body: String): List<String> = pack(
        listOf(plain(end(title))) + MarkdownLite.parse(body).flatMap(::blockPhrases).map(::plain).filter { it.isNotBlank() }.flatMap { sentences(it, MODEL_CHUNK) },
        MODEL_CHUNK
    )

    fun modelTopicIntro(topicTitle: String): String = plain(AppText.get(R.string.speech_topic, end(topicTitle)))

    fun chunks(body: String): List<String> =
        pack(MarkdownLite.parse(body).flatMap(::blockPhrases).map(::spoken).filter { it.isNotBlank() }.flatMap { sentences(it, MAX_CHUNK) }, MAX_CHUNK)

    private fun pack(sentences: List<String>, limit: Int): List<String> {
        // Short sentences go together so the voice keeps a natural pace.
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        sentences.forEach { s ->
            if (buf.isNotEmpty() && buf.length + 1 + s.length > limit) { out += buf.toString(); buf.clear() }
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(s)
        }
        if (buf.isNotEmpty()) out += buf.toString()
        return out
    }

    private fun blockPhrases(b: MdBlock): List<String> = when (b) {
        is MdBlock.Heading -> listOf(end(b.text))
        is MdBlock.Paragraph -> listOf(end(b.text))
        is MdBlock.Bullets -> b.items.map { end(it) }
        is MdBlock.Numbered -> b.items.mapIndexed { i, it -> "${b.start + i}: ${end(it)}" }
        is MdBlock.Code -> listOf(AppText.get(R.string.speech_see_the_command_example_in_the_lesson_text))
        is MdBlock.Table -> listOf(AppText.get(R.string.speech_a_table)) + b.rows.map { row ->
            row.mapIndexed { i, cell -> if (i == 0) cell else b.header.getOrElse(i) { "" } + AppText.get(R.string.speech_cell_separator) + cell }.joinToString("; ") + "."
        }
        is MdBlock.Callout -> listOf(
            when (b.kind) {
                CalloutKind.KEY -> AppText.get(R.string.speech_key_point)
                CalloutKind.TIP -> AppText.get(R.string.speech_tip)
                CalloutKind.WARN -> AppText.get(R.string.speech_careful)
                CalloutKind.TLDR -> AppText.get(R.string.speech_in_short)
                CalloutKind.NOTE -> AppText.get(R.string.speech_note)
            } + end(b.text)
        )
        is MdBlock.Visual -> listOf(visual(b.kind, b.lines))
    }

    /** Diagrams retold in words. */
    fun visual(kind: String, lines: List<String>): String = when (kind) {
        "sequence" -> {
            val (_, steps) = LessonVisuals.parseSequence(lines)
            AppText.get(R.string.speech_how_the_exchange_goes) + steps.joinToString(" ") { s ->
                if (s.note) "${end(s.label)}" else "${s.from} ${if (s.dashed) AppText.get(R.string.speech_answers) else AppText.get(R.string.speech_sends_to)} ${s.to}: ${end(s.label)}"
            }
        }
        "flow" -> AppText.get(R.string.speech_the_order) + LessonVisuals.parseFlow(lines).joinToString(AppText.get(R.string.speech_then)) { it.removePrefix("?").trim() } + "."
        "packet" -> AppText.get(R.string.speech_header_fields_in_order) + LessonVisuals.parsePacket(lines).joinToString(", ") { if (it.bytes != null) AppText.get(R.string.speech_bytes, it.name, it.bytes) else AppText.get(R.string.speech_bits, it.name, it.bits) } + "."
        "stack" -> LessonVisuals.parseStack(lines).let { l ->
            AppText.get(R.string.speech_how_headers_are_nested_outside) + l.firstOrNull().orEmpty() + l.drop(1).joinToString("") { AppText.get(R.string.speech_inside_it, it) } + "."
        }
        "bars" -> AppText.get(R.string.speech_comparison) + LessonVisuals.parseBars(lines).joinToString("; ") { b ->
            val v = if (b.value % 1.0 == 0.0) b.value.toLong().toString() else b.value.toString()
            "${b.label}${AppText.get(R.string.speech_bar_separator)} $v ${b.unit}".trim()
        } + "."
        else -> ""
    }

    /** Markup removed. */
    private fun plain(text: String): String =
        text.replace(LINK, "$1").replace("**", "").replace("`", "").replace(ITALIC, "$1").replace("→", AppText.get(R.string.speech_then)).replace("↔", AppText.get(R.string.speech_and_back_to))
            .replace(SPACES, " ").replace(" ,", ",").trim()

    /** Markup removed, symbols and abbreviations made speakable. */
    fun spoken(text: String): String {
        var t = text.replace(LINK, "$1").replace("**", "").replace("`", "").replace(ITALIC, "$1")
            .replace(IPV4) { it.value.replace(".", AppText.get(R.string.speech_dot)) }
            .replace("→", AppText.get(R.string.speech_then)).replace("↔", AppText.get(R.string.speech_and_back_to)).replace("×", AppText.get(R.string.speech_times))
            .replace("≥", AppText.get(R.string.speech_at_least)).replace("≤", AppText.get(R.string.speech_at_most)).replace("≈", AppText.get(R.string.speech_about))
            .replace(Regex("""(\d)\s*/\s*(\d{1,3})\b""")) { "${it.groupValues[1]} ${AppText.get(R.string.speech_slash_word)} ${it.groupValues[2]}" }
            .replace(Regex("""(?<![\w.])/(\d{1,3})\b""")) { AppText.get(R.string.speech_prefix) + it.groupValues[1] }
            .replace(SPACES, " ").trim()
        if (WORDS.isEmpty()) return t
        t = WORD_TOKEN.replace(t) { m -> WORDS[m.value] ?: m.value }
        t = ACRONYM.replace(t) { m -> m.value.map { WORDS[it.toString()] ?: it.toString() }.joinToString("-") }
        return t
    }

    private fun end(s: String) = s.trim().let { if (it.endsWith('.') || it.endsWith('!') || it.endsWith('?') || it.endsWith(':')) it else "$it." }

    /** Sentences of [text]; one longer than a request is cut at a comma or a space. */
    private fun sentences(text: String, limit: Int): List<String> = text.split(SENTENCE_END).filter { it.isNotBlank() }.flatMap { sentence ->
        val out = mutableListOf<String>()
        var rest = sentence.trim()
        while (rest.length > limit) {
            val head = rest.take(limit)
            val cut = listOf(head.lastIndexOfAny(charArrayOf(',', ';', ':')) + 1, head.lastIndexOf(' ')).firstOrNull { it > limit / 3 } ?: limit
            out += rest.take(cut).trim()
            rest = rest.drop(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        out
    }

    /** Listening time at normal speed (TTS ≈ 130 words a minute in Russian, 150 in English). */
    fun minutes(parts: List<String>, speed: Float = 1f): Int =
        (parts.sumOf { MarkdownLite.wordCount(it) } / ((if (AppLanguage.current == AppLanguage.RU) 130f else 150f) * speed)).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)
}

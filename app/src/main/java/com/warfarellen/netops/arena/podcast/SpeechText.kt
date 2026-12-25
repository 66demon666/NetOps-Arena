package com.warfarellen.netops.arena.podcast

import com.warfarellen.netops.arena.ui.components.LessonVisuals
import com.warfarellen.netops.arena.ui.components.MarkdownLite
import com.warfarellen.netops.arena.ui.components.MdBlock
import com.warfarellen.netops.arena.ui.components.CalloutKind

/**
 * Turns lesson markdown into short phrases a Russian TTS voice reads well: markup removed,
 * acronyms spelled the way engineers say them, diagrams and tables retold in words, code skipped.
 */
object SpeechText {
    /**
     * Length of one request to the engine. Neural engines on the phone voice a whole request before the first sound,
     * so short requests start sooner; the limit of Android itself is 4000.
     */
    const val MAX_CHUNK = 350
    /**
     * The same for a neural voice behind an API. A long piece keeps the intonation and spends fewer requests of a free
     * plan; the first one is shorter, so that the sound starts sooner.
     */
    const val MODEL_CHUNK = 1500
    const val FIRST_MODEL_CHUNK = 500
    const val KEY_POINTS_TITLE = "Главное"

    /** Words read as words rather than letter by letter. */
    private val WORDS = mapOf(
        "VLAN" to "ви-лан", "VLANs" to "ви-ланы", "VXLAN" to "ви-экс-лан", "NAT" to "нат", "PAT" to "пат",
        "QUIC" to "квик", "SLAAC" to "слак", "RADIUS" to "радиус", "IPsec" to "ай-пи-сек", "WireGuard" to "вайргард",
        "Kubernetes" to "кубернетис", "eBPF" to "и-би-пи-эф", "Cilium" to "силиум", "IPv4" to "ай-пи ви четыре",
        "IPv6" to "ай-пи ви шесть", "ICMPv6" to "ай-си-эм-пи ви шесть", "LACP" to "лакп", "ASIC" to "эйсик",
        "CAM" to "кам", "MAC" to "мак", "SYN" to "син", "ACK" to "эк", "SYN-ACK" to "син-эк", "FIN" to "фин",
        "RST" to "ресет", "MSS" to "эм-эс-эс", "TTL" to "ти-ти-эл", "ROA" to "роа", "ROV" to "ров",
        "RPKI" to "ар-пи-кей-ай", "uRPF" to "ю-ар-пи-эф", "EVPN" to "и-ви-пи-эн", "SRv6" to "эс-ар ви шесть",
        "gNMI" to "джи-эн-эм-ай", "DoH" to "ду-эйч", "DoT" to "ду-ти", "Spine" to "спайн", "Leaf" to "лиф",
        "spine" to "спайн", "leaf" to "лиф", "Clos" to "клос", "trunk" to "транк", "access" to "аксесс",
        "underlay" to "андерлей", "overlay" to "оверлей", "DNSSEC" to "ди-эн-эс-сек", "IKEv2" to "айк ви два",
        "ESP" to "и-эс-пи", "anycast" to "эникаст", "unicast" to "юникаст", "multicast" to "мультикаст",
        "broadcast" to "бродкаст", "jumbo" to "джамбо", "conntrack" to "коннтрек", "Ethernet" to "эзернет"
    )
    private val LETTERS = mapOf(
        'A' to "эй", 'B' to "би", 'C' to "си", 'D' to "ди", 'E' to "и", 'F' to "эф", 'G' to "джи", 'H' to "эйч",
        'I' to "ай", 'J' to "джей", 'K' to "кей", 'L' to "эл", 'M' to "эм", 'N' to "эн", 'O' to "о", 'P' to "пи",
        'Q' to "кью", 'R' to "ар", 'S' to "эс", 'T' to "ти", 'U' to "ю", 'V' to "ви", 'W' to "дабл-ю", 'X' to "экс",
        'Y' to "уай", 'Z' to "зед"
    )
    private val SPACES = Regex("""\s+""")
    private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val ITALIC = Regex("""(?<![\p{L}\d*])\*([\p{L}\d«"(][^*]*[^\s*(,])\*(?![\p{L}\d*])""")
    private val IPV4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
    private val ACRONYM = Regex("""\b[A-Z]{2,6}\b""")
    private val WORD_TOKEN = Regex("""[A-Za-z][A-Za-z0-9-]*""")

    /** Said before the first episode of the next topic, so that a mixed queue stays clear without the screen. */
    fun topicIntro(topicTitle: String): String = spoken("Тема: ${end(topicTitle)}")

    /** Phrases of one episode: title first, then the body. */
    fun episode(title: String, body: String): List<String> = listOf(spoken(end(title))) + chunks(body)

    /**
     * The same for a neural voice behind an API. It reads abbreviations, numbers and English words by itself, and
     * spelled-out ones would only confuse it.
     */
    fun modelEpisode(title: String, body: String): List<String> = pack(
        listOf(plain(end(title))) + MarkdownLite.parse(body).flatMap(::blockPhrases).map(::plain).filter { it.isNotBlank() }.flatMap { sentences(it, FIRST_MODEL_CHUNK) },
        MODEL_CHUNK, FIRST_MODEL_CHUNK
    )

    fun modelTopicIntro(topicTitle: String): String = plain("Тема: ${end(topicTitle)}")

    fun chunks(body: String): List<String> =
        pack(MarkdownLite.parse(body).flatMap(::blockPhrases).map(::spoken).filter { it.isNotBlank() }.flatMap { sentences(it, MAX_CHUNK) }, MAX_CHUNK, MAX_CHUNK)

    private fun pack(sentences: List<String>, limit: Int, firstLimit: Int): List<String> {
        // Short sentences go together so the voice keeps a natural pace.
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        sentences.forEach { s ->
            if (buf.isNotEmpty() && buf.length + 1 + s.length > (if (out.isEmpty()) firstLimit else limit)) { out += buf.toString(); buf.clear() }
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
        is MdBlock.Code -> listOf("Пример команд — в тексте урока.")
        is MdBlock.Table -> listOf("Таблица.") + b.rows.map { row ->
            row.mapIndexed { i, cell -> if (i == 0) cell else "${b.header.getOrElse(i) { "" }} — $cell" }.joinToString("; ") + "."
        }
        is MdBlock.Callout -> listOf(
            when (b.kind) {
                CalloutKind.KEY -> "Главное: "
                CalloutKind.TIP -> "Совет: "
                CalloutKind.WARN -> "Осторожно: "
                CalloutKind.TLDR -> "Коротко: "
                CalloutKind.NOTE -> "Заметка: "
            } + end(b.text)
        )
        is MdBlock.Visual -> listOf(visual(b.kind, b.lines))
    }

    /** Diagrams retold in words. */
    fun visual(kind: String, lines: List<String>): String = when (kind) {
        "sequence" -> {
            val (_, steps) = LessonVisuals.parseSequence(lines)
            "Схема обмена. " + steps.joinToString(" ") { s ->
                if (s.note) "${end(s.label)}" else "${s.from} ${if (s.dashed) "отвечает" else "отправляет"} ${s.to}: ${end(s.label)}"
            }
        }
        "flow" -> "Порядок: " + LessonVisuals.parseFlow(lines).joinToString(", затем ") { it.removePrefix("?").trim() } + "."
        "packet" -> "Поля заголовка по порядку: " + LessonVisuals.parsePacket(lines).joinToString(", ") { if (it.bytes != null) "${it.name} — ${it.bytes} байт" else "${it.name} — ${it.bits} бит" } + "."
        "stack" -> LessonVisuals.parseStack(lines).let { l ->
            "Вложенность заголовков: снаружи ${l.firstOrNull().orEmpty()}" + l.drop(1).joinToString("") { ", внутри $it" } + "."
        }
        "bars" -> "Сравнение: " + LessonVisuals.parseBars(lines).joinToString("; ") { b ->
            val v = if (b.value % 1.0 == 0.0) b.value.toLong().toString() else b.value.toString()
            "${b.label} — $v ${b.unit}".trim()
        } + "."
        else -> ""
    }

    /** Markup removed. */
    private fun plain(text: String): String =
        text.replace(LINK, "$1").replace("**", "").replace("`", "").replace(ITALIC, "$1").replace("→", ", затем ").replace("↔", " и обратно ")
            .replace(SPACES, " ").replace(" ,", ",").trim()

    /** Markup removed, symbols and abbreviations made speakable. */
    fun spoken(text: String): String {
        var t = text.replace(LINK, "$1").replace("**", "").replace("`", "").replace(ITALIC, "$1")
            .replace(IPV4) { it.value.replace(".", " точка ") }
            .replace("→", ", затем ").replace("↔", " и обратно ").replace("×", " на ")
            .replace("≥", " не меньше ").replace("≤", " не больше ").replace("≈", " около ")
            .replace(Regex("""(\d)\s*/\s*(\d{1,3})\b""")) { "${it.groupValues[1]} слэш ${it.groupValues[2]}" }
            .replace(Regex("""(?<![\w.])/(\d{1,3})\b""")) { "префикс ${it.groupValues[1]}" }
            .replace(SPACES, " ").trim()
        t = WORD_TOKEN.replace(t) { m -> WORDS[m.value] ?: m.value }
        t = ACRONYM.replace(t) { m -> m.value.map { LETTERS[it] ?: it.toString() }.joinToString("-") }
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

    /** Listening time at normal speed (Russian TTS ≈ 130 words a minute). */
    fun minutes(parts: List<String>, speed: Float = 1f): Int =
        (parts.sumOf { MarkdownLite.wordCount(it) } / (130f * speed)).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)
}

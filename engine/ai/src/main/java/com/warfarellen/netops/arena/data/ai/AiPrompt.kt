package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Every text the app sends to a model, except the "PING" of the connection check. The player can edit all of them, so
 * no prompt text may live in code. The standard text of an entry is in `resources/ai-prompts/<name in lower case>.txt`:
 * a header with the title and the values it gets, a line `---`, then the text (syntax: [PromptTemplate]).
 *
 * To add a prompt: add the entry and its file, and call [text] where it is sent. The editor finds it by itself.
 * [activity] is the group in the editor; null = shared by several.
 */
enum class AiPrompt(val activity: AiActivity?) {
    TOPOLOGY_TASK(AiActivity.TOPOLOGY),
    TOPOLOGY_REPAIR(AiActivity.TOPOLOGY),
    TOPOLOGY_DRAW(AiActivity.TOPOLOGY),
    TOPOLOGY_DRAW_FIX(AiActivity.TOPOLOGY),

    LIE_AUTHOR_SYSTEM(AiActivity.LIE),
    LIE_TRUTH(AiActivity.LIE),
    LIE_SPOIL(AiActivity.LIE),
    LIE_SOLVER_SYSTEM(AiActivity.LIE),
    LIE_CHECK(AiActivity.LIE),
    LIE_REVIEW_SYSTEM(AiActivity.LIE),
    LIE_CORRECTION(AiActivity.LIE),
    LIE_DISPUTE(AiActivity.LIE),

    PACKET_TASK_SYSTEM(AiActivity.QUIZ),
    PACKET_TASK(AiActivity.QUIZ),
    PACKET_COACH_SYSTEM(AiActivity.ASSISTANT),
    PACKET_HINT(AiActivity.ASSISTANT),
    PACKET_REVIEW(AiActivity.ASSISTANT),

    OUTPUT_LANGUAGE(null),
    ;

    data class Placeholder(val name: String, val about: String)

    private class Source(val title: String, val about: String, val placeholders: List<Placeholder>, val text: String)

    private val source: Source by lazy {
        val path = "ai-prompts/${name.lowercase()}.txt"
        val raw = checkNotNull(AiPrompt::class.java.classLoader?.getResourceAsStream(path)) { "No $path" }
            .use { it.readBytes().toString(Charsets.UTF_8) }.replace("\r\n", "\n")
        val header = raw.substringBefore("\n---\n").lines().map { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
        Source(
            title = header.first { it.first == "title" }.second,
            about = header.firstOrNull { it.first == "about" }?.second.orEmpty(),
            placeholders = header.filter { it.first.startsWith(VALUE) }.map { (key, about) -> Placeholder(key.removePrefix(VALUE).trim(), about) },
            text = raw.substringAfter("\n---\n").trim('\n')
        )
    }

    val title: String get() = source.title
    val about: String get() = source.about
    val defaultText: String get() = source.text

    /** The values this prompt gets; [LANGUAGE_RULE] is available everywhere. */
    val placeholders: List<Placeholder>
        get() = if (this == OUTPUT_LANGUAGE) source.placeholders else source.placeholders + Placeholder(LANGUAGE_RULE, OUTPUT_LANGUAGE.title)

    private val defaultTemplate by lazy { PromptTemplate(defaultText) }

    /**
     * The prompt with its values. null and false are empty, which turns `{{#if}}` off. An edited text that no longer fits
     * the app (after an update, for example) is ignored in favour of the standard one.
     */
    fun text(vararg values: Pair<String, Any?>): String {
        val given = values.associate { (k, v) -> k to (if (v == null || v == false) "" else v.toString()) }
        val expected = source.placeholders.map { it.name }.toSet()
        check(given.keys == expected) { "$name: got ${given.keys}, its file declares $expected" }
        lastValues[this] = given
        return template(AiPromptEdits.current).render(withLanguage(given))
    }

    /** [draft] as the model would get it, with the values of the last request; before the first one, with their descriptions. */
    fun preview(draft: String): String =
        PromptTemplate(draft).render(withLanguage(lastValues[this] ?: source.placeholders.associate { it.name to "‹${it.about}›" }))

    val hasBeenSent: Boolean get() = lastValues.containsKey(this)

    private fun withLanguage(values: Map<String, String>) =
        if (this == OUTPUT_LANGUAGE) values else values + (LANGUAGE_RULE to AiLanguage.directive())

    private fun template(edits: AiPromptEdits): PromptTemplate =
        edits[this]?.takeIf { isUsable(it.text) }?.let { e -> compiled.getOrPut(e.text) { PromptTemplate(e.text) } } ?: defaultTemplate

    fun isUsable(text: String): Boolean = problems(text).none { it.isFatal }

    fun problems(text: String): List<PromptProblem> {
        if (text.isBlank()) return listOf(PromptProblem.Empty)
        val template = PromptTemplate(text)
        val known = placeholders.map { it.name }.toSet()
        return buildList {
            template.names.filter { it !in known }.forEach { add(PromptProblem.UnknownPlaceholder(it)) }
            template.brokenTag?.let { add(PromptProblem.BrokenCondition(it)) }
            (defaultTemplate.names - template.names).forEach { add(PromptProblem.MissingPlaceholder(it)) }
            (PromptTemplate.fields(defaultText) - PromptTemplate.fields(text)).forEach { add(PromptProblem.MissingField(it)) }
        }
    }

    companion object {
        const val LANGUAGE_RULE = "language_rule"
        private const val VALUE = "value "
        private val lastValues = ConcurrentHashMap<AiPrompt, Map<String, String>>()
        private val compiled = ConcurrentHashMap<String, PromptTemplate>()
    }
}

/** An edited prompt. [base] tells which standard text it was made from, so that an update of the app can be noticed. */
data class AiPromptEdit(val text: String, val base: Int)

/** The player's own versions of prompts; entries without one use the standard text. */
data class AiPromptEdits(private val edits: Map<AiPrompt, AiPromptEdit> = emptyMap()) {
    operator fun get(prompt: AiPrompt): AiPromptEdit? = edits[prompt]

    val changed: Set<AiPrompt> get() = edits.keys

    /** The standard text has changed since the player edited it. */
    fun isOutdated(prompt: AiPrompt): Boolean = edits[prompt]?.let { it.base != prompt.defaultText.hashCode() } ?: false

    /** null or the standard text itself returns the prompt to the standard one. */
    fun with(prompt: AiPrompt, text: String?): AiPromptEdits {
        val clean = text?.replace("\r\n", "\n")?.trim('\n')
        return AiPromptEdits(if (clean == null || clean == prompt.defaultText) edits - prompt else edits + (prompt to AiPromptEdit(clean, prompt.defaultText.hashCode())))
    }

    fun encode(): String = JSONObject().apply {
        edits.forEach { (p, e) -> put(p.name, JSONObject().put("text", e.text).put("base", e.base)) }
    }.toString()

    companion object {
        /**
         * The edits in force. Prompts are built deep inside the generators, so this is set by the settings store
         * before it hands out any [AiConfig], and without a config nothing can be sent.
         */
        @Volatile
        var current: AiPromptEdits = AiPromptEdits()

        fun decode(raw: String?): AiPromptEdits {
            val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return AiPromptEdits()
            return AiPromptEdits(
                AiPrompt.entries.mapNotNull { p -> json.optJSONObject(p.name)?.let { p to AiPromptEdit(it.optString("text"), it.optInt("base")) } }.toMap()
            )
        }
    }
}

/** The rule about the language of the answer; the text is [AiPrompt.OUTPUT_LANGUAGE]. */
fun AiLanguage.directive(language: String = current()): String = AiPrompt.OUTPUT_LANGUAGE.text("language" to language)

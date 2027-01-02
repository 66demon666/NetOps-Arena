package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.AppLanguage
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
    LESSON_SYSTEM(AiActivity.LESSON),
    LESSON_PLAN(AiActivity.LESSON),
    LESSON_SECTION(AiActivity.LESSON),
    LESSON_ALL_SECTIONS(AiActivity.LESSON),
    LESSON_REVIEW(AiActivity.LESSON),
    LESSON_SOURCES(AiActivity.LESSON),
    LESSON_GAPS(AiActivity.LESSON),
    ARTICLE_SYSTEM(AiActivity.LESSON),
    ARTICLE(AiActivity.LESSON),
    ANATOMY_SYSTEM(AiActivity.LESSON),
    ANATOMY(AiActivity.LESSON),
    LAB_OBJECT_SYSTEM(AiActivity.LESSON),
    LAB_KIND_PROTOCOL(AiActivity.LESSON),
    LAB_KIND_SCENARIO(AiActivity.LESSON),
    LAB_OBJECT(AiActivity.LESSON),
    TRACE_SYSTEM(AiActivity.LESSON),
    TRACE(AiActivity.LESSON),
    TRACE_GUIDE_SYSTEM(AiActivity.LESSON),
    TRACE_GUIDE(AiActivity.LESSON),
    HORIZON_SYSTEM(AiActivity.LESSON),
    HORIZON(AiActivity.LESSON),

    QUIZ_SYSTEM(AiActivity.QUIZ),
    QUIZ_DIRECTOR_SYSTEM(AiActivity.QUIZ),
    QUIZ_DIRECTOR(AiActivity.QUIZ),
    QUIZ_TASKS(AiActivity.QUIZ),
    TOPIC_FOCUS(AiActivity.QUIZ),
    LEVEL_JUDGE_SYSTEM(AiActivity.QUIZ),
    LEVEL_JUDGE(AiActivity.QUIZ),
    LEVEL_REPLACE(AiActivity.QUIZ),
    QUIZ_SOLVER_SYSTEM(AiActivity.QUIZ),
    QUIZ_SOLVER(AiActivity.QUIZ),
    QUIZ_SOLVER_SET(AiActivity.QUIZ),
    QUIZ_CRITIC_SYSTEM(AiActivity.QUIZ),
    QUIZ_CRITIC(AiActivity.QUIZ),
    QUESTION_SYSTEM(AiActivity.QUIZ),
    QUESTION(AiActivity.QUIZ),

    TOPOLOGY_TASK_SYSTEM(AiActivity.TOPOLOGY),
    TOPOLOGY_TASK(AiActivity.TOPOLOGY),
    TOPOLOGY_REPAIR(AiActivity.TOPOLOGY),
    TOPOLOGY_UNSOLVED(AiActivity.TOPOLOGY),
    TOPOLOGY_DRAW_SYSTEM(AiActivity.TOPOLOGY),
    TOPOLOGY_DRAW(AiActivity.TOPOLOGY),
    TOPOLOGY_DRAW_FIX(AiActivity.TOPOLOGY),

    INCIDENT_SYSTEM(AiActivity.INCIDENT),
    INCIDENT_START(AiActivity.INCIDENT),
    INCIDENT_FORMAT(AiActivity.INCIDENT),
    INCIDENT_STEP(AiActivity.INCIDENT),
    INCIDENT_DIAGRAM(AiActivity.INCIDENT),
    INCIDENT_REPORT(AiActivity.INCIDENT),
    INCIDENT_JUDGE_SYSTEM(AiActivity.INCIDENT),
    INCIDENT_JUDGE(AiActivity.INCIDENT),

    ASSISTANT_SYSTEM(AiActivity.ASSISTANT),
    ASSISTANT_SCREEN(AiActivity.ASSISTANT),
    ASSISTANT_INCIDENT(AiActivity.ASSISTANT),
    ASSISTANT_TOOLS(AiActivity.ASSISTANT),
    ASSISTANT_LOOKUPS(AiActivity.ASSISTANT),
    ASSISTANT_LOOKUP_RESULTS(AiActivity.ASSISTANT),
    ASSISTANT_SETTINGS(AiActivity.ASSISTANT),
    ASSISTANT_HINT(AiActivity.ASSISTANT),
    TRACE_EXPLAIN_SYSTEM(AiActivity.ASSISTANT),
    TRACE_EXPLAIN(AiActivity.ASSISTANT),

    DESIGN_REVIEW_SYSTEM(AiActivity.DESIGN_REVIEW),
    DESIGN_REVIEW(AiActivity.DESIGN_REVIEW),
    DESIGN_REVIEW_CHECK(AiActivity.DESIGN_REVIEW),

    SYLLABUS_SYSTEM(AiActivity.CURRICULUM),
    SYLLABUS(AiActivity.CURRICULUM),
    SYLLABUS_CHECK(AiActivity.CURRICULUM),
    COURSE_LESSON(AiActivity.CURRICULUM),
    NEXT_LESSON(AiActivity.CURRICULUM),
    COURSE_CONTEXT(AiActivity.CURRICULUM),
    MODULE_SYSTEM(AiActivity.CURRICULUM),
    MODULE_TASKS(AiActivity.CURRICULUM),
    MODULE_FORMAT(AiActivity.CURRICULUM),
    MODULE_REVIEW(AiActivity.CURRICULUM),
    CATEGORY_SYSTEM(AiActivity.CURRICULUM),
    CATEGORY_CHECK(AiActivity.CURRICULUM),
    CATEGORY_SOLVE(AiActivity.CURRICULUM),
    CATEGORY_ARBITER(AiActivity.CURRICULUM),
    CATEGORY_FIX(AiActivity.CURRICULUM),

    LIE_AUTHOR_SYSTEM(AiActivity.LIE),
    LIE_TRUTH(AiActivity.LIE),
    LIE_SPOIL(AiActivity.LIE),
    LIE_SOLVER_SYSTEM(AiActivity.LIE),
    LIE_CHECK(AiActivity.LIE),
    LIE_REVIEW_SYSTEM(AiActivity.LIE),
    LIE_CORRECTION(AiActivity.LIE),
    LIE_DISPUTE(AiActivity.LIE),

    SUPPORT_AUTHOR_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_PLAN(AiActivity.EXPLAIN),
    SUPPORT_SOLVER_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_SOLVER(AiActivity.EXPLAIN),
    SUPPORT_CLIENT_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_JUDGE_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_JUDGE(AiActivity.EXPLAIN),
    SUPPORT_REPLY(AiActivity.EXPLAIN),
    SUPPORT_ASK(AiActivity.EXPLAIN),
    SUPPORT_EXAM_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_EXAM(AiActivity.EXPLAIN),
    SUPPORT_MENTOR_SYSTEM(AiActivity.EXPLAIN),
    SUPPORT_REVIEW(AiActivity.EXPLAIN),

    INTERVIEW_SYSTEM(AiActivity.INTERVIEW),
    INTERVIEW_PLAN(AiActivity.INTERVIEW),
    INTERVIEW_REPLY(AiActivity.INTERVIEW),
    INTERVIEW_ASSESSOR_SYSTEM(AiActivity.INTERVIEW),
    INTERVIEW_ASSESS(AiActivity.INTERVIEW),

    PACKET_TASK_SYSTEM(AiActivity.QUIZ),
    PACKET_TASK(AiActivity.QUIZ),
    PACKET_COACH_SYSTEM(AiActivity.ASSISTANT),
    PACKET_REVIEW(AiActivity.ASSISTANT),

    ABOUT_PLAYER(null),
    ABOUT_ME(null),
    LEVEL_TASKS(null),
    LEVEL_LESSONS(null),
    LEVEL_LABS(null),
    QUIZ_TASK_TYPES(null),
    LESSON_VISUALS(null),
    RETRY_CUT_OFF(null),
    RETRY_BAD_ANSWER(null),
    PROVIDER_ORDER_SYSTEM(AiActivity.PROVIDER),
    PROVIDER_ORDER(AiActivity.PROVIDER),
    CAREER_DIRECTOR_SYSTEM(AiActivity.CAREER),
    CAREER_TURN(AiActivity.CAREER),
    CAREER_PERSON_SYSTEM(AiActivity.CAREER),
    CAREER_REPLY(AiActivity.CAREER),
    CAREER_OBSERVER_SYSTEM(AiActivity.CAREER),
    CAREER_TALK_REVIEW(AiActivity.CAREER),
    CAREER_DISPUTE(AiActivity.CAREER),

    OUTPUT_LANGUAGE(null),
    ;

    data class Placeholder(val name: String, val about: String)

    private class Source(val title: String, val about: String, val placeholders: List<Placeholder>, val text: String)

    private val source: Source by lazy {
        val path = "ai-prompts/${name.lowercase()}.txt"
        val raw = checkNotNull(AiPrompt::class.java.classLoader?.getResourceAsStream(path)) { "No $path" }
            .use { it.readBytes().toString(Charsets.UTF_8) }.replace("\r\n", "\n")
        val names = if (AppLanguage.current == AppLanguage.RU) raw.substringBefore("\n---\n") else englishNames.getValue(name.lowercase())
        val header = names.lines().map { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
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

        /** The prompts themselves are in English in any language; only their names and descriptions are translated. */
        private val englishNames: Map<String, String> by lazy {
            val raw = checkNotNull(AiPrompt::class.java.classLoader?.getResourceAsStream("ai-prompts-en.txt")) { "No ai-prompts-en.txt" }
                .use { it.readBytes().toString(Charsets.UTF_8) }.replace("\r\n", "\n")
            raw.split("=== ").drop(1).associate { it.substringBefore('\n') to it.substringAfter('\n').trim('\n') }
        }
        private val lastValues = ConcurrentHashMap<AiPrompt, Map<String, String>>()
        private val compiled = ConcurrentHashMap<String, PromptTemplate>()

        /** Whether all texts are in memory; until then a list of prompts would read a file per row. */
        @Volatile
        var isLoaded: Boolean = false
            private set

        /** Reads all texts; slow, so never on the thread of the screens. */
        fun loadAll() {
            if (isLoaded) return
            entries.forEach { it.source }
            isLoaded = true
        }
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

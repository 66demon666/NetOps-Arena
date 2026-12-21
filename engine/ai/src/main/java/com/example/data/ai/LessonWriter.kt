package com.example.data.ai

import com.example.model.LessonSection
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
import org.json.JSONArray
import org.json.JSONObject

/**
 * Writes long-form lessons in several passes instead of one short completion:
 *  1) plan — title, intro, 6–9 sections with their learning goal, key facts, diagnostics, candidate sources;
 *  2) one call per section — 300–700 words of structured text (subheadings, lists, code, comparisons);
 *  3) source check — the model keeps only real, relevant standards/docs.
 * A single "summary" paragraph (the old format) is what produced thin lessons; small/"lite" models in
 * particular write far more and better when each call has one narrow job.
 */
class LessonWriter(private val client: LiveNetworkSimulatorClient) {

    data class Progress(val step: Int, val total: Int, val label: String)

    private val authorRules = """
        Ты — ведущий сетевой инженер и автор учебных курсов. Пишешь по-русски, технически точно, для практиков.
        Правила точности:
        • Только проверяемые факты. Если не уверен в детали (номер RFC, значение таймера, синтаксис команды) — не выдумывай: опиши механизм словами.
        • Команды CLI всегда помечай платформой (Cisco IOS-XE, NX-OS, Junos, Arista EOS, Linux/iproute2, FRR) и приводи только существующие.
        • Не путай понятия и уровни модели OSI; объясняй «почему», а не только «что».
        • Термины на английском давай в скобках при первом упоминании.
    """.trimIndent()

    suspend fun write(
        config: AiConfig,
        topicTitle: String,
        topicDescription: String,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String?,
        levelTitle: String,
        specializationTitle: String,
        extraInstruction: String = "",
        onProgress: (Progress) -> Unit = {}
    ): Result<ManualArticle> = runCatching {
        onProgress(Progress(1, 3, "Составляю план урока"))
        val plan = JSONObject(
            client.completeJson(
                config,
                authorRules,
                listOf(SimTurnMessage("user", planPrompt(topicTitle, topicDescription, levelTitle, specializationTitle, extraInstruction))),
                temperature = 0.5
            ).getOrThrow()
        )
        val title = plan.optString("title").ifBlank { topicTitle }
        val outline = plan.optJSONArray("sections").toObjects()
            .map { it.optString("title").trim() to it.optString("goal").trim() }
            .filter { it.first.isNotBlank() }
            .take(10)
        require(outline.size >= 3) { "ИИ вернул слишком короткий план урока" }

        val total = outline.size + 2
        val sections = mutableListOf<LessonSection>()
        outline.forEachIndexed { i, (secTitle, goal) ->
            onProgress(Progress(i + 2, total, "Пишу раздел ${i + 1}/${outline.size}: $secTitle"))
            val body = writeSection(config, title, topicDescription, levelTitle, outline.map { it.first }, secTitle, goal, sections)
            sections += LessonSection(secTitle, body)
        }

        onProgress(Progress(total, total, "Проверяю источники"))
        val sources = checkSources(config, title, plan.optJSONArray("sources").toStrings())

        ManualArticle(
            id = "th_ai_${CurriculumTransfer.slugify(title).take(32)}_${java.util.UUID.randomUUID().toString().take(6)}",
            domain = domain,
            categoryId = categoryId,
            topicId = topicId,
            section = ManualSection.THEORY_NETWORK,
            title = title,
            summary = plan.optString("intro").ifBlank { topicDescription },
            cliSnippet = plan.optString("diagnostics"),
            keyPoints = plan.optJSONArray("keyPoints").toStrings(),
            sources = sources,
            isCustom = true,
            sourceLabel = "AI урок (${config.modelName})",
            sections = sections
        )
    }

    /** Adds the sections an existing lesson is missing (or the ones the user asked for). */
    suspend fun deepen(
        config: AiConfig,
        article: ManualArticle,
        levelTitle: String,
        focus: String,
        onProgress: (Progress) -> Unit = {}
    ): Result<ManualArticle> = runCatching {
        onProgress(Progress(1, 3, "Ищу пробелы в уроке"))
        val existingTitles = article.sections.map { it.title }
        val gapPrompt = buildString {
            appendLine("Урок «${article.title}». Вступление: ${article.summary.take(1200)}")
            if (article.keyPoints.isNotEmpty()) appendLine("Ключевые факты: ${article.keyPoints.joinToString("; ").take(1200)}")
            appendLine("Уже есть разделы: ${existingTitles.ifEmpty { listOf("—") }.joinToString("; ")}")
            appendLine("Уровень читателя: $levelTitle.")
            appendLine("Пожелание: ${focus.ifBlank { "сделать урок исчерпывающим для практикующего инженера" }}")
            appendLine()
            append(
                """Назови 3–6 НЕДОСТАЮЩИХ разделов (не повторяй существующие): механизмы, пограничные случаи, сравнения,
                |типичные ошибки и диагностика, дизайн-рекомендации, практические примеры. Ответ JSON:
                |{"sections":[{"title":"...","goal":"что читатель должен понять"}], "keyPoints":["новые ключевые факты"], "sources":["..."]}""".trimMargin()
            )
        }
        val gaps = JSONObject(client.completeJson(config, authorRules, listOf(SimTurnMessage("user", gapPrompt))).getOrThrow())
        val outline = gaps.optJSONArray("sections").toObjects()
            .map { it.optString("title").trim() to it.optString("goal").trim() }
            .filter { it.first.isNotBlank() && it.first !in existingTitles }
            .take(6)
        require(outline.isNotEmpty()) { "ИИ не нашёл, что добавить" }

        val total = outline.size + 2
        val sections = article.sections.toMutableList()
        val allTitles = existingTitles + outline.map { it.first }
        outline.forEachIndexed { i, (secTitle, goal) ->
            onProgress(Progress(i + 2, total, "Пишу раздел ${i + 1}/${outline.size}: $secTitle"))
            sections += LessonSection(
                secTitle,
                writeSection(config, article.title, article.summary, levelTitle, allTitles, secTitle, goal, sections)
            )
        }
        onProgress(Progress(total, total, "Проверяю источники"))
        val sources = checkSources(config, article.title, (article.sources + gaps.optJSONArray("sources").toStrings()).distinct())
        article.copy(
            sections = sections,
            keyPoints = (article.keyPoints + gaps.optJSONArray("keyPoints").toStrings()).distinct(),
            sources = sources,
            sourceLabel = if (article.isCustom) article.sourceLabel else "Built-in + AI"
        )
    }

    private fun planPrompt(
        topicTitle: String,
        topicDescription: String,
        levelTitle: String,
        specializationTitle: String,
        extraInstruction: String
    ) = """
        Спланируй ИСЧЕРПЫВАЮЩИЙ урок по теме «$topicTitle». Описание темы: $topicDescription.
        Читатель: уровень $levelTitle, специализация «$specializationTitle». ${extraInstruction.ifBlank { "" }}
        Урок должен закрывать тему целиком: зачем это нужно и какую проблему решает; как устроено (механизм по шагам,
        форматы/состояния/таймеры/алгоритмы); варианты и сравнения; дизайн и лучшие практики; типичные ошибки и
        их симптомы; диагностика и траблшутинг; связь с соседними темами.
        Ответ JSON:
        {
          "title": "заголовок урока",
          "intro": "вступление 4–6 предложений: что это, зачем, что читатель узнает",
          "sections": [{"title": "раздел", "goal": "что именно объяснить в разделе"}],   // 6–9 разделов в логическом порядке
          "keyPoints": ["8–12 ключевых фактов, каждый — законченная мысль с конкретикой"],
          "diagnostics": "команды диагностики с пометкой платформы и комментарием к каждой (#)",
          "sources": ["точные названия стандартов, RFC (номер + название), документации вендоров"]
        }
    """.trimIndent()

    private suspend fun writeSection(
        config: AiConfig,
        lessonTitle: String,
        intro: String,
        levelTitle: String,
        outline: List<String>,
        sectionTitle: String,
        goal: String,
        written: List<LessonSection>
    ): String {
        val prompt = buildString {
            appendLine("Урок «$lessonTitle». Вступление: ${intro.take(800)}")
            appendLine("План урока: ${outline.joinToString(" → ")}")
            if (written.isNotEmpty()) {
                appendLine("Уже написано (не повторяй): ${written.joinToString("; ") { "${it.title}: ${it.body.take(160).replace('\n', ' ')}…" }}")
            }
            appendLine("Уровень читателя: $levelTitle.")
            appendLine()
            appendLine("Напиши раздел «$sectionTitle». Цель раздела: ${goal.ifBlank { sectionTitle }}.")
            appendLine("Объём 300–700 слов. Формат — лёгкий markdown:")
            appendLine("• подзаголовки строкой «### …»; абзацы по 2–4 предложения — текст читают с телефона;")
            appendLine("• списки «- …» и пошаговые «1. …»; важные термины **жирным**;")
            appendLine("• примеры конфигов/выводов в блоках ```bash / ```cisco и т.п. с первой строкой-комментарием о платформе;")
            appendLine("• сравнения — таблицей «| A | B |» (не больше 4 колонок);")
            appendLine("• выноски: «> [!KEY] главное», «> [!TIP] совет», «> [!WARN] типичная ошибка» — 1–3 на раздел.")
            appendLine(LessonVisualSpec.RULE)
            appendLine("Дай конкретику: числа, поля заголовков, состояния, таймеры, реальные симптомы в выводе команд.")
            append("""Ответ JSON: {"body": "текст раздела"}""")
        }
        val raw = client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.6).getOrThrow()
        return JSONObject(raw).optString("body").trim().ifBlank { error("Пустой раздел «$sectionTitle»") }
    }

    private suspend fun checkSources(config: AiConfig, lessonTitle: String, candidates: List<String>): List<String> {
        if (candidates.isEmpty()) return emptyList()
        val prompt = """
            Урок «$lessonTitle». Кандидаты в источники:
            ${candidates.joinToString("\n") { "- $it" }}
            Оставь только те, что действительно существуют И относятся к теме урока. Исправь неточные названия RFC.
            Удали сомнительные. Ответ JSON: {"sources": ["..."]}
        """.trimIndent()
        return client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.1)
            .mapCatching { JSONObject(it).optJSONArray("sources").toStrings() }
            .getOrDefault(candidates)
    }

    private fun JSONArray?.toObjects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.toStrings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).trim().takeIf { s -> s.isNotBlank() } }
}

/** Visual blocks the app draws natively (keep in sync with LessonVisuals in the app). */
object LessonVisualSpec {
    val RULE: String = """
        • ОБЯЗАТЕЛЬНО хотя бы одна визуализация в разделе, где она уместна (приложение рисует их само):
          ```sequence — обмен сообщениями, строки «A -> B: сообщение», ответ «B --> A: ответ», «note: пояснение» (до 5 участников);
          ```flow — алгоритм/состояния, по шагу на строку или «A -> B -> C», решение — строка с «?» в начале;
          ```packet — заголовок протокола, строки «Поле: биты» в порядке следования (упаковка по 32 бита);
          ```stack — инкапсуляция от внешнего заголовка к внутреннему: «Ethernet | IP | UDP | VXLAN | Inner Ethernet»;
          ```bars — сравнение чисел, строки «метка: число единица».
        Не рисуй ASCII-схемы — используй эти блоки.
    """.trimIndent()
}

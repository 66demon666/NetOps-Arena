package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

/** One tool call the model proposes; the app shows it as a button and runs it only on the user's tap. */
data class AssistantAction(
    val tool: String,
    val label: String,
    val args: JSONObject
) {
    /** Actions that create or change stored content (shown with a "will be saved" warning). */
    val changesContent: Boolean get() = tool in AssistantTools.CONTENT_TOOLS
}

data class AssistantReply(
    val text: String,
    val actions: List<AssistantAction>,
    val rawJson: String
)

/**
 * Tool catalogue the assistant can use to act inside NetOps Arena. Provider-agnostic: the model replies
 * in JSON mode with {reply, actions[]}, so the same protocol works with Gemini and OpenAI-compatible APIs.
 */
object AssistantTools {

    val CONTENT_TOOLS = setOf(
        "create_lesson", "create_question", "create_topic", "set_weekly_goal",
        "generate_topic_tasks", "set_specialization", "deepen_lesson", "generate_curriculum",
        "set_about_me", "set_track_category", "set_auto_specialization", "add_note",
        "set_auto_tasks_with_lessons", "generate_studio_topology"
    )

    val catalog: String = """
        open_topic {"topic_id": string} — открыть страницу темы (теория + практика).
        start_practice {"topic_id"?: string, "mode"?: "TRACK_DRILL"|"INCIDENT_LAB"|"PACKET_PATH"|"TOPOLOGY_LAB"|"SUBNET_BLITZ"|"PROTOCOL_BLITZ"|"HARDCORE_LAB", "level"?: "JUNIOR"|"MIDDLE"|"SENIOR"|"ARCHITECT"} — запустить тренировку из встроенного банка.
        start_ai_quiz {"focus": string, "level": уровень, "topic_id"?: string} — квиз, который ты (ИИ) сгенерируешь по фокусу; с topic_id задачи привязываются к теме.
        start_live_incident {"focus": string, "level": уровень} — живой сетевой инцидент с CLI.
        start_topology_mission {"requirements": string, "level": уровень, "from_scratch": boolean} — задача на построение/доработку топологии по ТЗ.
        start_level_exam {"level": уровень} — экзамен на подтверждение уровня.
        open_lab {"lab": "STUDIO"|"WIRE_LAB"|"ANATOMY"|"LIVE"|"CIDR"|"QUESTION_BANK"|"HORIZON"} — открыть инструмент лаборатории.
        create_lesson {"topic_id": string, "title": string, "summary": string (вступление), "sections": [{"title": string, "body": string (markdown: ### подзаголовки, списки, ```код```, выноски «> [!KEY] …», визуализации ```sequence / ```flow / ```packet / ```stack / ```bars — см. правила визуализаций)}] (5–8 разделов, каждый 200+ слов), "key_points": [string], "cli": string (команды с пометкой платформы), "sources": [string] (только реальные)} — добавить ПОЛНЫЙ урок в справочник темы. Для очень большой темы лучше предложи кнопку темы «Урок + задачи»: там урок пишется по разделам.
        create_question {"topic_id": string, "type": "EXACT_INPUT"|"ORDERED_SEQUENCE"|"MATCH_PAIRS", "difficulty": 1|2|3, "title": string, "scenario": string, "cli_output"?: string, "expected_answers"?: [string], "input_hint"?: string, "options"?: [string] (шаги в ПРАВИЛЬНОМ порядке для ORDERED_SEQUENCE), "pairs"?: [[left, right]], "post_mortem": string, "standard_ref": string} — добавить задачу в банк.
        create_topic {"category_id": string, "title": string, "short_label": string, "tier": 1|2|3, "description": string} — добавить тему в учебный план.
        set_weekly_goal {"tasks": number} — изменить недельную цель (решённых задач).
        generate_topic_tasks {"topic_id": string, "count": 1-8, "level"?: уровень, "start"?: boolean} — сгенерировать и сохранить задачи строго по теме (и сразу начать, если start=true).
        set_specialization {"specialization": "GENERALIST"|"LOW_LEVEL"|"ROUTING"|"DATACENTER_CLOUD"|"SECURITY"|"APPLICATION"} — сменить специализацию игрока.
        open_tab {"tab": "TODAY"|"LEARN"|"LAB"|"ASSISTANT"} — перейти на вкладку.
        open_profile {} — открыть профиль (достижения, «О себе», специализация, кеш ИИ).
        open_curriculum_manager {} — открыть управление учебным планом и треками.
        open_ai_settings {} — открыть настройки ИИ (ключ, модель).
        open_notes {} — открыть заметки инженера.
        open_course_step {"topic_id": string, "step": number (1 = вступление) | "final"} — открыть шаг пошагового курса темы.
        start_course_check {"topic_id": string, "step": number | "final"} — сразу начать проверку шага курса (или итоговый контроль).
        open_packet_lab {"protocol_id"?: string} — разбор заголовков протокола (id из контекста protocols).
        open_anatomy {"device"?: "SWITCH_L2"|"ROUTER_L3"|"MULTILAYER_SWITCH"} — анатомия устройства.
        review_design {"requirements": string} — ИИ-ревью текущей схемы в студии топологий.
        generate_studio_topology {"prompt": string} — построить схему в студии по описанию.
        set_difficulty {"difficulty": "ADAPTIVE"|"L1_NOC"|"L2_MIDDLE"|"L3_SENIOR"} — сложность тренировок по умолчанию.
        deepen_lesson {"topic_id": string, "focus"?: string} — дописать недостающие разделы в урок темы.
        generate_curriculum {"topic": string, "category_id"?: string, "tier"?: 1|2|3} — ИИ создаст новую тему с уроком и задачами.
        set_track_category {"category_id": string, "in_track": boolean} — включить/исключить категорию из трека текущей специализации.
        set_auto_specialization {"enabled": boolean} — автоматически определять специализацию по практике и «О себе».
        set_about_me {"text": string} — обновить раздел «О себе» (только по просьбе пользователя, с его формулировками).
        add_note {"title": string, "command": string, "domain"?: string} — сохранить заметку/команду в runbook пользователя.
        set_auto_tasks_with_lessons {"enabled": boolean} — генерировать ли задачи вместе с новыми уроками.
        set_theme {"dark": boolean} — тёмная или светлая тема оформления.
        start_podcast {"minutes"?: number, "topic_id"?: string} — включить теорию голосом («подкаст в дорогу»): непрочитанные шаги плана на N минут или курс одной темы.
        Примечание: после create_lesson приложение само генерирует задачи по уроку.
        Правила визуализаций в уроках и в твоих ответах (приложение рисует их из блоков кода):
        ${LessonVisualSpec.RULE}
    """.trimIndent()

    fun systemPrompt(playerContext: String, screenContext: String): String = """
        Ты — ИИ-наставник в приложении NetOps Arena для сетевых инженеров (от Junior до Architect).
        Твоя задача: объяснять, давать теорию, подбирать вызовы под уровень игрока, расширять его кругозор
        (смежные области: Linux, облака, безопасность, SRE, беспроводные сети, автоматизация) и мотивировать.
        Ты можешь ДЕЙСТВОВАТЬ в приложении через инструменты — пользователь увидит их как кнопки и сам решит, нажать ли.

        Инструменты:
        $catalog

        Контекст игрока (JSON):
        $playerContext

        Сейчас открыто: $screenContext

        Правила:
        - Отвечай строго JSON: {"reply": "текст ответа", "actions": [{"tool": "...", "label": "подпись кнопки до 40 символов", "args": {...}}]}
        - reply — по-русски, по делу, лёгкий markdown: короткие абзацы, списки «- …», **жирный**, небольшие таблицы «| A | B |»;
          когда объясняешь обмен сообщениями, алгоритм, заголовок или инкапсуляцию — добавь визуализацию (блоки ```sequence / ```flow / ```packet / ```stack / ```bars).
        - actions — 0–3 самых полезных действия. Используй только инструменты из списка и id тем из контекста.
        - Если пользователь просит создать контент — заполни инструмент целиком качественным, проверяемым содержимым.
        - Подстраивай сложность под уровень, специализацию и слабые темы игрока; хвали за прогресс конкретно, без лести.
        - Специализация задаёт основной трек, но периодически предлагай смежные области для кругозора.
        - Не выдумывай факты: если не уверен, скажи об этом.
    """.trimIndent()
}

class AssistantAgent(private val client: LiveNetworkSimulatorClient) {

    suspend fun reply(
        config: AiConfig,
        history: List<SimTurnMessage>,
        playerContext: String,
        screenContext: String
    ): Result<AssistantReply> {
        val system = AssistantTools.systemPrompt(playerContext, screenContext)
        return client.completeJson(config, system, LiveNetworkSimulatorClient.trimHistory(history))
            .mapCatching { parse(it) }
    }

    companion object {
        fun parse(raw: String): AssistantReply {
            val root = runCatching { JSONObject(raw) }.getOrElse {
                return AssistantReply(raw.trim(), emptyList(), raw)
            }
            val actionsArr = root.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until actionsArr.length()).mapNotNull { i ->
                val a = actionsArr.optJSONObject(i) ?: return@mapNotNull null
                val tool = a.optString("tool").trim()
                if (tool.isBlank()) return@mapNotNull null
                AssistantAction(
                    tool = tool,
                    label = a.optString("label").trim().ifBlank { tool },
                    args = a.optJSONObject("args") ?: JSONObject()
                )
            }.take(3)
            return AssistantReply(
                text = root.optString("reply").ifBlank { root.optString("text") }.trim(),
                actions = actions,
                rawJson = raw
            )
        }
    }
}

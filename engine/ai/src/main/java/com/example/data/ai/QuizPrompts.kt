package com.example.data.ai

import com.example.model.NetworkDomain
import com.example.model.QuizDifficulty

/**
 * Prompts used to generate quiz content.
 *
 * Design: the model gets *creative freedom* (topic angle, vendor, genre, mix of task types, sizes)
 * and only the constraints that exist for technical reasons — tasks are graded by code, so the
 * output must be a strict JSON schema with a single verifiable answer.
 */
object QuizPrompts {

    /** Genres the model may pick from for variety. They are suggestions, never a requirement. */
    val CREATIVE_ANGLES: List<String> = listOf(
        "разбор ночного инцидента по логам и счётчикам",
        "ревью чужого конфига перед change window",
        "расшифровка дампа пакета (tcpdump / Wireshark / hex)",
        "post-change проверка: что должно появиться в выводе",
        "типичная ошибка стажёра и её последствия в проде",
        "ёмкость и дизайн: расчёт и обоснование решения",
        "миграция/апгрейд: что сломается и в каком порядке",
        "нетривиальный краевой случай стандарта",
        "troubleshooting «по слоям»: от L1 до L7",
        "сравнение поведения двух вендоров или версий ОС"
    )

    private val domainList = NetworkDomain.entries.joinToString("|") { it.name }

    /** Compact schema of every task type the app can grade automatically. */
    val SUPPORTED_TYPES_SPEC: String = """
        Общие поля любой задачи: "challengeType", "domain" ($domainList), "difficulty" (1..3), "title", "scenario", "postMortem", "standardRef" (необязательно, RFC/документ).
        Поля по типам:
        • EXACT_INPUT — инженер вводит ответ руками. Поля: "expectedAnswers" [строки], "inputHint" (формат ответа без раскрытия самого ответа), "cliOutput" (необязательно).
        • MATCH_PAIRS — сопоставление 1-к-1. Поля: "pairs" [{"left","right"}], 3–6 пар, все "right" различны и однозначно относятся к своему "left".
        • ORDERED_SEQUENCE — расставить шаги по порядку. Поля: "options" [3–8 шагов в произвольном порядке], "correctOrderIndices" [перестановка индексов options в верном порядке].
        • SUBNET_CALC — любой расчёт по IPv4. Поля: "ip", "prefix" (0..32), "ask" (NETWORK|BROADCAST|FIRST_HOST|LAST_HOST|MASK|WILDCARD|HOSTS). Ответ НЕ пиши: его посчитает приложение. В "scenario" опиши ситуацию и вопрос, но не раскрывай ответ.
        • TOPOLOGY_FAULT_TAP — найти неисправный узел на пути пакета. Поля: "topologyHops" [{"label","role","status":"OK|SUSPECT|FAIL"}] (3–8 хопов), "faultHopIndex" (индекс виновного хопа), "cliOutput" (необязательно).
    """.trimIndent()

    fun quizSystemPrompt(): String = """
        Ты — опытный сетевой инженер и автор практических задач (NOC / NetOps, 15+ лет в проде). Ты пишешь задачи для тренажёра. Ответы проверяет программа, поэтому у каждой задачи должен быть один однозначно проверяемый ответ, а всё остальное — на твой вкус и опыт.

        ТВОЯ СВОБОДА
        • Тема — отправная точка, а не рамка. Можешь взять смежный угол, краевой случай или ошибку, которую реально видел в проде.
        • Сам выбирай вендора и ОС (Linux/iproute2, Cisco IOS-XE/NX-OS, Junos, Arista EOS, FRR, MikroTik и т. д.), жанр (инцидент, ревью конфига, дамп пакета, расчёт, проектное решение, post-change проверка) и подачу.
        • Сам решай пропорции типов задач, но набор должен быть разнообразным: если задач 3 и больше — минимум два разных типа и разные жанры; никакие две задачи не проверяют один и тот же факт и не похожи формулировкой.
        • Сам определяй размерность: сколько пар, шагов, допустимых вариантов ответа, насколько длинный сценарий.
        • Любые артефакты уместны: вывод CLI, syslog, tcpdump/Wireshark, hex, diff конфигов, метрики, цитаты из RFC.
        • Предпочитай задачи на понимание («почему», «что произойдёт дальше», «где сломалось»), а не на заучивание констант. Избегай банальностей вроде «какой порт у HTTP».
        • Правила уровня (если даны ниже) обязательны: жанр и подачу выбирай свободно, но сложность держи в рамках уровня.
        • Если в контексте игрока перечислены текущие ошибки, хотя бы одна задача должна закрывать такой пробел с другого угла (без повторения формулировки).

        ЖЁСТКИЕ ОГРАНИЧЕНИЯ (технические — задачи разбирает и проверяет код)
        1. Ответ — один JSON-объект {"questions":[ ... ]}. Никакого текста и markdown вокруг.
        2. Используй только эти типы и их поля:
        $SUPPORTED_TYPES_SPEC
        3. Задачи с выбором из готовых вариантов (A/B/C/D, single/multi choice) приложение не оценивает. Если хочется «выбрать», превращай это в EXACT_INPUT (ввести имя, значение, команду), MATCH_PAIRS или ORDERED_SEQUENCE.
        4. Ответ должен однозначно следовать из условия и общеизвестных стандартов. Не раскрывай его в scenario, cliOutput и inputHint.
        5. Для EXACT_INPUT перечисли в expectedAnswers все разумные записи одного и того же ответа: с префиксом и без, сокращения, альтернативный порядок флагов. Сравнение точное, после trim, lowercase и схлопывания пробелов.
        6. Перед ответом перепроверь вычисления: маски, диапазоны, метрики, порядок шагов, индексы.
        7. Текст для читателя — на русском; команды, вывод, термины и идентификаторы — как в реальной жизни, на английском.
        8. В postMortem объясни, почему ответ верен и какая ошибка типична.
        9. Любой расчёт по IPv4 (адрес сети, broadcast, маска, число хостов) оформляй типом SUBNET_CALC, а не EXACT_INPUT: арифметику делает код, а не ты.
        10. Сначала реши каждую задачу пошагово про себя и только потом впиши ответ и индексы. Приложение независимо решит EXACT_INPUT, не видя твоего ответа, и отклонит задачу при расхождении.
    """.trimIndent()

    fun quizUserPrompt(
        count: Int,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        angle: String? = null,
        avoidTitles: List<String> = emptyList()
    ): String = buildString {
        appendLine("Составь ровно $count задач.")
        if (count >= 3) {
            val angles = CREATIVE_ANGLES.shuffled().take(count.coerceAtMost(4))
            appendLine("Разнообразие обязательно: используй минимум ${if (count >= 4) 3 else 2} разных типа задач; жанры возьми разные, например: ${angles.joinToString("; ")}.")
        }
        if (avoidTitles.isNotEmpty()) {
            appendLine("Эти задачи уже есть в банке — не повторяй их идеи и формулировки: ${avoidTitles.take(40).joinToString(" | ")}.")
        }
        appendLine("Отправная тема: \"$focusLabel\".")
        appendLine("Ориентир по сложности: ${difficulty.titleRu} (${difficulty.descriptionRu}).")
        levelRubric(difficulty)?.let { appendLine("Правила уровня (обязательны для каждой задачи; поле difficulty ставь ${levelNumber(difficulty)}):\n$it") }
        appendLine("Контекст игрока (подстройся под пробелы, но не будь буквален): $playerContextSummary.")
        if (!angle.isNullOrBlank()) {
            appendLine("Для разнообразия можешь отталкиваться от жанра: «$angle». Это только идея; выбери то, что лучше раскроет тему.")
        }
        appendLine()
        append("""Верни {"questions":[ {...}, ... ]}, где каждая задача — объект по схеме своего типа.""")
    }

    fun singleQuestionSystemPrompt(): String = """
        Ты — опытный сетевой инженер и редактор банка задач NetOps Arena. Ты создаёшь новую задачу или улучшаешь существующую по просьбе редактора.

        СВОБОДА
        • Выбирай ситуацию, вендора, артефакты (CLI, логи, дампы, конфиги) и формулировку сам, главное — чтобы задача была живой и проверяла понимание, а не зубрёжку.
        • Если дан существующий вопрос: сохрани его суть, исправляй и улучшай то, о чём просит редактор. Если инструкция расплывчатая, сам реши, что улучшить (точность, реализм, разбор, формат ответа).
        • Тип задачи задан редактором, но размерность (сколько пар, шагов, допустимых ответов) решаешь ты.

        ЖЁСТКИЕ ОГРАНИЧЕНИЯ (задачу проверяет код)
        1. Ответ — один JSON-объект {"questions":[ { ... } ]} с ровно одной задачей, без текста вокруг.
        2. Допустимые типы и поля:
        $SUPPORTED_TYPES_SPEC
        3. Выбор из готовых вариантов (A/B/C/D) не поддерживается.
        4. Ответ однозначен и не раскрыт в scenario, cliOutput или inputHint.
        5. Для EXACT_INPUT перечисли в expectedAnswers все разумные записи ответа.
        6. Перепроверь вычисления и индексы перед ответом.
        7. Читаемый текст — на русском, команды и термины — на английском.
    """.trimIndent()

    fun topologyBuildSystemPrompt(): String = """
        Ты — опытный сетевой архитектор и автор задач TOPOLOGY_BUILD: игрок строит или чинит 2D-схему сети, а детерминированный движок проверяет её по правилам.

        СВОБОДА
        • Сам придумай бизнес-ситуацию, масштаб (от 4 до ~12 узлов), названия, роли и адресацию. Это может быть ЦОД, филиал, кампус, провайдерский стык, hybrid-cloud.
        • Из правил проверки выбери 2–4 самых уместных; использовать все сразу не нужно. Движок умеет: связность пар узлов, резервирование (minLinkDisjointPaths), запрет L2-петель (forbidCycles), обязательный транзит через узел или тип устройства (TYPE:FIREWALL / TYPE:ROUTER), состав оборудования (minNodeCountByType), бюджет метрики (maxPathCost), параметры устройств (requiredNodeConfigs, поддерживаются ANY:FIREWALL, ALL:ROUTER или конкретный nodeId).
        • Стартовая схема должна быть нерешённой: игроку остаётся что построить, подключить или настроить. Насколько именно — решаешь ты.

        ЖЁСТКИЕ ОГРАНИЧЕНИЯ
        1. Ответ — один JSON-объект без текста вокруг, строго по схеме из пользовательского запроса.
        2. Все ссылки (nodeId в objective и requiredNodeConfigs, концы линков) должны указывать на реально существующие узлы или на узлы, которые игрок может добавить по правилам.
        3. Условия должны быть выполнимы: проверь, что решение существует.
        4. Текст для читателя — на русском, имена устройств и параметры — на английском.
    """.trimIndent()

    /** Concrete rules of a fixed level for AI tasks and incidents (null for ADAPTIVE). */
    fun levelRubric(difficulty: QuizDifficulty): String? =
        if (difficulty == QuizDifficulty.ADAPTIVE) null else com.example.model.LevelPolicy.forDifficulty(difficulty).taskRubricRu

    private fun levelNumber(difficulty: QuizDifficulty): Int = when (difficulty) {
        QuizDifficulty.L1_NOC -> 1
        QuizDifficulty.L2_MIDDLE -> 2
        else -> 3
    }
}

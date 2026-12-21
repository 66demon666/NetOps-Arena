package com.example.model

/** How hints are offered during a task. */
enum class HintMode { SHOWN, ON_REQUEST, NONE }

/**
 * What a level actually changes. One table for the task picker, the session screen, the live
 * incident and every AI prompt, so Junior/Middle/Senior feel different everywhere.
 */
data class LevelPolicy(
    val level: EngineerLevel,
    /** Task difficulties (1..3) allowed first; [fallbackDifficulties] when the pool is too small. */
    val difficulties: IntRange,
    val fallbackDifficulties: IntRange,
    /** Preferred difficulty inside the window. */
    val targetDifficulty: Int,
    /** Highest course-section level offline fact tasks are drawn from. */
    val factMaxLevel: Int,
    val hints: HintMode,
    /** Live incident: show ready-made next commands. */
    val suggestedCommands: Boolean,
    val xpMultiplier: Float,
    /** Rules for AI-generated tasks and incidents of this level. */
    val taskRubricRu: String,
    /** Rules for AI-written lessons for this level. */
    val lessonRubricRu: String
) {
    companion object {
        private val JUNIOR = LevelPolicy(
            level = EngineerLevel.JUNIOR,
            difficulties = 1..1, fallbackDifficulties = 1..2, targetDifficulty = 1, factMaxLevel = 1,
            hints = HintMode.SHOWN, suggestedCommands = true, xpMultiplier = 1.0f,
            taskRubricRu = """
                Уровень Junior: ровно одна неисправность с явными симптомами; вывод CLI короткий (до 15 строк),
                ключевая строка в нём есть и читается без экспертного опыта; базовые команды одного вендора;
                термины кратко поясняются в сценарии; без ловушек и ложных следов; у EXACT_INPUT обязательно inputHint с форматом.
            """.trimIndent(),
            lessonRubricRu = """
                Читатель — Junior: объясняй с нуля, через аналогии и пошаговые примеры; каждый новый термин поясняй;
                одна-две базовые команды с разбором вывода; меньше внутренностей реализации, больше «зачем» и «как проверить».
            """.trimIndent()
        )
        private val MIDDLE = LevelPolicy(
            level = EngineerLevel.MIDDLE,
            difficulties = 1..3, fallbackDifficulties = 1..3, targetDifficulty = 2, factMaxLevel = 2,
            hints = HintMode.ON_REQUEST, suggestedCommands = true, xpMultiplier = 1.15f,
            taskRubricRu = """
                Уровень Middle: одна первопричина плюс один отвлекающий симптом; нужно сопоставить два источника
                (лог и show-вывод, дамп и таблицу); вывод CLI реалистичный, с лишними строками; допускается второй вендор;
                ответ требует понимания механизма, а не только знания команды; inputHint — только если формат неочевиден.
            """.trimIndent(),
            lessonRubricRu = """
                Читатель — Middle: механизмы и состояния протокола, типовые сбои и их диагностика по логам,
                сравнение вендоров, таблицы «симптом → причина → проверка».
            """.trimIndent()
        )
        private val SENIOR = LevelPolicy(
            level = EngineerLevel.SENIOR,
            difficulties = 2..3, fallbackDifficulties = 1..3, targetDifficulty = 3, factMaxLevel = 3,
            hints = HintMode.NONE, suggestedCommands = false, xpMultiplier = 1.35f,
            taskRubricRu = """
                Уровень Senior: многошаговый инцидент — каскад или две связанные причины; шумные логи и ложный след;
                несколько вендоров и уровней стека (L2→L3→приложение); ответ — точная команда, значение или порядок действий;
                без подсказок формата; ограничения продакшна (окно работ, SLA, риск изменения).
            """.trimIndent(),
            lessonRubricRu = """
                Читатель — Senior: внутренности реализации (FIB/ASIC, таймеры, state machine), граничные случаи,
                масштаб и производительность, разбор реальных аварий, компромиссы настроек.
            """.trimIndent()
        )
        private val ARCHITECT = SENIOR.copy(
            level = EngineerLevel.ARCHITECT,
            difficulties = 3..3, fallbackDifficulties = 2..3, xpMultiplier = 1.5f,
            taskRubricRu = SENIOR.taskRubricRu + "\n" + """
                Уровень Architect: вдобавок — проектные решения: выбор между вариантами с обоснованием,
                отказоустойчивость, рост в 10 раз, стоимость и операционная сложность, неоднозначные требования.
            """.trimIndent(),
            lessonRubricRu = """
                Читатель — Architect: проектирование и компромиссы, референсные архитектуры, отказоустойчивость,
                масштабирование, миграции, критерии выбора технологий.
            """.trimIndent()
        )

        fun of(level: EngineerLevel): LevelPolicy = when (level) {
            EngineerLevel.JUNIOR -> JUNIOR
            EngineerLevel.MIDDLE -> MIDDLE
            EngineerLevel.SENIOR -> SENIOR
            EngineerLevel.ARCHITECT -> ARCHITECT
        }

        /** Policy of a chosen difficulty; ADAPTIVE follows the player's measured level. */
        fun forDifficulty(difficulty: QuizDifficulty, adaptiveLevel: EngineerLevel = EngineerLevel.JUNIOR): LevelPolicy =
            of(levelOf(difficulty, adaptiveLevel))

        fun levelOf(difficulty: QuizDifficulty, adaptiveLevel: EngineerLevel = EngineerLevel.JUNIOR): EngineerLevel = when (difficulty) {
            QuizDifficulty.L1_NOC -> EngineerLevel.JUNIOR
            QuizDifficulty.L2_MIDDLE -> EngineerLevel.MIDDLE
            QuizDifficulty.L3_SENIOR -> EngineerLevel.SENIOR
            QuizDifficulty.ADAPTIVE -> adaptiveLevel
        }
    }
}

package com.warfarellen.netops.arena.model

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
    val taskRubric: String,
    /** Rules for AI-written lessons for this level. */
    val lessonRubric: String,
    /** Rules for AI-made packet-builder tasks and protocol-debugger traces. */
    val labRubric: String
) {
    companion object {
        private val JUNIOR = LevelPolicy(
            level = EngineerLevel.JUNIOR,
            difficulties = 1..1, fallbackDifficulties = 1..2, targetDifficulty = 1, factMaxLevel = 1,
            hints = HintMode.SHOWN, suggestedCommands = true, xpMultiplier = 1.0f,
            taskRubric = """
                Junior level: exactly one fault with obvious symptoms; short CLI output (up to 15 lines) whose key line is
                readable without expert experience; basic commands of a single vendor; terms are briefly explained in the
                scenario; no traps or false trails; one step of reasoning is enough and the answer is basic knowledge, not a rare
                command or a vendor-specific workaround; EXACT_INPUT must have an inputHint describing the answer format.
            """.trimIndent(),
            lessonRubric = """
                Reader is a Junior: explain from scratch with analogies and step-by-step examples; define every new term;
                one or two basic commands with a walk-through of their output; less implementation internals, more "why" and "how to verify".
            """.trimIndent(),
            labRubric = """
                Junior: the simplest everyday form of the protocol; ask only about its main fields and states; explain every term;
                wrong options are clearly different; a fault has one obvious cause.
            """.trimIndent()
        )
        private val MIDDLE = LevelPolicy(
            level = EngineerLevel.MIDDLE,
            difficulties = 1..3, fallbackDifficulties = 1..3, targetDifficulty = 2, factMaxLevel = 2,
            hints = HintMode.ON_REQUEST, suggestedCommands = true, xpMultiplier = 1.15f,
            taskRubric = """
                Middle level: one root cause plus one distracting symptom; the player must correlate two sources
                (log and show output, dump and table); realistic CLI output with extra lines; a second vendor is allowed;
                the answer requires understanding the mechanism and at least two facts from the data, not one textbook association; inputHint only if the format is not obvious.
            """.trimIndent(),
            lessonRubric = """
                Reader is a Middle engineer: protocol mechanisms and states, typical failures and log-based diagnosis,
                vendor comparisons, "symptom -> cause -> check" tables.
            """.trimIndent(),
            labRubric = """
                Middle: include the fields and states that show how the mechanism works (flags, message types, timers, options);
                wrong options are plausible neighbours; a fault is found by comparing the states of both sides.
            """.trimIndent()
        )
        private val SENIOR = LevelPolicy(
            level = EngineerLevel.SENIOR,
            difficulties = 2..3, fallbackDifficulties = 1..3, targetDifficulty = 3, factMaxLevel = 3,
            hints = HintMode.NONE, suggestedCommands = false, xpMultiplier = 1.35f,
            taskRubric = """
                Senior level: a multi-step incident - a cascade or two related causes; noisy logs and a false trail;
                several vendors and stack layers (L2 -> L3 -> application); the answer is an exact command, value or order of actions;
                build the task backwards: first pick two facts, layers or protocols that influence each other, then a key that is
                wrong if either is ignored, then the data that shows both; the obvious textbook diagnosis must be the wrong answer;
                a task solved by one known command, one symptom-to-cause association or a plain subnet calculation is NOT Senior,
                however long the story is; no format hints; production constraints (change window, SLA, change risk).
            """.trimIndent(),
            lessonRubric = """
                Reader is a Senior engineer: implementation internals (FIB/ASIC, timers, state machines), edge cases,
                scale and performance, real outage analyses, configuration trade-offs.
            """.trimIndent(),
            labRubric = """
                Senior: a realistic complex form of the same protocol where it exists (VLAN tags, tunnels, extensions, retransmission,
                renegotiation, a relay); ask about non-obvious fields and states, not textbook constants; wrong options are typical expert
                mistakes; a fault has a misleading symptom. Never add layers or messages the protocol does not have.
            """.trimIndent()
        )
        private val ARCHITECT = SENIOR.copy(
            level = EngineerLevel.ARCHITECT,
            difficulties = 3..3, fallbackDifficulties = 2..3, xpMultiplier = 1.5f,
            taskRubric = SENIOR.taskRubric + "\n" + """
                Architect level: in addition - design decisions: choosing between options with justification,
                fault tolerance, 10x growth, cost and operational complexity, ambiguous requirements.
            """.trimIndent(),
            lessonRubric = """
                Reader is an Architect: design and trade-offs, reference architectures, fault tolerance,
                scaling, migrations, technology selection criteria.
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

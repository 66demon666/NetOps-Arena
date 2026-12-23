package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty

/**
 * Prompts used to generate quiz content.
 *
 * The texts are in [AiPrompt]. Their design: the model gets *creative freedom* (topic angle, vendor, genre, mix of task types, sizes)
 * and only the constraints that exist for technical reasons — tasks are graded by code, so the
 * output must be a strict JSON schema with a single verifiable answer.
 */
object QuizPrompts {

    /** Genres the model may pick from for variety. They are suggestions, never a requirement. */
    val CREATIVE_ANGLES: List<String> = listOf(
        "analysis of a night-time incident from logs and counters",
        "review of someone else's config before a change window",
        "decoding a packet dump (tcpdump / Wireshark / hex)",
        "post-change verification: what must appear in the output",
        "a typical junior mistake and its consequences in production",
        "capacity and design: a calculation and a justified decision",
        "migration/upgrade: what breaks and in which order",
        "a non-trivial edge case of a standard",
        "layer-by-layer troubleshooting from L1 to L7",
        "comparing the behaviour of two vendors or OS versions"
    )

    private fun taskTypes(): String = AiPrompt.QUIZ_TASK_TYPES.text("domains" to NetworkDomain.entries.joinToString("|") { it.name })

    fun quizSystemPrompt(): String = AiPrompt.QUIZ_SYSTEM.text("task_types" to taskTypes())

    fun quizUserPrompt(
        count: Int,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        angle: String? = null,
        avoidTitles: List<String> = emptyList(),
        plan: List<String> = emptyList()
    ): String = AiPrompt.QUIZ_TASKS.text(
        "count" to count,
        "plan" to plan.joinToString("\n") { "- $it" },
        "genres" to if (count >= 3) CREATIVE_ANGLES.shuffled().take(count.coerceAtMost(4)).joinToString("; ") else "",
        "type_count" to if (count >= 4) 3 else 2,
        "avoid" to avoidTitles.take(40).joinToString(" | "),
        "topic" to focusLabel,
        "difficulty" to difficulty.name,
        "level_number" to levelNumber(difficulty),
        "level_rules" to levelRubric(difficulty),
        "player" to playerContextSummary,
        "genre" to angle
    )

    fun singleQuestionSystemPrompt(): String = AiPrompt.QUESTION_SYSTEM.text("task_types" to taskTypes())

    /** Concrete rules of a fixed level for AI tasks and incidents (null for ADAPTIVE). */
    fun levelRubric(difficulty: QuizDifficulty): String? =
        if (difficulty == QuizDifficulty.ADAPTIVE) null else com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(difficulty).taskRubric

    internal fun levelNumber(difficulty: QuizDifficulty): Int = when (difficulty) {
        QuizDifficulty.L1_NOC -> 1
        QuizDifficulty.L2_MIDDLE -> 2
        else -> 3
    }
}

package com.warfarellen.netops.arena.model

/** A problem the novice solves after the explanation. [idea] is the piece of knowledge it needs. */
data class ExplainProblem(val question: String, val options: List<String>, val answer: Int, val idea: String, val why: String)

/** What the player explains and what the novice will be asked; the problems stay hidden until the exam. */
data class ExplainPlan(val topic: String, val novice: String, val opening: String, val problems: List<ExplainProblem>) {
    companion object {
        const val PROBLEMS = 3
    }
}

/** One line of the talk. */
data class TalkLine(val isPlayer: Boolean, val text: String)

/** The novice's answer: [choice] is null when the explanation did not cover the problem. */
data class ExplainAnswer(val choice: Int?, val thinking: String)

data class ExplainResult(val answers: List<ExplainAnswer>, val solved: List<Boolean>) {
    val score: Int get() = solved.count { it }

    /** Every solved problem counts, all of them together give a bonus. */
    fun xp(level: Int): Int = if (score == 0) 0 else (score * 15 + if (score == solved.size) 15 else 0) * (1 + level.coerceIn(1, 3)) / 2

    companion object {
        /** The key decides, not the model. Several independent exams must all solve a problem for it to count. */
        fun of(problems: List<ExplainProblem>, exams: List<List<ExplainAnswer>>): ExplainResult {
            val solved = problems.mapIndexed { i, p -> exams.isNotEmpty() && exams.all { it.getOrNull(i)?.choice == p.answer } }
            // A failed problem shows the exam where it failed.
            val shown = problems.mapIndexed { i, p ->
                (exams.firstOrNull { it.getOrNull(i)?.choice != p.answer } ?: exams.firstOrNull())?.getOrNull(i) ?: ExplainAnswer(null, "")
            }
            return ExplainResult(shown, solved)
        }
    }
}

object ExplainGuard {
    fun problems(plan: ExplainPlan): List<String> = buildList {
        if (plan.opening.isBlank()) add("opening is empty")
        if (plan.problems.size != ExplainPlan.PROBLEMS) add("needs exactly ${ExplainPlan.PROBLEMS} problems")
        plan.problems.forEachIndexed { i, p ->
            val n = i + 1
            if (p.question.length < 20) add("problem $n has no full question")
            if (p.options.size !in 3..4) add("problem $n needs 4 options")
            if (p.options.map { it.trim().lowercase() }.distinct().size != p.options.size) add("problem $n has equal options")
            if (p.answer !in p.options.indices) add("problem $n has no right option")
            if (p.why.isBlank() || p.idea.isBlank()) add("problem $n has no idea or why")
            if (p.question.length > 30 && plan.opening.contains(p.question, ignoreCase = true)) add("opening gives away problem $n")
        }
        if (plan.problems.map { it.idea.trim().lowercase() }.distinct().size != plan.problems.size) add("problems must need different ideas")
    }
}

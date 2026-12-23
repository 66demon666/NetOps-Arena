package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/** A problem the novice solves after the explanation. [idea] is the piece of knowledge it needs. */
data class ExplainProblem(val question: String, val options: List<String>, val answer: Int, val idea: String, val why: String)

/** A ready explanation the player may choose. [UNCLEAR]: the novice understands nothing and asks again; [WRONG]: the novice believes it. */
data class ExplainMove(val kind: Kind, val text: String, val reaction: String, val choice: Int? = null, val thinking: String = "") {
    enum class Kind { CLEAR, UNCLEAR, WRONG }
}

/** One question of the novice with ready explanations. The step with number N teaches what problem N needs. */
data class ExplainStep(val question: String, val moves: List<ExplainMove>)

/**
 * What the player explains and what the novice will be asked; the problems stay hidden until the exam.
 * With [steps] the case can be played without a model, by choosing explanations.
 */
data class ExplainPlan(
    val topic: String, val novice: String, val opening: String, val problems: List<ExplainProblem>,
    val id: String = "", val title: String = topic, val level: Int = 1, val lessonId: String? = null, val steps: List<ExplainStep> = emptyList()
) {
    companion object {
        const val PROBLEMS = 3
    }
}

/** One line of the talk. */
data class TalkLine(val isPlayer: Boolean, val text: String)

/** The novice's answer: [choice] is null when the explanation did not cover the problem. */
data class ExplainAnswer(val choice: Int?, val thinking: String)

/** A talk made of ready explanations. Nothing here needs a model: every move already says what the novice will do with it. */
data class ExplainRun(val step: Int = 0, val unclear: Int = 0, val tried: Set<Int> = emptySet(), val taught: List<ExplainMove?> = emptyList()) {
    val patience: Int get() = PATIENCE - unclear

    fun isOver(plan: ExplainPlan): Boolean = step >= plan.steps.size

    fun pick(plan: ExplainPlan, index: Int): ExplainRun {
        val move = plan.steps.getOrNull(step)?.moves?.getOrNull(index) ?: return this
        return when {
            index in tried -> this
            move.kind != ExplainMove.Kind.UNCLEAR -> copy(step = step + 1, tried = emptySet(), taught = taught + move)
            // Out of patience: the novice goes on without this piece of knowledge.
            unclear >= PATIENCE -> copy(step = step + 1, tried = emptySet(), taught = taught + null)
            else -> copy(unclear = unclear + 1, tried = tried + index)
        }
    }

    fun result(plan: ExplainPlan): ExplainResult {
        val answers = plan.problems.indices.map { i -> taught.getOrNull(i)?.let { ExplainAnswer(it.choice, it.thinking) } ?: ExplainAnswer(null, "") }
        return ExplainResult(answers, answers.mapIndexed { i, a -> a.choice == plan.problems[i].answer })
    }

    companion object {
        const val PATIENCE = 1
    }
}

/** Cases written by a model are kept in the player's list. */
object ExplainCodec {
    fun encodeAll(plans: List<ExplainPlan>): String = JSONArray(plans.map { p ->
        JSONObject().put("id", p.id).put("title", p.title).put("topic", p.topic).put("novice", p.novice).put("opening", p.opening).put("level", p.level)
            .put("problems", JSONArray(p.problems.map { JSONObject().put("q", it.question).put("options", JSONArray(it.options)).put("answer", it.answer).put("idea", it.idea).put("why", it.why) }))
    }).toString()

    /** Entries that cannot be played are skipped. */
    fun decodeAll(raw: String): List<ExplainPlan> {
        val all = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until all.length()).mapNotNull { i ->
            runCatching {
                val o = all.getJSONObject(i)
                val problems = o.getJSONArray("problems")
                ExplainPlan(
                    o.getString("topic"), o.getString("novice"), o.getString("opening"),
                    (0 until problems.length()).map { problems.getJSONObject(it) }.map { p ->
                        val options = p.getJSONArray("options")
                        ExplainProblem(p.getString("q"), (0 until options.length()).map(options::getString), p.getInt("answer"), p.getString("idea"), p.getString("why"))
                    },
                    id = o.getString("id"), title = o.getString("title"), level = o.getInt("level")
                )
            }.getOrNull()?.takeIf { it.id.isNotBlank() && ExplainGuard.problems(it).isEmpty() }
        }
    }
}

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

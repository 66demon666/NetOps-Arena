package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogCodec
import com.warfarellen.netops.arena.model.DialogGuard
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogResult
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.ExamAnswer
import com.warfarellen.netops.arena.model.ExamProblem
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.NotedPoint
import com.warfarellen.netops.arena.model.PointMark
import com.warfarellen.netops.arena.model.Repeats
import com.warfarellen.netops.arena.model.TicketAct
import com.warfarellen.netops.arena.model.TicketTurn
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

val DialogRole.activity: AiActivity get() = when (this) { DialogRole.CLIENT -> AiActivity.EXPLAIN; DialogRole.INTERVIEWER -> AiActivity.INTERVIEW; DialogRole.COLLEAGUE -> AiActivity.CAREER }

/** A mark with the player's words it rests on; [verdict] is the answer to the player's objection, given once. */
data class TalkFinding(val mark: Talk.Mark, val quote: String, val verdict: Verdict? = null) {
    data class Verdict(val stands: Boolean, val comment: String)
}

/** What the player did in a talk with a person of the company. What it changes is decided by the game. */
data class TalkReview(val findings: List<TalkFinding>, val promise: Pair<Talk.PromiseKind, String>?) {
    fun toTalk(run: DialogRun): Talk = Talk(findings.filter { it.verdict?.stands != false }.map { it.mark }, promise, run.isSecretTold)
}

/**
 * What the player asks for. [subject] is the topic for the client's problem or the text of the vacancy; [lesson] is what the player
 * has just read. With a blank subject the model invents a case unlike the [known] ones.
 */
data class DialogRequest(
    val role: DialogRole, val levelTitle: String, val subject: String = "", val lesson: String = "", val track: InterviewTrack = InterviewTrack.GENERAL, val known: List<String> = emptyList(),
    /** Who calls; when it is null the app draws lots. */
    val client: ClientKind? = null
)

/**
 * AI side of the talks. Before a talk an author prepares its topics; during it the character reacts and may ask one more
 * question, while [DialogRun] decides whether it is asked; at the end the client solves new problems and an assessor
 * reviews the player's words. A free talk ends with [observe] instead: marks from a closed list, which the player can [dispute].
 * The values of the prompts come from [DialogPrompts].
 */
class DialogAi(
    private val random: Random = Random.Default,
    private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>
) {
    constructor(client: LiveNetworkSimulatorClient) : this(complete = { config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    enum class Step { PLAN, CHECK }

    suspend fun prepare(config: AiConfig, asked: DialogRequest, onStep: (Step) -> Unit = {}): Result<DialogPlan> {
        val request = asked.copy(client = asked.client ?: ClientKind.entries.random(random))
        val area = DialogPrompts.area(request.known, random, request.client.takeIf { request.role == DialogRole.CLIENT })
        return AiStages.retrying { previous ->
            onStep(Step.PLAN)
            val plan = complete(config, DialogPrompts.authorSystem(request.role), DialogPrompts.plan(request, area) + AiErrors.retryNote(previous), 0.8)
                .parsing { shuffled(parsePlan(request, it)) }.getOrElse { return@retrying Result.failure(it) }
            val problems = DialogGuard.problems(plan) + listOfNotNull(offTopic(request, plan))
            if (problems.isNotEmpty()) return@retrying Result.failure(InvalidGeneratedContentException("plan", problems))
            if (request.role != DialogRole.CLIENT || config.depthFor(request.role.activity) == AiDepth.FAST) return@retrying Result.success(plan)
            // Someone who knows the subject but not the key must come to the same answers.
            onStep(Step.CHECK)
            complete(config, AiPrompt.SUPPORT_SOLVER_SYSTEM.text(), DialogPrompts.solver(plan), 0.1).parsing { JSONObject(it) to parseAnswers(it, plan) }.mapCatching { (json, answers) ->
                if (!json.optBoolean("ok", true)) throw InvalidGeneratedContentException("plan", listOf("an expert found a mistake in the case: ${json.optString("problem").take(300)}"))
                val wrong = plan.topics.indices.filter { answers[it].choice != plan.topics[it].problem?.answer }
                if (wrong.isNotEmpty()) throw InvalidGeneratedContentException("plan", wrong.map { "an expert chose another answer in problem ${it + 1}: ${answers[it].thinking.take(200)}" })
                plan
            }
        }
    }

    private fun offTopic(r: DialogRequest, plan: DialogPlan): String? =
        if (r.role != DialogRole.CLIENT || r.subject.isBlank()) null
        else RequestMatch.problem(r.subject, listOf(plan.about, plan.opening, plan.ticket?.cause.orEmpty()) + plan.topics.flatMap { t -> t.points + t.question + listOfNotNull(t.problem).flatMap { it.options + it.question + it.why } })

    /** The character's turn. A question that was asked before is refused once; [DialogRun] drops it if it comes again. */
    suspend fun reply(config: AiConfig, run: DialogRun, levelTitle: String): Result<DialogRun> {
        if (run.isFixing) return serve(config, run)
        var hasRefused = false
        return AiStages.retrying(attempts = 2) { previous ->
            complete(config, DialogPrompts.characterSystem(run.plan), DialogPrompts.reply(run, levelTitle) + AiErrors.retryNote(previous), if (run.plan.role.isFree) 0.8 else 0.6).parsing { raw ->
                val json = JSONObject(raw)
                val remark = json.optString("remark").trim()
                val question = json.optString("question").trim()
                if (remark.isEmpty() && question.isEmpty()) throw AiErrors.empty()
                val noted = parseNoted(json.optJSONArray("said"), run)
                val isSecretTold = run.isSecretTold || json.optBoolean("told_reason")
                parseEnd(json)?.let { why ->
                    if (run.canEnd(why)) return@parsing run.end(remark.ifEmpty { question }, why, noted).copy(isSecretTold = isSecretTold)
                    // Its words say goodbye, so they do not fit a talk that goes on.
                    if (!hasRefused) {
                        hasRefused = true
                        throw InvalidGeneratedContentException("reply", listOf("it is too early to end the talk, go on with end \"NO\""))
                    }
                }
                if (!hasRefused && question.isNotEmpty() && run.canFollowUp && Repeats.isRepeat(question, run.asked)) {
                    hasRefused = true
                    throw InvalidGeneratedContentException("reply", listOf("the question \"$question\" was asked before, ask about something else or leave question empty"))
                }
                run.reply(remark, question, noted).copy(isSecretTold = isSecretTold)
            }
        }
    }

    /** First what the message asks for, then the client's words about what came of it. */
    private suspend fun serve(config: AiConfig, run: DialogRun): Result<DialogRun> {
        val (json, turn) = AiStages.retrying(attempts = 2) { previous ->
            complete(config, AiPrompt.SUPPORT_JUDGE_SYSTEM.text(), DialogPrompts.judge(run) + AiErrors.retryNote(previous), 0.1).parsing { raw -> JSONObject(raw).let { it to parseTurn(it, run) } }
        }.getOrElse { return Result.failure(it) }
        return AiStages.retrying(attempts = 2) { previous ->
            complete(config, DialogPrompts.characterSystem(run.plan), DialogPrompts.serve(run, turn, json.optString("other").trim()) + AiErrors.retryNote(previous), 0.8).parsing { raw ->
                val answer = JSONObject(raw)
                val next = run.serve(answer.optString("remark").trim().ifEmpty { throw AiErrors.empty() }, turn, parseNoted(json.optJSONArray("said"), run))
                // Who has just been helped still wants to understand it.
                val why = parseEnd(answer)?.takeIf { next.isFixing && next.canEnd(it) }
                if (why == null) next else next.copy(isOver = true, ended = why)
            }
        }
    }

    private fun parseEnd(json: JSONObject): DialogRun.End? = json.optString("end").trim().uppercase().let { end -> DialogRun.End.entries.firstOrNull { it.name == end } }

    /** What the player has said, by number of topic and point. The words must really be there, and the same words do not count for two points. */
    private fun parseNoted(list: JSONArray?, run: DialogRun): List<NotedPoint> = list.objects().mapNotNull { o ->
        val (topic, point) = o.optString("point").split('.').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
        val quote = DialogGuard.quote(o.optString("quote"), run.said)
        if (quote.isBlank() || point - 1 !in run.plan.topics.getOrNull(topic - 1)?.points.orEmpty().indices || topic - 1 !in DialogPrompts.openTopics(run)) null else NotedPoint(topic - 1, point - 1, quote)
    }.sortedBy { it.topic != run.topic }.distinctBy { it.quote.lowercase() }.filter { n -> run.noted.none { it.quote.equals(n.quote, ignoreCase = true) } }

    /** The client's week later and the review of the player's words, or only the review for an interview. */
    suspend fun finish(config: AiConfig, run: DialogRun, levelTitle: String): Result<DialogResult> = when (run.plan.role) {
        DialogRole.INTERVIEWER -> assess(config, run, levelTitle)
        DialogRole.COLLEAGUE -> error("A free talk ends with observe()")
        // Who is still without the net meets no new problem.
        DialogRole.CLIENT -> (if (run.isFixing && run.ticket?.isFixed(run.plan.ticket!!) != true) Result.success(DialogResult.ofExam(run, emptyList())) else exam(config, run)).map { exam ->
            // The exam decides; without a review the result is only shorter.
            val review = if (config.depthFor(run.plan.role.activity) == AiDepth.FAST) null else assess(config, run, levelTitle).getOrElse { if (it is CancellationException) throw it else null }
            if (review == null) exam
            else exam.copy(marks = exam.marks.map { m -> review.marks.firstOrNull { it.topic == m.topic }?.copy(score = m.score, exam = m.exam) ?: m }, summary = review.summary, advice = review.advice)
        }
    }

    /** What the player did in a free talk. */
    suspend fun observe(config: AiConfig, run: DialogRun): Result<TalkReview> = AiStages.retrying(attempts = 2) { previous ->
        complete(config, DialogPrompts.assessorSystem(run.plan.role), DialogPrompts.observe(run) + AiErrors.retryNote(previous), 0.2).parsing { parseMarks(it, run) }
    }

    suspend fun dispute(config: AiConfig, run: DialogRun, finding: TalkFinding, objection: String): Result<TalkFinding.Verdict> = AiStages.retrying(attempts = 2) { previous ->
        complete(config, DialogPrompts.assessorSystem(run.plan.role), DialogPrompts.dispute(run, finding, objection) + AiErrors.retryNote(previous), 0.2).parsing { raw ->
            val json = JSONObject(raw)
            if (!json.has("stands")) throw InvalidGeneratedContentException("dispute", listOf("needs \"stands\""))
            TalkFinding.Verdict(json.getBoolean("stands"), json.optString("comment").trim())
        }
    }

    /** DEEP holds the exam twice, and a problem counts only if it was solved both times: a lucky guess does not pass. */
    private suspend fun exam(config: AiConfig, run: DialogRun): Result<DialogResult> {
        val exams = (1..passes(config, run)).map {
            AiStages.retrying(attempts = 2) { previous ->
                complete(config, AiPrompt.SUPPORT_EXAM_SYSTEM.text(), DialogPrompts.exam(run) + AiErrors.retryNote(previous), 0.1).parsing { parseAnswers(it, run.plan) }
            }.getOrElse { return Result.failure(it) }
        }
        return Result.success(DialogResult.ofExam(run, exams))
    }

    /** DEEP asks two assessors who do not know about each other and takes the middle of their scores. */
    private suspend fun assess(config: AiConfig, run: DialogRun, levelTitle: String): Result<DialogResult> {
        val all = (1..passes(config, run)).map {
            AiStages.retrying(attempts = 2) { previous ->
                complete(config, DialogPrompts.assessorSystem(run.plan.role), DialogPrompts.assess(run, levelTitle) + AiErrors.retryNote(previous), 0.2).parsing { parseReview(it, run) }
            }.getOrElse { return Result.failure(it) }
        }
        val first = all.first()
        return Result.success(first.copy(marks = first.marks.mapIndexed { i, m -> m.copy(score = all.sumOf { it.marks[i].score } / all.size) }))
    }

    private fun passes(config: AiConfig, run: DialogRun) = if (config.depthFor(run.plan.role.activity) == AiDepth.DEEP) 2 else 1

    /** Models like to put the right option first, so the app decides the order. */
    private fun shuffled(plan: DialogPlan) = plan.copy(topics = plan.topics.map { t ->
        t.copy(problem = t.problem?.let { p ->
            val right = p.options.getOrNull(p.answer)
            val options = p.options.shuffled(random)
            p.copy(options = options, answer = if (right == null) -1 else options.indexOf(right))
        })
    })

    companion object {
        private fun JSONArray?.strings(): List<String> = (0 until (this?.length() ?: 0)).map { this!!.optString(it).trim() }.filter { it.isNotEmpty() }
        private fun JSONArray?.objects(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }

        private fun letter(raw: String): Int? =
            Regex("^\\W*([A-D])(?![A-Za-z])").find(raw.trim().uppercase())?.groupValues?.get(1)?.let { DialogPrompts.LETTERS.indexOf(it) }

        fun parsePlan(request: DialogRequest, raw: String): DialogPlan {
            val json = JSONObject(raw)
            fun text(key: String) = json.optString(key).trim()
            return when (request.role) {
                DialogRole.CLIENT -> {
                    val name = request.subject.ifBlank { text("topic") }.ifBlank { throw InvalidGeneratedContentException("plan", listOf("topic is empty")) }
                    DialogPlan(request.role, text("name"), text("title").take(90).ifBlank { name }, name, text("opening"), ticket = DialogCodec.ticket(json, request.client ?: ClientKind.ORDINARY), topics = json.optJSONArray("problems").objects().map { o ->
                        DialogTopic(
                            "", o.optString("ask").trim(), listOf(o.optString("idea").trim()),
                            problem = ExamProblem(o.optString("question").trim(), o.optJSONArray("options").strings().map { it.replace(Regex("^[A-D][).:]\\s+"), "") }, letter(o.optString("answer")) ?: -1, o.optString("why").trim())
                        )
                    })
                }
                DialogRole.INTERVIEWER -> DialogPlan(
                    request.role, text("interviewer"), text("position"), text("company"), text("opening"),
                    json.optJSONArray("topics").objects().take(DialogPlan.INTERVIEW_SIZE.last).map { DialogTopic(it.optString("title").trim(), it.optString("question").trim(), it.optJSONArray("expects").strings()) },
                    track = request.track
                )
                DialogRole.COLLEAGUE -> error("A free talk is not prepared by a model")
            }
        }

        /** Numbers the ticket does not have are ignored by [com.warfarellen.netops.arena.model.TicketState]. */
        fun parseTurn(json: JSONObject, run: DialogRun): TicketTurn {
            fun numbers(ids: List<String>) = ids.mapNotNull { Regex("([CSXU])\\s*(\\d+)").find(it.uppercase()) }.map { it.groupValues[1] to it.groupValues[2].toInt() - 1 }
            val last = run.said.takeLast(1)
            // An order counts only with its words, and never when the referee itself has sorted them as a question.
            val asked = json.optJSONArray("told").objects().filter { it.optString("kind").trim().lowercase() == "asks" }.map { it.optString("words").trim() }.filter { it.isNotEmpty() }
            val ordered = json.optJSONArray("acts").objects().filter { act ->
                val words = DialogGuard.quote(act.optString("words"), last)
                words.isNotBlank() && asked.none { words in it || it in words }
            }.map { it.optString("id") }
            val tone = json.optString("tone").trim().uppercase()
            // Some models answer with a list.
            val words = json.optJSONArray("unclear")?.strings()?.firstOrNull() ?: json.optString("unclear")
            val unclear = if (tone == "RUDE" || run.plan.ticket?.kind == ClientKind.ADVANCED) "" else DialogGuard.quote(words, last).take(60)
            return TicketTurn(
                numbers(json.optJSONArray("checks").strings()).filter { it.first == "C" }.map { it.second },
                numbers(ordered).mapNotNull { (letter, i) -> when (letter) { "S" -> TicketAct.Kind.STEP; "X" -> TicketAct.Kind.TRAP; "U" -> TicketAct.Kind.UNDO; else -> null }?.let { TicketAct(it, i) } },
                unclear, isRude = tone == "RUDE", isHarmless = tone == "KIND" || json.optString("other").isNotBlank()
            )
        }

        fun parseAnswers(raw: String, plan: DialogPlan): List<ExamAnswer> {
            val byNumber = JSONObject(raw).optJSONArray("answers").objects().associateBy { it.optInt("number") }
            return plan.topics.mapIndexed { i, t ->
                val o = byNumber[i + 1] ?: throw InvalidGeneratedContentException("answers", listOf("needs one entry for each of the ${plan.topics.size} problems"))
                ExamAnswer(letter(o.optString("choice"))?.takeIf { it in t.problem?.options.orEmpty().indices }, o.optString("thinking").trim())
            }
        }

        fun parseMarks(raw: String, run: DialogRun): TalkReview {
            val json = JSONObject(raw)
            val marks = json.optJSONArray("marks") ?: throw InvalidGeneratedContentException("review", listOf("needs \"marks\""))
            val promise = json.optJSONObject("promise")?.let { p ->
                Talk.PromiseKind.entries.firstOrNull { it.name == p.optString("kind").trim().uppercase() }?.let { kind -> p.optString("text").trim().trim('.', '«', '»', '“', '”', '"').take(120).takeIf { it.isNotEmpty() }?.let { kind to it } }
            }
            val found = marks.objects().mapNotNull { m ->
                val mark = Talk.Mark.entries.firstOrNull { it.name == m.optString("mark").trim().uppercase() } ?: return@mapNotNull null
                DialogGuard.quote(m.optString("quote"), run.said).takeIf { it.isNotBlank() }?.let { TalkFinding(mark, it) }
            }.distinctBy { it.mark }.filter { it.mark != Talk.Mark.PROMISED || promise != null }
            return TalkReview(found, promise.takeIf { found.any { it.mark == Talk.Mark.PROMISED } })
        }

        fun parseReview(raw: String, run: DialogRun): DialogResult {
            val json = JSONObject(raw)
            val byNumber = json.optJSONArray("topics").objects().associateBy { it.optInt("number") }
            // Every topic is assessed, also a skipped one: its answer may have been given elsewhere.
            val marks = run.plan.topics.indices.map { i ->
                val o = byNumber[i + 1]?.takeIf { it.has("score") } ?: throw InvalidGeneratedContentException("assessment", listOf("needs an entry with a score for topic ${i + 1}"))
                val said = o.optJSONArray("points").objects().associateBy { it.optInt("point") }
                val points = run.plan.topics[i].points.indices.map { p ->
                    val mark = said[p + 1]
                    val state = PointMark.State.entries.firstOrNull { it.name == mark?.optString("state")?.trim()?.uppercase() } ?: PointMark.State.NOT
                    val quote = DialogGuard.quote(mark?.optString("quote").orEmpty(), run.said)
                    // What was heard during the talk does not disappear at the end.
                    val heard = run.noted.firstOrNull { it.topic == i && it.point == p }
                    if (state == PointMark.State.NOT) heard?.let { PointMark(PointMark.State.PARTLY, it.quote) } ?: PointMark(state) else PointMark(state, quote.ifBlank { heard?.quote.orEmpty() })
                }
                val isComplete = points.isNotEmpty() && points.all { it.state == PointMark.State.SAID }
                DialogMark(
                    i, o.optInt("score").coerceIn(if (isComplete) DialogMark.GOOD else 0, DialogMark.MAX), points,
                    o.optString("good").trim(), if (isComplete && o.optInt("score") >= DialogMark.MAX) "" else o.optString("missing").trim(), o.optString("better").trim()
                )
            }
            return DialogResult(marks, json.optString("summary").trim(), json.optJSONArray("advice").strings().take(3))
        }
    }
}

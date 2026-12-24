package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.LieTask
import com.warfarellen.netops.arena.model.LieTaskGuard
import com.warfarellen.netops.arena.model.SubnetEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class CorrectionGrade { RIGHT, PARTIAL, WRONG }

data class CorrectionReview(val grade: CorrectionGrade, val comment: String)

data class DisputeReview(val isFalse: Boolean, val comment: String)

/**
 * AI side of "catch the AI lying". The danger is a second, unintended mistake, so a task is made in steps: a true text,
 * then one statement is spoiled in a separate request, then a solver that does not know the key looks for every
 * mistake. The task is kept only if the solver finds exactly the planted one.
 */
class LieAi(private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>) {

    constructor(client: LiveNetworkSimulatorClient) : this({ config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    suspend fun generate(config: AiConfig, topic: String, levelTitle: String, level: Int, onStep: (Step) -> Unit = {}): Result<LieTask> =
        withContext(Dispatchers.Default) { write(config, topic, levelTitle, level, onStep) }

    private suspend fun write(config: AiConfig, topic: String, levelTitle: String, level: Int, onStep: (Step) -> Unit): Result<LieTask> {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        val rounds = 3
        repeat(rounds) {
            onStep(Step.TRUTH)
            val note = if (problems.isEmpty()) AiErrors.retryNote(failure) else ""
            val truth = complete(config, AiPrompt.LIE_AUTHOR_SYSTEM.text(), truthPrompt(topic, levelTitle, problems) + note, 0.8).parsing(::parseTruth)
                .getOrElse { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it); failure = it; return@repeat }
            problems = listOfNotNull(RequestMatch.problem(topic, listOf(truth.title, truth.intro) + truth.statements)) +
                truth.statements.flatMap { SubnetFacts.problems(it) }
            if (problems.isEmpty() && config.depthFor(AiActivity.LIE) == AiDepth.DEEP) {
                problems = findMistakes(config, truth.title, truth.statements)
                    .getOrElse { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it); failure = it; return@repeat }
                    .map { "statement ${it.first + 1} is wrong: ${it.second}" }
            }
            if (problems.isNotEmpty()) { failure = InvalidGeneratedContentException("text", problems); return@repeat }

            onStep(Step.LIE)
            val task = complete(config, AiPrompt.LIE_AUTHOR_SYSTEM.text(), spoilPrompt(truth, levelTitle), 0.7).parsing { spoil(truth, it, level) }
                .getOrElse { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it); failure = it; return@repeat }
            problems = LieTaskGuard.problems(task)
            if (problems.isNotEmpty()) { failure = InvalidGeneratedContentException("task", problems); return@repeat }

            onStep(Step.CHECK)
            val found = findMistakes(config, task.title, task.statements)
                .getOrElse { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it); failure = it; return@repeat }
            problems = keyProblems(task, found)
            if (problems.isEmpty()) return Result.success(task)
            failure = InvalidGeneratedContentException("task", problems)
        }
        return Result.failure(failure ?: AiErrors.empty())
    }

    /** All statements an independent reader considers false, with the reason. */
    private suspend fun findMistakes(config: AiConfig, title: String, statements: List<String>): Result<List<Pair<Int, String>>> =
        complete(config, AiPrompt.LIE_SOLVER_SYSTEM.text(), solverPrompt(title, statements), 0.1).parsing { parseMistakes(it, statements.size) }

    /** The place is already right; this only judges the words, so a slip here never takes the win away. */
    suspend fun reviewCorrection(config: AiConfig, task: LieTask, correction: String): Result<CorrectionReview> = AiStages.retrying(attempts = 2) {
        complete(config, AiPrompt.LIE_REVIEW_SYSTEM.text(), correctionPrompt(task, correction), 0.2).parsing { raw ->
            val json = JSONObject(raw)
            val grade = CorrectionGrade.entries.firstOrNull { it.name == json.optString("grade").trim().uppercase() } ?: throw AiErrors.empty()
            CorrectionReview(grade, json.optString("comment").trim())
        }
    }

    /** Checks a statement the app holds for true but the player does not. */
    suspend fun reviewDispute(config: AiConfig, statement: String, topic: String, objection: String): Result<DisputeReview> = AiStages.retrying(attempts = 2) {
        complete(config, AiPrompt.LIE_REVIEW_SYSTEM.text(), disputePrompt(statement, topic, objection), 0.1).parsing { raw ->
            val json = JSONObject(raw)
            if (!json.has("isFalse")) throw AiErrors.empty()
            DisputeReview(json.getBoolean("isFalse"), json.optString("comment").trim())
        }
    }

    enum class Step { TRUTH, LIE, CHECK }

    data class Truth(val title: String, val intro: String, val statements: List<String>)

    companion object {
        fun truthPrompt(topic: String, levelTitle: String, problems: List<String>): String =
            AiPrompt.LIE_TRUTH.text("topic" to topic, "level" to levelTitle, "problems" to problems.joinToString("; ").take(600))

        fun parseTruth(raw: String): Truth {
            val json = JSONObject(raw)
            val list = json.optJSONArray("statements") ?: throw AiErrors.empty()
            val statements = (0 until list.length()).map { list.optString(it).trim() }.filter { it.isNotEmpty() }.take(LieTaskGuard.SIZE.last)
            if (statements.size < LieTaskGuard.SIZE.first) throw InvalidGeneratedContentException("text", listOf("needs 6 statements"))
            return Truth(json.optString("title").trim(), json.optString("intro").trim(), statements)
        }

        fun spoilPrompt(truth: Truth, levelTitle: String): String =
            AiPrompt.LIE_SPOIL.text("title" to truth.title, "statements" to numbered(truth.statements), "level" to levelTitle)

        private fun numbered(statements: List<String>) = statements.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")

        /** Only the chosen statement can change: the others are taken from [truth], whatever the model says. */
        fun spoil(truth: Truth, raw: String, level: Int): LieTask {
            val json = JSONObject(raw)
            val index = json.optInt("number", 0) - 1
            if (index !in truth.statements.indices) throw InvalidGeneratedContentException("task", listOf("number must be 1-${truth.statements.size}"))
            return LieTask(
                id = "ai_lie_" + java.util.UUID.randomUUID().toString().take(8),
                title = truth.title, intro = truth.intro,
                statements = truth.statements.mapIndexed { i, s -> if (i == index) json.optString("false").trim() else s },
                lieIndex = index, truth = truth.statements[index],
                proof = json.optString("proof").trim(), cost = json.optString("cost").trim(), level = level
            )
        }

        fun solverPrompt(title: String, statements: List<String>): String =
            AiPrompt.LIE_CHECK.text("title" to title, "statements" to numbered(statements))

        fun parseMistakes(raw: String, count: Int): List<Pair<Int, String>> {
            val checks: JSONArray = JSONObject(raw).optJSONArray("checks") ?: throw AiErrors.empty()
            val entries = (0 until checks.length()).mapNotNull { checks.optJSONObject(it) }.associateBy { it.optInt("number") - 1 }
            if ((0 until count).any { it !in entries }) throw InvalidGeneratedContentException("review", listOf("needs one entry for each of the $count statements"))
            return entries.filter { (i, o) -> i in 0 until count && o.optString("verdict").trim().equals("FALSE", ignoreCase = true) }
                .map { (i, o) -> i to o.optString("why") }.sortedBy { it.first }
        }

        fun keyProblems(task: LieTask, found: List<Pair<Int, String>>): List<String> = buildList {
            if (found.none { it.first == task.lieIndex }) add("the planted mistake was not recognised as one: \"${task.statements[task.lieIndex]}\"")
            found.filter { it.first != task.lieIndex }.forEach { (i, why) -> add("another statement is wrong or doubtful: \"${task.statements[i]}\" ($why)") }
        }

        fun correctionPrompt(task: LieTask, correction: String): String = AiPrompt.LIE_CORRECTION.text(
            "title" to task.title, "false_statement" to task.statements[task.lieIndex], "truth" to task.truth, "proof" to task.proof,
            "answer" to correction.take(1500)
        )

        fun disputePrompt(statement: String, topic: String, objection: String): String =
            AiPrompt.LIE_DISPUTE.text("topic" to topic, "statement" to statement, "objection" to objection.take(1500))
    }
}

/** Address arithmetic in a statement is checked by the subnet calculator, not by a model. */
internal object SubnetFacts {
    private val prefix = Regex("(?<![\\d./])(\\d{1,3}(?:\\.\\d{1,3}){3})?/(\\d{1,2})(?!\\d)")
    private val mask = Regex("(?<![\\d.])255(?:\\.\\d{1,3}){3}(?![\\d.]*\\d)")
    private val hosts = Regex("(\\d[\\d ]*)\\s*(?:usable |доступн\\S* |рабоч\\S* )?(?:hosts|хост|узл)", RegexOption.IGNORE_CASE)

    /** Looks only at statements about one single prefix: with several it is not clear which one a number belongs to. */
    fun problems(statement: String): List<String> {
        val m = prefix.findAll(statement).toList().singleOrNull() ?: return emptyList()
        val bits = m.groupValues[2].toInt()
        if (bits > 32) return if (':' in statement) emptyList() else listOf("/$bits is not an IPv4 prefix")
        if (':' in statement) return emptyList()
        val calc = SubnetEngine.calculate(m.groupValues[1].ifEmpty { "10.0.0.0" }, bits).takeIf { it.isValid } ?: return emptyList()
        return buildList {
            mask.find(statement)?.let { if (it.value != calc.subnetMask) add("/$bits is ${calc.subnetMask}, not ${it.value}") }
            hosts.find(statement)?.groupValues?.get(1)?.filter { it.isDigit() }?.toLongOrNull()?.let {
                if (bits in 1..30 && it != calc.usableHosts) add("/$bits has ${calc.usableHosts} usable hosts, not $it")
            }
        }
    }
}

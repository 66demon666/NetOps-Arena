package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.LessonSectionsCodec
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** What the check of a whole category changed. [packs] are in course order. */
data class CategoryReviewResult(
    val packs: List<ImportedCurriculumPackDto>,
    val duplicates: Int = 0,
    val brokenTasks: Int = 0,
    val newTasks: Int = 0,
    val rewrittenArticles: Int = 0,
    val reordered: Boolean = false,
    /** Problems the last check still saw and code could not solve by removing a task. */
    val unresolved: Int = 0,
    /** Not null when the AI part of the check did not run; code checks were still applied. */
    val error: String? = null
) {
    val changed: Boolean get() = duplicates + brokenTasks + newTasks + rewrittenArticles > 0 || reordered
}

sealed interface CategoryReviewStep {
    data object Checking : CategoryReviewStep
    data class Fixing(val index: Int, val total: Int, val lessonTitle: String) : CategoryReviewStep
}

/** Problems found in a category. Tasks are named by their id, lessons by their topic id. */
internal data class CategoryFindings(
    /** Task to remove -> why. */
    val duplicates: Map<String, String> = emptyMap(),
    val broken: Map<String, String> = emptyMap(),
    val theory: Map<String, String> = emptyMap()
) {
    val isClean: Boolean get() = duplicates.isEmpty() && broken.isEmpty() && theory.isEmpty()
}

/**
 * Checks a freshly generated category as a whole. Lessons are written one by one, so only here are repeats between
 * lessons, contradictions and a wrong order visible. The model points at problems; code decides what may change:
 * findings must name existing lessons and tasks, replacements must be new, and a lesson is never left without tasks.
 */
internal class CategoryReviewer(
    private val complete: suspend (system: String, user: String, temperature: Double) -> Result<String>
) {
    suspend fun review(
        categoryTitle: String,
        input: List<ImportedCurriculumPackDto>,
        depth: AiDepth,
        onStep: (CategoryReviewStep) -> Unit = {}
    ): CategoryReviewResult {
        // FAST only checks and removes; STANDARD fixes and checks again; DEEP has a second round of fixes.
        val fixRounds = when (depth) {
            AiDepth.FAST -> 0
            AiDepth.STANDARD -> 1
            AiDepth.DEEP -> 2
        }
        // The course page shows lessons by tier, so that is the order to check.
        var state = CategoryReviewResult(input.sortedBy { it.topic.tier })
        val verified = HashSet<String>()
        for (round in 0..fixRounds) {
            onStep(CategoryReviewStep.Checking)
            val checked = state.packs
            val wrongKeys = if (depth == AiDepth.FAST) emptyMap() else checkKeys(checked, verified)
            val reply = complete(SYSTEM, checkPrompt(categoryTitle, checked), LiveNetworkSimulatorClient.VERIFY_TEMPERATURE)
                .mapCatching { JSONObject(it) }
            reply.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val root = reply.getOrDefault(JSONObject())
            if (round == 0) state = reorder(state, parseOrder(root, checked))
            // After the reorder, so that the task of the earlier lesson is the one that stays.
            val byCode = codeDuplicates(state.packs)
            val findings = parseFindings(root, checked, byCode).let { it.copy(broken = wrongKeys.filterKeys { id -> id !in it.duplicates } + it.broken) }
            if (reply.isFailure) return drop(state, findings, byCode.keys).copy(error = reply.exceptionOrNull()?.message.orEmpty())
            if (findings.isClean) return state
            state = if (round < fixRounds) fix(categoryTitle, state, findings, byCode.keys, onStep) else drop(state, findings, byCode.keys)
        }
        return state
    }

    /**
     * Finds wrong answer keys (task id -> why) among tasks not in [verified] yet. In one long text the model overlooks even
     * absurd keys, so a solver first answers without seeing them, and only the disputed tasks go to an arbiter.
     * A failed call finds nothing; the tasks are then tried again in the next round.
     */
    private suspend fun checkKeys(packs: List<ImportedCurriculumPackDto>, verified: MutableSet<String>): Map<String, String> {
        val tasks = packs.flatMap { it.questions }.filter { it.challengeTypeName == ChallengeType.EXACT_INPUT.name && it.id !in verified }
        if (tasks.isEmpty()) return emptyMap()
        val answers = ask(QuizSolver.SYSTEM, solvePrompt(tasks), "answers") ?: return emptyMap()
        val answered = answers.mapNotNull { o -> tasks.getOrNull(o.optInt("task") - 1)?.let { it to o.optString("answer").trim() } }
            .filter { it.second.isNotBlank() }.toMap()
        val disputed = answered.filterNot { (q, answer) -> QuizVerifier.matches(answer, strings(q.expectedAnswersJson)) }.toList()
        verified += (answered.keys - disputed.map { it.first }.toSet()).map { it.id }
        if (disputed.isEmpty()) return emptyMap()
        val verdicts = ask(SYSTEM, arbiterPrompt(disputed), "verdicts") ?: return emptyMap()
        val wrong = LinkedHashMap<String, String>()
        verdicts.forEach { o ->
            val q = disputed.getOrNull(o.optInt("task") - 1)?.first ?: return@forEach
            if (o.optString("correct").trim().equals("A", ignoreCase = true)) verified += q.id else wrong[q.id] = o.optString("why")
        }
        return wrong
    }

    private suspend fun ask(system: String, prompt: String, listKey: String): List<JSONObject>? {
        val reply = complete(system, prompt, LiveNetworkSimulatorClient.VERIFY_TEMPERATURE)
        reply.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        return reply.getOrNull()?.let { parseList(it, listKey) }
    }

    private fun reorder(state: CategoryReviewResult, order: List<String>): CategoryReviewResult {
        if (order.isEmpty() || order == state.packs.map { it.topic.id }) return state
        val byId = state.packs.associateBy { it.topic.id }
        // The course page sorts by tier first, so the same tiers are dealt out again along the new order.
        val tiers = state.packs.map { it.topic.tier }.sorted()
        val packs = order.mapIndexed { i, id -> byId.getValue(id).let { it.copy(topic = it.topic.copy(tier = tiers[i])) } }
        return state.copy(packs = packs, reordered = true)
    }

    /** Removes the reported tasks without a replacement. Claims of the model never leave a lesson with fewer than [MIN_TASKS]. */
    private fun drop(state: CategoryReviewResult, findings: CategoryFindings, proven: Set<String>): CategoryReviewResult {
        var duplicates = 0
        var broken = 0
        var kept = 0
        val packs = state.packs.map { pack ->
            var left = pack.questions.size
            pack.copy(questions = pack.questions.filterNot { q ->
                val duplicate = q.id in findings.duplicates
                if (!duplicate && q.id !in findings.broken) return@filterNot false
                if (left <= if (q.id in proven) 1 else MIN_TASKS) {
                    kept++
                    return@filterNot false
                }
                left--
                if (duplicate) duplicates++ else broken++
                true
            })
        }
        return state.copy(
            packs = packs,
            duplicates = state.duplicates + duplicates,
            brokenTasks = state.brokenTasks + broken,
            unresolved = kept + findings.theory.size
        )
    }

    private suspend fun fix(
        categoryTitle: String,
        start: CategoryReviewResult,
        findings: CategoryFindings,
        proven: Set<String>,
        onStep: (CategoryReviewStep) -> Unit
    ): CategoryReviewResult {
        var state = start
        val reported = findings.duplicates + findings.broken
        val affected = start.packs.filter { p -> p.topic.id in findings.theory || p.questions.any { it.id in reported } }
        affected.forEachIndexed { index, pack ->
            onStep(CategoryReviewStep.Fixing(index + 1, affected.size, pack.topic.titleRu))
            val bad = pack.questions.filter { it.id in reported }
            val reply = complete(
                SYSTEM,
                fixPrompt(categoryTitle, state.packs, pack, bad.associateWith { reported.getValue(it.id) }, findings.theory[pack.topic.id]),
                LiveNetworkSimulatorClient.TASK_TEMPERATURE
            )
            reply.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val raw = reply.getOrNull()
            val article = raw?.takeIf { pack.topic.id in findings.theory }?.let { mergeArticle(pack.article, it) }
            val others = state.packs.flatMap { it.questions }.filterNot { it.id in reported }.toMutableList()
            val fresh = raw?.let { parseTasks(it, pack) }.orEmpty().filter { q ->
                (others.none { sameTask(it, q) } && !leaksAnswer(q)).also { if (it) others += q }
            }.take(bad.size)
            // Tasks without a replacement stay for now: the next check looks at them again and may remove them.
            val replaced = (bad.filter { it.id in proven } + bad.filterNot { it.id in proven }).take(fresh.size)
            val updated = pack.copy(
                questions = pack.questions.filterNot { it in replaced } + fresh,
                article = article ?: pack.article
            )
            state = state.copy(
                packs = state.packs.map { if (it.topic.id == pack.topic.id) updated else it },
                duplicates = state.duplicates + replaced.count { it.id in findings.duplicates },
                brokenTasks = state.brokenTasks + replaced.count { it.id !in findings.duplicates },
                newTasks = state.newTasks + fresh.size,
                rewrittenArticles = state.rewrittenArticles + if (article != null) 1 else 0
            )
        }
        return state
    }

    companion object {
        const val MIN_TASKS = 2
        private const val MAX_THEORY_CHARS = 7000

        private val SYSTEM get() = """
            You are the editor-in-chief of a course for network engineers. Lessons were written separately; you are responsible for the course as a whole.
            Reply with one JSON object and no text around it.
            ${AiLanguage.directive()}
        """.trimIndent()

        fun solvePrompt(tasks: List<CurriculumQuestionDto>): String = buildString {
            appendLine("Solve every task on its own. Compute masks, costs and hex values step by step before you answer.")
            tasks.forEachIndexed { i, q ->
                appendLine("\nTask ${i + 1}: ${q.title}. ${q.scenario}")
                q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("Output:\n${it.take(1200)}") }
                if (q.inputHint.isNotBlank()) appendLine("Answer format: ${q.inputHint}")
            }
            append("""Reply JSON: {"answers":[{"task":1,"answer":"the single exact answer"}]}""")
        }

        fun arbiterPrompt(disputed: List<Pair<CurriculumQuestionDto, String>>): String = buildString {
            appendLine("Two engineers gave different answers to these tasks. Solve each task yourself step by step, then decide who is right.")
            disputed.forEachIndexed { i, (q, answer) ->
                appendLine("\nTask ${i + 1}: ${q.title}. ${q.scenario}")
                q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("Output:\n${it.take(1200)}") }
                if (q.inputHint.isNotBlank()) appendLine("Answer format: ${q.inputHint}")
                appendLine("Answer A: ${strings(q.expectedAnswersJson).joinToString(" | ")} (any of the spellings)")
                appendLine("Answer B: $answer")
            }
            appendLine("\n\"correct\" is A when only A answers the question, B when only B does, BOTH when the question really allows both, NONE when neither fits or the task cannot be solved from its text.")
            append("""Reply JSON with one entry for every task: {"verdicts":[{"task":1,"solution":"short calculation or reasoning","correct":"A|B|BOTH|NONE","why":"one short sentence: what is wrong with the task or its key"}]}""")
        }

        /** Small models often reply with the bare list instead of the object; its brackets are lost on the way here. */
        fun parseList(raw: String, key: String): List<JSONObject> {
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root?.has(key) == true) return root.objects(key)
            return JSONObject().put(key, runCatching { JSONArray("[$raw]") }.getOrDefault(JSONArray())).objects(key)
        }

        fun checkPrompt(categoryTitle: String, packs: List<ImportedCurriculumPackDto>): String = buildString {
            appendLine("Check the whole course \"$categoryTitle\". Lessons are numbered in study order; task 2.3 is task 3 of lesson 2.")
            appendLine(
                """
                Report only real problems, not matters of taste:
                - "duplicates": tasks that test the same fact or skill as an earlier task of any lesson, even if worded differently. The same protocol or the same command output is not a duplicate when a different thing is asked. Name the task to replace and the one that stays.
                - "badTasks": the answer key is wrong or contradicts the statement, the task cannot be solved from its statement plus the theory, or the statement gives the answer away.
                - "theory": the theory of a lesson is factually wrong, contradicts another lesson, does not match the lesson title, or mostly repeats the theory of another lesson (report the later one). A short reminder of an earlier lesson is fine.
                - "order": numbers of all lessons in the right study order: a lesson comes after the lessons it relies on. Keep the current order unless it is clearly wrong.
                Empty lists mean the course is fine. "why" is one short sentence saying exactly what is wrong.
                JSON format:
                {"order":[1,2,3],"duplicates":[{"task":"3.2","sameAs":"1.4","why":"..."}],"badTasks":[{"task":"2.1","why":"..."}],"theory":[{"lesson":2,"why":"..."}]}
                """.trimIndent()
            )
            packs.forEachIndexed { i, p ->
                appendLine()
                appendLine("=== LESSON ${i + 1}: ${p.topic.titleRu} (tier ${p.topic.tier})")
                appendLine(p.topic.descriptionRu)
                p.article?.let { appendLine(theoryText(it)) }
                p.questions.forEachIndexed { q, task -> appendLine("Task ${i + 1}.${q + 1} ${taskText(task)}") }
            }
        }

        fun fixPrompt(
            categoryTitle: String,
            packs: List<ImportedCurriculumPackDto>,
            pack: ImportedCurriculumPackDto,
            badTasks: Map<CurriculumQuestionDto, String>,
            theoryProblem: String?
        ): String = buildString {
            appendLine("Course \"$categoryTitle\". Correct lesson \"${pack.topic.titleRu}\" (tier ${pack.topic.tier}): ${pack.topic.descriptionRu}")
            appendLine("Other lessons, whose material must not be repeated here: " + packs.filter { it.topic.id != pack.topic.id }.joinToString("; ") { it.topic.titleRu })
            val hasSections = !pack.article?.sectionsJson.isNullOrBlank()
            // The text to correct is shown in full.
            pack.article?.let { appendLine("\nTheory of this lesson:\n${theoryText(it, if (theoryProblem != null && hasSections) Int.MAX_VALUE else MAX_THEORY_CHARS)}") }
            if (theoryProblem != null) {
                appendLine("\nProblem in the theory: $theoryProblem")
                if (hasSections) appendLine(
                    "Return in \"article\" only \"sections\": [{\"title\": \"exact title of the section\", \"body\": \"its whole corrected text\"}], only the sections that must change. Keep what is right, the level of detail and the markdown."
                ) else appendLine("Return the whole corrected theory in \"article\": keep what is right, keep the level of detail and the formatting.")
            }
            if (badTasks.isNotEmpty()) {
                appendLine("\nTasks to replace:")
                badTasks.forEach { (q, why) -> appendLine("- ${taskText(q)}\n  Problem: $why") }
                appendLine("Write exactly ${badTasks.size} new tasks in \"questions\". Each tests something from this lesson that no task below tests, and is solvable from its statement and the theory. The answer must not appear in the title, the statement or the hint.")
                appendLine("Tasks that stay in the course (do not repeat them):")
                packs.forEach { p -> p.questions.filterNot { it in badTasks }.forEach { appendLine("- ${it.title}: ${it.scenario.take(160)}") } }
            }
            appendLine("\nJSON format (include only the blocks you were asked for):")
            append(
                """
                {
                  "article": {"summary": "full theory text", "cliSnippet": "commands", "keyPoints": ["..."], "sources": ["RFC ..."]},
                  "questions": [
                    {"challengeType": "EXACT_INPUT", "difficulty": 2, "title": "...", "scenario": "...", "cliOutput": "log or empty", "expectedAnswers": ["answer", "another spelling"], "inputHint": "answer format", "postMortem": "explanation", "standardRef": "RFC ..."},
                    {"challengeType": "MATCH_PAIRS", "difficulty": 2, "title": "...", "scenario": "...", "pairs": [{"left": "...", "right": "..."}], "postMortem": "...", "standardRef": "..."},
                    {"challengeType": "ORDERED_SEQUENCE", "difficulty": 2, "title": "...", "scenario": "...", "options": ["Step C", "Step A", "Step B"], "correctOrderIndices": [1, 2, 0], "postMortem": "...", "standardRef": "..."}
                  ]
                }
                """.trimIndent()
            )
        }

        /** The theory within [MAX_THEORY_CHARS]: long sections lose their ends, so that every section stays visible. */
        private fun theoryText(a: CurriculumArticleDto, limit: Int = MAX_THEORY_CHARS): String = buildString {
            append("Theory: ").appendLine(shorten(a.summary, limit))
            val sections = LessonSectionsCodec.decode(a.sectionsJson)
            sections.forEach { appendLine("Section \"${it.title}\": ${shorten(it.body, limit / sections.size)}") }
            appendLine("Commands: ${a.cliSnippet.take(1500)}")
            append("Key points: ${strings(a.keyPointsJson).joinToString("; ")}")
        }

        private fun shorten(text: String, limit: Int) = if (text.length > limit) text.take(limit) + " [shortened for this check]" else text

        private fun taskText(q: CurriculumQuestionDto): String = buildString {
            append("[${q.challengeTypeName}] ${q.title}. ${q.scenario}")
            q.cliOutput?.takeIf { it.isNotBlank() }?.let { append(" Output: ${it.take(1200)}") }
            val options = strings(q.optionsJson)
            val expected = strings(q.expectedAnswersJson)
            val key = when (q.challengeTypeName) {
                ChallengeType.MATCH_PAIRS.name -> options.zip(expected).joinToString("; ") { "${it.first} = ${it.second}" }
                ChallengeType.ORDERED_SEQUENCE.name -> orderedSteps(q).joinToString(" -> ")
                else -> expected.joinToString(" | ")
            }
            if (key.isNotBlank()) append(" Answer key: $key")
        }

        /** Keeps only findings that name existing lessons and tasks and never removes both sides of a pair. */
        fun parseFindings(
            root: JSONObject,
            packs: List<ImportedCurriculumPackDto>,
            proven: Map<String, String> = emptyMap()
        ): CategoryFindings {
            fun task(ref: String): CurriculumQuestionDto? {
                val (l, t) = Regex("(\\d+)\\.(\\d+)").find(ref)?.destructured ?: return null
                return packs.getOrNull(l.toInt() - 1)?.questions?.getOrNull(t.toInt() - 1)
            }
            val duplicates = LinkedHashMap(proven)
            root.objects("duplicates").forEach { o ->
                val drop = task(o.optString("task")) ?: return@forEach
                val keep = task(o.optString("sameAs")) ?: return@forEach
                if (drop.id == keep.id || keep.id in duplicates || drop.id in duplicates) return@forEach
                duplicates[drop.id] = "repeats the task \"${keep.title}\". ${o.optString("why")}".trim()
            }
            val broken = LinkedHashMap<String, String>()
            root.objects("badTasks").forEach { o ->
                task(o.optString("task"))?.takeIf { it.id !in duplicates }?.let { broken[it.id] = o.optString("why") }
            }
            val theory = LinkedHashMap<String, String>()
            root.objects("theory").forEach { o ->
                packs.getOrNull(o.optInt("lesson") - 1)?.takeIf { it.article != null }?.let { theory[it.topic.id] = o.optString("why") }
            }
            return CategoryFindings(duplicates, broken, theory)
        }

        /** Topic ids in the proposed study order, or empty when the reply is not a full permutation of the lessons. */
        fun parseOrder(root: JSONObject, packs: List<ImportedCurriculumPackDto>): List<String> {
            val order = root.optJSONArray("order")?.let { a -> (0 until a.length()).map { a.optInt(it) - 1 } }.orEmpty()
            return if (order.size == packs.size && order.toSet() == packs.indices.toSet()) order.map { packs[it].topic.id } else emptyList()
        }

        /** Repeats that need no model: the later one of two tasks with (almost) the same statement or the same answer data. */
        fun codeDuplicates(packs: List<ImportedCurriculumPackDto>): Map<String, String> {
            val kept = ArrayList<CurriculumQuestionDto>()
            val out = LinkedHashMap<String, String>()
            packs.flatMap { it.questions }.forEach { q ->
                val twin = kept.firstOrNull { sameTask(it, q) }
                if (twin != null) out[q.id] = "repeats the task \"${twin.title}\"" else kept += q
            }
            return out
        }

        fun sameTask(a: CurriculumQuestionDto, b: CurriculumQuestionDto): Boolean {
            if (a.challengeTypeName != b.challengeTypeName) return false
            val text = similarity("${a.title} ${a.scenario}", "${b.title} ${b.scenario}")
            return when (a.challengeTypeName) {
                // Standard wording ("match the left with the right") says nothing: the items do.
                ChallengeType.MATCH_PAIRS.name ->
                    similarity(pairs(a).joinToString(" "), pairs(b).joinToString(" ")) >= 0.7
                ChallengeType.ORDERED_SEQUENCE.name ->
                    similarity(strings(a.optionsJson).joinToString(" "), strings(b.optionsJson).joinToString(" ")) >= 0.7
                ChallengeType.EXACT_INPUT.name -> {
                    val sameAnswer = strings(a.expectedAnswersJson).map(::norm).any { it in strings(b.expectedAnswersJson).map(::norm) }
                    // The same question about another output has another answer and is a different exercise.
                    sameAnswer && text >= 0.5
                }
                else -> text >= 0.8
            }
        }

        fun leaksAnswer(q: CurriculumQuestionDto): Boolean {
            if (q.challengeTypeName != ChallengeType.EXACT_INPUT.name) return false
            val shown = " " + norm("${q.title} ${q.scenario} ${q.inputHint}") + " "
            return strings(q.expectedAnswersJson).map(::norm).any { it.length >= 2 && " $it " in shown }
        }

        fun parseTasks(raw: String, pack: ImportedCurriculumPackDto): List<CurriculumQuestionDto> = runCatching {
            val root = JSONObject()
                .put("topic", JSONObject().put("id", pack.topic.id).put("titleRu", pack.topic.titleRu).put("categoryId", pack.topic.categoryId))
                .put("questions", JSONObject(raw).optJSONArray("questions") ?: JSONArray())
            CurriculumTransfer.parseCurriculumPackJson(
                root.toString(), fallbackCategoryId = pack.topic.categoryId, sourceLabel = pack.topic.sourceLabel, existingTopicIdOverride = pack.topic.id
            ).getOrThrow().questions
        }.getOrDefault(emptyList())

        /** The rewritten theory, or null when it is missing or lost much of the text. The diagram and the title are kept. */
        fun mergeArticle(old: CurriculumArticleDto?, raw: String): CurriculumArticleDto? {
            if (old == null) return null
            val o = runCatching { JSONObject(raw).optJSONObject("article") }.getOrNull() ?: return null
            val sections = LessonSectionsCodec.decode(old.sectionsJson)
            if (sections.isNotEmpty()) {
                val fixed = LessonSectionsCodec.decode(o.optJSONArray("sections")?.toString()).associateBy { it.title }
                val merged = sections.map { s -> fixed[s.title]?.takeIf { it.body.length >= s.body.length * 0.6 } ?: s }
                return if (merged == sections) null else old.copy(sectionsJson = LessonSectionsCodec.encode(merged))
            }
            val summary = o.optString("summary").trim()
            // A long text was shown to the model shortened, so its rewrite would lose the end.
            if (old.summary.length > MAX_THEORY_CHARS || summary.length < old.summary.length * 0.6) return null
            fun list(key: String, fallback: String) = o.optJSONArray(key)?.toString()?.takeIf { strings(it).isNotEmpty() } ?: fallback
            return old.copy(
                summary = summary,
                cliSnippet = o.optString("cliSnippet").trim().ifBlank { old.cliSnippet },
                keyPointsJson = list("keyPoints", old.keyPointsJson),
                sourcesJson = list("sources", old.sourcesJson)
            )
        }

        private fun pairs(q: CurriculumQuestionDto) = strings(q.optionsJson) + strings(q.expectedAnswersJson)

        private fun orderedSteps(q: CurriculumQuestionDto): List<String> {
            val steps = strings(q.optionsJson)
            return q.correctOrderCsv.split(',').mapNotNull { it.trim().toIntOrNull()?.let(steps::getOrNull) }
        }

        private val nonWord = Regex("[^\\p{L}\\p{N}]+")
        private fun norm(s: String): String = s.lowercase(Locale.ROOT).replace(nonWord, " ").trim()

        private fun similarity(a: String, b: String): Double {
            val x = norm(a).split(' ').filter { it.isNotEmpty() }.toSet()
            val y = norm(b).split(' ').filter { it.isNotEmpty() }.toSet()
            val union = (x + y).size
            return if (union == 0) 0.0 else x.count { it in y }.toDouble() / union
        }

        private fun strings(json: String): List<String> = runCatching {
            JSONArray(json).let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
        }.getOrDefault(emptyList())

        private fun JSONObject.objects(key: String): List<JSONObject> =
            optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    }
}

package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.LessonSection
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
    val error: Throwable? = null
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
        /** Lessons the player has begun: their text, place and tasks stay, only tasks with a wrong key are replaced. */
        inStudy: suspend () -> Set<String> = { emptySet() },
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
        // Lessons in which the last check found nothing are not read in full again.
        var suspects: Set<String>? = null
        for (round in 0..fixRounds) {
            onStep(CategoryReviewStep.Checking)
            val checked = state.packs
            val wrongKeys = if (depth == AiDepth.FAST) emptyMap() else checkKeys(checked, verified)
            val reply = complete(AiPrompt.CATEGORY_SYSTEM.text(), checkPrompt(categoryTitle, checked, suspects), LiveNetworkSimulatorClient.VERIFY_TEMPERATURE)
                .parsing { JSONObject(it) }
            reply.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val root = reply.getOrDefault(JSONObject())
            val begun = inStudy()
            if (round == 0) state = reorder(state, parseOrder(root, checked), begun)
            // After the reorder, so that the task of the earlier lesson is the one that stays.
            val byCode = codeDuplicates(state.packs)
            val begunTasks = state.packs.filter { it.topic.id in begun }.flatMap { p -> p.questions.map { it.id } }.toSet()
            val findings = parseFindings(root, checked, byCode).let {
                it.copy(
                    duplicates = it.duplicates - begunTasks,
                    broken = wrongKeys.filterKeys { id -> id !in it.duplicates } + it.broken,
                    // In a long text the model overlooks even a copied section.
                    theory = (it.theory + repeatedTheory(state.packs)) - begun
                )
            }
            if (reply.isFailure) return drop(state, findings, byCode.keys).copy(error = reply.exceptionOrNull())
            if (findings.isClean) return state
            suspects = affected(state.packs, findings).mapTo(HashSet()) { it.topic.id }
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
        val answers = ask(AiPrompt.QUIZ_SOLVER_SYSTEM.text(), solvePrompt(tasks), "answers") ?: return emptyMap()
        val answered = answers.mapNotNull { o -> tasks.getOrNull(o.optInt("task") - 1)?.let { it to o.optString("answer").trim() } }
            .filter { it.second.isNotBlank() }.toMap()
        val disputed = answered.filterNot { (q, answer) -> QuizVerifier.matches(answer, strings(q.expectedAnswersJson)) }.toList()
        verified += (answered.keys - disputed.map { it.first }.toSet()).map { it.id }
        if (disputed.isEmpty()) return emptyMap()
        val verdicts = ask(AiPrompt.CATEGORY_SYSTEM.text(), arbiterPrompt(disputed), "verdicts") ?: return emptyMap()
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

    private fun reorder(state: CategoryReviewResult, order: List<String>, begun: Set<String>): CategoryReviewResult {
        val now = state.packs.map { it.topic.id }
        if (order.isEmpty() || order == now) return state
        // A lesson must not move under the player who is reading it.
        if (begun.any { it in now && order.indexOf(it) != now.indexOf(it) }) return state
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

    private fun affected(packs: List<ImportedCurriculumPackDto>, findings: CategoryFindings) = packs.filter { p ->
        p.topic.id in findings.theory || p.questions.any { it.id in findings.duplicates || it.id in findings.broken }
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
        val affected = affected(start.packs, findings)
        val written = ArrayList<CurriculumQuestionDto>()
        affected.forEachIndexed { index, pack ->
            onStep(CategoryReviewStep.Fixing(index + 1, affected.size, pack.topic.titleRu))
            val bad = pack.questions.filter { it.id in reported }
            val reply = complete(
                AiPrompt.CATEGORY_SYSTEM.text(),
                fixPrompt(categoryTitle, start.packs, pack, bad.associateWith { reported.getValue(it.id) }, findings.theory[pack.topic.id], written),
                LiveNetworkSimulatorClient.TASK_TEMPERATURE
            )
            reply.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val raw = reply.getOrNull()
            val article = raw?.takeIf { pack.topic.id in findings.theory }?.let { mergeArticle(pack.article, it) }
            val others = state.packs.flatMap { it.questions }.filterNot { it.id in reported }.toMutableList()
            val fresh = raw?.let { parseTasks(it, pack) }.orEmpty().filter { q ->
                (others.none { sameTask(it, q) } && !leaksAnswer(q)).also { if (it) others += q }
            }.take(bad.size)
            written += fresh
            // Tasks without a replacement stay for now: the next check looks at them again and may remove them.
            val replaced = (bad.filter { it.id in proven } + bad.filterNot { it.id in proven }).take(fresh.size)
            val updated = pack.copy(
                // A new task checks the same section as the one it replaces.
                questions = pack.questions.filterNot { it in replaced } + fresh.mapIndexed { i, q -> q.copy(section = replaced[i].section) },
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
        /** A shorter text in place of a section is a fragment. New material instead of a repeat may be more compact. */
        private const val MIN_REWRITE = 0.4

        fun solvePrompt(tasks: List<CurriculumQuestionDto>): String =
            AiPrompt.CATEGORY_SOLVE.text("tasks" to tasks.mapIndexed { i, q -> statement(i, q) }.joinToString("\n\n"))

        private fun statement(index: Int, q: CurriculumQuestionDto): String = listOfNotNull(
            "Task ${index + 1}: ${q.title}. ${q.scenario}",
            q.cliOutput?.takeIf { it.isNotBlank() }?.let { "Output:\n${it.take(1200)}" },
            q.inputHint.takeIf { it.isNotBlank() }?.let { "Answer format: $it" }
        ).joinToString("\n")

        fun arbiterPrompt(disputed: List<Pair<CurriculumQuestionDto, String>>): String = AiPrompt.CATEGORY_ARBITER.text(
            "tasks" to disputed.mapIndexed { i, (q, answer) ->
                "${statement(i, q)}\nAnswer A: ${strings(q.expectedAnswersJson).joinToString(" | ")} (any of the spellings)\nAnswer B: $answer"
            }.joinToString("\n\n")
        )

        /** Small models often reply with the bare list instead of the object; its brackets are lost on the way here. */
        fun parseList(raw: String, key: String): List<JSONObject> {
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root?.has(key) == true) return root.objects(key)
            return JSONObject().put(key, runCatching { JSONArray("[$raw]") }.getOrDefault(JSONArray())).objects(key)
        }

        /** [inFull]: topic ids of the lessons to check; null = all. The others are shown briefly, for comparison. */
        fun checkPrompt(categoryTitle: String, packs: List<ImportedCurriculumPackDto>, inFull: Set<String>? = null): String = AiPrompt.CATEGORY_CHECK.text(
            "title" to categoryTitle,
            "some_checked" to (inFull != null && packs.any { it.topic.id !in inFull }),
            "lessons" to packs.mapIndexed { i, p ->
                val isFull = inFull == null || p.topic.id in inFull
                val theory = p.article?.let { if (isFull) theoryText(it) else "Key points: ${strings(it.keyPointsJson).joinToString("; ")}" }
                (listOfNotNull("=== LESSON ${i + 1}${if (isFull) "" else " [CHECKED]"}: ${p.topic.titleRu} (tier ${p.topic.tier})", p.topic.descriptionRu, theory) +
                    p.questions.mapIndexed { q, task -> "Task ${i + 1}.${q + 1} ${if (isFull) taskText(task) else brief(task)}" }).joinToString("\n")
            }.joinToString("\n\n")
        )

        private fun brief(q: CurriculumQuestionDto) = "${q.title}: ${q.scenario.take(160)}"

        /** [packs] are the lessons before the fixes: the list of their tasks is the same in every request, [written] grows at its end. */
        fun fixPrompt(
            categoryTitle: String,
            packs: List<ImportedCurriculumPackDto>,
            pack: ImportedCurriculumPackDto,
            badTasks: Map<CurriculumQuestionDto, String>,
            theoryProblem: String?,
            written: List<CurriculumQuestionDto> = emptyList()
        ): String {
            val hasSections = !pack.article?.sectionsJson.isNullOrBlank()
            return AiPrompt.CATEGORY_FIX.text(
                "category" to categoryTitle,
                "lesson" to pack.topic.titleRu,
                "tier" to pack.topic.tier,
                "description" to pack.topic.descriptionRu,
                "other_lessons" to packs.joinToString("; ") { it.topic.titleRu },
                // The text to correct is shown in full.
                "theory" to pack.article?.let { theoryText(it, if (theoryProblem != null && hasSections) Int.MAX_VALUE else MAX_THEORY_CHARS) },
                "theory_problem" to theoryProblem,
                "has_sections" to hasSections,
                "bad_tasks" to badTasks.entries.joinToString("\n") { (q, why) -> "- ${taskText(q)}\n  Problem: $why" },
                "bad_count" to badTasks.size,
                "kept_tasks" to packs.flatMap { it.questions }.joinToString("\n") { "- ${brief(it)}" },
                "new_tasks" to written.joinToString("\n") { "- ${brief(it)}" }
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
            q.cliOutput?.takeIf { it.isNotBlank() }?.let { append(" Output: ${it.take(600)}") }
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

        /** Lessons with a section that has (almost) the same text as one of an earlier lesson. */
        fun repeatedTheory(packs: List<ImportedCurriculumPackDto>): Map<String, String> {
            val earlier = ArrayList<Pair<String, LessonSection>>()
            val out = LinkedHashMap<String, String>()
            packs.forEach { pack ->
                val sections = pack.article?.let { LessonSectionsCodec.decode(it.sectionsJson) }.orEmpty()
                val repeats = sections.mapNotNull { s -> earlier.firstOrNull { similarity(it.second.body, s.body) >= 0.6 }?.let { (lesson, twin) -> "section \"${s.title}\" repeats section \"${twin.title}\" of the lesson \"$lesson\"" } }
                if (repeats.isNotEmpty()) out[pack.topic.id] = repeats.joinToString("; ")
                earlier += sections.map { pack.topic.titleRu to it }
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
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            val o = root.optJSONObject("article") ?: JSONObject()
            val sections = LessonSectionsCodec.decode(old.sectionsJson)
            if (sections.isNotEmpty()) {
                val fixed = LessonSectionsCodec.decode((o.optJSONArray("sections") ?: root.optJSONArray("sections"))?.toString()).associateBy { it.title }
                val merged = sections.map { s -> fixed[s.title]?.takeIf { it.body.length >= s.body.length * MIN_REWRITE } ?: s }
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

        internal fun similarity(a: String, b: String): Double {
            val x = norm(a).split(' ').filter { it.isNotEmpty() }.toSet()
            val y = norm(b).split(' ').filter { it.isNotEmpty() }.toSet()
            val union = (x + y).size
            return if (union == 0) 0.0 else x.count { it in y }.toDouble() / union
        }

        internal fun strings(json: String): List<String> = runCatching {
            JSONArray(json).let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
        }.getOrDefault(emptyList())

        private fun JSONObject.objects(key: String): List<JSONObject> =
            optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    }
}

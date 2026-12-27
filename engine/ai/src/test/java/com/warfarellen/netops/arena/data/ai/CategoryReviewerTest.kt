package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.LessonSectionsCodec
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryReviewerTest {
    private val clean = """{"order":[],"duplicates":[],"badTasks":[],"theory":[]}"""

    private fun q(title: String, scenario: String, answer: String) =
        """{"challengeType":"EXACT_INPUT","title":"$title","scenario":"$scenario","expectedAnswers":["$answer"]}"""

    private fun pack(id: String, tier: Int, vararg tasks: String) = CurriculumTransfer.parseCurriculumPackJson(
        """{"topic":{"id":"$id","categoryId":"CAT_X","titleRu":"Lesson $id","tier":$tier},
            "article":{"title":"T","summary":"theory of the lesson $id"},"questions":[${tasks.joinToString(",")}]}"""
    ).getOrThrow()

    private val a = pack("a", 1, q("Hello timer", "Which hello interval does this broadcast segment use by default", "10"), q("Area type", "Name the area without type five", "stub"), q("Port", "State the protocol number of the packet", "89"))
    private val b = pack("b", 2, q("Hello", "Which hello interval does this broadcast segment use by default now", "10"), q("LSA", "Name the LSA made by the DR", "2"), q("Cost", "Compute the cost of the path", "30"))

    private class Script(replies: List<Result<String>>, solver: List<Result<String>> = emptyList()) {
        private val solved = ArrayDeque(solver)
        val prompts = ArrayList<String>()
        private val queue = ArrayDeque(replies)
        val reviewer = CategoryReviewer { system, user, _ ->
            if (system == AiPrompt.QUIZ_SOLVER_SYSTEM.text()) return@CategoryReviewer solved.removeFirstOrNull() ?: Result.failure(IllegalStateException("no solver"))
            prompts += user
            queue.removeFirst()
        }
    }

    @Test
    fun aCleanCourseIsLeftAlone() = runBlocking {
        val s = Script(listOf(Result.success(clean)))
        val r = s.reviewer.review("C", listOf(a, pack("c", 2, q("X", "Something else entirely", "7"))), AiDepth.STANDARD)
        assertFalse(r.changed)
        assertEquals(1, s.prompts.size)
    }

    @Test
    fun aRepeatIsReplacedAndTheCourseCheckedAgain() = runBlocking {
        val s = Script(listOf(
            Result.success(clean),
            // The first replacement repeats a task of lesson a, the second gives its answer away.
            Result.success("""{"questions":[${q("Area type", "Name the area without type five", "stub")},${q("Leak", "The answer is 1500 bytes", "1500")},${q("MTU", "Which state hangs on an MTU mismatch", "ExStart")}]}"""),
            Result.success(clean)
        ))
        val r = s.reviewer.review("C", listOf(a, b), AiDepth.STANDARD)
        assertEquals(listOf("LSA", "Cost", "MTU"), r.packs[1].questions.map { it.title })
        assertEquals("b", r.packs[1].questions.last().topicId)
        assertEquals(1, r.duplicates)
        assertEquals(1, r.newTasks)
        assertEquals(3, s.prompts.size)
        assertTrue("the first check reads everything", "[CHECKED]" !in s.prompts[0])
        assertTrue("then a lesson without remarks is only a reminder", "LESSON 1 [CHECKED]" in s.prompts[2] && "LESSON 2:" in s.prompts[2])
    }

    @Test
    fun fastDepthOnlyRemoves() = runBlocking {
        val s = Script(listOf(Result.success("""{"badTasks":[{"task":"2.3","why":"wrong key"},{"task":"9.9"}]}""")))
        val r = s.reviewer.review("C", listOf(a, b), AiDepth.FAST)
        // 2.1 is a proven repeat; the claim about 2.3 would leave one task, so it stays and is reported.
        assertEquals(listOf("LSA", "Cost"), r.packs[1].questions.map { it.title })
        assertEquals(1, r.unresolved)
        assertEquals(1, s.prompts.size)
    }

    @Test
    fun aNewOrderKeepsTiersRising() = runBlocking {
        val s = Script(listOf(Result.success("""{"order":[2,1]}""")))
        val r = s.reviewer.review("C", listOf(a, pack("c", 3, q("X", "Something else entirely", "7"))), AiDepth.STANDARD)
        assertTrue(r.reordered)
        assertEquals(listOf("c" to 1, "a" to 3), r.packs.map { it.topic.id to it.topic.tier })
    }

    @Test
    fun aRepeatFoundByCodeAndModelIsRemovedOnce() = runBlocking {
        // In the generated order the copy comes first; after the reorder the task of lesson a must be the one that stays.
        val s = Script(listOf(Result.success("""{"order":[2,1],"duplicates":[{"task":"1.1","sameAs":"2.1"}]}""")))
        val r = s.reviewer.review("C", listOf(b, a.copy(topic = a.topic.copy(tier = 2))), AiDepth.FAST)
        assertEquals(1, r.duplicates)
        assertEquals(3, r.packs[0].questions.size)
        assertEquals(listOf("LSA", "Cost"), r.packs[1].questions.map { it.title })
    }

    @Test
    fun onlyDisputedKeysGoToTheArbiterAndWrongOnesAreRemoved() = runBlocking {
        val s = Script(
            listOf(
                Result.success("""{"verdicts":[{"task":1,"correct":"A"},{"task":2,"correct":"B","why":"wrong key"}]}"""),
                Result.success(clean),
                Result.failure(IllegalStateException("no fix")),
                Result.success("""{"verdicts":[{"task":1,"correct":"B","why":"wrong key"}]}"""),
                Result.success(clean)
            ),
            listOf(
                Result.success("""{"answers":[{"task":1,"answer":"10"},{"task":2,"answer":"nssa"},{"task":3,"answer":"17"}]}"""),
                Result.success("""{"answers":[{"task":1,"answer":"17"}]}""")
            )
        )
        val r = s.reviewer.review("C", listOf(a), AiDepth.STANDARD)
        assertTrue("Answer B: nssa" in s.prompts[0] && "Hello timer" !in s.prompts[0])
        assertEquals(listOf("Hello timer", "Area type"), r.packs[0].questions.map { it.title })
        assertEquals(1, r.brokenTasks)
    }

    @Test
    fun solverAnswersAreReadFromAnObjectOrABareList() {
        val item = """{"task":1,"answer":"10"}"""
        assertEquals(1, CategoryReviewer.parseList("""{"answers":[$item]}""", "answers").size)
        assertEquals(2, CategoryReviewer.parseList("$item, $item", "answers").size)
        assertEquals(1, CategoryReviewer.parseList(item, "answers").size)
        assertEquals(0, CategoryReviewer.parseList("nothing", "answers").size)
    }

    @Test
    fun aFailedCheckStillAppliesTheCodePart() = runBlocking {
        val r = Script(listOf(Result.failure(IllegalStateException("429")))).reviewer.review("C", listOf(a, b), AiDepth.STANDARD)
        assertEquals("429", r.error?.message)
        assertEquals(2, r.packs[1].questions.size)
    }

    @Test
    fun findingsNeverRemoveBothSidesOfAPair() {
        val f = CategoryReviewer.parseFindings(
            JSONObject("""{"duplicates":[{"task":"2.2","sameAs":"1.2"},{"task":"1.2","sameAs":"2.2"},{"task":"1.1","sameAs":"1.1"}]}"""), listOf(a, b)
        )
        assertEquals(setOf(b.questions[1].id), f.duplicates.keys)
        assertTrue(CategoryReviewer.parseOrder(JSONObject("""{"order":[1,1]}"""), listOf(a, b)).isEmpty())
    }

    @Test
    fun theoryIsReplacedOnlyByAFullText() {
        val old = a.article!!
        assertEquals(null, CategoryReviewer.mergeArticle(old, """{"article":{"summary":"short"}}"""))
        val new = CategoryReviewer.mergeArticle(old, """{"article":{"summary":"corrected theory of the lesson"}}""")
        assertNotNull(new)
        assertEquals(old.id to old.sourcesJson, new!!.id to new.sourcesJson)
    }

    @Test
    fun theSameQuestionAboutAnotherOutputIsNotARepeat() {
        val x = pack("x", 1, q("Cost", "Compute the total cost of the path to R4", "30"), q("Cost", "Compute the total cost of the path to R5", "40"))
        assertTrue(CategoryReviewer.codeDuplicates(listOf(x)).isEmpty())
    }

    @Test
    fun lessonsInStudyKeepTheirTextPlaceAndTasks() = runBlocking {
        val reply = """{"order":[2,1],"duplicates":[{"task":"2.2","sameAs":"1.2"}],"badTasks":[{"task":"2.3","why":"wrong key"}],"theory":[{"lesson":2,"why":"repeats lesson 1"},{"lesson":1,"why":"wrong"}]}"""
        val r = Script(listOf(Result.success(reply))).reviewer.review("C", listOf(a, b.copy(questions = b.questions + pack("b", 2, q("New", "Which flag is set", "E")).questions)), AiDepth.FAST, { setOf("b") })
        assertFalse(r.reordered)
        // Even a proven repeat stays, but a wrong key does not.
        assertEquals(listOf("Hello", "LSA", "New"), r.packs[1].questions.map { it.title })
        assertEquals("only the text of lesson a may still be corrected", 1, r.unresolved)
    }

    @Test
    fun aReplacementChecksTheSameSection() = runBlocking {
        val second = b.copy(questions = b.questions.map { it.copy(section = 4) })
        val s = Script(listOf(Result.success(clean), Result.success("""{"questions":[${q("MTU", "Which state hangs on an MTU mismatch", "ExStart")}]}"""), Result.success(clean)))
        val r = s.reviewer.review("C", listOf(a, second), AiDepth.STANDARD)
        assertEquals(4, r.packs[1].questions.single { it.title == "MTU" }.section)
    }

    @Test
    fun aCopiedSectionIsRewritten() = runBlocking {
        fun ImportedCurriculumPackDto.withSections(vararg s: LessonSection) = copy(article = article!!.copy(sectionsJson = LessonSectionsCodec.encode(s.toList())))
        val text = "Neighbours send hello packets every ten seconds and wait forty seconds before they give up"
        val first = a.withSections(LessonSection("Hello", text))
        val second = pack("c", 2, q("X", "Something else entirely", "7")).withSections(LessonSection("Timers", "$text again"), LessonSection("Flooding", "Updates are acknowledged"))
        val s = Script(listOf(
            Result.success(clean),
            Result.success("""{"article":{"sections":[{"title":"Timers","body":"Subsecond hello intervals and BFD find a dead neighbour much faster, at the price of more control plane load"}]}}"""),
            Result.success(clean)
        ))
        val r = s.reviewer.review("C", listOf(first, second), AiDepth.STANDARD)
        assertTrue("section \"Timers\" repeats section \"Hello\" of the lesson" in s.prompts[1])
        assertEquals(1, r.rewrittenArticles)
        assertEquals(0, r.unresolved)
    }
}

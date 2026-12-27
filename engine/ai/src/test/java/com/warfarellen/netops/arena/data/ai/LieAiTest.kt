package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.LieRun
import com.warfarellen.netops.arena.model.LieTask
import com.warfarellen.netops.arena.model.LieTaskCodec
import com.warfarellen.netops.arena.model.LieTaskGuard
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LieAiTest {
    private val config = AiConfig(apiKey = "k")
    private val statements = (1..6).map { "Statement number $it about BGP is long enough" }
    private val truth = """{"title":"BGP","intro":"i","statements":[${statements.joinToString(",") { "\"$it\"" }}]}"""
    private val lie = """{"number":3,"false":"A false statement about BGP sessions here","proof":"p","cost":"c"}"""
    private fun checks(vararg wrong: Int) =
        """{"checks":[${(1..6).joinToString(",") { """{"number":$it,"verdict":"${if (it in wrong) "FALSE" else "TRUE"}","why":"w$it"}""" }}]}"""

    private val prompts = mutableListOf<String>()
    private fun ai(vararg replies: String): LieAi {
        val queue = ArrayDeque(replies.toList())
        return LieAi { _, _, prompt, _ -> prompts += prompt; Result.success(queue.removeFirst()) }
    }

    @Test
    fun `only the chosen statement changes and the solver never sees the key`() = runTest {
        val task = ai(truth, lie, checks(3)).generate(config, "BGP", "Junior", 1).getOrThrow()
        assertEquals(2, task.lieIndex)
        assertEquals(statements[2], task.truth)
        assertEquals(statements - statements[2], task.statements.filterIndexed { i, _ -> i != 2 })
        assertFalse("planted" in prompts.last() || statements[2] in prompts.last())
    }

    @Test
    fun `a second mistake or an unnoticed one means a new text`() = runTest {
        val task = ai(truth, lie, checks(3, 5), truth, lie, checks(), truth, lie, checks(3)).generate(config, "BGP", "Junior", 1).getOrThrow()
        assertEquals(2, task.lieIndex)
        assertTrue("another statement is wrong" in prompts[3])
        assertTrue("was not recognised" in prompts[6])
    }

    @Test
    fun `three bad texts end with an error`() = runTest {
        val e = ai(truth, lie, checks(1), truth, lie, checks(1), truth, lie, checks(1)).generate(config, "BGP", "Junior", 1).exceptionOrNull()
        assertTrue(e is InvalidGeneratedContentException)
    }

    @Test
    fun `deep also checks the true text before spoiling it`() = runTest {
        val deep = config.copy(depth = AiDepthPrefs().with(AiActivity.LIE, AiDepth.DEEP))
        ai(truth, checks(2), truth, checks(), lie, checks(3)).generate(deep, "BGP", "Junior", 1).getOrThrow()
        assertTrue("statement 2 is wrong: w2" in prompts[2])
    }

    @Test
    fun `a review that skips a statement is not trusted`() {
        assertTrue(runCatching { LieAi.parseMistakes("""{"checks":[{"number":1,"verdict":"TRUE"}]}""", 6) }.isFailure)
    }

    @Test
    fun `address arithmetic is checked by code`() {
        assertEquals(emptyList<String>(), SubnetFacts.problems("В подсети 192.168.10.0/26 помещается 62 хоста, маска 255.255.255.192."))
        assertEquals(1, SubnetFacts.problems("В подсети /26 помещается 64 хоста.").size)
        assertEquals(1, SubnetFacts.problems("Маска 255.255.255.0 это префикс /25.").size)
        assertEquals(emptyList<String>(), SubnetFacts.problems("Сеть /24 делится на четыре подсети /26 по 62 хоста."))
        assertEquals(emptyList<String>(), SubnetFacts.problems("Адреса fe80::/10 есть на каждом интерфейсе."))
        assertEquals(emptyList<String>(), SubnetFacts.problems("Порт Gi0/1 соединён с сервером."))
    }

    private val task = LieTask("t", "T", "i", statements, 2, "truth", "p", "c", level = 2)

    @Test
    fun `an attempt is judged by the key`() {
        val run = LieRun("t")
        assertTrue(run.accuse(task, 2, "x").isCaught)
        val missed = run.accuse(task, 0, "x")
        assertFalse(missed.isOver)
        assertEquals(missed, missed.accuse(task, 0, "again"))
        assertTrue(missed.accuse(task, 1, "x").let { it.isOver && !it.isWon })
        val second = missed.accuse(task, 2, "x")
        assertTrue(run.accuse(task, 2, "x").isClean)
        assertTrue(second.isWon && !second.isClean)
        assertFalse(missed.copy(gaveUp = true).isWon)
    }

    @Test
    fun `tasks survive saving, broken ones are skipped`() {
        assertEquals(listOf(task), LieTaskCodec.decodeAll(LieTaskCodec.encodeAll(listOf(task, task.copy(id = "b", lieIndex = 9)))))
        assertEquals(emptyList<LieTask>(), LieTaskCodec.decodeAll("nonsense"))
        assertTrue(LieTaskGuard.problems(task.copy(truth = statements[2])).isNotEmpty())
    }
}

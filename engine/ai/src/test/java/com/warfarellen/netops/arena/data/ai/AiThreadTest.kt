package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Screens call the generators from the main thread; building requests and reading answers must not stay on it. */
@RunWith(AndroidJUnit4::class)
class AiThreadTest {
    private val caller = Thread.currentThread()

    @Test
    fun `answers are worked on away from the thread of the caller`() = runBlocking {
        val seen = mutableListOf<Thread>()
        AiStages.retrying(attempts = 1) { seen += Thread.currentThread(); Result.success(Unit) }
        LieAi { _, _, _, _ -> seen += Thread.currentThread(); Result.failure(AiErrors.notConfigured()) }.generate(AiConfig(), "OSPF", "Junior", 1)
        assertEquals(2, seen.size)
        seen.forEach { assertNotSame(caller, it) }
    }

    @Test
    fun `all prompts are read at once and stay in memory`() {
        AiPrompt.loadAll()
        assertTrue(AiPrompt.isLoaded)
    }
}

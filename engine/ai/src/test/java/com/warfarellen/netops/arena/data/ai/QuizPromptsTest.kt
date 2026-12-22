package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizPromptsTest {

    @Test
    fun `system prompt grants freedom and states only technical constraints`() {
        val sys = QuizPrompts.quizSystemPrompt()
        assertTrue(sys.contains("YOUR FREEDOM"))
        assertTrue(sys.contains("keep the set varied"))
        // The old rigid wording must be gone.
        assertFalse(sys.contains("STRICTLY FORBIDDEN"))
        // Every supported type and every domain is advertised to the model.
        listOf("EXACT_INPUT", "MATCH_PAIRS", "ORDERED_SEQUENCE", "TOPOLOGY_FAULT_TAP").forEach {
            assertTrue(it, sys.contains(it))
        }
        NetworkDomain.entries.forEach { assertTrue(it.name, sys.contains(it.name)) }
    }

    @Test
    fun `user prompt carries count topic level and optional angle`() {
        val p = QuizPrompts.quizUserPrompt(5, QuizDifficulty.L2_MIDDLE, "BGP", "weak at ECMP", angle = "config review")
        assertTrue(p.contains("exactly 5"))
        assertTrue(p.contains("BGP"))
        assertTrue(p.contains("ECMP"))
        assertTrue(p.contains("config review"))
        val noAngle = QuizPrompts.quizUserPrompt(3, QuizDifficulty.L1_NOC, "VLAN", "-")
        assertFalse(noAngle.contains("start from the genre"))
    }

    @Test
    fun `output language follows the requested language and prompts carry no Cyrillic`() {
        val de = QuizPrompts.quizSystemPrompt("German")
        assertTrue(de.contains("in German"))
        assertFalse(QuizPrompts.quizSystemPrompt("Japanese").contains("in German"))
        for (p in listOf(de, QuizPrompts.singleQuestionSystemPrompt("French"), QuizPrompts.topologyBuildSystemPrompt("Spanish"),
            com.warfarellen.netops.arena.data.ai.AssistantTools.systemPrompt("{}", "screen", "Korean"))) {
            assertFalse("prompt must be language-neutral English", p.any { it in '\u0400'..'\u04FF' })
        }
        assertTrue(com.warfarellen.netops.arena.model.AiLanguage.nameOf(java.util.Locale("ru")) == "Russian")
    }
}

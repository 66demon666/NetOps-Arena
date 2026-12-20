package com.example.data.ai

import com.example.model.NetworkDomain
import com.example.model.QuizDifficulty
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizPromptsTest {

    @Test
    fun `system prompt grants freedom and states only technical constraints`() {
        val sys = QuizPrompts.quizSystemPrompt()
        assertTrue(sys.contains("СВОБОДА"))
        assertTrue(sys.contains("набор должен быть разнообразным"))
        // The old rigid wording must be gone.
        assertFalse(sys.contains("СТРОГО ЗАПРЕЩЕНО"))
        assertFalse(sys.contains("минимум один"))
        // Every supported type and every domain is advertised to the model.
        listOf("EXACT_INPUT", "MATCH_PAIRS", "ORDERED_SEQUENCE", "TOPOLOGY_FAULT_TAP").forEach {
            assertTrue(it, sys.contains(it))
        }
        NetworkDomain.entries.forEach { assertTrue(it.name, sys.contains(it.name)) }
    }

    @Test
    fun `user prompt carries count topic level and optional angle`() {
        val p = QuizPrompts.quizUserPrompt(5, QuizDifficulty.L2_MIDDLE, "BGP", "слабо знает ECMP", angle = "ревью конфига")
        assertTrue(p.contains("ровно 5"))
        assertTrue(p.contains("BGP"))
        assertTrue(p.contains("ECMP"))
        assertTrue(p.contains("ревью конфига"))
        val noAngle = QuizPrompts.quizUserPrompt(3, QuizDifficulty.L1_NOC, "VLAN", "-")
        assertFalse(noAngle.contains("жанра"))
    }
}

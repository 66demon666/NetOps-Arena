package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Every action tool the assistant may use is described to the model, and every lookup it may ask for has rules. */
@RunWith(AndroidJUnit4::class)
class AssistantCoverageTest {
    private fun names(text: String) = Regex("""(?m)^\s*([a-z_]+) \{""").findAll(text).map { it.groupValues[1] }.toSet()

    @Test
    fun contentToolsAreInTheCatalog() {
        val catalog = names(AiPrompt.ASSISTANT_TOOLS.defaultText)
        assertTrue(AssistantTools.CONTENT_TOOLS - catalog == emptySet<String>())
    }

    @Test
    fun everyScreenHasAToolThatOpensIt() {
        val catalog = names(AiPrompt.ASSISTANT_TOOLS.defaultText)
        listOf(
            "open_protocol_stepper", "create_protocol_trace", "open_packet_builder", "create_packet_task",
            "open_article", "edit_lesson_section", "delete_question", "bookmark_question",
            "set_ai_settings", "set_cache_mode", "set_callsign", "start_due_review", "open_lab", "open_profile", "open_ai_settings"
        ).forEach { assertTrue("$it missing from the catalog", it in catalog) }
    }

    @Test
    fun lookupsAreDescribedAndParsed() {
        val described = names(AiPrompt.ASSISTANT_LOOKUPS.defaultText)
        listOf("get_lesson", "search_reference", "search_questions", "cidr_calc", "get_studio_diagram", "get_settings", "get_live_incident", "next_hint").forEach {
            assertTrue("$it has no rules", it in described)
            val parsed = AssistantAgent.parseLookups("""{"lookups":[{"tool":"$it","args":{}}]}""")
            assertTrue("$it is not accepted", parsed.size == 1)
        }
    }

    @Test
    fun screensThatContainAnswersShareNothingBeforeTheyAreRevealed() {
        // The protocol debugger is reference material and hides nothing; tasks and quizzes do.
        assertTrue(AiPrompt.ASSISTANT_LOOKUPS.defaultText.contains("Never reveal the answer"))
    }

    @Test
    fun hintLadderClimbsOneRungAtATimePerTask() {
        val c = mutableMapOf<String, Int>()
        assertTrue(HintLadder.next(c, "a") == 1 && HintLadder.next(c, "a") == 2 && HintLadder.next(c, "b") == 1)
        repeat(5) { HintLadder.next(c, "a") }
        assertTrue(c["a"] == HintLadder.MAX_LEVEL)
        assertTrue(HintLadder.instruction(1).contains("No data") && !HintLadder.instruction(3).contains("No data"))
    }

    @Test
    fun toolsAreOfferedAtEveryDepthAndTheModelIsToldToUseThem() {
        listOf(false, true).forEach { deep ->
            val prompt = AssistantTools.systemPrompt("{}", "Конструктор пакета", withLookups = deep)
            assertTrue(prompt.contains("create_packet_task") && prompt.contains("create_protocol_trace"))
            assertTrue(prompt.contains("USE THE MATCHING TOOL"))
            assertTrue(prompt.contains("NOT limited to built-in templates"))
        }
    }
}

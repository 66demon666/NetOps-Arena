package com.warfarellen.netops.arena.data.ai

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiPromptTest {
    @After fun standardPrompts() { AiPromptEdits.current = AiPromptEdits() }

    @Test
    fun `every prompt has its file, every file its prompt`() {
        val files = File("src/main/resources/ai-prompts").list()!!.map { it.removeSuffix(".txt") }.toSet()
        assertEquals(AiPrompt.entries.map { it.name.lowercase() }.toSet(), files)
    }

    @Test
    fun `no prompt text is left in code`() {
        val notMovedYet = setOf("CareerAi.kt", "ExplainAi.kt", "InterviewAi.kt", "PacketBuilderAi.kt")
        val prompt = Regex("\"(You are |Reply JSON|IMPORTANT:)|[Rr]eply (strictly |only )?(as |with |in )?JSON")
        val sources = listOf("../../app", "../../core", "..").flatMap { dir -> File(dir).walk().filter { it.extension == "kt" && "/src/main/" in it.path } }
        assertTrue(sources.any { it.name == "NetOpsViewModel.kt" } && sources.any { it.name == "LessonWriter.kt" })
        val found = sources.filter { it.name !in notMovedYet }.flatMap { f ->
            f.readLines().filter { l -> prompt.containsMatchIn(l) && !l.trim().startsWith("*") && !l.trim().startsWith("//") && "PONG_OK" !in l }.map { "${f.name}: ${it.trim()}" }
        }
        assertEquals("Move it to resources/ai-prompts, see AiPrompt", emptyList<String>(), found)
    }

    @Test
    fun `standard prompts are correct, use every declared value and explain it`() {
        val cyrillic = Regex("[А-Яа-яЁё]")
        AiPrompt.entries.forEach { p ->
            assertEquals(p.name, emptyList<PromptProblem>(), p.problems(p.defaultText))
            val declared = p.placeholders.filter { it.name != AiPrompt.LANGUAGE_RULE }
            assertEquals(p.name, emptySet<String>(), declared.map { it.name }.toSet() - PromptTemplate(p.defaultText).names)
            assertTrue(p.name, p.title.isNotBlank() && declared.all { it.about.isNotBlank() })
            // Prompts are in English; the only exception shows how to address a person in Russian.
            assertFalse(p.name, cyrillic.containsMatchIn(p.defaultText.replace("\"вы\"", "")))
        }
        assertEquals(AiPrompt.entries.size, AiPrompt.entries.map { it.activity to it.title }.distinct().size)
    }

    @Test
    fun `values and conditions`() {
        val t = PromptTemplate("A {{x}}\n{{#if y}}\nyes {{y}}\n{{#if z}}\ndeep\n{{/if}}\n{{else}}\nno\n{{/if}}\n{\"a\":{\"b\":1}} end{{#if z}}, {{z}}{{/if}}")
        assertEquals("A 1\nyes 2\n{\"a\":{\"b\":1}} end", t.render(mapOf("x" to "1", "y" to "2")))
        assertEquals("A {{y}}\nno\n{\"a\":{\"b\":1}} end, 3", t.render(mapOf("x" to "{{y}}", "z" to "3")))
        assertEquals(setOf("x", "y", "z"), t.names)
        listOf("{{#if a}}x", "x{{/if}}", "{{else}}", "{{#if a}}{{else}}{{else}}{{/if}}", "{{#each a}}").forEach { assertTrue(it, PromptTemplate(it).brokenTag != null) }
    }

    @Test
    fun `an edited prompt is used, a broken one is not`() {
        val p = AiPrompt.LIE_DISPUTE
        val values = arrayOf<Pair<String, Any?>>("topic" to "NAT", "statement" to "S", "objection" to "O")
        fun use(text: String?) { AiPromptEdits.current = AiPromptEdits.decode(AiPromptEdits().with(p, text).encode()) }
        val standard = p.text(*values)
        use("Judge {{statement}} \"comment\": \"isFalse\":"); assertEquals("Judge S \"comment\": \"isFalse\":", p.text(*values))
        assertEquals(listOf(PromptProblem.MissingPlaceholder("topic"), PromptProblem.MissingPlaceholder("objection"), PromptProblem.MissingPlaceholder(AiPrompt.LANGUAGE_RULE)), p.problems(AiPromptEdits.current[p]!!.text))
        use("Judge {{statment}}"); assertEquals(standard, p.text(*values))
        use("  "); assertEquals(standard, p.text(*values))
        use(p.defaultText); assertEquals(emptySet<AiPrompt>(), AiPromptEdits.current.changed)
        assertTrue(PromptProblem.MissingField("isFalse") in p.problems(p.defaultText.replace("isFalse", "wrong")))
        assertEquals("NAT", p.preview("{{topic}}"))
    }

    @Test
    fun `the player's language rule reaches the other prompts`() {
        AiPromptEdits.current = AiPromptEdits().with(AiPrompt.OUTPUT_LANGUAGE, "Speak {{language}} like a pirate.")
        assertTrue(AiPrompt.LIE_DISPUTE.text("topic" to "", "statement" to "", "objection" to "").contains("like a pirate."))
    }

    @Test
    fun `an edit made from another standard text is outdated`() {
        val edits = AiPromptEdits().with(AiPrompt.LIE_DISPUTE, "x")
        assertFalse(edits.isOutdated(AiPrompt.LIE_DISPUTE))
        assertTrue(AiPromptEdits.decode(edits.encode().replace(Regex("\"base\":-?\\d+"), "\"base\":1")).isOutdated(AiPrompt.LIE_DISPUTE))
        assertEquals(AiPromptEdits(), AiPromptEdits.decode("not json"))
    }
}

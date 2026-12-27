package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantAgentTest {

    @Test
    fun parsesReplyAndActions() {
        val raw = """
            {"reply": "Начни с OSPF.", "actions": [
              {"tool": "open_topic", "label": "Открыть OSPF", "args": {"topic_id": "top_ospf_core"}},
              {"tool": "create_lesson", "label": "Добавить урок", "args": {"topic_id": "top_ospf_core", "title": "T"}},
              {"tool": "", "label": "broken"}
            ]}
        """.trimIndent()
        val r = AssistantAgent.parse(raw)
        assertEquals("Начни с OSPF.", r.text)
        assertEquals(2, r.actions.size)
        assertEquals("top_ospf_core", r.actions[0].args.getString("topic_id"))
        assertTrue(r.actions[1].changesContent)
    }

    @Test
    fun nonJsonFallsBackToPlainText() {
        val r = AssistantAgent.parse("просто текст")
        assertEquals("просто текст", r.text)
        assertTrue(r.actions.isEmpty())
    }

    @Test
    fun systemPromptListsToolsAndContext() {
        val p = AssistantTools.systemPrompt("{\"level\":\"Junior\"}", "Сегодня")
        assertTrue("create_question" in p)
        assertTrue("\"level\":\"Junior\"" in p)
    }
}

class AssistantLookupsTest {
    @org.junit.Test
    fun lookupRepliesAreParsedAndFinalRepliesAreNot() {
        val l = AssistantAgent.parseLookups("""{"lookups":[{"tool":"get_current_task"},{"tool":"drop_database"},{"tool":"get_topic_stats","args":{"topic_id":"t1"}}]}""")
        org.junit.Assert.assertEquals(listOf("get_current_task", "get_topic_stats"), l.map { it.first })
        org.junit.Assert.assertEquals("t1", l[1].second.optString("topic_id"))
        org.junit.Assert.assertTrue(AssistantAgent.parseLookups("""{"reply":"hi","lookups":[{"tool":"get_current_task"}]}""").isEmpty())
        org.junit.Assert.assertTrue(AssistantAgent.parseLookups("not json").isEmpty())
    }

    @org.junit.Test
    fun lookupRulesOnlyAppearInDeepPrompts() {
        org.junit.Assert.assertFalse(AssistantTools.systemPrompt("{}", "x").contains("get_current_task"))
        org.junit.Assert.assertTrue(AssistantTools.systemPrompt("{}", "x", withLookups = true).contains("get_current_task"))
    }
}

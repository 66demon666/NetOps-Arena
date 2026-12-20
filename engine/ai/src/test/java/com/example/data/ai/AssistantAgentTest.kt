package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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

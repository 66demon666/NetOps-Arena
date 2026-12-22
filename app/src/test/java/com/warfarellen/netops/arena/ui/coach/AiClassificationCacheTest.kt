package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.data.ai.DesignReview
import com.warfarellen.netops.arena.data.ai.QuizPrompts
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.Specialization
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiClassificationCacheTest {

    @Test
    fun aiCategoriesGetSpecializationsFromTheirVocabulary() {
        val tags = Specialization.inferTags("Kubernetes CNI и VXLAN overlay в ЦОД")
        assertTrue(Specialization.DATACENTER_CLOUD.name in tags)
        assertTrue(Specialization.inferTags("Настройка WireGuard VPN").contains(Specialization.SECURITY.name))
        assertTrue(Specialization.inferTags("Кулинария").isEmpty())
    }

    @Test
    fun quizPromptAsksForVarietyAndAvoidsKnownTitles() {
        val p = QuizPrompts.quizUserPrompt(4, QuizDifficulty.L2_MIDDLE, "OSPF", "", avoidTitles = listOf("DR/BDR на broadcast"))
        assertTrue(p.contains("DR/BDR на broadcast"))
        assertTrue(p.contains("at least 3 different task types"))
        assertTrue(!QuizPrompts.quizSystemPrompt().contains("все задачи могут быть одного типа"))
    }

    @Test
    fun chatSurvivesRoundTrip() {
        val msgs = listOf(
            ChatMessage(1, true, "Привет"),
            ChatMessage(2, false, "Открой тему", listOf(AssistantAction("open_topic", "Открыть", JSONObject().put("topic_id", "top_bgp_ops"))), setOf(0))
        )
        val back = AiResultCodec.decodeChat(AiResultCodec.encodeChat(msgs))
        assertEquals(2, back.size)
        assertEquals("open_topic", back[1].actions.single().tool)
        assertEquals("top_bgp_ops", back[1].actions.single().args.optString("topic_id"))
        assertEquals(setOf(0), back[1].appliedActions)
    }

    @Test
    fun reviewCacheFindsSameSchemeOnly() {
        val review = DesignReview(7, "ok", listOf(DesignReview.Criterion("HA", 6, "нет второго аплинка")), listOf("SPOF"), listOf("LACP"))
        val k1 = AiResultCodec.reviewKey("{g1}", "req", "Middle")
        val store = AiResultCodec.putReview("", k1, review)
        assertEquals(review, AiResultCodec.findReview(store, k1))
        assertNull(AiResultCodec.findReview(store, AiResultCodec.reviewKey("{g2}", "req", "Middle")))
    }

    @Test
    fun modelListCacheKeepsTimestamp() {
        val raw = AiResultCodec.encodeModels(listOf("a", "b"), 42L)
        assertEquals(42L to listOf("a", "b"), AiResultCodec.decodeModels(raw))
    }
}

package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiModelsTest {
    private fun model(id: String, key: String = "key-$id") = AiModel(id, AiProvider.GEMINI, key, "model-$id")
    private val both = AiModels().save(model("a")).save(model("b")).assign(AiActivity.LESSON, "b")

    @Test
    fun `an activity uses its model and everything else the default one`() {
        assertEquals("a", both.forActivity(AiActivity.QUIZ)?.id)
        assertEquals("b", both.forActivity(AiActivity.LESSON)?.id)
        assertEquals("b", both.withDefault("b").forActivity(AiActivity.QUIZ)?.id)
        assertEquals("a", both.assign(AiActivity.LESSON, null).forActivity(AiActivity.LESSON)?.id)

        val config = AiConfig(models = both, depth = AiDepthPrefs().with(AiActivity.LESSON, AiDepth.DEEP)).forActivity(AiActivity.LESSON)
        assertEquals(listOf("model-b", "key-b"), listOf(config.modelName, config.apiKey))
        assertEquals(AiDepth.DEEP, config.depthFor(AiActivity.LESSON))
        assertEquals("m", AiConfig(modelName = "m").forActivity(AiActivity.LESSON).modelName)
    }

    @Test
    fun `a removed model or one without a key gives way to the default`() {
        val rest = both.remove("b")
        assertEquals("a", rest.forActivity(AiActivity.LESSON)?.id)
        assertEquals(emptyMap<AiActivity, String>(), rest.byActivity)
        assertEquals("b", both.remove("a").default?.id)
        assertEquals("b", both.remove("a").defaultId)
        assertNull(both.remove("a").remove("b").default)

        assertEquals("a", both.save(model("b", key = "")).forActivity(AiActivity.LESSON)?.id)
        val noDefaultKey = both.save(model("a", key = ""))
        assertEquals("b", noDefaultKey.default?.id)
        assertEquals("the choice comes back with the key", "a", noDefaultKey.save(model("a")).default?.id)
    }

    @Test
    fun `the list round-trips without keys and skips garbage`() {
        val models = both.save(model("b").copy(reasoning = AiReasoning(false, ReasoningEffort.LOW))).withDefault("b")
        val json = models.encodeList()
        assertFalse(json.contains("key-"))
        assertEquals(
            models.copy(list = models.list.map { it.copy(apiKey = "") }),
            AiModels.decode(json, models.defaultId, models.encodeActivities())
        )
        assertEquals(AiModels(), AiModels.decode("oops", "a", "LESSON=a,=,x"))
        val partly = AiModels.decode("""[1,{"id":"x"},{"id":"a","provider":"GEMINI"}]""", "gone", "LESSON=gone,QUIZ=a")
        assertEquals(listOf("a"), partly.list.map { it.id })
        assertEquals("a", partly.defaultId)
        assertEquals(mapOf(AiActivity.QUIZ to "a"), partly.byActivity)
    }
}

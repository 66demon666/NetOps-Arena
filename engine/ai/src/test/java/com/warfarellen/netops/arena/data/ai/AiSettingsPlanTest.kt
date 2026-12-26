package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.AiSettingsPlan.Reason
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiSettingsPlanTest {
    private val gemini = "https://generativelanguage.googleapis.com/v1beta"
    private val pro = AiModel("pro1", AiProvider.OPENAI_COMPATIBLE, "sk-secret-1", "deepseek-v4-pro", "https://api.deepseek.com")
    private val fast = AiModel("fast1", AiProvider.GEMINI, "sk-secret-2", "gemini-3.5-flash-lite", gemini)
    private val locked = AiModel("nokey", AiProvider.GEMINI, "", "gemini-3.5-flash", gemini)
    private val config = AiModels(listOf(pro, fast, locked), "pro1").let { AiConfig().with(pro).copy(models = it) }

    private fun plan(json: String) = AiSettingsPlan.of(JSONObject(json), config)

    @Test
    fun `all modes but the lessons get quick settings, the lessons deep ones`() {
        val plan = plan(
            """{"changes":[{"activities":["ALL"],"except":["LESSON","CURRICULUM"],"model":"fast1","thinking":"LOW","depth":"FAST"},
            {"activities":["LESSON","CURRICULUM"],"model":"deepseek-v4-pro","thinking":"HIGH","depth":"DEEP"}]}"""
        )
        val lessons = setOf(AiActivity.LESSON, AiActivity.CURRICULUM)
        assertEquals(AiActivity.modes.toSet(), plan.changes.keys)
        plan.changes.forEach { (mode, setup) ->
            assertEquals(mode.name, if (mode in lessons) "pro1" to AiDepth.DEEP else "fast1" to AiDepth.FAST, setup.modelId to setup.depth)
        }
        assertEquals(ReasoningEffort.HIGH, plan.changes.getValue(AiActivity.LESSON).thinking.effort)
        assertEquals(emptyList<Any>(), plan.skipped)
    }

    @Test
    fun `what is not named stays, and an untouched mode is not in the plan`() {
        val now = config.setupOf(AiActivity.QUIZ)
        val changed = plan("""{"changes":[{"activities":["QUIZ"],"depth":"${AiDepth.entries.first { it != now.depth }}"},{"activities":["LIE"],"depth":"${config.depthFor(AiActivity.LIE)}"}]}""").changes
        assertEquals(setOf(AiActivity.QUIZ), changed.keys)
        assertEquals(now.copy(depth = changed.values.single().depth), changed.values.single())
    }

    @Test
    fun `impossible wishes are named and the rest is done`() {
        val plan = plan("""{"changes":[{"activities":["QUIZ","CHESS"],"model":"gpt-99","depth":"FAST","thinking":"VERY"},{"activities":["LIE"],"model":"nokey"},{"activities":["EXPLAIN"],"model":"fast1","temperature":0.4}]}""")
        assertEquals(AiDepth.FAST, plan.changes.getValue(AiActivity.QUIZ).depth)
        assertFalse(AiActivity.LIE in plan.changes)
        assertEquals(
            setOf(Reason.UNKNOWN_MODE, Reason.UNKNOWN_MODEL, Reason.UNKNOWN_VALUE, Reason.NO_KEY, Reason.SAMPLING_FIXED), plan.skipped.map { it.reason }.toSet()
        )
    }

    @Test
    fun `the way back names every value there is now`() {
        val back = AiSettingsPlan.of(AiSettingsPlan.restoring(config, AiActivity.modes.toSet()), config)
        assertEquals(AiSettingsPlan(emptyMap()), back)
    }

    @Test
    fun `the report names models and modes and never a key`() {
        val text = AiSettingsReport.text(config, AiCacheMode.ALL_GENERATED, listOf("QUIZ, gemini: average 8.0"))
        AiActivity.modes.forEach { assertTrue(it.name, "- ${it.name}: model" in text) }
        assertTrue("average 8.0" in text && "NO KEY" in text && "pro1" in text)
        assertFalse(text, "secret" in text || "{{" in text)
        assertFalse("average" in AiSettingsReport.text(config, AiCacheMode.ALL_GENERATED, emptyList()))
    }
}

package com.warfarellen.netops.arena.engine.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiEngineUnitTest {

    private val aiEngine: AiEngineContract = ModularAiEngine()

    @Test
    fun `ai config readiness and curriculum template honor zero choice rules`() {
        val empty = AiConfig(provider = AiProvider.GEMINI, apiKey = "", modelName = "gemini-2.5-flash")
        assertFalse(empty.isConfigured)

        val configured = empty.copy(apiKey = "test-key")
        assertTrue(configured.isConfigured)

        assertEquals("evpn_vxlan_bgp", aiEngine.slugify("EVPN / VXLAN & BGP!"))
        val template = aiEngine.buildCurriculumPromptTemplate("EVPN", "OVERLAY_CLOUD")
        assertTrue(template.contains("EXACT_INPUT"))
        assertTrue(template.contains("MATCH_PAIRS"))
        assertTrue(template.contains("ORDERED_SEQUENCE"))
        assertFalse(template.contains("SINGLE_CHOICE"))
        assertFalse(template.contains("MULTI_SELECT"))

        val unwrapped = CurriculumTransfer.extractJsonObject("```json\n{\"ok\":true}\n```")
        assertEquals("{\"ok\":true}", unwrapped)
    }
}

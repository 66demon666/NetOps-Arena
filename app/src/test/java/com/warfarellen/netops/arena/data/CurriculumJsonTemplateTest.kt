package com.warfarellen.netops.arena.data

import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CurriculumJsonTemplateTest {
    @Test
    fun templateParsesAsAValidPack() {
        val raw = CurriculumTransfer.buildJsonTemplate("ROUTING_L3")
        val pack = CurriculumTransfer.parseCurriculumPackJson(raw).getOrThrow()
        assertEquals("ROUTING_L3", pack.topic.categoryId)
        assertEquals(3, pack.questions.size)
        assertTrue(pack.topic.titleRu.isNotBlank())
    }
}

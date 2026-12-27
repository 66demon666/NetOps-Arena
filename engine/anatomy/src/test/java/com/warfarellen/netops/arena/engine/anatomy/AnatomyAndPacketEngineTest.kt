package com.warfarellen.netops.arena.engine.anatomy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.PacketChallengeKind
import com.warfarellen.netops.arena.model.PacketDissectChallenge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnatomyAndPacketEngineTest {

    private val anatomyEngine: DeviceAnatomyContract = ModularDeviceAnatomyEngine()
    private val packetEngine: PacketDissectEngineContract = ModularPacketDissectEngine()

    @Test
    fun `device anatomy pipelines verify fast path vs cpu punt`() {
        val archs = anatomyEngine.getAllArchitectures()
        assertEquals(3, archs.size)

        val router = anatomyEngine.getArchitecture(DeviceArchitectureType.ROUTER_L3)
        val fastPath = router.scenarios.first { it.id == "rtr_cef_fast" }
        val fastSummary = anatomyEngine.summarizeStep(router, fastPath, fastPath.steps.lastIndex)
        assertFalse(fastSummary.usesControlPlaneCpu)

        val arpPunt = router.scenarios.first { it.id == "rtr_arp_punt" }
        val puntSummary = anatomyEngine.summarizeStep(router, arpPunt, arpPunt.steps.lastIndex)
        assertTrue(puntSummary.usesControlPlaneCpu)
    }

    @Test
    fun `packet dissect engine validates hex bitmask and enforces zero xp on zero solved`() {
        val hexChallenge = PacketDissectChallenge(
            id = "test_hex",
            kind = PacketChallengeKind.DECODE_HEX,
            title = "Decode VID",
            promptRu = "Prompt",
            expectedAnswers = listOf("100", "0x064"),
            postMortemRu = "PM"
        )
        assertTrue(packetEngine.evaluateDecodeHex(hexChallenge, "  0x064 "))
        assertFalse(packetEngine.evaluateDecodeHex(hexChallenge, "200"))

        val flipChallenge = PacketDissectChallenge(
            id = "test_flip",
            kind = PacketChallengeKind.FLIP_BITS,
            title = "Flags",
            promptRu = "Prompt",
            bitLabels = List(8) { "b$it" },
            targetBitMask = 0xC0,
            postMortemRu = "PM"
        )
        var mask = 0
        mask = packetEngine.toggleBitMask(mask, 7)
        mask = packetEngine.toggleBitMask(mask, 6)
        assertEquals("0xC0", packetEngine.formatBitMaskHex(mask))
        assertTrue(packetEngine.evaluateFlipBits(flipChallenge, mask))

        assertEquals(0, packetEngine.calculateRoundXp(0))
        assertEquals(90, packetEngine.calculateRoundXp(2))
    }
}

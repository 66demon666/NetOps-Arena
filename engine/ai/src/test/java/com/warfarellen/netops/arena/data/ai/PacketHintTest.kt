package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketHint
import com.warfarellen.netops.arena.model.PacketScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PacketHintTest {
    private val s = PacketScenario(
        "s", "T", "Task",
        layers = listOf(
            BuilderLayer("eth", "Ethernet II", "Frame between neighbours", listOf(BuilderField("ethertype", "EtherType", listOf("0x0800", "0x0806"), "0x0800", "why"))),
            BuilderLayer("ip4", "IPv4", "Delivery by IPv4 address", listOf(BuilderField("ttl", "TTL", emptyList(), "5", "why"))),
            BuilderLayer("udp", "UDP", "Ports without a connection")
        ),
        distractors = listOf(BuilderLayer("tcp", "TCP", "")), spec = listOf("TTL 5")
    )

    @Test
    fun theOrderIsHintedWithoutNamingWhatIsMissing() {
        val hints = PacketHint.all(s, listOf("tcp", "udp", "eth"), false, emptyMap())
        assertEquals(listOf(PacketHint.Foreign("TCP"), PacketHint.Misplaced("Ethernet II", "Frame between neighbours"), PacketHint.Missing(1, "")), hints)
        assertEquals(PacketHint.Missing(2, ""), PacketHint.all(s, listOf("eth"), false, emptyMap()).first())
        assertEquals(PacketHint.Missing(2, "Ports without a connection"), PacketHint.all(s, listOf("eth"), false, emptyMap()).last())
        assertEquals(listOf(PacketHint.NoMistakes), PacketHint.all(s, listOf("eth", "ip4", "udp"), false, emptyMap()))
    }

    @Test
    fun fieldsAreHintedWithoutTheRightValue() {
        val hints = PacketHint.all(s, s.layers.map { it.id }, true, mapOf("eth.ethertype" to "0x0806"))
        assertTrue(hints.toString(), hints.first() is PacketHint.Wrong)
        assertTrue(hints.toString(), hints.any { it is PacketHint.LeftUsual && it.isInBrief && it.value == "64" })
        assertFalse(hints.toString(), "0x0800" in hints.toString())
    }
}

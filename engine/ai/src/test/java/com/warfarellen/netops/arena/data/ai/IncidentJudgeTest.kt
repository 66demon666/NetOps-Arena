package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IncidentJudgeTest {
    @Test
    fun parsesVerdicts() {
        assertEquals(true, IncidentJudge.parse("""{"fixed":true,"reason":"x"}"""))
        assertEquals(false, IncidentJudge.parse("""{"fixed":false}"""))
        assertNull(IncidentJudge.parse("""{"reason":"?"}"""))
        assertNull(IncidentJudge.parse("garbage"))
    }

    @Test
    fun promptCarriesTruthAndEveryAction() {
        val p = IncidentJudge.prompt("""{"rootCause":"MTU mismatch"}""", listOf("show ip route", "ip link set eth0 mtu 9000"), "ok")
        assertTrue(p.contains("MTU mismatch") && p.contains("mtu 9000") && p.contains("show ip route"))
    }
}

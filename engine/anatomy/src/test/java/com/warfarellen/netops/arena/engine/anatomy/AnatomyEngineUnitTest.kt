package com.warfarellen.netops.arena.engine.anatomy

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnatomyEngineUnitTest {

    private val engine: DeviceAnatomyContract = ModularDeviceAnatomyEngine()

    @Test
    fun `findScenarioById resolves switch and mls scenarios and prompt catalog covers all planes`() {
        val lacp = engine.findScenarioById("sw_lacp_hash")
        assertNotNull(lacp)
        assertEquals(DeviceArchitectureType.SWITCH_L2, lacp!!.first.type)
        assertTrue(lacp.second.steps.size >= 4)

        val vxlan = engine.findScenarioById("mls_vxlan_encap")
        assertNotNull(vxlan)
        assertEquals(DeviceArchitectureType.MULTILAYER_SWITCH, vxlan!!.first.type)
        assertTrue(vxlan.second.hardwareTables.isNotEmpty())

        val catalog = AnatomyJsonCodec.buildPromptComponentCatalog(engine)
        assertTrue(catalog.contains("SWITCH_L2"))
        assertTrue(catalog.contains("ROUTER_L3"))
        assertTrue(catalog.contains("MULTILAYER_SWITCH"))
    }
}

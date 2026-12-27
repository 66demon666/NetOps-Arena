package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopologySolvabilityTest {
    private val client = LiveNetworkSimulatorClient()

    private val nodes = """[{"id":"a","label":"A","role":"r","type":"CLIENT","x":0.1,"y":0.5,"status":"OK","config":{"adminUp":true}},
        {"id":"b","label":"B","role":"r","type":"SERVER","x":0.9,"y":0.5,"status":"OK","config":{"adminUp":true}}]"""

    private fun raw(solutionLinks: String?) = """{"title":"T","scenario":"S","difficulty":"2",
        "topologyGraph":{"id":"g","title":"g","nodes":$nodes,"links":[]},
        "topologyObjective":{"sourceNodeId":"a","targetNodeId":"b","requiredReachablePairs":[["a","b"]],"allowAddLink":true},
        ${if (solutionLinks == null) "" else """"solutionGraph":{"id":"s","title":"s","nodes":$nodes,"links":$solutionLinks},"""}
        "postMortem":"pm"}"""

    private fun problems(solutionLinks: String?): List<String>? {
        val r = raw(solutionLinks)
        return client.solvabilityProblems(r, client.parseAiTopologyChallenge(r, "m", buildFromScratch = false).getOrThrow())
    }

    @Test
    fun aSolvableTaskHasNoProblems() {
        assertEquals(emptyList<String>(), problems("""[{"id":"l1","from":"a","to":"b","label":"1G","cost":10,"status":"UP"}]"""))
    }

    @Test
    fun anUnsolvableTaskIsReported() {
        assertTrue(problems("[]")!!.isNotEmpty())
    }

    @Test
    fun noSolutionMeansNothingToVerify() {
        assertNull(problems(null))
    }

    @Test
    fun cyclesAreAllowedWhenRedundancyIsRequired() {
        val r = raw(null).replace("\"allowAddLink\":true", "\"allowAddLink\":true,\"forbidCycles\":true,\"minLinkDisjointPaths\":2")
        val o = client.parseAiTopologyChallenge(r, "m", buildFromScratch = false).getOrThrow().topologyObjective!!
        assertEquals(2, o.minLinkDisjointPaths)
        assertEquals(false, o.forbidCycles)
    }
}

package com.warfarellen.netops.arena.data.content

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.topology.TopologySolver
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BuiltInTopologySolvableTest {
    /** The tasks were made by hand and have solutions, so they also measure the search that judges tasks of a model. */
    @Test
    fun theAppSolvesEveryBuiltInTask() {
        val solver = TopologySolver()
        val unsolved = TopologyChallengeBank.topologyQuestions.filter { q -> solver.solve(q.topologyGraph!!, q.topologyObjective!!) == null }
        assertEquals(emptyList<String>(), unsolved.map { it.id })
    }
}

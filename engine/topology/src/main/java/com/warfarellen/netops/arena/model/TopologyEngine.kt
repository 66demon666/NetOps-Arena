package com.warfarellen.netops.arena.model

import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract

/**
 * Backward-compatible facade delegating to modular [ModularTopologyEngine].
 */
object TopologyEngine : TopologyEngineContract by ModularTopologyEngine()

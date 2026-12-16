package com.example.model

import com.example.engine.topology.ModularTopologyEngine
import com.example.engine.topology.TopologyEngineContract

/**
 * Backward-compatible facade delegating to modular [ModularTopologyEngine].
 */
object TopologyEngine : TopologyEngineContract by ModularTopologyEngine()

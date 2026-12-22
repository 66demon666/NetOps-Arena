package com.warfarellen.netops.arena.model

import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract

/**
 * Backward-compatible facade delegating to modular [ModularSubnetEngine].
 */
object SubnetEngine : SubnetEngineContract by ModularSubnetEngine()

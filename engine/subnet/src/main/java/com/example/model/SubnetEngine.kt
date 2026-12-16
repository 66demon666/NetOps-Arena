package com.example.model

import com.example.engine.subnet.ModularSubnetEngine
import com.example.engine.subnet.SubnetEngineContract

/**
 * Backward-compatible facade delegating to modular [ModularSubnetEngine].
 */
object SubnetEngine : SubnetEngineContract by ModularSubnetEngine()

package com.warfarellen.netops.arena.engine

import com.warfarellen.netops.arena.engine.ai.AiEngineContract
import com.warfarellen.netops.arena.engine.ai.ModularAiEngine
import com.warfarellen.netops.arena.engine.anatomy.DeviceAnatomyContract
import com.warfarellen.netops.arena.engine.anatomy.ModularDeviceAnatomyEngine
import com.warfarellen.netops.arena.engine.anatomy.ModularPacketDissectEngine
import com.warfarellen.netops.arena.engine.anatomy.PacketDissectEngineContract
import com.warfarellen.netops.arena.engine.quiz.ModularQuizEngine
import com.warfarellen.netops.arena.engine.quiz.QuizEngineContract
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.engine.visualization.ModularVisualizationEngine
import com.warfarellen.netops.arena.engine.visualization.VisualizationEngineContract

/**
 * Modular registry holding all independent core engines of NetOps Arena.
 * Each engine lives in its own Gradle module (:engine:*) and can be swapped,
 * tested, or evolved independently without coupling to Room or Compose UI.
 */
data class NetOpsEngines(
    val topology: TopologyEngineContract = ModularTopologyEngine(),
    val subnet: SubnetEngineContract = ModularSubnetEngine(),
    val anatomy: DeviceAnatomyContract = ModularDeviceAnatomyEngine(),
    val packet: PacketDissectEngineContract = ModularPacketDissectEngine(),
    val quiz: QuizEngineContract = ModularQuizEngine(subnet),
    val ai: AiEngineContract = ModularAiEngine(topology),
    val visualization: VisualizationEngineContract = ModularVisualizationEngine()
)

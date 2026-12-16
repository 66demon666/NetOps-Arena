package com.example.engine

import com.example.engine.ai.AiEngineContract
import com.example.engine.ai.ModularAiEngine
import com.example.engine.anatomy.DeviceAnatomyContract
import com.example.engine.anatomy.ModularDeviceAnatomyEngine
import com.example.engine.anatomy.ModularPacketDissectEngine
import com.example.engine.anatomy.PacketDissectEngineContract
import com.example.engine.quiz.ModularQuizEngine
import com.example.engine.quiz.QuizEngineContract
import com.example.engine.subnet.ModularSubnetEngine
import com.example.engine.subnet.SubnetEngineContract
import com.example.engine.topology.ModularTopologyEngine
import com.example.engine.topology.TopologyEngineContract
import com.example.engine.visualization.ModularVisualizationEngine
import com.example.engine.visualization.VisualizationEngineContract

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

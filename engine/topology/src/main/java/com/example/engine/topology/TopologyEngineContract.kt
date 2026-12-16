package com.example.engine.topology

import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyEvaluation
import com.example.model.TopologyGraph
import com.example.model.TopologyNodeType
import com.example.model.TopologyObjective
import org.json.JSONObject

/**
 * Modular contract for 2D network topology operations.
 * Separates layout/mutations, device config updates, path/loop verification, and JSON serialization.
 */
interface TopologyEngineContract {
    fun autoLayout(graph: TopologyGraph): TopologyGraph

    fun moveNode(graph: TopologyGraph, nodeId: String, nx: Float, ny: Float): TopologyGraph
    fun addNode(
        graph: TopologyGraph,
        label: String,
        type: TopologyNodeType,
        role: String = "",
        x: Float = 0.5f,
        y: Float = 0.5f
    ): TopologyGraph
    fun removeNode(graph: TopologyGraph, nodeId: String): TopologyGraph
    fun updateNodeConfig(graph: TopologyGraph, nodeId: String, config: TopologyDeviceConfig): TopologyGraph

    fun addLink(
        graph: TopologyGraph,
        fromId: String,
        toId: String,
        label: String = "10G",
        cost: Int = 10
    ): TopologyGraph
    fun removeLink(graph: TopologyGraph, linkId: String): TopologyGraph
    fun toggleLinkStatus(graph: TopologyGraph, linkId: String): TopologyGraph
    fun cycleNodeStatus(graph: TopologyGraph, nodeId: String): TopologyGraph

    fun shortestPath(graph: TopologyGraph, sourceId: String, targetId: String): List<String>
    fun isReachable(graph: TopologyGraph, sourceId: String, targetId: String): Boolean
    fun hasCycle(graph: TopologyGraph): Boolean
    fun hasSingleLinkRedundancy(graph: TopologyGraph, sourceId: String, targetId: String): Boolean
    fun mustPassThrough(
        graph: TopologyGraph,
        sourceId: String,
        targetId: String,
        requiredNodeId: String
    ): Boolean
    fun evaluateObjective(graph: TopologyGraph, objective: TopologyObjective): TopologyEvaluation

    fun exportJson(graph: TopologyGraph): String
    fun exportObjectiveObject(objective: TopologyObjective): JSONObject
    fun fromJson(rawText: String, fallbackTitle: String = "Топология"): Result<TopologyGraph>
    fun parseGraphObject(obj: JSONObject, fallbackTitle: String = "Топология"): TopologyGraph
    fun parseObjectiveObject(obj: JSONObject?): TopologyObjective?
    fun buildTopologyDrawPromptTemplate(request: String): String
    fun buildTopologyChallengePromptTemplate(
        requirementsPrompt: String,
        buildFromScratch: Boolean = true,
        difficultyBadge: String = "MED"
    ): String
}

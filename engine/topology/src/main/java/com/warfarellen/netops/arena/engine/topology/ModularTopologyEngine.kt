package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEvaluation
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import org.json.JSONObject

class ModularTopologyEngine(
    private val mutator: TopologyMutator = TopologyMutator(),
    private val analyzer: TopologyAnalyzer = TopologyAnalyzer(),
    private val codec: TopologyJsonCodec = TopologyJsonCodec(mutator)
) : TopologyEngineContract {

    override fun autoLayout(graph: TopologyGraph): TopologyGraph = mutator.autoLayout(graph)

    override fun arrange(graph: TopologyGraph): TopologyGraph = mutator.arrange(graph)

    override fun moveNode(graph: TopologyGraph, nodeId: String, nx: Float, ny: Float): TopologyGraph =
        mutator.moveNode(graph, nodeId, nx, ny)

    override fun addNode(
        graph: TopologyGraph,
        label: String,
        type: TopologyNodeType,
        role: String,
        x: Float,
        y: Float
    ): TopologyGraph = mutator.addNode(graph, label, type, role, x, y)

    override fun removeNode(graph: TopologyGraph, nodeId: String): TopologyGraph =
        mutator.removeNode(graph, nodeId)

    override fun updateNodeConfig(
        graph: TopologyGraph,
        nodeId: String,
        config: TopologyDeviceConfig
    ): TopologyGraph = mutator.updateNodeConfig(graph, nodeId, config)

    override fun addLink(
        graph: TopologyGraph,
        fromId: String,
        toId: String,
        label: String,
        cost: Int
    ): TopologyGraph = mutator.addLink(graph, fromId, toId, label, cost)

    override fun removeLink(graph: TopologyGraph, linkId: String): TopologyGraph =
        mutator.removeLink(graph, linkId)

    override fun toggleLinkStatus(graph: TopologyGraph, linkId: String): TopologyGraph =
        mutator.toggleLinkStatus(graph, linkId)

    override fun cycleNodeStatus(graph: TopologyGraph, nodeId: String): TopologyGraph =
        mutator.cycleNodeStatus(graph, nodeId)

    override fun shortestPath(graph: TopologyGraph, sourceId: String, targetId: String): List<String> =
        analyzer.shortestPath(graph, sourceId, targetId)

    override fun isReachable(graph: TopologyGraph, sourceId: String, targetId: String): Boolean =
        analyzer.isReachable(graph, sourceId, targetId)

    override fun hasCycle(graph: TopologyGraph): Boolean = analyzer.hasCycle(graph)

    override fun hasSingleLinkRedundancy(graph: TopologyGraph, sourceId: String, targetId: String): Boolean =
        analyzer.hasSingleLinkRedundancy(graph, sourceId, targetId)

    override fun mustPassThrough(
        graph: TopologyGraph,
        sourceId: String,
        targetId: String,
        requiredNodeId: String
    ): Boolean = analyzer.mustPassThrough(graph, sourceId, targetId, requiredNodeId)

    override fun evaluateObjective(graph: TopologyGraph, objective: TopologyObjective): TopologyEvaluation =
        analyzer.evaluateObjective(graph, objective)

    override fun exportJson(graph: TopologyGraph): String = codec.exportJson(graph)

    override fun exportObjectiveObject(objective: TopologyObjective): JSONObject =
        codec.exportObjectiveObject(objective)

    override fun fromPlacedJson(rawText: String): TopologyGraph? = codec.fromPlacedJson(rawText)

    override fun fromJson(rawText: String, fallbackTitle: String): Result<TopologyGraph> =
        codec.fromJson(rawText, fallbackTitle)

    override fun parseGraphObject(obj: JSONObject, fallbackTitle: String): TopologyGraph =
        codec.parseGraphObject(obj, fallbackTitle)

    override fun parseObjectiveObject(obj: JSONObject?): TopologyObjective? =
        codec.parseObjectiveObject(obj)

    override fun buildTopologyDrawPromptTemplate(request: String): String =
        codec.buildTopologyDrawPromptTemplate(request)

    override fun buildTopologyChallengePromptTemplate(
        requirementsPrompt: String,
        buildFromScratch: Boolean,
        difficultyBadge: String
    ): String = codec.buildTopologyChallengePromptTemplate(
        requirementsPrompt = requirementsPrompt,
        buildFromScratch = buildFromScratch,
        difficultyBadge = difficultyBadge
    )
}

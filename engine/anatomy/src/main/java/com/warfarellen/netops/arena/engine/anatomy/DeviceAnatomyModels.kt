package com.warfarellen.netops.arena.engine.anatomy

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.model.AppText

enum class DeviceArchitectureType(
    val titleRu: String,
    val shortBadge: String,
    val chipsetSummaryRu: String
) {
    SWITCH_L2(
        titleRu = AppText.get(R.string.device_l2_switch),
        shortBadge = "L2 Switch",
        chipsetSummaryRu = "Cut-Through ASIC • CAM + PACL • CoPP + STP/LACP Control Plane"
    ),
    ROUTER_L3(
        titleRu = AppText.get(R.string.device_l3_router),
        shortBadge = "L3 Router",
        chipsetSummaryRu = "TCAM LPM FIB • Adjacency Rewrite • BGP/OSPF RIB & CoPP CPU"
    ),
    MULTILAYER_SWITCH(
        titleRu = AppText.get(R.string.device_l3_switch_mls),
        shortBadge = "L3 MLS",
        chipsetSummaryRu = "Unified SVI L2/L3 Pipeline • 5-Tuple ECMP • Shared MMU (ECN)"
    )
}

enum class HardwarePlane(val titleRu: String) {
    IO_FABRIC(AppText.get(R.string.device_i_o_phy_and_queues)),
    DATA_PLANE("Data Plane • ASIC Fast Path"),
    CONTROL_PLANE("Control Plane • CPU Slow Path")
}

enum class PacketFlowOutcome(val titleRu: String) {
    FAST_PATH("ASIC Fast-Path"),
    CPU_PUNT("CPU Punt (Slow Path)"),
    FLOOD(AppText.get(R.string.device_l2_flood_all_ports)),
    DROP(AppText.get(R.string.device_dropped))
}

@Immutable
data class HardwareComponentSpec(
    val id: String,
    val shortTitle: String,
    val fullTitle: String,
    val memoryChipLabel: String,
    val plane: HardwarePlane,
    val x: Float,
    val y: Float,
    val roleRu: String,
    val telemetryMetricRu: String,
    val latencyNsLabel: String
)

@Immutable
data class HardwareBusSpec(
    val fromId: String,
    val toId: String,
    val busLabel: String = ""
)

@Immutable
data class HardwareTableRow(
    val cells: List<String>,
    val isHighlighted: Boolean = false,
    val isAlert: Boolean = false
)

@Immutable
data class HardwareTableSnapshot(
    val tableTitleRu: String,
    val columns: List<String>,
    val rows: List<HardwareTableRow>
)

@Immutable
data class PacketStepState(
    val stepIndex: Int,
    val componentId: String,
    val actionTitleRu: String,
    val detailRu: String,
    val packetBadge: String,
    val l2HeaderSummary: String,
    val l3HeaderSummary: String,
    val pathKind: PacketFlowOutcome,
    val stepLatencyNs: Int,
    val activeTableRowsHighlight: List<String> = emptyList()
)

@Immutable
data class PacketTraversalScenario(
    val id: String,
    val titleRu: String,
    val subtitleRu: String,
    val outcome: PacketFlowOutcome,
    val steps: List<PacketStepState>,
    val hardwareTables: List<HardwareTableSnapshot>,
    val checkQuestionRu: String,
    val checkTargetComponentId: String,
    val checkExplanationRu: String,
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val sourceLabel: String = "Built-in"
)

@Immutable
data class DeviceArchitectureSpec(
    val type: DeviceArchitectureType,
    val titleRu: String,
    val chipsetNote: String,
    val throughputSpecRu: String,
    val components: List<HardwareComponentSpec>,
    val buses: List<HardwareBusSpec>,
    val scenarios: List<PacketTraversalScenario>
)

@Immutable
data class TraversalSummary(
    val currentStep: PacketStepState,
    val visitedComponentIds: Set<String>,
    val traversedBusKeys: Set<Pair<String, String>>,
    val cumulativeLatencyNs: Int,
    val usesControlPlaneCpu: Boolean
)

@Immutable
data class AnatomyEmbedSpec(
    val architectureType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
    val customTitleRu: String = "",
    val scenario: PacketTraversalScenario
)

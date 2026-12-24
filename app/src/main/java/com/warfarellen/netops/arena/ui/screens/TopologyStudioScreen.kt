package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.ChipFlow
import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.runtime.mutableIntStateOf
import com.warfarellen.netops.arena.data.local.SavedTopologyEntity
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEngine
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard
import com.warfarellen.netops.arena.ui.components.BlueprintScreenHeader
import com.warfarellen.netops.arena.ui.components.InteractiveTopologyCanvas
import com.warfarellen.netops.arena.ui.components.TopologyMissionLauncherDialog
import com.warfarellen.netops.arena.ui.components.TopologyNodeConfigInspector
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@Composable
fun TopologyStudioScreen(
    uiState: NetOpsUiState,
    onUpdateGraph: (TopologyGraph) -> Unit,
    onSelectNode: (String?) -> Unit,
    onUpdateNodeConfig: (String, TopologyDeviceConfig) -> Unit,
    onGenerateWithAi: (String) -> Unit,
    onImportJson: (String) -> Unit,
    onSaveTopology: (TopologyGraph) -> Unit,
    onLoadSavedTopology: (SavedTopologyEntity) -> Unit,
    onDeleteSavedTopology: (String) -> Unit,
    onClearStatus: () -> Unit,
    onExit: () -> Unit,
    onUndoReplace: () -> Unit = {},
    onSelectDifficulty: (QuizDifficulty) -> Unit = {},
    onStartAiTopologyChallenge: (requirementsPrompt: String, difficulty: QuizDifficulty, buildFromScratch: Boolean) -> Unit = { _, _, _ -> },
    onClearTopologyMissionError: () -> Unit = {},
    /** The launcher window was closed while its request goes on. */
    onHideWork: (com.warfarellen.netops.arena.work.AiTask) -> Unit = {},
    onCreateTaskFromStudio: (
        title: String,
        scenario: String,
        objective: TopologyObjective,
        difficulty: Int,
        launchImmediately: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    onOpenApiSettings: () -> Unit = {},
    designReview: com.warfarellen.netops.arena.ui.coach.DesignReviewUiState = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(),
    onRunDesignReview: (String) -> Unit = {},
    onClearDesignReview: () -> Unit = {}
) {
    BackHandler { onExit() }

    val context = LocalContext.current
    val graph = uiState.studioTopology
    var newNodeLabel by remember { mutableStateOf("") }
    var selectedNodeType by remember { mutableStateOf(TopologyNodeType.ROUTER) }
    var pathSrcId by remember(graph.id, graph.nodes.size) {
        mutableStateOf(graph.nodes.firstOrNull()?.id)
    }
    var pathDstId by remember(graph.id, graph.nodes.size) {
        mutableStateOf(graph.nodes.lastOrNull()?.id)
    }

    var aiPromptText by remember { mutableStateOf(AppText.get(R.string.topology_studio_otkazoustoychivaya_set_cod_spine)) }
    var rawJsonInput by remember { mutableStateOf("") }

    // Custom & AI Topology Task Builder State
    var showAiTopologyMissionDialog by remember { mutableStateOf(false) }
    var taskTitle by remember(graph.id) { mutableStateOf(AppText.get(R.string.topology_studio_tz, graph.title)) }
    var taskScenario by remember {
        mutableStateOf(AppText.get(R.string.topology_studio_postroyte_i_nastroyte_set))
    }
    var taskForbidCycles by remember { mutableStateOf(true) }
    var taskRequireRedundancy by remember { mutableStateOf(false) }
    var taskRequireAllConnected by remember { mutableStateOf(true) }
    var taskRequireFirewallTransit by remember { mutableStateOf(false) }
    var taskAllowAddNodes by remember { mutableStateOf(true) }
    var taskDifficulty by remember { mutableIntStateOf(2) }

    val computedPath = remember(graph, pathSrcId, pathDstId) {
        if (pathSrcId != null && pathDstId != null && pathSrcId != pathDstId) {
            TopologyEngine.shortestPath(graph, pathSrcId!!, pathDstId!!)
        } else {
            emptyList()
        }
    }
    val hasRedundancy = remember(graph, pathSrcId, pathDstId) {
        if (pathSrcId != null && pathDstId != null && pathSrcId != pathDstId) {
            TopologyEngine.hasSingleLinkRedundancy(graph, pathSrcId!!, pathDstId!!)
        } else {
            false
        }
    }
    val hasCycle = remember(graph) { TopologyEngine.hasCycle(graph) }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            BoxHeaderWrapper(
                onExit = onExit,
                onSave = { onSaveTopology(graph) }
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                uiState.studioStatusMessage?.let { msg ->
                    item(key = "studio_status", contentType = "status") {
                        val isError = msg.startsWith(stringResource(R.string.topology_studio_oshibka), ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            ),
                            onClick = onClearStatus
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                    }
                }

                if (uiState.canUndoStudioReplace) {
                    item(key = "studio_undo", contentType = "action") {
                        TextButton(onClick = onUndoReplace, modifier = Modifier.testTag("studio_undo_button")) {
                            Text(stringResource(R.string.studio_undo_replace))
                        }
                    }
                }

                // Spacious Interactive 2D Graph Canvas
                item(key = "studio_canvas", contentType = "canvas") {
                    InteractiveTopologyCanvas(
                        graph = graph,
                        canvasHeight = 400.dp,
                        editable = true,
                        allowAddLink = true,
                        allowToggleLink = true,
                        allowDeleteLink = true,
                        allowDeleteNode = true,
                        allowToggleNodeStatus = false,
                        externalSelectedNodeId = uiState.studioSelectedNodeId,
                        highlightedPathIds = computedPath,
                        showLoopWarning = hasCycle,
                        onMoveNode = { id, nx, ny -> onUpdateGraph(TopologyEngine.moveNode(graph, id, nx, ny)) },
                        onAddLink = { from, to -> onUpdateGraph(TopologyEngine.addLink(graph, from, to)) },
                        onToggleLink = { id -> onUpdateGraph(TopologyEngine.toggleLinkStatus(graph, id)) },
                        onDeleteLink = { id -> onUpdateGraph(TopologyEngine.removeLink(graph, id)) },
                        onDeleteNode = { id -> onUpdateGraph(TopologyEngine.removeNode(graph, id)) },
                        onNodeSelected = { node -> onSelectNode(node.id) },
                        onArrange = { onUpdateGraph(TopologyEngine.arrange(graph)) }
                    )
                }

                // Editable Topology Metadata (Collapsible)
                item(key = "studio_metadata", contentType = "metadata") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.topology_studio_nazvanie_i_opisanie_shemy),
                        badgeText = graph.title.take(18),
                        initiallyExpanded = false,
                        testTag = "studio_metadata_collapsible"
                    ) {
                        OutlinedTextField(
                            value = graph.title,
                            onValueChange = { onUpdateGraph(graph.copy(title = it)) },
                            label = { Text(stringResource(R.string.topology_studio_nazvanie_topologii)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_title_input")
                        )
                        OutlinedTextField(
                            value = graph.description,
                            onValueChange = { onUpdateGraph(graph.copy(description = it)) },
                            label = { Text(stringResource(R.string.topology_studio_opisanie_zametka_k_sheme)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_desc_input")
                        )
                    }
                }

                // Dedicated Scrollable Device Configuration Inspector
                if (graph.nodes.isNotEmpty()) {
                    item(key = "studio_inspector", contentType = "inspector") {
                        TopologyNodeConfigInspector(
                            nodes = graph.nodes,
                            selectedNodeId = uiState.studioSelectedNodeId,
                            editable = true,
                            onSelectNode = onSelectNode,
                            onSaveConfig = onUpdateNodeConfig
                        )
                    }
                }

                // Add Node Palette (Collapsible)
                item(key = "studio_add_node", contentType = "palette") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.topology_studio_dobavit_setevoy_uzel),
                        badgeText = stringResource(R.string.topology_studio_uzlov, graph.nodes.size),
                        icon = Icons.Rounded.Hub,
                        initiallyExpanded = false,
                        testTag = "studio_add_node_collapsible"
                    ) {
                        ChipFlow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TopologyNodeType.entries.forEach { t ->
                                FilterChip(
                                    selected = selectedNodeType == t,
                                    onClick = { selectedNodeType = t },
                                    label = { Text("${t.shortBadge} • ${t.titleRu}") },
                                    modifier = Modifier.testTag("studio_node_type_${t.name}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newNodeLabel,
                                onValueChange = { newNodeLabel = it },
                                label = { Text(stringResource(R.string.topology_studio_imya_uzla_napr_spine)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val updated = TopologyEngine.addNode(
                                        graph = graph,
                                        label = newNodeLabel,
                                        type = selectedNodeType
                                    )
                                    onUpdateGraph(updated)
                                    newNodeLabel = ""
                                },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("studio_add_node_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.challenge_session_uzel))
                            }
                        }
                    }
                }

                // Shortest Path & N+1 Analyzer (Collapsible)
                if (graph.nodes.size >= 2) {
                    item(key = "studio_path_analyzer", contentType = "analyzer") {
                        BlueprintCollapsibleCard(
                            title = stringResource(R.string.topology_studio_trassirovka_i_proverka_n),
                            badgeText = if (computedPath.isNotEmpty()) stringResource(R.string.topology_studio_hopov, computedPath.size) else stringResource(R.string.topology_studio_net_puti),
                            icon = Icons.Rounded.Route,
                            accent = MaterialTheme.colorScheme.secondary,
                            initiallyExpanded = false,
                            testTag = "studio_path_collapsible"
                        ) {
                            Text(stringResource(R.string.topology_studio_istochnik_a), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ChipFlow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                graph.nodes.forEach { n ->
                                    FilterChip(
                                        selected = pathSrcId == n.id,
                                        onClick = { pathSrcId = n.id },
                                        label = { Text(n.label) }
                                    )
                                }
                            }
                            Text(stringResource(R.string.topology_studio_naznachenie_b), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ChipFlow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                graph.nodes.forEach { n ->
                                    FilterChip(
                                        selected = pathDstId == n.id,
                                        onClick = { pathDstId = n.id },
                                        label = { Text(n.label) }
                                    )
                                }
                            }
                            val labelById = remember(graph.nodes) {
                                graph.nodes.associate { it.id to it.label }
                            }
                            Text(
                                text = if (computedPath.isNotEmpty()) {
                                    stringResource(R.string.topo_shortest_path, computedPath.joinToString(" → ") { labelById[it] ?: it })
                                } else {
                                    stringResource(R.string.topology_studio_marshrut_ne_nayden_proverte)
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (computedPath.isNotEmpty()) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = stringResource(R.string.topo_redundancy_line, stringResource(if (hasRedundancy) R.string.topo_redundancy_yes else R.string.topo_redundancy_no), stringResource(if (hasCycle) R.string.topo_cycles_yes else R.string.topo_cycles_no)),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasRedundancy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                // Topology Challenge Builder (AI + Custom Specification, Collapsible)
                item(key = "studio_task_builder", contentType = "task_builder") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.topology_studio_zadachi_na_postroenie_topologii),
                        subtitle = stringResource(R.string.topology_studio_ii_po_tz_ili),
                        badgeText = stringResource(R.string.topology_studio_tz_ai),
                        icon = Icons.Rounded.TaskAlt,
                        initiallyExpanded = false,
                        testTag = "studio_task_builder_card"
                    ) {

                            Button(
                                onClick = {
                                    if (!uiState.isGeneratingTopologyMission) onClearTopologyMissionError()
                                    showAiTopologyMissionDialog = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_open_ai_mission_dialog"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                )
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.topology_studio_sgenerirovat_zadachu_po_tz), fontWeight = FontWeight.Bold)
                            }

                            OutlinedTextField(
                                value = taskTitle,
                                onValueChange = { taskTitle = it },
                                label = { Text(stringResource(R.string.topology_studio_nazvanie_zadachi_iz_tekuschego)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = taskScenario,
                                onValueChange = { taskScenario = it },
                                label = { Text(stringResource(R.string.topology_studio_tekst_tz_dlya_igroka)) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )

                            ChipFlow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = taskAllowAddNodes,
                                    onClick = { taskAllowAddNodes = !taskAllowAddNodes },
                                    label = { Text(stringResource(R.string.topology_studio_dobavlenie_uzlov)) }
                                )
                                FilterChip(
                                    selected = taskForbidCycles,
                                    onClick = { taskForbidCycles = !taskForbidCycles },
                                    label = { Text(stringResource(R.string.topology_studio_bez_petel_l2)) }
                                )
                                FilterChip(
                                    selected = taskRequireRedundancy,
                                    onClick = { taskRequireRedundancy = !taskRequireRedundancy },
                                    label = { Text(stringResource(R.string.topology_studio_rezerv_n_1)) }
                                )
                                FilterChip(
                                    selected = taskRequireFirewallTransit,
                                    onClick = { taskRequireFirewallTransit = !taskRequireFirewallTransit },
                                    label = { Text(stringResource(R.string.topology_studio_tranzit_cherez_fw)) }
                                )
                                FilterChip(
                                    selected = taskRequireAllConnected,
                                    onClick = { taskRequireAllConnected = !taskRequireAllConnected },
                                    label = { Text(stringResource(R.string.topology_studio_vse_uzly_v_konture)) }
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(stringResource(R.string.quiz_question_editor_slozhnost), style = MaterialTheme.typography.labelSmall)
                                (1..3).forEach { lvl ->
                                    FilterChip(
                                        selected = taskDifficulty == lvl,
                                        onClick = { taskDifficulty = lvl },
                                        label = { Text("L$lvl") }
                                    )
                                }
                            }

                            fun buildStudioObjective(): TopologyObjective {
                                val src = pathSrcId ?: graph.nodes.firstOrNull()?.id
                                val dst = pathDstId?.takeIf { it != src } ?: graph.nodes.lastOrNull()?.id
                                return TopologyObjective(
                                    sourceNodeId = src,
                                    targetNodeId = dst,
                                    forbidCycles = taskForbidCycles,
                                    minLinkDisjointPaths = if (taskRequireRedundancy) 2 else 1,
                                    requiredIntermediateNodeId = if (taskRequireFirewallTransit) "TYPE:FIREWALL" else null,
                                    minNodeCountByType = if (taskRequireFirewallTransit) mapOf(TopologyNodeType.FIREWALL to 1) else emptyMap(),
                                    requireAllNodesConnected = taskRequireAllConnected,
                                    allowAddNode = taskAllowAddNodes,
                                    allowDeleteNode = taskAllowAddNodes,
                                    allowAddLink = true,
                                    allowToggleLink = true,
                                    allowDeleteLink = true,
                                    allowEditNodeConfig = true
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onCreateTaskFromStudio(
                                            taskTitle,
                                            taskScenario,
                                            buildStudioObjective(),
                                            taskDifficulty,
                                            false
                                        )
                                    },
                                    enabled = graph.nodes.size >= 2,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.topology_studio_v_bank_zadach))
                                }
                                Button(
                                    onClick = {
                                        onCreateTaskFromStudio(
                                            taskTitle,
                                            taskScenario,
                                            buildStudioObjective(),
                                            taskDifficulty,
                                            true
                                        )
                                    },
                                    enabled = graph.nodes.size >= 2,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_create_task_button")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.topology_studio_reshit))
                                }
                            }
                    }
                }

                // AI & External Model Topology Drawing (Collapsible)
                item(key = "studio_design_review", contentType = "review") {
                    DesignReviewSection(
                        state = designReview,
                        onRun = onRunDesignReview,
                        onClear = onClearDesignReview
                    )
                }

                item(key = "studio_ai_draw", contentType = "ai_draw") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.topology_studio_risovanie_topologii_i_konfigov),
                        badgeText = "JSON / AI",
                        icon = Icons.Rounded.AutoAwesome,
                        initiallyExpanded = false,
                        testTag = "studio_ai_draw_collapsible"
                    ) {
                        OutlinedTextField(
                            value = aiPromptText,
                            onValueChange = { aiPromptText = it },
                            label = { Text(stringResource(R.string.topology_studio_opisanie_arhitektury_dlya_neyroseti)) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onGenerateWithAi(aiPromptText) },
                                enabled = !uiState.isGeneratingStudioTopology && aiPromptText.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_ai_draw_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                if (uiState.isGeneratingStudioTopology) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(stringResource(R.string.topology_studio_narisovat_ai))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val prompt = com.warfarellen.netops.arena.data.ai.AiPrompt.TOPOLOGY_DRAW.text("request" to aiPromptText)
                                    copyToClipboard(context, "Topology AI Prompt", prompt)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.topology_studio_prompt_llm))
                            }
                        }

                        OutlinedTextField(
                            value = rawJsonInput,
                            onValueChange = { rawJsonInput = it },
                            label = { Text(stringResource(R.string.topology_studio_json_topologii_ot_vneshney)) },
                            placeholder = { Text("{\"title\": \"...\", \"nodes\": [...], \"links\": [...]}") },
                            minLines = 3,
                            maxLines = 6,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_json_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onImportJson(rawJsonInput) },
                                enabled = rawJsonInput.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_import_json_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.curriculum_manager_import_json))
                            }
                            OutlinedButton(
                                onClick = {
                                    val json = TopologyEngine.exportJson(graph)
                                    rawJsonInput = json
                                    copyToClipboard(context, "Topology Graph JSON", json)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_export_json_button")
                            ) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.topology_studio_eksport_json))
                            }
                        }
                    }
                }

                // Saved Topologies (Collapsible)
                if (uiState.savedTopologies.isNotEmpty()) {
                    item(key = "studio_saved", contentType = "saved") {
                        BlueprintCollapsibleCard(
                            title = stringResource(R.string.topology_studio_sohranennye_topologii),
                            badgeText = stringResource(R.string.topology_node_config_inspector_sht, uiState.savedTopologies.size),
                            icon = Icons.Rounded.BookmarkAdd,
                            initiallyExpanded = false,
                            testTag = "studio_saved_collapsible"
                        ) {
                            uiState.savedTopologies.forEach { saved ->
                                Surface(
                                    onClick = { onLoadSavedTopology(saved) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(saved.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            if (saved.description.isNotBlank()) {
                                                Text(
                                                    text = saved.description,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                            Text(
                                                text = saved.sourceLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(onClick = { onDeleteSavedTopology(saved.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.topology_studio_udalit_topologiyu),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "studio_spacer", contentType = "spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showAiTopologyMissionDialog) {
        TopologyMissionLauncherDialog(
            uiState = uiState,
            onDismiss = { if (uiState.isGeneratingTopologyMission) onHideWork(com.warfarellen.netops.arena.work.AiTask.TOPOLOGY); showAiTopologyMissionDialog = false },
            onSelectDifficulty = onSelectDifficulty,
            onStartAiMission = { spec, diff, fromScratch ->
                onStartAiTopologyChallenge(spec, diff, fromScratch)
            },
            onOpenApiSettings = {
                showAiTopologyMissionDialog = false
                onOpenApiSettings()
            }
        )
    }
}

@Composable
private fun BoxHeaderWrapper(
    onExit: () -> Unit,
    onSave: () -> Unit
) {
    BlueprintScreenHeader(
        eyebrow = stringResource(R.string.topology_studio_konstruktor_ii),
        title = stringResource(R.string.lab_studiya_topologiy),
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        leadingAction = {
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("topology_studio_back")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.net_ops_kit_nazad))
            }
        },
        trailingActions = {
            com.warfarellen.netops.arena.ui.components.AskAiButton()
            com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.TOPOLOGY, com.warfarellen.netops.arena.data.ai.AiActivity.DESIGN_REVIEW)
            IconButton(
                onClick = onSave,
                modifier = Modifier.testTag("studio_save_topology")
            ) {
                Icon(
                    Icons.Rounded.BookmarkAdd,
                    contentDescription = stringResource(R.string.topology_studio_sohranit_topologiyu),
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cb?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, AppText.get(R.string.topology_studio_skopirovano_v_bufer_obmena), Toast.LENGTH_SHORT).show()
}


/** Architect-level AI review of the current studio schema against free-form requirements. */
@Composable
private fun DesignReviewSection(
    state: com.warfarellen.netops.arena.ui.coach.DesignReviewUiState,
    onRun: (String) -> Unit,
    onClear: () -> Unit
) {
    var requirements by remember { mutableStateOf("") }
    com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard(
        title = stringResource(R.string.topology_studio_ii_revyu_arhitektury),
        subtitle = stringResource(R.string.topology_studio_ocenka_po_rubrike_otkazoustoychivost),
        icon = Icons.Rounded.AutoAwesome,
        accent = MaterialTheme.colorScheme.tertiary,
        initiallyExpanded = state.review != null,
        testTag = "studio_design_review"
    ) {
        OutlinedTextField(
            value = requirements,
            onValueChange = { requirements = it },
            label = { Text(stringResource(R.string.topology_studio_trebovaniya_neobyazatelno)) },
            placeholder = { Text(stringResource(R.string.topology_studio_napr_dva_cod_rpo)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onRun(requirements) },
            enabled = !state.isRunning,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_run_review")
        ) {
            if (state.isRunning) {
                androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.topology_studio_recenzent_chitaet_shemu))
            } else Text(stringResource(R.string.topology_studio_poluchit_revyu))
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        state.review?.let { r ->
            Text(stringResource(R.string.topology_studio_ocenka_100, r.score), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.tertiary)
            Text(r.verdict, style = MaterialTheme.typography.bodyMedium)
            r.criteria.forEach { c ->
                Text("${c.name}: ${c.score}/5 — ${c.comment}", style = MaterialTheme.typography.bodySmall)
            }
            if (r.risks.isNotEmpty()) {
                Text(stringResource(R.string.topology_studio_riski), style = MaterialTheme.typography.titleSmall)
                r.risks.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            if (r.improvements.isNotEmpty()) {
                Text(stringResource(R.string.topology_studio_chto_uluchshit), style = MaterialTheme.typography.titleSmall)
                r.improvements.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
            state.resultId?.let { com.warfarellen.netops.arena.ui.components.RateResult(it) }
            TextButton(onClick = onClear) { Text(stringResource(R.string.topology_studio_skryt_revyu)) }
        }
    }
}

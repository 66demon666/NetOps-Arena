package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.AutoAwesome
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.content.ProtocolHeaderBank
import com.warfarellen.netops.arena.engine.anatomy.ModularPacketDissectEngine
import com.warfarellen.netops.arena.engine.anatomy.PacketDissectEngineContract
import com.warfarellen.netops.arena.engine.anatomy.ProtocolLabCodec
import com.warfarellen.netops.arena.engine.visualization.VisualizationCanvasFrame
import com.warfarellen.netops.arena.engine.visualization.VisualizationKind
import com.warfarellen.netops.arena.model.HeaderField
import com.warfarellen.netops.arena.model.HeaderRow
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.PacketChallengeKind
import com.warfarellen.netops.arena.model.PacketDissectChallenge
import com.warfarellen.netops.arena.model.ProtocolBlueprint
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard
import com.warfarellen.netops.arena.ui.components.BlueprintTag
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.CyanPrimary
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@Composable
fun PacketLabScreen(
    initialProtocolId: String?,
    packetEngine: PacketDissectEngineContract = remember { ModularPacketDissectEngine() },
    protocols: List<ProtocolBlueprint> = ProtocolHeaderBank.protocols,
    hiddenBuiltInProtocolIds: Set<String> = emptySet(),
    onSaveProtocol: (ProtocolBlueprint) -> Unit = {},
    onDeleteOrHideProtocol: (String) -> Unit = {},
    onRestoreBuiltInProtocol: (String) -> Unit = {},
    onRestoreAllProtocols: () -> Unit = {},
    onCompleteLabRound: (protocolName: String, correctCount: Int, totalCount: Int, xpEarned: Int) -> Unit,
    onExit: () -> Unit,
    onGenerateWithAi: (instruction: String, existing: ProtocolBlueprint?) -> Unit = { _, _ -> },
    onShowHistory: (ProtocolBlueprint) -> Unit = {}
) {
    var aiDialogFor by remember { mutableStateOf<ProtocolBlueprint?>(null) }
    var aiDialogNew by remember { mutableStateOf(false) }
    BackHandler { onExit() }

    val allProtocols = protocols
    var selectedProtocolId by remember(initialProtocolId, allProtocols) {
        mutableStateOf(
            initialProtocolId?.takeIf { id -> allProtocols.any { it.id == id } }
                ?: allProtocols.firstOrNull()?.id.orEmpty()
        )
    }
    val protocol = remember(selectedProtocolId, allProtocols) {
        allProtocols.firstOrNull { it.id == selectedProtocolId } ?: allProtocols.firstOrNull()
    }

    var showProtocolEditor by remember { mutableStateOf(false) }
    var editingProtocol by remember { mutableStateOf<ProtocolBlueprint?>(null) }

    var isGameMode by remember { mutableStateOf(false) }
    var inspectedFieldId by remember(protocol?.id) {
        mutableStateOf(protocol?.rows?.firstOrNull()?.fields?.firstOrNull()?.id)
    }

    // Challenge state
    var challengeIndex by remember(protocol?.id) { mutableIntStateOf(0) }
    var selectedTapFieldId by remember(protocol?.id, challengeIndex) { mutableStateOf<String?>(null) }
    var hexAnswerText by remember(protocol?.id, challengeIndex) { mutableStateOf("") }
    var bitMaskState by remember(protocol?.id, challengeIndex) { mutableIntStateOf(0) }
    var isRevealed by remember(protocol?.id, challengeIndex) { mutableStateOf(false) }
    var lastCorrect by remember(protocol?.id, challengeIndex) { mutableStateOf(false) }
    var roundCorrectCount by remember(protocol?.id) { mutableIntStateOf(0) }
    var roundFinished by remember(protocol?.id) { mutableStateOf(false) }

    val activeChallenge = protocol?.challenges?.getOrNull(challengeIndex)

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
            // Top bar: title + add; secondary protocol actions live in the overflow menu.
            var menuOpen by remember { mutableStateOf(false) }
            ScreenTopBar(
                title = "Wire Lab",
                subtitle = if (protocol != null) "${protocol.layerBadge} • ${protocol.rfcRef}" else stringResource(R.string.packet_lab_net_aktivnyh_protokolov),
                onBack = onExit,
                backTag = "packet_lab_back",
                applyStatusBarInsets = false
            ) {
                IconButton(
                    onClick = {
                        editingProtocol = null
                        showProtocolEditor = true
                    },
                    modifier = Modifier.testTag("packet_add_protocol_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.packet_lab_dobavit_protokol))
                }
                if (protocol != null) {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("packet_more_menu")) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.packet_lab_deystviya_s_protokolom))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.packet_lab_uluchshit_s_ii)) },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                onClick = { menuOpen = false; aiDialogFor = protocol },
                                modifier = Modifier.testTag("packet_ai_improve")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.packet_lab_novyy_protokol_s_ii)) },
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                onClick = { menuOpen = false; aiDialogNew = true },
                                modifier = Modifier.testTag("packet_ai_new")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.device_anatomy_istoriya_i_otkat)) },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = { menuOpen = false; onShowHistory(protocol) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.manual_redaktirovat)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    editingProtocol = protocol
                                    showProtocolEditor = true
                                },
                                modifier = Modifier.testTag("packet_edit_protocol_btn")
                            )
                            if (protocol.isOverridden) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.device_anatomy_sbrosit_pravki)) },
                                    leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onRestoreBuiltInProtocol(protocol.id)
                                    },
                                    modifier = Modifier.testTag("packet_reset_override_btn")
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (protocol.isCustom) stringResource(R.string.packet_lab_udalit_protokol) else stringResource(R.string.packet_lab_skryt_protokol),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (protocol.isCustom) Icons.Rounded.DeleteOutline else Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onDeleteOrHideProtocol(protocol.id)
                                    isGameMode = false
                                },
                                modifier = Modifier.testTag("packet_delete_protocol_btn")
                            )
                        }
                    }
                }
            }

            if (hiddenBuiltInProtocolIds.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.packet_lab_skryto_etalonnyh_protokolov, hiddenBuiltInProtocolIds.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRestoreAllProtocols,
                            modifier = Modifier.testTag("packet_restore_protocols_btn")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.curriculum_manager_vernut))
                        }
                    }
                }
            }

            if (protocol == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.packet_lab_protokoly_wire_lab_skryty),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        editingProtocol = null
                                        showProtocolEditor = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.packet_lab_dobavit))
                                }
                                if (hiddenBuiltInProtocolIds.isNotEmpty()) {
                                    OutlinedButton(onClick = onRestoreAllProtocols) {
                                        Text(stringResource(R.string.device_anatomy_vernut_vse))
                                    }
                                }
                            }
                        }
                    }
                }
                return@Column
            }

            // Protocol Picker Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                allProtocols.forEach { item ->
                    FilterChip(
                        selected = item.id == protocol.id,
                        onClick = {
                            selectedProtocolId = item.id
                            roundFinished = false
                        },
                        label = { Text(item.name.substringBefore(" (")) },
                        modifier = Modifier.testTag("proto_chip_${item.id}")
                    )
                }
                if (protocol.isCustom || protocol.isOverridden) {
                    BlueprintTag(text = protocol.sourceLabel, accent = AmberTertiary)
                }
            }

            Spacer(Modifier.height(8.dp))

            // Mode Switch: Inspector vs Challenge
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                SegmentedButton(
                    selected = !isGameMode,
                    onClick = { isGameMode = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("packet_mode_inspector")
                ) {
                    Text(stringResource(R.string.packet_lab_inspektor_rfc_amp_hex))
                }
                SegmentedButton(
                    selected = isGameMode,
                    onClick = {
                        isGameMode = true
                        roundFinished = false
                    },
                    enabled = protocol.challenges.isNotEmpty(),
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("packet_mode_game")
                ) {
                    Text(stringResource(R.string.packet_lab_razbor, protocol.challenges.size))
                }
            }

            Spacer(Modifier.height(8.dp))

            if (isGameMode && roundFinished) {
                val total = protocol.challenges.size.coerceAtLeast(1)
                val xp = packetEngine.calculateRoundXp(roundCorrectCount)
                val summaryAccent = if (roundCorrectCount > 0) EmeraldSecondary else CrimsonError
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = summaryAccent.copy(alpha = 0.16f),
                        border = BorderStroke(2.dp, summaryAccent),
                        modifier = Modifier.size(88.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (roundCorrectCount > 0) Icons.Rounded.EmojiEvents else Icons.Rounded.WarningAmber,
                                contentDescription = stringResource(R.string.packet_lab_razbor_zavershen),
                                tint = summaryAccent,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (roundCorrectCount > 0) stringResource(R.string.packet_lab_protokol_razobran) else stringResource(R.string.challenge_session_zadacha_ne_reshena),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (roundCorrectCount > 0) {
                            stringResource(R.string.packet_lab_iz_tochno_xp, protocol.name, roundCorrectCount, total, xp)
                        } else {
                            stringResource(R.string.packet_lab_0_iz_0_xp, protocol.name, total)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (roundCorrectCount > 0) CyanPrimary else CrimsonError,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = {
                            challengeIndex = 0
                            roundCorrectCount = 0
                            roundFinished = false
                            isRevealed = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.packet_lab_proyti_razbor_snova))
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { isGameMode = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.packet_lab_vernutsya_v_inspektor_rfc))
                    }
                }
                return@Column
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!isGameMode) {
                    // ==================== EXPLORE MODE ====================
                    item(key = "explore_summary", contentType = "summary") {
                        Text(
                            text = protocol.summaryRu,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val selectedField = inspectedFieldId?.let { protocol.findField(it) }
                    item(key = "explore_hexdump", contentType = "hexdump") {
                        BlueprintCollapsibleCard(
                            title = "${protocol.name} • Live Frame Hex",
                            subtitle = if (selectedField != null) stringResource(R.string.packet_lab_vydeleno_pole, selectedField.shortLabel) else stringResource(R.string.packet_lab_damp_baytov_kadra),
                            badgeText = "${protocol.sampleBytes.size} B",
                            icon = Icons.Rounded.Memory,
                            accent = CyanPrimary,
                            initiallyExpanded = false,
                            testTag = "packet_hex_collapsible"
                        ) {
                            HexDumpInspectorBox(
                                bytes = protocol.sampleBytes,
                                highlightRange = selectedField?.byteIndices ?: IntRange.EMPTY,
                                headerTitle = "${protocol.name} • Live Frame Hex"
                            )
                        }
                    }

                    item(key = "explore_bitgrid", contentType = "bitgrid") {
                        RfcBitGrid(
                            protocol = protocol,
                            selectedFieldId = inspectedFieldId,
                            correctFieldId = null,
                            isRevealed = false,
                            onFieldClick = { field -> inspectedFieldId = field.id }
                        )
                    }

                    if (selectedField != null) {
                        item(key = "explore_deepdive", contentType = "deepdive") {
                            BlueprintCollapsibleCard(
                                title = selectedField.name,
                                subtitle = "Wireshark: ${selectedField.wiresharkFilter}",
                                badgeText = selectedField.bitOffsetLabel,
                                icon = Icons.Rounded.Code,
                                accent = MaterialTheme.colorScheme.primary,
                                initiallyExpanded = true,
                                testTag = "packet_deepdive_collapsible"
                            ) {
                                FieldDeepDiveContent(field = selectedField)
                            }
                        }
                    }
                } else if (activeChallenge != null) {
                    // ==================== GAME DISSECTION MODE ====================
                    item(key = "game_progress", contentType = "progress") {
                        val total = protocol.challenges.size.coerceAtLeast(1)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.packet_lab_zadacha_iz, challengeIndex + 1, total),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when (activeChallenge.kind) {
                                    PacketChallengeKind.TAP_FIELD -> stringResource(R.string.packet_lab_tap_po_setke_rfc)
                                    PacketChallengeKind.DECODE_HEX -> stringResource(R.string.packet_lab_dekodirovanie_hex)
                                    PacketChallengeKind.FLIP_BITS -> stringResource(R.string.packet_lab_registr_bitov_0_1)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberTertiary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (challengeIndex + 1).toFloat() / total },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round
                        )
                    }

                    item(key = "game_prompt", contentType = "prompt") {
                        Text(
                            text = activeChallenge.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = activeChallenge.promptRu,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f)
                        )
                    }

                    if (activeChallenge.highlightBytes != IntRange.EMPTY ||
                        activeChallenge.kind == PacketChallengeKind.DECODE_HEX
                    ) {
                        item(key = "game_hexdump", contentType = "hexdump") {
                            BlueprintCollapsibleCard(
                                title = stringResource(R.string.packet_lab_zahvachennyy_fragment_tcpdump_xx),
                                badgeText = "${protocol.sampleBytes.size} B",
                                icon = Icons.Rounded.Memory,
                                accent = CyanPrimary,
                                initiallyExpanded = true,
                                testTag = "packet_game_hex_collapsible"
                            ) {
                                HexDumpInspectorBox(
                                    bytes = protocol.sampleBytes,
                                    highlightRange = activeChallenge.highlightBytes,
                                    headerTitle = stringResource(R.string.packet_lab_zahvachennyy_fragment_tcpdump_xx)
                                )
                            }
                        }
                    }

                    when (activeChallenge.kind) {
                        PacketChallengeKind.TAP_FIELD -> {
                            item(key = "game_tap_grid", contentType = "bitgrid") {
                                RfcBitGrid(
                                    protocol = protocol,
                                    selectedFieldId = selectedTapFieldId,
                                    correctFieldId = if (isRevealed) activeChallenge.targetFieldId else null,
                                    isRevealed = isRevealed,
                                    onFieldClick = { field ->
                                        if (!isRevealed) {
                                            selectedTapFieldId = field.id
                                        }
                                    }
                                )
                            }
                            if (!isRevealed) {
                                item(key = "game_tap_actions", contentType = "actions") {
                                    val chosenName = selectedTapFieldId
                                        ?.let { protocol.findField(it)?.name }
                                        ?: stringResource(R.string.packet_lab_nazhmite_na_nuzhnyy_blok)
                                    Text(
                                        text = stringResource(R.string.packet_lab_vybrano, chosenName),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            val ok = packetEngine.evaluateTapField(activeChallenge, selectedTapFieldId)
                                            lastCorrect = ok
                                            if (ok) roundCorrectCount++
                                            isRevealed = true
                                        },
                                        enabled = selectedTapFieldId != null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("packet_submit_tap"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Text(stringResource(R.string.packet_lab_proverit_pole), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        PacketChallengeKind.DECODE_HEX -> {
                            item(key = "game_decode_hex", contentType = "hex_input") {
                                OutlinedTextField(
                                    value = hexAnswerText,
                                    onValueChange = { if (!isRevealed) hexAnswerText = it },
                                    enabled = !isRevealed,
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.packet_lab_dekodirovannoe_znachenie)) },
                                    placeholder = {
                                        Text(
                                            text = com.warfarellen.netops.arena.ui.HintSanitizer.safe(activeChallenge.inputHint, activeChallenge.expectedAnswers),
                                            fontFamily = JetBrainsMonoFontFamily
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        if (!isRevealed && hexAnswerText.isNotBlank()) {
                                            val ok = packetEngine.evaluateDecodeHex(activeChallenge, hexAnswerText)
                                            lastCorrect = ok
                                            if (ok) roundCorrectCount++
                                            isRevealed = true
                                        }
                                    }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("packet_hex_input")
                                )
                                if (!isRevealed) {
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            val ok = packetEngine.evaluateDecodeHex(activeChallenge, hexAnswerText)
                                            lastCorrect = ok
                                            if (ok) roundCorrectCount++
                                            isRevealed = true
                                        },
                                        enabled = hexAnswerText.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("packet_submit_hex"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Text(stringResource(R.string.packet_lab_proverit_znachenie), fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Spacer(Modifier.height(10.dp))
                                    val expected = activeChallenge.expectedAnswers.firstOrNull().orEmpty()
                                    Text(
                                        text = if (lastCorrect) stringResource(R.string.challenge_session_verno, expected) else stringResource(R.string.challenge_session_ozhidalos, expected),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = if (lastCorrect) EmeraldSecondary else CrimsonError
                                    )
                                }
                            }
                        }

                        PacketChallengeKind.FLIP_BITS -> {
                            item(key = "game_flip_bits", contentType = "switchboard") {
                                BitSwitchboard(
                                    title = activeChallenge.registerTitle,
                                    bitLabels = activeChallenge.bitLabels,
                                    currentMask = bitMaskState,
                                    targetMask = if (isRevealed) activeChallenge.targetBitMask else null,
                                    enabled = !isRevealed,
                                    onToggleBit = { bitPos ->
                                        bitMaskState = packetEngine.toggleBitMask(bitMaskState, bitPos)
                                    }
                                )
                                if (!isRevealed) {
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            val ok = packetEngine.evaluateFlipBits(activeChallenge, bitMaskState)
                                            lastCorrect = ok
                                            if (ok) roundCorrectCount++
                                            isRevealed = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("packet_submit_bits"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Text(stringResource(R.string.packet_lab_proverit_registr, packetEngine.formatBitMaskHex(bitMaskState)), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Post-Mortem for Packet Challenge
                    item(key = "game_post_mortem", contentType = "post_mortem") {
                        AnimatedVisibility(
                            visible = isRevealed,
                            enter = fadeIn() + expandVertically()
                        ) {
                            val accent = if (lastCorrect) EmeraldSecondary else AmberTertiary
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = accent.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (lastCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Lightbulb,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (lastCorrect) stringResource(R.string.packet_lab_tochno_po_rfc) else stringResource(R.string.packet_lab_razbor_struktury_paketa),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accent
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = activeChallenge.postMortemRu,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(12.dp)) }
            }

            if (isGameMode && isRevealed && !roundFinished) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    val isLast = challengeIndex == protocol.challenges.lastIndex
                    Button(
                        onClick = {
                            if (!isLast) {
                                challengeIndex++
                            } else {
                                val total = protocol.challenges.size.coerceAtLeast(1)
                                val xp = packetEngine.calculateRoundXp(roundCorrectCount)
                                roundFinished = true
                                onCompleteLabRound(protocol.name, roundCorrectCount, total, xp)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .height(48.dp)
                            .testTag("packet_next_challenge"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (isLast) stringResource(R.string.packet_lab_zavershit_i_zabrat_xp) else stringResource(R.string.packet_lab_sleduyuschee_zadanie),
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                    }
                }
            }
        }
    }

    if (aiDialogFor != null || aiDialogNew) {
        val target = aiDialogFor
        com.warfarellen.netops.arena.ui.components.AiInstructionDialog(
            title = if (target != null) stringResource(R.string.device_anatomy_uluchshit_s_ii, target.name) else stringResource(R.string.packet_lab_novyy_protokol_s_ii),
            placeholder = if (target != null) stringResource(R.string.packet_lab_napr_dobav_zadaniya_na)
            else stringResource(R.string.packet_lab_napr_zagolovok_vxlan_s),
            onDismiss = { aiDialogFor = null; aiDialogNew = false },
            onSubmit = { text ->
                onGenerateWithAi(text, target)
                aiDialogFor = null
                aiDialogNew = false
            }
        )
    }

    if (showProtocolEditor) {
        ProtocolEditorDialog(
            existing = editingProtocol,
            onSave = { saved ->
                onSaveProtocol(saved)
                selectedProtocolId = saved.id
                showProtocolEditor = false
            },
            onRestoreBuiltIn = { id ->
                onRestoreBuiltInProtocol(id)
                showProtocolEditor = false
            },
            onDismiss = { showProtocolEditor = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HexDumpInspectorBox(
    bytes: List<String>,
    highlightRange: IntRange,
    headerTitle: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF070B12),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                bytes.forEachIndexed { idx, byteHex ->
                    val isHighlighted = idx in highlightRange
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isHighlighted) CyanPrimary.copy(alpha = 0.25f) else Color(0xFF101827),
                        border = BorderStroke(
                            1.dp,
                            if (isHighlighted) CyanPrimary else Color(0xFF1E293B)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = byteHex.lowercase(),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                                color = if (isHighlighted) CyanPrimary else Color(0xFFCBD5E1)
                            )
                            Text(
                                text = idx.toString().padStart(2, '0'),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RfcBitGrid(
    protocol: ProtocolBlueprint,
    selectedFieldId: String?,
    correctFieldId: String?,
    isRevealed: Boolean,
    onFieldClick: (HeaderField) -> Unit
) {
    val estimatedHeight = (protocol.rows.size.coerceAtLeast(1) * 78 + 36).dp
    VisualizationCanvasFrame(
        title = stringResource(R.string.packet_lab_rfc_bitovaya_struktura_zagolovka),
        subtitle = "${protocol.layerBadge} • 0 .. 15 .. 31 bits",
        kind = VisualizationKind.PACKET_RFC_GRID,
        inlineHeight = estimatedHeight,
        virtualMinWidth = 360.dp,
        virtualMinHeight = estimatedHeight,
        allowZoomControls = true,
        darkCanvasBackdrop = false,
        defaultFullscreenLandscape = false,
        testTagPrefix = "packet_grid"
    ) { _, _, _, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            protocol.rows.forEach { row ->
                Text(
                    text = row.wordLabel,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    row.fields.forEach { field ->
                        val baseAccent = when (field.accentTag) {
                            "emerald" -> EmeraldSecondary
                            "amber" -> AmberTertiary
                            "rose" -> CrimsonError
                            "indigo" -> MaterialTheme.colorScheme.tertiary
                            else -> CyanPrimary
                        }
                        val isSelected = field.id == selectedFieldId
                        val isCorrect = isRevealed && field.id == correctFieldId
                        val highlightColor = when {
                            isCorrect -> EmeraldSecondary
                            isRevealed && isSelected && !isCorrect -> CrimsonError
                            isSelected -> baseAccent
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Surface(
                            onClick = { onFieldClick(field) },
                            modifier = Modifier
                                .weight(field.bitWidthWeight.coerceAtLeast(3f))
                                .heightIn(min = 50.dp)
                                .testTag("bitfield_${field.id}"),
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected || isCorrect) highlightColor.copy(alpha = 0.20f)
                            else baseAccent.copy(alpha = 0.06f),
                            border = BorderStroke(
                                width = if (isSelected || isCorrect) 2.dp else 1.dp,
                                color = if (isSelected || isCorrect) highlightColor else baseAccent.copy(alpha = 0.35f)
                            )
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = field.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldDeepDiveContent(field: HeaderField) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF0A1220)
        ) {
            Text(
                text = stringResource(R.string.packet_lab_v_tekuschem_kadre, field.sampleDecodedValue),
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = EmeraldSecondary,
                modifier = Modifier.padding(12.dp)
            )
        }

        Text(
            text = field.descriptionRu,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = AmberTertiary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.packet_lab_prodakshn_lovushka, field.failurePitfallRu),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.BugReport,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Wireshark: ${field.wiresharkFilter}",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun BitSwitchboard(
    title: String,
    bitLabels: List<String>,
    currentMask: Int,
    targetMask: Int?,
    enabled: Boolean,
    onToggleBit: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0A1220)
                ) {
                    Text(
                        text = "0x%02X  (%s)".format(
                            currentMask,
                            currentMask.toString(2).padStart(8, '0')
                        ),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // bitLabels[0] is MSB (bit 7), bitLabels[7] is LSB (bit 0)
                bitLabels.forEachIndexed { idx, label ->
                    val bitPos = 7 - idx
                    val isSet = ((currentMask ushr bitPos) and 1) == 1
                    val shouldBeSet = targetMask?.let { ((it ushr bitPos) and 1) == 1 }
                    val accent = when {
                        shouldBeSet != null && isSet == shouldBeSet && isSet -> EmeraldSecondary
                        shouldBeSet != null && isSet != shouldBeSet -> CrimsonError
                        isSet -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }

                    Surface(
                        onClick = { if (enabled) onToggleBit(bitPos) },
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .height(68.dp)
                            .testTag("bit_switch_$bitPos"),
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSet) accent.copy(alpha = 0.20f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(if (isSet || shouldBeSet != null) 1.5.dp else 1.dp, accent)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            Text(
                                text = if (isSet) "1" else "0",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSet) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (targetMask != null) {
                Text(
                    text = stringResource(R.string.packet_lab_etalon_0x_02x_s).format(
                        targetMask,
                        targetMask.toString(2).padStart(8, '0')
                    ),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (currentMask == targetMask) EmeraldSecondary else AmberTertiary
                )
            }
        }
    }
}

@Composable
private fun ProtocolEditorDialog(
    existing: ProtocolBlueprint?,
    onSave: (ProtocolBlueprint) -> Unit,
    onRestoreBuiltIn: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val template = remember(existing) {
        existing ?: ProtocolBlueprint(
            id = "proto_custom_${java.util.UUID.randomUUID().toString().take(8)}",
            name = "UDP Header (Custom)",
            layerBadge = "L4 • Transport",
            rfcRef = "RFC 768",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            summaryRu = AppText.get(R.string.packet_lab_legkiy_transportnyy_zagolovok_bez),
            sampleBytes = listOf("04", "D2", "01", "BB", "00", "20", "A1", "B2"),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Word 1 (Bytes 0–3)",
                    fields = listOf(
                        HeaderField(
                            id = "src_port",
                            name = "Source Port",
                            shortLabel = "Src Port",
                            bitOffsetLabel = "0..15",
                            bitWidthWeight = 16f,
                            byteIndices = 0..1,
                            sampleDecodedValue = "1234",
                            descriptionRu = AppText.get(R.string.packet_lab_port_otpravitelya_na_kliente),
                            failurePitfallRu = AppText.get(R.string.packet_lab_pri_nat_port_mozhet),
                            wiresharkFilter = "udp.srcport",
                            accentTag = "cyan"
                        ),
                        HeaderField(
                            id = "dst_port",
                            name = "Destination Port",
                            shortLabel = "Dst Port",
                            bitOffsetLabel = "16..31",
                            bitWidthWeight = 16f,
                            byteIndices = 2..3,
                            sampleDecodedValue = "443 (QUIC)",
                            descriptionRu = AppText.get(R.string.packet_lab_celevoy_port_servisa_napr),
                            failurePitfallRu = AppText.get(R.string.packet_lab_mezhsetevye_ekrany_chasto_blokiruyut),
                            wiresharkFilter = "udp.dstport",
                            accentTag = "emerald"
                        )
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "udp_c_1",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.packet_lab_poisk_porta_naznacheniya),
                    promptRu = AppText.get(R.string.packet_lab_nazhmite_na_pole_opredelyayuschee),
                    targetFieldId = "dst_port",
                    postMortemRu = AppText.get(R.string.packet_lab_destination_port_zanimaet_bity)
                )
            ),
            isCustom = true,
            sourceLabel = "Custom"
        )
    }

    var name by remember(template.id) { mutableStateOf(template.name) }
    var layerBadge by remember(template.id) { mutableStateOf(template.layerBadge) }
    var rfcRef by remember(template.id) { mutableStateOf(template.rfcRef) }
    var summaryRu by remember(template.id) { mutableStateOf(template.summaryRu) }
    var jsonText by remember(template.id) { mutableStateOf(ProtocolLabCodec.toJson(template)) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existing == null) stringResource(R.string.packet_lab_novyy_protokol_wire_lab) else stringResource(R.string.packet_lab_redaktirovat, existing.name),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.packet_lab_nazvanie_protokola)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("packet_editor_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = layerBadge,
                        onValueChange = { layerBadge = it },
                        label = { Text(stringResource(R.string.packet_lab_uroven)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rfcRef,
                        onValueChange = { rfcRef = it },
                        label = { Text("RFC") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = summaryRu,
                    onValueChange = { summaryRu = it },
                    label = { Text(stringResource(R.string.packet_lab_opisanie)) },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.packet_lab_json_baytov_bitovyh_strok),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        errorMsg = null
                    },
                    minLines = 7,
                    maxLines = 12,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("packet_editor_json_input")
                )

                if (existing?.isOverridden == true) {
                    OutlinedButton(
                        onClick = { onRestoreBuiltIn(existing.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.packet_lab_sbrosit_k_vstroennomu_etalonu))
                    }
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val isBuiltInOverride = existing != null && !existing.isCustom
                    ProtocolLabCodec.parseJson(
                        raw = jsonText,
                        fallbackDomain = template.domain,
                        fallbackId = existing?.id ?: template.id,
                        isCustom = existing?.isCustom ?: true,
                        isOverridden = isBuiltInOverride,
                        sourceLabel = if (isBuiltInOverride) "Edited" else "Custom"
                    ).onSuccess { parsed ->
                        onSave(
                            parsed.copy(
                                id = existing?.id ?: parsed.id,
                                name = name.trim().ifBlank { parsed.name },
                                layerBadge = layerBadge.trim().ifBlank { parsed.layerBadge },
                                rfcRef = rfcRef.trim().ifBlank { parsed.rfcRef },
                                summaryRu = summaryRu.trim().ifBlank { parsed.summaryRu }
                            )
                        )
                    }.onFailure { err ->
                        errorMsg = err.message ?: AppText.get(R.string.packet_lab_ne_udalos_razobrat_json)
                    }
                },
                modifier = Modifier.testTag("packet_editor_save_btn")
            ) {
                Text(stringResource(R.string.device_anatomy_sohranit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) }
        }
    )
}


package com.warfarellen.netops.arena.ui.components

import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiCacheMode
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/**
 * Legacy-named header kept for screens that still call it; v2 renders it as a flat, borderless
 * title block (no card, no grid) that allows a two-line title on narrow portrait screens.
 */
@Composable
fun BlueprintScreenHeader(
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    leadingAction: (@Composable () -> Unit)? = null,
    trailingActions: (@Composable RowScope.() -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingAction != null) {
                leadingAction()
                Spacer(Modifier.width(4.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = eyebrow.uppercase(),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (trailingActions != null) {
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    content = trailingActions
                )
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun BlueprintSectionHeader(
    indexTag: String,
    title: String,
    modifier: Modifier = Modifier,
    trailingBadge: String? = null
) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (!trailingBadge.isNullOrBlank()) {
            Text(
                text = trailingBadge,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun BlueprintTag(
    text: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    MonoBadge(text = text, accent = accent, modifier = modifier)
}

/** Legacy tile API rendered as a compact horizontal card (icon, text, badge) that suits 1-column lists. */
@Composable
fun BlueprintModuleTile(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.testTag(tag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon = icon, accent = accent)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badge.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                MonoBadge(text = badge, accent = accent)
            }
        }
    }
}

@Composable
fun AiCacheSettingsCard(
    prefs: AiCachePrefs,
    cachedCount: Int,
    onUpdatePrefs: (AiCachePrefs) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_cache_settings_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.net_ops_design_system_keshirovanie_zadach_ii_v),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.net_ops_design_system_lokalnyy_bank_dlya_sm),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.net_ops_design_system_v_baze, cachedCount),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            AiCacheSettingsFields(
                prefs = prefs,
                cachedCount = cachedCount,
                onUpdatePrefs = onUpdatePrefs,
                onClearCache = onClearCache
            )
        }
    }
}

@Composable
fun AiCacheSettingsDialog(
    prefs: AiCachePrefs,
    cachedCount: Int,
    onUpdatePrefs: (AiCachePrefs) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    LauncherSheet(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.net_ops_design_system_keshirovanie_kvizov_i_topologiy))
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.net_ops_design_system_nastroyte_kak_zadachi_sozdannye),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AiCacheSettingsFields(
                    prefs = prefs,
                    cachedCount = cachedCount,
                    onUpdatePrefs = onUpdatePrefs,
                    onClearCache = onClearCache
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("ai_cache_dialog_close")
            ) {
                Text(stringResource(R.string.net_ops_design_system_gotovo))
            }
        }
    )
}

@Composable
private fun AiCacheSettingsFields(
    prefs: AiCachePrefs,
    cachedCount: Int,
    onUpdatePrefs: (AiCachePrefs) -> Unit,
    onClearCache: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiCacheMode.entries.forEach { mode ->
            val selected = prefs.cacheMode == mode
            Surface(
                onClick = { onUpdatePrefs(prefs.copy(cacheMode = mode)) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_cache_mode_${mode.name}")
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Text(
                        text = mode.titleRu,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = mode.subtitleRu,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        CacheToggleRow(
            title = stringResource(R.string.net_ops_design_system_keshirovat_ai_kvizy_cli),
            checked = prefs.cacheAiQuizzes,
            tag = "ai_cache_toggle_quizzes",
            onCheckedChange = { onUpdatePrefs(prefs.copy(cacheAiQuizzes = it)) }
        )
        CacheToggleRow(
            title = stringResource(R.string.net_ops_design_system_keshirovat_zadachi_ii_na),
            checked = prefs.cacheAiTopologyTasks,
            tag = "ai_cache_toggle_topologies",
            onCheckedChange = { onUpdatePrefs(prefs.copy(cacheAiTopologyTasks = it)) }
        )
        CacheToggleRow(
            title = stringResource(R.string.net_ops_design_system_avtoprivyazka_k_teme_karty),
            checked = prefs.autoBindTopic,
            tag = "ai_cache_toggle_autobind",
            onCheckedChange = { onUpdatePrefs(prefs.copy(autoBindTopic = it)) }
        )
        CacheToggleRow(
            title = stringResource(R.string.net_ops_design_system_isklyuchat_dublikaty_po_zagolovku),
            checked = prefs.deduplicateByTitle,
            tag = "ai_cache_toggle_dedup",
            onCheckedChange = { onUpdatePrefs(prefs.copy(deduplicateByTitle = it)) }
        )

        if (cachedCount > 0) {
            OutlinedButton(
                onClick = onClearCache,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clear_ai_cache_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.net_ops_design_system_ochistit_ai_kesh, cachedCount),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun CacheToggleRow(
    title: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopologyMissionLauncherDialog(
    uiState: NetOpsUiState,
    onDismiss: () -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onStartAiMission: (requirementsPrompt: String, difficulty: QuizDifficulty, buildFromScratch: Boolean) -> Unit,
    onStartBuiltInLab: (() -> Unit)? = null,
    onOpenApiSettings: () -> Unit
) {
    val presets = remember {
        listOf(
            AppText.get(R.string.net_ops_design_system_postroit_dmz_perimetr_trafik),
            AppText.get(R.string.net_ops_design_system_otkazoustoychivaya_magistral_n_1),
            AppText.get(R.string.net_ops_design_system_kampusnaya_set_l2_bez),
            AppText.get(R.string.net_ops_design_system_yadro_cod_spine_leaf)
        )
    }
    var selectedPresetIdx by remember { mutableStateOf(0) }
    var customSpec by remember { mutableStateOf("") }
    var buildFromScratch by remember { mutableStateOf(true) }

    LauncherSheet(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.net_ops_design_system_zadacha_na_topologiyu_po), modifier = Modifier.weight(1f))
                com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.TOPOLOGY)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.net_ops_design_system_neyroset_sinteziruet_proveryaemuyu_arhitekturnuyu),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (onStartBuiltInLab != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onStartBuiltInLab()
                        },
                        enabled = !uiState.isGeneratingTopologyMission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("topo_mission_start_builtin"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.net_ops_design_system_otkryt_vstroennyy_bank_topologiy))
                    }
                }

                if (!uiState.aiConfig.isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.net_ops_design_system_dlya_sinteza_novyh_topologicheskih),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            OutlinedButton(
                                onClick = onOpenApiSettings,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.net_ops_design_system_nastroit_api_neyroseti))
                            }
                        }
                    }
                } else {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = buildFromScratch,
                            onClick = { buildFromScratch = true },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            label = { Text(stringResource(R.string.net_ops_design_system_s_nulya_uzly), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("topo_mode_greenfield")
                        )
                        SegmentedButton(
                            selected = !buildFromScratch,
                            onClick = { buildFromScratch = false },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            label = { Text(stringResource(R.string.net_ops_design_system_dorabotka_shemy), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("topo_mode_brownfield")
                        )
                    }

                    ChipFlow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuizDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = uiState.selectedDifficulty == diff,
                                onClick = { onSelectDifficulty(diff) },
                                label = { Text(diff.badge) }
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.net_ops_design_system_shablony_tehnicheskogo_zadaniya),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("DMZ + Firewall", stringResource(R.string.net_ops_design_system_magistral_n_1_ospf), stringResource(R.string.net_ops_design_system_l2_kampus_bez_petel), "Spine-Leaf MTU 9000")
                            .forEachIndexed { idx, shortLabel ->
                                FilterChip(
                                    selected = customSpec.isBlank() && selectedPresetIdx == idx,
                                    onClick = {
                                        selectedPresetIdx = idx
                                        customSpec = ""
                                    },
                                    label = { Text(shortLabel) }
                                )
                            }
                    }

                    OutlinedTextField(
                        value = customSpec,
                        onValueChange = { customSpec = it },
                        label = { Text(stringResource(R.string.net_ops_design_system_svoe_tz_na_postroenie)) },
                        placeholder = { Text(stringResource(R.string.net_ops_design_system_napr_postroit_set_s)) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_topo_requirements_input")
                    )
                }

                uiState.topologyMissionError?.let { err ->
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
                    val spec = customSpec.trim().ifBlank { presets[selectedPresetIdx] }
                    onStartAiMission(spec, uiState.selectedDifficulty, buildFromScratch)
                },
                enabled = uiState.aiConfig.isConfigured && !uiState.isGeneratingTopologyMission,
                modifier = Modifier.testTag("ai_topo_confirm_start")
            ) {
                if (uiState.isGeneratingTopologyMission) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.net_ops_design_system_sintez_tz))
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.net_ops_design_system_sozdat_zadachu))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text(stringResource(if (uiState.isGeneratingTopologyMission) R.string.work_hide else R.string.manual_anatomy_embed_section_otmena))
            }
        }
    )
}

@Composable
fun BlueprintCollapsibleCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badgeText: String? = null,
    icon: ImageVector? = null,
    accent: Color? = null,
    initiallyExpanded: Boolean = false,
    expandedOverride: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    testTag: String? = null,
    headerTrailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    // Saveable: a lazy list drops a card scrolled out of view, and an opened card must come back open.
    var localExpanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initiallyExpanded) }
    val expanded = expandedOverride ?: localExpanded
    val toggle = {
        val next = !expanded
        if (onExpandedChange != null) {
            onExpandedChange(next)
        } else {
            localExpanded = next
        }
    }
    val resolvedAccent = accent ?: MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded && accent != null) accent.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(onClick = toggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = resolvedAccent,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        BlueprintTag(
                            text = badgeText,
                            accent = resolvedAccent
                        )
                    }
                    if (headerTrailing != null) {
                        headerTrailing()
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) stringResource(R.string.net_ops_design_system_svernut) else stringResource(R.string.net_ops_design_system_razvernut),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    content()
                }
            }
        }
    }
}

@Composable
fun BlueprintCollapsibleSection(
    title: String,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    icon: ImageVector? = null,
    initiallyExpanded: Boolean = false,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        BlueprintTag(
                            text = badgeText,
                            accent = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) stringResource(R.string.net_ops_design_system_svernut) else stringResource(R.string.net_ops_design_system_razvernut),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}


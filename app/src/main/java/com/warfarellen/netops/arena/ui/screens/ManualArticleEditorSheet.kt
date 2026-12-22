package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.ChipFlow
import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleSection
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualArticleEditorSheet(
    uiState: NetOpsUiState,
    editingArticle: ManualArticle?,
    defaultSection: ManualSection,
    onSaveArticle: (ManualArticle) -> Unit,
    onDeleteOrHideArticle: (String) -> Unit,
    onRestoreBuiltInArticle: (String) -> Unit,
    onGenerateOrEditWithAi: (
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean
    ) -> Unit,
    onClearAiDraft: () -> Unit,
    onClearAiError: () -> Unit,
    onDismiss: () -> Unit,
    /** Tells which article this editor is open for (null id = a new one) and when it closes. */
    onShown: (shown: Boolean, articleId: String?, topicId: String?) -> Unit = { _, _, _ -> },
    /** Pre-filled binding for a new article created from a topic page. */
    presetTopicId: String? = null,
    presetDomain: NetworkDomain? = null,
    presetCategoryId: String? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialKey = editingArticle?.id ?: "new_${defaultSection.name}_${presetTopicId.orEmpty()}"

    var section by remember(initialKey) {
        mutableStateOf(editingArticle?.section ?: defaultSection)
    }
    var domain by remember(initialKey) {
        mutableStateOf(editingArticle?.domain ?: presetDomain ?: NetworkDomain.MODERN_PROTOCOLS)
    }
    var categoryId by remember(initialKey) {
        mutableStateOf(editingArticle?.categoryId ?: presetCategoryId ?: domain.name)
    }
    var title by remember(initialKey) { mutableStateOf(editingArticle?.title.orEmpty()) }
    var summary by remember(initialKey) { mutableStateOf(editingArticle?.summary.orEmpty()) }
    var cliSnippet by remember(initialKey) { mutableStateOf(editingArticle?.cliSnippet.orEmpty()) }
    var keyPointsText by remember(initialKey) {
        mutableStateOf(editingArticle?.keyPoints?.joinToString("\n").orEmpty())
    }
    var sourcesText by remember(initialKey) {
        mutableStateOf(editingArticle?.sources?.joinToString("\n").orEmpty())
    }
    var topicId by remember(initialKey) { mutableStateOf(editingArticle?.topicId ?: presetTopicId.orEmpty()) }
    var anatomyScenarioId by remember(initialKey) {
        mutableStateOf(editingArticle?.anatomyScenarioId)
    }
    var anatomyEmbedJson by remember(initialKey) {
        mutableStateOf(editingArticle?.anatomyEmbedJson.orEmpty())
    }
    var sourceLabel by remember(initialKey) {
        mutableStateOf(editingArticle?.sourceLabel ?: "Manual")
    }
    // Long-form sections edited as one text: "## Заголовок" starts a section.
    var sectionsText by remember(initialKey) {
        mutableStateOf(sectionsToText(editingArticle?.sections.orEmpty()))
    }

    var aiInstruction by remember(initialKey) { mutableStateOf("") }
    var includeAnatomyEmbed by remember(initialKey) {
        mutableStateOf(section == ManualSection.THEORY_DEVICE)
    }
    var validationError by remember(initialKey) { mutableStateOf<String?>(null) }

    val availableScenarios = remember(uiState.anatomyArchitectures) {
        uiState.anatomyArchitectures.flatMap { arch ->
            arch.scenarios.map { sc -> arch.type.shortBadge to sc }
        }
    }

    DisposableEffect(initialKey) {
        onShown(true, editingArticle?.id, presetTopicId)
        onDispose { onShown(false, null, null) }
    }

    LaunchedEffect(uiState.articleEditorAiDraft) {
        val draft = uiState.articleEditorAiDraft ?: return@LaunchedEffect
        section = draft.section
        domain = draft.domain
        categoryId = draft.categoryId
        title = draft.title
        summary = draft.summary
        cliSnippet = draft.cliSnippet
        keyPointsText = draft.keyPoints.joinToString("\n")
        sourcesText = draft.sources.joinToString("\n")
        if (!draft.anatomyScenarioId.isNullOrBlank()) {
            anatomyScenarioId = draft.anatomyScenarioId
        }
        if (draft.anatomyEmbedJson.isNotBlank()) {
            anatomyEmbedJson = draft.anatomyEmbedJson
        }
        sourceLabel = draft.sourceLabel
        if (draft.sections.isNotEmpty()) sectionsText = sectionsToText(draft.sections)
        validationError = null
        onClearAiDraft()
    }

    ModalBottomSheet(
        onDismissRequest = {
            onClearAiError()
            onClearAiDraft()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (editingArticle == null) stringResource(R.string.manual_article_editor_novaya_tema_v_spravku) else stringResource(R.string.manual_article_editor_redaktirovanie_stati),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // AI Generation / Rewrite Block
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (editingArticle == null) stringResource(R.string.manual_article_editor_sgenerirovat_temu_cherez_ii) else stringResource(R.string.manual_article_editor_uluchshit_dopolnit_cherez_ii),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = aiInstruction,
                        onValueChange = { aiInstruction = it },
                        label = { Text(stringResource(R.string.manual_article_editor_tema_ili_instrukciya_dlya)) },
                        placeholder = {
                            Text(
                                if (section == ManualSection.THEORY_DEVICE) {
                                    stringResource(R.string.manual_article_editor_napr_arhitektura_l3_clos)
                                } else {
                                    stringResource(R.string.manual_article_editor_napr_bgp_evpn_type)
                                }
                            )
                        },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_ai_prompt_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.manual_article_editor_sgenerirovat_shemu_asic_cpu),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = includeAnatomyEmbed,
                            onCheckedChange = { includeAnatomyEmbed = it }
                        )
                    }

                    uiState.articleEditorAiError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val currentDraft = if (title.isNotBlank() || summary.isNotBlank()) {
                                ManualArticle(
                                    id = editingArticle?.id ?: "draft",
                                    domain = domain,
                                    categoryId = categoryId,
                                    topicId = topicId.ifBlank { null },
                                    section = section,
                                    title = title,
                                    summary = summary,
                                    cliSnippet = cliSnippet,
                                    keyPoints = keyPointsText.lines().map { it.trim() }.filter { it.isNotBlank() },
                                    sources = sourcesText.lines().map { it.trim() }.filter { it.isNotBlank() },
                                    anatomyScenarioId = anatomyScenarioId,
                                    anatomyEmbedJson = anatomyEmbedJson
                                )
                            } else {
                                editingArticle
                            }
                            onGenerateOrEditWithAi(
                                aiInstruction,
                                currentDraft,
                                section,
                                domain,
                                categoryId,
                                includeAnatomyEmbed
                            )
                        },
                        enabled = !uiState.isAiEditingArticle && uiState.aiConfig.isConfigured && aiInstruction.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("manual_ai_generate_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.isAiEditingArticle) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.manual_article_editor_generaciya_stati))
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (uiState.aiConfig.isConfigured) stringResource(R.string.manual_article_editor_sintezirovat_cherez_ii) else stringResource(R.string.manual_article_editor_nastroyte_api_vo_vkladke))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Section selector
            Text(stringResource(R.string.manual_article_editor_razdel), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ManualSection.entries.forEach { sec ->
                    FilterChip(
                        selected = section == sec,
                        onClick = { section = sec },
                        label = { Text(sec.titleRu) },
                        modifier = Modifier.testTag("article_section_${sec.name}")
                    )
                }
            }

            // Domain / Category selector
            Text(stringResource(R.string.manual_article_editor_kategoriya_i_domen), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NetworkDomain.entries.forEach { dom ->
                    FilterChip(
                        selected = domain == dom,
                        onClick = {
                            domain = dom
                            if (uiState.categories.none { it.id == categoryId }) {
                                categoryId = dom.name
                            }
                        },
                        label = { Text(dom.shortCode) }
                    )
                }
            }
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uiState.categories.forEach { cat ->
                    FilterChip(
                        selected = categoryId == cat.id,
                        onClick = { categoryId = cat.id },
                        label = { Text(cat.shortCode) }
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.manual_article_editor_zagolovok_temy)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("article_title_input")
            )

            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                label = { Text(stringResource(R.string.manual_article_editor_teoriya_tehnicheskoe_obyasnenie)) },
                minLines = 3,
                maxLines = 7,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("article_summary_input")
            )

            OutlinedTextField(
                value = cliSnippet,
                onValueChange = { cliSnippet = it },
                label = { Text(stringResource(R.string.manual_article_editor_cli_komandy_paketnaya_shema)) },
                minLines = 3,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = keyPointsText,
                onValueChange = { keyPointsText = it },
                label = { Text(stringResource(R.string.manual_article_editor_klyuchevye_tezisy_kazhdyy_s)) },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = sectionsText,
                onValueChange = { sectionsText = it },
                label = { Text(stringResource(R.string.manual_article_editor_razdely_uroka_kazhdyy_nachinaetsya)) },
                placeholder = { Text(stringResource(R.string.manual_article_editor_kak_eto_rabotaet_ntekst)) },
                minLines = 4,
                maxLines = 14,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("article_sections_input")
            )

            OutlinedTextField(
                value = sourcesText,
                onValueChange = { sourcesText = it },
                label = { Text(stringResource(R.string.manual_article_editor_pervoistochniki_rfc_kazhdyy_s)) },
                placeholder = { Text("RFC 4271 — BGP-4\nIEEE 802.1Q — VLAN Tagging") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            // Link built-in or custom ASIC/CPU anatomy scenario
            Text(stringResource(R.string.manual_article_editor_vstroennaya_shema_asic_cpu), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = anatomyScenarioId == null,
                    onClick = { anatomyScenarioId = null },
                    label = { Text(stringResource(R.string.manual_article_editor_bez_privyazki)) }
                )
                availableScenarios.forEach { (archBadge, sc) ->
                    FilterChip(
                        selected = anatomyScenarioId == sc.id,
                        onClick = { anatomyScenarioId = sc.id },
                        label = { Text("$archBadge: ${sc.titleRu.take(22)}") }
                    )
                }
            }

            BlueprintCollapsibleSection(
                title = stringResource(R.string.manual_article_editor_json_inline_shemy_asic),
                badgeText = if (anatomyEmbedJson.isNotBlank()) stringResource(R.string.manual_article_editor_zadano) else stringResource(R.string.manual_article_editor_pusto),
                icon = Icons.Rounded.DeveloperBoard,
                initiallyExpanded = false
            ) {
                OutlinedTextField(
                    value = anatomyEmbedJson,
                    onValueChange = { anatomyEmbedJson = it },
                    label = { Text(stringResource(R.string.manual_article_editor_json_anatomyembedspec_neobyazatelno)) },
                    minLines = 4,
                    maxLines = 8,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            validationError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (editingArticle != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (editingArticle.isOverridden && !editingArticle.isCustom) {
                        OutlinedButton(
                            onClick = {
                                onRestoreBuiltInArticle(editingArticle.id)
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.manual_article_editor_sbrosit_pravku))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDeleteOrHideArticle(editingArticle.id)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("article_delete_or_hide_btn"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (editingArticle.isCustom) stringResource(R.string.interactive_topology_canvas_udalit) else stringResource(R.string.manual_article_editor_skryt))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = {
                        onClearAiError()
                        onClearAiDraft()
                        onDismiss()
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.manual_anatomy_embed_section_otmena))
                }
                Button(
                    onClick = {
                        if (title.isBlank() || summary.isBlank()) {
                            validationError = AppText.get(R.string.manual_article_editor_ukazhite_zagolovok_i_tekst)
                            return@Button
                        }
                        if (anatomyEmbedJson.isNotBlank()) {
                            val check = AnatomyJsonCodec.parseAnatomyEmbedJson(anatomyEmbedJson)
                            if (check.isFailure) {
                                validationError = check.exceptionOrNull()?.message ?: AppText.get(R.string.manual_article_editor_nekorrektnyy_json_asic_cpu)
                                return@Button
                            }
                        }
                        val cleanId = editingArticle?.id ?: "art_${java.util.UUID.randomUUID().toString().take(8)}"
                        val parsedPoints = keyPointsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                            .ifEmpty { listOf(summary.trim().take(180)) }
                        val parsedSources = sourcesText.lines().map { it.trim() }.filter { it.isNotBlank() }
                            .ifEmpty { listOf(AppText.get(R.string.manual_article_editor_inzhenernyy_konspekt_netops_arena)) }
                        val resolvedSourceLabel = when {
                            editingArticle != null && !editingArticle.isCustom -> "Manual Edit"
                            sourceLabel.isNotBlank() -> sourceLabel
                            else -> "Manual"
                        }
                        onSaveArticle(
                            ManualArticle(
                                id = cleanId,
                                domain = domain,
                                categoryId = categoryId,
                                topicId = topicId.ifBlank { null },
                                section = section,
                                title = title.trim(),
                                summary = summary.trim(),
                                cliSnippet = cliSnippet.trim().ifBlank { AppText.get(R.string.manual_article_editor_spravka, title.trim()) },
                                keyPoints = parsedPoints,
                                sources = parsedSources,
                                isCustom = editingArticle?.isCustom ?: true,
                                isOverridden = editingArticle != null && !editingArticle.isCustom,
                                sourceLabel = resolvedSourceLabel,
                                anatomyScenarioId = anatomyScenarioId,
                                anatomyEmbedJson = anatomyEmbedJson.trim(),
                                sections = textToSections(sectionsText)
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("article_save_btn")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.manual_article_editor_sohranit_v_bazu), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}


internal fun sectionsToText(sections: List<com.warfarellen.netops.arena.model.LessonSection>): String =
    sections.joinToString("\n\n") { "## ${it.title}\n${it.body}" }

internal fun textToSections(text: String): List<com.warfarellen.netops.arena.model.LessonSection> {
    if (text.isBlank()) return emptyList()
    val result = mutableListOf<com.warfarellen.netops.arena.model.LessonSection>()
    var title: String? = null
    val body = StringBuilder()
    fun flush() {
        val t = title
        if (t != null || body.isNotBlank()) {
            result += com.warfarellen.netops.arena.model.LessonSection(t?.trim().orEmpty().ifBlank { AppText.get(R.string.manual_article_editor_razdel_2) }, body.toString().trim())
        }
        body.clear()
    }
    text.lines().forEach { line ->
        if (line.startsWith("## ")) {
            flush()
            title = line.removePrefix("## ")
        } else {
            body.appendLine(line)
        }
    }
    flush()
    return result.filter { it.body.isNotBlank() || it.title != AppText.get(R.string.manual_article_editor_razdel_2) }
}

package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.ChipFlow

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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.content.ProtocolHeaderBank
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackStudioSheet(
    uiState: NetOpsUiState,
    editingTopic: TopicNode? = null,
    editingCategory: CategoryInfo? = null,
    initialTab: Int = 0, // 0=AI, 1=Manual, 2=JSON
    onDismiss: () -> Unit,
    onGenerateWithAi: (topicPrompt: String, categoryId: String, categoryTitle: String, createNewCategory: Boolean, tier: Int) -> Unit,
    onImportJson: (rawJson: String, fallbackCategoryId: String) -> Unit,
    onSaveTopic: (id: String, categoryId: String, tier: Int, titleRu: String, shortLabel: String, descriptionRu: String, linkedProtocolId: String?, sourcesRaw: String) -> Unit,
    onDeleteTopic: (topicId: String) -> Unit,
    onSaveCategory: (id: String, titleRu: String, shortCode: String, subtitleRu: String) -> Unit,
    onDeleteCategory: (categoryId: String) -> Unit,
    onClearStatus: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    var selectedTab by remember(editingTopic, editingCategory, initialTab) {
        mutableIntStateOf(
            when {
                editingTopic != null || editingCategory != null -> 1
                else -> initialTab
            }
        )
    }

    // Default to the first category of the player's track so new topics land in the chosen specialization.
    val spec = com.warfarellen.netops.arena.model.Specialization.fromName(uiState.profile.specialization)
    val defaultCatId = uiState.categories.firstOrNull { spec != com.warfarellen.netops.arena.model.Specialization.GENERALIST && spec.covers(it) }?.id
        ?: uiState.categories.firstOrNull()?.id ?: "ROUTING_L3"

    // AI Generator state
    var aiTopicPrompt by remember { mutableStateOf("") }
    var aiCategoryId by remember { mutableStateOf(defaultCatId) }
    var aiCreateNewCat by remember { mutableStateOf(false) }
    var aiTier by remember { mutableIntStateOf(2) }

    // Manual Topic / Category state
    var manualSubMode by remember(editingCategory) {
        mutableIntStateOf(if (editingCategory != null) 1 else 0) // 0=Topic, 1=Category
    }
    var topicId by remember(editingTopic) { mutableStateOf(editingTopic?.id.orEmpty()) }
    var topicCategoryId by remember(editingTopic) { mutableStateOf(editingTopic?.categoryId ?: defaultCatId) }
    var topicTier by remember(editingTopic) { mutableIntStateOf(editingTopic?.tier ?: 2) }
    var topicTitle by remember(editingTopic) { mutableStateOf(editingTopic?.titleRu.orEmpty()) }
    var topicShort by remember(editingTopic) { mutableStateOf(editingTopic?.shortLabel.orEmpty()) }
    var topicDesc by remember(editingTopic) { mutableStateOf(editingTopic?.descriptionRu.orEmpty()) }
    var topicLinkedProto by remember(editingTopic) { mutableStateOf(editingTopic?.linkedProtocolId) }
    var topicSourcesRaw by remember(editingTopic, uiState.manualArticles) {
        val existingSources = editingTopic?.id?.let { tid ->
            uiState.manualArticles.firstOrNull { it.topicId == tid }?.sources?.joinToString("\n")
        }.orEmpty()
        mutableStateOf(existingSources)
    }

    var catId by remember(editingCategory) { mutableStateOf(editingCategory?.id.orEmpty()) }
    var catTitle by remember(editingCategory) { mutableStateOf(editingCategory?.titleRu.orEmpty()) }
    var catShort by remember(editingCategory) { mutableStateOf(editingCategory?.shortCode.orEmpty()) }
    var catSub by remember(editingCategory) { mutableStateOf(editingCategory?.subtitleRu.orEmpty()) }

    // External JSON state
    var jsonInput by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = {
            onClearStatus()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = when {
                    editingTopic != null -> stringResource(R.string.track_studio_redaktirovanie_temy)
                    editingCategory != null -> stringResource(R.string.track_studio_redaktirovanie_kategorii)
                    else -> stringResource(R.string.track_studio_konstruktor_tem_i_ai)
                },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val tabs = listOf(stringResource(R.string.track_studio_neyroset_ai), stringResource(R.string.track_studio_vruchnuyu), stringResource(R.string.track_studio_json_import))
                tabs.forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = selectedTab == idx,
                        onClick = {
                            selectedTab = idx
                            onClearStatus()
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size),
                        modifier = Modifier.testTag("studio_tab_$idx")
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            uiState.curriculumStatus?.let { msg ->
                val isErr = msg.startsWith(stringResource(R.string.topology_studio_oshibka)) || msg.startsWith(stringResource(R.string.track_studio_ne_udalos)) || msg.startsWith(stringResource(R.string.track_studio_v))
                val accent = if (isErr) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            com.warfarellen.netops.arena.ui.components.CourseThinking()

            when (selectedTab) {
                0 -> {
                    // ==================== AI GENERATOR ====================
                    Text(
                        text = stringResource(R.string.track_studio_ukazhite_tehnologiyu_ili_protokol),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!uiState.aiConfig.isConfigured) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = stringResource(R.string.track_studio_snachala_nastroyte_api_klyuch),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = aiTopicPrompt,
                        onValueChange = { aiTopicPrompt = it },
                        label = { Text(stringResource(R.string.track_studio_tema_protokol_napr_bgp)) },
                        placeholder = { Text(stringResource(R.string.track_studio_naprimer_mpls_ldp_i)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_topic_prompt_input")
                    )

                    Text(
                        text = stringResource(R.string.track_studio_celevaya_kategoriya),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ChipFlow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = aiCreateNewCat,
                            onClick = { aiCreateNewCat = !aiCreateNewCat },
                            label = { Text(stringResource(R.string.track_studio_novaya_kategoriya_ot_ai)) }
                        )
                        uiState.categories.forEach { cat ->
                            FilterChip(
                                selected = !aiCreateNewCat && aiCategoryId == cat.id,
                                onClick = {
                                    aiCreateNewCat = false
                                    aiCategoryId = cat.id
                                },
                                label = { Text(cat.shortCode) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.track_studio_uroven_tier), style = MaterialTheme.typography.labelMedium)
                        (1..3).forEach { t ->
                            FilterChip(
                                selected = aiTier == t,
                                onClick = { aiTier = t },
                                label = { Text("Tier $t") }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val selectedCatTitle = uiState.categories.firstOrNull { it.id == aiCategoryId }?.titleRu ?: AppText.get(R.string.track_studio_seti)
                            onGenerateWithAi(aiTopicPrompt, aiCategoryId, selectedCatTitle, aiCreateNewCat, aiTier)
                        },
                        enabled = !uiState.isGeneratingCurriculum && aiTopicPrompt.isNotBlank() && uiState.aiConfig.isConfigured,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_generate_curriculum_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (uiState.isGeneratingCurriculum) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.track_studio_generaciya_kursa))
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.track_studio_sozdat_temu_spravku_i), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                1 -> {
                    // ==================== MANUAL ADD / EDIT ====================
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = manualSubMode == 0,
                            onClick = { manualSubMode = 0 },
                            label = { Text(stringResource(R.string.track_studio_tema)) }
                        )
                        FilterChip(
                            selected = manualSubMode == 1,
                            onClick = { manualSubMode = 1 },
                            label = { Text(stringResource(R.string.track_studio_kategoriya)) }
                        )
                    }

                    if (manualSubMode == 0) {
                        OutlinedTextField(
                            value = topicTitle,
                            onValueChange = { topicTitle = it },
                            label = { Text(stringResource(R.string.track_studio_nazvanie_temy)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_topic_title")
                        )
                        OutlinedTextField(
                            value = topicShort,
                            onValueChange = { topicShort = it },
                            label = { Text(stringResource(R.string.track_studio_korotkaya_metka_napr_bgp)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = topicDesc,
                            onValueChange = { topicDesc = it },
                            label = { Text(stringResource(R.string.track_studio_podrobnoe_opisanie_temy)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(stringResource(R.string.quiz_question_editor_kategoriya), style = MaterialTheme.typography.labelMedium)
                        ChipFlow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.categories.forEach { cat ->
                                FilterChip(
                                    selected = topicCategoryId == cat.id,
                                    onClick = { topicCategoryId = cat.id },
                                    label = { Text(cat.titleRu) }
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tier:", style = MaterialTheme.typography.labelMedium)
                            (1..3).forEach { t ->
                                FilterChip(
                                    selected = topicTier == t,
                                    onClick = { topicTier = t },
                                    label = { Text("Tier $t") }
                                )
                            }
                        }
                        Text(stringResource(R.string.track_studio_privyazka_k_razboru_paketa), style = MaterialTheme.typography.labelSmall)
                        ChipFlow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = topicLinkedProto == null,
                                onClick = { topicLinkedProto = null },
                                label = { Text(stringResource(R.string.track_studio_bez_paketa)) }
                            )
                            ProtocolHeaderBank.protocols.forEach { proto ->
                                FilterChip(
                                    selected = topicLinkedProto == proto.id,
                                    onClick = { topicLinkedProto = proto.id },
                                    label = { Text(proto.name.substringBefore(" (")) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = topicSourcesRaw,
                            onValueChange = { topicSourcesRaw = it },
                            label = { Text(stringResource(R.string.track_studio_pervoistochniki_dlya_spravki_po)) },
                            placeholder = { Text("RFC 5036 — LDP Specification\nCisco IOS MPLS Guide") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (editingTopic != null) {
                                OutlinedButton(
                                    onClick = {
                                        onDeleteTopic(editingTopic.id)
                                        onDismiss()
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (editingTopic.isCustom) stringResource(R.string.interactive_topology_canvas_udalit) else stringResource(R.string.manual_article_editor_skryt))
                                }
                            }
                            Button(
                                onClick = {
                                    onSaveTopic(
                                        topicId,
                                        topicCategoryId,
                                        topicTier,
                                        topicTitle,
                                        topicShort,
                                        topicDesc,
                                        topicLinkedProto,
                                        topicSourcesRaw
                                    )
                                    onDismiss()
                                },
                                enabled = topicTitle.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_manual_topic_btn")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.track_studio_sohranit_temu))
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = catTitle,
                            onValueChange = { catTitle = it },
                            label = { Text(stringResource(R.string.track_studio_nazvanie_kategorii)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_category_title")
                        )
                        OutlinedTextField(
                            value = catShort,
                            onValueChange = { catShort = it },
                            label = { Text(stringResource(R.string.track_studio_korotkiy_kod_napr_optical)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = catSub,
                            onValueChange = { catSub = it },
                            label = { Text(stringResource(R.string.track_studio_podzagolovok_klyuchevye_protokoly)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (editingCategory != null) {
                                OutlinedButton(
                                    onClick = {
                                        onDeleteCategory(editingCategory.id)
                                        onDismiss()
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (editingCategory.isCustom) stringResource(R.string.interactive_topology_canvas_udalit) else stringResource(R.string.manual_article_editor_skryt))
                                }
                            }
                            Button(
                                onClick = {
                                    onSaveCategory(catId, catTitle, catShort, catSub)
                                    onDismiss()
                                },
                                enabled = catTitle.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_manual_category_btn")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.track_studio_sohranit_kategoriyu))
                            }
                        }
                    }
                }

                2 -> {
                    // ==================== EXTERNAL JSON IMPORT ====================
                    Text(
                        text = stringResource(R.string.track_studio_skopiruyte_prompt_shablon_dlya),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = {
                            val tpl = CurriculumTransfer.buildExternalAiPromptTemplate(
                                topicQuery = "BGP Flowspec / EVPN ESI / DWDM",
                                categoryIdHint = defaultCatId
                            )
                            clipboard.setText(AnnotatedString(tpl))
                            copiedNotice = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedNotice) stringResource(R.string.track_studio_shablon_prompt_skopirovan) else stringResource(R.string.track_studio_skopirovat_prompt_i_json))
                    }

                    OutlinedButton(
                        onClick = { jsonInput = CurriculumTransfer.buildJsonTemplate(defaultCatId) },
                        modifier = Modifier.fillMaxWidth().testTag("insert_json_template_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.track_studio_insert_json_template))
                    }

                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        label = { Text(stringResource(R.string.track_studio_json_s_kategoriey_temoy)) },
                        placeholder = { Text("{ \"topic\": { ... }, \"questions\": [ ... ] }") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("external_json_input")
                    )

                    Button(
                        onClick = { onImportJson(jsonInput, defaultCatId) },
                        enabled = jsonInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("import_json_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.track_studio_importirovat_v_kartu_tem), fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = {
                    onClearStatus()
                    onDismiss()
                }) {
                    Text(stringResource(R.string.track_studio_zakryt))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

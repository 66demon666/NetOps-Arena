package com.example.ui.screens

import com.example.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.NetOpsUiState
import com.example.ui.coach.RevisionUi
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.gutter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Лаборатория": every interactive instrument in one place, plus AI settings and the content bank. */
@Composable
fun LabScreen(
    uiState: NetOpsUiState,
    onOpenLive: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenWireLab: () -> Unit,
    onOpenAnatomy: () -> Unit,
    onOpenCidr: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenQuestionBank: () -> Unit,
    onOpenAiCache: () -> Unit,
    modifier: Modifier = Modifier,
    onStartMode: (com.example.model.GameMode) -> Unit = {},
    onStartIncidents: () -> Unit = {},
    onSelectDifficulty: (com.example.model.QuizDifficulty) -> Unit = {},
    onStartAiQuiz: (String, com.example.model.QuizDifficulty) -> Unit = { _, _ -> },
    onClearAiQuizError: () -> Unit = {},
    onStartAiTopologyChallenge: (String, com.example.model.QuizDifficulty, Boolean) -> Unit = { _, _, _ -> },
    onClearTopologyMissionError: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {}
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    var showAiQuiz by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showTopoMission by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val ai = uiState.aiConfig.isConfigured
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("lab_screen"),
        contentPadding = PaddingValues(bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            TabRootHeader(
                eyebrow = stringResource(R.string.lab_stendy_vizualizacii_ii),
                title = stringResource(R.string.main_activity_laboratoriya),
                subtitle = stringResource(R.string.lab_interaktivnye_instrumenty_vse_soderzhimoe)
            )
        }
        // Practice modes moved here from «Сегодня»: the home screen follows the plan, this is free practice.
        item(key = "lab_practice") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.lab_practice_title), caption = stringResource(R.string.lab_practice_caption))
                com.example.ui.components.DifficultySelector(uiState.selectedDifficulty, onSelectDifficulty, tagPrefix = "arena_diff")
                ListGroup {
                    ListRow(
                        stringResource(R.string.today_incidenty),
                        subtitle = if (ai) stringResource(R.string.lab_incidents_ai) else stringResource(R.string.today_cli_logi_i_pervoprichina),
                        icon = Icons.Rounded.Terminal, accent = tertiary,
                        tag = "start_incident_lab", onClick = onStartIncidents
                    )
                    ListDivider()
                    ListRow(stringResource(R.string.today_kviz_ot_ii), subtitle = stringResource(R.string.today_unikalnye_zadachi_po_lyuboy), icon = Icons.Rounded.Quiz, accent = secondary, tag = "open_ai_quiz_banner", onClick = { onClearAiQuizError(); showAiQuiz = true })
                    ListDivider()
                    ListRow(stringResource(R.string.today_topologii), subtitle = stringResource(R.string.today_sborka_i_nastroyka_shem), icon = Icons.Rounded.Hub, accent = primary, tag = "start_topology_lab", onClick = { onClearTopologyMissionError(); showTopoMission = true })
                    ListDivider()
                    ListRow(stringResource(R.string.today_trassirovka), subtitle = stringResource(R.string.today_nayti_gde_lomaetsya_put), icon = Icons.AutoMirrored.Rounded.AltRoute, accent = secondary, tag = "start_packet_path", onClick = { onStartMode(com.example.model.GameMode.PACKET_PATH) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_cidr_blic), subtitle = stringResource(R.string.today_podseti_i_maski), icon = Icons.Rounded.Calculate, accent = tertiary, tag = "start_subnet_blitz", onClick = { onStartMode(com.example.model.GameMode.SUBNET_BLITZ) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_rfc_stek), subtitle = stringResource(R.string.today_protokoly_porty_zagolovki), icon = Icons.Rounded.School, accent = primary, tag = "start_protocol_blitz", onClick = { onStartMode(com.example.model.GameMode.PROTOCOL_BLITZ) })
                    ListDivider()
                    ListRow("Hardcore Lab", subtitle = stringResource(R.string.today_senior_keysy_bez_podskazok), icon = Icons.Rounded.Bolt, accent = tertiary, tag = "start_hardcore_lab", onClick = { onStartMode(com.example.model.GameMode.HARDCORE_LAB) })
                }
            }
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.lab_zhivaya_set_i_topologii))
                ListGroup {
                    ListRow(
                        stringResource(R.string.lab_zhivaya_set), subtitle = if (uiState.aiConfig.isConfigured) stringResource(R.string.lab_incident_v_realnom_vremeni, uiState.aiConfig.displayModelLabel) else stringResource(R.string.lab_nuzhen_api_klyuch_nastroyka),
                        icon = Icons.Rounded.AutoAwesome, accent = tertiary, tag = "lab_live", onClick = onOpenLive
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_studiya_topologiy), subtitle = stringResource(R.string.lab_redaktor_shem_generaciya_po),
                        icon = Icons.Rounded.Schema, accent = primary, tag = "open_topology_studio", onClick = onOpenStudio
                    )
                }
            }
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.lab_vnutri_ustroystv_i_paketov))
                ListGroup {
                    ListRow(
                        "Wire Lab", subtitle = stringResource(R.string.lab_zagolovki_protokolov_po_bitam, uiState.protocols.size),
                        icon = Icons.Rounded.Memory, accent = secondary, tag = "open_packet_lab", onClick = onOpenWireLab
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_anatomiya_ustroystv), subtitle = stringResource(R.string.lab_put_paketa_cherez_asic),
                        icon = Icons.Rounded.DeveloperBoard, accent = secondary, tag = "open_device_anatomy", onClick = onOpenAnatomy
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.main_activity_cidr_kalkulyator), subtitle = stringResource(R.string.lab_podseti_maski_diapazony),
                        icon = Icons.Rounded.Calculate, accent = tertiary, tag = "lab_cidr", onClick = onOpenCidr
                    )
                }
            }
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.lab_kontent_i_dannye))
                ListGroup {
                    ListRow(
                        stringResource(R.string.lab_bank_zadach), subtitle = stringResource(R.string.lab_keysov_pravka_vruchnuyu_i, uiState.allEditableQuestions.size),
                        icon = Icons.Rounded.EditNote, accent = primary, tag = "arena_open_quiz_manager", onClick = onOpenQuestionBank
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.main_activity_zametki_inzhenera), subtitle = stringResource(R.string.lab_komandy_i_snippety, uiState.notes.size),
                        icon = Icons.Rounded.StickyNote2, accent = secondary, onClick = onOpenNotes
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_ai_kesh), subtitle = stringResource(R.string.lab_sohraneno_zadach_ot_ii, uiState.aiCachedQuestionsCount),
                        icon = Icons.Rounded.Storage, accent = secondary, tag = "ai_cache_quick_button", onClick = onOpenAiCache
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_nastroyki_ii), subtitle = if (uiState.aiConfig.isConfigured) stringResource(R.string.lab_podklyucheno, uiState.aiConfig.displayModelLabel) else stringResource(R.string.lab_api_klyuch_ne_zadan),
                        icon = Icons.Rounded.Key, accent = tertiary, tag = "lab_ai_settings", onClick = onOpenLive
                    )
                }
            }
        }
    }

    if (showAiQuiz) {
        AiQuizLauncherDialog(
            uiState = uiState,
            onDismiss = { showAiQuiz = false },
            onSelectDifficulty = onSelectDifficulty,
            onStart = { f, d -> onStartAiQuiz(f, d) },
            onOpenApiSettings = { showAiQuiz = false; onOpenAiSettings() }
        )
    }
    if (showTopoMission) {
        com.example.ui.components.TopologyMissionLauncherDialog(
            uiState = uiState,
            onDismiss = { showTopoMission = false },
            onSelectDifficulty = onSelectDifficulty,
            onStartAiMission = onStartAiTopologyChallenge,
            onStartBuiltInLab = { onStartMode(com.example.model.GameMode.TOPOLOGY_LAB) },
            onOpenApiSettings = { showTopoMission = false; onOpenAiSettings() }
        )
    }
}

/** Learn tab: curriculum map and the reference (theory/guides/CIDR/notes) as two tabs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(
    tracks: @Composable () -> Unit,
    manual: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = 0,
    specializationTitle: String = "",
    onManagePlan: () -> Unit = {}
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(modifier.fillMaxSize()) {
        TabRootHeader(
            eyebrow = stringResource(R.string.lab_trek, specializationTitle),
            title = stringResource(R.string.main_activity_obuchenie),
            actions = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = onManagePlan,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("learn_manage_plan")
                ) {
                    androidx.compose.material3.Icon(Icons.Rounded.Tune, null, Modifier.padding(end = 6.dp))
                    Text(stringResource(R.string.lab_plan))
                }
            }
        )
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.curriculum_manager_uchebnyy_plan)) }, modifier = Modifier.testTag("learn_tab_plan"))
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.lab_spravochnik)) }, modifier = Modifier.testTag("learn_tab_manual"))
        }
        Column(Modifier.weight(1f)) {
            if (tab == 0) tracks() else manual()
        }
    }
}

/** Content history: every change is snapshotted; any version (or the original) can be restored. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionsSheet(
    title: String,
    revisions: List<RevisionUi>,
    onRestore: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.lab_istoriya, title), style = MaterialTheme.typography.titleLarge)
            if (revisions.isEmpty()) {
                Text(
                    stringResource(R.string.lab_izmeneniy_poka_ne_bylo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    stringResource(R.string.lab_versii_do_izmeneniya_vosstanovlenie),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(revisions, key = { it.id }) { rev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("revision_${rev.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (rev.isOriginal) stringResource(R.string.lab_ishodnaya_versiya_do_pervoy) else rev.title,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    stringResource(R.string.lab_pered_izmeneniem, fmt.format(Date(rev.createdAtMillis)), rev.origin),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { onRestore(rev.id) }) {
                                androidx.compose.material3.Icon(Icons.Rounded.Restore, null)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.curriculum_manager_vernut))
                            }
                        }
                    }
                }
            }
        }
    }
}

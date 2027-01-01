package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R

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
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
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
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.coach.RevisionUi
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.TabRootHeader
import com.warfarellen.netops.arena.ui.components.gutter
import java.text.SimpleDateFormat
import java.util.Date

/** "Лаборатория": every interactive instrument in one place, plus AI settings and the content bank. */
@Composable
fun LabScreen(
    uiState: NetOpsUiState,
    onOpenLive: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenWireLab: () -> Unit,
    onOpenProtocolStepper: () -> Unit = {},
    onOpenPacketBuilder: () -> Unit = {},
    onOpenProvider: () -> Unit = {},
    onOpenAnatomy: () -> Unit,
    onOpenCidr: () -> Unit,
    onOpenQuestionBank: () -> Unit,
    onOpenAiCache: () -> Unit,
    onOpenWorkshop: () -> Unit = {},
    modifier: Modifier = Modifier,
    onStartMode: (com.warfarellen.netops.arena.model.GameMode) -> Unit = {},
    onStartIncidents: () -> Unit = {},
    onSelectDifficulty: (com.warfarellen.netops.arena.model.QuizDifficulty) -> Unit = {},
    onStartAiQuiz: (String, com.warfarellen.netops.arena.model.QuizDifficulty) -> Unit = { _, _ -> },
    onClearAiQuizError: () -> Unit = {},
    onStartAiTopologyChallenge: (String, com.warfarellen.netops.arena.model.QuizDifficulty, Boolean) -> Unit = { _, _, _ -> },
    onClearTopologyMissionError: () -> Unit = {},
    onSetAiShare: (Int?) -> Unit = {},
    /** The launcher window was closed while its request goes on. */
    onHideWork: (com.warfarellen.netops.arena.work.AiTask) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenLie: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    onOpenInterview: () -> Unit = {},
    onOpenSkills: () -> Unit = {},
    careerCard: (@Composable () -> Unit)? = null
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
                title = stringResource(R.string.practice_title),
                subtitle = stringResource(R.string.practice_subtitle)
            )
        }
        careerCard?.let { card -> item(key = "practice_career") { card() } }
        item(key = "practice_quick") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.practice_quick_title), caption = stringResource(R.string.practice_quick_caption))
                com.warfarellen.netops.arena.ui.components.DifficultySelector(uiState.selectedDifficulty, onSelectDifficulty, tagPrefix = "arena_diff")
                com.warfarellen.netops.arena.ui.components.AiShareSlider(
                    saved = uiState.aiCachePrefs.aiShare,
                    savedAiTasks = androidx.compose.runtime.remember(uiState.allEditableQuestions) { uiState.allEditableQuestions.count { it.isAiMade } },
                    onSave = onSetAiShare
                )
                ListGroup {
                    val kinds = listOf(
                        com.warfarellen.netops.arena.model.GameMode.SUBNET_BLITZ to stringResource(R.string.today_cidr_blic),
                        com.warfarellen.netops.arena.model.GameMode.PROTOCOL_BLITZ to stringResource(R.string.today_rfc_stek),
                        com.warfarellen.netops.arena.model.GameMode.PACKET_PATH to stringResource(R.string.today_trassirovka)
                    )
                    var kindIndex by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        com.warfarellen.netops.arena.ui.components.FilterDropdown(
                            label = stringResource(R.string.practice_drill_kind),
                            options = kinds.map { it.second },
                            selectedIndex = kindIndex,
                            onSelect = { kindIndex = it },
                            modifier = Modifier.weight(1f),
                            tag = "practice_kind"
                        )
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { onStartMode(kinds[kindIndex].first) },
                            modifier = Modifier.testTag("start_practice")
                        ) { Text(stringResource(R.string.today_start)) }
                    }
                    ListDivider()
                    ListRow(stringResource(R.string.today_kviz_ot_ii), subtitle = stringResource(R.string.today_unikalnye_zadachi_po_lyuboy), icon = Icons.Rounded.Quiz, accent = secondary, tag = "open_ai_quiz_banner", onClick = { if (!uiState.isGeneratingAiQuiz) onClearAiQuizError(); showAiQuiz = true })
                    ListDivider()
                    ListRow(stringResource(R.string.practice_hardcore_title), subtitle = stringResource(R.string.today_senior_keysy_bez_podskazok), icon = Icons.Rounded.Bolt, accent = tertiary, tag = "start_hardcore_lab", onClick = { onStartMode(com.warfarellen.netops.arena.model.GameMode.HARDCORE_LAB) })
                }
            }
        }
        item(key = "practice_incidents") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.practice_incidents_title))
                ListGroup {
                    ListRow(
                        stringResource(R.string.today_incidenty),
                        subtitle = if (ai) stringResource(R.string.lab_incidents_ai) else stringResource(R.string.today_cli_logi_i_pervoprichina),
                        icon = Icons.Rounded.Terminal, accent = tertiary,
                        tag = "start_incident_lab", onClick = onStartIncidents
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_zhivaya_set), subtitle = if (ai) stringResource(R.string.lab_incident_v_realnom_vremeni, uiState.aiConfig.forActivity(com.warfarellen.netops.arena.data.ai.AiActivity.INCIDENT).displayModelLabel) else stringResource(R.string.lab_nuzhen_api_klyuch_nastroyka),
                        icon = Icons.Rounded.AutoAwesome, accent = tertiary, tag = "lab_live", onClick = onOpenLive
                    )
                }
            }
        }
        item(key = "practice_duel") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.duel_title), caption = stringResource(R.string.duel_caption))
                ListGroup {
                    ListRow(
                        stringResource(R.string.lie_title), subtitle = stringResource(R.string.lie_row),
                        icon = Icons.Rounded.Gavel, accent = tertiary, tag = "open_lie", onClick = onOpenLie
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.explain_title), subtitle = stringResource(R.string.support_row),
                        icon = Icons.Rounded.SupportAgent, accent = tertiary, tag = "open_support", onClick = onOpenSupport
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.interview_title), subtitle = stringResource(R.string.interview_row),
                        icon = Icons.Rounded.Badge, accent = tertiary, tag = "open_interview", onClick = onOpenInterview
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.skills_title), subtitle = stringResource(R.string.skills_row),
                        icon = Icons.Rounded.Verified, accent = primary, tag = "open_skills", onClick = onOpenSkills
                    )
                }
            }
        }
        item(key = "practice_schemes") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.practice_schemes_title))
                ListGroup {
                    ListRow(stringResource(R.string.today_topologii), subtitle = stringResource(R.string.today_sborka_i_nastroyka_shem), icon = Icons.Rounded.Hub, accent = primary, tag = "start_topology_lab", onClick = { if (!uiState.isGeneratingTopologyMission) onClearTopologyMissionError(); showTopoMission = true })
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_studiya_topologiy), subtitle = stringResource(R.string.lab_redaktor_shem_generaciya_po),
                        icon = Icons.Rounded.Schema, accent = primary, tag = "open_topology_studio", onClick = onOpenStudio
                    )
                }
            }
        }
        item(key = "practice_hood") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.practice_hood_title), caption = stringResource(R.string.lab_vnutri_ustroystv_i_paketov))
                ListGroup {
                    ListRow(
                        stringResource(R.string.practice_hood_wire), subtitle = stringResource(R.string.lab_zagolovki_protokolov_po_bitam, uiState.protocols.size),
                        icon = Icons.Rounded.Memory, accent = secondary, tag = "open_packet_lab", onClick = onOpenWireLab
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.stepper_open_row), subtitle = stringResource(R.string.stepper_open_row_sub),
                        icon = Icons.Rounded.Route, accent = secondary, tag = "open_protocol_stepper", onClick = onOpenProtocolStepper
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.builder_open_row), subtitle = stringResource(R.string.builder_open_row_sub),
                        icon = Icons.Rounded.Construction, accent = secondary, tag = "open_packet_builder", onClick = onOpenPacketBuilder
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.provider_title), subtitle = stringResource(R.string.provider_row_sub),
                        icon = Icons.Rounded.Lan, accent = secondary, tag = "open_provider", onClick = onOpenProvider
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.lab_anatomiya_ustroystv), subtitle = stringResource(R.string.lab_put_paketa_cherez_asic),
                        icon = Icons.Rounded.DeveloperBoard, accent = secondary, tag = "open_device_anatomy", onClick = onOpenAnatomy
                    )
                }
            }
        }
        item(key = "practice_tools") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.practice_tools_title))
                ListGroup {
                    ListRow(
                        stringResource(R.string.main_activity_cidr_kalkulyator), subtitle = stringResource(R.string.lab_podseti_maski_diapazony),
                        icon = Icons.Rounded.Calculate, accent = tertiary, tag = "lab_cidr", onClick = onOpenCidr
                    )
                }
            }
        }
        item(key = "practice_workshop") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.workshop_title), caption = stringResource(R.string.workshop_subtitle))
                ListGroup {
                    ListRow(
                        stringResource(R.string.workshop_title), subtitle = stringResource(R.string.workshop_where),
                        icon = Icons.Rounded.EditNote, accent = primary, tag = "open_workshop", onClick = onOpenWorkshop
                    )
                }
            }
        }
    }

    if (showAiQuiz) {
        AiQuizLauncherDialog(
            uiState = uiState,
            onDismiss = { if (uiState.isGeneratingAiQuiz) onHideWork(com.warfarellen.netops.arena.work.AiTask.QUIZ); showAiQuiz = false },
            onSelectDifficulty = onSelectDifficulty,
            onStart = { f, d -> onStartAiQuiz(f, d) },
            onOpenApiSettings = { showAiQuiz = false; onOpenAiSettings() }
        )
    }
    if (showTopoMission) {
        com.warfarellen.netops.arena.ui.components.TopologyMissionLauncherDialog(
            uiState = uiState,
            onDismiss = { if (uiState.isGeneratingTopologyMission) onHideWork(com.warfarellen.netops.arena.work.AiTask.TOPOLOGY); showTopoMission = false },
            onSelectDifficulty = onSelectDifficulty,
            onStartAiMission = onStartAiTopologyChallenge,
            onStartBuiltInLab = { onStartMode(com.warfarellen.netops.arena.model.GameMode.TOPOLOGY_LAB) },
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
                androidx.compose.material3.IconButton(
                    onClick = onManagePlan,
                    modifier = Modifier.testTag("learn_manage_plan")
                ) {
                    androidx.compose.material3.Icon(Icons.Rounded.Tune, stringResource(R.string.lab_plan))
                }
            }
        )
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.learn_tab_topics)) }, modifier = Modifier.testTag("learn_tab_plan"))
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
    val fmt = SimpleDateFormat("dd.MM HH:mm", AppLanguage.current.locale)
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

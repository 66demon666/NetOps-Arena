package com.example.ui.screens

import com.example.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiCachePrefs
import com.example.model.EngineerLevel
import com.example.model.GameMode
import com.example.model.QuizDifficulty
import com.example.ui.NetOpsUiState
import com.example.ui.coach.CoachState
import com.example.ui.coach.PlanItem
import com.example.ui.coach.PlanKind
import com.example.ui.components.DifficultySelector
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.TopologyMissionLauncherDialog
import com.example.ui.components.gutter

/**
 * "Сегодня": personal plan with reasons, level ladder, weekly goal, breadth ("кругозор") and quick modes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    uiState: NetOpsUiState,
    coach: CoachState,
    onRunPlanItem: (PlanItem) -> Unit,
    onStartMode: (GameMode) -> Unit,
    onStartExam: (EngineerLevel) -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onSetWeeklyGoal: (Int) -> Unit,
    onOpenHorizon: () -> Unit,
    onAskAssistant: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onToggleTheme: () -> Unit,
    onStartAiQuiz: (String, QuizDifficulty) -> Unit,
    onClearAiQuizError: () -> Unit,
    onStartAiTopologyChallenge: (String, QuizDifficulty, Boolean) -> Unit,
    onClearTopologyMissionError: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onEnsureAiHorizon: () -> Unit = {},
    onRefreshHorizon: () -> Unit = {},
    onManagePlan: () -> Unit = {}
) {
    androidx.compose.runtime.LaunchedEffect(uiState.aiConfig.isConfigured) { onEnsureAiHorizon() }
    var showGoalDialog by remember { mutableStateOf(false) }
    var showAiQuiz by remember { mutableStateOf(false) }
    var showTopoMission by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("today_screen"),
        contentPadding = PaddingValues(bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            TabRootHeader(
                eyebrow = stringResource(R.string.today_seriya_dn, uiState.profile.callsign, uiState.profile.streakDays),
                title = stringResource(R.string.main_activity_segodnya),
                actions = {
                    IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("toggle_theme_button")) {
                        Icon(
                            if (uiState.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = stringResource(R.string.today_pereklyuchit_temu)
                        )
                    }
                    IconButton(onClick = onOpenProfile, modifier = Modifier.testTag("open_profile_pill")) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(primary.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.Person, contentDescription = stringResource(R.string.profile_profil), tint = primary, modifier = Modifier.size(20.dp)) }
                    }
                }
            )
        }

        item(key = "level") {
            LevelCard(
                coach = coach,
                xp = uiState.profile.xp,
                onStartExam = onStartExam,
                onEditGoal = { showGoalDialog = true },
                onManagePlan = onManagePlan,
                modifier = Modifier.gutter()
            )
        }

        item(key = "plan") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(title = stringResource(R.string.today_plan_na_segodnya), caption = stringResource(R.string.today_podobran_po_vashim_slabym))
                ListGroup {
                    coach.plan.forEachIndexed { i, item ->
                        if (i > 0) ListDivider()
                        PlanRow(item = item, onClick = { onRunPlanItem(item) })
                    }
                }
            }
        }

        item(key = "horizon") {
            HorizonCardView(
                coach = coach,
                onAsk = { onAskAssistant(coach.horizonCard.aiPrompt) },
                onOpenAll = onOpenHorizon,
                onRefresh = if (uiState.aiConfig.isConfigured) onRefreshHorizon else null,
                modifier = Modifier.gutter()
            )
        }

        item(key = "modes") {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(title = stringResource(R.string.today_bystrye_rezhimy), caption = stringResource(R.string.today_slozhnost_auto_podstraivaetsya_pod))
                DifficultySelector(uiState.selectedDifficulty, onSelectDifficulty, tagPrefix = "arena_diff")
                Spacer(Modifier.height(2.dp))
                ListGroup {
                    ListRow(stringResource(R.string.today_incidenty), subtitle = stringResource(R.string.today_cli_logi_i_pervoprichina), icon = Icons.Rounded.Terminal, accent = primary, badge = "x1.4", tag = "start_incident_lab", onClick = { onStartMode(GameMode.INCIDENT_LAB) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_topologii), subtitle = stringResource(R.string.today_sborka_i_nastroyka_shem), icon = Icons.Rounded.Hub, accent = primary, badge = "x1.65", tag = "start_topology_lab", onClick = { onStartMode(GameMode.TOPOLOGY_LAB) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_trassirovka), subtitle = stringResource(R.string.today_nayti_gde_lomaetsya_put), icon = Icons.AutoMirrored.Rounded.AltRoute, accent = secondary, badge = "x1.35", tag = "start_packet_path", onClick = { onStartMode(GameMode.PACKET_PATH) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_cidr_blic), subtitle = stringResource(R.string.today_podseti_i_maski), icon = Icons.Rounded.Calculate, accent = tertiary, badge = "x1.3", tag = "start_subnet_blitz", onClick = { onStartMode(GameMode.SUBNET_BLITZ) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_rfc_stek), subtitle = stringResource(R.string.today_protokoly_porty_zagolovki), icon = Icons.Rounded.School, accent = primary, badge = "x1.15", tag = "start_protocol_blitz", onClick = { onStartMode(GameMode.PROTOCOL_BLITZ) })
                    ListDivider()
                    ListRow("Hardcore Lab", subtitle = stringResource(R.string.today_senior_keysy_bez_podskazok), icon = Icons.Rounded.Bolt, accent = tertiary, badge = "x1.8", tag = "start_hardcore_lab", onClick = { onStartMode(GameMode.HARDCORE_LAB) })
                    ListDivider()
                    ListRow(stringResource(R.string.today_kviz_ot_ii), subtitle = stringResource(R.string.today_unikalnye_zadachi_po_lyuboy), icon = Icons.Rounded.Quiz, accent = secondary, badge = "x1.5", tag = "open_ai_quiz_banner", onClick = { onClearAiQuizError(); showAiQuiz = true })
                    ListDivider()
                    ListRow(stringResource(R.string.today_topologiya_po_tz_ot), subtitle = stringResource(R.string.today_proektirovanie_proveryaet_dvizhok_grafov), icon = Icons.Rounded.AutoAwesome, accent = primary, tag = "open_ai_topology_banner", onClick = { onClearTopologyMissionError(); showTopoMission = true })
                }
            }
        }
    }

    if (showGoalDialog) {
        WeeklyGoalDialog(
            current = coach.weeklyGoal,
            onDismiss = { showGoalDialog = false },
            onSave = { onSetWeeklyGoal(it); showGoalDialog = false }
        )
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
        TopologyMissionLauncherDialog(
            uiState = uiState,
            onDismiss = { showTopoMission = false },
            onSelectDifficulty = onSelectDifficulty,
            onStartAiMission = onStartAiTopologyChallenge,
            onStartBuiltInLab = { onStartMode(GameMode.TOPOLOGY_LAB) },
            onOpenApiSettings = { showTopoMission = false; onOpenAiSettings() }
        )
    }
}

@Composable
private fun LevelCard(
    coach: CoachState,
    xp: Int,
    onStartExam: (EngineerLevel) -> Unit,
    onEditGoal: () -> Unit,
    onManagePlan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("level_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Ladder Junior → Architect
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                EngineerLevel.entries.forEach { lv ->
                    val reached = lv.ordinal <= coach.skillLevel.ordinal
                    val certified = lv.ordinal <= coach.certifiedLevel.ordinal
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    when {
                                        certified -> primary
                                        reached -> primary.copy(alpha = 0.45f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            lv.titleRu,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.today_vash_uroven), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(coach.skillLevel.titleRu, style = MaterialTheme.typography.headlineMedium, color = primary)
                    Text(
                        if (coach.certifiedLevel == coach.skillLevel) stringResource(R.string.today_podtverzhden_ekzamenom)
                        else stringResource(R.string.today_podtverzhden, coach.certifiedLevel.titleRu),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.today_reyting, coach.globalRating.toInt()), style = MaterialTheme.typography.labelMedium)
                    Text("$xp XP", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.AssistChip(
                        onClick = onManagePlan,
                        label = { Text(coach.specialization.titleRu, maxLines = 1) },
                        modifier = Modifier.testTag("today_specialization")
                    )
                }
            }
            coach.skillLevel.next?.let { next ->
                LinearProgressIndicator(
                    progress = { coach.levelProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp)),
                    color = primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                Text(
                    stringResource(R.string.today_do, next.titleRu, (coach.levelProgress * 100).toInt(), next.descriptionRu),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            coach.examAvailable?.let { lv ->
                Button(
                    onClick = { onStartExam(lv) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("start_level_exam"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.today_sdat_ekzamen_na, lv.titleRu))
                }
            }
            // Weekly goal
            Surface(
                onClick = onEditGoal,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.testTag("weekly_goal")
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.today_cel_nedeli_zadach, coach.weeklyDone, coach.weeklyGoal),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (coach.weeklyDone.toFloat() / coach.weeklyGoal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(99.dp)),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.manual_izm), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private fun planIcon(kind: PlanKind): ImageVector = when (kind) {
    PlanKind.DAILY -> Icons.Rounded.LocalFireDepartment
    PlanKind.WEAK_TOPIC -> Icons.Rounded.TrendingDown
    PlanKind.REVIEW -> Icons.Rounded.Refresh
    PlanKind.NEW_AREA -> Icons.Rounded.Explore
    PlanKind.EXAM -> Icons.Rounded.WorkspacePremium
    PlanKind.LIVE -> Icons.Rounded.AutoAwesome
    PlanKind.HORIZON -> Icons.Rounded.School
}

@Composable
private fun PlanRow(item: PlanItem, onClick: () -> Unit) {
    val accent = when (item.kind) {
        PlanKind.WEAK_TOPIC -> MaterialTheme.colorScheme.error
        PlanKind.EXAM -> MaterialTheme.colorScheme.tertiary
        PlanKind.NEW_AREA, PlanKind.HORIZON -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }
    ListRow(
        title = item.title,
        subtitle = "${item.subtitle}\n${item.reason}",
        icon = if (item.done) Icons.Rounded.CheckCircle else planIcon(item.kind),
        accent = if (item.done) MaterialTheme.colorScheme.secondary else accent,
        tag = "plan_${item.id}",
        onClick = onClick
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HorizonCardView(
    coach: CoachState,
    onAsk: () -> Unit,
    onOpenAll: () -> Unit,
    onRefresh: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val card = coach.horizonCard
    val accent = MaterialTheme.colorScheme.secondary
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("horizon_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Explore, contentDescription = null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (coach.horizonFromAi) stringResource(R.string.today_krugozor_dnya_podobran_ii) else stringResource(R.string.today_krugozor_dnya),
                    style = MaterialTheme.typography.titleSmall, color = accent, modifier = Modifier.weight(1f)
                )
                MonoBadge(text = stringResource(R.string.today_ohvat, coach.breadthPercent), accent = accent)
                if (onRefresh != null) {
                    if (coach.horizonLoading) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.padding(start = 8.dp).size(18.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.testTag("horizon_refresh")) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.today_podobrat_druguyu_oblast))
                        }
                    }
                }
            }
            Text(card.area.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(card.title, style = MaterialTheme.typography.titleLarge)
            Text(card.summary, style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.today_zachem_inzheneru, card.whyItMatters),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (coach.untouchedAreas.isNotEmpty()) {
                Text(stringResource(R.string.today_esche_ne_praktikovalis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    coach.untouchedAreas.forEach { MonoBadge(text = it, accent = MaterialTheme.colorScheme.tertiary) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAsk, modifier = Modifier.testTag("horizon_ask_ai")) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.today_razobrat_s_ii))
                }
                OutlinedButton(onClick = onOpenAll, modifier = Modifier.testTag("horizon_open_all")) { Text(stringResource(R.string.today_vse_oblasti)) }
            }
        }
    }
}

@Composable
private fun WeeklyGoalDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var value by remember { mutableFloatStateOf(current.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.today_cel_na_nedelyu)) },
        text = {
            Column {
                Text(stringResource(R.string.today_zadach, value.toInt()), style = MaterialTheme.typography.headlineSmall)
                Slider(value = value, onValueChange = { value = it }, valueRange = 10f..200f, steps = 18)
                Text(
                    stringResource(R.string.today_okolo_zadach_v_den, (value / 7).toInt().coerceAtLeast(1)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value.toInt()) }) { Text(stringResource(R.string.device_anatomy_sohranit)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
    )
}

/** "Кругозор": all horizon cards with an AI deep-dive each. */
@Composable
fun HorizonScreen(
    coach: CoachState,
    onAsk: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onClose: () -> Unit
) {
    androidx.activity.compose.BackHandler { onClose() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars)
        ) {
            com.example.ui.components.ScreenTopBar(
                title = stringResource(R.string.today_krugozor),
                subtitle = stringResource(R.string.today_smezhnye_oblasti_kotorye_delayut),
                onBack = onClose,
                backTag = "horizon_back"
            )
            val cards = com.example.data.content.HorizonBank.cards
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        stringResource(R.string.today_ohvat_uchebnyh_oblastey_vyberite, coach.breadthPercent),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                cards.groupBy { it.area }.forEach { (area, list) ->
                    item(key = "area_$area") {
                        Text(area, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    }
                    list.forEach { card ->
                        item(key = card.id) {
                            com.example.ui.components.PlainCard {
                                Text(card.title, style = MaterialTheme.typography.titleSmall)
                                Text(card.summary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    card.whyItMatters,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SuggestionChip(onClick = { onAsk(card.aiPrompt) }, label = { Text(stringResource(R.string.today_razobrat_s_ii)) })
                                    card.relatedTopicId?.let { tid ->
                                        SuggestionChip(onClick = { onOpenTopic(tid) }, label = { Text(stringResource(R.string.today_svyazannaya_tema)) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

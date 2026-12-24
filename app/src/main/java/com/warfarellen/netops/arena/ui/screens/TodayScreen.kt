package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.R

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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Headphones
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
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.coach.CoachState
import com.warfarellen.netops.arena.ui.coach.PlanItem
import com.warfarellen.netops.arena.ui.coach.PlanKind
import com.warfarellen.netops.arena.ui.components.DifficultySelector
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MonoBadge
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.TabRootHeader
import com.warfarellen.netops.arena.ui.components.TopologyMissionLauncherDialog
import com.warfarellen.netops.arena.ui.components.gutter

/**
 * "Сегодня": level, the personal plan (with reasons), in-card warm-up exercises and the daily horizon card.
 * Individual practice modes live in the Lab tab; the plan picks them for the player.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    uiState: NetOpsUiState,
    coach: CoachState,
    onRunPlanItem: (PlanItem) -> Unit,
    onStartExam: (EngineerLevel) -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onSetWeeklyGoal: (Int) -> Unit,
    onOpenHorizon: () -> Unit,
    onAskAssistant: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onToggleTheme: () -> Unit,
    subnetEngine: com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract,
    onOpenTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
    onEnsureAiHorizon: () -> Unit = {},
    onRefreshHorizon: () -> Unit = {},
    onManagePlan: () -> Unit = {},
    /** Reads theory of the plan aloud for the given number of minutes. */
    onListen: (Int) -> Unit = {}
) {
    androidx.compose.runtime.LaunchedEffect(uiState.aiConfig.isConfigured) { onEnsureAiHorizon() }
    var showGoalDialog by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showWelcome by remember {
        mutableStateOf(!ctx.getSharedPreferences("netops_ui", android.content.Context.MODE_PRIVATE).getBoolean("welcome_seen", false))
    }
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
        if (showWelcome) {
            item(key = "welcome") {
                WelcomeCard(onDismiss = {
                    ctx.getSharedPreferences("netops_ui", android.content.Context.MODE_PRIVATE)
                        .edit().putBoolean("welcome_seen", true).apply()
                    showWelcome = false
                }, modifier = Modifier.gutter())
            }
        }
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

        // Daily duty with AI is generated before it opens; every other plan item opens at once.
        fun isPreparing(item: PlanItem) = item.kind == PlanKind.DAILY && uiState.isGeneratingAiQuiz
        val hero = coach.plan.firstOrNull { !it.done } ?: coach.plan.firstOrNull()
        val rest = coach.plan.filter { it !== hero }
        if (hero != null) {
            item(key = "continue") {
                ContinueCard(item = hero, busy = isPreparing(hero), onClick = { onRunPlanItem(hero) }, modifier = Modifier.gutter())
            }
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
        if (rest.isNotEmpty()) {
            item(key = "plan") {
                Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(title = stringResource(R.string.today_more_today))
                    ListGroup {
                        rest.forEachIndexed { i, item ->
                            if (i > 0) ListDivider()
                            PlanRow(item = item, busy = isPreparing(item), onClick = { onRunPlanItem(item) })
                        }
                    }
                }
            }
        }
        item(key = "podcast") { ListenOnTheGoCard(onListen, Modifier.gutter()) }
        item(key = "horizon") {
            HorizonCardView(
                coach = coach,
                onAsk = { onAskAssistant(coach.horizonCard.aiPrompt) },
                onOpenAll = onOpenHorizon,
                onRefresh = if (uiState.aiConfig.isConfigured) onRefreshHorizon else null,
                modifier = Modifier.gutter()
            )
        }
    }

    if (showGoalDialog) {
        WeeklyGoalDialog(
            current = coach.weeklyGoal,
            onDismiss = { showGoalDialog = false },
            onSave = { onSetWeeklyGoal(it); showGoalDialog = false }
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
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(coach.skillLevel.titleRu, style = MaterialTheme.typography.titleMedium, color = primary, modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.today_reyting, coach.globalRating.toInt()) + " · $xp XP",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (coach.skillLevel.next != null) {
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
            }
            coach.examAvailable?.let { lv ->
                Button(
                    onClick = { onStartExam(lv) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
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
                }
            }
        }
    }
}

/** Three-line orientation shown once on first launch. */
@Composable
private fun WelcomeCard(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("welcome_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.welcome_today), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.welcome_learn), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.welcome_practice), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.welcome_ai), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("welcome_dismiss")) {
                Text(stringResource(R.string.welcome_ok))
            }
        }
    }
}

/** The single dominant action of the day. */
@Composable
private fun ContinueCard(item: PlanItem, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("today_continue"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primary
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.today_continue),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(item.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimary)
            Text(item.reason.ifBlank { item.subtitle }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onClick,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("plan_${item.id}"),
                shape = RoundedCornerShape(14.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onPrimary,
                    contentColor = MaterialTheme.colorScheme.primary,
                    disabledContainerColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                com.warfarellen.netops.arena.ui.components.BusyButtonIcon(busy)
                Text(stringResource(if (busy) R.string.progress_quiz else R.string.today_start))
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
private fun PlanRow(item: PlanItem, busy: Boolean, onClick: () -> Unit) {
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
        enabled = !busy,
        trailing = if (busy) ({ com.warfarellen.netops.arena.ui.components.BusySpinner() }) else null,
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
            com.warfarellen.netops.arena.ui.components.RateResult(card.id)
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
    onClose: () -> Unit,
    /** Cards a model wrote, the newest first. */
    written: List<com.warfarellen.netops.arena.data.content.HorizonCard> = emptyList()
) {
    androidx.activity.compose.BackHandler { onClose() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars)
        ) {
            com.warfarellen.netops.arena.ui.components.ScreenTopBar(
                title = stringResource(R.string.today_krugozor),
                subtitle = stringResource(R.string.today_smezhnye_oblasti_kotorye_delayut),
                onBack = onClose,
                backTag = "horizon_back",
                actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.LESSON) }
            )
            val cards = com.warfarellen.netops.arena.data.content.HorizonBank.cards
            val aiTitle = stringResource(R.string.archive_horizon)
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
                val fromAi = written.takeIf { it.isNotEmpty() }?.let { listOf(aiTitle to it) }.orEmpty()
                (fromAi + cards.groupBy { it.area }.toList()).forEach { (area, list) ->
                    item(key = "area_$area") {
                        Text(area, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    }
                    list.forEach { card ->
                        item(key = card.id) {
                            com.warfarellen.netops.arena.ui.components.PlainCard {
                                Text(card.title, style = MaterialTheme.typography.titleSmall)
                                Text(card.summary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    card.whyItMatters,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                com.warfarellen.netops.arena.ui.components.RateResult(card.id)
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

/** Unread lessons of the plan read aloud for the chosen time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListenOnTheGoCard(onListen: (Int) -> Unit, modifier: Modifier = Modifier) {
    ListGroup(modifier.testTag("podcast_card")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.podcast_commute_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.podcast_commute_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 20, 30, 45).forEach { minutes ->
                    androidx.compose.material3.AssistChip(
                        onClick = { onListen(minutes) },
                        label = { Text(stringResource(R.string.podcast_minutes, minutes)) },
                        modifier = Modifier.testTag("podcast_start_$minutes")
                    )
                }
            }
        }
    }
}

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Topic
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.AboutCard
import com.warfarellen.netops.arena.ui.components.AiCacheSettingsCard
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard
import com.warfarellen.netops.arena.ui.components.BlueprintScreenHeader
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.SkillRadarChart

/** Index of the "Settings" tab, for opening the profile right on it. */
const val PROFILE_SETTINGS_SECTION = 2

@Composable
fun ProfileScreen(
    uiState: NetOpsUiState,
    onUpdateCallsign: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onResetProgress: () -> Unit,
    onOpenRecommendedTopic: (String) -> Unit = {},
    onSaveAiCachePrefs: (AiCachePrefs) -> Unit = {},
    onClearAiCache: () -> Unit = {},
    onOpenQuestionBank: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenAiUsage: () -> Unit = {},
    achievements: List<com.warfarellen.netops.arena.ui.coach.AchievementUi> = emptyList(),
    aboutMe: String = "",
    onSaveAboutMe: (String) -> Unit = {},
    specializationGuess: com.warfarellen.netops.arena.model.SpecializationGuess? = null,
    autoSpecialization: Boolean = false,
    onSetAutoSpecialization: (Boolean) -> Unit = {},
    onApplySpecializationGuess: () -> Unit = {},
    backupCard: (@Composable () -> Unit)? = null,
    careerCard: (@Composable () -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    initialSection: Int = 0,
    modifier: Modifier = Modifier
) {
    if (onClose != null) {
        BackHandler { onClose() }
    }

    var showEditCallsign by remember { mutableStateOf(false) }
    var section by androidx.compose.runtime.saveable.rememberSaveable(initialSection) { mutableStateOf(initialSection) }
    var showResetDialog by remember { mutableStateOf(false) }

    val profile = uiState.profile
    val rank = uiState.rank
    val levelSpan = (rank.nextLevelXp - rank.minXp).coerceAtLeast(1)
    val levelProgress = ((profile.xp - rank.minXp).toFloat() / levelSpan).coerceIn(0f, 1f)
    val accuracy = if (profile.totalSolved > 0) (profile.totalCorrect * 100) / profile.totalSolved else 0

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .then(if (onClose != null) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (onClose != null) {
                BlueprintScreenHeader(
                    eyebrow = stringResource(R.string.profile_telemetriya_i_kompetencii),
                    title = stringResource(R.string.profile_profil),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    leadingAction = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("profile_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.net_ops_kit_nazad))
                        }
                    },
                    trailingActions = { com.warfarellen.netops.arena.ui.components.AskAiButton() }
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "profile_hero", contentType = "hero") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = stringResource(R.string.profile_avatar_inzhenera),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = profile.callsign,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(
                                            onClick = { showEditCallsign = true },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.profile_izmenit_pozyvnoy),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.profile_ur_xp, rank.level, rank.titleRu, profile.xp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { levelProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.profile_do_sleduyuschego_ranga_xp, (rank.nextLevelXp - profile.xp).coerceAtLeast(0)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // KPI Trio
                item(key = "profile_kpis", contentType = "kpis") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileStatBox(stringResource(R.string.profile_tochnost), "$accuracy%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        ProfileStatBox(stringResource(R.string.profile_kombo), "x${profile.bestCombo}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                        ProfileStatBox(stringResource(R.string.profile_seriya), stringResource(R.string.profile_dn, profile.streakDays), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    }
                }

                item(key = "profile_sections", contentType = "sections") {
                    val labels = listOf(
                        stringResource(R.string.profile_sec_progress),
                        stringResource(R.string.profile_sec_achievements),
                        stringResource(R.string.profile_sec_settings)
                    )
                    androidx.compose.material3.PrimaryTabRow(
                        selectedTabIndex = section,
                        containerColor = MaterialTheme.colorScheme.background
                    ) {
                        labels.forEachIndexed { idx, label ->
                            androidx.compose.material3.Tab(
                                selected = section == idx,
                                onClick = { section = idx },
                                text = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("profile_section_$idx")
                            )
                        }
                    }
                }

                if (section == PROFILE_SETTINGS_SECTION) {
                item(key = "profile_ai_models", contentType = "ai_models") {
                    ListGroup {
                        ListRow(
                            stringResource(R.string.ai_settings_title),
                            subtitle = if (uiState.aiConfig.isConfigured) stringResource(R.string.ai_settings_summary, uiState.aiConfig.displayModelLabel) else stringResource(R.string.ai_settings_not_set),
                            icon = Icons.Rounded.AutoAwesome,
                            accent = MaterialTheme.colorScheme.secondary,
                            tag = "profile_ai_models",
                            onClick = onOpenAiSettings
                        )
                        ListDivider()
                        ListRow(
                            stringResource(R.string.ai_usage_title),
                            subtitle = stringResource(R.string.ai_usage_subtitle),
                            icon = Icons.Rounded.Payments,
                            accent = MaterialTheme.colorScheme.secondary,
                            tag = "profile_ai_usage",
                            onClick = onOpenAiUsage
                        )
                    }
                }
                }

                if (section == PROFILE_SETTINGS_SECTION) {
                item(key = "profile_about_me", contentType = "about") {
                    var draft by remember(aboutMe) { mutableStateOf(aboutMe) }
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_about_title),
                        subtitle = stringResource(R.string.profile_about_subtitle),
                        badgeText = if (aboutMe.isBlank()) "—" else "${aboutMe.length}",
                        icon = Icons.Rounded.Person,
                        initiallyExpanded = aboutMe.isBlank(),
                        testTag = "profile_about_collapsible"
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(com.warfarellen.netops.arena.data.ai.AiConfigStore.MAX_ABOUT_ME) },
                            modifier = Modifier.fillMaxWidth().testTag("profile_about_field"),
                            minLines = 3,
                            maxLines = 8,
                            placeholder = { Text(stringResource(R.string.profile_about_hint), style = MaterialTheme.typography.bodySmall) }
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (draft.trim() == aboutMe.trim() && aboutMe.isNotBlank()) stringResource(R.string.profile_about_saved) else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onSaveAboutMe(draft) },
                                enabled = draft.trim() != aboutMe.trim(),
                                modifier = Modifier.testTag("profile_about_save")
                            ) { Text(stringResource(R.string.profile_about_save)) }
                        }
                    }
                }
                }

                if (section == PROFILE_SETTINGS_SECTION) {
                item(key = "profile_specialization", contentType = "specialization") {
                    val current = com.warfarellen.netops.arena.model.Specialization.fromName(profile.specialization)
                    val guess = specializationGuess
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_spec_title),
                        subtitle = stringResource(R.string.profile_spec_current, current.titleRu),
                        badgeText = if (autoSpecialization) "AUTO" else current.titleRu.take(10),
                        icon = Icons.Rounded.Radar,
                        initiallyExpanded = false,
                        testTag = "profile_spec_collapsible"
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (guess != null) {
                                Text(
                                    text = if (guess.specialization == com.warfarellen.netops.arena.model.Specialization.GENERALIST) stringResource(R.string.profile_spec_guess_none)
                                    else stringResource(R.string.profile_spec_guess, guess.specialization.titleRu),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                guess.reasons.forEach {
                                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                guess.scores.entries.sortedByDescending { it.value }.forEach { (spec, score) ->
                                    Text(spec.titleRu, style = MaterialTheme.typography.labelSmall)
                                    LinearProgressIndicator(
                                        progress = { score / 100f },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        strokeCap = StrokeCap.Round
                                    )
                                }
                                if (guess.hasEnoughData && guess.specialization != current && !autoSpecialization) {
                                    OutlinedButton(
                                        onClick = onApplySpecializationGuess,
                                        modifier = Modifier.fillMaxWidth().testTag("profile_spec_apply")
                                    ) { Text(stringResource(R.string.profile_spec_apply) + ": " + guess.specialization.titleRu) }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.profile_spec_auto), style = MaterialTheme.typography.bodyMedium)
                                    Text(stringResource(R.string.profile_spec_auto_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = autoSpecialization,
                                    onCheckedChange = onSetAutoSpecialization,
                                    modifier = Modifier.testTag("profile_spec_auto_switch")
                                )
                            }
                        }
                    }
                }
                }

                // Deepened Engineering Competency Assessment
                if (section == 0) {
                item(key = "profile_competency_assessment", contentType = "competency") {
                    val comp = uiState.competencyProfile
                    val indexAccent = when {
                        comp.overallIndex >= 65 -> MaterialTheme.colorScheme.secondary
                        comp.overallIndex >= 35 -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_competency_card"),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.profile_indeks_inzhenernyh_kompetenciy),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = comp.readinessTierRu,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = indexAccent
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, indexAccent.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "${comp.overallIndex}/100",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = indexAccent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProfileStatBox(stringResource(R.string.profile_vzvesh_tochn), "${comp.weightedAccuracyPercent}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                                ProfileStatBox(stringResource(R.string.profile_sm_2_pamyat), "${comp.retentionScorePercent}%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                                ProfileStatBox("L3 Senior", "${comp.seniorChallengeSuccessPercent}%", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                                ProfileStatBox(stringResource(R.string.profile_ohvat_tem), "${comp.topicCoveragePercent}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            }

                            Text(
                                text = comp.diagnosticSummaryRu,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val recId = comp.recommendedTopicId
                            val recTitle = comp.recommendedTopicTitle
                            if (!recId.isNullOrBlank() && !recTitle.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { onOpenRecommendedTopic(recId) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("profile_recommended_topic_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.profile_zakryt_probel, recTitle))
                                }
                            }
                        }
                    }
                }
                }

                // Dual-Mode Radar Chart (4 Engineering Axes / Domain Mastery)
                if (section == 0) {
                item(key = "profile_radar", contentType = "radar") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_radar_kompetenciy_i_domenov),
                        subtitle = stringResource(R.string.profile_4_inzhenernyh_osi_i),
                        badgeText = "${uiState.competencyProfile.overallIndex}/100",
                        icon = Icons.Rounded.Radar,
                        initiallyExpanded = false,
                        testTag = "profile_radar_collapsible"
                    ) {
                        SkillRadarChart(
                            masteryList = uiState.domainMastery,
                            competencyProfile = uiState.competencyProfile
                        )
                    }
                }
                }

                // Strong & Weak Topics Summary
                if (section == 0) {
                item(key = "profile_topics_analysis", contentType = "analysis") {
                    val strong = uiState.topicMastery.filter { it.health == com.warfarellen.netops.arena.model.TopicHealth.STRONG }
                    val weak = uiState.topicMastery.filter {
                        it.health == com.warfarellen.netops.arena.model.TopicHealth.WEAK || it.health == com.warfarellen.netops.arena.model.TopicHealth.REVIEW_DUE
                    }
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_analiz_tem),
                        subtitle = stringResource(R.string.profile_silnye_zony_i_temy),
                        badgeText = "✓${strong.size} • !${weak.size}",
                        icon = Icons.Rounded.Topic,
                        initiallyExpanded = false,
                        testTag = "profile_topics_collapsible"
                    ) {
                        Text(
                            text = stringResource(R.string.profile_silnye, strong.size) +
                                if (strong.isEmpty()) stringResource(R.string.profile_poka_ne_zafiksirovany)
                                else strong.joinToString { "${it.topic.shortLabel} (${it.accuracyPercent}%)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = stringResource(R.string.profile_povtorit, weak.size) +
                                if (weak.isEmpty()) stringResource(R.string.profile_kritichnyh_probelov_net)
                                else weak.joinToString { "${it.topic.shortLabel} (${it.accuracyPercent}%)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (weak.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                }

                if (section == 1) careerCard?.let { card -> item(key = "profile_career", contentType = "career") { card() } }

                // Achievements (data-driven, with progress)
                if (section == 1) {
                item(key = "profile_achievements", contentType = "achievements") {
                    val unlockedCount = achievements.count { it.unlocked }
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_dostizheniya),
                        subtitle = stringResource(R.string.profile_inzhenernye_vehi_smeny),
                        badgeText = "$unlockedCount/${achievements.size}",
                        icon = Icons.Rounded.EmojiEvents,
                        initiallyExpanded = false,
                        testTag = "profile_achievements_collapsible"
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Unlocked first, then the closest to unlocking.
                            achievements.sortedWith(compareByDescending<com.warfarellen.netops.arena.ui.coach.AchievementUi> { it.unlocked }.thenByDescending { it.progress })
                                .forEach { a ->
                                    AchievementRow(
                                        title = stringResource(a.titleRes),
                                        subtitle = stringResource(a.descriptionRes, a.target),
                                        unlocked = a.unlocked,
                                        icon = achievementIcon(a.kind),
                                        progress = a.progress,
                                        progressLabel = stringResource(R.string.profile_ach_progress, a.current.coerceAtMost(a.target), a.target)
                                    )
                                }
                        }
                    }
                }
                }

                // Recent Sessions
                if (uiState.recentSessions.isNotEmpty()) {
                if (section == 0) {
                    item(key = "profile_recent_sessions", contentType = "recent_session") {
                        BlueprintCollapsibleCard(
                            title = stringResource(R.string.profile_poslednie_smeny),
                            subtitle = stringResource(R.string.profile_istoriya_zavershennyh_trenirovok),
                            badgeText = "${uiState.recentSessions.size}",
                            icon = Icons.Rounded.History,
                            initiallyExpanded = false,
                            testTag = "profile_recent_collapsible"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                uiState.recentSessions.take(6).forEach { s ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(s.domainLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(
                                                    text = stringResource(R.string.profile_s, s.modeName, s.correctCount, s.totalCount, s.durationSec),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (s.xpEarned > 0) Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = "+${s.xpEarned} XP",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }

                // Appearance & Material You 3
                if (section == PROFILE_SETTINGS_SECTION) {
                item(key = "profile_appearance", contentType = "appearance") {
                    BlueprintCollapsibleCard(
                        title = stringResource(R.string.profile_oformlenie_material_you_3),
                        subtitle = stringResource(R.string.profile_tema_interfeysa_i_palitra),
                        badgeText = if (uiState.isDarkTheme) stringResource(R.string.profile_temnaya) else stringResource(R.string.profile_svetlaya),
                        icon = Icons.Rounded.Palette,
                        initiallyExpanded = false,
                        testTag = "profile_appearance_collapsible"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.profile_temnaya_tema_noc), style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = uiState.isDarkTheme,
                                onCheckedChange = { onToggleTheme() },
                                modifier = Modifier.testTag("profile_dark_theme_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.profile_dinamicheskie_cveta_oboev), style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = uiState.useDynamicColor,
                                onCheckedChange = onToggleDynamicColor,
                                modifier = Modifier.testTag("profile_dynamic_color_switch")
                            )
                        }
                    }
                }
                }

                if (section == PROFILE_SETTINGS_SECTION && backupCard != null) {
                    item(key = "profile_backup", contentType = "backup") { backupCard() }
                }

                if (section == PROFILE_SETTINGS_SECTION) {
                    item(key = "profile_about_app", contentType = "about_app") { AboutCard() }
                }

                if (section == PROFILE_SETTINGS_SECTION) {
                item(key = "profile_reset", contentType = "reset") {
                    OutlinedButton(
                        onClick = { showResetDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reset_progress_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.profile_sbrosit_lokalnyy_progress))
                    }
                }
                }

                item(key = "profile_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
            }
        }
    }

    if (showEditCallsign) {
        var callsignInput by remember { mutableStateOf(profile.callsign) }
        AlertDialog(
            onDismissRequest = { showEditCallsign = false },
            title = { Text(stringResource(R.string.profile_pozyvnoy_inzhenera)) },
            text = {
                OutlinedTextField(
                    value = callsignInput,
                    onValueChange = { callsignInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.profile_callsign_nik)) }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateCallsign(callsignInput)
                    showEditCallsign = false
                }) {
                    Text(stringResource(R.string.device_anatomy_sohranit))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditCallsign = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.profile_sbrosit_statistiku)) },
            text = { Text(stringResource(R.string.profile_budut_ochischeny_xp_istoriya)) },
            confirmButton = {
                Button(
                    onClick = {
                        onResetProgress()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.profile_sbrosit))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) }
            }
        )
    }
}

@Composable
private fun ProfileStatBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun achievementIcon(kind: com.warfarellen.netops.arena.ui.coach.AchievementKind): ImageVector = when (kind) {
    com.warfarellen.netops.arena.ui.coach.AchievementKind.PRACTICE -> Icons.Rounded.Verified
    com.warfarellen.netops.arena.ui.coach.AchievementKind.ACCURACY -> Icons.Rounded.Bolt
    com.warfarellen.netops.arena.ui.coach.AchievementKind.STREAK -> Icons.Rounded.LocalFireDepartment
    com.warfarellen.netops.arena.ui.coach.AchievementKind.LEARNING -> Icons.Rounded.Topic
    com.warfarellen.netops.arena.ui.coach.AchievementKind.LEVEL -> Icons.Rounded.Shield
    com.warfarellen.netops.arena.ui.coach.AchievementKind.BREADTH -> Icons.Rounded.Radar
    com.warfarellen.netops.arena.ui.coach.AchievementKind.CRAFT -> Icons.Rounded.EmojiEvents
}

@Composable
private fun AchievementRow(
    title: String,
    subtitle: String,
    unlocked: Boolean,
    icon: ImageVector,
    progress: Float = if (unlocked) 1f else 0f,
    progressLabel: String = ""
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (unlocked) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (unlocked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!unlocked && progress > 0f) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (unlocked) "OK" else progressLabel.ifBlank { "LOCK" },
                style = MaterialTheme.typography.labelSmall,
                color = if (unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

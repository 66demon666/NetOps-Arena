@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.ui.coach.CoachState
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.CliTerminalBox
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MonoBadge
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle

/**
 * Topic page: lesson(s) first, then practice at the right level, then AI mentoring — and every piece
 * can be edited by hand, generated/improved by AI, or rolled back through history.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicScreen(
    topic: TopicMasteryState,
    articles: List<ManualArticle>,
    coach: CoachState,
    aiConfigured: Boolean,
    onBack: () -> Unit,
    onPractice: (EngineerLevel?) -> Unit,
    onAiQuiz: () -> Unit,
    onLiveIncident: () -> Unit,
    onOpenPacketLab: (String) -> Unit,
    onAsk: (String) -> Unit,
    onEditArticle: (ManualArticle?) -> Unit,
    onOpenArticle: (String) -> Unit = {},
    onArticleHistory: (ManualArticle) -> Unit,
    onEditTopic: () -> Unit,
    onTopicHistory: () -> Unit,
    topicTaskCount: Int = topic.totalQuestions,
    hasOfflineTasks: Boolean = false,
    onGenerateTasks: (withLesson: Boolean, startAfter: Boolean) -> Unit = { _, _ -> },
    onDeepenLesson: (ManualArticle) -> Unit = {},
    course: com.warfarellen.netops.arena.ui.coach.TopicCourse = com.warfarellen.netops.arena.ui.coach.TopicCourse(topic.topic.id, emptyList()),
    onOpenStep: (com.warfarellen.netops.arena.ui.coach.CourseStep) -> Unit = {},
    isGeneratingQuiz: Boolean = false,
    quizError: String? = null,
    onListen: () -> Unit = {}
) {
    val gen = coach.topicGen.takeIf { it.topicId == topic.topic.id }
    BackHandler { onBack() }
    val t = topic.topic
    // The button that started the running generation shows the spinner; the status line above names the stage.
    var startedBy by androidx.compose.runtime.saveable.rememberSaveable(t.id) { mutableStateOf("") }
    fun isBusy(action: String) = gen?.isRunning == true && startedBy == action
    var quizAsked by androidx.compose.runtime.saveable.rememberSaveable(t.id) { mutableStateOf(false) }
    val skill = coach.skills[t.id]
    var menuOpen by remember { mutableStateOf(false) }
    var topicTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    val theory = articles.filter { it.section != ManualSection.GUIDE }
    val guides = articles.filter { it.section == ManualSection.GUIDE }
    val hasCourse = course.steps.isNotEmpty()
    var showArticles by androidx.compose.runtime.saveable.rememberSaveable(t.id) { mutableStateOf(!hasCourse) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            ScreenTopBar(
                title = t.titleRu,
                subtitle = stringResource(R.string.topic_uroven, t.categoryTitle, t.tier),
                onBack = onBack,
                backTag = "topic_back"
            ) {
                com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.LESSON, com.warfarellen.netops.arena.data.ai.AiActivity.QUIZ)
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("topic_menu")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.topic_deystviya_s_temoy))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.curriculum_manager_izmenit_temu)) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = { menuOpen = false; onEditTopic() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.topic_uluchshit_opisanie_s_ii)) },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                            onClick = {
                                menuOpen = false
                                onAsk(AppText.get(R.string.topic_predlozhi_uluchshennoe_opisanie_temy, t.titleRu, t.id))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.topic_istoriya_izmeneniy)) },
                            leadingIcon = { Icon(Icons.Rounded.History, null) },
                            onClick = { menuOpen = false; onTopicHistory() }
                        )
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.testTag("topic_screen")
            ) {
                item(key = "about") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t.descriptionRu, style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MonoBadge(text = skill?.level?.titleRu ?: stringResource(R.string.topic_ne_nachato))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (skill != null && skill.answered > 0) stringResource(R.string.topic_verno_iz_reyting, skill.correct, skill.answered, skill.rating.toInt())
                                else stringResource(R.string.topic_keysov_v_banke, topic.totalQuestions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (topic.totalQuestions > 0 && topic.attempts > 0) {
                            LinearProgressIndicator(
                                progress = { topic.masteredQuestions.toFloat() / topic.totalQuestions },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(99.dp)),
                                strokeCap = StrokeCap.Round,
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                        }
                    }
                }

                gen?.message?.let { msg ->
                    item(key = "gen_status") {
                        InfoNote(
                            text = msg,
                            accent = if (gen.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                            icon = if (gen.isRunning) null else Icons.Rounded.AutoAwesome,
                            trailing = if (gen.isRunning) ({
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            }) else null,
                            modifier = Modifier.testTag("topic_gen_status")
                        )
                    }
                }
                item(key = "topic_tabs") {
                    val labels = listOf(
                        stringResource(R.string.topic_tab_theory),
                        stringResource(R.string.topic_tab_practice),
                        stringResource(R.string.topic_tab_ai)
                    )
                    androidx.compose.material3.PrimaryTabRow(
                        selectedTabIndex = topicTab,
                        containerColor = MaterialTheme.colorScheme.background
                    ) {
                        labels.forEachIndexed { idx, label ->
                            androidx.compose.material3.Tab(
                                selected = topicTab == idx,
                                onClick = { topicTab = idx },
                                text = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("topic_tab_$idx")
                            )
                        }
                    }
                }
                if (topicTab == 0) {
                if (course.steps.isNotEmpty()) {
                    item(key = "course") {
                        CourseBlock(course = course, onOpenStep = onOpenStep, onListen = onListen)
                    }
                }
                item(key = "theory_title") {
                    if (hasCourse) {
                        ListGroup {
                            ListRow(
                                stringResource(R.string.topic_polnye_teksty_i_pravka, theory.size),
                                subtitle = stringResource(R.string.topic_polnye_teksty_caption),
                                icon = if (showArticles) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                tag = "topic_toggle_articles",
                                onClick = { showArticles = !showArticles }
                            )
                        }
                    } else {
                        SectionTitle(
                            title = stringResource(R.string.topic_1_teoriya),
                            caption = if (theory.isEmpty()) stringResource(R.string.topic_uroka_poka_net_dobavte)
                            else stringResource(R.string.topic_spravochnyy_vid_redaktirovanie_i),
                            actionLabel = stringResource(R.string.topic_urok),
                            actionTag = "topic_add_lesson",
                            onAction = { onEditArticle(null) }
                        )
                    }
                }
                if (theory.isEmpty()) {
                    item(key = "theory_empty") {
                        InfoNote(
                            text = if (aiConfigured) stringResource(R.string.topic_ii_napishet_urok_teoriya)
                            else stringResource(R.string.topic_dobavte_urok_vruchnuyu_ili),
                            icon = Icons.Rounded.AutoAwesome,
                            onClick = if (aiConfigured && gen?.isRunning != true) ({ startedBy = "lesson"; onGenerateTasks(true, false) }) else null,
                            trailing = if (isBusy("lesson")) ({ BusySpinner() }) else if (aiConfigured) ({ Text(stringResource(R.string.topic_urok_zadachi), color = MaterialTheme.colorScheme.primary) }) else null,
                            modifier = Modifier.testTag("topic_generate_lesson_tasks")
                        )
                    }
                }
                if (showArticles) theory.forEach { art ->
                    item(key = "art_${art.id}") {
                        LessonCard(
                            article = art,
                            onOpen = { onOpenArticle(art.id) },
                            onEdit = { onEditArticle(art) },
                            onHistory = { onArticleHistory(art) },
                            onImproveWithAi = {
                                onAsk(AppText.get(R.string.topic_chto_v_uroke_tema, art.title, t.id))
                            },
                            onDeepen = if (aiConfigured && gen?.isRunning != true) ({ startedBy = "deepen_${art.id}"; onDeepenLesson(art) }) else null,
                            isDeepening = isBusy("deepen_${art.id}")
                        )
                    }
                }
                if (hasCourse && showArticles) {
                    item(key = "add_lesson") {
                        androidx.compose.material3.TextButton(
                            onClick = { onEditArticle(null) },
                            modifier = Modifier.testTag("topic_add_lesson")
                        ) { Text(stringResource(R.string.topic_dobavit_urok)) }
                    }
                }
                if (guides.isNotEmpty()) {
                    item(key = "guides") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.topic_polevye_gaydy), style = MaterialTheme.typography.titleSmall)
                            guides.forEach { g ->
                                LessonCard(
                                    article = g,
                                    onOpen = { onOpenArticle(g.id) },
                                    onEdit = { onEditArticle(g) },
                                    onHistory = { onArticleHistory(g) },
                                    onImproveWithAi = { onAsk(AppText.get(R.string.topic_razberi_gayd_tipichnye_oshibki, g.title)) },
                                    onDeepen = if (aiConfigured && gen?.isRunning != true) ({ startedBy = "deepen_${g.id}"; onDeepenLesson(g) }) else null,
                                    isDeepening = isBusy("deepen_${g.id}")
                                )
                            }
                        }
                    }
                }

                }
                if (topicTab == 1) {
                item(key = "practice") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(
                            title = stringResource(R.string.topic_svobodnaya_praktika),
                            caption = if (hasOfflineTasks) stringResource(R.string.topic_practice_offline_caption, topicTaskCount)
                            else if (topicTaskCount > 0) stringResource(R.string.topic_v_teme_zadach_auto, topicTaskCount)
                            else stringResource(R.string.topic_po_teme_poka_net)
                        )
                        Button(
                            onClick = {
                                if (topicTaskCount > 0 || hasOfflineTasks) onPractice(null)
                                else if (aiConfigured) { startedBy = "practice"; onGenerateTasks(false, true) }
                            },
                            enabled = (topicTaskCount > 0 || hasOfflineTasks || aiConfigured) && gen?.isRunning != true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("topic_practice_auto"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            BusyButtonIcon(isBusy("practice"), if (topicTaskCount > 0 || hasOfflineTasks) Icons.Rounded.PlayArrow else Icons.Rounded.AutoAwesome, size = 24.dp)
                            Text(
                                when {
                                    topicTaskCount > 0 || hasOfflineTasks -> stringResource(R.string.topic_reshat_zadachi_etoy_temy)
                                    aiConfigured -> stringResource(R.string.topic_sgenerirovat_zadachi_i_nachat)
                                    else -> stringResource(R.string.topic_net_zadach_dobavte_v)
                                }
                            )
                        }
                        if (topicTaskCount > 0 || hasOfflineTasks) {
                            val levels = EngineerLevel.entries.filter { it != EngineerLevel.ARCHITECT }
                            com.warfarellen.netops.arena.ui.components.FilterDropdown(
                                label = stringResource(R.string.topic_level_label),
                                options = levels.map { it.titleRu },
                                selectedIndex = -1,
                                onSelect = { startedBy = "more"; onPractice(levels[it]) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        ListGroup {
                            if (aiConfigured) {
                                ListRow(
                                    stringResource(R.string.topic_esche_zadachi_po_teme), subtitle = stringResource(R.string.topic_sohranyatsya_v_bank_etoy),
                                    icon = Icons.Rounded.AutoAwesome, tag = "topic_more_tasks",
                                    enabled = gen?.isRunning != true,
                                    trailing = if (isBusy("more")) ({ BusySpinner() }) else null,
                                    onClick = { startedBy = "more"; onGenerateTasks(false, false) }
                                )
                                ListDivider()
                            }
                            ListRow(
                                stringResource(R.string.topic_razovyy_kviz_ot_ii), subtitle = if (isGeneratingQuiz) stringResource(R.string.progress_quiz) else if (aiConfigured) stringResource(R.string.topic_novye_zadachi_bez_sohraneniya) else stringResource(R.string.topic_nuzhen_api_klyuch),
                                icon = Icons.Rounded.Quiz, tag = "topic_ai_quiz",
                                enabled = !isGeneratingQuiz,
                                trailing = if (isGeneratingQuiz) ({ BusySpinner() }) else null,
                                onClick = { quizAsked = true; onAiQuiz() }
                            )
                            quizError?.takeIf { quizAsked && !isGeneratingQuiz }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("topic_ai_quiz_error")
                                )
                            }
                            ListDivider()
                            ListRow(
                                stringResource(R.string.topic_zhivoy_incident), subtitle = stringResource(R.string.topic_set_lomaetsya_po_etoy),
                                icon = Icons.Rounded.Terminal, accent = MaterialTheme.colorScheme.tertiary,
                                tag = "topic_live", onClick = onLiveIncident
                            )
                            t.linkedProtocolId?.let { proto ->
                                ListDivider()
                                ListRow(
                                    "Wire Lab", subtitle = stringResource(R.string.topic_razbor_zagolovkov_protokola_po),
                                    icon = Icons.Rounded.Memory, accent = MaterialTheme.colorScheme.secondary,
                                    onClick = { onOpenPacketLab(proto) }
                                )
                            }
                        }
                    }
                }

                }
                if (topicTab == 2) {
                item(key = "mentor") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(title = stringResource(R.string.topic_razobrat_s_nastavnikom))
                        ListGroup {
                            val prompts = listOf(
                                stringResource(R.string.topic_obyasni_prosche_s_analogiey) to stringResource(R.string.topic_obyasni_temu_prostymi_slovami, t.titleRu),
                                stringResource(R.string.topic_voprosy_kak_na_sobesedovanii) to stringResource(R.string.topic_interview_request, t.titleRu, skill?.level?.titleRu ?: "Junior"),
                                stringResource(R.string.topic_tipichnye_oshibki_v_prode) to stringResource(R.string.topic_kakie_tipichnye_oshibki_i, t.titleRu),
                                stringResource(R.string.topic_sdelay_zadachi_slozhnee) to stringResource(R.string.topic_sozday_2_zadachi_po, t.id),
                                stringResource(R.string.topic_chto_izuchit_ryadom) to stringResource(R.string.topic_kakie_smezhnye_temy_i, t.titleRu)
                            )
                            prompts.forEachIndexed { pi, (label, prompt) ->
                                if (pi > 0) ListDivider()
                                ListRow(label, icon = Icons.Rounded.AutoAwesome, onClick = { onAsk(prompt) })
                            }
                        }
                    }
                }
                }
                item(key = "spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun LessonCard(
    article: ManualArticle,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
    onImproveWithAi: () -> Unit,
    onDeepen: (() -> Unit)? = null,
    isDeepening: Boolean = false
) {
    var menu by remember { mutableStateOf(false) }
    val words = remember(article) {
        com.warfarellen.netops.arena.ui.components.MarkdownLite.wordCount(
            article.summary + " " + article.keyPoints.joinToString(" ") + " " + article.sections.joinToString(" ") { it.body }
        )
    }
    val minutes = (words / 180).coerceAtLeast(1)
    PlainCard(onClick = onOpen, modifier = Modifier.testTag("lesson_card_${article.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(article.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    buildString {
                        append(if (article.isCustom) stringResource(R.string.topic_svoe, article.sourceLabel) else if (article.isOverridden) stringResource(R.string.topic_izmeneno) else stringResource(R.string.topic_vstroennoe))
                        append(stringResource(R.string.topic_min, minutes))
                        if (article.sections.isNotEmpty()) append(stringResource(R.string.topic_razdelov, article.sections.size))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isDeepening) BusySpinner()
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.topic_deystviya_s_urokom)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (onDeepen != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.topic_uglubit_urok_s_ii)) },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                            onClick = { menu = false; onDeepen() },
                            modifier = Modifier.testTag("lesson_deepen_${article.id}")
                        )
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.topic_izmenit_vruchnuyu_s_ii)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.topic_obsudit_s_nastavnikom)) }, leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) }, onClick = { menu = false; onImproveWithAi() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.device_anatomy_istoriya_i_otkat)) }, leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { menu = false; onHistory() })
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
        Text(article.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
    }
}

@Composable
private fun CourseBlock(
    course: com.warfarellen.netops.arena.ui.coach.TopicCourse,
    onOpenStep: (com.warfarellen.netops.arena.ui.coach.CourseStep) -> Unit,
    onListen: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("topic_course")) {
        SectionTitle(
            title = stringResource(R.string.topic_uroki_temy),
            caption = if (course.isComplete) stringResource(R.string.topic_tema_proydena_polnostyu_mozhno)
            else stringResource(R.string.topic_shag_za_shagom_korotkaya)
        )
        LinearProgressIndicator(
            progress = { course.progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp)),
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
        Text(
            stringResource(R.string.topic_proydeno_iz, course.passedCount, course.steps.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        course.current?.let { cur ->
            Button(
                onClick = { onOpenStep(cur) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("course_continue"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (course.passedCount == 0) stringResource(R.string.topic_nachat, cur.title) else stringResource(R.string.topic_prodolzhit, cur.title), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        androidx.compose.material3.OutlinedButton(
            onClick = onListen,
            modifier = Modifier.fillMaxWidth().testTag("topic_listen"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Headphones, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.podcast_listen_topic))
        }
        ListGroup {
            course.steps.forEachIndexed { i, step ->
                if (i > 0) ListDivider(inset = 60.dp)
                val accent = when {
                    step.isPassed -> MaterialTheme.colorScheme.secondary
                    step.isUnlocked -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                ListRow(
                    title = "${i + 1}. ${step.title}",
                    subtitle = when {
                        !step.isUnlocked -> stringResource(R.string.topic_luchshe_posle_predyduschego_shaga)
                        step.isFinal -> stringResource(R.string.topic_smeshannye_zadachi_porog_75) + (step.bestScore?.let { stringResource(R.string.topic_luchshiy_rezultat, it) } ?: "")
                        step.isIntro -> stringResource(R.string.topic_min_chteniya, step.readMinutes)
                        else -> stringResource(R.string.topic_min_proverka, step.readMinutes) + (step.bestScore?.let { " • $it" } ?: "")
                    },
                    icon = when {
                        step.isPassed -> Icons.Rounded.CheckCircle
                        step.isFinal -> Icons.Rounded.WorkspacePremium
                        else -> Icons.AutoMirrored.Rounded.MenuBook
                    },
                    accent = accent,
                    tag = "course_step_$i",
                    onClick = { onOpenStep(step) }
                )
            }
        }
    }
}

/** Reader for one course step: focused theory, then "check understanding" in thumb reach. */
@Composable
fun CourseStepScreen(
    topicTitle: String,
    course: com.warfarellen.netops.arena.ui.coach.TopicCourse,
    step: com.warfarellen.netops.arena.ui.coach.CourseStep,
    aiConfigured: Boolean,
    onBack: () -> Unit,
    onOpenStep: (com.warfarellen.netops.arena.ui.coach.CourseStep) -> Unit,
    onCheck: () -> Unit,
    onAsk: (String) -> Unit,
    gen: com.warfarellen.netops.arena.ui.coach.TopicGenUiState? = null,
    onExplain: () -> Unit = {},
    onListen: () -> Unit = {}
) {
    BackHandler { onBack() }
    // Without own tasks the check is written by AI first: the button waits, a failure is shown above it.
    var checkAsked by androidx.compose.runtime.saveable.rememberSaveable(step.key) { mutableStateOf(false) }
    val preparingCheck = checkAsked && gen?.isRunning == true
    val checkError = gen?.message?.takeIf { checkAsked && gen.isError }
    val startCheck = { checkAsked = true; onCheck() }
    val next = course.steps.getOrNull(step.index + 1)
    val prev = course.steps.getOrNull(step.index - 1)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar(
                title = step.title,
                subtitle = stringResource(R.string.topic_shag_iz, step.index + 1, course.steps.size, topicTitle),
                onBack = onBack,
                backTag = "step_back"
            ) {
                if (!step.isFinal) ListenButton(isThisPage = { it.key == step.key }, onListen = onListen, tag = "step_listen")
                com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.LESSON)
                IconButton(onClick = { onAsk(AppText.get(R.string.topic_obyasni_podrobnee_shag_temy, step.title, topicTitle)) }) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.topic_sprosit_ii_pro_etot))
                }
            }
            LinearProgressIndicator(
                progress = { (step.index + 1f) / course.steps.size },
                modifier = Modifier.fillMaxWidth(),
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .testTag("step_reader"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                        MonoBadge(text = stringResource(R.string.topic_reader_step_badge, step.index + 1, course.steps.size))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (step.isFinal) stringResource(R.string.topic_reader_final_hint)
                            else stringResource(R.string.topic_reader_minutes, step.readMinutes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (step.isFinal) {
                        Text(step.body, style = MaterialTheme.typography.bodyLarge)
                    } else {
                        com.warfarellen.netops.arena.ui.components.MarkdownLiteText(step.body)
                    }
                }
                if (!step.isFinal) {
                    item {
                        Spacer(Modifier.height(16.dp))
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onAsk(AppText.get(R.string.topic_obyasni_podrobnee_shag_temy, step.title, topicTitle)) },
                            modifier = Modifier.fillMaxWidth().testTag("step_explain_simpler"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.topic_reader_explain_simpler))
                        }
                    }
                }
                if (!step.isIntro) {
                    item {
                        Spacer(Modifier.height(12.dp))
                        androidx.compose.material3.OutlinedButton(
                            onClick = onExplain,
                            modifier = Modifier.fillMaxWidth().testTag("step_support_ticket"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.SupportAgent, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.support_from_lesson))
                        }
                    }
                }
                if (step.isPassed && !step.isIntro) {
                    item {
                        Spacer(Modifier.height(16.dp))
                        InfoNote(
                            text = stringResource(R.string.topic_shag_proyden) + (step.bestScore?.let { stringResource(R.string.topic_luchshiy_rezultat, it) } ?: "") + stringResource(R.string.topic_mozhno_pereproverit_sebya),
                            icon = Icons.Rounded.CheckCircle,
                            accent = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
            checkError?.let {
                InfoNote(
                    text = it,
                    accent = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("step_check_error")
                )
            }
            com.warfarellen.netops.arena.ui.components.StickyActionBar {
                if (prev != null) {
                    IconButton(onClick = { onOpenStep(prev) }, modifier = Modifier.testTag("step_prev")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.manual_anatomy_embed_section_predyduschiy_shag))
                    }
                }
                when {
                    step.isIntro -> Button(
                        onClick = { next?.let(onOpenStep) ?: onBack() },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("step_next"),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(if (next != null) stringResource(R.string.topic_dalshe, next.title) else stringResource(R.string.net_ops_design_system_gotovo), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    step.isPassed && next != null && next.isUnlocked -> {
                        androidx.compose.material3.OutlinedButton(
                            onClick = startCheck,
                            enabled = !preparingCheck,
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            BusyButtonIcon(preparingCheck)
                            Text(stringResource(R.string.topic_esche_raz))
                        }
                        Button(
                            onClick = { onOpenStep(next) },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("step_next"),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text(stringResource(R.string.manual_anatomy_embed_section_sleduyuschiy_shag), maxLines = 1) }
                    }
                    else -> {
                    if (next != null) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onOpenStep(next) },
                            modifier = Modifier.height(52.dp).testTag("step_skip"),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text(stringResource(R.string.topic_propustit)) }
                    }
                    Button(
                        onClick = startCheck,
                        enabled = !preparingCheck,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("step_check"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        BusyButtonIcon(preparingCheck)
                        if (preparingCheck) Text(stringResource(R.string.progress_step_check), maxLines = 1)
                        else Text(
                            when {
                                step.isFinal -> stringResource(R.string.topic_nachat_itogovyy_kontrol)
                                else -> stringResource(R.string.topic_check_yourself)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    }
                }
            }
        }
    }
}

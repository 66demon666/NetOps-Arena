package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.model.DomainMastery
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.TopicMenu
import com.warfarellen.netops.arena.ui.components.successColor

/**
 * Order of a category course: tier 1 -> 2 -> 3, then the map order. Own and AI topics come from the database
 * alphabetically, so inside a tier a chain of prerequisites (lesson 1 -> lesson 2 -> ...) sets their order.
 */
internal fun orderedCategoryTopics(all: List<TopicMasteryState>, categoryId: String): List<TopicMasteryState> {
    val topics = all.filter { it.topic.categoryId == categoryId }
    val own = topics.map { it.topic }.filter { it.isCustom }.associateBy { it.id }
    val inChain = own.values.flatMapTo(HashSet()) { t -> t.prerequisites.filter { it in own }.flatMap { listOf(it, t.id) } }
    fun depth(id: String, seen: Set<String> = emptySet()): Int =
        if (id in seen) 0 else own[id]?.prerequisites.orEmpty().filter { it in own }.maxOfOrNull { depth(it, seen + id) + 1 } ?: 0
    // Own topics outside the chain were added later and follow it.
    return topics.sortedWith(compareBy({ it.topic.tier }, { t ->
        when (t.topic.id) {
            !in own -> 0
            in inChain -> depth(t.topic.id)
            else -> own.size
        }
    }))
}

/** The topic to continue with: the first one in course order that is not passed, then one that needs a review. */
internal fun nextCategoryTopic(topics: List<TopicMasteryState>): TopicMasteryState? =
    topics.firstOrNull { !it.isCompleted } ?: topics.firstOrNull { it.health != TopicHealth.STRONG } ?: topics.firstOrNull()

/** Status of a topic in lists: a passed topic stays passed, and mistakes or a due review are shown next to it. */
@Composable
internal fun topicStatus(t: TopicMasteryState): String = when {
    // A few right answers in an unfinished topic don't make it strong yet.
    !t.isCompleted && t.isStarted && (t.health == TopicHealth.STRONG || t.health == TopicHealth.UNEXPLORED) -> stringResource(R.string.topic_status_started)
    !t.isCompleted -> t.health.labelRu
    t.isTestSkipped -> stringResource(R.string.topic_status_skipped)
    t.openMistakes > 0 -> stringResource(R.string.topic_status_done_mistakes, t.openMistakes)
    t.health == TopicHealth.REVIEW_DUE -> stringResource(R.string.topic_status_done_review)
    else -> stringResource(R.string.topic_status_done)
}

/** Mark of a topic or a step whose check was skipped. */
@Composable
internal fun skippedColor(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFCBA6FF) else Color(0xFF7A3FC0)

/** Blue: not started, yellow: started, green: completed, violet: completed without checks. All but blue are fixed, a palette of the phone could make them alike. */
@Composable
internal fun topicColor(t: TopicMasteryState): Color = when {
    t.isTestSkipped -> skippedColor()
    t.isCompleted -> successColor()
    t.isStarted -> if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFFFCA45) else Color(0xFF946200)
    else -> MaterialTheme.colorScheme.primary
}

/** A lesson of a course that AI is still to write. */
data class PlannedLesson(val topicId: String, val title: String, val number: Int, val workId: String, val state: State) {
    enum class State { WRITING, WAITING, MISSING }
}

/** Page of one category as a course: topics in order with status, one "continue" button. */
@Composable
fun CategoryScreen(
    category: DomainMastery,
    topics: List<TopicMasteryState>,
    articles: List<ManualArticle>,
    onBack: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onDrill: () -> Unit,
    modifier: Modifier = Modifier,
    aiConfigured: Boolean = false,
    isGenerating: Boolean = false,
    generationStatus: String? = null,
    /** All lessons of the plan while the course is being written; those that are ready are among [topics]. */
    planned: List<PlannedLesson> = emptyList(),
    taskCounts: Map<String, Int> = emptyMap(),
    /** Shows the lesson that is being written now: (id of the work). */
    onReadDraft: (String) -> Unit = {},
    /** Asks AI for one more lesson in this course: (prompt, tier). */
    onExtendWithAi: (String, Int) -> Unit = { _, _ -> },
    skipXp: (String) -> Int = { 0 },
    onSkipChecks: (String) -> Unit = {},
    onDeleteTopic: (String) -> Unit = {}
) {
    BackHandler { onBack() }
    val completed = topics.count { it.isCompleted }
    val skipped = topics.count { it.isTestSkipped }
    val next = nextCategoryTopic(topics)
    val coming = planned.filter { p -> topics.none { it.topic.id == p.topicId } }
    val lessonCounts = articles.filter { it.section != ManualSection.GUIDE }.groupingBy { it.topicId }.eachCount()
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            ScreenTopBar(
                title = category.category.titleRu,
                subtitle = category.category.subtitleRu.ifBlank { null },
                onBack = onBack,
                backTag = "category_back",
                actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.CURRICULUM) }
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.testTag("category_screen")
            ) {
                item(key = "head") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (skipped > 0) stringResource(R.string.category_progress_skipped, completed, topics.size + coming.size, skipped)
                            else stringResource(R.string.category_progress, completed, topics.size + coming.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = { if (topics.isEmpty()) 0f else topics.sumOf { it.credit.toDouble() }.toFloat() / (topics.size + coming.size) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)),
                            strokeCap = StrokeCap.Round,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                        if (next != null) {
                            Button(
                                onClick = { onOpenTopic(next.topic.id) },
                                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("category_continue"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(
                                        if (!next.isStarted) R.string.category_start else R.string.category_continue,
                                        next.topic.titleRu
                                    ),
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (generationStatus != null) {
                    item(key = "gen_status") {
                        InfoNote(
                            text = generationStatus,
                            icon = if (isGenerating) null else Icons.Rounded.AutoAwesome,
                            trailing = if (isGenerating) ({
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            }) else null,
                            modifier = Modifier.testTag("category_gen_status")
                        )
                    }
                    if (isGenerating) item(key = "gen_thinking") { com.warfarellen.netops.arena.ui.components.CourseThinking() }
                }
                item(key = "topics_title") {
                    SectionTitle(title = stringResource(R.string.category_topics_title), caption = stringResource(R.string.category_topics_caption))
                }
                if (topics.isEmpty() && coming.isEmpty()) {
                    item(key = "empty") {
                        Text(stringResource(R.string.category_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    item(key = "topics") {
                        ListGroup {
                            topics.forEachIndexed { i, t ->
                                if (i > 0) ListDivider(inset = 60.dp)
                                val lessons = lessonCounts[t.topic.id] ?: 0
                                ListRow(
                                    title = "${i + 1}. ${t.topic.titleRu}",
                                    subtitle = buildString {
                                        append(topicStatus(t))
                                        append(" • ")
                                        append(stringResource(R.string.category_lessons_count, lessons))
                                        taskCounts[t.topic.id]?.let { append(" • ").append(stringResource(R.string.category_tasks_count, it)) }
                                    },
                                    icon = when {
                                        t.isTestSkipped -> Icons.Rounded.FastForward
                                        t.isCompleted -> Icons.Rounded.CheckCircle
                                        else -> Icons.AutoMirrored.Rounded.MenuBook
                                    },
                                    accent = topicColor(t),
                                    tag = "category_topic_$i",
                                    showChevron = false,
                                    trailing = {
                                        TopicMenu(
                                            t, skipXp = { skipXp(t.topic.id) }, onSkipChecks = { onSkipChecks(t.topic.id) },
                                            onDelete = { onDeleteTopic(t.topic.id) }, tag = "category_topic_menu_$i"
                                        )
                                    },
                                    onClick = { onOpenTopic(t.topic.id) }
                                )
                            }
                            coming.forEachIndexed { i, lesson ->
                                if (i > 0 || topics.isNotEmpty()) ListDivider(inset = 60.dp)
                                val isWriting = lesson.state == PlannedLesson.State.WRITING
                                ListRow(
                                    title = "${lesson.number}. ${lesson.title}",
                                    subtitle = stringResource(
                                        when (lesson.state) {
                                            PlannedLesson.State.WRITING -> R.string.category_lesson_writing
                                            PlannedLesson.State.WAITING -> R.string.category_lesson_waiting
                                            PlannedLesson.State.MISSING -> R.string.category_lesson_missing
                                        }
                                    ),
                                    icon = Icons.Rounded.AutoAwesome,
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    tag = "category_planned_${lesson.number}",
                                    trailing = if (isWriting) ({ BusySpinner() }) else null,
                                    enabled = isWriting,
                                    showChevron = isWriting,
                                    onClick = { onReadDraft(lesson.workId) }
                                )
                            }
                        }
                    }
                }
                if (aiConfigured) {
                    item(key = "extend") {
                        val titles = topics.joinToString("; ") { it.topic.titleRu }
                        val tier = (topics.maxOfOrNull { it.topic.tier } ?: 1).coerceIn(1, 3)
                        ListGroup {
                            ListRow(
                                title = stringResource(R.string.category_extend),
                                subtitle = stringResource(R.string.category_extend_caption),
                                icon = Icons.Rounded.AutoAwesome,
                                tag = "category_extend",
                                enabled = !isGenerating,
                                onClick = {
                                    onExtendWithAi(
                                        AiPrompt.NEXT_LESSON.text("course" to category.category.titleRu, "existing" to titles),
                                        tier
                                    )
                                }
                            )
                        }
                    }
                }
                item(key = "drill") {
                    ListGroup {
                        ListRow(
                            title = stringResource(R.string.category_drill),
                            subtitle = stringResource(R.string.category_drill_caption),
                            icon = Icons.Rounded.Quiz,
                            tag = "category_drill",
                            onClick = onDrill
                        )
                    }
                }
                item(key = "spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

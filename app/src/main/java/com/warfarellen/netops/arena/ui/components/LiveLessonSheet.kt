package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.LiveSection
import com.warfarellen.netops.arena.work.AiWorkItem
import kotlinx.coroutines.flow.StateFlow

/** Lessons of one background work, readable while the model writes them. Closing it does not stop the work. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveLessonSheet(
    item: AiWorkItem,
    drafts: StateFlow<Map<String, List<LiveLesson>>>,
    canOpen: Boolean,
    actions: BackgroundWorkActions,
    onDismiss: () -> Unit
) {
    // Collected here, not at the root of the app: the text changes several times a second.
    val all by drafts.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LiveLessonContent(item, all[item.id].orEmpty(), canOpen, actions, Modifier.fillMaxHeight(0.95f))
    }
}

@Composable
internal fun LiveLessonContent(
    item: AiWorkItem,
    lessons: List<LiveLesson>,
    canOpen: Boolean,
    actions: BackgroundWorkActions,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().testTag("live_lesson")) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WorkIcon(item)
                Spacer(Modifier.width(12.dp))
                Text(item.text(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                when {
                    item.isRunning -> TextButton(onClick = { actions.onStop(item.id) }, modifier = Modifier.testTag("live_stop")) {
                        Text(stringResource(R.string.work_stop), color = MaterialTheme.colorScheme.error)
                    }
                    item.canResume -> TextButton(onClick = { actions.onResume(item.id) }, modifier = Modifier.testTag("live_resume")) {
                        Text(stringResource(R.string.work_resume))
                    }
                    actions.offersRetry(item) -> TextButton(onClick = { actions.onRetry(item.id) }, modifier = Modifier.testTag("live_retry")) {
                        Text(stringResource(R.string.work_retry))
                    }
                    item.payload.isNotBlank() -> TextButton(onClick = { actions.onOpen(item.id) }, enabled = canOpen, modifier = Modifier.testTag("live_open")) {
                        Text(stringResource(R.string.work_open))
                    }
                }
            }
            if (item.isRunning) WorkProgress(item, Modifier.fillMaxWidth())
            thinkingOf(item.id)?.let { ThinkingBox(it) }
        }
        // A course opens at the lesson that is being written; the ones before it are in the app already.
        val start = remember(item.id) { if (item.isRunning) lessons.filter { it.title.isNotBlank() }.dropLast(1).sumOf { 1 + it.sections.size } else 0 }
        // The keys keep the reading position while the text above and below the player grows.
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = if (start == 0) 0 else start + 1),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (item.isRunning) {
                item(key = "hint") {
                    val hasText = lessons.any { it.title.isNotBlank() }
                    Text(
                        stringResource(if (hasText) R.string.live_hint else R.string.live_waiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            lessons.forEachIndexed { i, lesson -> if (lesson.title.isNotBlank()) liveLesson(i, lesson, item.isRunning) }
        }
    }
}

private fun LazyListScope.liveLesson(index: Int, lesson: LiveLesson, isRunning: Boolean) {
    item(key = "title_$index") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(lesson.title, style = MaterialTheme.typography.headlineSmall)
            if (lesson.intro.isNotBlank()) MarkdownLiteText(lesson.intro)
        }
    }
    lesson.sections.forEachIndexed { s, section ->
        item(key = "section_${index}_$s") { LiveSectionView(section, isRunning) }
    }
}

@Composable
private fun LiveSectionView(section: LiveSection, isRunning: Boolean) {
    val (title, body, done) = section
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = if (body.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (isRunning && !done && body.isNotBlank()) BusySpinner(size = 16.dp)
        }
        when {
            body.isNotBlank() -> MarkdownLiteText(if (done) body else withoutUnfinishedDiagram(body))
            isRunning || section.failed -> Text(
                stringResource(if (section.failed) R.string.live_section_failed else R.string.live_section_pending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** A diagram is drawn from its whole text, so it is left out until the model closes it. Plain code is shown line by line. */
internal fun withoutUnfinishedDiagram(body: String): String {
    val lines = body.lines()
    val fences = lines.indices.filter { lines[it].trimStart().startsWith("```") }
    if (fences.size % 2 == 0) return body
    val kind = lines[fences.last()].trim().removePrefix("```").trim().lowercase()
    val nameUnfinished = fences.last() == lines.lastIndex
    return if (nameUnfinished || kind in LessonVisuals.KINDS) lines.take(fences.last()).joinToString("\n") else body
}

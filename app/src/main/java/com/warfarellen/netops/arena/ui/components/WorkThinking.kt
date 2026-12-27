package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiThought
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.WorkThought
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Provided once for the whole app. A flow, so that only the text of the thoughts is redrawn when it grows. */
val LocalAiThinking = staticCompositionLocalOf<StateFlow<Map<String, WorkThought>>> { MutableStateFlow(emptyMap()) }

@Composable
internal fun thinkingOf(workId: String): AiThought? {
    val all by LocalAiThinking.current.collectAsStateWithLifecycle()
    return all[workId]?.thought
}

/** The thoughts of the model that works on a course or a lesson; nothing while it does not think. */
@Composable
fun CourseThinking(modifier: Modifier = Modifier) {
    val all by LocalAiThinking.current.collectAsStateWithLifecycle()
    all.values.firstOrNull { it.task == AiTask.COURSE || it.task == AiTask.TOPIC }?.let { ThinkingBox(it.thought, modifier) }
}

@Composable
internal fun AiThought.label(): String = stringResource(R.string.work_thinking, seconds / 60, seconds % 60)

/** The time and the newest thoughts; the box keeps its size and follows the text. */
@Composable
internal fun ThinkingBox(thought: AiThought, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().testTag("ai_thinking"), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(thought.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            if (thought.text.isNotBlank()) {
                val scroll = rememberScrollState()
                LaunchedEffect(thought.text, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                Text(
                    thought.text.trim(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.heightIn(max = 180.dp).verticalScroll(scroll)
                )
            }
        }
    }
}

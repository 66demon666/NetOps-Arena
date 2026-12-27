package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.work.AiWorkItem
import com.warfarellen.netops.arena.work.AiWorkState

/** What the player can do with an item of the background work list. */
class BackgroundWorkActions(
    val onOpen: (String) -> Unit,
    val onResume: (String) -> Unit,
    val onStop: (String) -> Unit,
    val onDismiss: (String) -> Unit,
    /** Shows the text that is being written. */
    val onRead: (String) -> Unit = {},
    /** Asks for a failed work again. */
    val onRetry: (String) -> Unit = {},
    private val canRetry: (String) -> Boolean = { false }
) {
    fun offersRetry(item: AiWorkItem): Boolean = item.state == AiWorkState.FAILED && !item.canResume && canRetry(item.id)
}

/**
 * Strip at the bottom of every page while AI generation runs or its result waits for the player.
 * [insets] keeps its content above the system navigation bar.
 */
@Composable
fun BackgroundWorkBar(
    items: List<AiWorkItem>,
    /** False during a session: a result must not replace it. */
    canOpen: Boolean,
    actions: BackgroundWorkActions,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
    insets: Modifier = Modifier
) {
    // A result that waits for the player is more useful than one more running step.
    val item = items.lastOrNull { !it.isRunning } ?: items.lastOrNull() ?: return
    Surface(
        modifier = modifier.fillMaxWidth().testTag("work_bar"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(insets) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (item.isRunning && item.total > 0) WorkProgress(item, Modifier.fillMaxWidth())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = stringResource(R.string.work_details), onClick = onShowAll)
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    .heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WorkIcon(item)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        thinkingOf(item.id)?.label() ?: item.text().lineSequence().first(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (items.size > 1) {
                    Text(
                        stringResource(R.string.work_more, items.size - 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                when {
                    item.isRunning && item.canOpen && canOpen -> TextButton(onClick = { actions.onOpen(item.id) }, modifier = Modifier.testTag("work_bar_open")) {
                        Text(stringResource(R.string.work_open))
                    }
                    item.isRunning && item.hasText -> TextButton(onClick = { actions.onRead(item.id) }, modifier = Modifier.testTag("work_bar_read")) {
                        Text(stringResource(R.string.work_read))
                    }
                    item.isRunning -> TextButton(onClick = onShowAll, modifier = Modifier.testTag("work_bar_details")) {
                        Text(stringResource(R.string.work_details))
                    }
                    else -> {
                        if (item.canResume) {
                            TextButton(onClick = { actions.onResume(item.id) }, modifier = Modifier.testTag("work_bar_resume")) {
                                Text(stringResource(R.string.work_resume))
                            }
                        } else if (actions.offersRetry(item)) {
                            TextButton(onClick = { actions.onRetry(item.id) }, modifier = Modifier.testTag("work_bar_retry")) {
                                Text(stringResource(R.string.work_retry))
                            }
                        } else if (item.payload.isNotBlank() && canOpen) {
                            TextButton(onClick = { actions.onOpen(item.id) }, modifier = Modifier.testTag("work_bar_open")) {
                                Text(stringResource(R.string.work_open))
                            }
                        }
                        IconButton(onClick = { actions.onDismiss(item.id) }, modifier = Modifier.testTag("work_bar_dismiss")) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.work_dismiss), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundWorkSheet(items: List<AiWorkItem>, canOpen: Boolean, actions: BackgroundWorkActions, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        BackgroundWorkList(items, canOpen, actions)
    }
}

@Composable
internal fun BackgroundWorkList(items: List<AiWorkItem>, canOpen: Boolean, actions: BackgroundWorkActions) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.work_sheet_title), style = MaterialTheme.typography.titleLarge)
        val hint = when {
            items.any { it.isRunning } -> R.string.work_sheet_hint
            !canOpen -> R.string.work_finish_session
            else -> null
        }
        if (hint != null) {
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items.asReversed().forEach { item ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            WorkRow(item, canOpen, actions)
        }
    }
}

@Composable
private fun WorkRow(item: AiWorkItem, canOpen: Boolean, actions: BackgroundWorkActions) {
    Column(Modifier.fillMaxWidth().testTag("work_item_${item.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WorkIcon(item)
            Spacer(Modifier.width(12.dp))
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val text = item.text()
        if (text.isNotBlank()) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (item.isRunning) WorkProgress(item, Modifier.fillMaxWidth().padding(vertical = 4.dp))
        thinkingOf(item.id)?.let { ThinkingBox(it) }
        if (item.state == AiWorkState.READY) RateGeneration(item.id)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (item.isRunning) {
                if (item.hasText) {
                    TextButton(onClick = { actions.onRead(item.id) }, modifier = Modifier.testTag("work_read_${item.id}")) {
                        Text(stringResource(R.string.work_read))
                    }
                }
                if (item.canOpen) {
                    TextButton(onClick = { actions.onOpen(item.id) }, enabled = canOpen, modifier = Modifier.testTag("work_open_${item.id}")) {
                        Text(stringResource(R.string.work_open))
                    }
                }
                TextButton(onClick = { actions.onStop(item.id) }, modifier = Modifier.testTag("work_stop_${item.id}")) {
                    Text(stringResource(R.string.work_stop), color = MaterialTheme.colorScheme.error)
                }
            } else {
                TextButton(onClick = { actions.onDismiss(item.id) }) { Text(stringResource(R.string.work_dismiss)) }
                if (item.payload.isNotBlank()) {
                    TextButton(onClick = { actions.onOpen(item.id) }, enabled = canOpen, modifier = Modifier.testTag("work_open_${item.id}")) {
                        Text(stringResource(R.string.work_open))
                    }
                }
                if (actions.offersRetry(item)) {
                    TextButton(onClick = { actions.onRetry(item.id) }, modifier = Modifier.testTag("work_retry_${item.id}")) {
                        Text(stringResource(R.string.work_retry))
                    }
                }
                if (item.canResume) {
                    TextButton(onClick = { actions.onResume(item.id) }, modifier = Modifier.testTag("work_resume_${item.id}")) {
                        Text(stringResource(R.string.work_resume))
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkProgress(item: AiWorkItem, modifier: Modifier) {
    if (item.total > 0) LinearProgressIndicator(progress = { item.done.toFloat() / item.total }, modifier = modifier)
    else LinearProgressIndicator(modifier = modifier)
}

@Composable
internal fun WorkIcon(item: AiWorkItem) {
    val size = Modifier.size(20.dp)
    when (item.state) {
        AiWorkState.RUNNING -> BusySpinner(size = 20.dp)
        AiWorkState.READY -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = size)
        AiWorkState.FAILED -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = size)
        AiWorkState.STOPPED, AiWorkState.INTERRUPTED ->
            Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = size)
    }
}

@Composable
internal fun AiWorkItem.text(): String = when (state) {
    AiWorkState.RUNNING -> if (waitSeconds > 0) stringResource(R.string.work_wait_limit, waitSeconds) else message
    AiWorkState.READY -> message
    AiWorkState.FAILED -> message.ifBlank { stringResource(R.string.work_failed) }
    AiWorkState.STOPPED -> stringResource(R.string.work_stopped)
    AiWorkState.INTERRUPTED -> stringResource(R.string.work_interrupted)
}

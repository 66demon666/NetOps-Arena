package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.TopicMasteryState

/** The "⋮" menu of a topic: [items] of the page, then skipping the checks and deleting, both after a question. */
@Composable
fun TopicMenu(
    topic: TopicMasteryState,
    /** XP for skipping every check that is left. */
    skipXp: () -> Int,
    onSkipChecks: () -> Unit,
    onDelete: () -> Unit,
    tag: String,
    items: @Composable ColumnScope.(close: () -> Unit) -> Unit = {}
) {
    var isOpen by remember { mutableStateOf(false) }
    var asksSkip by remember { mutableStateOf(false) }
    var asksDelete by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }, modifier = Modifier.testTag(tag)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.topic_deystviya_s_temoy))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            items { isOpen = false }
            if (!topic.isCompleted) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.topic_skip_checks)) },
                    leadingIcon = { Icon(Icons.Rounded.FastForward, null) },
                    onClick = { isOpen = false; asksSkip = true },
                    modifier = Modifier.testTag("topic_skip_checks")
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.curriculum_manager_udalit_temu)) },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                onClick = { isOpen = false; asksDelete = true },
                modifier = Modifier.testTag("topic_delete")
            )
        }
    }
    if (asksSkip) {
        val xp = remember { skipXp() }
        AlertDialog(
            onDismissRequest = { asksSkip = false },
            title = { Text(stringResource(R.string.topic_skip_title)) },
            text = { Text(stringResource(R.string.topic_skip_text, topic.topic.titleRu, xp, xp * 2)) },
            confirmButton = {
                TextButton(onClick = { asksSkip = false; onSkipChecks() }, modifier = Modifier.testTag("topic_skip_confirm")) {
                    Text(stringResource(R.string.topic_propustit))
                }
            },
            dismissButton = { TextButton(onClick = { asksSkip = false }) { Text(stringResource(R.string.drive_cancel)) } }
        )
    }
    if (asksDelete) TopicDeleteDialog(topic.topic.titleRu, onDismiss = { asksDelete = false }, onDelete = onDelete)
}

@Composable
fun TopicDeleteDialog(title: String, onDismiss: () -> Unit, onDelete: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.topic_delete_title)) },
    text = { Text(stringResource(R.string.topic_delete_text, title)) },
    confirmButton = {
        TextButton(onClick = { onDismiss(); onDelete() }, modifier = Modifier.testTag("topic_delete_confirm")) {
            Text(stringResource(R.string.voice_delete_confirm), color = MaterialTheme.colorScheme.error)
        }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.drive_cancel)) } }
)

package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.warfarellen.netops.arena.R

/** Asks before the assistant deletes or overwrites something of the player. */
@Composable
fun AssistantConfirmDialog(text: String, onAnswer: (yes: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(stringResource(R.string.assistant_confirm_title)) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = { onAnswer(true) }, modifier = Modifier.testTag("assistant_confirm_yes")) {
                Text(stringResource(R.string.assistant_confirm_yes))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAnswer(false) }, modifier = Modifier.testTag("assistant_confirm_no")) {
                Text(stringResource(R.string.assistant_confirm_no))
            }
        }
    )
}

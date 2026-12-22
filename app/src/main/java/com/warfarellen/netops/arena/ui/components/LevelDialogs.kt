package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.ui.coach.LevelPracticeOffer

/** Level of new AI tasks; null = the player's own level on the topic. */
@Composable
fun TaskLevelDialog(myLevel: EngineerLevel, onPick: (EngineerLevel?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.task_level_title)) },
        text = {
            Column {
                TextButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth().testTag("task_level_auto")) {
                    Text(stringResource(R.string.task_level_mine, myLevel.titleRu))
                }
                EngineerLevel.entries.filter { it != EngineerLevel.ARCHITECT }.forEach { l ->
                    TextButton(onClick = { onPick(l) }, modifier = Modifier.fillMaxWidth().testTag("task_level_${l.name}")) { Text(l.titleRu) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.task_level_cancel)) } }
    )
}

/** Shown when a topic has too few tasks of the chosen level. */
@Composable
fun LevelOfferDialog(offer: LevelPracticeOffer, onAccept: (create: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.level_offer_title, offer.level.titleRu)) },
        text = {
            Text(
                stringResource(R.string.level_offer_count, offer.available) + " " +
                    stringResource(if (offer.canCreate) R.string.level_offer_can_create else R.string.level_offer_no_ai)
            )
        },
        confirmButton = {
            if (offer.canCreate) TextButton(onClick = { onAccept(true) }, modifier = Modifier.testTag("level_offer_create")) {
                Text(stringResource(R.string.level_offer_create))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAccept(false) }, modifier = Modifier.testTag("level_offer_existing")) {
                Text(stringResource(if (offer.available > 0) R.string.level_offer_existing else R.string.level_offer_other))
            }
        }
    )
}

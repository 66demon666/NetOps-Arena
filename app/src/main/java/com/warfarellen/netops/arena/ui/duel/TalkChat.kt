package com.warfarellen.netops.arena.ui.duel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.TalkLine
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.PageGutter

/** A talk with a character: lines, "is writing", an error and the input. [draft] is the text to put back after a failed send. */
@Composable
fun TalkChat(
    lines: List<TalkLine>,
    isWaiting: Boolean,
    waitingText: String,
    error: String?,
    placeholder: String,
    canWrite: Boolean,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    draft: String? = null,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {}
) {
    var input by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(draft) { if (draft != null && input.isBlank()) input = draft }
    val list = rememberLazyListState()
    LaunchedEffect(lines.size, isWaiting, error) { list.animateScrollToItem(lines.size + 1) }
    Column(modifier.imePadding()) {
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("talk_lines"),
            contentPadding = PaddingValues(horizontal = PageGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "header") { header() }
            itemsIndexed(lines, key = { i, _ -> i }) { _, line ->
                if (line.notes.isEmpty()) Bubble(line)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Bubble(line)
                    TicketNotes(line.notes)
                }
            }
            item(key = "state") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isWaiting) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BusySpinner()
                            Text(waitingText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("talk_error")) }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canWrite) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text(placeholder) },
                            maxLines = 6,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f).testTag("talk_input")
                        )
                        FilledIconButton(
                            onClick = { onSend(input.trim()); input = "" },
                            enabled = input.isNotBlank() && !isWaiting,
                            modifier = Modifier.size(48.dp).testTag("talk_send")
                        ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.assistant_otpravit)) }
                    }
                }
                footer()
            }
        }
    }
}

@Composable
private fun Bubble(line: TalkLine) {
    val mine = line.isPlayer
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp),
            color = if (mine) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (mine) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.widthIn(max = 340.dp)
        ) { Text(line.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
    }
}

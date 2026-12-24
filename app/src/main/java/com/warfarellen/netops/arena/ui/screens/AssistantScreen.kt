package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.ui.coach.AssistantUiState
import com.warfarellen.netops.arena.ui.coach.ChatMessage
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PageGutter
import com.warfarellen.netops.arena.ui.components.TabRootHeader

/** Conversation starters tuned to the app: theory, challenges, content creation, breadth. */
val DefaultAssistantStarters = listOf(
    AppText.get(R.string.assistant_kakoy_u_menya_plan),
    AppText.get(R.string.assistant_obyasni_moyu_samuyu_slabuyu),
    AppText.get(R.string.assistant_ustroy_mne_sobesedovanie_urovnya),
    AppText.get(R.string.assistant_sozday_3_zadachi_po),
    AppText.get(R.string.assistant_chto_pochitat_za_predelami),
    AppText.get(R.string.assistant_sgeneriruy_zhivoy_incident_poslozhnee)
)

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    aiConfigured: Boolean,
    onSend: (String) -> Unit,
    onRunAction: (messageId: Long, actionIndex: Int) -> Unit,
    onClear: () -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier,
    busyTools: Set<String> = emptySet()
) {
    Column(modifier = modifier.fillMaxSize()) {
        TabRootHeader(
            eyebrow = stringResource(R.string.assistant_ii_nastavnik),
            title = stringResource(R.string.main_activity_assistent),
            subtitle = stringResource(R.string.assistant_obyasnyaet_stavit_zadachi_pod),
            showAskAi = false,
            actions = {
                com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.ASSISTANT)
                if (state.messages.isNotEmpty()) {
                    IconButton(onClick = onClear, modifier = Modifier.testTag("assistant_clear")) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.assistant_ochistit_chat))
                    }
                }
            }
        )
        AssistantChat(
            state = state,
            aiConfigured = aiConfigured,
            onSend = onSend,
            onRunAction = onRunAction,
            onOpenAiSettings = onOpenAiSettings,
            busyTools = busyTools,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheet(
    state: AssistantUiState,
    aiConfigured: Boolean,
    onSend: (String) -> Unit,
    onRunAction: (messageId: Long, actionIndex: Int) -> Unit,
    onOpenAiSettings: () -> Unit,
    onDismiss: () -> Unit,
    busyTools: Set<String> = emptySet()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxHeight(0.88f)) {
            Row(
                modifier = Modifier.padding(horizontal = PageGutter),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.assistant_ii_nastavnik), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.ASSISTANT)
            }
            AssistantChat(
                state = state,
                aiConfigured = aiConfigured,
                onSend = onSend,
                onRunAction = onRunAction,
                onOpenAiSettings = onOpenAiSettings,
                busyTools = busyTools,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantChat(
    state: AssistantUiState,
    aiConfigured: Boolean,
    onSend: (String) -> Unit,
    onRunAction: (messageId: Long, actionIndex: Int) -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier,
    starters: List<String> = DefaultAssistantStarters,
    /** Tools whose request is still running: the button that started it shows a spinner. */
    busyTools: Set<String> = emptySet()
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Only the latest applied action can be the one running; older ones of the same tool are finished.
    val busyMessage = state.messages.lastOrNull { it.busyAction(busyTools) != null }
    LaunchedEffect(state.messages.size, state.isThinking) {
        val count = state.messages.size + if (state.isThinking) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(modifier = modifier.imePadding()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PageGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.messages.isEmpty()) {
                item(key = "intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!aiConfigured) {
                            InfoNote(
                                text = stringResource(R.string.assistant_dobavte_api_klyuch_gemini),
                                accent = MaterialTheme.colorScheme.tertiary,
                                onClick = onOpenAiSettings,
                                trailing = { Text(stringResource(R.string.assistant_nastroit), color = MaterialTheme.colorScheme.tertiary) }
                            )
                        }
                        Text(
                            stringResource(R.string.assistant_s_chego_nachat),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            starters.take(3).forEach { s ->
                                AssistChip(onClick = { onSend(s) }, label = { Text(s) })
                            }
                        }
                    }
                }
            }
            items(state.messages, key = { it.id }) { msg ->
                ChatBubble(msg = msg, busyAction = if (msg.id == busyMessage?.id) msg.busyAction(busyTools) else null, onRunAction = { idx -> onRunAction(msg.id, idx) })
            }
            if (state.isThinking) {
                item(key = "thinking") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.assistant_dumayu), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageGutter, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text(stringResource(R.string.assistant_sprosite_ili_poprosite_chto)) },
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (input.isNotBlank()) { onSend(input); input = "" }
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_input")
                )
                Spacer(Modifier.size(8.dp))
                FilledIconButton(
                    onClick = { if (input.isNotBlank()) { onSend(input); input = "" } },
                    enabled = input.isNotBlank() && !state.isThinking,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("assistant_send")
                ) {
                    if (state.isThinking) com.warfarellen.netops.arena.ui.components.BusySpinner(size = 22.dp)
                    else Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.assistant_otpravit))
                }
            }
        }
    }
}

private fun ChatMessage.busyAction(busyTools: Set<String>): Int? =
    appliedActions.filter { actions.getOrNull(it)?.tool in busyTools }.maxOrNull()

@Composable
private fun ChatBubble(msg: ChatMessage, busyAction: Int?, onRunAction: (Int) -> Unit) {
    val mine = msg.fromUser
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp, topEnd = 18.dp,
                    bottomStart = if (mine) 18.dp else 4.dp,
                    bottomEnd = if (mine) 4.dp else 18.dp
                ),
                color = when {
                    mine -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                    msg.isError -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                if (mine || msg.isError) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (msg.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                } else {
                    // Assistant answers may contain lists, tables, callouts and diagrams.
                    com.warfarellen.netops.arena.ui.components.MarkdownLiteText(
                        msg.text,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
            if (!mine) com.warfarellen.netops.arena.ui.components.RateResult(com.warfarellen.netops.arena.ui.components.AiRatings.chat(msg.id))
            msg.actions.forEachIndexed { idx, action ->
                val applied = idx in msg.appliedActions
                val deletes = action.tool == "delete_question"
                // The model must not be able to pass a deletion off as something else.
                val label = if (deletes) stringResource(R.string.assistant_delete_question) else action.label
                OutlinedButton(
                    onClick = { onRunAction(idx) },
                    enabled = !applied,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (deletes) MaterialTheme.colorScheme.error
                        else if (action.changesContent) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("assistant_action_${msg.id}_$idx")
                ) {
                    if (idx == busyAction) com.warfarellen.netops.arena.ui.components.BusySpinner()
                    else Icon(
                        imageVector = when {
                            applied -> Icons.Rounded.CheckCircle
                            deletes -> Icons.Rounded.Delete
                            action.changesContent -> Icons.Rounded.EditNote
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = if (action.changesContent && !deletes && !applied) stringResource(R.string.assistant_sohranit, label) else label,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

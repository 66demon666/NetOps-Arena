package com.warfarellen.netops.arena.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import com.warfarellen.netops.arena.ui.coach.CidrField
import com.warfarellen.netops.arena.ui.coach.Warmup
import com.warfarellen.netops.arena.ui.coach.Warmups
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/**
 * Home-screen warm-up: three kinds of one-minute exercises solved right in the card (recall a fact,
 * order the steps, subnet arithmetic). Offline, generated from the built-in courses and the CIDR engine.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WarmupSection(
    subnet: SubnetEngineContract,
    preferTopicIds: List<String>,
    onOpenTopic: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    var solved by rememberSaveable { mutableIntStateOf(0) }
    var tried by rememberSaveable { mutableIntStateOf(0) }
    val warmup = remember(kind, round) { Warmups.next(kind, subnet, preferTopicIds) }
    val next: () -> Unit = { round++ }
    val onResult: (Boolean) -> Unit = { ok -> tried++; if (ok) solved++ }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(
            title = stringResource(R.string.warmup_title),
            caption = if (tried > 0) stringResource(R.string.warmup_score, solved, tried) else stringResource(R.string.warmup_caption)
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(R.string.warmup_kind_recall, R.string.warmup_kind_order, R.string.warmup_kind_cidr).forEachIndexed { i, label ->
                FilterChip(
                    selected = kind == i,
                    onClick = { kind = i; round++ },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.testTag("warmup_kind_$i")
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("warmup_card"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (warmup) {
                    is Warmup.Recall -> RecallCard(warmup, onResult, next, onOpenTopic)
                    is Warmup.Order -> OrderCard(warmup, onResult, next, onOpenTopic)
                    is Warmup.Cidr -> CidrCard(warmup, onResult, next)
                }
            }
        }
    }
}

@Composable
private fun RecallCard(w: Warmup.Recall, onResult: (Boolean) -> Unit, next: () -> Unit, onOpenTopic: (String) -> Unit) {
    var input by remember(w) { mutableStateOf("") }
    var verdict by remember(w) { mutableStateOf<Boolean?>(null) }
    Text(w.topicTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text(w.prompt, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    AnswerField(input, enabled = verdict == null, onChange = { input = it }) {
        verdict = Warmups.matches(input, w.answers).also(onResult)
    }
    val v = verdict
    if (v == null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { verdict = Warmups.matches(input, w.answers).also(onResult) }, enabled = input.isNotBlank(), modifier = Modifier.testTag("warmup_check")) {
                Text(stringResource(R.string.warmup_check))
            }
            TextButton(onClick = { verdict = false; onResult(false) }) { Text(stringResource(R.string.warmup_dont_know)) }
        }
    } else {
        Feedback(v, stringResource(R.string.warmup_answer, w.answers.first()), w.explanation)
        NextRow(next) { onOpenTopic(w.topicId) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderCard(w: Warmup.Order, onResult: (Boolean) -> Unit, next: () -> Unit, onOpenTopic: (String) -> Unit) {
    val picked = remember(w) { mutableStateListOf<Int>() }
    var verdict by remember(w) { mutableStateOf<Boolean?>(null) }
    Text(w.topicTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text(w.prompt, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    Text(stringResource(R.string.warmup_order_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    picked.forEachIndexed { pos, step ->
        val wrong = verdict != null && step != pos
        Text(
            "${pos + 1}. ${w.steps[step]}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
    if (verdict == null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            w.shuffled.filter { it !in picked }.forEach { step ->
                AssistChip(
                    onClick = {
                        picked += step
                        if (picked.size == w.steps.size) {
                            verdict = (picked.toList() == w.steps.indices.toList()).also(onResult)
                        }
                    },
                    label = { Text(w.steps[step], maxLines = 2) }
                )
            }
        }
        if (picked.isNotEmpty()) TextButton(onClick = { picked.removeAt(picked.lastIndex) }) { Text(stringResource(R.string.warmup_undo)) }
    } else {
        Feedback(
            verdict == true,
            stringResource(R.string.warmup_order_correct, w.steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")),
            w.explanation
        )
        NextRow(next) { onOpenTopic(w.topicId) }
    }
}

@Composable
private fun CidrCard(w: Warmup.Cidr, onResult: (Boolean) -> Unit, next: () -> Unit) {
    var input by remember(w) { mutableStateOf("") }
    var verdict by remember(w) { mutableStateOf<Boolean?>(null) }
    val ask = when (w.field) {
        CidrField.NETWORK -> R.string.warmup_cidr_network
        CidrField.BROADCAST -> R.string.warmup_cidr_broadcast
        CidrField.HOSTS -> R.string.warmup_cidr_hosts
        CidrField.MASK -> R.string.warmup_cidr_mask
    }
    Text("${w.ip}/${w.prefix}", style = MaterialTheme.typography.titleMedium, fontFamily = JetBrainsMonoFontFamily)
    Text(stringResource(ask), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    AnswerField(input, enabled = verdict == null, onChange = { input = it }) {
        verdict = Warmups.matches(input, listOf(w.answer)).also(onResult)
    }
    val v = verdict
    if (v == null) {
        Button(onClick = { verdict = Warmups.matches(input, listOf(w.answer)).also(onResult) }, enabled = input.isNotBlank()) {
            Text(stringResource(R.string.warmup_check))
        }
    } else {
        Feedback(v, stringResource(R.string.warmup_answer, w.answer), w.explanation)
        NextRow(next, null)
    }
}

@Composable
private fun AnswerField(value: String, enabled: Boolean, onChange: (String) -> Unit, onDone: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onDone() }),
        modifier = Modifier.fillMaxWidth().testTag("warmup_input")
    )
}

@Composable
private fun Feedback(ok: Boolean, answerLine: String, explanation: String) {
    val accent = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
    Text(
        if (ok) stringResource(R.string.warmup_right) else stringResource(R.string.warmup_wrong),
        style = MaterialTheme.typography.titleSmall,
        color = accent,
        fontWeight = FontWeight.Bold
    )
    if (!ok) Text(answerLine, style = MaterialTheme.typography.bodyMedium)
    if (explanation.isNotBlank()) {
        Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NextRow(next: () -> Unit, openTopic: (() -> Unit)?) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = next, modifier = Modifier.testTag("warmup_next")) { Text(stringResource(R.string.warmup_next)) }
        if (openTopic != null) OutlinedButton(onClick = openTopic) { Text(stringResource(R.string.warmup_open_topic)) }
    }
}

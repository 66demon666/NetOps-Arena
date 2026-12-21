package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.content.PacketBuilderBank
import com.example.model.OrderCheck
import com.example.model.PacketBuilder
import com.example.model.PacketScenario
import com.example.ui.components.InfoNote
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.PlainCard
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.gutter

/**
 * Packet builder: the learner assembles a frame from protocol headers (outermost layer first, with
 * distractor layers mixed in), then sets the key field of every layer. Both steps are checked.
 */
@Composable
fun PacketBuilderScreen(
    onExit: () -> Unit,
    scenarios: List<PacketScenario> = PacketBuilderBank.scenarios
) {
    var scenarioId by rememberSaveable { mutableStateOf<String?>(null) }
    val scenario = scenarios.firstOrNull { it.id == scenarioId }

    BackHandler { if (scenario != null) scenarioId = null else onExit() }

    Column(Modifier.fillMaxSize().testTag("packet_builder")) {
        ScreenTopBar(
            title = scenario?.titleRu ?: stringResource(R.string.builder_title),
            subtitle = stringResource(R.string.builder_subtitle),
            onBack = { if (scenario != null) scenarioId = null else onExit() },
            applyStatusBarInsets = false
        )
        if (scenario == null) {
            ScenarioList(scenarios) { scenarioId = it.id }
        } else {
            androidx.compose.runtime.key(scenario.id) { BuilderRun(scenario) }
        }
    }
}

@Composable
private fun ScenarioList(scenarios: List<PacketScenario>, onOpen: (PacketScenario) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.builder_intro), icon = Icons.Rounded.Construction) }
        item {
            ListGroup {
                scenarios.forEachIndexed { i, s ->
                    if (i > 0) ListDivider()
                    ListRow(
                        s.titleRu,
                        subtitle = s.layers.joinToString(" → ") { it.name },
                        icon = Icons.Rounded.Construction,
                        tag = "builder_open_${s.id}",
                        onClick = { onOpen(s) }
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BuilderRun(scenario: PacketScenario) {
    var chosen by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var orderCheck by rememberSaveable { mutableStateOf<OrderCheck?>(null) }
    var orderLocked by rememberSaveable { mutableStateOf(false) }
    // key = "layerId.fieldId"
    var answers by rememberSaveable { mutableStateOf<Map<String, String>>(emptyMap()) }
    var fieldsChecked by rememberSaveable { mutableStateOf(false) }

    val pool = PacketBuilder.pool(scenario)
    val byId = (scenario.layers + scenario.distractors).associateBy { it.id }
    val correctCount = PacketBuilder.correctFields(scenario, answers)
    val total = PacketBuilder.totalFields(scenario)

    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(scenario.taskRu, icon = Icons.Rounded.Construction) }
        item {
            PlainCard {
                Text(stringResource(R.string.builder_step_layers), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.builder_outer_hint), style = MaterialTheme.typography.bodySmall)
                if (chosen.isEmpty()) Text(stringResource(R.string.builder_empty), style = MaterialTheme.typography.bodyMedium)
                chosen.forEachIndexed { i, id ->
                    val layer = byId.getValue(id)
                    val bad = orderCheck?.let { i in it.misplaced || i in it.foreign } == true
                    val ok = orderCheck != null && !bad
                    FilterChip(
                        selected = ok,
                        enabled = !orderLocked,
                        onClick = { chosen = chosen - id; orderCheck = null },
                        label = { Text("${i + 1}. ${layer.name}") },
                        modifier = Modifier.fillMaxWidth().testTag("builder_chosen_$i")
                    )
                    if (bad && id !in scenario.layers.map { it.id }) {
                        Text(layer.whyNotRu, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (!orderLocked) {
                    Text(stringResource(R.string.builder_available), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        pool.filter { it.id !in chosen }.forEach { layer ->
                            AssistChip(
                                onClick = { chosen = chosen + layer.id; orderCheck = null },
                                label = { Text(layer.name) },
                                modifier = Modifier.testTag("builder_pool_${layer.id}")
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val r = PacketBuilder.checkOrder(scenario, chosen)
                            orderCheck = r
                            orderLocked = r.complete
                        },
                        enabled = chosen.isNotEmpty(),
                        modifier = Modifier.testTag("builder_check_order")
                    ) { Text(stringResource(R.string.builder_check_order)) }
                }
                orderCheck?.let { r ->
                    if (r.complete) {
                        Text(stringResource(R.string.builder_order_ok), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(stringResource(R.string.builder_order_bad), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        if (r.missingCount > 0) Text(stringResource(R.string.builder_order_missing, r.missingCount), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (orderLocked) {
            item { Text(stringResource(R.string.builder_step_fields), style = MaterialTheme.typography.titleSmall) }
            items(scenario.layers.filter { it.fields.isNotEmpty() }, key = { it.id }) { layer ->
                PlainCard {
                    Text(layer.name, style = MaterialTheme.typography.titleSmall)
                    Text(layer.roleRu, style = MaterialTheme.typography.bodySmall)
                    layer.fields.forEach { field ->
                        val key = PacketBuilder.fieldKey(layer.id, field.id)
                        Text(field.nameRu, style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PacketBuilder.options(scenario, layer, field).forEach { opt ->
                                FilterChip(
                                    selected = answers[key] == opt,
                                    enabled = !(fieldsChecked && correctCount == total),
                                    onClick = { answers = answers + (key to opt); fieldsChecked = false },
                                    label = { Text(opt) },
                                    modifier = Modifier.testTag("builder_opt_${layer.id}_${field.id}_$opt")
                                )
                            }
                        }
                        if (fieldsChecked) {
                            val ok = answers[key] == field.correct
                            Text(
                                if (ok) field.whyRu else "✗ " + field.whyRu,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { fieldsChecked = true },
                        modifier = Modifier.testTag("builder_check_fields")
                    ) { Text(stringResource(R.string.builder_check_fields)) }
                }
                if (fieldsChecked) {
                    Spacer(Modifier.height(8.dp))
                    InfoNote(
                        if (correctCount == total) stringResource(R.string.builder_fields_done)
                        else stringResource(R.string.builder_fields_score, correctCount, total),
                        accent = if (correctCount == total) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        item {
            TextButton(
                onClick = { chosen = emptyList(); orderCheck = null; orderLocked = false; answers = emptyMap(); fieldsChecked = false },
                modifier = Modifier.testTag("builder_reset")
            ) { Text(stringResource(R.string.builder_reset)) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

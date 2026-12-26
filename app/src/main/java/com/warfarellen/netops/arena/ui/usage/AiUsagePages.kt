package com.warfarellen.netops.arena.ui.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiService
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MetricCell
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.RateGeneration
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.titleRes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LOCALE = AppLanguage.current.locale

/** Cents and larger sums with two digits, smaller ones with as many as it takes to see something. */
internal fun money(value: Double, currency: String = "USD"): String {
    val size = kotlin.math.abs(value)
    val text = when {
        size == 0.0 || size >= 0.1 -> "%.2f"
        size >= 0.001 -> "%.4f"
        else -> "%.6f"
    }.format(Locale.ROOT, size)
    val sign = if (value < 0) "−" else ""
    return when (currency) {
        "USD" -> "$sign$$text"
        "CNY" -> "$sign¥$text"
        else -> "$sign$text $currency"
    }
}

private fun price(value: Double): String = "$" + java.math.BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

/** 1234567 as "1 234 567", with spaces that do not break the line. */
internal fun count(value: Long): String = "%,d".format(Locale.ROOT, value).replace(',', '\u00A0')

internal fun moment(millis: Long): String = SimpleDateFormat("d MMM, HH:mm", LOCALE).format(Date(millis))

@Composable
private fun activityTitle(activity: AiActivity?): String = stringResource(activity?.titleRes() ?: R.string.ai_usage_other)

@Composable
private fun cost(totals: AiUsageTotals): String = when {
    totals.costUsd != null -> money(totals.costUsd)
    totals.unpriced > 0 -> stringResource(R.string.ai_usage_no_cost)
    else -> "—"
}

@Composable
private fun Cost(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)

/** The page connected to [controller]; the balance is asked for each time the page opens. */
@Composable
fun AiUsageRoute(controller: AiUsageController, onOpenSpeed: () -> Unit, onOpenRun: (String) -> Unit) {
    val report by controller.report.collectAsStateWithLifecycle()
    val period by controller.period.collectAsStateWithLifecycle()
    val balances by controller.balances.collectAsStateWithLifecycle()
    LaunchedEffect(controller) { controller.refreshBalances() }
    AiUsagePage(
        report, period, balances, onPeriod = controller::setPeriod, onRefresh = controller::refreshBalances,
        onPrice = controller::setPrice, onClear = controller::clearLog, onOpenRun = onOpenRun, onOpenSpeed = onOpenSpeed
    )
}

@Composable
fun AiUsageRunRoute(controller: AiUsageController, runId: String) {
    val report by controller.report.collectAsStateWithLifecycle()
    AiUsageRunPage(report ?: return, runId)
}

@Composable
internal fun AiUsagePage(
    report: AiUsageReport?,
    period: AiUsagePeriod,
    balances: List<KeyBalance>,
    onPeriod: (AiUsagePeriod) -> Unit,
    onRefresh: () -> Unit,
    onPrice: (host: String, model: String, AiPrice?) -> Unit,
    onClear: () -> Unit,
    onOpenRun: (String) -> Unit,
    onOpenSpeed: () -> Unit = {}
) {
    var pricing by remember { mutableStateOf<AiModelUsage?>(null) }
    var askClear by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("ai_usage_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "balance") { Balances(balances, onRefresh) }
        item(key = "period") { PeriodFilter(period, onPeriod) }
        when {
            report == null -> item(key = "loading") { BusySpinner() }
            report.runs.isEmpty() -> item(key = "empty") { Text(stringResource(R.string.ai_usage_empty), style = MaterialTheme.typography.bodyMedium) }
            else -> {
                item(key = "totals") { Totals(report.totals) }
                item(key = "speed") {
                    ListGroup {
                        ListRow(
                            stringResource(R.string.ai_speed_title),
                            subtitle = stringResource(R.string.ai_speed_subtitle),
                            icon = Icons.Rounded.Speed,
                            tag = "ai_usage_speed",
                            onClick = onOpenSpeed
                        )
                    }
                }
                item(key = "activities") { Activities(report.byActivity) }
                item(key = "models") { Models(report.byModel, onEdit = { pricing = it }) }
                item(key = "log") { SectionTitle(stringResource(R.string.ai_usage_log)) }
                itemsIndexed(report.runs, key = { _, run -> run.id }) { i, run ->
                    if (i > 0) ListDivider(inset = 0.dp)
                    RunRow(run, onOpenRun)
                }
                item(key = "clear") {
                    TextButton(onClick = { askClear = true }, modifier = Modifier.testTag("ai_usage_clear")) {
                        Text(stringResource(R.string.ai_usage_clear), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    pricing?.let { model ->
        PriceDialog(model, onSave = { onPrice(model.host, model.model, it); pricing = null }, onDismiss = { pricing = null })
    }
    if (askClear) {
        AlertDialog(
            onDismissRequest = { askClear = false },
            title = { Text(stringResource(R.string.ai_usage_clear)) },
            text = { Text(stringResource(R.string.ai_usage_clear_text)) },
            confirmButton = {
                TextButton(onClick = { askClear = false; onClear() }, modifier = Modifier.testTag("ai_usage_clear_confirm")) {
                    Text(stringResource(R.string.ai_usage_clear_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { askClear = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
        )
    }
}

@Composable
internal fun PeriodFilter(period: AiUsagePeriod, onPeriod: (AiUsagePeriod) -> Unit) {
    val titles = listOf(R.string.ai_usage_today, R.string.ai_usage_week, R.string.ai_usage_month, R.string.ai_usage_all)
    FilterDropdown(
        label = stringResource(R.string.ai_usage_period),
        options = titles.map { stringResource(it) },
        selectedIndex = period.ordinal,
        onSelect = { onPeriod(AiUsagePeriod.entries[it]) },
        tags = AiUsagePeriod.entries.map { "ai_usage_period_${it.name}" },
        tag = "ai_usage_period"
    )
}

@Composable
internal fun Balances(balances: List<KeyBalance>, onRefresh: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(
        stringResource(R.string.ai_usage_balance),
        actionLabel = stringResource(R.string.ai_usage_balance_refresh).takeIf { balances.any { it.state != KeyBalance.State.NotOffered } },
        actionTag = "ai_usage_refresh",
        onAction = onRefresh
    )
    if (balances.isEmpty()) {
        Text(stringResource(R.string.ai_usage_balance_no_keys), style = MaterialTheme.typography.bodyMedium)
        return@Column
    }
    balances.forEachIndexed { i, key ->
        PlainCard(Modifier.testTag("ai_usage_balance_$i")) {
            Text(key.title, style = MaterialTheme.typography.titleSmall)
            when (val state = key.state) {
                KeyBalance.State.Loading -> Note(stringResource(R.string.ai_usage_balance_loading))
                KeyBalance.State.NotOffered -> Note(stringResource(R.string.ai_usage_balance_not_offered))
                is KeyBalance.State.Failed -> Note(state.message, MaterialTheme.colorScheme.error)
                is KeyBalance.State.Known -> when (val b = state.balance) {
                    is AiBalance.Left -> Text(b.amounts.joinToString(" · ") { money(it.value, it.currency) }, style = MaterialTheme.typography.headlineSmall)
                    is AiBalance.KeyLimit -> {
                        Text(money(b.left), style = MaterialTheme.typography.headlineSmall)
                        Note(stringResource(R.string.ai_usage_balance_limit, money(b.limit)))
                    }
                    is AiBalance.Characters -> {
                        Text(count((b.limit - b.used).coerceAtLeast(0)), style = MaterialTheme.typography.headlineSmall)
                        Note(stringResource(R.string.ai_usage_balance_characters, count(b.limit)) + b.resetAtMillis?.let { " · " + stringResource(R.string.ai_usage_balance_reset, moment(it)) }.orEmpty())
                    }
                    is AiBalance.Spent -> {
                        Text(money(b.amount), style = MaterialTheme.typography.headlineSmall)
                        Note(stringResource(R.string.ai_usage_balance_spent))
                    }
                }
            }
            Note(key.models.joinToString(", "))
        }
    }
}

@Composable
private fun Totals(totals: AiUsageTotals) = PlainCard(Modifier.testTag("ai_usage_totals")) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCell(cost(totals), stringResource(R.string.ai_usage_cost), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        MetricCell(count(totals.input + totals.output), stringResource(R.string.ai_usage_tokens), Modifier.weight(1.3f))
        MetricCell(count(totals.requests.toLong()), stringResource(R.string.ai_usage_requests), Modifier.weight(0.8f))
    }
    Text(stringResource(R.string.ai_usage_input, count(totals.input), count(totals.cached)), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.ai_usage_output, count(totals.output), count(totals.reasoning)), style = MaterialTheme.typography.bodyMedium)
    if (totals.characters > 0) Text(stringResource(R.string.ai_usage_read_aloud, count(totals.characters)), style = MaterialTheme.typography.bodyMedium)
    if (totals.unpriced > 0) Note(stringResource(R.string.ai_usage_unpriced, totals.unpriced), MaterialTheme.colorScheme.tertiary)
    if (totals.uncounted > 0) Note(stringResource(R.string.ai_usage_uncounted, totals.uncounted))
    Note(stringResource(R.string.ai_usage_estimate))
}

@Composable
private fun Activities(list: List<Pair<AiActivity?, AiUsageTotals>>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(stringResource(R.string.ai_usage_by_activity))
    ListGroup {
        list.forEachIndexed { i, (activity, totals) ->
            if (i > 0) ListDivider(inset = 14.dp)
            ListRow(
                activityTitle(activity),
                subtitle = tokensAndRequests(totals),
                tag = "ai_usage_activity_${activity?.name ?: "OTHER"}",
                trailing = { Cost(cost(totals)) }
            )
        }
    }
}

@Composable
private fun tokensAndRequests(totals: AiUsageTotals): String =
    (if (totals.input + totals.output > 0 || totals.characters == 0L) stringResource(R.string.ai_usage_tokens) + ":\u00A0${count(totals.input + totals.output)}"
    else stringResource(R.string.ai_usage_characters) + ":\u00A0${count(totals.characters)}") + " · " +
        stringResource(R.string.ai_usage_requests) + ":\u00A0${totals.requests}"

@Composable
private fun Models(list: List<AiModelUsage>, onEdit: (AiModelUsage) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(stringResource(R.string.ai_usage_by_model), caption = stringResource(R.string.ai_usage_by_model_caption))
    ListGroup {
        list.forEachIndexed { i, m ->
            if (i > 0) ListDivider(inset = 14.dp)
            val price = when {
                m.isCostReported -> stringResource(R.string.ai_usage_model_price_reported)
                m.price != null && m.price.characters > 0 -> stringResource(R.string.ai_usage_model_price_characters, price(m.price.characters))
                m.price != null -> stringResource(R.string.ai_usage_model_price, price(m.price.input), price(m.price.cached), price(m.price.output))
                else -> stringResource(R.string.ai_usage_model_price_unknown)
            }
            ListRow(
                m.model,
                subtitle = price,
                tag = "ai_usage_model_${m.model}",
                trailing = { Cost(cost(m.totals)) },
                onClick = if (m.isCostReported) null else { { onEdit(m) } }
            )
        }
    }
}

@Composable
private fun RunRow(run: AiUsageRun, onOpen: (String) -> Unit) {
    val problems = run.calls.count { it.error.isNotEmpty() }
    val stopped = run.calls.any { it.isStopped }
    ListRow(
        run.title.ifBlank { activityTitle(run.activity) },
        subtitle = listOfNotNull(
            moment(run.startedAtMillis), tokensAndRequests(run.totals),
            run.score?.let { stringResource(R.string.ai_usage_row_score, it) },
            stringResource(R.string.ai_usage_problems, problems).takeIf { problems > 0 },
            stringResource(R.string.ai_usage_call_stopped).lowercase().takeIf { stopped }
        ).joinToString(" · "),
        tag = "ai_usage_run_${run.id}",
        trailing = { Cost(cost(run.totals)) },
        onClick = { onOpen(run.id) }
    )
}

@Composable
internal fun AiUsageRunPage(report: AiUsageReport, runId: String) {
    val run = report.runs.firstOrNull { it.id == runId }
    LazyColumn(
        Modifier.fillMaxSize().testTag("ai_usage_run_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (run == null) {
            item(key = "gone") { Text(stringResource(R.string.ai_usage_run_gone), style = MaterialTheme.typography.bodyMedium) }
            return@LazyColumn
        }
        item(key = "title") {
            Column {
                Text(run.title.ifBlank { activityTitle(run.activity) }, style = MaterialTheme.typography.titleLarge)
                Note(activityTitle(run.activity) + " · " + moment(run.startedAtMillis))
            }
        }
        item(key = "rating") { RateGeneration(run.id) }
        item(key = "totals") { Totals(run.totals) }
        itemsIndexed(run.calls, key = { _, call -> call.id }) { _, call -> CallCard(call) }
    }
}

@Composable
private fun CallCard(call: AiCallEntity) = PlainCard {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(call.model, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Cost(cost(AiUsageTotals.of(listOf(call))))
    }
    Text(
        if (call.characters > 0 && call.inputTokens + call.outputTokens == 0) stringResource(R.string.ai_usage_read_aloud, count(call.characters.toLong()))
        else if (call.isCounted) stringResource(
            R.string.ai_usage_call_tokens, count(call.inputTokens.toLong()), count(call.cachedTokens.toLong()),
            count(call.outputTokens.toLong()), count(call.reasoningTokens.toLong())
        ) else stringResource(R.string.ai_usage_call_uncounted),
        style = MaterialTheme.typography.bodyMedium
    )
    val seconds = "%.1f".format(LOCALE, call.durationMs / 1000.0)
    Note(SimpleDateFormat("HH:mm:ss", LOCALE).format(Date(call.startedAtMillis)) + " · " + stringResource(R.string.ai_usage_call_seconds, seconds))
    if (call.isStopped) Note(stringResource(R.string.ai_usage_call_stopped), MaterialTheme.colorScheme.tertiary)
    if (call.error.isNotEmpty()) Note(call.error, MaterialTheme.colorScheme.error)
}

@Composable
private fun PriceDialog(model: AiModelUsage, onSave: (AiPrice?) -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.ai_usage_price_title)) },
    text = { PriceForm(model, onSave) },
    confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
)

/** Apart from its dialog, because screen tests hang on text fields inside dialogs. */
@Composable
internal fun PriceForm(model: AiModelUsage, onSave: (AiPrice?) -> Unit) {
    fun text(value: Double?) = value?.let { price(it).drop(1) }.orEmpty()
    var input by remember { mutableStateOf(text(model.price?.input)) }
    var cached by remember { mutableStateOf(text(model.price?.cached)) }
    var output by remember { mutableStateOf(text(model.price?.output)) }
    var characters by remember { mutableStateOf(text(model.price?.characters?.takeIf { it > 0 })) }
    // Voices whose service counts characters have no tokens to set a price for.
    val isByCharacters = model.totals.characters > 0 && model.totals.input + model.totals.output == 0L
    fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    // Not every service has a cache, and then cached input costs the same.
    val cachedOrInput = if (cached.isBlank()) number(input) else number(cached)
    val price = if (isByCharacters) number(characters)?.let { AiPrice(0.0, 0.0, 0.0, it) } else number(input)?.let { i -> cachedOrInput?.let { c -> number(output)?.let { AiPrice(i, c, it) } } }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(model.model, style = MaterialTheme.typography.titleSmall)
        Note(stringResource(if (isByCharacters) R.string.ai_usage_price_text_characters else R.string.ai_usage_price_text))
        if (AiService.byHost(model.host) == AiService.DEEPSEEK) Note(stringResource(R.string.ai_usage_price_peak))
        if (isByCharacters) PriceField(characters, { characters = it }, R.string.ai_usage_price_characters, "characters")
        else {
            PriceField(input, { input = it }, R.string.ai_usage_price_input, "input")
            PriceField(cached, { cached = it }, R.string.ai_usage_price_cached, "cached")
            PriceField(output, { output = it }, R.string.ai_usage_price_output, "output")
        }
        Button(onClick = { onSave(price) }, enabled = price != null, modifier = Modifier.fillMaxWidth().testTag("ai_usage_price_save")) {
            Text(stringResource(R.string.ai_usage_price_save))
        }
        if (model.isPriceEdited) {
            TextButton(onClick = { onSave(null) }, modifier = Modifier.testTag("ai_usage_price_reset")) { Text(stringResource(R.string.ai_usage_price_reset)) }
        }
    }
}

@Composable
private fun PriceField(value: String, onChange: (String) -> Unit, label: Int, tag: String) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(stringResource(label)) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = Modifier.fillMaxWidth().testTag("ai_usage_price_$tag")
)

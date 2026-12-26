package com.warfarellen.netops.arena.ui.usage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.titleRes
import kotlin.math.roundToInt

/** More dots than this only cover each other. */
private const val MAX_DOTS = 300

/** Told apart by colour-blind readers in any pair, which holds for three colours at most; other models are grey. */
private val DOTS_DARK = listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888))
private val DOTS_LIGHT = listOf(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894))

private fun decimal(value: Double): String =
    if (value >= 10) count(value.roundToInt().toLong()) else "%.1f".format(AppLanguage.current.locale, value)

/** "14,3 с" or "2 мин 5 с". */
@Composable
private fun duration(millis: Long): String {
    val seconds = millis / 1000.0
    if (seconds < 60) return stringResource(R.string.ai_usage_call_seconds, decimal(seconds))
    val whole = seconds.roundToInt()
    return stringResource(R.string.ai_speed_minutes, whole / 60, whole % 60)
}

@Composable
private fun rate(tokensPerSecond: Double): String = stringResource(R.string.ai_speed_rate, decimal(tokensPerSecond))

@Composable
fun AiSpeedRoute(controller: AiUsageController) {
    val report by controller.report.collectAsStateWithLifecycle()
    val period by controller.period.collectAsStateWithLifecycle()
    AiSpeedPage(report?.speed, period, controller::setPeriod, report?.quality ?: AiQualityReport())
}

@Composable
internal fun AiSpeedPage(all: AiSpeedReport?, period: AiUsagePeriod, onPeriod: (AiUsagePeriod) -> Unit, quality: AiQualityReport = AiQualityReport()) {
    var chosen by rememberSaveable { mutableStateOf<AiActivity?>(null) }
    val modes = all?.byActivity.orEmpty().map { it.first }
    // The chosen mode may have no requests in another period.
    val mode = chosen?.takeIf { it in modes }
    val report = remember(all, mode) { all?.only(mode) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("ai_speed_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "period") { PeriodFilter(period, onPeriod) }
        if (report == null) {
            item(key = "loading") { BusySpinner() }
            return@LazyColumn
        }
        if (report.calls.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.ai_speed_empty), style = MaterialTheme.typography.bodyMedium) }
            return@LazyColumn
        }
        item(key = "mode") {
            FilterDropdown(
                label = stringResource(R.string.ai_speed_mode),
                options = listOf(stringResource(R.string.ai_speed_all_modes)) + modes.map { stringResource(it.titleRes()) },
                selectedIndex = modes.indexOf(mode) + 1,
                onSelect = { chosen = modes.getOrNull(it - 1) },
                tags = listOf("ai_speed_mode_ALL") + modes.map { "ai_speed_mode_${it.name}" },
                tag = "ai_speed_mode"
            )
        }
        if (mode == null) item(key = "scores") { ScoreByModel(quality, report) }
        val scored = quality.byActivity.filter { mode == null || it.first == mode }
        if (scored.isNotEmpty()) item(key = "score_per_token") { ScorePerTokens(scored, report) }
        item(key = "models") { SpeedByModel(report) }
        item(key = "dots") { TimeAndSize(report) }
        item(key = "modes") { TimeByMode(report) }
        item(key = "about") { Note(stringResource(R.string.ai_speed_about)) }
    }
}

@Composable
private fun labelOf(model: SpeedModel, report: AiSpeedReport): String =
    if (report.models.count { it.model == model.model } > 1) "${model.model} (${model.host})" else model.model

@Composable
private fun colorOf(model: SpeedModel, report: AiSpeedReport): Color {
    val colors = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) DOTS_DARK else DOTS_LIGHT
    return colors.getOrNull(report.models.indexOf(model)) ?: MaterialTheme.colorScheme.onSurfaceVariant
}

/** A bar whose length is [share] of the longest one, with its value at the tip. */
@Composable
private fun Bar(share: Float, value: String, color: Color) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val longest = maxWidth - 104.dp
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(maxOf(longest * share, 2.dp)).height(14.dp)
                .background(color, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
        )
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun SpeedByModel(report: AiSpeedReport) = PlainCard(Modifier.testTag("ai_speed_models")) {
    Text(stringResource(R.string.ai_speed_by_model), style = MaterialTheme.typography.titleSmall)
    Note(stringResource(R.string.ai_speed_by_model_caption))
    val best = report.byModel.maxOf { it.tokensPerSecond }
    report.byModel.forEach { stat ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(labelOf(stat.model, report), style = MaterialTheme.typography.bodyMedium)
            Bar((stat.tokensPerSecond / best).toFloat(), rate(stat.tokensPerSecond), MaterialTheme.colorScheme.primary)
            Note(stringResource(R.string.ai_speed_typical, duration(stat.typicalMs), count(stat.typicalOutput.toLong()), stat.requests))
        }
    }
}

@Composable
private fun TimeByMode(report: AiSpeedReport) = PlainCard(Modifier.testTag("ai_speed_modes")) {
    Text(stringResource(R.string.ai_speed_by_mode), style = MaterialTheme.typography.titleSmall)
    Note(stringResource(R.string.ai_speed_by_mode_caption))
    // One scale for all modes, so the bars of different modes can be compared too.
    val longest = report.byActivity.maxOf { (_, stats) -> stats.maxOf { it.typicalMs } }
    report.byActivity.forEach { (mode, stats) ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(mode.titleRes()), style = MaterialTheme.typography.titleSmall)
            stats.forEach { stat ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(labelOf(stat.model, report), style = MaterialTheme.typography.bodyMedium)
                    Bar(stat.typicalMs.toFloat() / longest, duration(stat.typicalMs), MaterialTheme.colorScheme.primary)
                    Note(stringResource(R.string.ai_speed_mode_row, count(stat.typicalOutput.toLong()), rate(stat.tokensPerSecond), stat.requests))
                }
            }
        }
    }
}

@Composable
private fun ScoreByModel(quality: AiQualityReport, report: AiSpeedReport) = PlainCard(Modifier.testTag("ai_quality_models")) {
    Text(stringResource(R.string.ai_quality_by_model), style = MaterialTheme.typography.titleSmall)
    if (quality.byModel.isEmpty()) {
        Note(stringResource(R.string.ai_quality_none))
        return@PlainCard
    }
    Note(stringResource(R.string.ai_quality_by_model_caption))
    quality.byModel.forEach { stat ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(labelOf(stat.model, report), style = MaterialTheme.typography.bodyMedium)
            Bar((stat.averageScore / 10).toFloat(), score(stat.averageScore), MaterialTheme.colorScheme.primary)
            val tokens = count(stat.typicalTokens)
            Note(
                if (stat.typicalCostUsd == null) stringResource(R.string.ai_quality_model_row, tokens, stat.rated)
                else stringResource(R.string.ai_quality_model_row_cost, tokens, stat.rated, money(stat.typicalCostUsd))
            )
        }
    }
}

@Composable
private fun ScorePerTokens(modes: List<Pair<AiActivity, List<QualityStat>>>, report: AiSpeedReport) = PlainCard(Modifier.testTag("ai_quality_modes")) {
    Text(stringResource(R.string.ai_quality_per_tokens), style = MaterialTheme.typography.titleSmall)
    Note(stringResource(R.string.ai_quality_per_tokens_caption))
    modes.forEach { (mode, stats) ->
        // Each mode has its own scale: a course spends a hundred times more than a chat reply.
        val best = stats.maxOf { it.pointsPerThousand ?: 0.0 }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(mode.titleRes()), style = MaterialTheme.typography.titleSmall)
            stats.forEach { stat ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(labelOf(stat.model, report), style = MaterialTheme.typography.bodyMedium)
                    stat.pointsPerThousand?.let {
                        Bar((it / best).toFloat(), stringResource(R.string.ai_quality_points, small(it)), MaterialTheme.colorScheme.primary)
                    }
                    val tokens = count(stat.typicalTokens)
                    Note(
                        if (stat.typicalCostUsd == null) stringResource(R.string.ai_quality_mode_row, score(stat.averageScore), tokens, stat.rated)
                        else stringResource(R.string.ai_quality_mode_row_cost, score(stat.averageScore), tokens, stat.rated, money(stat.typicalCostUsd))
                    )
                }
            }
        }
    }
    Note(stringResource(R.string.ai_quality_about))
}

private fun score(value: Double): String = "%.1f".format(AppLanguage.current.locale, value)

/** A long course gives hundredths of a point per thousand tokens. */
private fun small(value: Double): String = (if (value >= 1) "%.1f" else if (value >= 0.01) "%.2f" else "%.4f").format(AppLanguage.current.locale, value)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeAndSize(report: AiSpeedReport) = PlainCard(Modifier.testTag("ai_speed_dots")) {
    val calls = remember(report) { report.calls.take(MAX_DOTS) }
    var selected by remember(report) { mutableStateOf<AiCallEntity?>(null) }
    Text(stringResource(R.string.ai_speed_dots), style = MaterialTheme.typography.titleSmall)
    Note(stringResource(R.string.ai_speed_dots_caption))
    val shown = report.byModel.map { it.model }.sortedBy { report.models.indexOf(it) }
    val (named, others) = shown.partition { report.models.indexOf(it) < DOTS_DARK.size }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        named.forEach { LegendItem(labelOf(it, report), colorOf(it, report)) }
        if (others.isNotEmpty()) LegendItem(
            others.singleOrNull()?.let { labelOf(it, report) } ?: stringResource(R.string.ai_speed_other_models),
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Dots(calls, shown.associateWith { colorOf(it, report) }, selected) { selected = it }
    val call = selected
    if (call == null) Note(stringResource(R.string.ai_speed_dots_tap)) else Column(Modifier.testTag("ai_speed_selected")) {
        Text(labelOf(call.speedModel, report), style = MaterialTheme.typography.bodyMedium)
        val mode = AiActivity.modes.first { it.name == call.activity }
        Note(call.title.ifBlank { stringResource(mode.titleRes()) } + " · " + moment(call.startedAtMillis))
        Note(
            stringResource(
                R.string.ai_speed_selected, duration(call.durationMs), count(call.outputTokens.toLong()), count(call.reasoningTokens.toLong()),
                rate(call.outputTokens * 1000.0 / call.durationMs)
            )
        )
    }
}

@Composable
private fun LegendItem(text: String, color: Color) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
}

/** Every answer as a dot: its size in tokens to the right, the wait upwards. A tap picks the nearest one. */
@Composable
private fun Dots(calls: List<AiCallEntity>, colors: Map<SpeedModel, Color>, selected: AiCallEntity?, onSelect: (AiCallEntity?) -> Unit) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val ink = MaterialTheme.colorScheme.onSurface
    val times = remember(calls) { axisTicks(calls.maxOf { it.durationMs } / 1000.0) }
    val sizes = remember(calls) { axisTicks(calls.maxOf { it.outputTokens }.toDouble()) }
    val timeLabels = times.map { measurer.measure(if (times.last() < 5) decimal(it) else count(it.toLong()), labelStyle, maxLines = 1) }
    val sizeLabels = sizes.map { measurer.measure(count(it.toLong()), labelStyle, maxLines = 1) }
    val density = LocalDensity.current
    fun px(dp: Dp) = with(density) { dp.toPx() }
    val left = timeLabels.maxOf { it.size.width } + px(6.dp)
    val right = sizeLabels.last().size.width / 2f
    val top = px(8.dp)
    val bottom = sizeLabels.first().size.height + px(6.dp)
    fun place(call: AiCallEntity, width: Float, height: Float) = Offset(
        left + (width - left - right) * (call.outputTokens / sizes.last()).toFloat(),
        height - bottom - (height - top - bottom) * (call.durationMs / 1000.0 / times.last()).toFloat()
    )
    val about = stringResource(R.string.ai_speed_dots_description, calls.size)
    Canvas(
        Modifier.fillMaxWidth().height(220.dp).testTag("ai_speed_canvas").semantics { contentDescription = about }
            .pointerInput(calls) {
                detectTapGestures { tap ->
                    val nearest = calls.minBy { (place(it, size.width.toFloat(), size.height.toFloat()) - tap).getDistanceSquared() }
                    onSelect(nearest.takeIf { (place(it, size.width.toFloat(), size.height.toFloat()) - tap).getDistance() <= 32.dp.toPx() })
                }
            }
    ) {
        times.forEachIndexed { i, t ->
            val y = size.height - bottom - (size.height - top - bottom) * (t / times.last()).toFloat()
            drawLine(grid, Offset(left, y), Offset(size.width - right, y), 1.dp.toPx())
            val label = timeLabels[i]
            drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, y - label.size.height / 2f))
        }
        var free = 0f
        sizes.forEachIndexed { i, s ->
            val label = sizeLabels[i]
            val x = left + (size.width - left - right) * (s / sizes.last()).toFloat() - label.size.width / 2f
            if (x >= free) {
                drawText(label, topLeft = Offset(x, size.height - label.size.height))
                free = x + label.size.width + 8.dp.toPx()
            }
        }
        // The newest is drawn last, over the older ones.
        calls.asReversed().forEach { call ->
            val at = place(call, size.width, size.height)
            drawCircle(surface, 6.dp.toPx(), at)
            drawCircle(colors.getValue(call.speedModel), 4.5.dp.toPx(), at)
        }
        selected?.let {
            val at = place(it, size.width, size.height)
            drawCircle(ink, 9.dp.toPx(), at)
            drawCircle(surface, 7.dp.toPx(), at)
            drawCircle(colors.getValue(it.speedModel), 5.dp.toPx(), at)
        }
    }
}

package com.warfarellen.netops.arena.ui.usage

import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.local.AiCallEntity

/** A model at the address it was called at. */
data class SpeedModel(val host: String, val model: String)

/** How a model answered in one mode, or in all of them. */
data class SpeedStat(
    val model: SpeedModel,
    val requests: Int,
    /** The median, so that one stuck request does not spoil the picture. */
    val typicalMs: Long,
    val typicalOutput: Int,
    /** All received tokens, thoughts included, per second of waiting. */
    val tokensPerSecond: Double
) {
    companion object {
        fun of(model: SpeedModel, calls: List<AiCallEntity>) = SpeedStat(
            model, calls.size, median(calls.map { it.durationMs }), median(calls.map { it.outputTokens.toLong() }).toInt(),
            calls.sumOf { it.outputTokens.toLong() } * 1000.0 / calls.sumOf { it.durationMs }
        )

        private fun median(values: List<Long>): Long {
            val sorted = values.sorted()
            val middle = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
        }
    }
}

/**
 * Speed of answers of text models from the log: seconds of sound cannot be compared with them. Failed and stopped requests and the ones without a token count are left out, and so
 * are connection checks: their answer is one word, which says nothing about speed.
 */
data class AiSpeedReport(
    /** The newest first. */
    val calls: List<AiCallEntity>,
    /** The fastest first. */
    val byModel: List<SpeedStat>,
    /** Modes with most requests first, and inside them the models that answer sooner. */
    val byActivity: List<Pair<AiActivity, List<SpeedStat>>>,
    /** The most used first; decides the colours, so they stay when the page shows one mode. */
    val models: List<SpeedModel>
) {
    /** Only the requests of [activity]; null = all. */
    fun only(activity: AiActivity?): AiSpeedReport =
        if (activity == null) this else of(calls.filter { it.activity == activity.name }).copy(models = models)

    companion object {
        fun of(log: List<AiCallEntity>): AiSpeedReport {
            val calls = log.filter { it.isCounted && it.outputTokens > 0 && it.durationMs > 0 && !it.isStopped && it.error.isEmpty() && it.mode != null }
                .sortedByDescending { it.startedAtMillis }
            return AiSpeedReport(
                calls = calls,
                byModel = stats(calls).sortedByDescending { it.tokensPerSecond },
                byActivity = calls.groupBy { it.mode!! }.entries.sortedByDescending { it.value.size }
                    .map { (mode, list) -> mode to stats(list).sortedBy { it.typicalMs } },
                models = stats(calls).sortedByDescending { it.requests }.map { it.model }
            )
        }

        private fun stats(calls: List<AiCallEntity>) = calls.groupBy { it.speedModel }.map { (model, list) -> SpeedStat.of(model, list) }

        private val AiCallEntity.mode: AiActivity? get() = AiActivity.modes.firstOrNull { it.name == activity }
    }
}

internal val AiCallEntity.speedModel: SpeedModel get() = SpeedModel(host, model)

/** Round marks of an axis from zero to at least [max]. */
internal fun axisTicks(max: Double, count: Int = 4): List<Double> {
    if (max <= 0) return listOf(0.0, 1.0)
    val rough = max / count
    val power = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(rough)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * power >= rough * 0.999 } * power
    return (0..kotlin.math.ceil(max / step - 1e-9).toInt()).map { it * step }
}

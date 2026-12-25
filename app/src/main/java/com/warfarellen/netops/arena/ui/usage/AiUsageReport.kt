package com.warfarellen.netops.arena.ui.usage

import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiPriceEdits
import com.warfarellen.netops.arena.data.ai.AiPrices
import com.warfarellen.netops.arena.data.local.AiCallEntity
import java.util.Calendar

enum class AiUsagePeriod(private val days: Int?) {
    TODAY(1), WEEK(7), MONTH(30), ALL(null);

    /** The start of the first day of the period; today counts as a whole day. */
    fun startMillis(now: Long): Long {
        if (days == null) return 0
        return Calendar.getInstance().apply {
            timeInMillis = now
            listOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND).forEach { set(it, 0) }
            add(Calendar.DAY_OF_YEAR, 1 - days)
        }.timeInMillis
    }
}

data class AiUsageTotals(
    val requests: Int,
    val input: Long,
    val cached: Long,
    val output: Long,
    val reasoning: Long,
    /** Null when the cost of every request is unknown. */
    val costUsd: Double?,
    /** Requests whose tokens are known, but the price is not. */
    val unpriced: Int,
    /** Requests that ended without a token count: failed or stopped. */
    val uncounted: Int,
    /** Characters read aloud by services that count them; Gemini counts tokens as well. */
    val characters: Long = 0
) {
    companion object {
        fun of(calls: List<AiCallEntity>): AiUsageTotals {
            val priced = calls.mapNotNull { it.costUsd }
            return AiUsageTotals(
                requests = calls.size,
                input = calls.sumOf { it.inputTokens.toLong() },
                cached = calls.sumOf { it.cachedTokens.toLong() },
                output = calls.sumOf { it.outputTokens.toLong() },
                reasoning = calls.sumOf { it.reasoningTokens.toLong() },
                costUsd = priced.sum().takeIf { priced.isNotEmpty() },
                unpriced = calls.count { it.isCounted && it.costUsd == null },
                uncounted = calls.count { !it.isCounted },
                characters = calls.sumOf { it.characters.toLong() }
            )
        }
    }
}

/** One generation: everything the app asked the models for after one action of the player. */
data class AiUsageRun(
    val id: String,
    val title: String,
    val activity: AiActivity?,
    val startedAtMillis: Long,
    val totals: AiUsageTotals,
    val calls: List<AiCallEntity>,
    /** The player's rating from 1 to 10; null when there is none. */
    val score: Int? = null
) {
    val tokens: Long get() = totals.input + totals.output
}

data class AiModelUsage(
    val host: String,
    val model: String,
    val totals: AiUsageTotals,
    /** Null when the app does not know the price. DeepSeek is shown with its usual price. */
    val price: AiPrice?,
    val isPriceEdited: Boolean,
    /** The service names the cost itself, so a price is not needed. */
    val isCostReported: Boolean
)

data class AiUsageReport(
    val totals: AiUsageTotals,
    val byActivity: List<Pair<AiActivity?, AiUsageTotals>>,
    val byModel: List<AiModelUsage>,
    /** The newest first. */
    val runs: List<AiUsageRun>,
    val speed: AiSpeedReport,
    val quality: AiQualityReport
) {
    companion object {
        fun of(calls: List<AiCallEntity>, prices: AiPriceEdits, scores: Map<String, Int> = emptyMap()): AiUsageReport {
            val runs = calls.groupBy { it.runId }.map { (id, list) ->
                val sorted = list.sortedBy { it.startedAtMillis }
                val first = sorted.first()
                AiUsageRun(id, first.title, first.kind, first.startedAtMillis, AiUsageTotals.of(list), sorted, scores[id])
            }.sortedByDescending { it.startedAtMillis }
            return AiUsageReport(
                totals = AiUsageTotals.of(calls),
                byActivity = calls.groupBy { it.kind }.map { (kind, list) -> kind to AiUsageTotals.of(list) }.sortedWith(bySpending { it.second }),
                byModel = calls.groupBy { it.host to it.model }.map { (key, list) ->
                    val (host, model) = key
                    val edited = prices[host, model]
                    AiModelUsage(host, model, AiUsageTotals.of(list), edited ?: AiPrices.standard(host, model), edited != null, list.any { it.isCostReported })
                }.sortedWith(bySpending { it.totals }),
                runs = runs,
                speed = AiSpeedReport.of(calls),
                quality = AiQualityReport.of(runs)
            )
        }

        private fun <T> bySpending(totals: (T) -> AiUsageTotals): Comparator<T> =
            compareByDescending<T> { totals(it).costUsd ?: 0.0 }.thenByDescending { totals(it).input + totals(it).output }

        private val AiCallEntity.kind: AiActivity? get() = AiActivity.entries.firstOrNull { it.name == activity }
    }
}

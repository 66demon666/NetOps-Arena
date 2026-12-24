package com.warfarellen.netops.arena.ui.usage

import com.warfarellen.netops.arena.data.ai.AiActivity

/** What the player thinks of the generations of one model, in one mode or in all of them. */
data class QualityStat(
    val model: SpeedModel,
    /** Rated generations. */
    val rated: Int,
    /** From 1 to 10. */
    val averageScore: Double,
    /** Everything a usual rated generation spent: questions, answers and thoughts. Zero when the service told no tokens. */
    val typicalTokens: Long,
    /** Null when the price of the model is not known. */
    val typicalCostUsd: Double?,
    /** Points of the rating per 1000 spent tokens; null when nothing was counted. */
    val pointsPerThousand: Double?
) {
    companion object {
        internal fun of(model: SpeedModel, runs: List<AiUsageRun>): QualityStat {
            val counted = runs.filter { it.tokens > 0 }
            return QualityStat(
                model = model,
                rated = runs.size,
                averageScore = runs.map { it.score!! }.average(),
                typicalTokens = if (counted.isEmpty()) 0 else counted.map { it.tokens }.median().toLong(),
                typicalCostUsd = runs.mapNotNull { it.totals.costUsd }.takeIf { it.isNotEmpty() }?.median(),
                pointsPerThousand = counted.takeIf { it.isNotEmpty() }?.let { list -> list.sumOf { it.score!! } * 1000.0 / list.sumOf { it.tokens } }
            )
        }

        private fun <T> List<T>.median(): Double where T : Number, T : Comparable<T> {
            val sorted = sorted()
            return (sorted[(size - 1) / 2].toDouble() + sorted[size / 2].toDouble()) / 2
        }
    }
}

/** The player's ratings next to what the generations cost. */
data class AiQualityReport(
    /** The best first. */
    val byModel: List<QualityStat> = emptyList(),
    /** Modes with most ratings first, and inside them the models that give more for a token. */
    val byActivity: List<Pair<AiActivity, List<QualityStat>>> = emptyList()
) {
    companion object {
        fun of(runs: List<AiUsageRun>): AiQualityReport {
            // A generation may use several models; the one that wrote most of it answers for the result.
            val rated = runs.filter { it.score != null }.map { run ->
                run to run.calls.groupBy { it.speedModel }.maxBy { (_, calls) -> calls.sumOf { it.outputTokens } }.key
            }
            fun stats(list: List<Pair<AiUsageRun, SpeedModel>>) = list.groupBy({ it.second }, { it.first }).map { (model, r) -> QualityStat.of(model, r) }
            return AiQualityReport(
                byModel = stats(rated).sortedByDescending { it.averageScore },
                byActivity = rated.filter { it.first.activity != null }.groupBy { it.first.activity!! }.entries.sortedByDescending { it.value.size }
                    .map { (mode, list) -> mode to stats(list).sortedByDescending { it.pointsPerThousand ?: 0.0 } }
            )
        }
    }
}

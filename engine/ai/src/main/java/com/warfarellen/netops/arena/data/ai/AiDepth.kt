package com.warfarellen.netops.arena.data.ai

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Kinds of AI work; each has its own depth slider. */
enum class AiActivity { LESSON, QUIZ, TOPOLOGY, INCIDENT, ASSISTANT, DESIGN_REVIEW, CURRICULUM }

/**
 * How many passes the AI makes for an activity: [FAST] one call (cheap, for weak models and tight quotas),
 * [STANDARD] a plan plus generation plus checks that code can do, [DEEP] adds independent solver/critic passes.
 */
enum class AiDepth { FAST, STANDARD, DEEP }

/** Per-activity depth, stored as one string "LESSON=DEEP,QUIZ=FAST". Missing entries are [AiDepth.STANDARD]. */
@Immutable
data class AiDepthPrefs(val levels: Map<AiActivity, AiDepth> = emptyMap()) {
    operator fun get(activity: AiActivity): AiDepth = levels[activity] ?: AiDepth.STANDARD

    fun with(activity: AiActivity, depth: AiDepth): AiDepthPrefs = copy(levels = levels + (activity to depth))

    fun encode(): String = levels.entries.joinToString(",") { "${it.key.name}=${it.value.name}" }

    companion object {
        fun decode(raw: String?): AiDepthPrefs {
            if (raw.isNullOrBlank()) return AiDepthPrefs()
            val map = raw.split(',').mapNotNull { part ->
                val (k, v) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                val activity = AiActivity.entries.firstOrNull { it.name == k.trim() } ?: return@mapNotNull null
                val depth = AiDepth.entries.firstOrNull { it.name == v.trim() } ?: return@mapNotNull null
                activity to depth
            }.toMap()
            return AiDepthPrefs(map)
        }
    }
}

/** Shared helpers for multi-pass AI pipelines. */
object AiStages {
    /**
     * Runs [block] up to [attempts] times with exponential backoff (free-tier quotas and flaky mobile networks
     * fail the first call surprisingly often). Cancellation is never swallowed.
     */
    suspend fun <T> retrying(
        attempts: Int = 3,
        baseDelayMs: Long = 800,
        block: suspend () -> Result<T>
    ): Result<T> {
        var last: Result<T> = Result.failure(IllegalStateException("no attempts"))
        for (i in 0 until attempts) {
            last = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (last.isSuccess) return last
            if (i < attempts - 1) delay(baseDelayMs shl i)
        }
        return last
    }
}

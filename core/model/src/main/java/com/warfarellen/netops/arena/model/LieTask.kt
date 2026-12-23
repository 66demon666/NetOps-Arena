package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Catch the AI lying": confident statements about one topic, exactly one of which is false.
 * [lieIndex] is the hidden key: the app compares with it, the model never decides who is right about the place.
 * The false text lives only here and never goes to lessons.
 */
@Immutable
data class LieTask(
    val id: String,
    val title: String,
    val intro: String,
    val statements: List<String>,
    val lieIndex: Int,
    /** What the false statement should have said. */
    val truth: String,
    val proof: String,
    /** What the mistake costs in a real network. */
    val cost: String,
    /** 1 junior, 2 middle, 3 senior. */
    val level: Int = 1,
    val topicId: String? = null
)

object LieTaskCodec {
    fun encodeAll(tasks: List<LieTask>): String = JSONArray().also { arr ->
        tasks.forEach { t ->
            arr.put(
                JSONObject().put("id", t.id).put("title", t.title).put("intro", t.intro).put("statements", JSONArray(t.statements))
                    .put("lie", t.lieIndex).put("truth", t.truth).put("proof", t.proof).put("cost", t.cost)
                    .put("level", t.level).put("topicId", t.topicId ?: "")
            )
        }
    }.toString()

    /** Entries that cannot be played are skipped. */
    fun decodeAll(raw: String): List<LieTask> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val list = o.optJSONArray("statements") ?: return@mapNotNull null
            LieTask(
                id = o.optString("id"), title = o.optString("title"), intro = o.optString("intro"),
                statements = (0 until list.length()).map { list.optString(it) },
                lieIndex = o.optInt("lie", -1), truth = o.optString("truth"), proof = o.optString("proof"), cost = o.optString("cost"),
                level = o.optInt("level", 1), topicId = o.optString("topicId").ifBlank { null }
            ).takeIf { it.id.isNotBlank() && LieTaskGuard.problems(it).isEmpty() }
        }
    }
}

/** Structure rules every task has to meet, built-in or generated. */
object LieTaskGuard {
    val SIZE = 5..8

    fun problems(t: LieTask): List<String> = buildList {
        if (t.title.isBlank()) add("no title")
        if (t.statements.size !in SIZE) add("needs ${SIZE.first}-${SIZE.last} statements, got ${t.statements.size}")
        if (t.statements.any { it.isBlank() }) add("empty statement")
        if (t.statements.map(::squash).distinct().size != t.statements.size) add("repeated statements")
        val lie = t.statements.getOrNull(t.lieIndex)
        if (lie == null) add("the index of the false statement is out of range")
        else {
            if (squash(lie) == squash(t.truth)) add("the false statement is the same as the true one")
            // A statement of a very different size gives itself away.
            val others = t.statements.filterIndexed { i, _ -> i != t.lieIndex }.map { it.length }.average()
            if (lie.length > others * 2.2) add("the false statement is much longer than the others")
        }
        if (t.truth.isBlank()) add("no true version")
        if (t.proof.isBlank()) add("no proof")
        if (t.cost.isBlank()) add("no cost of the mistake")
    }

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}

/** One attempt at a [LieTask]. All verdicts about the place of the lie are made here, by code. */
@Immutable
data class LieRun(
    val taskId: String,
    /** Statements the player accused although they are true. */
    val missed: List<Int> = emptyList(),
    val isCaught: Boolean = false,
    val gaveUp: Boolean = false,
    /** The model confirmed that an accused statement is false too: the player wins, the key was incomplete. */
    val disputeWon: Boolean = false,
    val correction: String = "",
    /** Statements the player has checked and believes to be true. Only a note: nothing says whether that is right. */
    val cleared: Set<Int> = emptySet()
) {
    val isOver: Boolean get() = isCaught || gaveUp || disputeWon || missed.size >= MAX_MISSES
    val isWon: Boolean get() = isCaught || disputeWon
    val triesLeft: Int get() = MAX_MISSES - missed.size

    /** Statements still under suspicion. */
    fun suspects(task: LieTask): List<Int> = task.statements.indices.filter { it !in missed && it !in cleared }

    /** The last suspect cannot be cleared: one statement is false for certain. */
    fun toggleCleared(task: LieTask, index: Int): LieRun = when {
        isOver || index !in task.statements.indices || index in missed -> this
        index in cleared -> copy(cleared = cleared - index)
        suspects(task).size > 1 -> copy(cleared = cleared + index)
        else -> this
    }

    fun accuse(task: LieTask, index: Int, correction: String): LieRun = when {
        isOver || index !in task.statements.indices || index in missed -> this
        index == task.lieIndex -> copy(isCaught = true, correction = correction, cleared = cleared - index)
        else -> copy(missed = missed + index, correction = correction, cleared = cleared - index)
    }

    /** [isExplained]: the correction was judged right. A second try is worth half. */
    fun xp(level: Int, isExplained: Boolean): Int {
        if (!isWon) return 0
        val base = 20 + 10 * level.coerceIn(1, 3)
        return (if (missed.isEmpty() || disputeWon) base else base / 2) + (if (isExplained) 15 else 0)
    }

    companion object {
        const val MAX_MISSES = 2
    }
}

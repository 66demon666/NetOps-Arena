package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The best result of a case: [percent] of the maximum and the XP it was worth. */
@Immutable
data class DuelBest(val percent: Int, val xp: Int) {
    val isPassed: Boolean get() = percent >= PASS

    companion object {
        const val PASS = 60
    }
}

/** Cases written by a model and the best results of all cases, kept on the device. */
internal class DuelShelf<T>(
    private val store: AiConfigStore,
    private val name: String,
    private val encode: (List<T>) -> String,
    private val decode: (String) -> List<T>,
    private val id: (T) -> String,
    private val read: () -> Pair<List<T>, Map<String, DuelBest>>,
    private val write: (List<T>, Map<String, DuelBest>) -> Unit
) {
    private val lock = Mutex()
    private var isLoaded = false

    suspend fun load() = lock.withLock { readOnce() }

    suspend fun add(item: T) = change { items, best -> (listOf(item) + items).take(MAX) to best }
    suspend fun remove(itemId: String) = change { items, best -> items.filter { id(it) != itemId } to best - itemId }

    suspend fun score(itemId: String, percent: Int, xp: Int) {
        if (itemId.isBlank()) return
        change { items, best ->
            val old = best[itemId]
            items to best + (itemId to DuelBest(maxOf(percent, old?.percent ?: 0), maxOf(xp, old?.xp ?: 0)))
        }
    }

    private suspend fun change(step: (List<T>, Map<String, DuelBest>) -> Pair<List<T>, Map<String, DuelBest>>) = lock.withLock {
        // The list on disk must not be replaced by one that was never read.
        readOnce()
        val (items, best) = read().let { (i, b) -> step(i, b) }
        write(items, best)
        store.writeCache("${name}_cases", encode(items))
        store.writeCache("${name}_best", best.entries.joinToString(",") { "${it.key}:${it.value.percent}:${it.value.xp}" })
    }

    private suspend fun readOnce() {
        if (isLoaded) return
        val items = decode(store.readCache("${name}_cases"))
        val best = store.readCache("${name}_best").split(',').mapNotNull { e ->
            val p = e.split(':')
            if (p.size == 3) p[0] to DuelBest(p[1].toIntOrNull() ?: 0, p[2].toIntOrNull() ?: 0) else null
        }.toMap()
        val (nowItems, nowBest) = read()
        write((nowItems + items).distinctBy(id), best + nowBest)
        isLoaded = true
    }

    private companion object { const val MAX = 30 }
}

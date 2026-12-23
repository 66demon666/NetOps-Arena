package com.warfarellen.netops.arena.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.warfarellen.netops.arena.data.local.TopologyLayoutStore

/** Positions of the nodes of one scheme that survive leaving the screen and a restart of the app. */
@Stable
class TopologyLayoutState(private val store: TopologyLayoutStore, private val key: String) {
    var positions by mutableStateOf(store.positions(key))
        private set

    fun move(nodeId: String, x: Float, y: Float) = update(positions + (nodeId to (x to y)))

    /** Forgets every move: the nodes return to where the scheme itself puts them. */
    fun reset() = update(emptyMap())

    private fun update(next: Map<String, Pair<Float, Float>>) {
        positions = next
        store.save(key, next)
    }
}

/** For a scheme whose owner does not keep positions itself. [key] names the scheme across the whole app. */
@Composable
fun rememberTopologyLayout(key: String): TopologyLayoutState {
    val context = LocalContext.current
    return remember(key) { TopologyLayoutState(TopologyLayoutStore.shared(context), key) }
}

/** Alignment to the grid: on by default, one choice for all schemes. */
@Composable
internal fun rememberTopologyGridOn(): Pair<Boolean, (Boolean) -> Unit> {
    val prefs = LocalContext.current.getSharedPreferences("netops_ui", Context.MODE_PRIVATE)
    var isOn by remember { mutableStateOf(prefs.getBoolean("topology_grid", true)) }
    return isOn to { value ->
        isOn = value
        prefs.edit().putBoolean("topology_grid", value).apply()
    }
}

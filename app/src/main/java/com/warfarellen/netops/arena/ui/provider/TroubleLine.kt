package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

/** Something the player loses money on: who suffers, why, in which block and how much a second it costs. */
internal class Trouble(val people: Block, val reason: Reason, val block: Int, /** The queue that loses, when it is one. */ val port: String?, val cost: Double, /** Share of their traffic that is lost. */ val lost: Double, /** How many have no port. */ val waiting: Int, val flow: FlowResult?) {
    val key: String get() = "${people.id}/$block/$reason"

    /** The page where it can be seen. */
    fun view(live: Live): View {
        val b = live.world.block(block) ?: return View.City
        return if (b.device != null && port != null) View.Queue(b.device!!, port) else View.of(b)
    }

    companion object {
        /** All of them, the most expensive first. Only what is really worth doing something about. */
        fun all(live: Live): List<Trouble> {
            val w = live.world
            if (w.earned <= 0) return emptyList()
            return live.services.flatMap { (id, s) ->
                val people = w.block(id) ?: return@flatMap emptyList()
                val waiting = s.lines?.takeIf { people.peer == null }?.waiting?.roundToInt() ?: 0
                val loss = s.worst?.takeIf { s.quality < 0.93 && (s.lines?.served ?: 1.0) > 0 }
                listOfNotNull(
                    if (waiting >= 1) Trouble(people, Reason.NO_FREE_PORT, id, null, s.missed, 0.0, waiting, null) else null,
                    loss?.let { l ->
                        val port = if (w.block(l.block)?.type == BlockType.MMU) live.report.queues[l.block].orEmpty().maxByOrNull { it.value.missing * it.value.rate }?.takeIf { it.value.missing > 0.005 }?.key else null
                        val flow = live.report.flows.filter { f -> f.losses.any { it === l } }.maxByOrNull { it.rate }
                        Trouble(people, l.reason, l.block, port, if (s.quality > 0.02) s.income / s.quality * (1 - s.quality) else 0.0, 1 - s.quality, 0, flow)
                    }
                )
            }.sortedByDescending { it.cost + it.lost }
        }
    }
}

internal fun troubleText(live: Live, t: Trouble): String = blockName(live.world, t.people).let { who ->
    if (t.waiting > 0) AppText.get(R.string.provider_trouble_waits, who, t.waiting) else AppText.get(R.string.provider_trouble_lost, who, percent(t.lost)) + ": " + AppText.get(reasonTitle(t.reason)).replaceFirstChar { it.lowercase() }
}

/** One line about the most expensive loss. */
@Composable
internal fun TroubleLine(live: Live, t: Trouble, onShow: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(14.dp), color = c.errorContainer, modifier = Modifier.fillMaxWidth().testTag("provider_trouble")) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(troubleText(live, t), style = MaterialTheme.typography.bodyMedium, color = c.onErrorContainer)
                Text((live.world.place(t.people.place)?.name.orEmpty()) + if (t.cost > 0.05) ", " + stringResource(R.string.provider_trouble_pays, perSecond(t.cost)) else "", style = MaterialTheme.typography.bodySmall, color = c.onErrorContainer)
            }
            OutlinedButton(onClick = onShow, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_trouble_show")) { Text(stringResource(R.string.provider_trouble_show), color = c.onErrorContainer) }
        }
    }
}

/** Why it happens and several ways out, each with its price. */
@Composable
internal fun TroublePanel(live: Live, t: Trouble, act: PanelActions, onWalk: () -> Unit) {
    Head(troubleText(live, t), if (t.cost > 0.05) stringResource(R.string.provider_trouble_pays, perSecond(t.cost)) else null, act.close)
    Body(stringResource(reasonFix(t.reason)))
    val fixes = if (t.reason == Reason.NO_FREE_PORT) portFixes(live, t.people, act) else fixesFor(live, t.reason, t.block, t.port, act)
    fixes.forEach { FixCard(live, it, act) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (t.flow != null && live.world.block(t.block)?.device != null) OutlinedButton(onClick = onWalk, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_trouble_walk")) { Text(stringResource(R.string.provider_trouble_trace)) }
        if (act.only == null) Stand.about(t.reason)?.let { n -> OutlinedButton(onClick = { act.lesson(n) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_take_apart)) } }
    }
}

/** Where to get a port for everybody who waits. */
internal fun portFixes(live: Live, people: Block, act: PanelActions): List<Fix> {
    val w = live.world
    val p: Place = w.place(people.place) ?: return emptyList()
    val free = targets(w, End(people.id, "line")).firstOrNull()
    val types = listOf(BlockType.PORTS, BlockType.PORTS48).filter { act.only == null || it in act.only }
    return buildList {
        if (free != null) add(Fix("CONNECT", AppText.get(R.string.provider_fix_do_connect), AppText.get(R.string.provider_fix_do_connect_about), 0.0) { act.join(End(people.id, "line"), free) })
        else {
            w.devices.filter { it.place == p.id }.firstNotNullOfOrNull { d ->
                // Only what would really work: with enough money the board must fit into the case and on its front.
                types.firstOrNull { t -> w.has(t.research) && Provider.build(w.copy(money = 1e9), t, d.id).problem == null }?.let { t ->
                    Fix("BOARD", AppText.get(R.string.provider_fix_do_board, AppText.get(blockTitle(t)), deviceName(w, d)), AppText.get(R.string.provider_fix_do_board_about, t.access), Provider.priceOf(w, t, d.id)) { act.edit { Provider.build(it, t, d.id) } }
                }
            }?.let(::add)
            if (w.used(p.id) < p.units) add(Fix("DEVICE", AppText.get(R.string.provider_fix_do_device), AppText.get(R.string.provider_fix_do_device_about), Provider.priceOfReady(w, p.id, Chassis.SMALL)) { act.addDevice(p.id, Chassis.SMALL) })
            if (p.kind != PlaceKind.CLIENT && p.level < Place.MAX_LEVEL) add(Fix("ENLARGE", AppText.get(R.string.provider_fix_do_enlarge), AppText.get(R.string.provider_fix_do_enlarge_about, p.copy(level = p.level + 1).units), p.priceOfNext) { act.edit { Provider.upgradePlace(it, p.id) } })
        }
    }
}

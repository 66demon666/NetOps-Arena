package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.warfarellen.netops.arena.engine.provider.Cords
import com.warfarellen.netops.arena.engine.provider.Floor
import com.warfarellen.netops.arena.engine.provider.GearKind
import com.warfarellen.netops.arena.engine.provider.Heat
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Lines
import com.warfarellen.netops.arena.engine.provider.RunKind
import com.warfarellen.netops.arena.engine.provider.Staff
import com.warfarellen.netops.arena.engine.provider.Streets
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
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

/** A problem of any level: what is wrong, where it is seen, and the ways out. [cost] is money a second. */
internal class Ill(val key: String, val title: String, val about: String, val cost: Double, val view: View, /** The point it belongs to, null for the streets. */ val place: Int?, val trouble: Trouble? = null, private val isNow: Boolean = true, val fixes: (PanelActions) -> List<Fix>) {
    /** What costs money now goes before what only may happen. */
    val weight: Double get() = cost + (if (isNow) 1.0 else 0.0) + (trouble?.lost ?: 0.0)

    /** Whether the page shows it. A page shows its own problems and those below it. */
    fun isOn(w: World, v: View): Boolean = when (v) {
        View.City -> true
        is View.Object -> place != null && w.nodes(v.id).any { it.id == place }
        is View.Point -> place == v.id
        is View.Inside, is View.Queue -> view.device == v.device
    }

    companion object {
        fun all(live: Live): List<Ill> {
            val w = live.world
            if (w.earned <= 0) return emptyList()
            return (Trouble.all(live).map { of(live, it) } + torn(live) + shared(live) + w.places.filter { it.kind != PlaceKind.CLIENT }.flatMap { rack(live, it) } + w.onMap.filter { it.hall != null }.mapNotNull { rooms(live, it) } + mixed(live)).sortedByDescending { it.weight }
        }

        private fun of(live: Live, t: Trouble) = Ill(t.key, troubleText(live, t), AppText.get(reasonFix(t.reason)), t.cost, t.view(live), t.people.place.takeIf { live.world.block(t.block)?.place == null } ?: live.world.block(t.block)!!.place, t) { act ->
            if (t.reason == Reason.NO_FREE_PORT) portFixes(live, t.people, act) else fixesFor(live, t.reason, t.block, t.port, act)
        }

        private fun rack(live: Live, p: Place): List<Ill> = buildList {
            val w = live.world
            val name = nodeName(w, p)
            val mess = Cords.mess(w, p.id)
            if (mess > 0.15) add(Ill("mess${p.id}", AppText.get(R.string.provider_ill_mess), AppText.get(R.string.provider_ill_mess_about, (mess * 100).roundToInt()), 0.0, View.Point(p.id), p.id, isNow = false) { act ->
                // A shelf must stand right beside the device the cords come to.
                val d = w.devices.filter { it.place == p.id }.maxByOrNull { d -> Cords.of(w, p.id).filter { !it.isNeat && w.block(it.wire.b.block)?.device == d.id || w.block(it.wire.a.block)?.device == d.id }.sumOf { it.count } }
                listOfNotNull(
                    if (d != null && w.used(p.id) < p.units) Fix("ORGANIZER", AppText.get(R.string.provider_fix_do_organizer), AppText.get(R.string.provider_gear_about_organizer), GearKind.ORGANIZER.price) { act.edit { Provider.addGear(it, p.id, GearKind.ORGANIZER, d.unit + d.size.units) } } else null,
                    if (Cords.of(w, p.id).any { it.wire.isLoose }) Fix("TIDY", AppText.get(R.string.provider_tidy), AppText.get(R.string.provider_tidy_about), 0.0) { act.edit { Provider.tidy(it, p.id) } } else null,
                    if (p.gear.none { it.kind == GearKind.COMB }) Fix("COMB", AppText.get(R.string.provider_gear_comb), AppText.get(R.string.provider_gear_about_comb), GearKind.COMB.price) { act.edit { Provider.addGear(it, p.id, GearKind.COMB) } } else null
                )
            })
            val hot = Heat.of(w, p.id).maxByOrNull { it.value }
            if (hot != null && hot.value > Heat.LIMIT) add(Ill("heat${p.id}", AppText.get(R.string.provider_ill_heat, w.device(hot.key)?.let { deviceName(w, it) }.orEmpty(), hot.value.roundToInt()), name + ". " + AppText.get(R.string.provider_ill_heat_about, (Heat.pace(hot.value) * 100).roundToInt()), 0.0, View.Point(p.id), p.id) { act ->
                listOfNotNull(
                    Fix("FAN", AppText.get(R.string.provider_gear_fan), AppText.get(R.string.provider_gear_about_fan), GearKind.FAN.price) { act.edit { Provider.addGear(it, p.id, GearKind.FAN) } },
                    if (mess > 0) Fix("TIDY", AppText.get(R.string.provider_tidy), AppText.get(R.string.provider_tidy_about), 0.0) { act.edit { Provider.tidy(it, p.id) } } else null,
                    if (p.level < Place.MAX_LEVEL) Fix("ENLARGE", AppText.get(R.string.provider_fix_do_enlarge), AppText.get(R.string.provider_ill_enlarge_air), p.priceOfNext) { act.edit { Provider.upgradePlace(it, p.id) } } else null
                )
            })
        }

        /** Streets that are torn now. */
        private fun torn(live: Live): List<Ill> = live.world.let { w -> w.wires.filter { x -> Streets.isCut(w, x) }.take(2).map { x ->
            val ends = ends(w, x)
            val job = w.company.jobs.firstOrNull { it.kind == JobKind.CUT }
            Ill("cut${x.id}", AppText.get(R.string.provider_ill_cut, ends.joinToString(" → ") { it.name }), job?.let { Staff.left(w, it) }?.let { AppText.get(R.string.provider_ill_cut_about, it) } ?: AppText.get(R.string.provider_ill_cut_nobody), 0.0, View.City, null) { act -> ways(w, ends, x, act) + Fix("PEOPLE", AppText.get(R.string.provider_ill_people), AppText.get(R.string.provider_ill_people_about), null) { act.people() } }
        } }

        /** Two cables between the same points lie in one duct: the spare one is not a spare. */
        private fun shared(live: Live): List<Ill> = live.world.let { w -> Streets.shared(w).values.mapNotNull { l -> l.groupBy { x -> ends(w, x).map { it.id }.toSet() }.values.firstOrNull { it.size > 1 } }.distinctBy { l -> l.map { it.id } }.take(1).map { l ->
            val ends = ends(w, l[0])
            Ill("shared${l[0].id}", AppText.get(R.string.provider_ill_shared, ends.joinToString(" → ") { it.name }), AppText.get(R.string.provider_ill_shared_about), 0.0, View.City, null, isNow = false) { act -> ways(w, ends, l[0], act) }
        } }

        private fun ends(w: World, x: Wire) = listOf(x.a, x.b).mapNotNull { e -> w.block(e.block)?.let { w.place(it.place) } }

        private fun ways(w: World, ends: List<Place>, x: Wire, act: PanelActions): List<Fix> = if (ends.size < 2) emptyList() else listOf(false, true).mapNotNull { isPole ->
            val (a, b) = ends
            val used = w.wires.filter { it.path.isNotEmpty() && Streets.isCity(w, it) && ends(w, it).map { p -> p.id }.toSet() == ends.map { it.id }.toSet() }.flatMap { Streets.streets(it.path) }.toSet()
            val path = Streets.way(w, Streets.of(a), Streets.of(b), isPole, used)?.takeIf { p -> Streets.problem(w, p, isPole) == null && (isPole != x.isPole || Streets.streets(p).none { it in Streets.streets(x.path) }) } ?: return@mapNotNull null
            Fix(if (isPole) "POLES" else "WAY", AppText.get(if (isPole) R.string.provider_lay_poles else R.string.provider_ill_other_way), metres((path.size - 1) * Streets.METRES) + ". " + AppText.get(if (isPole) R.string.provider_lay_poles_about else R.string.provider_lay_duct_about), Streets.price(w, path, isPole)) { act.panel(Panel.Lay(a.id, b.id, path)) }
        }

        /** Rooms of a big object without a cable. */
        private fun rooms(live: Live, p: Place): Ill? {
            val w = live.world
            val hall = p.hall!!
            val open = Floor.unserved(w, p.id)
            val worst = open.groupBy { Floor.room(hall, hall.outlets[it].cell) }.maxByOrNull { (_, l) -> l.sumOf { hall.outlets[it].seats } } ?: return null
            val name = AppText.get(worst.key?.let { roomName(it.kind) } ?: R.string.provider_room_office)
            val outlet = worst.value.first()
            val near = w.nodes(p.id).map { n -> n to Floor.offer(w, n.id, outlet, RunKind.FIBRE).let { o -> o.metres.takeIf { o.cells.isNotEmpty() } } }.filter { it.second != null }.minByOrNull { it.second!! }
            val about = if (near == null) AppText.get(R.string.provider_ill_rooms_tray) else if (near.second!! > 90) AppText.get(R.string.provider_ill_rooms_far, metres(near.second!!)) else AppText.get(R.string.provider_ill_rooms_near, metres(near.second!!))
            return Ill("rooms${p.id}", AppText.get(R.string.provider_ill_rooms, name, worst.value.sumOf { hall.outlets[it].seats }), about + if (worst.key?.kind?.isNoisy == true) " " + AppText.get(R.string.provider_ill_rooms_noisy) else "", 0.0, View.Object(p.id), p.id) { act ->
                buildList {
                    if (near != null) RunKind.entries.forEach { k ->
                        val o = Floor.offer(w, near.first.id, outlet, k)
                        if (o.problem == null && (k != RunKind.COPPER || o.noisy == 0)) add(Fix(k.name, AppText.get(runTitle(k)) + ", " + metres(o.metres), AppText.get(runAbout(k)), o.price) { act.edit { Provider.run(it, near.first.id, outlet, k) } })
                    }
                    if (near == null || near.second!! > 90) add(Fix("CLOSET", AppText.get(R.string.provider_ill_closet), AppText.get(R.string.provider_place_about_closet), PlaceKind.CLOSET.price) { act.open(View.Object(p.id)); act.panel(Panel.NewCloset(p.id)) })
                    if (near == null) add(Fix("TRAY", AppText.get(R.string.provider_ill_tray), AppText.get(R.string.provider_ill_tray_about), null) { act.open(View.Object(p.id)) })
                }
            }
        }

        /** An office in one segment with strangers. */
        private fun mixed(live: Live): List<Ill> = live.services.filter { it.value.isMixed }.keys.take(1).mapNotNull { id ->
            val w = live.world
            val b = w.block(id)?.takeIf { !w.isSite(it.place) } ?: return@mapNotNull null
            val device = w.bundles(id).firstNotNullOfOrNull { x -> Lines.board(w, x)?.device } ?: return@mapNotNull null
            Ill("mixed$id", AppText.get(R.string.provider_ill_mixed), AppText.get(R.string.provider_ill_mixed_about), (live.services[id]?.income ?: 0.0) / 3, View.Inside(device), b.place) { act ->
                val own = w.inside(device).firstOrNull { it.type == BlockType.VLAN }
                listOfNotNull(if (own != null) Fix("VLAN_SET", AppText.get(R.string.provider_ill_vlan_set), AppText.get(R.string.provider_ill_vlan_set_about), 0.0) { act.showBlock(own.id) }
                else put(live, device, BlockType.VLAN, AppText.get(R.string.provider_fix_do_build, AppText.get(R.string.provider_block_vlan)), AppText.get(R.string.provider_ill_vlan_about), act))
            }
        }
    }
}

/** The most expensive problem of this level: what it is and the cheapest way out, everything else is one touch further. */
@Composable
internal fun IllCard(live: Live, ill: Ill, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val fixes = ill.fixes(act)
    val best = fixes.filter { it.needs == null && it.price != null && it.price <= live.world.money }.minByOrNull { it.price!! } ?: fixes.firstOrNull { it.needs == null }
    Surface(shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp), color = c.surfaceContainer, border = BorderStroke(1.dp, c.outlineVariant), modifier = Modifier.fillMaxWidth().testTag("provider_trouble")) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(ill.title + if (ill.cost > 0.05) ", −" + perSecond(ill.cost) else "", style = MaterialTheme.typography.titleSmall, color = c.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(ill.about, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (best != null) Button(onClick = best.onDo, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_trouble_do")) { Text(best.title + (best.price?.takeIf { it > 0 }?.let { ", " + credits(it) } ?: ""), maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                TextButton(onClick = { act.panel(Panel.OfIll(ill.key)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_trouble_show")) { Text(stringResource(R.string.provider_trouble_others)) }
            }
        }
    }
}

/** Why it happens and several ways out, each with its price. */
@Composable
internal fun IllPanel(live: Live, ill: Ill, act: PanelActions, onShow: () -> Unit, onWalk: () -> Unit) {
    val t = ill.trouble
    Head(ill.title, if (ill.cost > 0.05) stringResource(R.string.provider_trouble_pays, perSecond(ill.cost)) else null, act.close)
    Body(ill.about)
    ill.fixes(act).forEach { FixCard(live, it, act) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onShow, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_trouble_place")) { Text(stringResource(R.string.provider_trouble_show)) }
        if (t?.flow != null && live.world.block(t.block)?.device != null) OutlinedButton(onClick = onWalk, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_trouble_walk")) { Text(stringResource(R.string.provider_trouble_trace)) }
        if (act.isOwn && t != null) Stand.about(t.reason)?.let { n -> OutlinedButton(onClick = { act.lesson(n) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_take_apart)) } }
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
            if (w.used(p.id) < p.units) add(Fix("DEVICE", AppText.get(R.string.provider_fix_do_device), AppText.get(R.string.provider_fix_do_device_about), Provider.priceOfReady(w, p.id, Chassis.SMALL)) { act.addDevice(p.id, Chassis.SMALL, 0) })
            if (p.kind != PlaceKind.CLIENT && p.level < Place.MAX_LEVEL) add(Fix("ENLARGE", AppText.get(R.string.provider_fix_do_enlarge), AppText.get(R.string.provider_fix_do_enlarge_about, p.copy(level = p.level + 1).units), p.priceOfNext) { act.edit { Provider.upgradePlace(it, p.id) } })
        }
    }
}

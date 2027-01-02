package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.conductor.Advice
import com.warfarellen.netops.arena.game.conductor.Fix
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.learning.Step
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Supplier
import com.warfarellen.netops.arena.game.scheme.Drawing

/** Something over the lower part of the screen. A touch outside closes it. */
@Composable
internal fun SheetBox(title: String, sub: String? = null, tag: String, onClose: () -> Unit, content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val s = skin
    val most = maxHeight * 0.78f
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = most).background(s.bar).border(1.dp, s.line).clickable(remember { MutableInteractionSource() }, null) {}.testTag(tag).padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Title(title); if (sub != null) Small(sub) }
            Pill("✕", false, Modifier.testTag("game_sheet_close"), size = 20, onClick = onClose)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
internal fun Sheets(firm: Firm, live: Live, desk: Desk) {
    val close = { desk.sheet = null }
    when (val x = desk.sheet) {
        null -> Unit
        is Sheet.Blocks -> BlocksSheet(firm, live, desk, x.device, close)
        Sheet.Shop -> ShopSheet(firm, live, close)
        is Sheet.Cable -> CableSheet(firm, live, x, close)
        is Sheet.Plug -> PlugSheet(firm, live, desk, x.from, close)
        Sheet.Solve -> SolveSheet(firm, live, desk, close)
        Sheet.Who -> WhoSheet(live, desk, close)
        is Sheet.Step -> StepSheet(firm, live, desk, close)
    }
}

/** What can be put into a device, and the operators outside. */
@Composable
private fun BlocksSheet(firm: Firm, live: Live, desk: Desk, device: Int?, onClose: () -> Unit) {
    val g = live.game; val s = g.scheme
    var at by rememberSaveable { mutableStateOf(device ?: s.devices.singleOrNull()?.id) }
    var partner by rememberSaveable { mutableStateOf<Partner?>(null) }
    val d = s.device(at)
    SheetBox(stringResource(R.string.game_blocks_title), null, "game_blocks", onClose) {
        if (s.devices.isEmpty()) Body(stringResource(R.string.game_blocks_no_device), tone = Tone.WARN)
        if (s.devices.size > 1) Flow { s.devices.forEach { x -> Pill(Words.of(x), x.id == at) { at = x.id } } }
        if (d != null) {
            val here = s.inside(d.id)
            Panel(onClick = { firm.launch { Play.apply(it, d.id) }; desk.toShow = Pick(Pick.Kind.DEVICE, d.id); onClose() }, modifier = Modifier.testTag("game_usual")) {
                Fact(stringResource(R.string.game_usual), Words.price(Drawing.priceOf(Drawing.usual(d.model), s, d.id).toDouble()), Tone.ACCENT); Small(stringResource(R.string.game_usual_text))
            }
            s.stencils.forEach { st -> Panel(onClick = { firm.launch { Play.apply(it, d.id, st) }; desk.toShow = Pick(Pick.Kind.DEVICE, d.id); onClose() }) { Fact(st.name, Words.price(Drawing.priceOf(st, s, d.id).toDouble()), Tone.ACCENT); Small(stringResource(R.string.game_saved_scheme)) } }
            Small(stringResource(R.string.game_blocks_free, (d.model.slots - here.count { it.part != Part.PORTS }).coerceAtLeast(0)))
            Drawing.inner.filter { p -> !p.isSingle || here.none { it.part == p } }.sortedBy { p -> if (p.tech == null || p.tech in g.people.techs) 0 else 1 }.forEach { p ->
                val isKnown = p.tech == null || p.tech in g.people.techs
                Panel(onClick = { if (isKnown) { firm.launch { x -> Play.addBlock(x, p, d.id, isInserted = true).also { t -> t.id?.let { desk.showOnCanvas(Pick(Pick.Kind.BLOCK, it)) } } }; onClose() } else desk.go(Page.Kind.LAB) }, modifier = Modifier.testTag("game_block_${p.name}")) {
                    Fact(Words.of(p), if (isKnown) Words.price(p.price.toDouble()) else stringResource(R.string.game_learn_first, Words.of(p.tech!!)), if (isKnown) Tone.ACCENT else Tone.WARN); Small(Words.about(p))
                }
            }
        }
        if (live.practice == null) {
            Title(stringResource(R.string.game_operators))
            Partner.entries.forEach { p ->
                val places = g.city.buildings.filter { b -> if (p.isInCenter) b.kind == Kind.CENTER && g.plant.roomsOf(b.id).isNotEmpty() else b.owner == Owner.OURS && b.kind != Kind.CENTER || b.kind == Kind.BASE || b.kind == Kind.CENTER && g.plant.roomsOf(b.id).isNotEmpty() }
                Panel(onClick = { partner = if (partner == p) null else p }, tone = if (partner == p) Tone.ACCENT else null, modifier = Modifier.testTag("game_partner_${p.name}")) {
                    Fact(Words.of(p), stringResource(R.string.game_partner_price, Words.price(p.daily.toDouble()))); Small(Words.about(p)); Small(stringResource(R.string.game_partner_terms, "%.2f".format(p.perMbps), Words.price(p.entry.toDouble()), if (p.hours == 0) stringResource(R.string.game_at_once) else Words.hours(p.hours.toDouble())))
                    if (partner == p) {
                        if (p.needsOwn && Tech.BGP !in g.people.techs) Body(stringResource(R.string.game_learn_first, Words.of(Tech.BGP)), tone = Tone.WARN)
                        else if (places.isEmpty()) Body(stringResource(if (p.isInCenter) R.string.game_need_center else R.string.game_need_building), tone = Tone.WARN)
                        else { Small(stringResource(R.string.game_partner_where)); Flow { places.forEach { b -> Pill(Words.of(b), false, Modifier.testTag("game_sign_${b.id}")) { firm.launch { x -> Play.sign(x, p, b.id, p.sizes.first()).also { t -> if (t.isDone) desk.showOnCanvas(Pick(Pick.Kind.BLOCK, t.id ?: t.game.peering.deals.last().id)) } }; onClose() } } } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopSheet(firm: Firm, live: Live, onClose: () -> Unit) {
    val g = live.game
    var from by rememberSaveable { mutableStateOf(Supplier.TOWN) }
    SheetBox(stringResource(R.string.game_shop), stringResource(R.string.game_shop_text), "game_shop", onClose) {
        Flow { Supplier.entries.forEach { x -> Pill(stringResource(R.string.game_supplier, Words.suppliers[x.ordinal], x.days), from == x, Modifier.testTag("game_supplier_${x.name}")) { from = x } } }
        g.plant.deliveries.groupBy { it.at }.toSortedMap().forEach { (at, l) -> Body(stringResource(R.string.game_on_the_way, l.joinToString(", ") { Words.of(it.gear) + if (it.count > 1) " × ${it.count}" else "" }, Words.left(at - g.time)), tone = Tone.ACCENT) }
        Gear.entries.filter { it != Gear.RACK && it != Gear.CABINET }.forEach { x ->
            val tech = Play.gearTech(x)?.takeIf { it !in g.people.techs }
            val have = g.plant.shelf.count { it.gear == x }
            Panel(Modifier.testTag("game_gear_${x.name}")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(Words.of(x), style = skin.text(14, FontWeight.Bold)); Small(Words.about(x))
                        Small(listOfNotNull(if (x.units > 0) stringResource(R.string.game_units, x.units) else null, if (x.watts > 0) stringResource(R.string.game_watts, x.watts) else null, if (have > 0) stringResource(R.string.game_on_shelf, have) else null).joinToString(", "), tone = Tone.PLAIN)
                    }
                    if (tech != null) Small(stringResource(R.string.game_learn_first, Words.of(tech)), Modifier.weight(0.6f), Tone.WARN)
                    else {
                        Push(Words.price(Mounting.price(x, from).toDouble()), Modifier.testTag("game_buy_${x.name}")) { firm.launch { Play.order(it, x, 1, from) } }
                        if (x.isSmall) Push("× 4", kind = PushKind.QUIET) { firm.launch { Play.order(it, x, 4, from) } }
                    }
                }
            }
        }
    }
}

/** A cable along the streets before it is paid for. */
@Composable
private fun CableSheet(firm: Firm, live: Live, x: Sheet.Cable, onClose: () -> Unit) {
    val g = live.game
    var isDuct by rememberSaveable { mutableStateOf(true) }
    var isApart by rememberSaveable { mutableStateOf(false) }
    var isFast by rememberSaveable { mutableStateOf(false) }
    val taken = g.plant.lays.flatMap { it.streets }.toSet()
    val avoid = if (isApart) taken else emptySet()
    val r = Play.route(g, x.a, x.b, isDuct, avoid, isFast)
    SheetBox("${BlockWords.via(live, x.a)} — ${BlockWords.via(live, x.b)}", null, "game_cable_sheet", onClose) {
        if (r.streets.isNotEmpty()) {
            Flow { Pill(stringResource(R.string.game_duct), isDuct) { isDuct = true }; Pill(stringResource(R.string.game_poles), !isDuct) { isDuct = false } }
            Small(stringResource(if (isDuct) R.string.game_duct_text else R.string.game_poles_text))
        }
        if (taken.isNotEmpty()) Toggle(stringResource(R.string.game_apart), isApart) { isApart = it }
        if (Play.hasChoice(g, x.a, x.b)) Toggle(stringResource(R.string.game_fast), isFast, tag = "game_fast") { isFast = it }
        if (r.streets.isNotEmpty()) {
            Fact(stringResource(R.string.game_cable_length2), stringResource(R.string.game_meters, r.meters)); Small(r.streets.map { Words.street(it.name) }.distinct().joinToString(", "))
            if (r.streets.any { it.isBridge }) Small(stringResource(R.string.game_over_bridge)); if (r.streets.any { it.isRail }) Small(stringResource(R.string.game_over_rail))
            Fact(stringResource(R.string.game_work), stringResource(R.string.game_work_hours, Words.hours(r.hours)))
            Fact(stringResource(R.string.game_modules), stringResource(R.string.game_modules_have, g.plant.shelf.count { it.gear == if (isFast) Gear.SFP10 else Gear.SFP1 }))
        }
        r.why?.let { Body(Words.of(it), tone = Tone.BAD) }
        Push(stringResource(R.string.game_lay, Words.price(r.price.toDouble())), Modifier.fillMaxWidth().testTag("game_lay"), isEnabled = r.why == null) { firm.launch { Play.connect(it, x.a, x.b, isDuct, avoid, isFast) }; onClose() }
    }
}

/** The same as pulling a cable with a finger, by touches: a list of everything it can go to. */
@Composable
private fun PlugSheet(firm: Firm, live: Live, desk: Desk, from: Int, onClose: () -> Unit) {
    val g = live.game; val s = g.scheme
    SheetBox(stringResource(R.string.game_plug_title, BlockWords.via(live, from)), stringResource(R.string.game_plug_text), "game_plug_sheet", onClose) {
        val routes = s.blocks.filter { it.id != from && it.part.hasJacks && (it.device == null) != (s.block(from)?.device == null) || it.id != from && it.part.hasJacks && it.device != null && s.block(from)?.device != null }.map { it to Play.route(g, from, it.id) }.sortedWith(compareBy({ it.second.why != null }, { it.second.meters }))
        if (routes.isEmpty()) Body(stringResource(R.string.game_plug_none), tone = Tone.WARN)
        routes.forEach { (b, r) ->
            Panel(Modifier.testTag("game_plug_${b.id}"), onClick = { if (r.why != null && r.streets.isEmpty()) firm.launch { Play.connect(it, from, b.id) } else if (r.streets.isEmpty() && !Play.hasChoice(g, from, b.id)) { firm.launch { Play.connect(it, from, b.id) }; onClose() } else desk.sheet = Sheet.Cable(from, b.id) }) {
                Fact(BlockWords.via(live, b.id), if (r.streets.isNotEmpty()) Words.price(r.price.toDouble()) else if (r.why == null && r.lanes > 1) stringResource(R.string.game_lanes, r.lanes) else "", Tone.ACCENT); r.why?.let { Small(Words.of(it), tone = Tone.WARN) }
            }
        }
    }
}

/** One trouble, why it is there and everything that helps, with prices. */
@Composable
private fun SolveSheet(firm: Firm, live: Live, desk: Desk, onClose: () -> Unit) {
    val t = live.look.troubles.firstOrNull()
    if (t == null) { SheetBox(stringResource(R.string.game_all_well), null, "game_solve_sheet", onClose) { Body(stringResource(R.string.game_all_well_text)) }; return }
    val (head, why) = BlockWords.of(live, t)
    val fixes = remember(live.game.scheme, live.game.plant, live.game.economy.money.toInt(), t.stop) { Advice.fixes(live.game, t) }
    SheetBox(head, why, "game_solve_sheet", onClose) {
        fixes.forEachIndexed { i, f ->
            val isMain = i == 0 && f.turn.isDone
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Push(Words.fixes[f.kind.ordinal] + if (f.price > 0) ", " + Words.price(f.price.toDouble()) else "", Modifier.weight(1f).testTag("game_fix_$i"), if (isMain) PushKind.MAIN else PushKind.QUIET, f.turn.isDone) {
                    // The state may be a second older than the game, so the way is looked for again in the same place.
                    firm.launch { g -> Look.of(g).troubles.firstOrNull { it.home == t.home }?.let { x -> Advice.fixes(g, x).firstOrNull { it.kind == f.kind } }?.turn ?: f.turn }
                    if (f.kind != Fix.Kind.INSPECT) onClose()
                }
            }
            if (f.kind == Fix.Kind.USUAL) Small(stringResource(R.string.game_fix_usual_text))
            f.turn.why?.let { Small(Words.of(it), tone = Tone.WARN) }
        }
        if (fixes.isEmpty()) Body(stringResource(R.string.game_fix_none), tone = Tone.WARN)
        Push(stringResource(R.string.game_show), Modifier.fillMaxWidth().testTag("game_show"), PushKind.QUIET) { desk.showOnCanvas(t.cable?.let { Pick(Pick.Kind.CABLE, it) } ?: Pick(Pick.Kind.BLOCK, t.at ?: t.home)) }
        if (live.look.troubles.size > 1) { Title(stringResource(R.string.game_more_troubles)); live.look.troubles.drop(1).take(5).forEach { x -> BlockWords.of(live, x).let { (a, b) -> Column { Body(a); Small(b) } } } }
    }
}

/** Whom the player can connect, with the conditions of everybody at once. */
@Composable
private fun WhoSheet(live: Live, desk: Desk, onClose: () -> Unit) {
    val g = live.game
    SheetBox(stringResource(R.string.game_who), stringResource(R.string.game_who_text), "game_who", onClose) {
        listOf(Kind.HOUSE, Kind.CAFE, Kind.SCHOOL, Kind.OFFICE, Kind.WAREHOUSE, Kind.PLANT, Kind.CENTER).forEach { k ->
            val here = g.city.buildings.filter { it.kind == k && it.owner != Owner.OURS && Town.isThere(it, g.time) }
            val needs = Look.conditions(g, k)
            val isOpen = needs.all { it.second }
            Panel(tone = if (isOpen) Tone.GOOD else null, modifier = Modifier.testTag("game_who_${k.name}")) {
                Fact(Words.of(k), stringResource(R.string.game_who_count, here.size), if (isOpen) Tone.GOOD else Tone.SUB)
                needs.forEach { (n, ok) -> Small((if (ok) "✓ " else "✗ ") + Words.of(n), tone = if (ok) Tone.GOOD else Tone.WARN) }
                if (isOpen) {
                    val base = g.city.building(g.office)!!
                    val near = here.sortedBy { b -> kotlin.math.hypot(b.x - base.x, b.y - base.y) }.take(4)
                    Flow { near.forEach { b -> Pill(Words.address(b) + if (b.kind == Kind.HOUSE) stringResource(R.string.game_flats, b.seats) else "", false, Modifier.testTag("game_who_at_${b.id}")) { desk.tab = Tab.PHYSICS; desk.building = null; desk.room = null; desk.pick = Pick(Pick.Kind.BUILDING, b.id); desk.toShow = desk.pick; onClose() } } }
                }
            }
        }
    }
}

/** What to do next in the first days, and the way there. */
@Composable
private fun StepSheet(firm: Firm, live: Live, desk: Desk, onClose: () -> Unit) {
    val g = live.game
    val step = g.learning.step ?: return onClose()
    SheetBox(Words.of(step), stringResource(R.string.game_step_of, g.learning.steps.size + 1, Step.entries.size), "game_step_sheet", onClose) {
        Body(Words.about(step))
        Push(stringResource(R.string.game_show), Modifier.fillMaxWidth().testTag("game_step_show")) { onClose(); leadTo(step, live, desk) }
        Push(stringResource(R.string.game_steps_off), Modifier.fillMaxWidth(), PushKind.QUIET) { firm.launch { Play.silence(it, true) }; onClose() }
    }
}

/** Opens the place where the step is done. */
internal fun leadTo(step: Step, live: Live, desk: Desk) {
    val g = live.game
    val client = g.economy.clients.firstOrNull()?.building
    fun building(id: Int?) { desk.tab = Tab.PHYSICS; desk.room = null; desk.building = id }
    fun canvas(p: Pick?) { desk.tab = Tab.LOGIC; desk.pick = p; desk.toShow = p }
    when (step) {
        Step.HOUSE -> { building(null); desk.pick = Pick(Pick.Kind.BUILDING, 2); desk.toShow = desk.pick }
        Step.MOUNT, Step.TIDY -> client?.let { g.plant.roomsOf(it).firstOrNull() }?.let { desk.openRoom(g, it.id) }
        Step.SCHEME, Step.ROUTER -> canvas(g.scheme.devices.firstOrNull { Drawing.lacks(g.scheme, it.id).isNotEmpty() }?.let { Pick(Pick.Kind.DEVICE, it.id) })
        Step.PORTS -> canvas(g.scheme.blocks.firstOrNull { it.part == Part.HOME }?.let { Pick(Pick.Kind.BLOCK, it.id) })
        Step.OPERATOR -> { canvas(null); desk.sheet = Sheet.Blocks(null) }
        Step.UPLINK -> canvas(g.peering.deals.firstOrNull()?.let { Pick(Pick.Kind.BLOCK, it.id) })
        Step.FIRST_MONEY -> canvas(null)
        Step.FLOORS -> building(client)
        Step.ORDER -> desk.go(Page.Kind.ORDERS)
        Step.SECOND_HOUSE -> { building(null); desk.sheet = Sheet.Who }
        Step.HIRE -> desk.go(Page.Kind.PEOPLE)
        Step.LAB -> desk.go(Page.Kind.LAB)
    }
}

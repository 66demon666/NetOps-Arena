package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.city.Building
import com.warfarellen.netops.arena.game.city.District
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Why
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.learning.Step
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Reel
import com.warfarellen.netops.arena.game.plant.Room
import com.warfarellen.netops.arena.game.plant.Shape
import com.warfarellen.netops.arena.game.plant.Zone
import kotlin.math.hypot

/** The tab "Physics": the city, a building, a cabinet. */
@Composable
internal fun PhysicsTab(firm: Firm, live: Live, desk: Desk, camera: Camera, modifier: Modifier = Modifier) {
    val g = live.game
    val b = g.city.building(desk.building)
    val room = g.plant.room(desk.room)
    Column(modifier.fillMaxSize()) {
        if (b != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Pill(stringResource(R.string.game_city), false, Modifier.testTag("game_crumb_city")) { desk.building = null; desk.room = null }
            Pill(Words.of(b), room == null, Modifier.testTag("game_crumb_building")) { desk.room = null }
            g.plant.roomsOf(b.id).forEach { r -> Pill(Words.room(g, r), r.id == room?.id, Modifier.testTag("game_crumb_room_${r.id}")) { desk.room = r.id } }
        }
        Box(Modifier.weight(1f)) {
            when {
                room != null -> RackView(firm, live, desk, room)
                b != null -> BuildingView(firm, live, desk, b)
                else -> CityView(firm, live, desk, camera)
            }
        }
    }
}

// ---------- the city ----------

/** One unit of the map is this many dp at the scale of 1: the map is 100 by 140 units. */
private const val MAP = 10f

@Composable
private fun CityView(firm: Firm, live: Live, desk: Desk, camera: Camera) {
    val g = live.game; val s = skin
    val map = g.city.map
    val m = rememberTextMeasurer(200)
    val hand = remember { Hand<Int>() }
    val name = stringResource(R.string.game_city)
    val goal = if (g.learning.step == Step.HOUSE) 2 else null
    val there = g.city.buildings.filter { Town.isThere(it, g.time) }
    fun at(b: Building) = Offset(b.x * MAP, b.y * MAP)
    fun lift(x: Int): Offset = map.crossings[x].let { Offset(it.x * MAP, it.y * MAP) }
    LaunchedEffect(camera.view, desk.toShow) {
        val p = desk.toShow?.takeIf { it.kind == Pick.Kind.BUILDING }?.let { g.city.building(it.id) }
        if (p != null) { at(p).let { camera.show(it.x - 150, it.y - 110, it.x + 150, it.y + 190, 1.1f) }; desk.toShow = null }
        else if (!camera.isSet) g.city.building(g.office)?.let { b -> at(b).let { camera.show(it.x - 260, it.y - 300, it.x + 260, it.y + 300, 0.9f) } }
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().testTag("game_city").semantics { contentDescription = name }.surface(camera, hand, Grips(
            onTap = { x, y -> desk.pick = there.map { it to hypot(at(it).x - x, at(it).y - y) }.filter { it.second < 34f.coerceAtLeast(26f / camera.k) }.minByOrNull { it.second }?.let { Pick(Pick.Kind.BUILDING, it.first.id) } ?: g.plant.lays.filter { it.streets.isNotEmpty() }.firstOrNull { l -> l.streets.any { i -> map.street(i).let { st -> far(listOf(lift(st.a), lift(st.b)), x, y) < 14f / camera.k } } }?.let { Pick(Pick.Kind.CABLE, it.cable) } },
            onDoubleTap = { x, y -> there.firstOrNull { hypot(at(it).x - x, at(it).y - y) < 34f }?.takeIf { it.owner == Owner.OURS || it.kind == Kind.BASE || g.plant.roomsOf(it.id).isNotEmpty() }?.let { desk.building = it.id; desk.room = null } ?: camera.zoom(1.6f, camera.toView(x, y)) }
        ))) {
            if (!camera.isSet) return@Canvas
            val u = camera.scale; val dp = density
            fun v(x: Float, y: Float) = camera.toView(x * MAP, y * MAP)
            ground(s, camera.x * u, camera.y * u, 20f * u)
            // Quarters have their own colour, so that plants and offices are found at once.
            val mid = map.river.minBy { kotlin.math.abs(it.first - map.width / 2) }.second
            map.quarters.forEachIndexed { i, d -> val x = if (i % 2 == 0) 0f else map.width / 2; val y0 = if (i < 2) 0f else mid; val y1 = if (i < 2) mid else map.height
                val c = when (d) { District.SLEEPING -> s.green; District.CENTRE -> s.copy; District.INDUSTRIAL -> s.warn }
                drawRect(c.copy(alpha = if (s.isDraft) 0.10f else 0.12f), v(x, y0), Size(map.width / 2 * MAP * u, (y1 - y0) * MAP * u)) }
            map.scenery.forEach { (x, y) -> drawCircle(s.green, 1.1f * MAP * u, v(x, y)) }
            fun line(p: List<Pair<Float, Float>>) = Path().apply { p.forEachIndexed { i, (x, y) -> v(x, y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            drawPath(line(map.river), s.water, style = Stroke(6.5f * MAP * u, join = StrokeJoin.Round, cap = StrokeCap.Round))
            if (s.isDraft) drawPath(line(map.river), s.line, style = Stroke(dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12 * dp, 8 * dp))))
            map.streets.forEach { st ->
                val a = map.crossings[st.a]; val b = map.crossings[st.b]
                val w = (if (st.isMain) 2.2f else 1.4f) * MAP * u
                if (st.isBridge) drawLine(s.sub, v(a.x, a.y), v(b.x, b.y), w + 5 * dp)
                if (!s.isDraft) drawLine(s.line, v(a.x, a.y), v(b.x, b.y), w + 2 * dp, StrokeCap.Round)
                drawLine(s.road, v(a.x, a.y), v(b.x, b.y), if (s.isDraft) (if (st.isMain) 3f else 1.5f) * dp else w, StrokeCap.Round)
            }
            drawPath(line(map.railway), s.sub, style = Stroke(3 * dp)); drawPath(line(map.railway), s.sub, style = Stroke(9 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * dp, 9 * dp))))
            // Cables of one street lie side by side.
            val lanes = HashMap<Int, Int>()
            g.plant.lays.filter { it.streets.isNotEmpty() }.forEach { l ->
                val c = if (l.isTorn) s.bad else if (!l.isReady) s.warn else s.of(Tone.ACCENT)
                val isPicked = desk.pick == Pick(Pick.Kind.CABLE, l.cable)
                val ends = listOf(l.from, l.to).mapNotNull { g.plant.room(it)?.building }.mapNotNull { g.city.building(it) }
                ends.forEach { b -> val x = map.crossings[b.crossing]; drawLine(c, v(b.x, b.y), v(x.x, x.y), (if (isPicked) 5f else 3f) * dp, pathEffect = if (l.isReady && !l.isTorn) null else PathEffect.dashPathEffect(floatArrayOf(8 * dp, 6 * dp))) }
                l.streets.forEach { i ->
                    val n = lanes.merge(i, 1, Int::plus)!! - 1
                    val st = map.street(i); val a = map.crossings[st.a]; val b = map.crossings[st.b]
                    val side = (if (n % 2 == 0) n / 2 else -(n + 1) / 2) * 5 * dp
                    val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(0.1f); val o = Offset(-(b.y - a.y) / d * side, (b.x - a.x) / d * side)
                    drawLine(c, v(a.x, a.y) + o, v(b.x, b.y) + o, (if (isPicked) 5f else 3f) * dp, StrokeCap.Round, if (l.isReady && !l.isTorn) null else PathEffect.dashPathEffect(floatArrayOf(8 * dp, 6 * dp)))
                }
            }
            there.forEach { b ->
                val c = v(b.x, b.y)
                if (c.x < -60 * dp || c.y < -60 * dp || c.x > size.width + 60 * dp || c.y > size.height + 60 * dp) return@forEach
                val z = (3.0f * MAP * u).coerceIn(18 * dp, 54 * dp)
                val isOurs = b.owner == Owner.OURS || b.kind == Kind.BASE || g.plant.roomsOf(b.id).isNotEmpty()
                val quality = if (b.owner == Owner.OURS) live.look.quality(b.id) else 1.0
                val edge = if (isOurs) (if (quality < 0.5) s.bad else if (quality < 0.93) s.warn else s.good) else if (b.owner == Owner.RIVAL || b.rival > 0) s.rival.copy(alpha = 0.7f) else s.sub
                val r = CornerRadius(if (s.isDraft) 0f else z * 0.25f)
                if (!s.isDraft) drawRoundRect(Color(0x22102030), c - Offset(z / 2, z / 2 - 2 * dp), Size(z, z), r)
                drawRoundRect(if (isOurs) s.pick else s.house, c - Offset(z / 2, z / 2), Size(z, z), r)
                drawRoundRect(edge, c - Offset(z / 2, z / 2), Size(z, z), r, style = Stroke((if (isOurs) 2.5f else 1.3f) * dp))
                house(b.kind, c - Offset(z * 0.3f, z * 0.3f), z * 0.6f, if (isOurs) s.onPick else s.ink, 1.6f * dp)
                if (b.tenderUntil != null) drawCircle(s.warn, 5 * dp, c + Offset(z / 2, -z / 2))
                if (desk.pick == Pick(Pick.Kind.BUILDING, b.id) || goal == b.id) drawCircle(s.of(Tone.ACCENT), z * 0.85f, c, style = Stroke(3 * dp, pathEffect = if (goal == b.id) PathEffect.dashPathEffect(floatArrayOf(8 * dp, 5 * dp)) else null))
                if (camera.k > 0.62f) label(m, if (b.kind == Kind.HOUSE || b.kind == Kind.CAFE) Words.address(b) else Words.of(b.kind), s.text(12, FontWeight.SemiBold), c.x - 55 * dp, c.y + z / 2 + 2 * dp, 110 * dp, 1)
            }
            if (camera.k > 1f) map.streets.filter { it.isMain }.groupBy { it.name }.forEach { (n, l) -> l.getOrNull(l.size / 2)?.let { st -> val a = map.crossings[st.a]; val b = map.crossings[st.b]; label(m, Words.street(n), s.text(12, color = s.sub), v((a.x + b.x) / 2, 0f).x - 50 * dp, v(0f, (a.y + b.y) / 2).y - 20 * dp, 100 * dp, 1) } }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 380.dp).padding(8.dp)) {
            val p = desk.pick
            val b = if (p?.kind == Pick.Kind.BUILDING) g.city.building(p.id) else null
            if (b != null) PlaceCard(firm, live, desk, b)
            else if (p?.kind == Pick.Kind.CABLE) CableCard(firm, live, desk, p.id)
            else Push(stringResource(R.string.game_who), Modifier.fillMaxWidth().testTag("game_who_open"), PushKind.QUIET) { desk.sheet = Sheet.Who }
        }
    }
}

/** A building on the map: who lives there, what it asks for and what can be agreed. */
@Composable
private fun PlaceCard(firm: Firm, live: Live, desk: Desk, b: Building) {
    val g = live.game
    val client = g.economy.client(b.id)
    val needs = Look.conditions(g, b.kind)
    val isOpen = needs.all { it.second }
    val value = if (client != null) Words.percent(live.look.quality(b.id)) else null
    PickCard(Words.of(b), value, if (live.look.quality(b.id) > 0.9) Tone.GOOD else Tone.WARN, "game_place") {
        if (b.kind != Kind.HOUSE && b.kind != Kind.BASE && b.kind != Kind.CENTER) Small(stringResource(R.string.game_places, b.floors, b.seats))
        if (b.kind == Kind.HOUSE) Small(stringResource(R.string.game_house_about, b.floors, b.seats) + if (b.rival > 0) " " + stringResource(R.string.game_house_rival, b.rival) else "")
        when {
            b.kind == Kind.BASE -> { Small(stringResource(R.string.game_base_about)); OpenButton(desk, b) }
            client != null -> {
                if (client.isBusiness) Fact(stringResource(R.string.game_pays_day), Words.money(client.fee)) else Fact(stringResource(R.string.game_subscribers), stringResource(R.string.game_of, client.people, b.seats))
                Look.terms(g, b, live.look).forEach { (t, ok) -> Small((if (ok) "✓ " else "✗ ") + Words.terms[t.ordinal], tone = if (ok) Tone.GOOD else Tone.WARN) }
                OpenButton(desk, b)
            }
            b.kind == Kind.CENTER -> {
                Small(stringResource(R.string.game_center_about)); needs.forEach { (n, ok) -> Small((if (ok) "✓ " else "✗ ") + Words.of(n), tone = if (ok) Tone.GOOD else Tone.WARN) }
                if (g.plant.roomsOf(b.id).isNotEmpty()) OpenButton(desk, b) else Push(stringResource(R.string.game_rent_rack, Words.price(Gear.RACK.price.toDouble())), Modifier.fillMaxWidth().testTag("game_rent_rack"), isEnabled = isOpen) { firm.launch { Play.addRoom(it, b.id, null) } }
            }
            b.kind == Kind.HOUSE -> Push(stringResource(R.string.game_agree, Words.price(Play.ENTRY.toDouble())), Modifier.fillMaxWidth().testTag("game_agree")) { firm.launch { Play.agree(it, b.id) } }
            b.bid != null -> Body(stringResource(R.string.game_bid_made, Words.money(b.bid!!), Words.left((b.tenderUntil ?: g.time) - g.time)), tone = Tone.ACCENT)
            else -> {
                needs.forEach { (n, ok) -> Small((if (ok) "✓ " else "✗ ") + Words.of(n), tone = if (ok) Tone.GOOD else Tone.WARN) }
                val fair = Town.fairPrice(b)
                var share by rememberSaveable(b.id) { mutableStateOf(1f) }
                val price = (fair * share).toInt()
                Look.terms(g, b).let { l -> if (l.isNotEmpty()) Small(stringResource(R.string.game_will_ask, l.joinToString(", ") { Words.terms[it.first.ordinal].lowercase() })) }
                Fact(stringResource(R.string.game_bid_price), Words.price(price.toDouble())); Slider(share, { share = it }, Modifier.testTag("game_bid_slider"), enabled = isOpen, valueRange = 0.7f..1.4f)
                if (isOpen) Small(stringResource(R.string.game_bid_chance, Town.chance(g.city, b, price, g.events.fame)))
                Push(stringResource(R.string.game_bid), Modifier.fillMaxWidth().testTag("game_bid"), isEnabled = isOpen) { firm.launch { Play.bid(it, b.id, price) } }
            }
        }
    }
}

@Composable private fun OpenButton(desk: Desk, b: Building) = Push(stringResource(R.string.game_open_inside), Modifier.fillMaxWidth().testTag("game_open")) { desk.building = b.id; desk.room = null; desk.pick = null }

// ---------- a building ----------

/** What the plan of a building consists of, in dp. */
private class Plan(val b: Building, val rooms: List<Room>, width: Float) {
    val shape = Look.shape(b.kind)
    val zones: List<Zone> = Look.zones(b)
    private val perRow = when (shape) { Shape.HALL, Shape.SHOPS, Shape.CLASSES -> 2; else -> 1 }
    private val rowH = if (shape == Shape.HALL || shape == Shape.SHOPS) 104f else 76f
    private val rows = (zones.size + perRow - 1) / perRow
    /** Floors grow from below, halls lie one after another. */
    val cells: List<Pair<Zone, Rect>> = zones.mapIndexed { i, z ->
        val row = i / perRow; val w = (width - 24f - (perRow - 1) * 8f) / perRow
        val y = 12f + (if (perRow == 1) rows - 1 - row else if (shape == Shape.CLASSES) rows - 1 - row else row) * (rowH + 6f)
        z to Rect(12f + (i % perRow) * (w + 8f), y, 12f + (i % perRow) * (w + 8f) + w, y + rowH)
    }
    private val base = 12f + rows * (rowH + 6f) + 6f
    /** The main node is below everything; others stand in their halls. */
    val nodes: List<Pair<Room, Rect>> = rooms.filter { it.zone == null }.mapIndexed { i, r -> r to Rect(12f + i * 150f, base, 12f + i * 150f + 142f, base + 62f) } +
        rooms.filter { it.zone != null }.mapNotNull { r -> cells.firstOrNull { it.first.index == r.zone }?.second?.let { c -> r to Rect(c.right - 62f, c.bottom - 50f, c.right - 6f, c.bottom - 6f) } }
    val height = base + 74f
}

@Composable
private fun BuildingView(firm: Firm, live: Live, desk: Desk, b: Building) {
    val g = live.game; val s = skin
    val m = rememberTextMeasurer(100)
    var reel by rememberSaveable { mutableStateOf(Reel.COPPER) }
    var zone by rememberSaveable(b.id) { mutableStateOf<Int?>(null) }
    var from by rememberSaveable(b.id) { mutableStateOf<Int?>(null) }
    val camera = remember(b.id) { Camera(k = 1f) }
    val hand = remember(b.id) { Hand<Int>() }
    val rooms = g.plant.roomsOf(b.id)
    val plan = remember(b, rooms, camera.view.width) { Plan(b, rooms, if (camera.view.width > 0) camera.view.width / camera.density else 360f) }
    val node = rooms.firstOrNull { it.id == from } ?: rooms.firstOrNull { it.zone == zone && zone != null } ?: rooms.firstOrNull { it.zone == null } ?: rooms.firstOrNull()
    val name = Words.of(b)
    val scroll = rememberScrollState()
    fun wire(z: Int, r: Int) = firm.launch { Play.wire(it, b.id, z, r, reel) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().then(Modifier.scrolled(scroll))) {
            Canvas(Modifier.fillMaxWidth().heightExact(plan.height).testTag("game_building").semantics { contentDescription = name }.surface(camera, hand, Grips(
                onTap = { x, y -> val p = Offset(x, y); val r = plan.nodes.firstOrNull { it.second.contains(p) }; if (r != null) { desk.room = r.first.id; desk.pick = null } else zone = plan.cells.firstOrNull { it.second.contains(p) }?.first?.index.takeIf { it != zone } },
                // A cable is pulled out of a node and dropped on a floor.
                pull = { x, y -> plan.nodes.firstOrNull { it.second.contains(Offset(x, y)) }?.first?.id },
                onDrop = { r, x, y -> plan.cells.firstOrNull { it.second.contains(Offset(x, y)) }?.let { from = r; wire(it.first.index, r) } }
            ), isFixed = true)) {
                val dp = density
                fun Rect.px() = Rect(left * dp, top * dp, right * dp, bottom * dp)
                val round = CornerRadius(if (s.isDraft) 0f else 10 * dp)
                plan.cells.forEach { (z, cell) ->
                    val r = cell.px()
                    val run = g.plant.runs.firstOrNull { it.building == b.id && it.zone == z.index }
                    val isNoisy = z.isNoisy
                    drawRoundRect(s.house, r.topLeft, r.size, round); drawRoundRect(if (zone == z.index) s.of(Tone.ACCENT) else if (run?.isReady == true) s.good else s.line, r.topLeft, r.size, round, style = Stroke((if (zone == z.index) 3f else 1.5f) * dp))
                    label(m, Words.zone(b, z), s.text(13, FontWeight.Bold), r.left + 10 * dp, r.top + 6 * dp, r.width - 96 * dp)
                    val state = when { run == null -> Words.get(R.string.game_not_wired); !run.isReady -> Words.get(R.string.game_being_wired); else -> Words.get(R.string.game_wired, Words.reels[run.reel.ordinal]) }
                    label(m, state, s.text(12, color = if (run == null) s.warn else s.sub), r.left + 10 * dp, r.top + 22 * dp, r.width - 20 * dp)
                    // Windows of flats or places of a hall: the lit ones are online.
                    val people = live.look.homes(b.id).filter { it.vlan == z.vlan }.sumOf { live.look.report.homes[it.id]?.people ?: 0 }
                    val before = plan.zones.filter { o -> o.vlan == z.vlan && o.index < z.index && g.plant.runs.any { it.building == b.id && it.zone == o.index && it.isReady } }.sumOf { it.seats }
                    val lit = if (run?.isReady == true) (people - before).coerceIn(0, z.seats) else 0
                    val w = minOf((r.width - 24 * dp) / z.seats.coerceIn(1, 14), 26 * dp); val h = 16 * dp
                    repeat(minOf(z.seats, 28)) { i -> val o = Offset(r.left + 10 * dp + (i % 14) * w, r.top + (42 + i / 14 * 20) * dp); if (o.y + h < r.bottom) { val size = Size(w - 4 * dp, h); drawRect(if (i < lit) s.accent.copy(alpha = if (s.isDraft) 1f else 0f) else Color.Transparent, o, size); if (i < lit && !s.isDraft) drawRect(Color(0xFFFFC83D), o, size); drawRect(if (run?.isReady == true) s.ink else s.line, o, size, style = Stroke(1.2f * dp)) } }
                    if (isNoisy) label(m, Words.get(R.string.game_noisy), s.text(12, FontWeight.Bold, s.warn), r.right - 96 * dp, r.top + 6 * dp, 88 * dp, 2)
                }
                // Cables go along the wall to their node.
                g.plant.runs.filter { it.building == b.id }.forEach { run ->
                    val cell = plan.cells.firstOrNull { it.first.index == run.zone }?.second?.px() ?: return@forEach
                    val to = plan.nodes.firstOrNull { it.first.id == run.room }?.second?.px() ?: return@forEach
                    val x = cell.right + (if (plan.cells.size > 4 && run.zone % 2 == 0 && cell.right < size.width / 2 + 10 * dp) 4 else -5) * dp - (run.zone % 5) * 3 * dp
                    val p = Path().apply { moveTo(x, cell.center.y); if (to.top > cell.bottom) { lineTo(x, to.center.y); lineTo(to.right, to.center.y) } else lineTo(to.center.x, to.top) }
                    drawPath(p, s.reels[run.reel.ordinal], style = Stroke(2.5f * dp, pathEffect = if (run.isReady) null else PathEffect.dashPathEffect(floatArrayOf(7 * dp, 5 * dp))))
                }
                plan.nodes.forEach { (r, cell) ->
                    val q = cell.px(); val isOn = node?.id == r.id
                    drawRoundRect(if (isOn) s.pick else s.card, q.topLeft, q.size, round); drawRoundRect(if (isOn) s.onPick else s.ink, q.topLeft, q.size, round, style = Stroke(2 * dp))
                    val ink = if (isOn) s.onPick else s.ink
                    if (q.width > 90 * dp) { label(m, Words.room(g, r), s.text(13, FontWeight.Bold, ink), q.left + 10 * dp, q.top + 9 * dp, q.width - 20 * dp); label(m, Words.get(R.string.game_units_used, g.plant.inRoom(r.id).sumOf { it.gear.units }, r.units), s.text(12, color = ink), q.left + 10 * dp, q.top + 32 * dp, q.width - 20 * dp) }
                    else (0..2).forEach { i -> drawLine(ink, Offset(q.left + 10 * dp, q.top + (12 + i * 10) * dp), Offset(q.right - 10 * dp, q.top + (12 + i * 10) * dp), 2 * dp) }
                }
                if (hand.held != null) plan.nodes.firstOrNull { it.first.id == hand.held }?.second?.px()?.let { a -> val c = camera.toView(hand.x, hand.y); drawLine(s.reels[reel.ordinal], a.center, c, 4 * dp, StrokeCap.Round); drawCircle(s.reels[reel.ordinal], 9 * dp, c) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(8.dp)) {
            val z = plan.zones.firstOrNull { it.index == zone }
            if (z != null && node != null) Panel(tone = Tone.ACCENT, modifier = Modifier.testTag("game_zone")) {
                val meters = Mounting.distance(z, node, plan.zones)
                val isFit = Mounting.fits(reel, meters)
                Fact(Words.zone(b, z), stringResource(R.string.game_zone_about, z.seats, meters))
                val noise = Mounting.noise(reel, meters, z.isNoisy)
                if (!isFit) Small(Words.of(Why.TOO_FAR), tone = Tone.BAD) else if (noise > 0) Small(stringResource(R.string.game_noise_text), tone = Tone.WARN)
                WorkLine(live, g.plant.runs.firstOrNull { it.building == b.id && it.zone == z.index }?.id ?: 0)
                if (rooms.size > 1) Flow { rooms.forEach { r -> Pill(Words.room(g, r), r.id == node.id) { from = r.id } } }
                Buttons {
                    Push(stringResource(R.string.game_pull, Words.price(Mounting.runPrice(reel, meters, z.seats).toDouble())), Modifier.weight(1f).testTag("game_pull"), isEnabled = isFit) { wire(z.index, node.id) }
                    if ((plan.shape == Shape.HALL || plan.shape == Shape.SHOPS || plan.shape == Shape.FLOORS || plan.shape == Shape.CLASSES) && rooms.none { it.zone == z.index }) Push(stringResource(R.string.game_add_cabinet, Words.price(Gear.CABINET.price.toDouble())), Modifier.weight(1f).testTag("game_add_cabinet"), PushKind.QUIET) { firm.launch { Play.addRoom(it, b.id, z.index) } }
                }
            } else if (plan.zones.isNotEmpty()) Small(stringResource(R.string.game_building_hint)) else if (rooms.isNotEmpty()) Small(stringResource(R.string.game_technical_hint))
            if (plan.zones.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) { Reel.entries.forEach { r -> ReelCard(r, r == reel, Modifier.weight(1f)) { reel = r } } }
        }
    }
}

@Composable
internal fun ReelCard(r: Reel, isOn: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = skin
    Panel(modifier.testTag("game_reel_${r.name}"), if (isOn) Tone.ACCENT else null, onClick) {
        Canvas(Modifier.fillMaxWidth().heightExact(30f)) { val c = center; val k = s.reels[r.ordinal]; if (s.isDraft) (1..4).forEach { drawCircle(k, it * 3.6f * density, c, style = Stroke(1.4f * density)) } else { drawCircle(k, 11 * density, c, style = Stroke(6 * density)); drawCircle(s.line, 4 * density, c, style = Stroke(density)) } }
        androidx.compose.material3.Text(Words.reels[r.ordinal], Modifier.fillMaxWidth(), style = s.text(12, FontWeight.Bold), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
    }
}

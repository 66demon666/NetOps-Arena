package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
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
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Item
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Room

/** Height of one unit of a cabinet and the width of its rails, in dp. */
private const val UNIT = 50f
private const val RAIL = 20f
private const val TOP = 8f

private sealed interface InRack { data class Cord(val item: Int) : InRack; data class Move(val item: Int, val dy: Float) : InRack }

/** A cabinet with its devices and cords, and the shelf with what has been bought. */
@Composable
internal fun RackView(firm: Firm, live: Live, desk: Desk, room: Room) {
    val g = live.game; val s = skin
    val items = g.plant.inRoom(room.id)
    val climate = Mounting.climate(g.plant, room)
    val m = rememberTextMeasurer(200)
    val camera = remember(room.id) { Camera(k = 1f) }
    val hand = remember(room.id) { Hand<InRack>() }
    /** A thing of the shelf that has been touched and waits for its place. */
    var armed by rememberSaveable(room.id) { mutableStateOf<Int?>(null) }
    var cord by remember(room.id) { mutableStateOf<Int?>(null) }
    var carried by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var rackAt by remember { mutableStateOf(Offset.Zero) }
    var boxAt by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current.density
    val name = Words.room(g, room)
    fun rect(i: Item, width: Float) = Rect(RAIL + 4, TOP + i.unit * UNIT + 2, width - RAIL - 4, TOP + (i.unit + i.gear.units) * UNIT - 2)
    fun width() = camera.view.width / density
    fun unitAt(y: Float) = ((y - TOP) / UNIT).toInt()
    fun itemAt(x: Float, y: Float) = items.firstOrNull { rect(it, width()).contains(Offset(x, y)) }
    fun block(i: Item): Int? = i.device?.let { d -> g.scheme.part(d, Part.PORTS)?.id ?: d }
    fun join(a: Int, b: Int) { val x = g.plant.item(a)?.let(::block); val y = g.plant.item(b)?.let(::block); if (x != null && y != null && x != y) { if (Play.hasChoice(g, x, y)) desk.sheet = Sheet.Cable(x, y) else firm.launch { Play.connect(it, x, y) } } }
    /** Where a thing of this size would stand if it were let go here. */
    fun spot(item: Int, y: Float): Int { val n = g.plant.item(item)?.gear?.units ?: 1; return unitAt(y).coerceIn(0, (room.units - n).coerceAtLeast(0)) }
    val scroll = rememberScrollState()

    Box(Modifier.fillMaxSize().onGloballyPositioned { boxAt = it.positionInRoot() }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Small(stringResource(R.string.game_units_used, climate.used, climate.units), tone = Tone.PLAIN)
                Small("${climate.temperature}°C", tone = if (climate.temperature > 45) Tone.BAD else if (climate.temperature > 35) Tone.WARN else Tone.GOOD)
                Small(stringResource(R.string.game_watts, climate.watts), tone = Tone.PLAIN)
                Small(if (climate.reserve > 0) stringResource(R.string.game_battery, climate.reserve) else stringResource(R.string.game_battery_none), Modifier.weight(1f))
            }
            Box(Modifier.weight(1f).fillMaxWidth().scrolled(scroll)) {
                Canvas(Modifier.fillMaxWidth().heightExact(TOP * 2 + room.units * UNIT).onGloballyPositioned { rackAt = it.positionInRoot() }.testTag("game_rack").semantics { contentDescription = name }.surface(camera, hand, Grips(
                    onTap = { x, y ->
                        val i = itemAt(x, y); val a = armed; val c = cord
                        armed = null; cord = null
                        when { a != null && i == null -> firm.launch { Play.mount(it, a, room.id, spot(a, y)) }; c != null && i != null && i.id != c -> join(c, i.id); i != null -> desk.pick = Pick(Pick.Kind.ITEM, i.id).takeIf { it != desk.pick }; else -> desk.pick = null }
                    },
                    // A cord is pulled out of the ports, a device is lifted by a long touch.
                    pull = { x, y -> itemAt(x, y)?.takeIf { it.gear.isActive && y > rect(it, width()).top + 20 }?.let { InRack.Cord(it.id) } },
                    lift = { x, y -> itemAt(x, y)?.let { InRack.Move(it.id, y - rect(it, width()).top) } },
                    onDrop = { h, x, y -> when (h) { is InRack.Cord -> itemAt(x, y)?.let { join(h.item, it.id) }; is InRack.Move -> firm.launch { Play.mount(it, h.item, room.id, spot(h.item, y - h.dy + UNIT / 2)) } } }
                ), isFixed = true)) {
                    val dp = this.density; val w = size.width / dp
                    val round = CornerRadius(if (s.isDraft) 0f else 12 * dp)
                    drawRoundRect(if (s.isDraft) s.bar else s.line, Offset(4 * dp, 2 * dp), Size(size.width - 8 * dp, size.height - 4 * dp), round)
                    if (s.isDraft) drawRect(s.ink, Offset(4 * dp, 2 * dp), Size(size.width - 8 * dp, size.height - 4 * dp), style = Stroke(2 * dp))
                    repeat(room.units) { u ->
                        val y = (TOP + u * UNIT) * dp
                        if (items.none { u in it.unit until it.unit + it.gear.units }) { drawRect(if (s.isDraft) s.frame else s.back, Offset((RAIL + 4) * dp, y + 2 * dp), Size((w - RAIL * 2 - 8) * dp, (UNIT - 4) * dp)); if (armed != null) drawRect(s.of(Tone.ACCENT), Offset((RAIL + 4) * dp, y + 2 * dp), Size((w - RAIL * 2 - 8) * dp, (UNIT - 4) * dp), style = Stroke(1.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * dp, 5 * dp)))) }
                        label(m, "${u + 1}", s.text(12, color = s.sub), 7 * dp, y + 16 * dp, 18 * dp)
                    }
                    // The place under a carried thing.
                    val ghost = carried?.let { (i, o) -> val y = (o.y - rackAt.y) / dp; val x = (o.x - rackAt.x) / dp; if (x in 0f..w && o.y > boxAt.y && y in 0f..(TOP * 2 + room.units * UNIT)) i to spot(i, y) else null } ?: (hand.held as? InRack.Move)?.let { it.item to spot(it.item, hand.y - it.dy + UNIT / 2) }
                    ghost?.let { (i, u) ->
                        val n = g.plant.item(i)?.gear?.units ?: 1
                        val ok = Mounting.isFree(g.plant, room, u, n, i)
                        drawRect((if (ok) s.of(Tone.ACCENT) else s.bad).copy(alpha = 0.25f), Offset((RAIL + 4) * dp, (TOP + u * UNIT) * dp), Size((w - RAIL * 2 - 8) * dp, n * UNIT * dp))
                        drawRect(if (ok) s.of(Tone.ACCENT) else s.bad, Offset((RAIL + 4) * dp, (TOP + u * UNIT) * dp), Size((w - RAIL * 2 - 8) * dp, n * UNIT * dp), style = Stroke(2 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8 * dp, 6 * dp))))
                    }
                    items.forEach { i -> val r = rect(i, w); gear(g, live, i, Rect(r.left * dp, r.top * dp, r.right * dp, r.bottom * dp), s, m, desk.pick == Pick(Pick.Kind.ITEM, i.id) || cord == i.id, room) }
                    cords(live, room, items, w, s, desk.pick)
                    (hand.held as? InRack.Cord)?.let { h -> items.firstOrNull { it.id == h.item }?.let { i -> val r = rect(i, w); drawLine(s.of(Tone.ACCENT), Offset(r.center.x * dp, (r.bottom - 14) * dp), Offset(hand.x * dp, hand.y * dp), 4 * dp, StrokeCap.Round); drawCircle(s.of(Tone.ACCENT), 8 * dp, Offset(hand.x * dp, hand.y * dp)) } }
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).padding(8.dp), Arrangement.spacedBy(8.dp)) {
                val i = desk.pick?.takeIf { it.kind == Pick.Kind.ITEM }?.let { g.plant.item(it.id) }?.takeIf { it.room == room.id }
                if (i != null) ItemCard(firm, live, desk, i) { cord = i.id } else {
                    val hanging = climate.hanging > 0
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { Title(stringResource(R.string.game_shelf)); Small(stringResource(if (cord != null) R.string.game_cord_hint else if (armed != null) R.string.game_armed_hint else if (g.plant.shelf.isEmpty()) R.string.game_shelf_empty else R.string.game_shelf_hint)) }
                        if (hanging) Push(stringResource(R.string.game_tidy), Modifier.testTag("game_tidy"), PushKind.QUIET) { firm.launch { Play.tidy(it, room.id) } }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(g.plant.shelf.groupBy { it.gear to (it.condition >= 99.5) }.values.toList(), key = { it.first().id }) { same ->
                            ShelfCard(same, armed in same.map { it.id }, { id, o -> carried = id to o }, { id, o ->
                                carried = null
                                val y = (o.y - rackAt.y) / density
                                if (o.y > boxAt.y && y >= 0 && y <= TOP * 2 + room.units * UNIT && !same.first().gear.isSmall) firm.launch { Play.mount(it, id, room.id, spot(id, y)) }
                            }) { armed = if (armed in same.map { it.id } || same.first().gear.isSmall) null else same.first().id }
                        }
                    }
                }
            }
        }
        carried?.let { (i, o) -> Canvas(Modifier.fillMaxSize()) { val p = o - boxAt; drawRect(s.card, p - Offset(70 * density, 20 * density), Size(140 * density, 40 * density)); drawRect(s.of(Tone.ACCENT), p - Offset(70 * density, 20 * density), Size(140 * density, 40 * density), style = Stroke(2 * density)); g.plant.item(i)?.let { label(m, Words.of(it.gear), s.text(13, FontWeight.Bold), p.x - 64 * density, p.y - 9 * density, 128 * density, 1) } } }
    }
}

/** A thing of the shelf. It is dragged by a long touch, or touched and then the place is touched. */
@Composable
private fun ShelfCard(same: List<Item>, isOn: Boolean, onCarry: (Int, Offset) -> Unit, onLet: (Int, Offset) -> Unit, onTap: () -> Unit) {
    val i = same.first(); val s = skin
    var at by remember { mutableStateOf(Offset.Zero) }
    var last by remember { mutableStateOf(Offset.Zero) }
    val carry by rememberUpdatedState(onCarry); val let by rememberUpdatedState(onLet)
    Panel(Modifier.width(150.dp).testTag("game_shelf_${i.gear.name}").onGloballyPositioned { at = it.positionInRoot() }.pointerInput(i.id) {
        detectDragGesturesAfterLongPress(onDragStart = { last = at + it; carry(i.id, last) }, onDrag = { c, _ -> c.consume(); last = at + c.position; carry(i.id, last) }, onDragEnd = { let(i.id, last) }, onDragCancel = { let(i.id, Offset(-1f, -1f)) })
    }, if (isOn) Tone.ACCENT else null, onTap) {
        Canvas(Modifier.fillMaxWidth().heightExact(24f)) { face(i.gear, Rect(0f, 0f, size.width, size.height), s, 0, s.line) }
        Text(Words.of(i.gear) + if (same.size > 1) " × ${same.size}" else "", style = s.text(13, FontWeight.Bold), maxLines = 1)
        Small(if (i.gear.isSmall) stringResource(R.string.game_spare) else stringResource(R.string.game_units, i.gear.units) + if (i.condition < 99.5) ", ${i.condition.toInt()}%" else "")
    }
}

/** The front of a thing: ports, rings, fans, a battery. [used] ports are lit. */
private fun DrawScope.face(gear: Gear, r: Rect, s: Skin, used: Int, lit: Color) {
    val dp = density
    fun port(x: Float, y: Float, z: Float, isOn: Boolean) { val c = CornerRadius(if (s.isDraft) 0f else 2.5f * dp); if (isOn) drawRoundRect(lit, Offset(x, y), Size(z, z), c) else if (!s.isDraft) drawRoundRect(s.grid, Offset(x, y), Size(z, z), c); if (s.isDraft) drawRect(s.ink, Offset(x, y), Size(z, z), style = Stroke(dp)) }
    val (count, fast) = when (gear) { Gear.SWITCH -> 24 to 2; Gear.SWITCH48 -> 48 to 4; Gear.ROUTER -> 8 to 2; Gear.CORE -> 24 to 8; Gear.OLT -> 8 to 2; Gear.PATCH -> 24 to 0; Gear.CROSS -> 8 to 0; Gear.SFP1, Gear.SFP10 -> 3 to 0; else -> 0 to 0 }
    when (gear) {
        Gear.ORGANIZER -> { val n = (r.width / (34 * dp)).toInt().coerceIn(3, 8); val step = r.width / n; repeat(n) { i -> val x = r.left + i * step + 4 * dp; val p = Path().apply { moveTo(x, r.top + 2 * dp); lineTo(x, r.bottom - 3 * dp); lineTo(x + step - 10 * dp, r.bottom - 3 * dp); lineTo(x + step - 10 * dp, r.top + 2 * dp) }; drawPath(p, s.sub, style = Stroke(2 * dp)) } }
        Gear.FANS -> { val n = (r.width / (30 * dp)).toInt().coerceIn(3, 6); repeat(n) { i -> val c = Offset(r.left + (i + 0.5f) * r.width / n, r.center.y); val z = minOf(r.height / 2, 11 * dp); drawCircle(s.sub, z, c, style = Stroke(1.6f * dp)); drawLine(s.sub, c - Offset(z, 0f), c + Offset(z, 0f), 1.4f * dp); drawLine(s.sub, c - Offset(0f, z), c + Offset(0f, z), 1.4f * dp) } }
        Gear.UPS -> gauge(Offset(r.left, r.center.y - 5 * dp), Size(r.width * 0.7f, 10 * dp), 1.0, s.good, s)
        Gear.CACHE, Gear.ANALYZER -> (0..3).forEach { i -> drawRect(s.sub, Offset(r.left + i * 34 * dp, r.top + 2 * dp), Size(28 * dp, r.height - 4 * dp), style = Stroke(1.4f * dp)) }
        else -> {
            val rows = if (count > 8) 2 else 1
            val cols = count / rows
            val z = minOf((r.width * (if (fast > 0) 0.78f else 1f)) / cols - 2 * dp, r.height / rows - 2 * dp, 15 * dp).coerceAtLeast(2 * dp)
            repeat(count) { i -> port(r.left + (i / rows) * (z + 2 * dp), r.top + (i % rows) * (z + 2 * dp), z, i < used) }
            repeat(fast) { i -> port(r.right - (fast - i + 1) / 2 * (z + 3 * dp), r.top + (i % 2) * (z + 2 * dp), z, used - count > i) }
        }
    }
}

private fun DrawScope.gear(g: com.warfarellen.netops.arena.game.conductor.Game, live: Live, i: Item, r: Rect, s: Skin, m: androidx.compose.ui.text.TextMeasurer, isPicked: Boolean, room: Room) {
    val dp = density
    val round = CornerRadius(if (s.isDraft) 0f else 8 * dp)
    drawRoundRect(s.card, r.topLeft, r.size, round)
    drawRoundRect(if (i.isBroken) s.bad else if (isPicked) s.of(Tone.ACCENT) else if (s.isDraft) s.ink else s.line, r.topLeft, r.size, round, style = Stroke((if (isPicked) 3f else 1.5f) * dp))
    val device = g.scheme.device(i.device)
    val ports = device?.let { g.scheme.part(it.id, Part.PORTS) }
    val used = ports?.let { g.scheme.usedPorts(it.id) } ?: if (i.gear == Gear.PATCH) g.plant.runs.filter { it.room == room.id && it.isReady }.sumOf { x -> g.city.building(x.building)?.let { b -> Look.zones(b).firstOrNull { z -> z.index == x.zone }?.seats } ?: 0 } else if (i.gear == Gear.CROSS) g.plant.lays.count { it.streets.isNotEmpty() && (it.from == room.id || it.to == room.id) } else 0
    val right = when {
        i.isBroken -> Words.get(R.string.game_broken) to s.bad; device != null -> Words.get(R.string.game_of, used, g.scheme.totalPorts(device.id)) to if (used >= g.scheme.totalPorts(device.id)) s.warn else s.good
        i.gear == Gear.UPS -> Words.get(R.string.game_battery, Mounting.climate(g.plant, room).reserve) to s.good; i.gear.life > 0 && i.condition < 40 -> "${i.condition.toInt()}%" to s.warn; else -> "" to s.sub
    }
    label(m, device?.let(Words::of) ?: Words.of(i.gear), s.text(12, FontWeight.Bold), r.left + 10 * dp, r.top + 3 * dp, r.width * 0.62f)
    label(m, right.first, s.text(12, FontWeight.Bold, right.second), r.left + r.width * 0.6f, r.top + 3 * dp, r.width * 0.4f - 10 * dp, 2)
    // Lit ports are green while the device works.
    val isDead = i.device in Mounting.dead(g.plant, g.time)
    face(i.gear, Rect(r.left + 10 * dp, r.top + 20 * dp, r.right - 10 * dp, minOf(r.bottom - 4 * dp, r.top + 46 * dp)), s, used, if (isDead) s.bad else if (i.gear == Gear.PATCH || i.gear == Gear.CROSS) s.traffic else if (s.isDraft) s.ink else s.good)
}

/** Cords between the things of a cabinet: hanging ones in the way of the air, tidy ones along the rail. */
private fun DrawScope.cords(live: Live, room: Room, items: List<Item>, w: Float, s: Skin, pick: Pick?) {
    val g = live.game; val dp = density
    val next = HashMap<Int, Int>()
    fun port(i: Item, n: Int): Offset {
        val x = RAIL + 14 + ((n / 2) * 11f).coerceAtMost((w - RAIL * 2 - 30) * 0.72f)
        return Offset(x + 4, TOP + i.unit * UNIT + 30 + (n % 2) * 11)
    }
    val patch = items.firstOrNull { it.gear == Gear.PATCH }
    val cross = items.firstOrNull { it.gear == Gear.CROSS }
    fun owner(block: Int): Item? = g.scheme.block(block)?.let { b -> items.firstOrNull { it.device == (b.device ?: b.id) } }
    g.plant.lays.filter { it.from == room.id || it.to == room.id }.forEachIndexed { k, l ->
        val c = g.scheme.cables.firstOrNull { it.id == l.cable } ?: return@forEachIndexed
        val a = owner(c.a); val b = owner(c.b)
        val known = listOfNotNull(a, b)
        if (known.isEmpty()) return@forEachIndexed
        val isHome = listOf(c.a, c.b).any { g.scheme.block(it)?.part == Part.HOME }
        val first = known[0]; val second = known.getOrNull(1) ?: if (isHome) patch else cross
        val color = if (l.isTorn) s.bad else s.reels[l.reel.ordinal]
        val isPicked = pick == Pick(Pick.Kind.CABLE, l.cable)
        repeat(minOf(c.ports, 12)) { n ->
            val p = port(first, next.merge(first.id, 1, Int::plus)!! - 1)
            val q = second?.let { x -> port(x, next.merge(x.id, 1, Int::plus)!! - 1) } ?: Offset(if (isHome) 2f else w - 2f, TOP + first.unit * UNIT + 24 + n * 2)
            val path = Path().apply {
                moveTo(p.x * dp, p.y * dp)
                if (l.isTidy) { val rail = w - RAIL + 4 + (k % 4) * 3f; lineTo(rail * dp, p.y * dp); lineTo(rail * dp, q.y * dp); lineTo(q.x * dp, q.y * dp) }
                else { val sag = maxOf(p.y, q.y) + 26 + (k * 7 + n * 3) % 22; cubicTo((p.x + 6) * dp, sag * dp, (q.x + 18 + n * 2) * dp, sag * dp, q.x * dp, q.y * dp) }
            }
            drawPath(path, color.copy(alpha = if (l.isTidy) 0.55f else 0.95f), style = Stroke((if (isPicked) 4f else 2f) * dp, cap = StrokeCap.Round, pathEffect = if (l.isReady) null else PathEffect.dashPathEffect(floatArrayOf(7 * dp, 5 * dp))))
        }
    }
}

@Composable
private fun ItemCard(firm: Firm, live: Live, desk: Desk, i: Item, onCord: () -> Unit) {
    val g = live.game
    val device = g.scheme.device(i.device)
    PickCard(device?.let(Words::of) ?: Words.of(i.gear), if (i.gear.life > 0) if (i.isBroken) stringResource(R.string.game_broken) else "${i.condition.toInt()}%" else null, if (i.isBroken || i.condition < 30) Tone.BAD else if (i.condition < 60) Tone.WARN else Tone.GOOD, "game_item") {
        Small(Words.about(i.gear)); if (i.gear.watts > 0) Small(stringResource(R.string.game_watts, i.gear.watts))
        if (i.gear.life > 0 && i.condition < 30 && !i.isBroken) Body(stringResource(R.string.game_old), tone = Tone.WARN)
        WorkLine(live, i.id)
        val cables = (device?.let { g.scheme.part(it.id, Part.PORTS)?.id } ?: i.device)?.let { g.scheme.cablesOf(it) }.orEmpty()
        cables.take(8).forEach { c -> LinkRow("${BlockWords.via(live, c.a)} — ${BlockWords.via(live, c.b)}", value = if (g.plant.lay(c.id)?.isTidy == true) "✓" else null) { desk.showOnCanvas(Pick(Pick.Kind.CABLE, c.id)) } }
        if (i.device != null) Buttons { Push(stringResource(R.string.game_plug), Modifier.weight(1f).testTag("game_cord")) { onCord(); desk.pick = null }; Push(stringResource(R.string.game_in_logic), Modifier.weight(1f).testTag("game_in_logic"), PushKind.QUIET) { desk.turnTo(Tab.LOGIC, g) } }
        Buttons {
            if (i.gear.life > 0 && (i.isBroken || i.condition < 90)) Push(stringResource(R.string.game_service, Words.price(Play.servicePrice(i.gear).toDouble())), Modifier.weight(1f).testTag("game_service"), PushKind.QUIET) { firm.launch { Play.service(it, i.id) } }
            if (g.plant.shelf.any { it.gear == i.gear && it.condition > i.condition }) Push(stringResource(R.string.game_replace), Modifier.weight(1f).testTag("game_replace"), PushKind.QUIET) { firm.launch { Play.replace(it, i.id) } }
            Push(stringResource(R.string.game_unmount), Modifier.weight(1f).testTag("game_unmount"), PushKind.QUIET) { firm.launch { Play.unmount(it, i.id) }; desk.pick = null }
        }
    }
}

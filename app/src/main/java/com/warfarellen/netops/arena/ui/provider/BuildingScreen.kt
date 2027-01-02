package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Floor
import com.warfarellen.netops.arena.engine.provider.Hall
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Run
import com.warfarellen.netops.arena.engine.provider.RunKind
import com.warfarellen.netops.arena.engine.provider.Staff
import com.warfarellen.netops.arena.engine.provider.Streets
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val GOLD = Color(0xFFE0AC00)

/** An object from inside: a house with its floors, streets of a district, a data centre, a factory. The rack is one touch away. */
@Composable
internal fun ObjectPage(live: Live, p: Place, chosen: Chosen, panel: Panel?, act: PanelActions, modifier: Modifier = Modifier) {
    val hall = p.hall
    if (hall != null) return FloorPage(live, p, hall, panel, act, modifier)
    val scroll = rememberScrollState()
    Column(modifier.verticalScroll(scroll).padding(horizontal = 14.dp).testTag("provider_object"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.kind == PlaceKind.DATACENTER) MeetRoom(live, p, scroll, act)
        Homes(live, p, chosen, act)
        chosen.way?.let { Text(it, Modifier.fillMaxWidth().testTag("provider_way"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        RackRow(live, p, act)
        Box(Modifier.size(12.dp))
    }
}

/** The rack of a node in one line, and the door to it. */
@Composable
private fun RackRow(live: Live, p: Place, act: PanelActions) = Card(tag = "provider_open_rack", onClick = { act.open(View.Point(p.id)) }) {
    val w = live.world
    val boards = w.devices.filter { it.place == p.id }.flatMap { w.boards(it.id) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.provider_rack_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.provider_rack_used, w.used(p.id), p.units) + ", " + stringResource(R.string.provider_ports_word) + " " + stringResource(R.string.provider_ports_used, boards.sumOf { taken(w, it) }, boards.sumOf { it.type.access }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(stringResource(R.string.provider_open_sign), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

// -------------------------------------------------------------------- the meet-me room of a data centre

private sealed interface Meet { data object Lead : Meet }

/** Cards of networks that stand in the same room. A cable is led from the own one to another. */
@Composable
private fun MeetRoom(live: Live, p: Place, scroll: androidx.compose.foundation.ScrollState, act: PanelActions) = Card {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    Text(stringResource(R.string.provider_meet_title), style = MaterialTheme.typography.titleSmall)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val peers = Peer.entries.filter { it.kind != Peer.Kind.CUSTOMER || w.has(it.research) }
        val columns = 3
        val width = maxWidth.value / columns
        val high = 74f
        // The first card is ours, the others stand around it.
        fun at(i: Int) = Offset((i % columns) * width, (i / columns) * (high + 30))
        val rows = (peers.size + columns) / columns
        val hand = remember(p.id) { Hand<Meet>() }
        fun peer(x: Float, y: Float): Peer? = peers.indices.firstOrNull { i -> at(i + 1).let { x >= it.x && x < it.x + width && y >= it.y && y < it.y + high } }?.let { peers[it] }
        val grips = Grips<Meet>(
            pull = { x, y -> if (x < width && y < high) Meet.Lead else null },
            onDrop = { _, x, y -> peer(x, y)?.let { act.panel(Panel.OfPeer(it, p.id)) } },
            onTap = { x, y -> peer(x, y)?.let { act.panel(Panel.OfPeer(it, p.id)) } ?: if (x < width && y < high) act.open(View.Point(p.id)) else act.close() }
        )
        Box(Modifier.size(maxWidth, (rows * (high + 30)).dp).grips(hand, 1f, scroll, grips).testTag("provider_meet")) {
            Canvas(Modifier.fillMaxSize()) { withTransform({ scale(density, density, Offset.Zero) }) {
                peers.forEachIndexed { i, o ->
                    val own = w.blocks.firstOrNull { it.peer == o && it.place == p.id } ?: return@forEachIndexed
                    val isOn = w.wireAt(own.id, "line") != null
                    val to = at(i + 1)
                    val lane = high + 5 + i * 4f
                    val x = 16f + i * 12
                    val end = to.x + width / 2
                    val points = if (to.y == 0f) listOf(Offset(x, high), Offset(x, lane), Offset(end, lane), Offset(end, high)) else listOf(Offset(x, high), Offset(x, lane), Offset(end, lane), Offset(end, to.y))
                    drawPath(bent(points, 5f), GOLD, style = Stroke(3f, pathEffect = if (isOn) null else PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                }
                if (hand.held != null) { drawLine(GOLD, Offset(width / 2, high), Offset(hand.x, hand.y), 4f); drawCircle(GOLD, 7f, Offset(hand.x, hand.y)) }
            } }
            MeetCard(stringResource(R.string.provider_you), stringResource(R.string.provider_rack_title), c.primary, Modifier.offset(0.dp, 0.dp).size((width - 8).dp, high.dp)) { act.open(View.Point(p.id)) }
            peers.forEachIndexed { i, o ->
                val own = w.blocks.firstOrNull { it.peer == o && it.place == p.id }
                val about = when { own != null && w.wireAt(own.id, "line") == null -> stringResource(R.string.provider_meet_wait); own != null -> speed(live.report.load[own.id] ?: 0.0); !w.has(o.research) -> stringResource(R.string.provider_needs_short); else -> credits(o.price) }
                val isHeld = hand.held != null && peer(hand.x, hand.y) == o
                MeetCard(stringResource(peerTitle(o)), about, if (isHeld) GOLD else if (own != null) c.secondary else c.outline, Modifier.offset(at(i + 1).x.dp, at(i + 1).y.dp).size((width - 8).dp, high.dp).testTag("provider_meet_${o.name}")) { act.panel(Panel.OfPeer(o, p.id)) }
            }
        }
    }
    Body(stringResource(R.string.provider_meet_how))
}

@Composable
private fun MeetCard(title: String, about: String, color: Color, modifier: Modifier, onClick: () -> Unit) = Surface(modifier.semantics(mergeDescendants = true) { role = Role.Button; onClick { onClick(); true } }, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(2.dp, color)) {
    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(about, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// -------------------------------------------------------------------- a big building

private enum class FloorLayer(val title: Int) { CABLES(R.string.provider_layer_cables), TRAYS(R.string.provider_layer_trays) }

private sealed interface Haul {
    /** A cable from a node. */
    data class FromNode(val node: Int) : Haul
    /** The same cable, begun at the sockets. */
    data class FromOutlet(val outlet: Int) : Haul
    /** A node that is carried to another cell. */
    data class Node(val node: Int) : Haul
    /** Cells that get a tray, a new list for every finger. */
    class Tray(val cells: MutableList<Int>) : Haul
}

/** Letter on the card of a node: the main one and numbers. */
private fun sign(p: Place): String = if (p.parent == null) AppText.get(R.string.provider_node_sign) else p.name

/** The plan of a factory or a hospital: rooms, sockets, nodes, trays and cables between them. */
@Composable
private fun FloorPage(live: Live, p: Place, hall: Hall, panel: Panel?, act: PanelActions, modifier: Modifier) = BoxWithConstraints(modifier) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    var layer by rememberSaveable(p.id) { mutableStateOf(FloorLayer.CABLES) }
    val unit = (minOf(maxWidth.value, 460f) - 16) / Floor.COLUMNS
    val density = LocalDensity.current.density
    val measurer = rememberMeasurer()
    val painter = remember(live, c, measurer) { Painter(live, null, c, measurer) }
    val hand = remember(p.id) { Hand<Haul>() }
    val scroll = rememberScrollState()
    val now by rememberUpdatedState(w)
    val picked = (panel as? Panel.OfNode)?.id
    val outlet = (panel as? Panel.OfRun)?.outlet
    val isPlacing = panel is Panel.NewCloset

    fun cell(x: Float, y: Float): Int? = if (x < 0 || y < 0 || x >= Floor.COLUMNS || y >= Floor.ROWS) null else Floor.cell(x.toInt(), y.toInt())
    fun node(x: Float, y: Float): Place? = now.nodes(p.id).minByOrNull { far(it.cell, x, y) }?.takeIf { far(it.cell, x, y) < 0.85f }
    fun socket(x: Float, y: Float): Int? = hall.outlets.indices.minByOrNull { far(hall.outlets[it].cell, x, y) }?.takeIf { far(hall.outlets[it].cell, x, y) < 0.8f }
    val grips = Grips<Haul>(
        pull = { x, y ->
            val at = cell(x, y)
            when {
                isPlacing || at == null -> null
                layer == FloorLayer.TRAYS -> Haul.Tray(mutableListOf(at)).takeIf { now.place(p.id)!!.trays[at] != null || node(x, y) != null || Floor.near(at).any { n -> n in now.place(p.id)!!.trays } }
                else -> node(x, y)?.let { Haul.FromNode(it.id) } ?: socket(x, y)?.takeIf { o -> o in Floor.unserved(now, p.id) }?.let { Haul.FromOutlet(it) }
            }
        },
        lift = { x, y -> node(x, y)?.let { Haul.Node(it.id) } },
        onMove = { g, x, y -> if (g is Haul.Tray) cell(x, y)?.let { to ->
            // Cells the finger has jumped over are filled.
            var at = g.cells.last()
            while (at != to) { at = if (Floor.col(at) != Floor.col(to)) at + (if (Floor.col(to) > Floor.col(at)) 1 else -1) else at + (if (Floor.row(to) > Floor.row(at)) 1 else -1) * Floor.COLUMNS; if (at !in g.cells) g.cells += at }
        } },
        onDrop = { g, x, y ->
            when (g) {
                is Haul.FromNode -> socket(x, y)?.takeIf { it in Floor.unserved(now, p.id) }?.let { act.panel(Panel.OfRun(p.id, it, g.node)) } ?: node(x, y)?.takeIf { it.id != g.node }?.let { to -> act.edit { Provider.trunk(it, g.node, to.id) } }
                is Haul.FromOutlet -> node(x, y)?.let { act.panel(Panel.OfRun(p.id, g.outlet, it.id)) }
                is Haul.Node -> cell(x, y)?.let { to -> act.edit { Provider.moveNode(it, g.node, to) } }
                is Haul.Tray -> act.edit { Provider.tray(it, p.id, g.cells) }
            }
        },
        onTap = { x, y ->
            val at = cell(x, y)
            val n = node(x, y)
            val o = socket(x, y)
            when {
                isPlacing && at != null -> { act.close(); act.edit { world -> Provider.closet(world, p.id, at, world.nodes(p.id).size.toString()) } }
                layer == FloorLayer.TRAYS -> if (at != null) act.edit { Provider.tray(it, p.id, listOf(at), isMore = true) }
                n != null && outlet != null -> act.panel(Panel.OfRun(p.id, outlet, n.id))
                n != null && picked != null && n.id != picked -> act.edit { Provider.trunk(it, picked, n.id) }
                n != null -> act.panel(Panel.OfNode(n.id))
                o != null -> act.panel(Panel.OfRun(p.id, o, picked))
                else -> act.close()
            }
        }
    )
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloorLayer.entries.forEach { l -> FilterChip(selected = layer == l, onClick = { act.close(); layer = l }, label = { Text(stringResource(l.title)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_floor_${l.name}")) }
            Box(Modifier.weight(1f))
            OutlinedButton(onClick = { layer = FloorLayer.CABLES; act.panel(Panel.NewCloset(p.id)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_closet")) { Text(stringResource(R.string.provider_closet_add)) }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).testTag("provider_floor"), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size((unit * Floor.COLUMNS).dp, (unit * Floor.ROWS).dp).grips(hand, unit, scroll, grips)) {
                Canvas(Modifier.fillMaxSize().testTag("provider_plan")) { withTransform({ scale(density, density, Offset.Zero) }) {
                    painter.least = 12f
                    floor(painter, live, p, hall, unit, layer, picked, outlet, isPlacing)
                    hand.held?.let { haul(painter, w, p, hall, unit, it, hand, c, ::socket, ::node) }
                } }
                w.nodes(p.id).forEach { n ->
                    val moving = (hand.held as? Haul.Node)?.node == n.id
                    val x = if (moving) hand.x - 0.5f else Floor.col(n.cell).toFloat()
                    val y = if (moving) hand.y - 0.5f else Floor.row(n.cell).toFloat()
                    val isBad = w.blocks.any { it.place == n.id && it.id in live.faults }
                    Surface(Modifier.offset((x * unit - 5).dp, (y * unit - 1).dp).size((unit + 10).dp, (unit + 2).dp).testTag("provider_node_${n.id}").semantics { role = Role.Button; onClick { act.panel(Panel.OfNode(n.id)); true } }, shape = RoundedCornerShape(6.dp), color = if (isBad) c.error else c.primary, border = BorderStroke(2.dp, if (n.id == picked) c.onSurface else c.surface)) {
                        Box(contentAlignment = Alignment.Center) { Text(sign(n), style = MaterialTheme.typography.labelLarge, color = if (isBad) c.onError else c.onPrimary, maxLines = 1) }
                    }
                }
            }
            Text(stringResource(if (layer == FloorLayer.TRAYS) R.string.provider_floor_how_trays else R.string.provider_floor_how), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

private fun far(cell: Int, x: Float, y: Float) = hypot(Floor.col(cell) + 0.5f - x, Floor.row(cell) + 0.5f - y)

private fun runColor(k: RunKind, c: ColorScheme): Color = when (k) { RunKind.COPPER -> c.primary; RunKind.SHIELDED -> Color(0xFF8E6BD8); RunKind.FIBRE -> GOLD }

private fun DrawScope.floor(painter: Painter, live: Live, p: Place, hall: Hall, unit: Float, layer: FloorLayer, picked: Int?, outlet: Int?, isPlacing: Boolean) {
    val w = live.world
    val c = painter.c
    fun mid(cell: Int) = Offset((Floor.col(cell) + 0.5f) * unit, (Floor.row(cell) + 0.5f) * unit)
    val open = Floor.unserved(w, p.id).toSet()
    hall.rooms.forEach { r ->
        val at = Offset(r.col * unit, r.row * unit)
        val size = Size(r.width * unit, r.height * unit)
        drawRect(if (r.kind.isNoisy) c.error.copy(alpha = 0.10f).compositeOver(c.surfaceContainerLowest) else if (r.kind.name == "CORRIDOR") c.surfaceContainerHigh else c.surfaceContainerLowest, at, size)
        drawRect(c.outline, at, size, style = Stroke(1.5f))
    }
    // Trays: the more of them hang in a cell, the wider the band, and red means full.
    val load = Floor.load(w, p.id)
    val place = w.place(p.id) ?: p
    place.trays.forEach { (cell, n) ->
        val used = (load[cell] ?: 0).toFloat() / (n * Floor.CAPACITY)
        val color = if (used > 0.9f) c.error else c.onSurfaceVariant
        val wide = unit * (0.34f + 0.16f * n)
        fun joins(o: Int) = place.trays[o] != null
        val m = mid(cell)
        val a = if (layer == FloorLayer.TRAYS) 0.45f else 0.2f
        Floor.near(cell).filter { joins(it) }.forEach { o -> val t = mid(o); drawLine(color.copy(alpha = a), m, Offset((m.x + t.x) / 2, (m.y + t.y) / 2), wide) }
        if (Floor.near(cell).none { joins(it) }) drawCircle(color.copy(alpha = a), wide / 2, m)
    }
    if (layer == FloorLayer.TRAYS) with(painter) { place.trays.filter { (cell, _) -> (Floor.col(cell) + Floor.row(cell)) % 2 == 0 && cell in load }.forEach { (cell, n) -> val m = mid(cell); text("${load[cell] ?: 0}/${n * Floor.CAPACITY}", m.x, m.y - 8, 12f, c.onSurface, 60f, isCentred = true) } }
    // Cables lie beside each other in a tray.
    var lane = 0
    fun way(cells: List<Int>, from: Int): List<Offset> { val shift = (lane++ % 5 - 2) * 2.6f; return (if (cells.size < 2) listOf(from, cells.firstOrNull() ?: from) else cells).map { mid(it) + Offset(shift, shift) } }
    val dim = if (layer == FloorLayer.TRAYS) 0.35f else 1f
    w.nodes(p.id).forEach { n -> n.runs.forEach { r ->
        val color = runColor(r.kind, c).copy(alpha = dim * if (picked != null && picked != n.id) 0.3f else 1f)
        val isBad = Floor.loss(hall, r) > 0
        drawPath(bent(way(r.cells, n.cell), 5f), if (isBad) c.error.copy(alpha = color.alpha) else color, style = Stroke(if (r.kind == RunKind.FIBRE) 3f else 2.2f, pathEffect = if (r.isReady) null else PathEffect.dashPathEffect(floatArrayOf(5f, 5f))))
    } }
    w.wires.filter { x -> x.link == Link.FIBRE && !Streets.isCity(w, x) && w.nodes(p.id).any { it.id == w.block(x.a.block)?.place } }.forEach { x -> drawPath(bent(way(x.path, x.path.firstOrNull() ?: 0), 6f), GOLD.copy(alpha = dim), style = Stroke(5f)) }
    hall.outlets.forEachIndexed { i, o ->
        val m = mid(o.cell)
        val run = w.nodes(p.id).firstNotNullOfOrNull { n -> n.runs.firstOrNull { it.outlet == i } }
        val s = unit * 0.62f
        val at = Offset(m.x - s / 2, m.y - s / 2)
        val color = if (i in open) c.error else if (run?.isReady == false) c.tertiary else c.secondary
        if (i == outlet) drawRoundRect(c.tertiary.copy(alpha = 0.3f), at - Offset(7f, 7f), Size(s + 14, s + 14), CornerRadius(8f))
        drawRoundRect(if (i in open) c.surfaceContainerLowest else color, at, Size(s, s), CornerRadius(4f))
        drawRoundRect(color, at, Size(s, s), CornerRadius(4f), style = Stroke(2.2f))
        with(painter) { text(o.seats.toString(), m.x, m.y - 8, 12f, if (i in open) color else c.surface, 30f, isBold = true, isCentred = true) }
    }
    with(painter) { hall.rooms.forEach { r ->
        val x = (r.col + 0.18f) * unit
        text(AppText.get(roomName(r.kind)), x, r.row * unit + 3, 12f, c.onSurface, r.width * unit - 8, isBold = true)
        if (r.kind.isNoisy) text(AppText.get(R.string.provider_noisy), x, r.row * unit + 19, 12f, c.error, r.width * unit - 8)
    } }
    if (isPlacing) for (r in 0..Floor.ROWS) for (k in 0..Floor.COLUMNS) drawCircle(c.tertiary, 1.8f, Offset(k * unit, r * unit))
}

/** What is in the hand, with the length and the price of what would be built. */
private fun DrawScope.haul(painter: Painter, w: World, p: Place, hall: Hall, unit: Float, g: Haul, hand: Hand<Haul>, c: ColorScheme, socket: (Float, Float) -> Int?, node: (Float, Float) -> Place?) {
    fun mid(cell: Int) = Offset((Floor.col(cell) + 0.5f) * unit, (Floor.row(cell) + 0.5f) * unit)
    val finger = Offset(hand.x * unit, hand.y * unit)
    fun label(s: String, color: Color) {
        val x = finger.x.coerceIn(70f, unit * Floor.COLUMNS - 70)
        drawRoundRect(c.surfaceContainerHighest, Offset(x - 72, finger.y - 62), Size(144f, 24f), CornerRadius(8f))
        with(painter) { text(s, x, finger.y - 59, 13f, color, 140f, isBold = true, isCentred = true) }
    }
    when (g) {
        is Haul.Node -> Unit
        is Haul.Tray -> {
            val fresh = g.cells.filter { w.place(p.id)?.trays?.get(it) == null }
            g.cells.map(::mid).let { l -> if (l.size > 1) drawPath(bent(l, 4f), c.tertiary, style = Stroke(unit * 0.5f)) else drawCircle(c.tertiary, unit * 0.25f, l[0]) }
            label(metres(fresh.size * Floor.METRES) + ", " + credits(fresh.size * Floor.TRAY), c.onSurface)
        }
        is Haul.FromNode, is Haul.FromOutlet -> {
            val from = if (g is Haul.FromNode) w.place(g.node)!!.cell else hall.outlets[(g as Haul.FromOutlet).outlet].cell
            val n = if (g is Haul.FromNode) g.node else node(hand.x, hand.y)?.id
            val o = if (g is Haul.FromNode) socket(hand.x, hand.y) else (g as Haul.FromOutlet).outlet
            val offer = if (n != null && o != null) Floor.offer(w, n, o, RunKind.COPPER) else null
            val other = if (g is Haul.FromNode && o == null) node(hand.x, hand.y)?.takeIf { it.id != g.node } else null
            val trunk = other?.let { Floor.way(w, p.id, from, it.cell, 1) }
            val cells = offer?.cells?.takeIf { it.isNotEmpty() } ?: trunk
            val isBad = offer?.problem != null || other != null && trunk == null
            if (cells != null) drawPath(bent(cells.map(::mid), 5f), if (isBad) c.error else if (trunk != null) GOLD else c.tertiary, style = Stroke(4f))
            else drawLine(if (isBad) c.error else c.tertiary, mid(from), finger, 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            drawCircle(c.tertiary, 7f, finger)
            when {
                offer != null && offer.cells.isEmpty() -> label(AppText.get(R.string.provider_no_tray_short), c.error)
                offer != null -> label(metres(offer.metres) + ", " + credits(offer.price), if (isBad) c.error else c.onSurface)
                trunk != null -> label(metres(Floor.metres(trunk)) + ", " + credits(Provider.FIBRE_RUN + 2.0 * trunk.size), c.onSurface)
                else -> Floor.near(from).size.let { label(metres(((abs(hand.x - Floor.col(from) - 0.5f) + abs(hand.y - Floor.row(from) - 0.5f)) * Floor.METRES).roundToInt()), c.onSurface) }
            }
        }
    }
}

// -------------------------------------------------------------------- panels of a building

/** A node of a big object. */
@Composable
internal fun NodePanel(live: Live, id: Int, act: PanelActions) {
    val w = live.world
    val p = w.place(id) ?: return
    val hall = p.hall ?: return
    Head(nodeName(w, p), stringResource(R.string.provider_rack_used, w.used(id), p.units), act.close)
    val seats = p.runs.sumOf { hall.outlets[it.outlet].seats }
    Pair2(stringResource(R.string.provider_node_seats), seats.toString())
    Button(onClick = { act.open(View.Point(id)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_open_rack")) { Text(stringResource(R.string.provider_open_rack)) }
    val joined = w.wires.filter { x -> x.link == Link.FIBRE && !Streets.isCity(w, x) }.mapNotNull { x -> listOf(x.a, x.b).map { w.block(it.block)?.place }.takeIf { id in it }?.firstOrNull { it != id } }
    w.nodes(id).filter { it.id != id }.forEach { o ->
        val way = Floor.way(w, Floor.root(w, id)!!.id, p.cell, o.cell, 1)
        val isJoined = o.id in joined
        OutlinedButton(onClick = { act.edit { Provider.trunk(it, id, o.id) } }, enabled = way != null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_trunk_${o.id}")) {
            Text(stringResource(if (isJoined) R.string.provider_trunk_more else R.string.provider_trunk_to, sign(o)) + ": " + if (way == null) stringResource(R.string.provider_no_tray_short) else metres(Floor.metres(way)) + ", " + credits(Provider.FIBRE_RUN + 2.0 * way.size))
        }
    }
    Body(stringResource(R.string.provider_node_how))
    if (p.parent != null) OutlinedButton(onClick = { act.close(); act.edit { Provider.closePlace(it, id) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_delete")) { Text(stringResource(R.string.provider_closet_remove)) }
}

/** Sockets of one wall: the cable they have, or what can be pulled to them from a node. */
@Composable
internal fun RunPanel(live: Live, p: Panel.OfRun, act: PanelActions) {
    val w = live.world
    val root = w.place(p.place) ?: return
    val hall = root.hall ?: return
    val o = hall.outlets.getOrNull(p.outlet) ?: return
    val nodes = w.nodes(root.id)
    Head(stringResource(Floor.room(hall, o.cell)?.let { roomName(it.kind) } ?: R.string.provider_room_office), stringResource(R.string.provider_seats, o.seats), act.close)
    val served = nodes.firstNotNullOfOrNull { n -> n.runs.firstOrNull { it.outlet == p.outlet }?.let { n to it } }
    if (served != null) {
        val (n, r) = served
        Body(stringResource(runTitle(r.kind)) + ", " + metres(Floor.metres(r.cells)) + " → " + sign(n))
        val job = w.company.jobs.firstOrNull { it.kind == JobKind.RUN && it.place == n.id && it.target == p.outlet }
        if (!r.isReady) Body(job?.let { Staff.left(w, it) }?.let { stringResource(R.string.provider_ready_in, it) } ?: stringResource(R.string.provider_job_waits), MaterialTheme.colorScheme.tertiary)
        Floor.loss(hall, r).let { if (it > 0) Body(stringResource(R.string.provider_run_spoiled, (it * 100).roundToInt()), MaterialTheme.colorScheme.error) }
        OutlinedButton(onClick = { act.close(); act.edit { Provider.cutRun(it, n.id, p.outlet) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_cut")) { Text(stringResource(R.string.provider_run_remove)) }
        return
    }
    val best = p.node ?: nodes.minByOrNull { n -> Floor.offer(w, n.id, p.outlet, RunKind.FIBRE).let { if (it.cells.isEmpty()) 999 else it.metres } }!!.id
    if (nodes.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.provider_run_from), style = MaterialTheme.typography.bodyMedium)
        nodes.forEach { n -> FilterChip(selected = n.id == best, onClick = { act.panel(p.copy(node = n.id)) }, label = { Text(sign(n)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_run_from_${n.id}")) }
    }
    RunKind.entries.forEach { k ->
        val f = Floor.offer(w, best, p.outlet, k)
        val about = f.problem?.let { stringResource(problemText(it)) + if (f.metres > 0) " (" + metres(f.metres) + ")" else "" } ?: (metres(f.metres) + ". " + if (k == RunKind.COPPER && f.noisy > 0) stringResource(R.string.provider_run_will_spoil, (Floor.loss(hall, Run(p.outlet, k, f.cells)) * 100).roundToInt()) else stringResource(runAbout(k)))
        Item(stringResource(runTitle(k)), about, if (f.cells.isEmpty()) "" else credits(f.price), "provider_run_${k.name}", isBad = f.problem != null) { if (f.problem == null) act.close(); act.edit { Provider.run(it, best, p.outlet, k) } }
    }
}

/** A cabinet waits for its cell. */
@Composable
internal fun ClosetPanel(act: PanelActions) {
    Head(stringResource(R.string.provider_place_closet), credits(PlaceKind.CLOSET.price), act.close)
    Body(stringResource(R.string.provider_closet_how))
}

package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Cords
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Gear
import com.warfarellen.netops.arena.engine.provider.GearKind
import com.warfarellen.netops.arena.engine.provider.Heat
import com.warfarellen.netops.arena.engine.provider.Lines
import com.warfarellen.netops.arena.engine.provider.Module
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.Power
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.abs
import kotlin.math.roundToInt

/** One thing at a time is shown over the same rack. */
internal enum class Layer(val title: Int) { CABLES(R.string.provider_layer_cables), POWER(R.string.provider_layer_power), HEAT(R.string.provider_layer_heat) }

internal sealed interface Grip {
    data class Cord(val from: End) : Grip
    data class Plug(val device: Int, val supply: Int) : Grip
    data class Unit(val device: Device?, val gear: Gear?, val dy: Float) : Grip
}

/** A socket of a patch panel, a cross panel or a board: [line] is the number of the line of subscribers. */
internal class Jack(val end: End, val x: Float, val y: Float, val width: Float, val height: Float, val line: Int? = null) { val cx get() = x + width / 2; val cy get() = y + height / 2 }

/** The rack from the front, in dp. Units are counted from the bottom. */
internal class Front(val w: World, val p: Place, width: Float) {
    val left = 30f
    val right = width - 64
    val inner = left + 6
    val innerEnd = right - 6
    /** The side where long cords run, and the strips with sockets for power. */
    val side = right + 12
    val feeds = listOf(width - 32, width - 14)
    val shelves = Rack.panels(w, p.id)
    val devices = w.devices.filter { it.place == p.id }
    val gear = p.gear.filter { it.kind.units > 0 }
    private val busy: Set<Int> = (shelves.map { it.unit } + devices.flatMap { it.unit until it.unit + it.size.units } + gear.flatMap { it.unit until it.unit + it.kind.units }).toSet()
    /** Free units of a tall rack are drawn lower, or nothing else would be seen. */
    private val heights = (1..p.units).associateWith { u -> if (u in busy) UNIT else if (p.units <= 12) 48f else 26f }
    private val tops: Map<Int, Float> = HashMap<Int, Float>().also { m -> var y = 10f; for (u in p.units downTo 1) { m[u] = y; y += heights.getValue(u) } }
    val height: Float = 20f + heights.values.sum()
    fun top(unit: Int): Float = tops[unit.coerceIn(1, p.units)]!!
    fun tall(unit: Int): Float = heights.getValue(unit.coerceIn(1, p.units))
    fun top(d: Device) = top(d.unit + d.size.units - 1)
    fun tall(d: Device) = (d.unit until d.unit + d.size.units).sumOf { tall(it).toDouble() }.toFloat()
    fun top(g: Gear) = top(g.unit + g.kind.units - 1)
    fun tall(g: Gear) = (g.unit until g.unit + g.kind.units).sumOf { tall(it).toDouble() }.toFloat()
    fun unit(y: Float): Int? = (1..p.units).firstOrNull { y >= top(it) && y < top(it) + tall(it) }
    /** Runs of free units, from the top. */
    val free: List<IntRange> = buildList { var u = 1; while (u <= p.units) { if (u in busy) { u++; continue }; val a = u; while (u <= p.units && u !in busy) u++; add(a until u) } }.reversed()

    private val end = innerEnd - 42
    private val step = (end - inner - 8) / 15

    /** Ports of a board, two rows like on a real front. */
    private fun ports(b: Block, y: Float): List<Jack> {
        val own = (b.type.access + 1) / 2
        val columns = own + if (b.type.fast > 0) 1 + (b.type.fast + 1) / 2 else 0
        val s = if (columns <= 15) step else (end - inner - 8) / columns
        fun jack(name: String, column: Float, row: Int) = Jack(End(b.id, name), inner + 8 + column * s, y + 22 + row * 15, s - 2, 13f)
        return (0 until b.type.access).map { jack("a${it + 1}", (it / 2).toFloat(), it % 2) } + (0 until b.type.fast).map { jack("u${it + 1}", own + 1f + it / 2, it % 2) }
    }
    val boards: Map<Int, List<Jack>> = devices.flatMap { d -> w.boards(d.id).mapIndexed { i, b -> b.id to ports(b, top(d.unit + d.size.units - 1 - i)) } }.toMap()

    /** Lines on patch panels, in the order of the panels. */
    val lines: List<Jack> = run {
        val patch = shelves.filter { it.kind == Rack.Panel.PATCH }
        Rack.lines(w, p.id).flatMap { (id, n) -> (0 until n).map { id to it } }.mapIndexedNotNull { i, (id, n) ->
            patch.getOrNull(i / Rack.SOCKETS)?.let { s -> val k = i % Rack.SOCKETS; Jack(End(id, "line"), inner + 8 + k / 2 * step, top(s.unit) + 22 + k % 2 * 15, step - 2, 13f, n) }
        }
    }
    val outside: List<Jack> = outside(w, p).let { l -> val each = minOf(104f, (innerEnd - inner - 12) / l.size.coerceAtLeast(1)); l.mapIndexed { i, b -> Jack(End(b.id, "line"), inner + 6 + i * each, top(p.units) + 24, each - 4, 27f) } }
    val jacks: List<Jack> = boards.values.flatten() + lines + outside

    fun jack(x: Float, y: Float): Jack? = jacks.minByOrNull { distance(it, x, y) }?.takeIf { distance(it, x, y) < 9f }
    private fun distance(j: Jack, x: Float, y: Float) = maxOf(abs(x - j.cx) - j.width / 2, abs(y - j.cy) - j.height / 2, 0f)
    fun device(y: Float): Device? = unit(y)?.let { u -> devices.firstOrNull { u in it.unit until it.unit + it.size.units } }
    fun gear(y: Float): Gear? = unit(y)?.let { u -> gear.firstOrNull { u in it.unit until it.unit + it.kind.units } }

    fun wire(j: Jack): Wire? = when {
        j.line != null -> w.block(j.end.block)?.let { portOf(w, it, j.line) }?.first
        j.end.socket[0] == 'a' -> w.wireIn(j.end.block, j.end.socket.drop(1).toInt())
        else -> w.wireAt(j.end.block, j.end.socket)
    }

    /** Both ends of every cord of a cable. */
    fun cords(x: Wire): List<Pair<Jack, Jack>> {
        val people = listOf(x.a, x.b).firstOrNull { it.socket == "line" }?.let { w.block(it.block) }?.takeIf { it.isNative && !isShared(w, x, it) }
        fun port(e: End, n: Int? = null) = boards[e.block]?.firstOrNull { it.end.socket == if (n != null) "a$n" else e.socket }
        if (people != null) {
            val board = if (x.a.block == people.id) x.b else x.a
            return x.ports.mapNotNull { n -> val l = lineOf(w, people, x, n); val a = lines.firstOrNull { it.end.block == people.id && it.line == l }; val b = port(board, n); if (a != null && b != null) a to b else null }
        }
        fun end(e: End) = outside.firstOrNull { it.end.block == e.block } ?: port(e, x.ports.firstOrNull()?.takeIf { e.socket[0] == 'a' })
        return listOfNotNull(end(x.a)?.let { a -> end(x.b)?.let { b -> if (a.y <= b.y) a to b else b to a } })
    }

    fun plug(d: Device, i: Int): Offset = Offset(innerEnd - 14 - i * 22, top(d) + 34)
    fun plug(x: Float, y: Float): Grip.Plug? = devices.firstNotNullOfOrNull { d -> d.feeds.indices.firstOrNull { i -> plug(d, i).let { abs(it.x - x) < 13 && abs(it.y - y) < 22 } }?.let { Grip.Plug(d.id, it) } }

    companion object { const val UNIT = 60f }
}

private val FIBRE_COLOR = Color(0xFFE0AC00)
private val INPUTS = listOf(Color(0xFF2F8FD8), Color(0xFFD9791E))

/** The rack of a point: panels, devices, cords between them, power and heat. */
@Composable
internal fun RackPage(live: Live, p: Place, chosen: Chosen, panel: Panel?, step: Step?, act: PanelActions, modifier: Modifier = Modifier) = Column(modifier) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    var layer by rememberSaveable(p.id) { mutableStateOf(if (live.practice?.number == 17) Layer.HEAT else if (live.practice?.number == 18) Layer.POWER else Layer.CABLES) }
    val from = (panel as? Panel.Connect)?.end
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Layer.entries.forEach { l -> FilterChip(selected = layer == l, onClick = { act.close(); layer = l }, label = { Text(stringResource(l.title), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_layer_${l.name}")) }
    }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val width = minOf(maxWidth.value, 460f)
        val front = remember(w.blocks, w.wires, w.devices, w.places, w.groups, width) { Front(w, p, width) }
        val now by rememberUpdatedState(front)
        val hand = remember(p.id) { Hand<Grip>() }
        val scroll = rememberScrollState()
        val density = LocalDensity.current.density
        val led = (hand.held as? Grip.Cord)?.from ?: from
        val fits = remember(front, led) { if (led == null) emptySet() else front.jacks.filter { front.wire(it) == null && it.end.block != led.block && Provider.fits(w, led, it.end) == null }.map { it.end to it.line }.toSet() }
        val heat = remember(w.devices, w.blocks, w.places, w.wires) { Heat.of(w, p.id) }
        val mess = remember(front) { Cords.mess(w, p.id) }
        LaunchedEffect(chosen.port, step?.to) { (chosen.port ?: step?.to)?.let { e -> front.boards[e.block]?.firstOrNull { it.end == e } }?.let { j -> val y = (j.y - 160) * density; if (j.y * density !in scroll.value.toFloat()..(scroll.value + scroll.viewportSize * 0.8f)) scroll.animateScrollTo(y.toInt().coerceAtLeast(0)) } }

        val grips = Grips<Grip>(
            pull = { x, y -> when (layer) { Layer.CABLES -> now.jack(x, y)?.takeIf { now.wire(it) == null }?.let { Grip.Cord(it.end) }; Layer.POWER -> now.plug(x, y); Layer.HEAT -> null } },
            lift = { x, y -> if (x < now.left) null else now.device(y)?.let { Grip.Unit(it, null, y - now.top(it)) } ?: now.gear(y)?.let { Grip.Unit(null, it, y - now.top(it)) } },
            onDrop = { g, x, y ->
                when (g) {
                    is Grip.Cord -> near(now, g.from, x, y)?.let { act.join(g.from, it.end) } ?: act.panel(Panel.Connect(g.from))
                    is Grip.Plug -> if (x > now.right) { val input = if (abs(x - now.feeds[0]) <= abs(x - now.feeds[1])) 0 else 1; act.edit { Provider.feed(it, g.device, g.supply, input) } }
                    is Grip.Unit -> now.unit((y - g.dy + 20).coerceIn(11f, now.height - 11))?.let { top ->
                        val high = g.device?.size?.units ?: g.gear!!.kind.units
                        act.edit { if (g.device != null) Provider.moveDevice(it, g.device.id, top - high + 1) else Provider.moveGear(it, p.id, g.gear!!.id, top - high + 1) }
                    }
                }
            },
            onTap = { x, y ->
                val f = now
                val jack = if (layer == Layer.CABLES) f.jack(x, y) else null
                val wire = jack?.let { f.wire(it) }
                val d = f.device(y)
                val plug = if (layer == Layer.POWER) f.plug(x, y) else null
                when {
                    from != null && jack != null && wire == null && from != jack.end && Provider.fits(w, from, jack.end) == null -> act.join(from, jack.end)
                    plug != null -> if (p.inputs < 2) act.panel(Panel.OfDevice(plug.device)) else act.edit { n -> Provider.feed(n, plug.device, plug.supply, 1 - n.device(plug.device)!!.feeds[plug.supply]) }
                    d != null && layer == Layer.CABLES && x > f.innerEnd - 44 && jack == null -> act.open(View.Inside(d.id))
                    jack != null && wire == null && jack.end.socket.let { s -> s[0] != 'a' || s.drop(1).toInt() !in w.block(jack.end.block)!!.dead } -> act.panel(Panel.Connect(jack.end))
                    jack != null && jack.line != null && wire != null -> f.cords(wire).firstOrNull { it.first === jack }?.let { act.panel(Panel.OfPort(it.second.end)) }
                    jack != null && jack in f.outside -> act.panel(Panel.OfBlock(jack.end.block))
                    jack != null -> act.panel(Panel.OfPort(jack.end))
                    d != null -> act.panel(Panel.OfDevice(d.id))
                    f.gear(y) != null -> act.panel(Panel.OfGear(p.id, f.gear(y)!!.id))
                    act.only == null || live.practice?.lesson?.blocks?.isEmpty() == true -> f.unit(y)?.takeIf { u -> f.free.any { u in it } }?.let { act.panel(Panel.AddDevice(it)) } ?: act.close()
                    else -> act.close()
                }
            }
        )
        Column(Modifier.fillMaxSize().verticalScroll(scroll).testTag("provider_rack"), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(width.dp, front.height.dp).grips(hand, 1f, scroll, grips)) {
                Canvas(Modifier.fillMaxSize()) { withTransform({ scale(density, density, Offset.Zero) }) { frame(front, c) } }
                (1..p.units).forEach { u -> if (front.tall(u) > 30 || u % 3 == 0) Text(u.toString(), Modifier.offset(4.dp, (front.top(u) + front.tall(u) / 2 - 9).dp).size(20.dp, 18.dp), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant) }
                front.shelves.forEach { s -> Shelf(front, s, chosen, led, fits, c) }
                front.devices.forEach { d -> Unit(live, front, d, layer, heat[d.id] ?: 22.0, hand, chosen, led, fits, step, act) }
                front.gear.forEach { g -> GearUnit(live, front, g, hand, act) }
                if (act.only == null || live.practice?.lesson?.blocks?.isEmpty() == true) front.free.forEach { r ->
                    val isHinted = step?.isCase == true
                    val high = r.sumOf { front.tall(it).toDouble() }.toFloat()
                    Box(Modifier.offset((front.inner).dp, (front.top(r.last) + 3).dp).size((front.innerEnd - front.inner).dp, (high - 6).dp).dashed(if (isHinted) c.tertiary else c.outline).semantics(mergeDescendants = true) { role = Role.Button; onClick { act.panel(Panel.AddDevice(r.last)); true } }.testTag("provider_add_device"), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.provider_rack_put), style = MaterialTheme.typography.labelLarge, color = if (isHinted) c.tertiary else c.primary)
                    }
                }
                Canvas(Modifier.fillMaxSize().testTag("provider_cords")) { withTransform({ scale(density, density, Offset.Zero) }) {
                    when (layer) { Layer.CABLES -> cords(live, front, c, mess > 0, chosen.port?.let { e -> front.boards[e.block]?.firstOrNull { it.end == e }?.let { front.wire(it) to it } }); Layer.POWER -> power(front, c); Layer.HEAT -> Unit }
                    hand.held?.let { held(it, front, hand, c) }
                } }
            }
            Tools(live, p, layer, mess, heat, act)
        }
    }
}

private fun near(f: Front, from: End, x: Float, y: Float): Jack? = f.jacks.filter { it.end.block != from.block && f.wire(it) == null && Provider.fits(f.w, from, it.end) == null }.minByOrNull { abs(it.cx - x) + abs(it.cy - y) }?.takeIf { abs(it.cx - x) < 26 && abs(it.cy - y) < 30 }

private fun DrawScope.frame(f: Front, c: ColorScheme) {
    drawRoundRect(c.surfaceContainerHigh, Offset(f.left, 4f), Size(f.right - f.left, f.height - 8), CornerRadius(8f))
    drawRoundRect(c.outline, Offset(f.left, 4f), Size(f.right - f.left, f.height - 8), CornerRadius(8f), style = Stroke(3f))
    if (f.p.gear.any { it.kind == GearKind.COMB }) { var y = 30f; while (y < f.height - 20) { drawRoundRect(c.outline, Offset(f.side - 6, y), Size(14f, 9f), CornerRadius(4f), style = Stroke(2f)); y += 44f } }
}

private fun DrawScope.jack(j: Jack, fill: Color, edge: Color?, thick: Float = 2.5f) {
    drawRoundRect(fill, Offset(j.x, j.y), Size(j.width, j.height), CornerRadius(2.5f))
    if (edge != null) drawRoundRect(edge, Offset(j.x - 1, j.y - 1), Size(j.width + 2, j.height + 2), CornerRadius(3f), style = Stroke(thick))
}

@Composable
private fun Shelf(f: Front, s: Rack.Shelf, chosen: Chosen, led: End?, fits: Set<Pair<End, Int?>>, c: ColorScheme) {
    val w = f.w
    val isCross = s.kind == Rack.Panel.CROSS
    val own = if (isCross) f.outside else f.lines.filter { abs(it.y - f.top(s.unit)) < Front.UNIT }
    val density = LocalDensity.current.density
    Plate(f, f.top(s.unit), Front.UNIT, stringResource(if (isCross) R.string.provider_rack_cross else R.string.provider_rack_panel) + if (!isCross && f.shelves.count { it.kind == s.kind } > 1) " ${s.number + 1}" else "", if (own.isEmpty()) "" else stringResource(R.string.provider_ports_used, own.count { f.wire(it) != null }, own.size), "provider_shelf_${s.kind.name}_${s.number}", false, c)
    if (isCross) {
        if (own.isEmpty()) Text(stringResource(R.string.provider_cross_empty), Modifier.offset((f.inner + 8).dp, (f.top(s.unit) + 28).dp).size((f.innerEnd - f.inner - 16).dp, 20.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        own.forEach { j ->
            val b = w.block(j.end.block) ?: return@forEach
            val isFit = j.end to null in fits
            val isOn = f.wire(j) != null
            Surface(Modifier.offset(j.x.dp, j.y.dp).size(j.width.dp, j.height.dp).testTag("provider_end_${b.id}").semantics { role = Role.Button }, shape = RoundedCornerShape(5.dp), color = if (isOn) FIBRE_COLOR.copy(alpha = 0.28f).compositeOver(c.surfaceContainerLowest) else c.surfaceContainerLowest, border = BorderStroke(if (isFit || led == j.end) 2.5.dp else 1.5.dp, if (isFit || led == j.end) c.tertiary else if (isOn) FIBRE_COLOR else c.tertiary)) {
                Box(Modifier.padding(horizontal = 3.dp), contentAlignment = Alignment.Center) { Text(blockName(w, b), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    } else Canvas(Modifier.size(f.right.dp, f.height.dp)) { withTransform({ scale(density, density, Offset.Zero) }) {
        own.forEach { j -> jack(j, if (f.wire(j) != null) c.primary.copy(alpha = 0.65f) else c.tertiaryContainer, if (j.end to j.line in fits) c.tertiary else if (led == j.end) c.tertiary.copy(alpha = 0.7f) else if (f.wire(j) == null) c.tertiary else null, if (j.end to j.line in fits) 2.5f else 1f) }
    } }
}

/** A plate of the front with a name on the left and a figure on the right. */
@Composable
private fun Plate(f: Front, y: Float, height: Float, title: String, right: String, tag: String, isBad: Boolean, c: ColorScheme, modifier: Modifier = Modifier, color: Color = c.surfaceContainerLowest, onOpen: (() -> Unit)? = null) =
    Surface(modifier.offset(f.inner.dp, (y + 2).dp).size((f.innerEnd - f.inner).dp, (height - 4).dp).testTag(tag).semantics(mergeDescendants = true) { if (onOpen != null) { role = Role.Button; onClick { onOpen(); true } } }, shape = RoundedCornerShape(5.dp), color = color, border = BorderStroke(if (isBad) 2.dp else 1.5.dp, if (isBad) c.error else c.outline)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(right, style = MaterialTheme.typography.labelMedium, color = if (isBad) c.error else c.secondary, maxLines = 1)
        }
    }

@Composable
private fun Unit(live: Live, f: Front, d: Device, layer: Layer, degrees: Double, hand: Hand<Grip>, chosen: Chosen, led: End?, fits: Set<Pair<End, Int?>>, step: Step?, act: PanelActions) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    val moving = (hand.held as? Grip.Unit)?.takeIf { it.device?.id == d.id }
    val y = if (moving != null) hand.y - moving.dy else f.top(d)
    val boards = w.boards(d.id)
    val isBad = d.isOff || w.inside(d.id).any { it.id in live.faults } || layer == Layer.HEAT && degrees > Heat.LIMIT
    val right = when {
        d.isOff -> stringResource(R.string.provider_off)
        layer == Layer.POWER -> stringResource(R.string.provider_watts, Power.watts(w, d).roundToInt())
        layer == Layer.HEAT -> stringResource(R.string.provider_degrees, degrees.roundToInt()) + if (degrees > Heat.LIMIT) ", " + stringResource(R.string.provider_slow_to, (Heat.pace(degrees) * 100).roundToInt()) else ""
        else -> stringResource(R.string.provider_ports_used, boards.sumOf { taken(w, it) }, boards.sumOf { it.type.access })
    }
    val warm = ((degrees - 28) / (Heat.LIMIT + 8 - 28)).coerceIn(0.0, 1.0).toFloat()
    Plate(f, y, f.tall(d), deviceName(w, d), right, "provider_device_${d.id}", isBad, c, color = if (layer == Layer.HEAT) Color(0xFFE5533D).copy(alpha = 0.12f + 0.5f * warm).compositeOver(c.surfaceContainerLowest) else c.surfaceContainerLowest) { act.panel(Panel.OfDevice(d.id)) }
    if (moving == null) Canvas(Modifier.size(f.right.dp, f.height.dp)) { withTransform({ scale(density, density, Offset.Zero) }) {
        boards.forEach { b -> f.boards[b.id].orEmpty().forEach { j ->
            val x = f.wire(j)
            val n = j.end.socket.drop(1).toInt()
            val isAccess = j.end.socket[0] == 'a'
            val fill = when {
                isAccess && n in b.dead -> c.error
                x == null -> c.surfaceContainerHighest
                d.isOff || (live.report.wires[x.id]?.sum() ?: 0.0) <= 0.05 -> c.outline
                else -> loadColor(live.report.useOf(x.id), c)
            }
            val edge = when { j.end == chosen.port -> c.onSurface; j.end == step?.to -> c.tertiary; j.end to null in fits -> c.tertiary; j.end == led -> c.tertiary; else -> null }
            jack(j, fill, edge)
        } }
        if (boards.size < d.size.units) for (i in boards.size until d.size.units) drawRoundRect(c.outlineVariant, Offset(f.inner + 8, f.top(d.unit + d.size.units - 1 - i) + 22), Size(f.innerEnd - f.inner - 60, 28f), CornerRadius(3f), style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))))
    } }
    if (layer == Layer.CABLES && moving == null) Box(Modifier.offset((f.innerEnd - 44).dp, (f.top(d) + 14).dp).size(42.dp, (f.tall(d) - 18).dp).testTag("provider_dive_${d.id}").semantics { role = Role.Button; onClick { act.open(View.Inside(d.id)); true } }, contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(8.dp), color = c.primaryContainer) { Icon(Icons.Rounded.ZoomIn, stringResource(R.string.provider_inside_sign), Modifier.padding(7.dp).size(22.dp), tint = c.onPrimaryContainer) }
    }
}

@Composable
private fun GearUnit(live: Live, f: Front, g: Gear, hand: Hand<Grip>, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val w = live.world
    val density = LocalDensity.current.density
    val moving = (hand.held as? Grip.Unit)?.takeIf { it.gear?.id == g.id }
    val y = if (moving != null) hand.y - moving.dy else f.top(g)
    val right = when (g.kind) {
        GearKind.ORGANIZER -> Cords.of(w, f.p.id).filter { it.isNeat }.sumOf { it.count }.let { n -> stringResource(R.string.provider_ports_used, minOf(n, Cords.CAPACITY), Cords.CAPACITY) }
        GearKind.UPS -> Power.holds(w, f.p.id).let { s -> if (s >= 90) stringResource(R.string.provider_minutes, s / 60) else stringResource(R.string.provider_seconds, s) }
        else -> stringResource(R.string.provider_watts, Heat.FAN.roundToInt())
    }
    Plate(f, y, f.tall(g), stringResource(gearTitle(g.kind)), right, "provider_gear_${g.id}", false, c, color = c.surfaceContainer) { act.panel(Panel.OfGear(f.p.id, g.id)) }
    Canvas(Modifier.size(f.right.dp, f.height.dp)) { withTransform({ scale(density, density, Offset.Zero) }) {
        val at = y + f.tall(g) - 34
        when (g.kind) {
            GearKind.ORGANIZER -> for (i in 0 until 6) { val x = f.inner + 16 + i * (f.innerEnd - f.inner - 40) / 5.6f; drawPath(Path().apply { moveTo(x, at); lineTo(x, at + 18); quadraticTo(x, at + 24, x + 6, at + 24); lineTo(x + 18, at + 24); quadraticTo(x + 24, at + 24, x + 24, at + 18); lineTo(x + 24, at) }, c.outline, style = Stroke(3.5f)) }
            GearKind.UPS -> { drawRoundRect(c.surfaceContainerHighest, Offset(f.inner + 10, at), Size(f.innerEnd - f.inner - 20, 14f), CornerRadius(7f)); drawRoundRect(c.secondary, Offset(f.inner + 10, at), Size((f.innerEnd - f.inner - 20), 14f), CornerRadius(7f)) }
            GearKind.FAN -> for (i in 0 until 4) { val o = Offset(f.inner + 34 + i * (f.innerEnd - f.inner - 68) / 3, at + 11); drawCircle(c.outline, 13f, o, style = Stroke(2f)); for (k in 0 until 3) { val a = Math.toRadians(k * 120.0 + i * 25); drawLine(c.outline, o, Offset(o.x + 10 * Math.cos(a).toFloat(), o.y + 10 * Math.sin(a).toFloat()), 4f, StrokeCap.Round) } }
            GearKind.COMB -> Unit
        }
    } }
}

/** Cords lie straight when a shelf with rings is near, and hang over everything when it is not. */
private fun DrawScope.cords(live: Live, f: Front, c: ColorScheme, isTangle: Boolean, chosen: Pair<Wire?, Jack>?) {
    val all = Cords.of(f.w, f.p.id)
    var lane = 0
    all.sortedBy { it.isNeat }.forEach { cord ->
        val x = cord.wire
        val pairs = f.cords(x)
        if (pairs.isEmpty()) return@forEach
        val isMarked = chosen?.first?.id == x.id
        val isFibre = x.module == Module.SINGLEMODE || x.module == Module.MULTIMODE || listOf(x.a, x.b).any { f.w.block(it.block)?.type.let { t -> t == BlockType.UPLINK || t == BlockType.TRUNK } }
        val isOut = x.brokenUntil > live.world.time
        val dim = if (chosen != null && !isMarked) 0.25f else 1f
        val color = (if (isOut) c.error else if (isFibre) FIBRE_COLOR else c.primary).copy(alpha = dim * if (isFibre) 1f else 0.8f)
        when {
            isFibre || pairs.size == 1 -> pairs.forEach { (a, b) ->
                val s = f.side + (lane++ % 4) * 4f
                val y0 = a.y + a.height + 4
                val y1 = b.y + b.height + 4
                drawPath(bent(listOf(Offset(a.cx, a.cy), Offset(a.cx, y0), Offset(s, y0), Offset(s, y1), Offset(b.cx, y1), Offset(b.cx, b.cy)), 6f), color, style = Stroke(if (isMarked) 4f else 2.8f, pathEffect = if (isOut) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null))
            }
            cord.isNeat || !isTangle -> pairs.forEach { (a, b) ->
                val isIt = isMarked && chosen?.second === b
                val k = color.copy(alpha = if (isMarked && !isIt) 0.25f else color.alpha)
                // A few free cords sag a little, those in rings are straight.
                val (from, to) = if (a.y <= b.y) a to b else b to a
                val sag = if (cord.isNeat) 0f else 9f
                val p = Path().apply { moveTo(from.cx, from.y + from.height); if (sag == 0f) { val m = (from.y + to.y) / 2; lineTo(from.cx, m); lineTo(to.cx, m + 4); lineTo(to.cx, to.y) } else cubicTo(from.cx + sag, from.y + 40, to.cx + sag, to.y - 30, to.cx, to.y) }
                drawPath(p, k, style = Stroke(if (isIt) 3.5f else 1.7f))
            }
            else -> pairs.forEachIndexed { i, (a, b) ->
                val isIt = isMarked && chosen?.second === b
                // Loose cords go out to the side and back: the more there are, the less is seen behind them.
                val h = (i * 37 + x.id * 13) % 50
                val out = f.right - 30 + h * 1.5f
                val p = Path().apply { moveTo(a.cx, a.cy); cubicTo(a.cx + 30 + h, a.cy + 24 + h * 0.6f, out, a.cy + 10 + h * 0.5f, out - 6, (a.cy + b.cy) / 2 + h * 0.5f); cubicTo(out - 14, b.cy + 24 + h * 0.5f, b.cx + 20 - h * 0.6f, b.cy + 34 + h * 0.3f, b.cx, b.cy) }
                drawPath(p, (if (isIt) c.onSurface else c.error).copy(alpha = if (chosen != null && !isIt) 0.12f else if (isIt) 1f else 0.55f), style = Stroke(if (isIt) 3.5f else 1.8f))
            }
        }
    }
}

/** Strips with sockets: every power cord goes to one of the inputs. */
private fun DrawScope.power(f: Front, c: ColorScheme) {
    f.feeds.forEachIndexed { i, x ->
        val isOn = i < f.p.inputs
        drawRoundRect(if (isOn) INPUTS[i].copy(alpha = 0.2f) else Color.Transparent, Offset(x - 7, 8f), Size(14f, f.height - 16), CornerRadius(4f))
        drawRoundRect(if (isOn) INPUTS[i] else c.outline, Offset(x - 7, 8f), Size(14f, f.height - 16), CornerRadius(4f), style = Stroke(1.5f, pathEffect = if (isOn) null else PathEffect.dashPathEffect(floatArrayOf(5f, 5f))))
        if (isOn) { var y = 30f; while (y < f.height - 16) { drawCircle(c.outlineVariant, 3f, Offset(x, y)); y += 26f } }
    }
    f.devices.forEach { d -> d.feeds.forEachIndexed { i, input ->
        val at = f.plug(d, i)
        val x = f.feeds[input.coerceIn(0, 1)]
        val y = at.y + 8 + i * 7
        drawPath(bent(listOf(Offset(at.x, at.y + 6), Offset(at.x, y + 6), Offset(x, y + 6)), 5f), INPUTS[input.coerceIn(0, 1)], style = Stroke(3f))
        drawCircle(INPUTS[input.coerceIn(0, 1)], 4.5f, Offset(x, y + 6))
        drawRoundRect(c.surfaceContainerLowest, Offset(at.x - 8, at.y - 8), Size(16f, 16f), CornerRadius(4f))
        drawRoundRect(INPUTS[input.coerceIn(0, 1)], Offset(at.x - 8, at.y - 8), Size(16f, 16f), CornerRadius(4f), style = Stroke(2.5f))
        drawLine(c.onSurface, Offset(at.x - 2.5f, at.y - 3), Offset(at.x - 2.5f, at.y + 3), 2f)
        drawLine(c.onSurface, Offset(at.x + 2.5f, at.y - 3), Offset(at.x + 2.5f, at.y + 3), 2f)
    } }
}

private fun DrawScope.held(g: Grip, f: Front, hand: Hand<Grip>, c: ColorScheme) {
    val start = when (g) { is Grip.Cord -> f.jacks.filter { it.end == g.from }.minByOrNull { abs(it.cx - hand.x) + abs(it.cy - hand.y) }?.let { Offset(it.cx, it.cy) }; is Grip.Plug -> f.w.device(g.device)?.let { f.plug(it, g.supply) }; is Grip.Unit -> null } ?: return
    val to = (g as? Grip.Cord)?.let { near(f, it.from, hand.x, hand.y) }?.let { Offset(it.cx, it.cy) } ?: Offset(hand.x, hand.y)
    val dip = 30f + abs(to.x - start.x) * 0.15f
    drawPath(Path().apply { moveTo(start.x, start.y); cubicTo(start.x, start.y + dip, to.x, to.y + dip, to.x, to.y) }, c.tertiary, style = Stroke(4f, cap = StrokeCap.Round))
    drawCircle(c.tertiary, 7f, to)
}

/** What can be bought for the layer that is open, and the figures it is about. */
@Composable
private fun Tools(live: Live, p: Place, layer: Layer, mess: Double, heat: Map<Int, Double>, act: PanelActions) = Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val w = live.world
    val tall = Modifier.heightIn(min = 48.dp)
    fun price(v: Double) = if (w.isSite(p.id)) 0.0 else v
    when (layer) {
        Layer.CABLES -> {
            if (mess > 0) Body(stringResource(R.string.provider_mess, (mess * 100).roundToInt()), MaterialTheme.colorScheme.error)
            if (Cords.of(w, p.id).any { it.wire.isLoose }) OutlinedButton(onClick = { act.edit { Provider.tidy(it, p.id) } }, modifier = tall.testTag("provider_tidy")) { Text(stringResource(R.string.provider_tidy)) }
        }
        Layer.POWER -> {
            Pair2(stringResource(R.string.provider_power_all), stringResource(R.string.provider_watts, Power.watts(w, p.id).roundToInt()))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.inputs < 2) Button(onClick = { act.edit { Provider.addInput(it, p.id) } }, enabled = w.money >= price(Power.INPUT_PRICE), modifier = tall.testTag("provider_input")) { Text(stringResource(R.string.provider_input_add, credits(price(Power.INPUT_PRICE)))) }
                OutlinedButton(onClick = { act.edit { Provider.addGear(it, p.id, GearKind.UPS, 1) } }, enabled = w.money >= price(GearKind.UPS.price), modifier = tall.testTag("provider_gear_buy_UPS")) { Text(stringResource(R.string.provider_gear_ups) + ", " + credits(price(GearKind.UPS.price))) }
            }
            Body(stringResource(if (p.inputs < 2) R.string.provider_power_one else R.string.provider_power_two))
        }
        Layer.HEAT -> {
            Pair2(stringResource(R.string.provider_heat_all), stringResource(R.string.provider_heat_of, Power.watts(w, p.id).roundToInt(), Heat.cooling(w, p.id).roundToInt()), if ((heat.values.maxOrNull() ?: 0.0) > Heat.LIMIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            OutlinedButton(onClick = { act.edit { Provider.addGear(it, p.id, GearKind.FAN) } }, enabled = w.money >= price(GearKind.FAN.price), modifier = tall.testTag("provider_gear_buy_FAN")) { Text(stringResource(R.string.provider_gear_fan) + ", " + credits(price(GearKind.FAN.price))) }
            Body(stringResource(R.string.provider_heat_about, Heat.LIMIT.roundToInt()))
        }
    }
}

// -------------------------------------------------------------------- panels of the rack

/** A shelf that is not a device: what it does, and a way to take it out. */
@Composable
internal fun GearPanel(live: Live, place: Int, id: Int, act: PanelActions) {
    val g = live.world.place(place)?.gear?.firstOrNull { it.id == id } ?: return
    Head(stringResource(gearTitle(g.kind)), null, act.close)
    Body(stringResource(gearAbout(g.kind)))
    val free = Rack.free(live.world, place, g.kind.units, id)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        free.firstOrNull { it > g.unit }?.let { u -> OutlinedButton(onClick = { act.edit { Provider.moveGear(it, place, id, u) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_unit_up)) } }
        free.lastOrNull { it < g.unit }?.let { u -> OutlinedButton(onClick = { act.edit { Provider.moveGear(it, place, id, u) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_unit_down)) } }
        OutlinedButton(onClick = { act.close(); act.edit { Provider.removeGear(it, place, id) } }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_delete")) { Text(stringResource(R.string.provider_delete)) }
    }
}

/** What goes into the ends of a cable to a fast port: how far every module shines and why one does not fit. */
@Composable
internal fun ModulesPanel(live: Live, a: End, b: End, act: PanelActions) {
    val w = live.world
    val far = listOf(a, b).mapNotNull { w.block(it.block) }.firstOrNull { !it.type.isBoard }
    Head(stringResource(R.string.provider_module_choose), far?.let { blockName(w, it) }, act.close)
    Provider.modules(w, a, b).forEach { (m, why) ->
        val price = if (w.isSite(w.block(a.block)?.place ?: 0)) 0.0 else m.price
        Surface(onClick = { act.close(); act.edit { Provider.join(it, a, b, m) } }, enabled = why == null, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("provider_module_${m.name}")) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(moduleTitle(m)) + ", " + stringResource(R.string.provider_module_reach, metres(m.reach)), style = MaterialTheme.typography.labelLarge, color = if (why == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (why != null) Text(stringResource(problemText(why)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (price == 0.0) stringResource(R.string.provider_free) else credits(price), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** How many cords are pulled in one go. */
@Composable
internal fun BundleChips(live: Live, end: End, act: PanelActions) {
    val w = live.world
    val b = w.block(end.block) ?: return
    val lack = if (b.isNative) w.devices.filter { it.place == b.place }.flatMap { w.boards(it.id) }.maxOfOrNull { Provider.lack(w, b.id, it.id) } ?: 0 else if (b.type.isBoard && end.socket[0] == 'a') 24 else 0
    if (lack <= 1) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.provider_cords), style = MaterialTheme.typography.bodyMedium)
        listOf(1, 8, 0).forEach { n -> FilterChip(selected = act.count == n, onClick = { act.setCount(n) }, label = { Text(if (n == 0) stringResource(R.string.provider_cords_all) else n.toString()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_cords_$n")) }
    }
}

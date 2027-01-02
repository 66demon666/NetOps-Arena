package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Area
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.GearKind
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Lines
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

/** What is chosen on the page of a point: a home on the drawing and its port in the rack are marked together. */
internal class Chosen(val zone: Int? = null, /** The block, the zone and the number of a home. */ val home: Pair<Int, Pair<Int, Int>>? = null, val port: End? = null, /** Words about the way between them. */ val way: String? = null)

/** The bundle a line of subscribers goes into and its port there, null while it is free. */
internal fun portOf(w: World, people: Block, line: Int): Pair<Wire, Int>? {
    var n = line
    w.bundles(people.id).filter { !isShared(w, it, people) }.forEach { x -> if (n < x.ports.size) return x to x.ports[n]; n -= x.ports.size }
    return null
}

/** The line of subscribers that is in a port. */
internal fun lineOf(w: World, people: Block, wire: Wire, port: Int): Int = w.bundles(people.id).filter { !isShared(w, it, people) }.takeWhile { it.id != wire.id }.sumOf { it.ports.size } + wire.ports.indexOf(port)

internal fun isShared(w: World, x: Wire, people: Block): Boolean = people.segment == Segment.ISP || w.block((if (x.a.block == people.id) x.b else x.a).block)?.type?.takesShared(people.segment) == true && !w.isSite(people.place)

internal fun choose(w: World, p: Place, panel: Panel?): Chosen {
    fun words(people: Block, plan: Plan, home: Plan.Home?, line: Int, port: End): String? = home?.let { h -> AppText.get(R.string.provider_link_line, homeTitle(p, Area.zones(p).getOrNull(h.zone), h.homes.first, people.segment), line + 1, portTitle(port.socket)) }
    return when (panel) {
        is Panel.OfZone -> {
            val b = panel.block?.let { w.block(it) }
            val plan = Plan(w, p)
            val line = if (b != null && panel.home != null) plan.line(b, panel.zone, panel.home) else null
            val at = line?.let { portOf(w, b!!, it) }
            val port = at?.let { (x, n) -> End((if (x.a.block == b!!.id) x.b else x.a).block, "a$n") }
            Chosen(panel.zone, if (b != null && panel.home != null) b.id to (panel.zone to panel.home) else null, port, if (port == null) null else words(b!!, plan, plan.home(b, line), line, port))
        }
        is Panel.OfPort -> {
            val x = if (panel.port.socket[0] == 'a') w.wireIn(panel.port.block, panel.port.socket.drop(1).toInt()) else null
            val people = x?.let { listOf(it.a, it.b) }?.firstOrNull { it.socket == "line" }?.let { w.block(it.block) }?.takeIf { it.isNative && !isShared(w, x, it) }
            val plan = Plan(w, p)
            val line = people?.let { lineOf(w, it, x!!, panel.port.socket.drop(1).toInt()) }
            val home = line?.let { plan.home(people, it) }
            Chosen(home?.zone, home?.let { it.block.id to (it.zone to it.homes.first) }, panel.port, if (line == null) null else words(people, plan, home, line, panel.port))
        }
        is Panel.Connect -> Chosen(port = panel.end)
        else -> Chosen()
    }
}

@Composable
internal fun Modifier.dashed(color: androidx.compose.ui.graphics.Color): Modifier = drawBehind { drawRoundRect(color, style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))), cornerRadius = CornerRadius(14.dp.toPx())) }

/** The drawing of the house, the streets, the hall or the floor, with a line about what the colours mean. */
@Composable
internal fun Homes(live: Live, p: Place, chosen: Chosen, act: PanelActions) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    var isFull by rememberSaveable(p.id) { mutableStateOf(false) }
    val people = w.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }
    val plan = remember(w.places, w.blocks, w.groups, w.wires, p, isFull) { Plan(w, p, isFull) }
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current.density
    val measurer = remember(resolver, direction) { TextMeasurer(resolver, Density(3f), direction, 400) }
    val painter = remember(live, c, measurer) { Painter(live, null, c, measurer) }
    val now by rememberUpdatedState(plan)
    val pick by rememberUpdatedState { s: Plan.Spot -> act.panel(Panel.OfZone(p.id, s.zone, s.block, s.home)) }
    Card {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = (maxWidth.value / plan.width).coerceIn(0.84f, 1.25f)
            val scaleNow by rememberUpdatedState(scale)
            val label = stringResource(placeTitle(p.kind)) + ", " + stringResource(R.string.provider_people, people.sumOf { live.services[it.id]?.lines?.served ?: 0.0 }.roundToInt())
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Canvas(Modifier.size((plan.width * scale).dp, (plan.height * scale).dp).testTag("provider_homes").semantics { contentDescription = label }.pointerInput(Unit) {
                    detectTapGestures { o -> now.hit(o.x / density / scaleNow, o.y / density / scaleNow)?.let { pick(it) } }
                }) {
                    withTransform({ scale(density * scale, density * scale, Offset.Zero) }) { painter.plan(this, plan, scale, chosen.zone, chosen.home) }
                }
            }
        }
        val counts = remember(live) { stateCounts(live, p.id) }.filterValues { it > 0 }.toSortedMap()
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag("provider_legend"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            counts.forEach { (s, n) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(stateColor(s, c)))
                Text(stringResource(stateTitle(s)) + " " + n, style = MaterialTheme.typography.bodySmall)
            } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            people.filter { it.peer == null }.take(3).forEach { b -> TextButton(onClick = { act.showBlock(b.id) }, modifier = Modifier.testTag("provider_people_${b.segment?.name}")) { Text(blockName(w, b)) } }
            if (plan.isCut || isFull) TextButton(onClick = { isFull = !isFull }, modifier = Modifier.testTag("provider_plan_all")) { Text(stringResource(if (isFull) R.string.provider_plan_short else R.string.provider_plan_all)) }
        }
    }
}

/** What comes on the optical cross: networks, channels, customers and fibres with a splitter. */
internal fun outside(w: World, p: Place): List<Block> = w.blocks.filter { b -> b.place == p.id && (b.type == BlockType.UPLINK || b.type == BlockType.TRUNK || b.type == BlockType.SUBSCRIBERS && (b.peer != null || p.kind != PlaceKind.CLIENT && Area.homes(p, b.segment, Cable.SHARED) > 0)) }

/** Words for the port a cable goes to: "Switch, fast port 1". */
internal fun portWords(w: World, port: End): String = AppText.get(R.string.provider_connect_port, w.block(port.block)?.device?.let { w.device(it) }?.let { deviceName(w, it) }.orEmpty(), w.block(port.block)?.let { boardNumber(w, it) }?.let { "$it/" }.orEmpty() + portTitle(port.socket))

// -------------------------------------------------------------------- cables

/** Free ends that fit this one, the best of every device first. */
internal fun targets(w: World, from: End): List<End> {
    val b = w.block(from.block) ?: return emptyList()
    val boards = w.blocks.filter { it.place == b.place && it.type.isBoard && it.id != b.id }.sortedByDescending { w.device(it.device)?.unit ?: 0 }
    val ports = boards.flatMap { o ->
        val fast = (1..o.type.fast).map { "u$it" }.firstOrNull { w.wireAt(o.id, it) == null }
        val access = Provider.free(w, o.id).firstOrNull()?.let { "a$it" }
        listOfNotNull(fast, access).map { End(o.id, it) }
    }
    val ends = if (!b.type.isBoard) emptyList() else w.place(b.place)?.let { p -> (outside(w, p) + w.blocks.filter { it.place == p.id && it.isNative }).distinct() }.orEmpty().filter { o -> if (o.isNative) Provider.lack(w, o.id, b.id) > 0 else w.wireAt(o.id, "line") == null }.map { End(it.id, "line") }
    return (ends + ports).filter { Provider.fits(w, from, it) == null }
}

/** Two ways to lay a cable: choose the other end in this list, or touch it in the rack. */
@Composable
internal fun ConnectPanel(live: Live, end: End, act: PanelActions) {
    val w = live.world
    val b = w.block(end.block) ?: return
    val isPort = b.type.isBoard
    Head(if (isPort) portWords(w, end) else blockName(w, b), stringResource(if (isPort) R.string.provider_connect_from else R.string.provider_connect_title), act.close)
    val all = targets(w, end)
    if (all.isEmpty()) {
        // The reason is more useful than an empty list.
        val why = w.blocks.filter { it.place == b.place && it.type.isBoard && !isPort }.firstNotNullOfOrNull { o -> Provider.fits(w, end, End(o.id, "a1")) }
        Body(if (why != null) stringResource(problemText(why)) else stringResource(R.string.provider_connect_none), MaterialTheme.colorScheme.tertiary)
        return
    }
    BundleChips(live, end, act)
    all.forEach { e ->
        val o = w.block(e.block) ?: return@forEach
        val title = if (o.type.isBoard) portWords(w, e) else if (o.isNative) stringResource(R.string.provider_rack_lines, blockName(w, o), Provider.lack(w, o.id, b.id)) else blockName(w, o)
        val about = if (o.type.isBoard) speed(if (e.socket[0] == 'a') o.type.accessSpeed else o.type.fastSpeed) else if (o.type == BlockType.UPLINK) speed(o.speed) else stringResource(blockTitle(o.type))
        Item(title, about, "", "provider_to_${o.type.name}_${e.socket.take(1)}") { act.join(end, e) }
    }
    Body(stringResource(R.string.provider_connect_hint))
}

/** Devices to put into the rack: each comes ready, with ports, memory and queues. */
@Composable
internal fun AddDevicePanel(live: Live, p: Place, unit: Int, step: Step?, act: PanelActions) {
    val w = live.world
    Head(stringResource(R.string.provider_cases), stringResource(R.string.provider_rack_used, w.used(p.id), p.units), act.close)
    Chassis.entries.forEach { size ->
        val price = Provider.priceOfReady(w, p.id, size)
        Item(stringResource(chassisTitle(size)), stringResource(R.string.provider_device_ready_info, size.slots - 1, size.units), if (price == 0.0) stringResource(R.string.provider_free) else credits(price), "provider_case_${size.name}", isBad = false, isMarked = step?.isCase == true && size == Chassis.SMALL) { act.addDevice(p.id, size, (unit - size.units + 1).coerceAtLeast(0)) }
    }
    if (step == null) {
        Label(stringResource(R.string.provider_gear))
        GearKind.entries.forEach { k ->
            val price = if (w.isSite(p.id)) 0.0 else k.price
            Item(stringResource(gearTitle(k)), stringResource(gearAbout(k)), if (price == 0.0) stringResource(R.string.provider_free) else credits(price), "provider_gear_buy_${k.name}") { act.close(); act.edit { Provider.addGear(it, p.id, k, (unit - k.units + 1).coerceAtLeast(0)) } }
        }
    }
    if (step == null) Catalogue(live, act) { Provider.priceOf(w, it, p.id) }
}

package com.warfarellen.netops.arena.ui.provider

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Area
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Building
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.Lines
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.engine.provider.Zone
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

/** The drawing of what lies around a point: a house in section, streets, a hall or the floor of a client. It only knows where things are. */
internal class Plan(val world: World, val place: Place) {
    class Area4(val x: Float, val y: Float, val width: Float, val height: Float) { fun holds(px: Float, py: Float) = px in x..x + width && py in y..y + height; val cx get() = x + width / 2; val cy get() = y + height / 2 }
    /** A flat, a house, a rack of a client or a desk. [homes] are the numbers in the zone it stands for: an office is one house. */
    class Home(val zone: Int, val homes: IntRange, val block: Block, val at: Area4)
    class Room(val zone: Int, val at: Area4, val title: String, val block: Block?, val isCabled: Boolean, val cable: Cable?)

    val zones: List<Zone> = Area.zones(place)
    val rooms = mutableListOf<Room>()
    val homes = mutableListOf<Home>()
    /** The own cabinet. */
    val rack: Area4
    var width = 0f; private set
    var height = 0f; private set
    private val people = world.blocks.filter { it.place == place.id && it.type == BlockType.SUBSCRIBERS && it.peer == null }
    val site = world.orders.firstOrNull { it.place == place.id }?.site

    init {
        fun of(s: Segment) = people.firstOrNull { it.segment == s }
        when (place.kind) {
            PlaceKind.CABINET -> {
                val n = Area.entrances(place)
                width = 20 + n * (HOUSE + 24); height = ROOF + Area.FLOORS * FLOOR + 78
                rack = Area4(30f, ROOF + Area.FLOORS * FLOOR + 10, 120f, 44f)
                val flats = of(Segment.FLATS)
                zones.forEach { z ->
                    val x = 22 + z.column * (HOUSE + 24)
                    val y = ROOF + (Area.FLOORS - 1 - z.row) * FLOOR
                    rooms += Room(z.index, Area4(x, y, HOUSE, FLOOR), (z.row + 1).toString(), flats, z.index in place.laid, place.laid[z.index])
                    if (flats != null) for (i in 0 until Area.FLATS) homes += Home(z.index, i..i, flats, Area4(x + 8 + i * 48 + if (i > 1) 28 else 0, y + 8, 42f, FLOOR - 14))
                }
            }
            PlaceKind.DISTRICT -> {
                width = 6 + Area.LINES * 120f; height = 110 + ((zones.maxOfOrNull { it.row } ?: 0) + 1) * 168f
                rack = Area4(width / 2 - 70, 14f, 140f, 50f)
                zones.forEach { z ->
                    val x = 6 + z.column * 120f
                    val y = 92 + z.row * 168f
                    rooms += Room(z.index, Area4(x, y, 114f, 138f), AppText.get(R.string.provider_street_n, z.index + 1), null, z.index in place.laid, place.laid[z.index])
                    of(Segment.FLATS)?.let { b -> for (i in 0 until Area.HOUSES) homes += Home(z.index, i..i, b, Area4(x + 7 + (i % 5) * 20.5f, y + if (i < 5) 26f else 102f, 18f, 28f)) }
                    if (Segment.OFFICE in z.homes) of(Segment.OFFICE)?.let { b -> homes += Home(z.index, 0 until Area.DESKS, b, Area4(x + 62, y + 62, 46f, 32f)) }
                }
            }
            PlaceKind.DATACENTER -> {
                width = 356f; height = 110 + zones.size * 84f
                rack = Area4(14f, 14f, 120f, 56f)
                zones.forEach { z ->
                    val y = 96 + z.row * 84f
                    rooms += Room(z.index, Area4(30f, y, 316f, 72f), AppText.get(R.string.provider_row_n, z.index + 1), of(Segment.SERVERS), z.index in place.laid, place.laid[z.index])
                    of(Segment.SERVERS)?.let { b -> for (i in 0 until Area.ROW) homes += Home(z.index, i..i, b, Area4(38f + i * 30, y + 24, 26f, 40f)) }
                }
            }
            PlaceKind.CLIENT -> {
                width = 364f
                rack = Area4(14f, 14f, 130f, 50f)
                var n = 0
                people.forEachIndexed { g, b ->
                    val count = (world.group(b.id)?.count ?: 0.0).roundToInt()
                    for (from in 0 until count step DESKS) {
                        val at = Area4(10f + n % 2 * 180, 84 + n / 2 * 104f, 164f, 92f)
                        val name = site?.groups?.getOrNull(g)?.name?.takeIf { it.isNotBlank() } ?: AppText.get(roomTitle(site?.building ?: Building.OFFICE, b.segment))
                        rooms += Room(n, at, name + if (count > DESKS) " ${from / DESKS + 1}" else "", b, true, null)
                        for (i in from until minOf(count, from + DESKS)) homes += Home(n, i..i, b, Area4(at.x + 9 + (i - from) % 6 * 25, at.y + 30 + (i - from) / 6 * 29, 21f, 23f))
                        n++
                    }
                }
                height = 100 + (n + 1) / 2 * 104f
            }
        }
    }

    fun hit(x: Float, y: Float): Hit {
        if (rack.holds(x, y)) return Hit.OnRack
        val room = rooms.firstOrNull { it.at.holds(x, y) } ?: return Hit.Nothing
        val home = homes.firstOrNull { it.zone == room.zone && it.at.holds(x, y) }
        return Hit.OnZone(room.zone, home?.homes?.first, home?.block?.id ?: room.block?.id)
    }

    /** How everybody stands now: by the block, the zone and the number. */
    fun states(w: World): (Home) -> Area.State {
        if (place.kind == PlaceKind.CLIENT) {
            val served = people.associate { it.id to Lines.of(w, it).served.roundToInt() }
            return { h -> if (h.homes.first < served.getValue(h.block.id)) Area.State.ONLINE else Area.State.WAITS }
        }
        val now = w.place(place.id) ?: place
        val all = people.associate { it.id to Area.states(w, now, it) }
        return { h -> all[h.block.id]?.get(h.zone)?.getOrNull(h.homes.first) ?: Area.State.STRANGER }
    }

    /** The number of the line of a home on the patch panels, null when it has none of its own. */
    fun line(block: Block, zone: Int, home: Int): Int? = if (place.kind == PlaceKind.CLIENT) home else
        Area.order(place, block.segment, Cable.DIRECT).indexOf(zone to home).takeIf { it >= 0 }?.let { it / Lines.perPort(world, block, BlockType.PORTS) }

    /** And back: the home behind a line. */
    fun home(block: Block, line: Int): Home? = if (place.kind == PlaceKind.CLIENT) homes.firstOrNull { it.block.id == block.id && it.homes.first == line } else
        Area.order(place, block.segment, Cable.DIRECT).getOrNull(line * Lines.perPort(world, block, BlockType.PORTS))?.let { (z, i) -> homes.firstOrNull { it.block.id == block.id && it.zone == z && i in it.homes } }

    companion object {
        const val HOUSE = 228f
        const val FLOOR = 46f
        const val ROOF = 30f
        const val DESKS = 12
    }
}

/** What is written on the door of a home: flat 37, house 4, rack 12, desk 3. */
internal fun homeTitle(p: Place, zone: Zone?, home: Int, segment: Segment?): String = when {
    segment == Segment.OFFICE && p.kind != PlaceKind.CLIENT -> AppText.get(R.string.provider_home_office, (zone?.index ?: 0) / 2 + 1)
    p.kind == PlaceKind.CABINET -> AppText.get(R.string.provider_home_flat, (zone?.index ?: 0) * Area.FLATS + home + 1)
    p.kind == PlaceKind.DISTRICT -> AppText.get(R.string.provider_home_house, (zone?.index ?: 0) * Area.HOUSES + home + 1)
    p.kind == PlaceKind.DATACENTER -> AppText.get(R.string.provider_home_rack, (zone?.index ?: 0) * Area.ROW + home + 1)
    else -> AppText.get(R.string.provider_home_desk, home + 1)
}

internal fun roomTitle(b: Building, s: Segment?): Int = when {
    s == Segment.SERVERS -> R.string.provider_room_servers
    b == Building.HOUSE -> R.string.provider_room_flats
    b == Building.SCHOOL -> R.string.provider_room_class
    b == Building.CLINIC -> R.string.provider_room_ward
    b == Building.WAREHOUSE -> R.string.provider_room_store
    b == Building.CLUB -> R.string.provider_room_hall
    else -> R.string.provider_room_office
}

internal fun stateTitle(s: Area.State): Int = when (s) {
    Area.State.ONLINE -> R.string.provider_state_online
    Area.State.WAITS -> R.string.provider_state_waits
    Area.State.NO_CABLE -> R.string.provider_state_no_cable
    Area.State.STRANGER -> R.string.provider_state_stranger
    Area.State.DUG -> R.string.provider_state_dug
}

/** Draws the plan with the life on it. */
internal fun Painter.plan(d: DrawScope, plan: Plan, k: Camera, marks: Marks) = with(d) {
    val w = live.world
    val p = plan.place
    val state = plan.states(w)
    val isSite = p.kind == PlaceKind.CLIENT
    val grey = c.onSurfaceVariant
    val tray = c.secondary.copy(alpha = 0.8f)
    val unlaid = c.outline.copy(alpha = 0.5f)
    val dashes = PathEffect.dashPathEffect(floatArrayOf(5f, 6f))
    val groups = plan.rooms.mapNotNull { it.block?.id }.distinct()

    // The building or the ground first.
    if (p.kind == PlaceKind.CABINET) for (e in 0 until Area.entrances(p)) {
        val x = 22 + e * (Plan.HOUSE + 24)
        val bottom = Plan.ROOF + Area.FLOORS * Plan.FLOOR
        drawRoundRect(c.surfaceContainer, Offset(x, Plan.ROOF - 8), Size(Plan.HOUSE, bottom - Plan.ROOF + 8), CornerRadius(6f))
        drawRoundRect(c.outline, Offset(x, Plan.ROOF - 8), Size(Plan.HOUSE, bottom - Plan.ROOF + 8), CornerRadius(6f), style = Stroke(1.5f))
        text(AppText.get(R.string.provider_entrance_n, e + 1), x + Plan.HOUSE / 2, 4f, 11f, grey, Plan.HOUSE, isCentred = true)
        // The riser: every pair takes room in it, and one fibre replaces them all.
        val rx = x + Plan.HOUSE / 2
        val used = Area.riser(p, e)
        drawRoundRect(c.surfaceContainerLowest, Offset(rx - 9, Plan.ROOF), Size(18f, bottom - Plan.ROOF + 10), CornerRadius(3f))
        val top = plan.rooms.filter { it.isCabled && plan.zones[it.zone].column == e }.minOfOrNull { it.at.cy }
        if (top != null) {
            drawLine(tray, Offset(rx, top), Offset(rx, bottom + 32), (2f + used / 6f).coerceAtMost(9f))
            drawLine(tray, Offset(rx, bottom + 32), Offset(plan.rack.x + plan.rack.width, bottom + 32), 3f)
        }
        text(AppText.get(R.string.provider_riser, used, Area.RISER), rx + 12, bottom + 6, 10f, if (used > Area.RISER) c.tertiary else grey, 110f)
    }
    if (p.kind == PlaceKind.DISTRICT) plan.rooms.forEach { r ->
        // Fibre runs from well to well.
        val z = plan.zones[r.zone]
        val above = if (z.row == 0) null else plan.rooms.firstOrNull { plan.zones[it.zone].let { o -> o.column == z.column && o.row == z.row - 1 } }
        val from = above?.let { Offset(it.at.x + 24, it.at.y + 78) } ?: Offset(plan.rack.cx, plan.rack.y + plan.rack.height)
        val to = Offset(r.at.x + 24, r.at.y + 78)
        val isOn = r.isCabled
        if (above == null) {
            drawLine(if (isOn) tray else unlaid, from, Offset(from.x, 78f), 3f, pathEffect = if (isOn) null else dashes)
            drawLine(if (isOn) tray else unlaid, Offset(from.x, 78f), Offset(to.x, 78f), 3f, pathEffect = if (isOn) null else dashes)
            drawLine(if (isOn) tray else unlaid, Offset(to.x, 78f), to, 3f, pathEffect = if (isOn) null else dashes)
        } else drawLine(if (isOn) tray else unlaid, from, to, 3f, pathEffect = if (isOn) null else dashes)
    }
    if (p.kind == PlaceKind.DISTRICT && p.isRing) {
        val last = (0 until Area.LINES).mapNotNull { l -> plan.rooms.filter { it.isCabled && plan.zones[it.zone].column == l }.maxByOrNull { plan.zones[it.zone].row } }
        last.zipWithNext().forEach { (a, b) -> drawLine(c.primary, Offset(a.at.x + 24, a.at.y + 84), Offset(b.at.x + 24, b.at.y + 84), 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 4f))) }
    }
    if (p.kind == PlaceKind.DATACENTER) {
        drawRoundRect(c.surfaceContainer, Offset(154f, 14f), Size(192f, 56f), CornerRadius(8f))
        drawRoundRect(c.outline, Offset(154f, 14f), Size(192f, 56f), CornerRadius(8f), style = Stroke(1.5f))
        text(AppText.get(R.string.provider_meet_room), 162f, 20f, 11f, grey, 176f, isBold = true)
        text(w.blocks.filter { it.place == p.id && it.peer != null }.joinToString { AppText.get(peerTitle(it.peer!!)) }.ifEmpty { AppText.get(R.string.provider_meet_room_empty) }, 162f, 40f, 11f, c.onSurface, 176f)
        drawLine(tray, Offset(134f, 42f), Offset(154f, 42f), 3f)
        plan.rooms.filter { it.isCabled }.maxOfOrNull { it.at.cy }?.let { drawLine(tray, Offset(20f, 70f), Offset(20f, it), 4f) }
    }

    plan.rooms.forEach { r ->
        if (!isSeen(k, r.at.x, r.at.y, r.at.width, r.at.height)) return@forEach
        val z = plan.zones.getOrNull(r.zone)
        val isMarked = marks.zone == r.zone
        val at = Offset(r.at.x, r.at.y)
        val size = Size(r.at.width, r.at.height)
        // Rooms of one department have one colour: the same as its VLAN would have.
        val tint = if (isSite) vlanColor((groups.indexOf(r.block?.id) + 1) * 10) else null
        if (p.kind != PlaceKind.CABINET) {
            drawRoundRect(tint?.copy(alpha = 0.10f) ?: c.surfaceContainerLow, at, size, CornerRadius(8f))
            drawRoundRect(tint ?: if (r.isCabled) c.outline else unlaid, at, size, CornerRadius(8f), style = Stroke(1.5f, pathEffect = if (r.isCabled) null else dashes))
            text(r.title, at.x + 8, at.y + 6, 11f, tint ?: grey, size.width - 16, isBold = true)
        } else {
            drawLine(c.outlineVariant, Offset(at.x, at.y + size.height), Offset(at.x + size.width, at.y + size.height), 1.5f)
            text(r.title, at.x - 4, at.y + 15, 11f, grey, 20f, isRight = true)
            if (r.isCabled) drawLine(tray, Offset(at.x + 12, at.y + size.height - 3), Offset(at.x + size.width - 12, at.y + size.height - 3), 2f, pathEffect = if (r.cable == Cable.SHARED) PathEffect.dashPathEffect(floatArrayOf(2f, 3f)) else null)
        }
        if (isMarked) drawRoundRect(c.primary, at, size, CornerRadius(8f), style = Stroke(3f))
        if (p.kind == PlaceKind.DATACENTER) drawLine(if (r.isCabled) tray else unlaid, Offset(20f, r.at.cy), Offset(r.at.x, r.at.cy), 3f, pathEffect = if (r.isCabled) null else dashes)
        if (p.kind == PlaceKind.DISTRICT) {
            val well = Offset(r.at.x + 24, r.at.y + 78)
            drawCircle(c.surfaceContainerHigh, 11f, well)
            drawCircle(if (r.isCabled) c.secondary else unlaid, 11f, well, style = Stroke(2f))
            if (r.cable == Cable.SHARED) text("1:32", well.x + 15, well.y - 7, 10.5f, c.secondary, 40f)
        }
        // The price of a cable stands right where it would go.
        if (z != null && !r.isCabled && k.zoom > 0.4f) {
            val isNarrow = p.kind != PlaceKind.DATACENTER
            val price = "+" + if (isNarrow) short(Area.price(p, z, Cable.DIRECT)) else credits(Area.price(p, z, Cable.DIRECT))
            val half = if (p.kind == PlaceKind.CABINET) 12f else if (isNarrow) 24f else 33f
            val isOpen = Area.refuses(w, p, z, Cable.DIRECT) == null
            val (x, y) = when (p.kind) { PlaceKind.CABINET -> r.at.cx to r.at.cy - 7; PlaceKind.DISTRICT -> r.at.x + 84 to r.at.y + 5; else -> r.at.x + r.at.width - 44 to r.at.y + 5 }
            drawRoundRect(c.surfaceContainerHighest, Offset(x - half, y - 3), Size(half * 2, 20f), CornerRadius(10f))
            text(price, x, y, 11f, if (isOpen) c.primary else c.outline, half * 2, isCentred = true)
        }
    }

    plan.homes.forEach { h ->
        if (!isSeen(k, h.at.x, h.at.y, h.at.width, h.at.height)) return@forEach
        val s = state(h)
        val quality = live.services[h.block.id]?.quality ?: 0.0
        val isLit = s == Area.State.ONLINE && quality > 0.5
        val color = when { s == Area.State.ONLINE && !isLit -> c.error; else -> stateColor(s, c) }
        val at = Offset(h.at.x, h.at.y)
        val size = Size(h.at.width, h.at.height)
        drawRoundRect(if (isLit) color.copy(alpha = 0.35f + 0.5f * quality.toFloat()) else c.surfaceContainerLowest, at, size, CornerRadius(3f))
        drawRoundRect(color, at, size, CornerRadius(3f), style = Stroke(if (marks.home == h.block.id to (h.zone to h.homes.first)) 3.5f else 1.5f))
        if (marks.home == h.block.id to (h.zone to h.homes.first)) drawRoundRect(c.primary, Offset(at.x - 4, at.y - 4), Size(size.width + 8, size.height + 8), CornerRadius(6f), style = Stroke(3f))
        if (k.zoom < 0.6f) return@forEach
        val sign = when (s) { Area.State.WAITS -> "…"; Area.State.NO_CABLE -> "?"; Area.State.DUG -> "×"; else -> null }
        if (p.kind == PlaceKind.CABINET) {
            text((h.zone * Area.FLATS + h.homes.first + 1).toString(), h.at.cx, at.y + 2, 9.5f, if (isLit) Color(0xFF102A20) else grey, size.width, isCentred = true)
            val who = Area.resident(p.id, h.zone, h.homes.first)
            if (sign != null) text(sign, h.at.cx, at.y + 13, 12f, color, size.width, isBold = true, isCentred = true)
            else if (isLit) text(AppText.get(residentSign(who)), h.at.cx, at.y + 15, 10f, Color(0xFF102A20), size.width, isCentred = true)
        } else if (sign != null) text(sign, h.at.cx, h.at.cy - 9, 12f, color, size.width, isBold = true, isCentred = true)
        else if (h.block.segment == Segment.OFFICE && !isSite) text(AppText.get(R.string.provider_office_short), h.at.cx, h.at.cy - 7, 10f, if (isLit) Color(0xFF102A20) else grey, size.width, isCentred = true)
    }

    // The own cabinet: a touch opens the rack.
    val r = plan.rack
    drawRoundRect(c.primaryContainer, Offset(r.x, r.y), Size(r.width, r.height), CornerRadius(8f))
    drawRoundRect(c.primary, Offset(r.x, r.y), Size(r.width, r.height), CornerRadius(8f), style = Stroke(2f))
    text(AppText.get(R.string.provider_tab_rack), r.cx, r.y + r.height / 2 - 17, 13f, c.onPrimaryContainer, r.width - 10, isBold = true, isCentred = true)
    text(AppText.get(R.string.provider_rack, w.used(p.id), p.units), r.cx, r.y + r.height / 2 + 1, 10.5f, c.onPrimaryContainer, r.width - 10, isCentred = true)
}

internal fun residentSign(r: Area.Resident): Int = when (r) {
    Area.Resident.GAMER -> R.string.provider_resident_gamer_short
    Area.Resident.FAMILY -> R.string.provider_resident_family_short
    Area.Resident.WORKER -> R.string.provider_resident_worker_short
}

internal fun residentTitle(r: Area.Resident): Int = when (r) {
    Area.Resident.GAMER -> R.string.provider_resident_gamer
    Area.Resident.FAMILY -> R.string.provider_resident_family
    Area.Resident.WORKER -> R.string.provider_resident_worker
}

internal fun stateColor(s: Area.State, c: androidx.compose.material3.ColorScheme): Color = when (s) {
    Area.State.ONLINE -> c.secondary
    Area.State.WAITS -> c.tertiary
    Area.State.NO_CABLE -> c.primary
    Area.State.STRANGER -> c.outlineVariant
    Area.State.DUG -> c.error
}

/** How many homes are in every state, for the line above the plan. */
internal fun stateCounts(live: Live, place: Int): Map<Area.State, Int> {
    val w = live.world
    val p = w.place(place) ?: return emptyMap()
    return w.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS && it.peer == null }.map { b ->
        if (p.kind == PlaceKind.CLIENT) Lines.of(w, b).let { mapOf(Area.State.ONLINE to it.served.roundToInt(), Area.State.WAITS to it.waiting.roundToInt()) }
        else Area.states(w, p, b).values.flatten().groupingBy { it }.eachCount()
    }.fold(emptyMap()) { a, b -> (a.keys + b.keys).associateWith { (a[it] ?: 0) + (b[it] ?: 0) } }
}

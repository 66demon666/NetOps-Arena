package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.Building
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Street
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Need
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.WorkKind
import com.warfarellen.netops.arena.game.economy.Entry
import com.warfarellen.netops.arena.game.economy.Ledger
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.learning.Teacher
import com.warfarellen.netops.arena.game.peering.Meetings
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.game.people.Recipe
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Cannot
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Reel
import com.warfarellen.netops.arena.game.plant.Room
import com.warfarellen.netops.arena.game.plant.Supplier
import com.warfarellen.netops.arena.game.scheme.Change
import com.warfarellen.netops.arena.game.scheme.Drawing
import com.warfarellen.netops.arena.game.scheme.Model
import com.warfarellen.netops.arena.game.scheme.No
import com.warfarellen.netops.arena.game.scheme.Stencil

/** Everything the player can do. A command gives a new game, or the reason why not, and never half of a change. */
object Play {
    private fun no(g: Game, why: Why) = Turn(g, why)
    internal fun Game.pay(entry: Entry, sum: Double): Game = copy(economy = economy.with(entry, -sum))
    private fun Game.can(sum: Number) = economy.money >= sum.toDouble()
    private fun why(n: No): Why = Why.valueOf(n.name)
    private fun why(c: Cannot): Why = Why.valueOf(c.name)
    /** New numbers are taken from the game and the next free one is put back. */
    private inline fun Game.numbered(f: Game.(Ids) -> Game): Game { val ids = Ids(nextId); return f(ids).copy(nextId = ids.last) }
    private fun Game.work(need: Need?, isUrgent: Boolean = false): Game = if (need == null) this else numbered { ids -> copy(people = Staff.assign(Staff.add(people, ids.next(), need, isUrgent), time)) }
    private fun Game.know(f: Field, n: Int) = copy(people = Staff.practise(people, f, n))

    fun model(gear: Gear): Model? = Model.entries.firstOrNull { it.name == gear.name }

    // ---------- buildings ----------

    const val ENTRY = 90
    /** A house lets the player in at once; the cabinet in the basement is paid for. */
    fun agree(g: Game, building: Int): Turn {
        val b = g.city.building(building) ?: return no(g, Why.GONE)
        if (b.kind != Kind.HOUSE || b.owner == Owner.OURS || !Town.isThere(b, g.time)) return no(g, Why.TWICE)
        if (!g.can(ENTRY)) return no(g, Why.NO_MONEY)
        return Turn(serve(g.pay(Entry.PURCHASES, ENTRY.toDouble()), b, 0))
    }

    /** The building is a client from now on: it has a room for equipment and its people stand on the canvas. */
    internal fun serve(g: Game, b: Building, fee: Int): Game = g.numbered { ids ->
        val hasRoom = plant.roomsOf(b.id).isNotEmpty()
        // The ready floors of the first house end in the cabinet that gets its number.
        val room = if (b.id == 2 && plant.room(2) == null) 2 else ids.next()
        var s = scheme
        val top = (s.blocks.filter { it.device == null }.maxOfOrNull { it.y } ?: -300f) + 300f
        Look.zones(b).map { it.vlan }.distinct().forEachIndexed { i, v -> s = Drawing.outside(s, ids.next(), Part.HOME, 0f, top + i * 110f, b.id, v) }
        copy(city = Town.take(city, b.id), scheme = s, economy = Ledger.open(economy, b.id, fee, time), plant = if (hasRoom) plant else plant.copy(rooms = plant.rooms + Room(room, b.id, if (b.isBusiness) 12 else 7, rent = if (b.isBusiness) 0 else 5)))
    }

    /** An offer to a big client. Nothing is paid until it is accepted. */
    fun bid(g: Game, building: Int, price: Int): Turn {
        val b = g.city.building(building) ?: return no(g, Why.GONE)
        if (!b.isBusiness || b.owner == Owner.OURS || b.bid != null) return no(g, Why.TWICE)
        if (Look.conditions(g, b.kind).any { !it.second }) return no(g, Why.NEEDS)
        return Turn(g.copy(city = Town.bid(g.city, building, price, g.time)))
    }

    /** The player gives a client up. Equipment goes back to the shelf. */
    fun leave(g: Game, building: Int): Turn = Turn(unserve(g, building).copy(events = g.events.copy(fame = (g.events.fame - 4).coerceAtLeast(0))))
    internal fun unserve(g: Game, building: Int): Game {
        var now = g.scheme.blocks.filter { it.part == Part.HOME && it.ref == building }.fold(g) { x, h -> x.scheme.cablesOf(h.id).fold(x) { y, c -> disconnect(y, c.id).game } }
        now = now.copy(scheme = now.scheme.copy(blocks = now.scheme.blocks.filter { !(it.part == Part.HOME && it.ref == building) }), economy = Ledger.close(now.economy, building), city = Town.leave(now.city, building))
        return now
    }

    /** A cabinet in a far hall, or a place in the data centre. */
    fun addRoom(g: Game, building: Int, zone: Int?): Turn {
        val b = g.city.building(building) ?: return no(g, Why.GONE)
        val isCenter = b.kind == Kind.CENTER
        if (isCenter && Look.conditions(g, Kind.CENTER).any { !it.second }) return no(g, Why.NEEDS)
        if (!isCenter && b.owner != Owner.OURS && b.kind != Kind.BASE) return no(g, Why.OTHER_BUILDING)
        if (g.plant.roomsOf(building).any { it.zone == zone }) return no(g, Why.TWICE)
        val price = if (isCenter) Gear.RACK.price else Gear.CABINET.price
        if (!g.can(price)) return no(g, Why.NO_MONEY)
        return Turn(g.numbered { ids -> copy(plant = plant.copy(rooms = plant.rooms + Room(ids.next(), building, if (isCenter) 16 else 7, zone, if (isCenter) 45 else 0))) }.pay(Entry.PURCHASES, price.toDouble()))
    }

    fun wire(g: Game, building: Int, zone: Int, room: Int, reel: Reel): Turn {
        val b = g.city.building(building) ?: return no(g, Why.GONE)
        val zones = Look.zones(b)
        val z = zones.firstOrNull { it.index == zone } ?: return no(g, Why.GONE)
        val r = g.plant.room(room)?.takeIf { it.building == building } ?: return no(g, Why.OTHER_BUILDING)
        if (g.plant.runs.any { it.building == building && it.zone == zone && g.people.works.any { w -> w.kind == WorkKind.RUN && w.target == it.id } }) return no(g, Why.BUSY)
        val meters = Mounting.distance(z, r, zones)
        val price = Mounting.runPrice(reel, meters, z.seats)
        if (!Mounting.fits(reel, meters)) return no(g, Why.TOO_FAR)
        if (!g.can(price)) return no(g, Why.NO_MONEY)
        val id = g.nextId
        val (plant, need) = Mounting.run(g.plant, id, building, z, r, reel, zones)
        return Turn(g.copy(plant = plant, nextId = id + 1).pay(Entry.PURCHASES, price.toDouble()).work(need), id = id)
    }

    // ---------- things ----------

    fun order(g: Game, gear: Gear, count: Int, from: Supplier): Turn {
        gearTech(gear)?.let { if (it !in g.people.techs) return no(g, Why.NEED_TECH) }
        val price = Mounting.price(gear, from) * count
        if (!g.can(price)) return no(g, Why.NO_MONEY)
        return Turn(g.copy(plant = Mounting.order(g.plant, gear, count, from, g.time)).pay(Entry.PURCHASES, price.toDouble()))
    }
    fun gearTech(gear: Gear): Tech? = when (gear) { Gear.OLT -> Tech.PON; Gear.CACHE -> Tech.CACHE; Gear.ANALYZER -> Tech.MIRROR; Gear.CORE, Gear.SFP10 -> Tech.TEN_GIG; else -> null }

    /** Puts a thing from the shelf into a rack. An active one appears on the canvas at once. */
    fun mount(g: Game, item: Int, room: Int, unit: Int? = null): Turn {
        val i = g.plant.item(item) ?: return no(g, Why.NOT_ON_SHELF)
        if (i.gear.isSmall) return no(g, Why.NO_PLACE)
        val (plant, cannot) = Mounting.mount(g.plant, item, room, unit)
        if (cannot != null) return no(g, why(cannot))
        if (i.room != null || !i.gear.isActive) return Turn(g.copy(plant = plant))
        return Turn(g.copy(plant = plant).numbered { ids ->
            val b = plant.room(room)!!.building
            val near = scheme.blocks.firstOrNull { it.part == Part.HOME && it.ref == b }
            val here = plant.items.filter { it.room != null && it.device != null && plant.room(it.room)?.building == b && it.id != item }.mapNotNull { scheme.device(it.device) }
            val y = near?.y ?: here.minOfOrNull { it.y } ?: ((scheme.devices.maxOfOrNull { it.y + Drawing.size(scheme, it.id).second } ?: -60f) + 60f)
            val x = here.maxOfOrNull { it.x + Drawing.size(scheme, it.id).first + 60f } ?: 190f
            val id = ids.next()
            val m = model(i.gear)
            val s = if (m != null) { ids.next(); Drawing.device(scheme, id, m, x, y) } else Drawing.outside(scheme, id, if (i.gear == Gear.CACHE) Part.CACHE else Part.ANALYZER, x, y, b)
            copy(scheme = s, plant = Mounting.bind(plant, item, id))
        }, id = plant.item(item)?.device)
    }

    /** Back to the shelf: the cables are pulled out and half of the price of the blocks is lost. */
    fun unmount(g: Game, item: Int): Turn {
        val i = g.plant.item(item)?.takeIf { it.room != null } ?: return no(g, Why.NOT_ON_SHELF)
        var now = g
        i.device?.let { d ->
            val blocks = if (g.scheme.device(d) != null) g.scheme.inside(d) else listOfNotNull(g.scheme.block(d))
            blocks.forEach { b -> now.scheme.cablesOf(b.id).forEach { now = disconnect(now, it.id).game } }
            now = now.copy(scheme = if (g.scheme.device(d) != null) Drawing.removeDevice(now.scheme, d) else now.scheme.copy(blocks = now.scheme.blocks.filter { it.id != d }, lines = now.scheme.lines.filter { it.from.block != d && it.to.block != d })).pay(Entry.PURCHASES, -blocks.sumOf { it.part.price } / 2.0)
        }
        return Turn(now.copy(plant = Mounting.unmount(now.plant, item)))
    }

    fun sell(g: Game, item: Int): Turn { val i = g.plant.item(item)?.takeIf { it.room == null } ?: return no(g, Why.IN_USE); return Turn(g.copy(plant = g.plant.copy(items = g.plant.items - i)).pay(Entry.SOLD, -resale(i.gear, i.condition))) }
    fun resale(gear: Gear, condition: Double): Double = gear.price * 0.5 * condition / 100

    /** A new thing of the same kind takes the place of an old one, with its scheme and its cords. */
    fun replace(g: Game, item: Int): Turn {
        val old = g.plant.item(item)?.takeIf { it.room != null } ?: return no(g, Why.GONE)
        val new = g.plant.shelf.firstOrNull { it.gear == old.gear && it.condition > old.condition } ?: return no(g, Why.NOT_ON_SHELF)
        val items = g.plant.items.mapNotNull { when (it.id) { old.id -> null; new.id -> new.copy(room = old.room, unit = old.unit, device = old.device); else -> it } }
        return Turn(Advance.mended(g.copy(plant = g.plant.copy(items = items), people = Staff.cancel(g.people, WorkKind.SERVICE, item)), item))
    }

    fun tidy(g: Game, room: Int): Turn = Mounting.tidy(g.plant, room).let { (p, all) -> if (p == g.plant && !all) no(g, Why.NO_ORGANIZER) else Turn(g.copy(plant = p), if (all) null else Why.NO_ORGANIZER).let { if (it.why == null) it else Turn(g.copy(plant = p)) } }
    fun tidyOne(g: Game, cable: Int, room: Int): Turn = Mounting.tidyOne(g.plant, cable, room)?.let { Turn(g.copy(plant = it)) } ?: no(g, Why.NO_ORGANIZER)

    // ---------- the scheme ----------

    private fun Game.drawn(c: Change, price: Int = 0): Turn = if (c.no != null) no(this, why(c.no!!)) else Turn(copy(scheme = c.scheme).pay(Entry.PURCHASES, price.toDouble()), id = c.id)

    fun addBlock(g: Game, part: Part, device: Int, at: Pair<Float, Float>? = null, isInserted: Boolean = false): Turn {
        if (!g.can(part.price)) return no(g, Why.NO_MONEY)
        val t = g.copy(nextId = g.nextId + 1).drawn(Drawing.add(g.scheme, g.nextId, part, device, g.people.techs, at), part.price)
        if (t.why != null) return no(g, t.why)
        if (!isInserted) return t
        val ids = Ids(t.game.nextId)
        val s = Drawing.insert(t.game.scheme, t.id!!, ids) ?: return t
        return Turn(t.game.copy(scheme = s, nextId = ids.last), id = t.id)
    }
    fun removeBlock(g: Game, block: Int): Turn { val b = g.scheme.block(block) ?: return no(g, Why.GONE); return g.drawn(Drawing.remove(g.scheme, block), -b.part.price / 2) }
    fun move(g: Game, block: Int, x: Float, y: Float): Turn = Turn(g.copy(scheme = Drawing.move(g.scheme, block, x, y)))
    fun moveDevice(g: Game, device: Int, x: Float, y: Float): Turn = Turn(g.copy(scheme = Drawing.moveDevice(g.scheme, device, x, y)))
    fun rename(g: Game, device: Int, name: String): Turn = Turn(g.copy(scheme = Drawing.rename(g.scheme, device, name)))
    fun join(g: Game, a: Pin, b: Pin): Turn = g.copy(nextId = g.nextId + 1).drawn(Drawing.join(g.scheme, g.nextId, a, b)).let { if (it.why != null) no(g, it.why) else it }
    fun cut(g: Game, line: Int): Turn = Turn(g.copy(scheme = Drawing.cut(g.scheme, line)))
    fun set(g: Game, block: Int, setup: Setup): Turn {
        val b = g.scheme.block(block) ?: return no(g, Why.GONE)
        if (setup.isJoined && !b.setup.isJoined && (if (b.part == Part.ROUTES) Tech.BALANCE else Tech.BUNDLE) !in g.people.techs) return no(g, Why.NEED_TECH)
        return Turn(g.copy(scheme = Drawing.set(g.scheme, block, setup)))
    }
    fun raisePrice(b: Block): Int = b.part.price * (b.level + 1) * 2
    fun canRaise(b: Block): Boolean = b.level < 2 && (b.part.speed > 0 || b.part == Part.MAC || b.part == Part.NAT)
    fun raise(g: Game, block: Int): Turn { val b = g.scheme.block(block)?.takeIf(::canRaise) ?: return no(g, Why.FULL); return if (!g.can(raisePrice(b))) no(g, Why.NO_MONEY) else Turn(g.copy(scheme = Drawing.raise(g.scheme, block)).pay(Entry.PURCHASES, raisePrice(b).toDouble())) }

    /** Draws a ready scheme. Blocks the player does not know yet are left out of a saved one. */
    fun apply(g: Game, device: Int, st: Stencil? = null): Turn {
        val d = g.scheme.device(device) ?: return no(g, Why.GONE)
        val stencil = st ?: Drawing.usual(d.model)
        if (stencil.parts.any { p -> p.part.tech.let { it != null && it !in g.people.techs } }) return no(g, Why.NEED_TECH)
        if (stencil.parts.size - 1 > d.model.slots) return no(g, Why.FULL)
        val price = Drawing.priceOf(stencil, g.scheme, device)
        if (!g.can(price)) return no(g, Why.NO_MONEY)
        return Turn(routed(g.numbered { ids -> copy(scheme = Drawing.apply(scheme, device, stencil, ids)) }.pay(Entry.PURCHASES, price.toDouble())))
    }
    fun save(g: Game, device: Int, name: String): Turn = if (name.isBlank()) no(g, Why.GONE) else Turn(g.copy(scheme = Drawing.save(g.scheme, device, name)))

    // ---------- cables ----------

    private fun roomOf(g: Game, b: Block): Room? = g.plant.room(g.plant.ofDevice(b.device ?: b.id)?.room)
    private fun buildingOf(g: Game, b: Block): Int? = when (b.part) { Part.HOME -> b.ref; Part.NEIGHBOUR -> g.peering.deal(b.id)?.building; else -> roomOf(g, b)?.building }

    /** How a cable would go and what it costs: shown before the player agrees. [streets] is empty inside a building. */
    class Route(val lanes: Int, val streets: List<Street>, val meters: Int, val reel: Reel, val price: Int, val hours: Double, val isFast: Boolean, val why: Why? = null)

    /** [avoid] are streets the cable must not use, so that two ways do not lie in one ditch. */
    fun route(g: Game, a: Int, b: Int, isDuct: Boolean = true, avoid: Set<Int> = emptySet(), isFast: Boolean = false): Route {
        val s = g.scheme
        fun bad(w: Why) = Route(0, emptyList(), 0, Reel.COPPER, 0, 0.0, false, w)
        val (x, y) = (s.block(a) ?: return bad(Why.GONE)) to (s.block(b) ?: return bad(Why.GONE))
        if (!x.part.hasJacks || !y.part.hasJacks) return bad(Why.NO_JACK)
        if (x.device == null && y.device == null) return bad(Why.KIND)
        if (g.trial != null) {
            val people = listOf(x, y).firstOrNull { it.part == Part.HOME }?.let { Look.people(g, it) }
            val own = listOf(x, y).filter { it.device != null }
            if (own.any { s.freePorts(it.device!!) <= 0 }) return bad(Why.NO_PORTS)
            return Route(people ?: 1, emptyList(), 2, Reel.COPPER, 0, 0.0, isFast)
        }
        val (p, q) = (buildingOf(g, x) ?: return bad(Why.NO_PLACE)) to (buildingOf(g, y) ?: return bad(Why.NO_PLACE))
        val home = listOf(x, y).firstOrNull { it.part == Part.HOME }
        val device = if (x.device != null) x else y
        val free = s.freePorts(device.device!!)
        if (home != null) {
            if (p != q) return bad(Why.OTHER_BUILDING)
            val room = roomOf(g, device)
            val seats = Look.seats(g, home, room?.id)
            val left = seats - s.cablesOf(home.id).filter { c -> s.block(c.other(home.id))?.let { roomOf(g, it)?.id } == room?.id }.sumOf { it.lanes }
            if (left <= 0) return bad(Why.NOT_WIRED)
            val lanes = if (s.device(device.device)!!.model == Model.OLT) left else minOf(left, free)
            return if (lanes <= 0) bad(Why.NO_PORTS) else Route(lanes, emptyList(), 2, Reel.COPPER, 0, 0.0, false)
        }
        if (free <= 0 || y.device != null && s.freePorts(y.device!!) <= 0) return bad(Why.NO_PORTS)
        if (listOf(x, y).any { it.part == Part.NEIGHBOUR }) return if (p != q) bad(Why.OTHER_BUILDING) else Route(1, emptyList(), 3, Reel.SINGLE, 0, 0.0, isFast)
        val (r, t) = roomOf(g, x)!! to roomOf(g, y)!!
        if (r.id == t.id) return Route(1, emptyList(), 2, Reel.COPPER, 0, 0.0, isFast)
        if (p == q) {
            val zones = Look.zones(g.city.building(p)!!)
            fun at(m: Room) = zones.firstOrNull { it.index == m.zone }?.at ?: 0
            val meters = kotlin.math.abs(at(r) - at(t)) + 15
            val reel = if (Mounting.fits(Reel.COPPER, meters)) Reel.COPPER else Reel.MULTI
            return Route(1, emptyList(), meters, reel, (meters * reel.meter).toInt() + 2, 0.5, isFast, if (reel.isGlass && !hasModules(g, isFast)) Why.NO_MODULE else null)
        }
        val way = g.city.map.way(g.city.building(p)!!.crossing, g.city.building(q)!!.crossing, avoid) ?: return bad(Why.NO_WAY)
        // Two buildings at one crossing still need a cable over the yard.
        val streets = way.ifEmpty { listOf(g.city.map.streetsAt(g.city.building(p)!!.crossing).first()) }
        val meters = if (way.isEmpty()) 60 else way.sumOf { it.meters } + 40
        val price = Mounting.streetPrice(meters, isDuct, streets.any { it.isRail }, Tech.FIBRE in g.people.techs)
        return Route(1, streets, meters, Reel.SINGLE, price, Mounting.streetHours(meters, isDuct), isFast, if (!hasModules(g, isFast)) Why.NO_MODULE else null)
    }
    private fun hasModules(g: Game, isFast: Boolean) = g.plant.shelf.count { it.gear == if (isFast) Gear.SFP10 else Gear.SFP1 } >= 2

    /** The cable can also be a fast one, so the player has to say which. */
    fun hasChoice(g: Game, a: Int, b: Int): Boolean = Tech.TEN_GIG in g.people.techs && listOf(a, b).mapNotNull { g.scheme.block(it) }.let { l -> l.none { it.part == Part.HOME } && l.mapNotNull { g.scheme.device(it.device) }.let { d -> d.isNotEmpty() && d.all { it.model.fastSpeed > 1000 } } }

    /** Joins two things. In a rack it is a cord and works at once, a cable in the street waits for the fitters. */
    fun connect(g: Game, a: Int, b: Int, isDuct: Boolean = true, avoid: Set<Int> = emptySet(), isFast: Boolean = false): Turn {
        val r = route(g, a, b, isDuct, avoid, isFast)
        if (r.why != null) return no(g, r.why)
        if (!g.can(r.price)) return no(g, Why.NO_MONEY)
        val c = Drawing.plug(g.scheme, g.nextId, a, b, r.lanes, isFast)
        if (c.no != null) return no(g, why(c.no!!))
        if (g.trial != null) return Turn(routed(g.copy(scheme = c.scheme, nextId = g.nextId + 1)), id = c.id)
        fun roomFor(id: Int): Room? = g.scheme.block(id)!!.let { x -> roomOf(g, x) }
        val from = roomFor(a) ?: roomFor(b)!!
        val to = roomFor(b) ?: from
        var plant = g.plant
        if (r.reel.isGlass && (from.id != to.id)) plant = Mounting.spend(plant, if (isFast) Gear.SFP10 else Gear.SFP1, 2) ?: return no(g, Why.NO_MODULE)
        val (laid, need) = Mounting.lay(plant, c.id!!, from, to, r.reel, r.meters, r.streets.map { it.id }, isDuct, r.lanes)
        val before = g.scheme.blocks.sumOf { it.setup.statics.size }
        val now = routed(g.copy(scheme = c.scheme, plant = laid, nextId = g.nextId + 1).pay(Entry.PURCHASES, r.price.toDouble()).work(need))
        return Turn(now, id = c.id, news = if (now.scheme.blocks.sumOf { it.setup.statics.size } > before) listOf(News(News.Kind.ROUTE_ADDED)) else emptyList())
    }

    /**
     * A table of routes that knows nothing at all gets a visible row "everything there" as soon as there is a cable
     * to somebody who can carry the traffic. The player sees the row and can take it away.
     */
    private fun routed(g: Game): Game {
        var s = g.scheme
        fun table(d: Int?) = d?.let { s.part(it, Part.ROUTES) }
        repeat(3) {
            s.devices.forEach { d ->
                val t = table(d.id) ?: return@forEach
                if (t.setup.statics.isNotEmpty() || s.inside(d.id).any { it.part == Part.BGP || it.part == Part.DYNAMIC }) return@forEach
                val ports = s.part(d.id, Part.PORTS)!!.id
                // Through switches too: the neighbour may be behind one of them.
                val seen = hashSetOf(ports); val line = ArrayDeque(listOf(ports)); val found = mutableListOf<Block>()
                while (line.isNotEmpty()) { val at = line.removeFirst(); s.cablesOf(at).forEach { c -> val o = s.block(c.other(at)) ?: return@forEach; if (seen.add(o.id)) { found += o; if (o.device != null && table(o.device) == null) line += o.id } } }
                val via = found.firstOrNull { it.part == Part.NEIGHBOUR && g.peering.deal(it.id)?.partner?.knows?.size == com.warfarellen.netops.arena.game.core.Use.entries.size }?.id ?: found.firstNotNullOfOrNull { o -> table(o.device)?.takeIf { it.setup.statics.isNotEmpty() && it.setup.statics.none { st -> st.via == t.id } }?.id }
                if (via != null) s = Drawing.set(s, t.id, t.setup.copy(statics = listOf(Static(via))))
            }
        }
        return g.copy(scheme = s)
    }

    fun disconnect(g: Game, cable: Int): Turn {
        val c = g.scheme.cables.firstOrNull { it.id == cable } ?: return no(g, Why.GONE)
        val l = g.plant.lay(cable)
        var items = g.plant.items
        var next = g.nextId
        // Modules go back to the shelf.
        if (l != null && l.reel.isGlass && l.from != l.to) repeat(2) { items = items + com.warfarellen.netops.arena.game.plant.Item(next++, if (c.speed > 1000) Gear.SFP10 else Gear.SFP1) }
        return Turn(g.copy(scheme = Drawing.unplug(g.scheme, cable), plant = Mounting.remove(g.plant, cable).copy(items = items), people = Staff.cancel(Staff.cancel(Staff.cancel(g.people, WorkKind.STREET, cable), WorkKind.RUN, -cable), WorkKind.SPLICE, cable), nextId = next))
    }

    /** The cable takes as many new sockets as there are free ports. */
    fun widen(g: Game, cable: Int): Turn {
        val c = g.scheme.cables.firstOrNull { it.id == cable } ?: return no(g, Why.GONE)
        val home = listOf(c.a, c.b).mapNotNull { g.scheme.block(it) }.firstOrNull { it.part == Part.HOME } ?: return no(g, Why.KIND)
        val r = route(g, home.id, c.other(home.id))
        if (r.why != null) return no(g, r.why)
        return Turn(g.copy(scheme = Drawing.lanes(g.scheme, cable, c.lanes + r.lanes), plant = Mounting.lanes(g.plant, cable, c.lanes + r.lanes)))
    }

    /** Instruments show whether the cable is healthy. It takes half an hour of the owner. */
    fun inspect(g: Game, cable: Int): Turn {
        val p = Staff.spend(g.people, 0.5) ?: return no(g, Why.NO_HOURS)
        return Turn(g.copy(people = p, plant = Mounting.done(g.plant, WorkKind.SEARCH, cable)).let { if ((g.plant.lay(cable)?.loss ?: 0.0) > 0) it.know(Field.CABLES, 1) else it })
    }
    fun repairPrice(g: Game, cable: Int): Int = g.plant.lay(cable)?.let { if (it.streets.isEmpty()) 8 else if (it.isDuct) 70 else 35 } ?: 0
    fun repair(g: Game, cable: Int): Turn {
        val l = g.plant.lay(cable) ?: return no(g, Why.GONE)
        if (!l.isTorn && !(l.isFound && l.loss > 0)) return no(g, Why.FIXED)
        if (g.people.works.any { it.kind == WorkKind.SPLICE && it.target == cable }) return no(g, Why.BUSY)
        if (!g.can(repairPrice(g, cable))) return no(g, Why.NO_MONEY)
        return Turn(g.pay(Entry.WORKS, repairPrice(g, cable).toDouble()).work(Need(WorkKind.SPLICE, cable, g.plant.room(l.from)?.building ?: 0, Mounting.spliceHours(l)), true))
    }
    fun servicePrice(gear: Gear): Int = (gear.price * 0.12).toInt() + 5
    fun service(g: Game, item: Int): Turn {
        val i = g.plant.item(item)?.takeIf { it.room != null && it.gear.life > 0 } ?: return no(g, Why.GONE)
        if (g.people.works.any { it.kind == WorkKind.SERVICE && it.target == item }) return no(g, Why.BUSY)
        if (!g.can(servicePrice(i.gear))) return no(g, Why.NO_MONEY)
        return Turn(g.pay(Entry.WORKS, servicePrice(i.gear).toDouble()).work(Need(WorkKind.SERVICE, item, g.plant.room(i.room)!!.building, 1.0), i.isBroken))
    }

    // ---------- neighbours ----------

    fun entry(p: Partner, mbps: Int): Int = p.entry + if (mbps > p.sizes.first()) 20 * (p.sizes.indexOf(mbps)) else 0
    fun sign(g: Game, p: Partner, building: Int, mbps: Int): Turn {
        val b = g.city.building(building) ?: return no(g, Why.GONE)
        if (p.isInCenter && b.kind != Kind.CENTER) return no(g, Why.OTHER_BUILDING)
        if (g.plant.roomsOf(building).isEmpty()) return no(g, Why.NO_PLACE)
        if (p.needsOwn && Tech.BGP !in g.people.techs) return no(g, Why.NEED_TECH)
        if (g.peering.deals.any { it.partner == p && it.building == building }) return no(g, Why.TWICE)
        if (!g.can(entry(p, mbps))) return no(g, Why.NO_MONEY)
        return Turn(g.numbered { ids ->
            val id = ids.next()
            val home = scheme.blocks.firstOrNull { it.part == Part.HOME && it.ref == building }
            val devices = plant.items.filter { it.device != null && plant.room(it.room)?.building == building }.mapNotNull { scheme.device(it.device) }
            val others = scheme.blocks.filter { it.part == Part.NEIGHBOUR }
            // Right of the devices of the building; a beginner has nothing there yet, so some room is left.
            val x = maxOf(devices.maxOfOrNull { it.x + Drawing.size(scheme, it.id).first + 50f } ?: 620f, 620f)
            var y = devices.minOfOrNull { it.y } ?: home?.y ?: others.maxOfOrNull { it.y + 110f } ?: 0f
            while (others.any { kotlin.math.abs(it.x - x) < 130 && kotlin.math.abs(it.y - y) < 100 }) y += 110f
            copy(peering = Meetings.sign(peering, id, p, building, mbps, time), scheme = Drawing.outside(scheme, id, Part.NEIGHBOUR, x, y, building))
        }.pay(Entry.PURCHASES, entry(p, mbps).toDouble()), id = g.nextId)
    }
    fun resize(g: Game, deal: Int, mbps: Int): Turn = if (!g.can(20)) no(g, Why.NO_MONEY) else Turn(g.copy(peering = Meetings.resize(g.peering, deal, mbps)).pay(Entry.PURCHASES, 20.0))
    /** Takes a neighbour away for a moment to see whether the network lives without it. */
    fun probe(g: Game, deal: Int): Turn = if (g.peering.deal(deal) == null) no(g, Why.GONE) else Turn(g.copy(peering = Meetings.fail(g.peering, deal, g.time + PROBE)))
    const val PROBE = 20_000L
    fun end(g: Game, deal: Int): Turn {
        val now = g.scheme.cablesOf(deal).fold(g) { x, c -> disconnect(x, c.id).game }
        return Turn(now.copy(peering = Meetings.end(now.peering, deal), raids = now.raids.filter { it.exit != deal }, scheme = now.scheme.copy(blocks = now.scheme.blocks.filter { it.id != deal }.map { b -> b.copy(setup = b.setup.copy(statics = b.setup.statics.filter { it.via != deal }, prefers = b.setup.prefers - deal)) }, lines = now.scheme.lines.filter { it.to.block != deal })))
    }

    // ---------- people, money, knowledge ----------

    fun tariff(g: Game, value: Double): Turn = Turn(g.copy(economy = Ledger.tariff(g.economy, value)))
    fun borrow(g: Game, sum: Double): Turn = Ledger.borrow(g.economy, sum)?.let { Turn(g.copy(economy = it)) } ?: no(g, Why.LIMIT)
    fun repay(g: Game, sum: Double): Turn = Ledger.repay(g.economy, sum)?.let { Turn(g.copy(economy = it)) } ?: no(g, Why.NO_MONEY)

    const val AD = 30
    /** An advertisement and an hour of calls. Somebody answers almost always. */
    fun recruit(g: Game, dept: Dept): Turn {
        if (g.people.candidates.size >= 4) return no(g, Why.FULL)
        if (!g.can(AD)) return no(g, Why.NO_MONEY)
        val p = Staff.spend(g.people, 1.0) ?: return no(g, Why.NO_HOURS)
        val (dice, r) = g.dice.roll()
        val c = Staff.candidate(p, r, g.time, dept) ?: return no(g, Why.FULL)
        return Turn(g.copy(people = p.copy(candidates = p.candidates + c), dice = dice).pay(Entry.OTHER, AD.toDouble()))
    }
    fun hire(g: Game, face: Int): Turn {
        val c = g.people.candidates.firstOrNull { it.face == face } ?: return no(g, Why.GONE)
        if (!g.can(c.salary)) return no(g, Why.NO_MONEY)
        return Turn(g.copy(people = Staff.assign(Staff.hire(g.people, g.nextId, face, g.time)!!, g.time), nextId = g.nextId + 1))
    }
    fun refuse(g: Game, face: Int): Turn = Turn(g.copy(people = Staff.refuse(g.people, face)))
    fun dismiss(g: Game, worker: Int): Turn { val w = g.people.worker(worker) ?: return no(g, Why.GONE); return if (!g.can(w.salary * 2)) no(g, Why.NO_MONEY) else Turn(g.pay(Entry.WAGES, w.salary * 2.0).copy(people = Staff.assign(Staff.dismiss(g.people, worker), g.time))) }
    fun transfer(g: Game, worker: Int, dept: Dept): Turn = Turn(g.copy(people = Staff.assign(Staff.move(g.people, worker, dept), g.time)))
    fun raiseSalary(g: Game, worker: Int): Turn = Turn(g.copy(people = Staff.raise(g.people, worker, 15)))
    fun lead(g: Game, worker: Int): Turn = Staff.lead(g.people, worker)?.let { Turn(g.copy(people = it)) } ?: no(g, Why.NEEDS)
    fun takeOver(g: Game, work: Int): Turn = Staff.takeOver(g.people, work, g.time)?.let { Turn(g.copy(people = it)) } ?: no(g, Why.BUSY)

    fun shelfNames(g: Game): Set<String> = g.plant.shelf.map { it.gear.name }.toSet()
    fun study(g: Game, t: Tech): Turn {
        val lacks = Staff.lacks(g.people, t, shelfNames(g))
        if (lacks.isNotEmpty()) return no(g, if (Staff.Lacks.BUSY in lacks) Why.BUSY else Why.NEEDS)
        val price = Recipe.of(t).price
        return if (!g.can(price)) no(g, Why.NO_MONEY) else Turn(g.pay(Entry.TRAINING, price.toDouble()).copy(people = Staff.begin(g.people, t)))
    }

    fun canSit(g: Game): Boolean = Exam.isReady(g.people) && g.can(Exam.price(g.people.grade + 1)) && g.people.hours >= 2
    /** The result of an examination. The fee is paid in any case. */
    fun sat(g: Game, right: Int): Turn {
        if (!canSit(g)) return no(g, Why.NEEDS)
        val now = g.pay(Entry.TRAINING, Exam.price(g.people.grade + 1).toDouble()).copy(people = Staff.spend(g.people, 2.0)!!)
        return Turn(if (right >= Exam.TO_PASS) now.copy(people = now.people.copy(grade = now.people.grade + 1), events = now.events.copy(fame = (now.events.fame + 4).coerceAtMost(100))) else now)
    }

    /** An experiment on the bench has been done: experience, and a shorter way for its technology. */
    fun passed(g: Game, e: Exercise, hints: Int): Turn {
        val worth = Teacher.worth(g.learning, e, hints)
        val now = if (worth > 0) g.know(e.field, worth) else g
        return Turn(now.copy(learning = Teacher.pass(now.learning, e), people = e.tech?.takeIf { hints < 3 }?.let { Staff.tried(now.people, it) } ?: now.people))
    }
    fun silence(g: Game, isSilent: Boolean): Turn = Turn(g.copy(learning = g.learning.copy(isSilent = isSilent)))
}

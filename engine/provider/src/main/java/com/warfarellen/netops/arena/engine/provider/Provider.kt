package com.warfarellen.netops.arena.engine.provider

import kotlin.random.Random

/** Why an action of the player cannot be done. */
enum class Problem {
    NO_MONEY, NO_POINTS, NO_SPACE, NOT_STUDIED, OUTSIDE, SAME_WAY, NEEDS_PORTS, INSIDE_ONLY, ONE_LINK, ONE_EXIT, MAX_LEVEL, OVERLAP, LAST_PLACE, TOO_FEW, CLIENT_LIMIT, GONE
}

/** Something the player should hear about. */
data class News(val kind: Kind, val block: Int = 0, val reason: Reason? = null, val event: Event? = null, val order: Order? = null) {
    enum class Kind { EVENT, EVENT_OVER, ORDER_DONE, FIXED, LEAVING, BROKE }
}

data class Turn(val world: World, val problem: Problem? = null, val news: List<News> = emptyList())

/** What a closed app has earned. */
data class Away(val seconds: Long, val counted: Long, val money: Double, val points: Double)

/** Rules of the game. Every function takes the world as it is and returns a new one, or the same one with the reason why not. */
object Provider {
    const val START_MONEY = 260.0
    const val REFUND = 0.6
    const val AWAY_LIMIT = 8 * 3600L
    private const val MAX_BLUEPRINTS = 30
    const val NEW_CITY = 60_000.0

    fun newGame(seed: Long, wall: Long, cabinet: String): World = openFirst(World(money = START_MONEY, seed = seed, lastWall = wall), cabinet)

    private fun openFirst(w: World, cabinet: String): World = addPlace(w, Place(w.nextId, PlaceKind.CABINET, cabinet, 0f, 0f))

    private fun no(w: World, p: Problem) = Turn(w, p)
    private fun isSite(w: World, place: Int) = w.place(place)?.kind == PlaceKind.CLIENT
    private fun World.edited() = copy(edits = edits + 1)

    // ---------------------------------------------------------------- places

    private fun addPlace(world: World, p: Place): World {
        var id = world.nextId + 1
        val blocks = p.kind.segments.mapIndexed { i, s -> Block(id + i, BlockType.SUBSCRIBERS, p.id, p.x + 30, p.y + 80 + i * 190, segment = s) }
        id += blocks.size
        val groups = blocks.map { Group(it.id, marketOf(p, it.segment) * if (world.places.isEmpty()) 0.3 else 0.25) }
        return world.copy(places = world.places + p, blocks = world.blocks + blocks, groups = world.groups + groups, nextId = id)
    }

    fun marketOf(p: Place, s: Segment?): Double = p.market * if (s == Segment.OFFICE) 0.6 else 1.0

    private fun overlaps(w: World, p: Place) = w.places.any { o -> o.id != p.id && p.x < o.x + o.width + GAP && o.x < p.x + p.width + GAP && p.y < o.y + o.height + GAP && o.y < p.y + p.height + GAP }

    /** The next point of a kind costs more than the one before, as good floors in a city end. */
    fun priceOfPlace(w: World, kind: PlaceKind): Double = kind.price * Math.pow(1.35, w.places.count { it.kind == kind }.toDouble() - if (kind == PlaceKind.CABINET) 1 else 0) * w.city.rent

    /** The nearest spot that is free now and leaves the points around room to grow. */
    private fun freeSpot(world: World, p: Place): Place {
        fun roomy(x: Place) = if (x.kind == PlaceKind.CLIENT) x else x.copy(level = maxOf(x.level, ROOMY))
        val w = world.copy(places = world.places.map(::roomy))
        fun overlaps(w: World, x: Place) = this.overlaps(w, roomy(x))
        if (!overlaps(w, p)) return p
        for (r in 1..40) for (dy in -r..r) for (dx in -r..r) {
            if (maxOf(Math.abs(dx), Math.abs(dy)) != r) continue
            val q = p.copy(x = p.x + dx * 340f, y = p.y + dy * 260f)
            if (!overlaps(w, q)) return q
        }
        return p
    }

    fun openPlace(w: World, kind: PlaceKind, name: String, x: Float, y: Float): Turn {
        val price = priceOfPlace(w, kind)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(addPlace(w.copy(money = w.money - price), freeSpot(w, Place(w.nextId, kind, name, x, y))).edited())
    }

    /** Closes a point: its rent ends and a part of the price of its blocks comes back. */
    fun closePlace(w: World, place: Int): Turn {
        if (w.place(place) == null) return no(w, Problem.GONE)
        if (w.places.count { it.kind != PlaceKind.CLIENT } <= 1 && !isSite(w, place)) return no(w, Problem.LAST_PLACE)
        val own = w.blocks.filter { it.place == place }
        val ids = own.map { it.id }.toSet()
        val back = if (isSite(w, place)) 0.0 else own.sumOf { refundOf(it) }
        return Turn(w.copy(
            money = w.money + back, places = w.places.filter { it.id != place }, blocks = w.blocks - own.toSet(), groups = w.groups.filter { it.block !in ids },
            wires = w.wires.filter { it.a.block !in ids && it.b.block !in ids }, devices = w.devices.filter { it.place != place }, troubles = w.troubles.filter { it.block !in ids },
            events = w.events.filter { it.target !in ids && it.target != place }, orders = w.orders.mapNotNull { o -> if (o.place != place) o else null }
        ).edited())
    }

    fun upgradePlace(w: World, place: Int): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        if (p.level >= Place.MAX_LEVEL || p.kind == PlaceKind.CLIENT) return no(w, Problem.MAX_LEVEL)
        if (w.money < p.priceOfNext) return no(w, Problem.NO_MONEY)
        val q = p.copy(level = p.level + 1)
        if (overlaps(w, q)) return no(w, Problem.OVERLAP)
        return Turn(w.copy(money = w.money - p.priceOfNext, places = w.places.map { if (it.id == place) q else it }))
    }

    /** Moves the point with everything in it. */
    fun movePlace(w: World, place: Int, x: Float, y: Float): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        val q = p.copy(x = x, y = y)
        if (overlaps(w, q)) return no(w, Problem.OVERLAP)
        val dx = x - p.x
        val dy = y - p.y
        return Turn(w.copy(
            places = w.places.map { if (it.id == place) q else it }, blocks = w.blocks.map { if (it.place == place) it.copy(x = it.x + dx, y = it.y + dy) else it },
            devices = w.devices.map { if (it.place == place) it.copy(x = it.x + dx, y = it.y + dy) else it }
        ))
    }

    fun renamePlace(w: World, place: Int, name: String): Turn = Turn(w.copy(places = w.places.map { if (it.id == place) it.copy(name = name.trim().take(40).ifEmpty { it.name }) else it }))

    // ---------------------------------------------------------------- blocks

    private fun refundOf(b: Block) = (0 until b.level).sumOf { b.type.priceAt(it) } * REFUND

    fun refund(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else refundOf(b)

    /** Keeps a block inside its point. */
    private fun clamp(p: Place, x: Float, y: Float, height: Float): Pair<Float, Float> =
        x.coerceIn(p.x + 8, maxOf(p.x + 8, p.x + p.width - Shape.WIDTH - 8)) to y.coerceIn(p.y + 52, maxOf(p.y + 52, p.y + p.height - height - 8))

    /** A spot near ([x], [y]) in the point that no block covers. */
    fun spot(w: World, place: Int, type: BlockType, x: Float, y: Float): Pair<Float, Float> {
        val p = w.place(place) ?: return x to y
        val h = Shape.height(type)
        val others = w.blocks.filter { it.place == place && it.device == null }
        fun isFree(c: Pair<Float, Float>) = others.none { o -> c.first < o.x + Shape.WIDTH + 12 && o.x < c.first + Shape.WIDTH + 12 && c.second < o.y + Shape.height(o.type) + 12 && o.y < c.second + h + 12 }
        val start = clamp(p, x, y, h)
        if (isFree(start)) return start
        return (0..14).flatMap { i -> (0..10).map { j -> clamp(p, p.x + 20 + i * 80, p.y + 60 + j * 60, h) } }.filter(::isFree)
            .minByOrNull { Math.hypot((it.first - start.first).toDouble(), (it.second - start.second).toDouble()) } ?: start
    }

    fun build(w: World, type: BlockType, place: Int, x: Float, y: Float): Turn {
        val p = w.place(place) ?: return no(w, Problem.OUTSIDE)
        if (type.isOwnedByPlace || type == BlockType.INTERNET && isSite(w, place)) return no(w, Problem.CLIENT_LIMIT)
        if (!w.has(type.research) && !isSite(w, place)) return no(w, Problem.NOT_STUDIED)
        if (w.used(place) >= slotsOf(w, p)) return no(w, Problem.NO_SPACE)
        val price = if (isSite(w, place)) 0.0 else type.priceAt(0)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val (bx, by) = spot(w, place, type, x, y)
        return Turn(w.copy(money = w.money - price, blocks = w.blocks + Block(w.nextId, type, place, bx, by), nextId = w.nextId + 1).edited())
    }

    fun slotsOf(w: World, p: Place): Int = if (p.kind == PlaceKind.CLIENT) w.orders.firstOrNull { it.place == p.id }?.site?.slots?.plus(1) ?: p.slots else p.slots

    fun move(w: World, positions: Map<Int, Pair<Float, Float>>): Turn = Turn(w.copy(blocks = w.blocks.map { b ->
        val to = positions[b.id] ?: return@map b
        val p = w.place(b.place) ?: return@map b
        clamp(p, to.first, to.second, Shape.height(b.type)).let { b.copy(x = it.first, y = it.second) }
    }))

    fun remove(w: World, ids: Set<Int>): Turn {
        val gone = w.blocks.filter { it.id in ids && !it.type.isOwnedByPlace && !(it.type == BlockType.INTERNET && isSite(w, it.place)) }
        if (gone.isEmpty()) return no(w, Problem.GONE)
        val set = gone.map { it.id }.toSet()
        val blocks = w.blocks.filter { it.id !in set }
        return Turn(w.copy(
            money = w.money + gone.sumOf { refund(w, it) }, blocks = blocks, wires = w.wires.filter { it.a.block !in set && it.b.block !in set },
            devices = w.devices.filter { d -> blocks.any { it.device == d.id } }
        ).edited())
    }

    fun upgradePrice(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else b.type.priceAt(b.level)

    fun upgrade(w: World, id: Int): Turn {
        val b = w.block(id) ?: return no(w, Problem.GONE)
        if (b.type.speed <= 0 || b.level >= BlockType.MAX_LEVEL) return no(w, Problem.MAX_LEVEL)
        if (isSite(w, b.place)) {
            val limit = w.orders.firstOrNull { it.place == b.place }?.site?.blockLevel ?: 1
            if (b.type == BlockType.INTERNET || b.level >= limit) return no(w, Problem.CLIENT_LIMIT)
        }
        val price = upgradePrice(w, b)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, blocks = w.blocks.map { if (it.id == id) it.copy(level = it.level + 1) else it }).edited())
    }

    fun set(w: World, id: Int, setup: Setup): Turn = Turn(w.copy(blocks = w.blocks.map { if (it.id == id) it.copy(setup = setup) else it }).edited())

    // ---------------------------------------------------------------- wires

    /** Whether the two sockets fit each other. Null when they do. */
    fun fits(w: World, a: End, b: End): Problem? {
        val x = w.block(a.block) ?: return Problem.GONE
        val y = w.block(b.block) ?: return Problem.GONE
        val s = x.type.socket(a.socket) ?: return Problem.GONE
        val t = y.type.socket(b.socket) ?: return Problem.GONE
        if (x.id == y.id) return Problem.SAME_WAY
        if (s.way == Way.LINE || t.way == Way.LINE) {
            if (s.way != t.way) return Problem.SAME_WAY
            if (x.type != BlockType.PORTS && y.type != BlockType.PORTS) return Problem.NEEDS_PORTS
            if (x.place != y.place && (x.type != BlockType.PORTS || y.type != BlockType.PORTS)) return Problem.INSIDE_ONLY
            if (x.place != y.place && (isSite(w, x.place) || isSite(w, y.place))) return Problem.INSIDE_ONLY
            return null
        }
        if (s.way == t.way) return Problem.SAME_WAY
        return if (x.place != y.place) Problem.INSIDE_ONLY else null
    }

    /** Joins two sockets in any order. A wire that stood in an outlet or a jack gives way. [link] is for a cable between two points. */
    fun join(w: World, from: End, to: End, link: Link = Link.LEASED): Turn {
        fits(w, from, to)?.let { return no(w, it) }
        val x = w.block(from.block)!!
        val y = w.block(to.block)!!
        val isLine = x.type.socket(from.socket)!!.way == Way.LINE
        val (a, b) = if (isLine || x.type.socket(from.socket)!!.way == Way.OUT) from to to else to to from
        val isFar = x.place != y.place
        val kind = if (!isFar) Link.LOCAL else link.takeIf { it != Link.LOCAL } ?: Link.LEASED
        if (kind == Link.FIBRE && Research.FIBRE !in w.research) return no(w, Problem.NOT_STUDIED)
        val price = Money.linkPrice(w, x.place, y.place, kind)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val stays = w.wires.filter { o -> if (isLine) listOf(a, b).none { o.a == it || o.b == it } else o.a != a }
        return Turn(w.copy(money = w.money - price, wires = stays + Wire(w.nextId, a, b, kind), nextId = w.nextId + 1).edited())
    }

    fun cut(w: World, wire: Int): Turn = Turn(w.copy(wires = w.wires.filter { it.id != wire }).edited())

    fun upgradeWirePrice(w: World, x: Wire): Double = Money.linkPrice(w, w.block(x.a.block)?.place ?: 0, w.block(x.b.block)?.place ?: 0, x.link, x.level + 1)

    fun upgradeWire(w: World, wire: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire && it.link != Link.LOCAL } ?: return no(w, Problem.GONE)
        val price = upgradeWirePrice(w, x)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, wires = w.wires.map { if (it.id == wire) it.copy(level = it.level + 1) else it }).edited())
    }

    // ---------------------------------------------------------------- own devices and saved schemes

    /** Folds blocks of one point into an own device. */
    fun fold(w: World, ids: Set<Int>, name: String): Turn {
        val own = w.blocks.filter { it.id in ids && !it.type.isOwnedByPlace && it.type != BlockType.INTERNET }
        if (own.size < 2) return no(w, Problem.TOO_FEW)
        val place = own.first().place
        if (own.any { it.place != place }) return no(w, Problem.INSIDE_ONLY)
        val set = own.map { it.id }.toSet()
        val d = Device(w.nextId, name, place, own.minOf { it.x }, own.minOf { it.y })
        val blocks = w.blocks.map { if (it.id in set) it.copy(device = d.id) else it }
        return Turn(w.copy(devices = w.devices.filter { o -> blocks.any { it.device == o.id } } + d, blocks = blocks, nextId = w.nextId + 1))
    }

    fun unfold(w: World, device: Int): Turn = Turn(w.copy(devices = w.devices.filter { it.id != device }, blocks = w.blocks.map { if (it.device == device) it.copy(device = null) else it }))

    fun renameDevice(w: World, device: Int, name: String): Turn = Turn(w.copy(devices = w.devices.map { if (it.id == device) it.copy(name = name.trim().take(40).ifEmpty { it.name }) else it }))

    fun moveDevice(w: World, device: Int, x: Float, y: Float): Turn {
        val d = w.devices.firstOrNull { it.id == device } ?: return no(w, Problem.GONE)
        val p = w.place(d.place) ?: return no(w, Problem.GONE)
        val (nx, ny) = clamp(p, x, y, 120f)
        return Turn(w.copy(devices = w.devices.map { if (it.id == device) it.copy(x = nx, y = ny) else it }))
    }

    /** The blocks with the wires between them, without subscribers and links to the outside. Settings that name jacks are kept: the jacks are inside. */
    private fun schemeOf(w: World, ids: Set<Int>, name: String): Blueprint? {
        val own = w.blocks.filter { it.id in ids && !it.type.isOwnedByPlace && it.type != BlockType.INTERNET }
        if (own.isEmpty() || own.any { it.place != own.first().place }) return null
        val set = own.map { it.id }.toSet()
        val x = own.minOf { it.x }
        val y = own.minOf { it.y }
        return Blueprint(name, own.map { it.copy(x = it.x - x, y = it.y - y, place = 0, device = null, setup = it.setup.copy(routes = emptyMap())) }, w.wires.filter { it.a.block in set && it.b.block in set && it.link == Link.LOCAL })
    }

    fun save(w: World, ids: Set<Int>, name: String): Turn {
        val scheme = schemeOf(w, ids, name) ?: return no(w, Problem.TOO_FEW)
        return Turn(w.copy(blueprints = (w.blueprints.filter { it.name != name } + scheme).takeLast(MAX_BLUEPRINTS)))
    }

    fun forget(w: World, name: String): Turn = Turn(w.copy(blueprints = w.blueprints.filter { it.name != name }))

    fun copyOf(w: World, ids: Set<Int>, place: Int, x: Float, y: Float): Turn = schemeOf(w, ids, "")?.let { stamp(w, it, place, x, y, isFolded = false) } ?: no(w, Problem.TOO_FEW)

    /** Builds a saved scheme with all its wires. */
    fun stamp(w: World, scheme: Blueprint, place: Int, x: Float, y: Float, isFolded: Boolean): Turn {
        val p = w.place(place) ?: return no(w, Problem.OUTSIDE)
        if (!isSite(w, place) && scheme.blocks.any { !w.has(it.type.research) }) return no(w, Problem.NOT_STUDIED)
        if (w.used(place) + scheme.blocks.size > slotsOf(w, p)) return no(w, Problem.NO_SPACE)
        val price = if (isSite(w, place)) 0.0 else scheme.price
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val limit = if (isSite(w, place)) w.orders.firstOrNull { it.place == place }?.site?.blockLevel ?: 1 else Int.MAX_VALUE
        var id = w.nextId
        val ids = scheme.blocks.associate { it.id to id++ }
        fun jack(ref: String) = ids[ref.substringBefore(':').toIntOrNull()]?.let { "$it:${ref.substringAfter(':')}" }
        val blocks = scheme.blocks.map { b ->
            val (bx, by) = clamp(p, x + b.x, y + b.y, Shape.height(b.type))
            b.copy(id = ids.getValue(b.id), place = place, x = bx, y = by, level = b.level.coerceAtMost(limit), setup = b.setup.copy(vlans = b.setup.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap()))
        }
        val wires = scheme.wires.map { Wire(id++, it.a.copy(block = ids.getValue(it.a.block)), it.b.copy(block = ids.getValue(it.b.block))) }
        val next = w.copy(money = w.money - price, blocks = w.blocks + blocks, wires = w.wires + wires, nextId = id).edited()
        return if (isFolded && blocks.size > 1) fold(next, blocks.map { it.id }.toSet(), scheme.name) else Turn(next)
    }

    // ---------------------------------------------------------------- research, orders, city

    fun study(w: World, r: Research): Turn = when {
        r in w.research -> no(w, Problem.GONE)
        r.before?.let { it !in w.research } == true -> no(w, Problem.NOT_STUDIED)
        w.points < r.cost -> no(w, Problem.NO_POINTS)
        else -> Turn(w.copy(points = w.points - r.cost, research = w.research + r))
    }

    /** Opens the site of a client: its place appears on the canvas. */
    fun take(w: World, order: Int, name: String, x: Float, y: Float): Turn {
        val o = w.orders.firstOrNull { it.id == order && it.site != null && it.place == null } ?: return no(w, Problem.GONE)
        if (w.orders.any { it.place != null }) return no(w, Problem.CLIENT_LIMIT)
        val site = o.site!!
        val p = freeSpot(w, Place(w.nextId, PlaceKind.CLIENT, name, x, y))
        val next = w.copy(places = w.places + p, nextId = w.nextId + 1, orders = w.orders.map { if (it.id == order) it.copy(place = p.id) else it })
        return Turn(Orders.furnish(next, p.id, site).edited())
    }

    fun drop(w: World, order: Int): Turn {
        val o = w.orders.firstOrNull { it.id == order } ?: return no(w, Problem.GONE)
        val closed = o.place?.let { closePlace(w, it).world } ?: w
        return Turn(closed.copy(orders = closed.orders.filter { it.id != order }))
    }

    fun offer(w: World, o: Order): World = w.copy(orders = w.orders + o.copy(id = w.nextId), nextId = w.nextId + 1)

    fun starsFor(w: World): Int = Math.floor(Math.sqrt(w.earned / 15_000)).toInt()

    /** Begins in a new city: money and the network stay behind, stars, saved schemes and finished research go along. */
    fun newCity(w: World, city: City, cabinet: String): Turn {
        if (w.earned < NEW_CITY) return no(w, Problem.NO_MONEY)
        val fresh = World(
            money = START_MONEY * (1 + w.stars + starsFor(w)), points = 30.0, research = w.research.filter { it.before == null }.toSet(), blueprints = w.blueprints,
            city = city, stars = w.stars + starsFor(w), cities = w.cities + 1, seed = w.seed * 31 + 7, lastWall = w.lastWall, ordersDone = w.ordersDone
        )
        return Turn(openFirst(fresh, cabinet))
    }

    // ---------------------------------------------------------------- time

    /** One second of work. [report] is what the network does now, see [Engine.run]. */
    fun tick(w: World, report: Report, wall: Long = w.lastWall + 1000): Turn {
        val news = mutableListOf<News>()
        val sites = w.places.filter { it.kind == PlaceKind.CLIENT }.map { it.id }.toSet()
        val services = w.blocks.filter { it.type == BlockType.SUBSCRIBERS }.associateWith { Service.of(w, report, it) }
        val money = Money.of(w, report)
        val time = w.time + 1

        val groups = w.groups.map { g ->
            val (b, s) = services.entries.firstOrNull { it.key.id == g.block } ?: return@map g
            if (b.place in sites || w.earned <= 0 && s.quality < 0.5) return@map g
            val market = marketOf(w.place(b.place) ?: return@map g, b.segment)
            val patience = if (b.segment == Segment.FLATS) 0.03 else 0.06
            val mood = (g.mood + (s.quality - g.mood) * patience).coerceIn(0.0, 1.0)
            val count = when {
                mood > 0.7 -> g.count + market * 0.006 * (mood - 0.6) / 0.4
                mood < 0.5 -> g.count - g.count * 0.012 * (0.6 - mood) / 0.6
                else -> g.count
            }.coerceIn(minOf(g.count, market * 0.1), maxOf(g.count, market))
            if (mood < 0.5 && g.mood >= 0.5) news += News(News.Kind.LEAVING, g.block, s.worst?.reason)
            g.copy(count = count, mood = mood)
        }

        // A long breakdown that ends after the player has changed the scheme is a repair.
        val isCalm = w.events.none { it.kind != EventKind.VIRAL && it.from <= w.time && it.until != Long.MAX_VALUE }
        val troubles = services.filter { it.key.place !in sites }.mapNotNull { (b, s) ->
            val old = w.troubles.firstOrNull { it.block == b.id }
            when {
                old != null && s.quality > 0.85 -> {
                    if (w.edits > old.editsAt && time - old.since >= 15 && isCalm) news += News(News.Kind.FIXED, b.id, old.reason)
                    null
                }
                old != null -> old
                s.quality < 0.65 && s.worst != null && isCalm -> Trouble(b.id, s.worst.reason, time, w.edits)
                else -> null
            }
        }

        val studied = w.blocks.filter { it.type == BlockType.ANALYZER && it.place !in sites }.sumOf { b ->
            val kinds = report.notes[b.id].orEmpty().keys.count { it.startsWith("kind:") }
            0.028 * Math.sqrt((report.load[b.id] ?: 0.0).coerceAtMost(b.speed)) * (1 + 0.15 * kinds)
        } + if (money.income > 0) 0.03 else 0.0

        var next = w.copy(
            time = time, lastWall = wall, groups = groups, troubles = troubles, points = w.points + studied + news.count { it.kind == News.Kind.FIXED } * 10,
            money = (w.money + money.net).coerceAtLeast(0.0), earned = w.earned + money.income
        )
        if (w.money > 0 && next.money <= 0.0 && money.net < 0) news += News(News.Kind.BROKE)
        next = orders(next, report, news)
        next = events(next, news)
        return Turn(next, null, news)
    }

    private fun orders(w: World, report: Report, news: MutableList<News>): World {
        var next = w
        w.orders.forEach { o ->
            val isRight = when {
                o.site != null -> o.place != null && Orders.check(w, report, o.place, o.site).values.all { it }
                // Looking for a spare way takes a walk through the network for every link, so it is not done every second.
                o.goal == Goal.RESERVE && w.time % 5 != 0L -> return@forEach
                else -> Orders.progress(w, report, o.goal!!, o.need) >= 1
            }
            val held = if (isRight) o.held + 1 else 0
            val limit = if (o.goal == Goal.RESERVE) 1 else Orders.HOLD
            next = if (held >= limit) {
                news += News(News.Kind.ORDER_DONE, order = o)
                val closed = o.place?.let { closePlace(next, it).world } ?: next
                closed.copy(orders = closed.orders.filter { it.id != o.id }, money = closed.money + o.money, earned = closed.earned + o.money, points = closed.points + o.points, ordersDone = closed.ordersDone + 1)
            } else next.copy(orders = next.orders.map { if (it.id == o.id) it.copy(held = held) else it })
        }
        if (w.time % 5 != 0L) return next
        // Two goals of the own network and one job of a client are on offer. What was done once comes back only as a bigger number.
        val own = next.orders.filter { it.site == null }
        if (own.size < 2) Orders.next(next, report, own.mapNotNull { it.goal }.toSet(), doneGoals(next, report))?.let { next = offer(next, it) }
        if (next.ordersDone >= 3 && next.orders.none { it.site != null } && w.time % 60 == 0L) {
            val index = Orders.sites.indices.filter { Orders.needs(Orders.sites[it]).all { r -> r in next.research } }.randomOrNull(random(w))
            if (index != null) next = offer(next, Order(0, site = Orders.sites[index], need = index.toDouble(), money = Math.round((90 + next.earned * 0.05).coerceAtMost(15_000.0) / 5) * 5.0 * (1 + index * 0.15), points = 15.0 + index * 8))
        }
        return next
    }

    /** Goals the network already meets are not offered as new. */
    private fun doneGoals(w: World, report: Report): Set<Goal> =
        Goal.entries.filter { !it.isSite && it != Goal.HOSTS && it != Goal.TRAFFIC && it != Goal.RESERVE && it != Goal.CACHED && Orders.progress(w, report, it, 1.0) >= 1 }.toSet() +
            listOfNotNull(Goal.RESERVE.takeIf { Research.DYNAMIC in w.research && Orders.hasReserve(w) }, Goal.CACHED.takeIf { w.blocks.any { it.type == BlockType.CACHE && report.note(it.id, "hit") > 0 } }, Goal.CONNECT.takeIf { w.ordersDone > 0 })

    private fun random(w: World) = Random(w.seed * 1_000_003 + w.time)

    private fun events(w: World, news: MutableList<News>): World {
        val (over, going) = w.events.partition { it.until <= w.time }
        over.forEach { news += News(News.Kind.EVENT_OVER, event = it) }
        var next = w.copy(events = going)
        if (w.time % 60 != 0L || w.earned < 1500 || going.any { it.until != Long.MAX_VALUE }) return next
        val random = random(w)
        if (random.nextInt(100) >= 22) return next
        val groups = w.blocks.filter { it.type == BlockType.SUBSCRIBERS && w.place(it.place)?.kind != PlaceKind.CLIENT && (w.group(it.id)?.mood ?: 0.0) > 0.6 }
        val exits = w.blocks.filter { it.type == BlockType.INTERNET && w.place(it.place)?.kind != PlaceKind.CLIENT }
        val routers = w.blocks.filter { it.type == BlockType.ROUTES && w.place(it.place)?.kind != PlaceKind.CLIENT }
        val links = w.wires.filter { it.link != Link.LOCAL }
        val kinds = buildList {
            add(EventKind.VIRAL)
            if (w.earned > 4000 && groups.any { it.segment != Segment.OFFICE } && exits.isNotEmpty()) add(EventKind.ATTACK)
            if (w.earned > 9000 && routers.isNotEmpty()) add(EventKind.ATTACK_DEVICE)
            if (w.earned > 9000 && links.isNotEmpty()) add(EventKind.CUT)
        }
        // The warning comes first, the trouble half a minute later.
        val from = w.time + 30
        val event = when (kinds.random(random)) {
            EventKind.VIRAL -> Event(EventKind.VIRAL, from, from + 90)
            EventKind.ATTACK -> Event(EventKind.ATTACK, from, from + 75, groups.filter { it.segment != Segment.OFFICE }.random(random).id, exits.maxOf { it.speed } * 0.7)
            EventKind.ATTACK_DEVICE -> Event(EventKind.ATTACK_DEVICE, from, from + 75, routers.random(random).place, 60.0)
            EventKind.CUT -> links.random(random).let { Event(EventKind.CUT, from, from + if (it.link == Link.FIBRE) 90 else 50, it.id) }
        }
        news += News(News.Kind.EVENT, event = event)
        next = next.copy(events = next.events + event)
        return next
    }

    /** Cables of cuts that have begun. Called before every look at the network. */
    fun weather(w: World): World {
        val cuts = w.events.filter { it.kind == EventKind.CUT && it.from <= w.time }.associate { it.target to it.until }
        if (w.wires.none { (cuts[it.id] ?: 0L) != it.brokenUntil }) return w
        return w.copy(wires = w.wires.map { it.copy(brokenUntil = cuts[it.id] ?: 0L) })
    }

    /** Time with the app closed: half of the usual profit, eight hours at most, nothing bad happens. */
    fun away(w: World, wall: Long): Pair<World, Away> {
        val seconds = ((wall - w.lastWall) / 1000).coerceAtLeast(0)
        val counted = seconds.coerceAtMost(AWAY_LIMIT)
        if (seconds < 5) return w.copy(lastWall = if (seconds > 0) wall else w.lastWall) to Away(seconds, 0, 0.0, 0.0)
        val quarter = World.DAY / 4
        val calm = w.copy(events = w.events.filter { it.until == Long.MAX_VALUE }, time = w.time - w.time % World.DAY + quarter, wires = w.wires.map { it.copy(brokenUntil = 0) })
        val report = Engine(calm).run()
        val money = (Money.of(calm, report).net * counted * 0.5).coerceAtLeast(0.0)
        val points = calm.blocks.filter { it.type == BlockType.ANALYZER }.sumOf { 0.028 * Math.sqrt((report.load[it.id] ?: 0.0).coerceAtMost(it.speed)) } * counted * 0.25
        return w.copy(money = w.money + money, earned = w.earned + money, points = w.points + points, lastWall = wall) to Away(seconds, counted, money, points)
    }

    private const val GAP = 140f
    private const val ROOMY = 4
}

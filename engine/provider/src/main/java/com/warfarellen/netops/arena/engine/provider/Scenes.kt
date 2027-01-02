package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*

/** Networks of the tasks above one device: a rack, a building, a city, a company. */
internal object Scenes {
    private val switch = linkedMapOf("p" to PORTS, "m" to MAC)
    private fun empty(kind: PlaceKind) = Provider.newGame(5, 0, "1").let { w -> w.copy(money = 1e9, research = Research.entries.toSet(), places = w.places.map { it.copy(kind = kind) }) }
    private fun Turn.go(): World { check(problem == null) { problem.toString() }; return world }
    private fun World.full(place: Int, count: Double? = null) = copy(groups = groups.map { g -> val b = block(g.block)!!; if (b.place == place && b.peer == null) g.copy(count = count ?: Area.homes(place(place)!!, b.segment).toDouble(), mood = 0.9) else g })
    private fun Scheme.at(w: World, place: Int, device: Int? = null): World { val p = mutableListOf<String>(); return build(w, place, p, at = device).also { check(p.isEmpty()) { p.toString() } } }
    private fun house(w0: World, place: Int): World { var w = (4..8).fold(w0) { w, z -> Provider.lay(w, place, z, Cable.DIRECT).world }; w = Provider.upgradePlace(w, place).go(); return w.full(place, 24.0) }

    /** A house with 24 flats online. */
    fun house(devices: Int): World {
        var w = house(empty(PlaceKind.CABINET), 1)
        w = Provider.sign(w, null, Peer.LONGHAUL, 1).go()
        w = Provider.addDevice(w, 1, Chassis.SMALL, 4, isEmpty = true).go()
        if (devices == 1) return Scheme(switch, listOf("p.a1 > clients.line", "p.u1 > internet.line")).at(w, 1)
        w = Provider.addDevice(w, 1, Chassis.SMALL, 2, isEmpty = true).go()
        val names = HashMap<String, Int>()
        w = Scheme(linkedMapOf("q" to PORTS, "n" to MAC), listOf("q.u1 > internet.line")).build(w, 1, ids = names, at = w.devices.last().id)
        return Scheme(switch, listOf("p.a1 > clients.line", "p.u1 > q.u2")).build(w, 1, ids = names, at = w.devices.first().id)
    }

    fun hot(): World {
        var w = house(1)
        repeat(3) { w = Provider.addDevice(w, 1, Chassis.SMALL, 3 - it).go() }
        return w.copy(blocks = w.blocks.map { if (it.device != null && it.type.isBoard) it.copy(level = 7) else it })
    }

    /** A factory whose office works. */
    fun factory(): World {
        val w0 = empty(PlaceKind.PLANT)
        val hall = Hall.FACTORY
        var w = w0.copy(places = w0.places.map { it.copy(hall = hall, trays = hall.trays(), cell = Floor.cell(3, 5), laid = emptyMap(), level = 2) }, blocks = w0.blocks.map { it.copy(segment = Segment.OFFICE) }, groups = w0.groups.map { it.copy(count = 0.0) })
        w = Provider.tray(w, 1, (1..4).map { Floor.cell(2, it) } + listOf(2, 3, 4, 5).map { Floor.cell(it, 5) }, isMore = true).go()
        w = ready(listOf(0, 1, 2).fold(w) { n, o -> Provider.run(n, 1, o, RunKind.COPPER).go() })
        w = Provider.addDevice(Provider.sign(w, null, Peer.LONGHAUL, 1).go(), 1, Chassis.LARGE, isEmpty = true).go()
        return Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "r" to ROUTES, "n" to NAT, "a" to ARP, "w" to REWRITE, "m" to MAC), listOf("p.a1 > clients.line", "p2.a1 > clients.line", "p.u1 > internet.line")).at(w.copy(groups = w.groups.map { it.copy(count = 48.0) }), 1).full(1)
    }

    private fun ready(w0: World): World { var w = w0; repeat(60) { w = Staff.drill(w) }; return Provider.weather(w) }

    fun furnace(): World {
        val w = Provider.tray(factory(), 1, (6..9).map { Floor.cell(8, it) }).go()
        return ready(Provider.run(Provider.moveOnly(w, 1, Floor.cell(6, 5)), 1, 9, RunKind.COPPER).go()).full(1)
    }

    /** Trays hang already, but the far end of the hall is too far. */
    fun far(): World = Provider.tray(factory(), 1, (6..15).map { Floor.cell(4, it) } + listOf(2, 3).map { Floor.cell(it, 13) }).go()

    fun closet(w0: World): World {
        var w = Provider.closet(w0, 1, Floor.cell(3, 12), "2").go()
        val p = w.places.last().id
        w = Provider.trunk(w, 1, p).go()
        listOf(7, 8).forEach { w = Provider.run(w, p, it, RunKind.COPPER).go() }
        w = ready(w)
        w = Scheme(switch, listOf("p.a1 > clients.line")).at(w, p)
        w.blocks.filter { it.type == TRUNK }.forEach { t -> val board = w.blocks.first { it.place == t.place && it.type == PORTS }; w = Provider.join(w, End(board.id, if (t.place == p) "u1" else "u2"), End(t.id, "line")).go() }
        return w.full(p)
    }

    /** Two houses; only the first has the internet. [cables] lie between them in the same duct. */
    fun city(cables: Int): World {
        var w = house(1)
        w = Provider.openPlace(w, PlaceKind.CABINET, "2", Streets.STEP_X * 2, Streets.STEP_Y).go()
        val b = w.places.last().id
        w = house(w, b)
        w = Scheme(switch, listOf("p.a1 > clients.line")).at(w, b)
        val path = Streets.way(w, Streets.of(w.places.first()), Streets.of(w.places.last()), false)!!
        repeat(cables) { w = Provider.fibre(w, 1, b, path, false).go(); w = plug(w) }
        return if (cables == 0) w else ready(w)
    }

    /** Joins the ends of the newest cable to free fast ports. */
    private fun plug(w0: World): World = w0.blocks.filter { it.type == TRUNK }.takeLast(2).fold(w0) { w, t ->
        val board = w.blocks.first { it.place == t.place && it.type == PORTS }
        Provider.join(w, End(board.id, (1..4).map { "u$it" }.first { w.wireAt(board.id, it) == null }), End(t.id, "line")).go()
    }

    fun lay(w: World, isOther: Boolean): World {
        val used = w.wires.flatMap { Streets.streets(it.path) }.toSet()
        val (a, b) = w.places
        val path = Streets.way(w, Streets.of(a), Streets.of(b), isOther, used)!!
        return plug(Provider.fibre(w, a.id, b.id, path, isOther).go())
    }

    /** A house and a data centre with the border router; everything goes over the operator. */
    fun centre(): World {
        var w = house(empty(PlaceKind.CABINET), 1)
        w = Scheme(switch, listOf("p.a1 > clients.line")).at(w, 1)
        w = Provider.openPlace(w, PlaceKind.DATACENTER, "2", Streets.STEP_X * 2, Streets.STEP_Y).go()
        val b = w.places.last().id
        w = Provider.sign(w, null, Peer.LONGHAUL, b).go()
        w = Provider.addDevice(w, b, Chassis.MEDIUM, isEmpty = true).go()
        w = Scheme(linkedMapOf("p" to PORTS, "r" to ROUTES, "a" to ARP, "w" to REWRITE, "u" to CPU, "b" to BGP), listOf("p.u1 > internet.line")).at(w, b)
        return ready(lay(w, false)).full(b, 0.0)
    }

    fun peer(w0: World): World {
        val b = w0.places.last().id
        var w = Provider.sign(w0, null, Peer.EXCHANGE, b).go()
        val up = w.blocks.last { it.type == UPLINK }
        val board = w.blocks.first { it.place == b && it.type == PORTS }
        w = Provider.join(w, End(board.id, (1..4).map { "u$it" }.first { w.wireAt(board.id, it) == null }), End(up.id, "line")).go()
        val bgp = w.blocks.first { it.type == BGP }
        return Provider.set(w, bgp.id, bgp.setup.copy(sessions = bgp.setup.sessions + (up.id to Session.of(Peer.EXCHANGE)))).go()
    }

    fun mainStreet(w: World): Int = Streets.streets(w.wires.first { it.link == Link.FIBRE }.path).first()

    fun storm(): World {
        var w = city(1)
        val main = mainStreet(w)
        w = w.copy(company = Company(staff = Company().staff.map { it.copy(awayUntil = 1_000_000) }, applicants = listOf(Worker(900, 4, Role.ENGINEER, 0.8, 0.7), Worker(901, 11, Role.FITTER, 0.5, 0.5), Worker(902, 18, Role.SALES, 0.6, 0.6))))
        listOf(main + 2000, main + 4000, main).forEach { w = Staff.tear(w, it, false) }
        // The founder is away, so nobody mends anything until somebody is hired.
        return w.copy(company = w.company.copy(jobs = w.company.jobs.map { it.copy(work = 55.0) }))
    }
}

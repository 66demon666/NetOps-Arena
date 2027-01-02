package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.game.people.Recipe
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Reel
import com.warfarellen.netops.arena.game.plant.Supplier

/** Plays by the same commands as a person, a few times a day. */
class Player(val style: Style, seed: Long = 7) {
    enum class Style { /** Keeps a reserve, services, hires in time. */ CAREFUL, /** Spends everything at once and looks after nothing. */ CARELESS, /** Starts the first house and leaves. */ IDLE }
    val rules = Advance(Bank.of("en"))
    var g = Game.start(seed, 9 * Clock.HOUR, 0)
    val news = mutableListOf<News>()

    val refused = mutableMapOf<String, Int>()
    fun on(t: Turn): Boolean { if (!t.isDone) Throwable().stackTrace[1].let { refused.merge("${t.why} ${it.lineNumber}", 1, Int::plus) }; if (t.isDone) rules.settle(t).let { g = it.game; news += it.news }; return t.isDone }
    fun must(t: Turn): Int? { check(t.isDone) { t.why.toString() }; on(t); return t.id }
    fun wait(hours: Double) { rules.to(g, g.wall + (hours * Clock.HOUR).toLong(), 0, isExact = true).let { g = it.game; news += it.news } }
    fun ports(device: Int) = g.scheme.part(device, Part.PORTS)!!.id

    /** From an empty office to the first subscriber. */
    fun begin() {
        must(Play.agree(g, 2))
        val room = g.plant.roomsOf(2).single().id
        g.plant.shelf.filter { !it.gear.isSmall }.forEach { must(Play.mount(g, it.id, room)) }
        val sw = g.scheme.devices.single().id
        must(Play.apply(g, sw))
        val home = g.scheme.blocks.first { it.part == Part.HOME }.id
        must(Play.connect(g, home, ports(sw)))
        val op = must(Play.sign(g, Partner.BACKBONE, 2, 100))!!
        must(Play.connect(g, ports(sw), op))
        on(Play.tidy(g, room))
    }

    fun visit() {
        orders(); events()
        if (style == Style.IDLE) return
        val reserve = if (style == Style.CAREFUL) 130 + g.economy.subscribers else 0
        fun rich(x: Number) = g.economy.money - x.toDouble() >= reserve
        // Everything that has come is joined, all floors are wired.
        g.city.buildings.filter { it.owner == Owner.OURS }.forEach { b -> furnish(b.id, ::rich) }
        if (style == Style.CAREFUL) {
            g.plant.lays.filter { it.isTorn }.forEach { on(Play.repair(g, it.cable)) }
            g.plant.lays.filter { it.loss > 0 && !it.isFound }.forEach { on(Play.inspect(g, it.cable)) }
            g.plant.lays.filter { it.loss > 0 && it.isFound }.forEach { on(Play.repair(g, it.cable)) }
            g.plant.items.filter { it.room != null && it.gear.life > 0 && (it.condition < 35 || it.isBroken) }.forEach { on(Play.service(g, it.id)) }
            g.plant.rooms.forEach { on(Play.tidy(g, it.id)) }
            val loads = Look.loads(g)
            Dept.entries.forEach { d -> if (d != Dept.SALES && loads.getValue(d) > 1.0 && Ledger(g) > 130) g.people.candidates.firstOrNull { it.dept == d }?.let { on(Play.hire(g, it.face)) } ?: on(Play.recruit(g, d)) }
            if (g.people.lab == null) Recipe.entries.filter { it.tech in setOf(Tech.FIBRE, Tech.VLAN, Tech.LIMITER, Tech.FILTERS, Tech.DYNAMIC, Tech.BGP) && rich(it.price) && g.people.techs.size < g.economy.clients.size * 2 }.forEach { r -> if (on(Play.passed(g, Exercise.of(r.tech) ?: Exercise.SWITCH, 1))) on(Play.study(g, r.tech)) }
            if (g.economy.clients.size > g.people.grade && Play.canSit(g) && rich(Exam.price(g.people.grade + 1))) on(Play.sat(g, 5))
        }
        // A new house as soon as the last one is full and there is money for all of it.
        val full = g.economy.clients.filter { !it.isBusiness }.all { c -> Look.homes(c.building).sumOf { Look.lanes(g, it.id) } >= g.city.building(c.building)!!.seats * 0.6 }
        if (g.plant.deliveries.isEmpty()) g.city.buildings.filter { it.owner != Owner.OURS && Town.isThere(it, g.time) && it.bid == null && (it.kind == Kind.HOUSE || it.kind == Kind.CAFE || style == Style.CAREFUL && it.isBusiness) && Look.conditions(g, it.kind).all { c -> c.second } }
            .minByOrNull { b -> (g.city.map.way(g.city.building(2)!!.crossing, b.crossing)?.sumOf { it.meters } ?: 9999) + b.rival * 20 }?.let { b -> if (full && style == Style.CAREFUL && g.economy.loan == 0.0 && Ledger(g) > 70 && !rich(620)) on(Play.borrow(g, minOf(500.0, com.warfarellen.netops.arena.game.economy.Ledger.creditLimit(g.economy)))); if (full && rich(if (style == Style.CAREFUL) 620 else 200)) if (b.isBusiness) on(Play.bid(g, b.id, Town.fairPrice(b))) else on(Play.agree(g, b.id)) }
    }

    private fun Look.Companion.homes(b: Int) = g.scheme.blocks.filter { it.part == Part.HOME && it.ref == b }
    /** Ordinary profit of a day. */
    private fun Ledger(g: Game): Double = g.economy.history.takeLast(2).let { l -> if (l.isEmpty()) 0.0 else l.sumOf { it.profit } / l.size }

    private fun furnish(building: Int, rich: (Number) -> Boolean) {
        val b = g.city.building(building)!!
        val room = g.plant.roomsOf(building).first()
        val zones = Look.zones(b)
        zones.forEach { z -> if (g.plant.runs.none { it.building == building && it.zone == z.index }) { val m = Mounting.distance(z, room, zones); val reel = if (!Mounting.fits(Reel.COPPER, m)) Reel.MULTI else if (z.isNoisy) Reel.SHIELDED else Reel.COPPER; if (rich(Mounting.runPrice(reel, m, z.seats))) on(Play.wire(g, building, z.index, room.id, reel)) } }
        fun devices() = g.plant.inRoom(room.id).mapNotNull { it.device }.filter { g.scheme.device(it) != null }
        val need = b.seats
        if (devices().sumOf { g.scheme.totalPorts(it) - 2 } < need) {
            val item = g.plant.shelf.firstOrNull { it.gear == Gear.SWITCH || it.gear == Gear.SWITCH48 }
            if (item != null) { if (on(Play.mount(g, item.id, room.id))) { val d = g.plant.item(item.id)!!.device!!; on(Play.apply(g, d)) } }
            else if (g.plant.deliveries.isEmpty()) { val gear = if (need > 24) Gear.SWITCH48 else Gear.SWITCH; val from = if (style == Style.CAREFUL) Supplier.WHOLESALE else Supplier.TOWN; if (rich(Mounting.price(gear, from))) { on(Play.order(g, gear, 1, from)); on(Play.order(g, Gear.SFP1, 2, from)); on(Play.order(g, Gear.ORGANIZER, 1, from)) } }
        }
        g.plant.shelf.firstOrNull { it.gear == Gear.ORGANIZER }?.let { if (g.plant.inRoom(room.id).none { i -> i.gear == Gear.ORGANIZER }) on(Play.mount(g, it.id, room.id)) }
        val devices = devices()
        // One way out for a house: a cable to the first house; every switch is joined to the one before it.
        devices.forEachIndexed { i, d ->
            val p = ports(d)
            if (i > 0 && g.scheme.cablesOf(p).none { it.other(p) == ports(devices[0]) }) on(Play.connect(g, p, ports(devices[0])))
            if (i == 0 && building != 2 && g.scheme.cablesOf(p).none { c -> g.scheme.block(c.other(p))?.let { it.device != null && it.device !in devices || it.part == Part.NEIGHBOUR } == true }) {
                val to = hub()
                if (rich(Play.route(g, p, to).price) && !on(Play.connect(g, p, to)) && g.peering.deals.none { it.building == building } && rich(40)) Unit
            }
            // Every network of the building goes to the switch until its ports are over, one is kept for the way out.
            g.scheme.blocks.filter { it.part == Part.HOME && it.ref == building }.forEach { h ->
                val own = g.scheme.cablesOf(h.id).firstOrNull { it.touches(p) }
                if (own != null) on(Play.widen(g, own.id)) else if (g.scheme.freePorts(d) > 2) on(Play.connect(g, h.id, p))
            }
        }
        if (b.kind == Kind.SCHOOL) devices.forEach { d -> if (g.scheme.part(d, Part.VLAN) == null) { on(Play.addBlock(g, Part.VLAN, d, isInserted = true)); g.scheme.part(d, Part.VLAN)?.let { on(Play.set(g, it.id, Setup(vlans = setOf(1, 10, 20)))) } } }
        // The operator is asked for more in time; addresses need a router.
        g.peering.deals.forEach { d -> val want = g.economy.subscribers * 3.6 + 30; if (d.mbps < want) d.partner.sizes.firstOrNull { it >= want }?.let { on(Play.resize(g, d.id, it)) } }
        router(rich)
    }

    private fun hub(): Int = g.scheme.devices.firstOrNull { g.scheme.part(it.id, Part.ROUTES) != null }?.let { ports(it.id) } ?: ports(g.plant.inRoom(2).firstNotNullOf { it.device })

    /** When the lent addresses are running out, a router stands between the houses and the operator. */
    private fun router(rich: (Number) -> Boolean) {
        if (g.economy.subscribers < 42 && g.scheme.freePorts(g.plant.inRoom(2).firstNotNullOf { it.device }) > 0 || g.scheme.devices.any { g.scheme.part(it.id, Part.ROUTES) != null }) return
        val item = g.plant.shelf.firstOrNull { it.gear == Gear.ROUTER }
        if (item == null) { if (g.plant.deliveries.none { it.gear == Gear.ROUTER } && rich(Gear.ROUTER.price)) on(Play.order(g, Gear.ROUTER, 1, Supplier.WHOLESALE)); return }
        if (!on(Play.mount(g, item.id, 2))) return
        val r = g.plant.item(item.id)!!.device!!
        if (!on(Play.apply(g, r))) { on(Play.unmount(g, item.id)); return }
        val deal = g.peering.deals.first()
        val was = g.scheme.cablesOf(deal.id).first()
        val sw = was.other(deal.id)
        must(Play.disconnect(g, was.id)); must(Play.connect(g, ports(r), deal.id)); must(Play.connect(g, ports(r), sw))
    }

    private fun events() {
        g.events.open.toList().forEach { o ->
            val s = rules.story(g, o.id) ?: return@forEach
            val scene = rules.scene(g)
            val ok = s.choices.indices.filter { lifeCan(s.choices[it].hours, s.choices[it].money) && (s.choices[it].needs == null || scene.number(s.choices[it].needs!!.first) >= s.choices[it].needs!!.second) }
            val pick = if (style == Style.CAREFUL) ok.maxByOrNull { i -> s.choices[i].success.effects.sumOf { f -> when (f.verb) { com.warfarellen.netops.arena.game.events.Verb.FAME -> f.value * 12; com.warfarellen.netops.arena.game.events.Verb.MONEY -> f.value; else -> 0 } } - s.choices[i].money } else ok.minByOrNull { s.choices[it].hours * 100 + s.choices[it].money }
            pick?.let { on(rules.decide(g, o.id, it)) }
        }
    }
    private fun lifeCan(h: Int, m: Int) = h <= g.people.hours && m <= g.economy.money

    private fun orders() {
        if (style == Style.IDLE) return
        if (g.people.hours > 6 && g.events.orders.none { it.isTaken }) on(rules.search(g))
        g.events.orders.toList().forEach { o ->
            if (!on(rules.take(g, o.id))) return@forEach
            val p = Bank.of("en").plan(o.plan)!!
            // A careless person is wrong every second time.
            val good = style == Style.CAREFUL || o.id % 2 == 0
            if (p.questions > 0) repeat(p.questions) { on(rules.answer(g, o.id, good || it % 2 == 0)) } else if (!good) on(rules.failed(g, o.id))
            on(rules.paid(g, o.id))
        }
    }

    fun days(n: Int, each: (Int) -> Unit = {}) { repeat(n) { d -> if (!g.isOver) { listOf(0.0, 4.0, 5.0, 3.0).forEach { h -> wait(h); if (!g.isOver) visit() }; wait(12.0); each(d + 1) } } }
}

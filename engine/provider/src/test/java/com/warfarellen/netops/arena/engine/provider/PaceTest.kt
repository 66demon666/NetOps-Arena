package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertTrue
import org.junit.Test

/** Three players in the same city: one only waits, one only buys speed, one rebuilds the scheme. The last must grow noticeably faster. */
class PaceTest {
    private class Bot(val name: String, val canThink: Boolean, val canBuy: Boolean) {
        var w = Provider.newGame(11, 0, "A")
        var problems = mutableListOf<String>()
        val log = StringBuilder()

        fun start() {
            val p = w.places.first()
            w = Provider.sign(w, null, Peer.METRO, p.id).world
            w = SitesTest.hub.build(w, p.id, problems)
        }

        private fun buy(t: Turn, what: String): Boolean {
            if (t.problem != null || t.world === w) return false
            w = t.world
            log.append("${w.time}s $what (${w.money.toInt()}); ")
            return true
        }

        private fun find(place: Int, type: BlockType) = w.blocks.firstOrNull { it.place == place && it.type == type }

        fun think(r: Report) {
            if (!canBuy) return
            if (canThink) {
                listOf(Research.SWITCHING, Research.QUEUES, Research.ACL, Research.ROUTING, Research.NAT, Research.VLAN, Research.PRIORITY, Research.LOOP_GUARD, Research.LIMITER, Research.DYNAMIC)
                    .firstOrNull { it !in w.research }?.let { buy(Provider.study(w, it), "study $it") }
                w.places.forEach { p ->
                    if (find(p.id, MAC) == null && Research.SWITCHING in w.research && find(p.id, COPY) != null && w.money > 60) {
                        val t = Provider.build(w, MAC, w.devices.first { it.place == p.id }.id, 400f, 300f)
                        if (t.problem != null) return@forEach
                        w = t.world
                        val ports = find(p.id, PORTS)!!.id; val m = find(p.id, MAC)!!.id; val c = find(p.id, COPY)!!.id
                        listOf(End(ports, "rx") to End(m, "in"), End(m, "found") to End(ports, "tx"), End(m, "unknown") to End(c, "in")).forEach { (a, b) -> w = Provider.join(w, a, b).world }
                        log.append("${w.time}s mac; ")
                    }
                }
                val first = w.places.first().id
                if (find(first, ANALYZER) == null && w.money > 90) if (buy(Provider.build(w, ANALYZER, w.devices.first { it.place == first }.id, 400f, 500f), "analyzer")) w = Provider.join(w, End(find(first, PORTS)!!.id, "mirror"), End(find(first, ANALYZER)!!.id, "in")).world
            }
            // Ports first: nobody pays while waiting for one. Then cables to more floors.
            w.places.forEach { p ->
                val people = w.blocks.first { it.place == p.id && it.type == SUBSCRIBERS }
                val lack = Lines.of(w, people)
                if (lack.waiting >= 1 && w.money > PORTS.price * 1.1) {
                    val d = w.devices.first { it.place == p.id }
                    val t = if (w.boards(d.id).size < d.size.units) Provider.build(w, PORTS, d.id, 0f, 0f) else Provider.growDevice(w, d.id).let { g -> if (g.problem == null) { if (w.money > PORTS.price + Provider.growPrice(w, d)) Provider.build(g.world, PORTS, d.id, 0f, 0f) else return } else g }
                    if (t.problem == null) { w = Provider.join(t.world, End(people.id, "line"), End(t.world.blocks.last().id, "a1")).world; log.append("${w.time}s ports; "); return }
                    else if (t.problem == Problem.NO_SPACE) { buy(Provider.upgradePlace(w, p.id), "place+ for rack"); return }
                }
                if (lack.wanted > 0.85 * Provider.reachOf(p, people.segment)) Area.zones(p).filter { it.index !in p.laid && Area.metres(p, it) <= Area.REACH }.minByOrNull { Area.price(p, it, Cable.DIRECT) }?.let { z ->
                    if (w.money > Area.price(p, z, Cable.DIRECT) + 10 && buy(Provider.lay(w, p.id, z.index, Cable.DIRECT), "floor")) return
                }
            }
            // Whoever is overloaded gets faster, otherwise a new point.
            val hot = w.blocks.filter { it.speed > 0 && it.type != ANALYZER && r.use(it) > 0.72 }.maxByOrNull { r.use(it) }
            if (hot != null) { if (w.money > Provider.upgradePrice(w, hot) * 1.1) buy(Provider.upgrade(w, hot.id), "up ${hot.type}"); return }
            val full = w.places.firstOrNull { p -> p.level < 3 && w.blocks.filter { it.place == p.id && it.type == SUBSCRIBERS }.all { (w.group(it.id)?.count ?: 0.0) > 0.93 * Provider.marketOf(p, it.segment) } }
            val cost = Provider.priceOfPlace(w, PlaceKind.CABINET) + 220
            if (full != null && full.priceOfNext < cost) { if (w.money <= full.priceOfNext * 1.1 || buy(Provider.upgradePlace(w, full.id), "place+")) return }
            if (w.places.size < 8 && w.groups.all { it.mood > 0.7 } && w.money > cost) {
                if (!buy(Provider.openPlace(w, PlaceKind.CABINET, "P", 0f, 250f), "open")) return
                val p = w.places.last().id
                w = Provider.sign(w, null, Peer.METRO, p).world
                w = SitesTest.hub.build(w, p, problems)
            }
        }

        fun play(minutes: Int): List<Int> {
            start()
            val marks = mutableListOf<Int>()
            for (s in 1..minutes * 60) {
                w = Provider.weather(w)
                val r = Engine(w).run()
                w = Provider.tick(w, r).world
                if (s % 5 == 0) think(r)
                if (s % 600 == 0) marks += w.earned.toInt()
            }
            return marks
        }
    }

    @Test fun thinkingPaysMoreThanBuyingSpeed() {
        val bots = listOf(Bot("waits", false, false), Bot("speed", false, true), Bot("thinks", true, true))
        val from = System.nanoTime(); val marks = bots.map { it.play(40) }; println("took ${(System.nanoTime() - from) / 1_000_000} ms")
        bots.zip(marks).forEach { (b, m) -> println("${b.name}: $m hosts=${b.w.groups.sumOf { it.count }.toInt()} places=${b.w.places.size} points=${b.w.points.toInt()} orders=${b.w.ordersDone}\n  ${b.log.take(3500)}") }
        bots.last().let { println(dump(it.w, Engine(it.w).run())); println("${it.w.groups} ${it.w.money} ${it.w.events} ${it.w.places} ${Money.of(it.w, Engine(it.w).run())}") }
        assertTrue("$marks", marks[1].last() > marks[0].last() * 1.5)
        assertTrue("$marks", marks[2].last() > marks[1].last() * 1.3)
    }
}

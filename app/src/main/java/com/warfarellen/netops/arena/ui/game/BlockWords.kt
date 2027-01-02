package com.warfarellen.netops.arena.ui.game

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Use
import com.warfarellen.netops.arena.game.peering.Route
import com.warfarellen.netops.arena.game.scheme.Lack

/** What a block says about itself: one number in the middle of a scheme, several lines when the player comes closer. */
internal object BlockWords {
    class State(val text: String, val tone: Tone)
    private fun get(id: Int, vararg a: Any?) = Words.get(id, *a)
    private fun plain(t: String) = State(t, Tone.SUB)
    private fun share(v: Double) = State(Words.percent(v), if (v <= 0) Tone.SUB else toneOf(v))

    fun entries(b: Block): Int = (if (b.part == Part.NAT) 4000 else 250) * intArrayOf(1, 4, 16, 64)[b.level.coerceIn(0, 3)]

    fun state(live: Live, b: Block): State {
        val g = live.game; val r = live.look.report; val s = g.scheme
        val through = r.through[b.id] ?: 0.0
        val lost = r.dropped[b.id] ?: 0.0
        return when (b.part) {
            Part.PORTS -> { val n = s.totalPorts(b.device!!); val used = s.usedPorts(b.id); State(get(R.string.game_of, used, n), if (used >= n) Tone.WARN else Tone.GOOD) }
            Part.MAC, Part.NAT -> { val n = r.entries[b.id] ?: 0; State(get(R.string.game_entries_of, n, entries(b)), if (n > entries(b)) Tone.BAD else if (n > entries(b) * 0.8) Tone.WARN else Tone.GOOD) }
            Part.ARP -> plain(get(R.string.game_entries_n, r.entries[b.id] ?: 0))
            Part.COPY, Part.REWRITE -> plain(Words.speed(through))
            Part.VLAN -> plain(b.setup.vlans.sorted().joinToString(", ").ifEmpty { get(R.string.game_none) })
            Part.ROUTES -> { val n = live.look.routes[b.device]?.size ?: 0; if (n == 0) State(get(R.string.game_routes_none), Tone.BAD) else if (r.load(b.id) > 0.8) share(r.load(b.id)) else State(get(R.string.game_routes_n, n), Tone.GOOD) }
            Part.ACL -> if (lost > 0.1) State("−" + Words.speed(lost), Tone.GOOD) else plain(get(R.string.game_rules_n, b.setup.denies.size))
            Part.LIMITER -> plain(get(R.string.game_mbps, Words.number(b.setup.limit.toDouble())))
            Part.CRYPTO, Part.CPU -> share(r.load(b.id))
            Part.CLASSIFIER -> plain(get(R.string.game_queues_3))
            Part.WRED, Part.COPP -> plain(if (lost > 0.1) "−" + Words.speed(lost) else get(R.string.game_calm))
            Part.MMU -> share(r.ports.filterKeys { it.first == b.id }.values.maxOfOrNull { it.load } ?: 0.0)
            Part.SCHEDULER -> plain(get(if (b.setup.isStrict) R.string.game_strict_short else R.string.game_weights_short))
            Part.BGP -> session(live, b).let { l -> val n = l.count { it.second }; State(if (n == l.size) get(R.string.game_session_open) else get(R.string.game_of, n, l.size), if (n == l.size) Tone.GOOD else Tone.WARN) }
            Part.DYNAMIC -> live.look.routes[b.device].orEmpty().count { it.from == Route.Source.DYNAMIC }.let { State(get(R.string.game_routes_n, it), if (it > 0) Tone.GOOD else Tone.SUB) }
            Part.HOME -> home(live, b)
            Part.NEIGHBOUR -> {
                val d = g.peering.deal(b.id) ?: return plain("")
                val down = r.exits[b.id]?.first ?: 0.0
                when {
                    g.time < d.readyAt -> State(get(R.string.game_ready_in, Words.left(d.readyAt - g.time)), Tone.SUB); !d.isUp(g.time) -> State(get(R.string.game_down), Tone.BAD); s.cablesOf(b.id).isEmpty() -> State(get(R.string.game_no_cable), Tone.WARN)
                    else -> State(get(R.string.game_mbps_of, Words.number(down), Words.number(d.mbps.toDouble())), toneOf(down / d.mbps))
                }
            }
            Part.CACHE -> if (s.cablesOf(b.id).isEmpty()) State(get(R.string.game_no_cable), Tone.WARN) else State(Words.speed(r.cables.filterKeys { c -> s.cablesOf(b.id).any { it.id == c } }.values.sumOf { it.first + it.second }), Tone.GOOD)
            Part.ANALYZER -> r.seen[b.id]?.values?.sum()?.takeIf { it > 0.01 }?.let { State(Words.speed(it), Tone.GOOD) } ?: State(get(R.string.game_sees_nothing), Tone.WARN)
        }
    }

    private fun home(live: Live, b: Block): State {
        val g = live.game
        val h = live.look.report.homes[b.id]
        val people = h?.people ?: 0
        if (g.scheme.cablesOf(b.id).isEmpty()) return State(get(R.string.game_no_cable), Tone.WARN)
        val quality = h?.quality ?: 0.0
        val share = Words.percent(quality)
        if (people == 0) return if (quality < 0.5) State(get(R.string.game_no_internet), Tone.BAD) else State(get(R.string.game_waiting_people), Tone.SUB)
        return if (quality < 0.05) State(get(R.string.game_no_internet), Tone.BAD) else State(get(R.string.game_people_quality, people, share), if (quality < 0.7) Tone.BAD else if (quality < 0.93) Tone.WARN else Tone.GOOD)
    }

    /** What a BGP session needs, one thing after another. */
    fun session(live: Live, b: Block): List<Pair<String, Boolean>> {
        val x = live.look.sessions.firstOrNull { it.block == b.id }
        return listOf(
            get(R.string.game_session_cpu) to (x?.hasCpu == true), get(R.string.game_session_table) to (x?.hasTable == true), get(R.string.game_session_peer) to (x?.peer != null),
            get(R.string.game_session_cable) to (x?.hasCable == true), get(R.string.game_session_up) to (x?.isUp == true)
        )
    }

    fun uses(l: Collection<Use>): String = if (l.size == Use.entries.size) get(R.string.game_route_all) else l.joinToString(", ") { Words.of(it).lowercase() }
    fun via(live: Live, block: Int): String = live.game.scheme.block(block)?.let { v -> live.game.scheme.device(v.device)?.let(Words::of) ?: Words.of(live.game, v) } ?: "?"
    fun source(r: Route): String = get(when (r.from) { Route.Source.STATIC -> R.string.game_source_static; Route.Source.BGP -> R.string.game_source_bgp; Route.Source.DYNAMIC -> R.string.game_source_dynamic })

    fun details(live: Live, b: Block): List<Pair<String, Tone>> {
        val g = live.game; val r = live.look.report
        return when (b.part) {
            Part.ROUTES -> live.look.routes[b.device].orEmpty().sortedBy { it.rank }.map { "${uses(it.uses)} → ${via(live, it.via)}" to Tone.PLAIN }
            Part.BGP -> session(live, b).map { (t, ok) -> (if (ok) "✓ " else "✗ ") + t to if (ok) Tone.GOOD else Tone.WARN }
            Part.PORTS -> g.scheme.cablesOf(b.id).sortedByDescending { it.ports }.map { c -> via(live, c.other(b.id)) + " × " + c.ports to Tone.PLAIN }
            Part.HOME -> r.homes[b.id]?.uses.orEmpty().entries.filter { it.value.quality(it.key) < 0.97 }.sortedBy { it.value.quality(it.key) }.map { (u, got) -> "${Words.of(u)}: ${got.stop?.let(Words::of) ?: Words.percent(got.quality(u))}" to Tone.WARN }
            Part.NEIGHBOUR -> g.peering.deal(b.id)?.let { d -> listOf(uses(d.partner.knows) to Tone.SUB) }.orEmpty()
            Part.ACL -> b.setup.denies.map { Words.of(it) to Tone.PLAIN }
            Part.ANALYZER -> r.seen[b.id].orEmpty().entries.sortedByDescending { it.value }.map { (u, v) -> "${Words.of(u)}: ${Words.speed(v)}" to Tone.PLAIN }
            Part.CPU, Part.MAC, Part.COPY, Part.NAT, Part.ARP, Part.REWRITE, Part.CRYPTO, Part.VLAN, Part.LIMITER -> listOf(Words.speed(r.through[b.id] ?: 0.0) to Tone.SUB)
            else -> emptyList()
        }
    }

    fun of(live: Live, l: Lack): String = l.part?.let { get(R.string.game_lack_part, Words.of(it)) } ?: get(R.string.game_lack_socket, Words.socket(l.socket.orEmpty()))

    /** One trouble in the words of the player. */
    fun of(live: Live, t: Look.Trouble): Pair<String, String> {
        val g = live.game
        val name = live.game.scheme.block(t.home)?.let { Words.of(g, it) }.orEmpty()
        val head = if (t.money >= 0.5) get(R.string.game_trouble_money, name, Words.money(t.money)) else get(R.string.game_trouble, name)
        val at = t.at?.let { via(live, it) }?.takeIf { it != name }
        val extra = Part.entries.firstOrNull { it.name == t.what }?.let { ": " + Words.of(it) } ?: if (t.what in Words.SOCKETS) ": " + Words.socket(t.what) else ""
        return head to (if (at != null) "$at: " else "") + Words.of(t.stop) + extra
    }
}

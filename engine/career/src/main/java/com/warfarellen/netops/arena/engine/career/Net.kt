package com.warfarellen.netops.arena.engine.career

import org.json.JSONArray
import org.json.JSONObject

enum class NodeKind { CLOUD, ROUTER, SWITCH, SERVER, PLACE }

/** A point of the map. Devices are entities of the game; places are the people behind the sockets. [name] is short, for the map. */
data class NetNode(val id: String, val kind: NodeKind, val x: Float, val y: Float, val with: String, val name: String) {
    val hasVlan: Boolean get() = kind == NodeKind.SERVER || kind == NodeKind.PLACE
}

/** One change of the map: the closed list the player, events and the model share. */
sealed interface NetChange {
    fun text(): String = when (this) {
        is Wire -> (if (isOn) "wire:" else "unwire:") + "$a-$b"
        is Vlan -> "vlan:$node@$vlan"
        is Pass -> (if (isOpen) "open:" else "close:") + "$a-$b"
        is Stp -> (if (isOn) "stp:" else "nostp:") + node
    }

    data class Wire(val a: String, val b: String, val isOn: Boolean) : NetChange
    data class Vlan(val node: String, val vlan: Int) : NetChange
    /** The router lets two VLANs talk or not; 0 is the internet. */
    data class Pass(val a: Int, val b: Int, val isOpen: Boolean) : NetChange
    data class Stp(val node: String, val isOn: Boolean) : NetChange

    companion object {
        private val cable = Regex("(un)?wire:(\\w+)-(\\w+)")
        private val vlan = Regex("vlan:(\\w+)@(\\d+)")
        private val pass = Regex("(open|close):(\\d+)-(\\d+)")
        private val stp = Regex("(no)?stp:(\\w+)")

        fun parse(s: String): NetChange? =
            cable.matchEntire(s)?.destructured?.let { (un, a, b) -> Wire(a, b, un.isEmpty()) }
                ?: vlan.matchEntire(s)?.destructured?.let { (n, v) -> Vlan(n, v.toInt()) }
                ?: pass.matchEntire(s)?.destructured?.let { (v, a, b) -> Pass(a.toInt(), b.toInt(), v == "open") }
                ?: stp.matchEntire(s)?.destructured?.let { (no, n) -> Stp(n, no.isEmpty()) }
    }
}

/**
 * The player's own network as they have wired and set it up. Links of providers are entities and are not listed here.
 * [cables] and [closed] hold pairs in a fixed order, so that a pair is there once.
 */
data class Net(
    val cables: Set<Pair<String, String>> = emptySet(),
    /** Only nodes outside the default VLAN 1. */
    val vlans: Map<String, Int> = emptyMap(),
    val closed: Set<Pair<Int, Int>> = emptySet(),
    val stp: Set<String> = emptySet()
) {
    fun vlan(node: String): Int = vlans[node] ?: 1

    fun with(change: NetChange, s: CareerState): Net {
        fun id(raw: String) = if (raw == "gw") gateway(s) else raw
        return when (change) {
            is NetChange.Wire -> pair(id(change.a), id(change.b)).let { copy(cables = if (change.isOn) cables + it else cables - it) }
            is NetChange.Vlan -> copy(vlans = if (change.vlan == 1) vlans - change.node else vlans + (change.node to change.vlan))
            is NetChange.Pass -> pair(change.a, change.b).let { copy(closed = if (change.isOpen) closed - it else closed + it) }
            is NetChange.Stp -> copy(stp = if (change.isOn) stp + change.node else stp - change.node)
        }
    }

    /** Drops everything that cannot be in this game: absent nodes, unknown VLANs, settings a device does not have. */
    fun within(s: CareerState): Net {
        val here = nodes(s).associateBy { it.id }
        return Net(
            cables.filter { (a, b) -> a != b && a in here && b in here && here[a]!!.kind != NodeKind.CLOUD && here[b]!!.kind != NodeKind.CLOUD }.map { pair(it.first, it.second) }.toSet(),
            vlans.filter { (n, v) -> here[n]?.hasVlan == true && v in VLANS && v != 1 },
            closed.filter { (a, b) -> a != b && (a == 0 || a in VLANS) && b in VLANS }.toSet(),
            stp.filter { here[it]?.kind == NodeKind.SWITCH && isManaged(s, it) }.toSet()
        )
    }

    fun changesTo(other: Net): List<NetChange> =
        (cables - other.cables).map { NetChange.Wire(it.first, it.second, false) } + (other.cables - cables).map { NetChange.Wire(it.first, it.second, true) } +
            (vlans.keys + other.vlans.keys).filter { vlan(it) != other.vlan(it) }.map { NetChange.Vlan(it, other.vlan(it)) } +
            (closed - other.closed).map { NetChange.Pass(it.first, it.second, true) } + (other.closed - closed).map { NetChange.Pass(it.first, it.second, false) } +
            (stp - other.stp).map { NetChange.Stp(it, false) } + (other.stp - stp).map { NetChange.Stp(it, true) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("cables", JSONArray(cables.map { "${it.first}-${it.second}" })); put("vlans", JSONObject(vlans as Map<*, *>))
        put("closed", JSONArray(closed.map { "${it.first}-${it.second}" })); put("stp", JSONArray(stp.toList()))
    }

    companion object {
        val VLANS = listOf(1, 10, 20, 30, 40, 50, 60)
        private val source by lazy { checkNotNull(Net::class.java.getResourceAsStream("/career/net.txt")).bufferedReader(Charsets.UTF_8).use { it.readLines() } }
        val nodes: List<NetNode> by lazy {
            source.filter { '|' in it && !it.startsWith("#") }.map { l -> l.split('|').map { it.trim() }.let { NetNode(it[0], NodeKind.valueOf(it[1]), it[2].toFloat(), it[3].toFloat(), it[4], it[5]) } }
        }
        private val auto: Map<String, List<NetChange>> by lazy {
            source.filter { it.startsWith("auto ") }.associate { l ->
                l.substringAfter("auto ").substringBefore('=').trim() to l.substringAfter('=').split(',').map { requireNotNull(NetChange.parse(it.trim())) { l } }
            }
        }

        fun <T : Comparable<T>> pair(a: T, b: T): Pair<T, T> = if (a <= b) a to b else b to a
        /** The first router leaves the map once a better one takes its cables. */
        fun nodes(s: CareerState): List<NetNode> = nodes.filter { s.has(it.with) && (it.id != "router1" || !s.has("router2")) }
        /** The router the office goes out through. */
        fun gateway(s: CareerState): String = if (s.has("router2")) "router2" else "router1"
        /** The first switch is a simple one until it is replaced. */
        fun isManaged(s: CareerState, node: String): Boolean = when (node) { "mini1" -> false; "switch1" -> "managed" in s.facts; else -> true }

        fun default(s: CareerState): Net = nodes.map { it.with }.distinct().filter { s.has(it) }
            .fold(s.copy(net = Net())) { now, id -> joined(now, id) }.net

        /** What the fitter does when a new thing arrives. */
        fun joined(s: CareerState, id: String): CareerState {
            val moved = if (id != "router2") s.net else s.net.copy(
                cables = s.net.cables.map { (a, b) -> if (a == "router1") pair("router2", b) else if (b == "router1") pair(a, "router2") else a to b }.toSet()
            )
            return s.copy(net = auto[id].orEmpty().fold(moved) { net, c -> net.with(c, s) }.within(s))
        }

        fun fromJson(o: JSONObject): Net {
            fun list(key: String) = o.optJSONArray(key).let { a -> (0 until (a?.length() ?: 0)).map { a!!.getString(it) } }
            fun pairs(key: String) = list(key).map { it.substringBefore('-') to it.substringAfter('-') }
            val v = o.optJSONObject("vlans") ?: JSONObject()
            return Net(pairs("cables").toSet(), v.keys().asSequence().associateWith { v.getInt(it) }, pairs("closed").map { it.first.toInt() to it.second.toInt() }.toSet(), list("stp").toSet())
        }
    }
}

data class NetLink(val id: String, val a: String, val b: String, val isUp: Boolean, val isProvider: Boolean)

/** The map with the devices as they are now: what works, who reaches whom. */
class NetView(val net: Net, val nodes: List<NetNode>, val links: List<NetLink>, private val down: Set<String>, private val names: Map<String, String>) {
    private val byId = nodes.associateBy { it.id }
    fun name(id: String): String = names[id] ?: byId[id]?.name?.ifBlank { null } ?: id
    fun isUp(id: String): Boolean = id !in down
    operator fun contains(id: String) = id in byId

    /**
     * Cables carry every VLAN. Within one VLAN switches are enough; between VLANs and to the outside the way has to
     * pass a router, and the router must not have the pair closed.
     */
    fun reach(from: String, to: String, without: String? = null, withoutLink: String? = null): Boolean {
        val a = byId[from] ?: return false
        val b = byId[to] ?: return false
        if (!isUp(from) || !isUp(to) || from == without || to == without) return false
        val va = if (a.hasVlan) net.vlan(from) else 0
        val vb = if (b.hasVlan) net.vlan(to) else 0
        val isRouted = va != vb
        if (isRouted && Net.pair(va, vb) in net.closed) return false
        val seen = mutableSetOf(from to false)
        val queue = ArrayDeque(seen)
        while (queue.isNotEmpty()) {
            val (at, routed) = queue.removeFirst()
            links.filter { it.isUp && it.id != withoutLink && (it.a == at || it.b == at) }.forEach { l ->
                val next = if (l.a == at) l.b else l.a
                if (next == to && (routed || !isRouted)) return true
                val kind = byId[next]?.kind
                if (next == without || !isUp(next) || (kind != NodeKind.SWITCH && kind != NodeKind.ROUTER)) return@forEach
                (next to (routed || kind == NodeKind.ROUTER)).let { if (seen.add(it)) queue += it }
            }
        }
        return false
    }

    /** One switch with STP breaks every ring it stands in, so a loop is a ring of switches without it. */
    fun hasLoop(): Boolean = ringCable() != null

    private fun ringCable(): NetLink? {
        val plain = nodes.filter { it.kind == NodeKind.SWITCH && isUp(it.id) && it.id !in net.stp }.map { it.id }.toSet()
        val group = plain.associateWith { it }.toMutableMap()
        fun root(x: String): String = if (group[x] == x) x else root(group[x]!!)
        return links.filter { it.isUp && it.a in plain && it.b in plain }.firstOrNull { l -> val a = root(l.a); val b = root(l.b); if (a == b) true else { group[a] = b; false } }
    }

    fun withoutLoops(): Net {
        val cable = ringCable() ?: return net
        val next = net.copy(cables = net.cables - (cable.a to cable.b))
        return NetView(next, nodes, links - cable, down, names).withoutLoops()
    }

    /** Places that have no internet though they could have it. */
    fun cutOff(without: String? = null, withoutLink: String? = null, withGuests: Boolean = false): List<String> =
        nodes.filter { it.kind == NodeKind.PLACE && (withGuests || it.id != "guests") && !reach(it.id, "internet", without, withoutLink) }.map { it.id }

    /** Where a virus gets from [from]: every place and server it can open a connection to. */
    fun spread(from: String): List<String> = listOf(from) + nodes.filter { it.hasVlan && it.id != from && reach(from, it.id) }.map { it.id }

    fun shown(c: NetChange): Shown = when (c) {
        is NetChange.Wire -> Shown("${name(c.a)}, ${name(c.b)}", null, 0, if (c.isOn) Shown.Note.WIRED else Shown.Note.UNWIRED)
        is NetChange.Vlan -> Shown("${name(c.node)}: VLAN ${c.vlan}", null, 0, Shown.Note.SETUP)
        is NetChange.Pass -> Shown((if (c.a == 0) "Интернет" else "VLAN ${c.a}") + (if (c.isOpen) " ↔ " else " ✕ ") + "VLAN ${c.b}", null, 0, Shown.Note.SETUP)
        is NetChange.Stp -> Shown("${name(c.node)}: STP ${if (c.isOn) "вкл." else "выкл."}", null, 0, Shown.Note.SETUP)
    }

    companion object {
        fun of(s: CareerState, net: Net): NetView {
            val nodes = Net.nodes(s)
            val here = nodes.map { it.id }.toSet()
            val providers = s.of(EntityKind.LINK).mapNotNull { l ->
                val (a, b) = l.ends.map { if (it == "router1") Net.gateway(s) else it }.takeIf { it.size == 2 } ?: return@mapNotNull null
                if (a in here && b in here) NetLink(l.id, a, b, l.isUp, true) else null
            }
            return NetView(
                net, nodes, net.cables.map { (a, b) -> NetLink("$a-$b", a, b, true, false) } + providers,
                s.entities.filter { !it.isUp }.map { it.id }.toSet(), s.entities.associate { it.id to it.name }
            )
        }
    }
}

/** What a work asks for; checked by code only. */
data class Goal(val verb: String, val args: List<String>, val text: String = "") {
    /** A goal about something this company does not have is not asked. */
    fun isAbout(v: NetView): Boolean = args.all { it in v }

    fun holds(v: NetView): Boolean = when (verb) {
        "noloop" -> !v.hasLoop()
        "reach" -> v.reach(args[0], args[1])
        "apart" -> !v.reach(args[0], args[1]) && !v.reach(args[1], args[0])
        "node" -> v.reach(args[0], args[1], without = args[2])
        "cable" -> v.reach(args[0], args[1]) && v.links.all { v.reach(args[0], args[1], withoutLink = it.id) }
        else -> false
    }

    companion object {
        private val sizes = mapOf("noloop" to 0, "reach" to 2, "apart" to 2, "node" to 3, "cable" to 2)
        fun parse(raw: String): Goal? {
            val words = raw.substringBefore('|').trim().split(' ')
            return if (sizes[words[0]] == words.size - 1) Goal(words[0], words.drop(1), raw.substringAfter('|', "").trim()) else null
        }
    }
}

/** A task for the player's hands on their own map. [solution] is one way to do it from the usual wiring. */
data class Work(val id: String, val title: String, val brief: String, val hint: String, val solves: List<String>, val goals: List<Goal>, val solution: List<NetChange>) {
    companion object {
        fun parseAll(raw: String): List<Work> = raw.split(Regex("(?m)^=== ")).drop(1).map { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            fun all(name: String) = lines.drop(1).filter { it.startsWith("$name:") }.map { it.substringAfter(':').trim() }
            fun one(name: String) = all(name).firstOrNull().orEmpty()
            fun list(name: String) = one(name).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            Work(
                lines[0], one("title"), one("brief"), one("hint"), list("solves"),
                all("goal").map { requireNotNull(Goal.parse(it)) { "${lines[0]}: $it" } }, list("solution").map { requireNotNull(NetChange.parse(it)) { "${lines[0]}: $it" } }
            )
        }
    }
}

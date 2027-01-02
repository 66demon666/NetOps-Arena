package com.warfarellen.netops.arena.game.scheme

import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Line
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.game.core.Tech
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** A chassis: how many ports it has and how many blocks fit into it. */
enum class Model(val ports: Int, /** Mbit/s of an ordinary port. */ val speed: Int, val fast: Int, val fastSpeed: Int, val slots: Int) {
    SWITCH(24, 1000, 2, 1000, 9), SWITCH48(48, 1000, 4, 1000, 11), ROUTER(8, 1000, 2, 1000, 16), CORE(24, 1000, 8, 10_000, 20), /** One port carries 32 flats over glass. */ OLT(8, 1000, 2, 1000, 11)
}

/** A device stands on the canvas as a frame; [x] and [y] are its corner, places of its blocks are counted from it. */
@Serializable
data class Device(val id: Int, val model: Model, val x: Float, val y: Float, val name: String = "", /** Order of the device among others of its model, for its usual name. */ val number: Int = 1)

@Serializable
data class Scheme(val devices: List<Device> = emptyList(), val blocks: List<Block> = emptyList(), val lines: List<Line> = emptyList(), val cables: List<Cable> = emptyList(), /** Ready schemes of devices that the player has saved. */ val stencils: List<Stencil> = emptyList()) {
    fun block(id: Int?): Block? = blocks.firstOrNull { it.id == id }
    fun device(id: Int?): Device? = devices.firstOrNull { it.id == id }
    fun inside(device: Int): List<Block> = blocks.filter { it.device == device }
    fun part(device: Int, part: Part): Block? = blocks.firstOrNull { it.device == device && it.part == part }
    fun cablesOf(block: Int): List<Cable> = cables.filter { it.touches(block) }
    fun usedPorts(ports: Int): Int = cablesOf(ports).sumOf { it.ports }
    fun totalPorts(device: Int): Int = device(device)?.model?.let { it.ports + it.fast } ?: 0
    fun freePorts(device: Int): Int = part(device, Part.PORTS)?.let { totalPorts(device) - usedPorts(it.id) } ?: 0
    fun next(pin: Pin): Pin? = lines.firstOrNull { it.from == pin }?.to
}

/** Blocks and lines of one device without numbers: [lines] speak of places in [parts]. */
@Serializable
data class Stencil(val name: String, val parts: List<Piece>, val lines: List<Rope>) {
    @Serializable data class Piece(val part: Part, val x: Float, val y: Float, val setup: Setup = Setup())
    @Serializable data class Rope(val from: Int, val out: String, val to: Int, val into: String)
}

/** Why a change of the scheme is not possible. */
enum class No { KIND, DIRECTION, SAME, FULL, NO_PORTS, NO_JACK, NEED_TECH, TWICE, FIXED }

class Change(val scheme: Scheme, val no: No? = null, /** What has appeared, if anything. */ val id: Int? = null)

/** What a block waits for. [part] has to be placed, or [socket] of [block] has to be joined. */
data class Lack(val block: Int, val part: Part? = null, val socket: String? = null)

/** Changes a scheme and says what it lacks. Knows nothing of traffic, money or people. */
object Drawing {
    const val W = 108f
    const val H = 56f
    const val GAP = 14f
    const val HEAD = 30f

    fun height(part: Part): Float = when (part) { Part.PORTS -> 128f; Part.MMU, Part.CLASSIFIER -> 84f; else -> H }

    /** Size of the frame of a device: at least its usual scheme, and whatever the player has put farther. */
    fun size(s: Scheme, device: Int): Pair<Float, Float> = s.inside(device).let { l -> (l.maxOfOrNull { it.x + W } ?: W) + GAP to (l.maxOfOrNull { it.y + height(it.part) } ?: H) + GAP }

    /** Where the line from a socket begins, counted from the corner of its block. */
    fun place(part: Part, socket: String): Pair<Float, Float> {
        val s = part.socket(socket) ?: return 0f to height(part) / 2
        val same = part.sockets.filter { it.side == s.side }
        val at = (same.indexOf(s) + 1f) / (same.size + 1)
        return when (s.side) {
            com.warfarellen.netops.arena.game.core.Side.LEFT -> 0f to height(part) * at
            com.warfarellen.netops.arena.game.core.Side.RIGHT -> W to height(part) * at
            com.warfarellen.netops.arena.game.core.Side.TOP -> W * at to 0f
            com.warfarellen.netops.arena.game.core.Side.BOTTOM -> W * at to height(part)
        }
    }

    // ---------- devices and blocks ----------

    /** A new chassis with nothing but its ports. */
    fun device(s: Scheme, id: Int, model: Model, x: Float, y: Float, name: String = ""): Scheme {
        val number = s.devices.filter { it.model == model }.maxOfOrNull { it.number }?.plus(1) ?: 1
        return s.copy(devices = s.devices + Device(id, model, x, y, name, number), blocks = s.blocks + Block(id + 1, Part.PORTS, id, GAP, HEAD + GAP))
    }

    fun removeDevice(s: Scheme, device: Int): Scheme = s.inside(device).map { it.id }.toSet().let { gone ->
        s.copy(devices = s.devices.filter { it.id != device }, blocks = s.blocks.filter { it.device != device }.map { b -> b.copy(setup = b.setup.copy(statics = b.setup.statics.filter { it.via !in gone })) }, lines = s.lines.filter { it.from.block !in gone && it.to.block !in gone }, cables = s.cables.filter { it.a !in gone && it.b !in gone })
    }

    fun outside(s: Scheme, id: Int, part: Part, x: Float, y: Float, ref: Int, vlan: Int = 1): Scheme = s.copy(blocks = s.blocks + Block(id, part, null, x, y, ref = ref, vlan = vlan))

    /** Places a block; without coordinates it takes the first free place of the device. */
    fun add(s: Scheme, id: Int, part: Part, device: Int, known: Set<Tech>, at: Pair<Float, Float>? = null): Change {
        val d = s.device(device) ?: return Change(s, No.FIXED)
        val here = s.inside(device)
        return when {
            part.tech != null && part.tech !in known -> Change(s, No.NEED_TECH)
            part.isSingle && here.any { it.part == part } -> Change(s, No.TWICE)
            here.size - 1 >= d.model.slots -> Change(s, No.FULL)
            else -> {
                val (x, y) = at ?: free(here, part)
                Change(s.copy(blocks = s.blocks + Block(id, part, device, x.coerceAtLeast(GAP), y.coerceAtLeast(HEAD + GAP), first(part))), id = id)
            }
        }
    }

    private fun first(part: Part): Setup = when (part) {
        Part.VLAN -> Setup(vlans = setOf(1)); Part.LIMITER -> Setup(limit = 100)
        Part.ACL -> Setup(denies = setOf(com.warfarellen.netops.arena.game.core.Threat.SCAN)); else -> Setup()
    }

    private fun free(here: List<Block>, part: Part): Pair<Float, Float> {
        for (row in 0..12) for (col in 0..3) {
            val x = GAP + 132f + col * (W + 24f); val y = HEAD + GAP + row * (H + 20f)
            if (here.none { b -> x < b.x + W + 8 && b.x < x + W + 8 && y < b.y + height(b.part) + 8 && b.y < y + height(part) + 8 }) return x to y
        }
        return GAP to (here.maxOf { it.y + height(it.part) } + 20f)
    }

    fun remove(s: Scheme, block: Int): Change {
        val b = s.block(block) ?: return Change(s, No.FIXED)
        if (b.part == Part.PORTS || b.device == null) return Change(s, No.FIXED)
        return Change(s.copy(blocks = s.blocks.filter { it.id != block }, lines = s.lines.filter { it.from.block != block && it.to.block != block }))
    }

    fun move(s: Scheme, block: Int, x: Float, y: Float): Scheme = s.copy(blocks = s.blocks.map { b -> if (b.id != block) b else if (b.device == null) b.copy(x = grid(x), y = grid(y)) else b.copy(x = grid(x).coerceIn(GAP, 900f), y = grid(y).coerceIn(HEAD + 6f, 900f)) })
    fun moveDevice(s: Scheme, device: Int, x: Float, y: Float): Scheme = s.copy(devices = s.devices.map { if (it.id == device) it.copy(x = grid(x), y = grid(y)) else it })
    /** A light grid: blocks stand in lines but anywhere. */
    private fun grid(v: Float): Float = Math.round(v / 4) * 4f

    fun set(s: Scheme, block: Int, setup: Setup): Scheme = s.copy(blocks = s.blocks.map { if (it.id == block) it.copy(setup = setup) else it })
    fun raise(s: Scheme, block: Int): Scheme = s.copy(blocks = s.blocks.map { if (it.id == block) it.copy(level = it.level + 1) else it })
    fun rename(s: Scheme, device: Int, name: String): Scheme = s.copy(devices = s.devices.map { if (it.id == device) it.copy(name = name.trim().take(30)) else it })

    // ---------- lines ----------

    /** May a line go from one socket to the other, in this order or in the opposite one. */
    fun fits(s: Scheme, a: Pin, b: Pin): No? {
        val (x, y) = (s.block(a.block) ?: return No.SAME) to (s.block(b.block) ?: return No.SAME)
        val p = x.part.socket(a.socket) ?: return No.KIND
        val q = y.part.socket(b.socket) ?: return No.KIND
        return when {
            a.block == b.block -> No.SAME
            p.signal != q.signal -> No.KIND
            p.isOut == q.isOut -> No.DIRECTION
            // Only BGP speaks with a neighbour and only a copy goes to an instrument outside the device.
            x.device != y.device && !(setOf(x.part, y.part).let { Part.NEIGHBOUR in it && Part.BGP in it || Part.ANALYZER in it }) -> No.SAME
            else -> null
        }
    }

    fun join(s: Scheme, id: Int, a: Pin, b: Pin): Change {
        fits(s, a, b)?.let { return Change(s, it) }
        val isForward = s.block(a.block)!!.part.socket(a.socket)!!.isOut
        val (from, to) = if (isForward) a to b else b to a
        // A processor answers everybody who has asked; every other outlet has one line.
        val others = s.lines.filter { if (from.socket == "sessions") it.to != to else it.from != from }
        return Change(s.copy(lines = others + Line(id, from, to)), id = id)
    }

    fun cut(s: Scheme, line: Int): Scheme = s.copy(lines = s.lines.filter { it.id != line })

    /** Sockets a line from [pin] can be led to. */
    fun targets(s: Scheme, pin: Pin): List<Pin> = s.blocks.flatMap { b -> b.part.sockets.map { Pin(b.id, it.id) } }.filter { fits(s, pin, it) == null }

    // ---------- cables ----------

    /** Ports one cable takes at a device and the speed of a lane. */
    fun plug(s: Scheme, id: Int, a: Int, b: Int, lanes: Int, isFast: Boolean = false): Change {
        val (x, y) = (s.block(a) ?: return Change(s, No.NO_JACK)) to (s.block(b) ?: return Change(s, No.NO_JACK))
        if (a == b || !x.part.hasJacks || !y.part.hasJacks) return Change(s, No.NO_JACK)
        val sides = listOf(x, y).mapNotNull { it.device?.let { d -> s.device(d) } }
        if (sides.isEmpty()) return Change(s, No.NO_JACK)
        val isGlass = sides.any { it.model == Model.OLT } && (x.part == Part.HOME || y.part == Part.HOME)
        val ports = if (isGlass) (lanes + 31) / 32 else lanes
        if (sides.any { s.freePorts(it.id) < ports }) return Change(s, No.NO_PORTS)
        val speed = if (isFast) sides.minOf { it.model.fastSpeed } else 1000
        return Change(s.copy(cables = s.cables + Cable(id, a, b, lanes, speed, ports)), id = id)
    }

    fun unplug(s: Scheme, cable: Int): Scheme = s.copy(cables = s.cables.filter { it.id != cable })
    fun lanes(s: Scheme, cable: Int, lanes: Int): Scheme = s.copy(cables = s.cables.map { c -> if (c.id != cable) c else c.copy(lanes = lanes, ports = if (c.ports < c.lanes) (lanes + 31) / 32 else lanes) })

    // ---------- what is missing ----------

    /** Everything that keeps the blocks of a device from working, the first thing first. */
    fun lacks(s: Scheme, device: Int): List<Lack> {
        val here = s.inside(device)
        fun has(p: Part) = here.any { it.part == p }
        fun Block.open(socket: String) = s.next(Pin(id, socket)) == null
        fun Block.unfed(socket: String) = s.lines.none { it.to == Pin(id, socket) }
        return here.flatMap { b ->
            fun part(vararg p: Part) = p.filter { !has(it) }.map { Lack(b.id, it) }
            fun out(vararg n: String) = n.filter { b.open(it) }.map { Lack(b.id, socket = it) }
            fun into(vararg n: String) = n.filter { b.unfed(it) }.map { Lack(b.id, socket = it) }
            when (b.part) {
                Part.PORTS -> if (here.size == 1) listOf(Lack(b.id, Part.MMU)) else out("rx") + into("tx")
                Part.MAC -> part(Part.COPY, Part.MMU) + into("in") + out("known", "unknown")
                Part.ROUTES -> part(Part.CPU, Part.ARP, Part.REWRITE, Part.MMU) + into("in") + out("out") + (if (has(Part.CPU)) out("self") + into("replies") else emptyList())
                Part.ARP -> part(Part.ROUTES, Part.CPU) + into("in") + out("known") + if (has(Part.CPU)) out("unknown") else emptyList()
                Part.REWRITE -> part(Part.ROUTES) + into("in") + out("out")
                Part.NAT -> part(Part.ROUTES) + into("in") + out("out")
                Part.CPU -> part(Part.ROUTES).filter { !has(Part.PORTS) || !has(Part.MAC) } + if (has(Part.ROUTES)) into("in") + out("replies") else emptyList()
                Part.COPP -> part(Part.CPU) + into("in") + out("out")
                Part.BGP -> part(Part.CPU, Part.ROUTES) + (if (has(Part.CPU)) into("cpu") else emptyList()) + out("routes", "peer")
                Part.DYNAMIC -> part(Part.CPU, Part.ROUTES) + (if (has(Part.CPU)) into("cpu") else emptyList()) + out("routes")
                Part.CLASSIFIER -> into("in") + out("urgent", "important", "normal")
                Part.SCHEDULER -> part(Part.CLASSIFIER) + into("in") + out("out")
                Part.MMU -> out("out") + if (b.part.sockets.filter { !it.isOut }.all { b.unfed(it.id) }) listOf(Lack(b.id, socket = "normal")) else emptyList()
                else -> into("in") + out("out")
            }
        }.distinct()
    }

    // ---------- ready schemes ----------

    private fun stencil(name: String, vararg parts: Triple<Part, Int, Int>, lines: String): Stencil {
        val pieces = parts.map { (p, col, row) -> Stencil.Piece(p, GAP + col * (W + 26f), HEAD + GAP + row * (H + 24f)) }
        fun index(n: String) = parts.indexOfFirst { it.first.name.equals(n, ignoreCase = true) }
        return Stencil(name, pieces, lines.trim().split(Regex("\\s+")).map { l -> val (a, b) = l.split('>'); Stencil.Rope(index(a.substringBefore('.')), a.substringAfter('.'), index(b.substringBefore('.')), b.substringAfter('.')) })
    }

    /** The usual scheme of a model: where a beginner starts and what the button "usual scheme" draws. */
    fun usual(model: Model): Stencil = if (model == Model.ROUTER || model == Model.CORE) ROUTER else SWITCH

    private val SWITCH = stencil("", Triple(Part.PORTS, 0, 0), Triple(Part.MAC, 1, 0), Triple(Part.MMU, 2, 0), Triple(Part.COPY, 1, 2),
        lines = "ports.rx>mac.in mac.known>mmu.normal mac.unknown>copy.in copy.out>mmu.normal mmu.out>ports.tx")
    private val ROUTER = stencil("", Triple(Part.PORTS, 0, 0), Triple(Part.ROUTES, 1, 0), Triple(Part.ARP, 2, 0), Triple(Part.REWRITE, 3, 0), Triple(Part.NAT, 3, 1), Triple(Part.CPU, 1, 2), Triple(Part.MMU, 2, 2),
        lines = "ports.rx>routes.in routes.out>arp.in arp.known>rewrite.in rewrite.out>nat.in nat.out>mmu.normal mmu.out>ports.tx routes.self>cpu.in cpu.replies>routes.replies arp.unknown>cpu.in rewrite.expired>cpu.in")

    fun priceOf(st: Stencil, s: Scheme, device: Int): Int = st.parts.filter { p -> s.inside(device).none { it.part == p.part } }.sumOf { it.part.price }

    /** Draws a ready scheme in place of the lines of a device; blocks that are there already stay and keep their settings. */
    fun apply(s: Scheme, device: Int, st: Stencil, ids: Iterator<Int>): Scheme {
        val old = s.inside(device)
        val taken = mutableSetOf<Int>()
        val placed = st.parts.map { p ->
            val was = old.firstOrNull { it.part == p.part && it.id !in taken }
            (was?.copy(x = p.x, y = p.y, setup = if (p.setup == Setup()) was.setup else p.setup) ?: Block(ids.next(), p.part, device, p.x, p.y, if (p.setup == Setup()) first(p.part) else p.setup)).also { taken += it.id }
        }
        val rest = old.filter { it.id !in taken }
        val mine = old.map { it.id }.toSet()
        val kept = s.lines.filter { it.from.block !in mine || it.to.block !in mine }
        // What is left over stands below, so that nothing lies on anything.
        val floor = placed.maxOf { it.y + height(it.part) } + 20f
        val moved = rest.mapIndexed { i, b -> if (placed.any { p -> abs(p.x - b.x) < W && abs(p.y - b.y) < H }) b.copy(x = GAP + (i % 4) * (W + 26f), y = floor + (i / 4) * 80f) else b }
        return s.copy(blocks = s.blocks.filter { it.device != device } + placed + moved, lines = kept + st.lines.map { Line(ids.next(), Pin(placed[it.from].id, it.out), Pin(placed[it.to].id, it.into)) })
    }

    fun save(s: Scheme, device: Int, name: String): Scheme {
        val here = s.inside(device)
        val index = here.withIndex().associate { it.value.id to it.index }
        val st = Stencil(name.trim().take(30), here.map { Stencil.Piece(it.part, it.x, it.y, it.setup.copy(statics = emptyList(), prefers = emptyList())) }, s.lines.mapNotNull { l -> Stencil.Rope(index[l.from.block] ?: return@mapNotNull null, l.from.socket, index[l.to.block] ?: return@mapNotNull null, l.to.socket) })
        return s.copy(stencils = s.stencils.filter { it.name != st.name } + st)
    }

    /**
     * Puts a block into a line that is there already, the way it is usually done: the queue of the port gets its
     * classifier before the memory, the filter stands right behind the ports. Null when there is no usual place.
     */
    fun insert(s: Scheme, block: Int, ids: Iterator<Int>): Scheme? {
        val b = s.block(block) ?: return null
        val d = b.device ?: return null
        var now = s
        fun pin(p: Part, socket: String) = now.part(d, p)?.let { Pin(it.id, socket) }
        fun join(a: Pin?, z: Pin?) { if (a != null && z != null) join(now, ids.next(), a, z).let { if (it.no == null) now = it.scheme } }
        /** Everything that came to [to] now comes to the block, and the block goes there itself. */
        fun before(to: Pin?): Boolean {
            if (to == null) return false
            val came = now.lines.filter { it.to == to && it.from.block != block }
            came.forEach { join(it.from, Pin(block, "in")) }
            join(Pin(block, "out"), to)
            return came.isNotEmpty()
        }
        val ok = when (b.part) {
            Part.ACL, Part.VLAN, Part.LIMITER -> now.next(pin(Part.PORTS, "rx") ?: return null).let { before(it) }
            Part.NAT, Part.CRYPTO -> before(now.next(pin(Part.REWRITE, "out") ?: return null))
            Part.WRED -> before(pin(Part.MMU, "normal"))
            Part.SCHEDULER -> before(pin(Part.PORTS, "tx"))
            Part.CLASSIFIER -> {
                val mmu = now.part(d, Part.MMU) ?: return null
                now.lines.filter { it.to.block == mmu.id }.map { it.from }.forEach { join(it, Pin(block, "in")) }
                listOf("urgent", "important", "normal").forEach { join(Pin(block, it), Pin(mmu.id, it)) }
                true
            }
            Part.COPP -> { join(pin(Part.ROUTES, "self"), Pin(block, "in")); join(Pin(block, "out"), pin(Part.CPU, "in")); true }
            Part.BGP, Part.DYNAMIC -> { join(pin(Part.CPU, "sessions"), Pin(block, "cpu")); join(Pin(block, "routes"), pin(Part.ROUTES, "routes")); true }
            Part.CPU -> { join(pin(Part.ROUTES, "self"), Pin(block, "in")); join(Pin(block, "replies"), pin(Part.ROUTES, "replies")); join(pin(Part.ARP, "unknown"), Pin(block, "in")); join(pin(Part.REWRITE, "expired"), Pin(block, "in")); true }
            else -> false
        }
        return now.takeIf { ok }
    }

    val inner: List<Part> = Part.entries.filter { it.isInside && it != Part.PORTS }
    /** Every pair of sockets that can be joined, for the check that no socket is left without a partner. */
    fun partners(part: Part, socket: String): List<Pair<Part, String>> {
        val s = part.socket(socket)!!
        return Part.entries.flatMap { p -> p.sockets.filter { it.signal == s.signal && it.isOut != s.isOut }.map { p to it.id } }.filter { it.first != part || part == Part.ACL }
    }
    fun isControl(s: Signal): Boolean = s != Signal.TRAFFIC
}

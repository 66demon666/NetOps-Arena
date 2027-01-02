package com.warfarellen.netops.arena.engine.provider

enum class Traffic(val proto: String, val port: Int) {
    WEB("TCP", 443), VIDEO("TCP", 443), VOICE("UDP", 5060), BRANCH("TCP", 1433), SERVE("TCP", 443),
    /** ARP, DHCP and other frames for everybody. */
    NOISE("ARP", 0),
    /** What infected computers send out. */
    JUNK("TCP", 445),
    ATTACK("TCP", 23),
    /** Traffic of other networks that goes through us because we have announced too much. */
    FOREIGN("TCP", 443)
}

/** Why a packet did not arrive. */
enum class Reason {
    NO_WIRE, OVERLOAD, LINE_BUSY, NO_PORT, NO_CABLE, WRONG_VLAN, TAGGED, WRONG_MAC, UNKNOWN_MAC, NO_ARP, PRIVATE_SOURCE, TTL, NO_ENTRY,
    TABLE_FULL, NOT_ROUTED, NO_ROUTE, DENIED, FOREIGN_VLAN, OVER_LIMIT, OVERFLOW, ENCRYPTED, LOOP, TO_DEVICE, NOBODY, NO_EXIT,
    NO_SESSION, SESSION_CLOSED, OUTAGE, HIJACKED, NO_RETURN,
    /** A port of the own device gets more than it can send. */
    PORT_BUSY,
    /** The queue of a port has hit its limit in the MMU. */
    QUEUE_LIMIT,
    EARLY_DROP,
    /** Nobody has given the subscribers a port. */
    NO_FREE_PORT,
    /** The cable in the ground is torn. */
    DUG
}

enum class Mark { URGENT, IMPORTANT, NORMAL }

/** A sample of a flow with real headers: the blocks look at these fields and change them. */
data class Packet(
    val srcMac: String,
    val dstMac: String,
    val srcIp: String,
    val dstIp: String,
    val proto: String,
    val port: Int,
    val ttl: Int = 64,
    val vlan: Int? = null,
    val mark: Mark? = null,
    val isEncrypted: Boolean = false,
    val isReply: Boolean = false,
    // What travels with the packet inside a device and never leaves it.
    val inPort: String? = null,
    val outPort: String? = null,
    val isForAll: Boolean = false,
    val vlanBy: Int? = null,
    val isRouted: Boolean = false,
    val nextMac: String? = null,
    val hasArp: Boolean = false,
    val isLocal: Boolean = false,
    // What only the game knows.
    /** Routed, but still has the MAC addresses of the segment before. */
    val isStale: Boolean = false,
    val nat: Int? = null,
    val original: String? = null,
    /** How much of a burst has been kept for it, from 0 to 1: such a packet uses the line after a queue to the end. */
    val smooth: Double = 0.0,
    /** MMU it has passed, and MMU whose queue for its port was full. */
    val buffer: Int? = null,
    val limitedBy: Int? = null,
    /** Crossed a rented channel without encryption. */
    val isExposed: Boolean = false,
    val flood: Int = 0
)

/** [from] and [to] are blocks of subscribers, null is another network, which one says [dest]. [via] is the cable through which foreign traffic comes. */
data class Flow(val traffic: Traffic, val from: Int?, val to: Int?, val up: Double, val down: Double, val dest: Dest = Dest.REST, /** [to] is a device itself. */ val isDevice: Boolean = false, val via: Int? = null,
    /** Cables of the subscribers, see [Party]. */ val fromLine: Int? = null, val toLine: Int? = null) {
    /** The cable of the side that pays for the flow. */
    val line: Int? get() = fromLine ?: toLine
}

/** One step of a packet: what the block [block] let out through [socket], or why it ended there. */
class Step(val block: Int, val socket: String?, val packet: Packet, val reason: Reason?, val before: Step?, val delay: Double = before?.delay ?: 0.0) {
    fun path(): List<Step> = generateSequence(this) { it.before }.toList().asReversed()
}

class FlowResult(val flow: Flow, /** Share of the traffic that made the whole way. */ val share: Double, val delay: Double, val isExposed: Boolean,
    /** Share lost for each reason, with the block where it happened. */
    val losses: List<Loss>, val success: Step?) {
    class Loss(val reason: Reason, val block: Int, val share: Double, val step: Step)

    val rate: Double get() = flow.up + flow.down
    val trace: Step? get() = losses.firstOrNull()?.takeIf { it.share > 0.03 || success == null }?.step ?: success
}

/** What the network did in this second. */
class Report(
    val flows: List<FlowResult>,
    val load: Map<Int, Double>,
    /** Share a block could not carry. */
    val loss: Map<Int, Double>,
    /** Mbit/s in both directions, the first is from end a. */
    val wires: Map<Int, DoubleArray>,
    /** Live figures of a block by name: "jack:j1", "rule:0", "route:g3", "vlan:10", "class:URGENT", "reason:DENIED", "records", "miss". */
    val notes: Map<Int, Map<String, Double>>,
    val samples: Map<Int, List<Packet>>,
    /** Traffic of other people that reached subscribers, Mbit/s by block. */
    val leaks: Map<Int, Double>,
    /** Hosts that need a public address of their own. */
    val publicHosts: Double,
    val storms: Set<Int>,
    /** Subscribers with and without a port, by block, and how many are behind every cable. */
    val lines: Map<Int, Lines> = emptyMap(),
    val hosts: Map<Int, Double> = emptyMap(),
    /** Mbit/s every cable can carry in one direction. */
    val speeds: Map<Int, Double> = emptyMap(),
    /** Queues of ports in the memory of every MMU, by "board:jack". */
    val queues: Map<Int, Map<String, PortQueue>> = emptyMap()
) {
    /** What one port has in the memory, KB. [share] is how much of its bursts fits, [use] how busy the line behind it is. */
    class PortQueue(val used: Double, val need: Double, val limit: Double, val use: Double, val delay: Double) { val share: Double get() = if (need <= 0) 1.0 else (used / need).coerceIn(0.0, 1.0) }

    /** How busy a cable is in its heavier direction. */
    fun useOf(wire: Int): Double = (wires[wire]?.max() ?: 0.0) / (speeds[wire] ?: Double.MAX_VALUE)

    /** How busy a block is, 1 is the limit. */
    fun use(block: Block): Double = if (block.speed <= 0) 0.0 else (load[block.id] ?: 0.0) / block.capacity
    fun note(block: Int, name: String): Double = notes[block]?.get(name) ?: 0.0
    fun of(group: Int): List<FlowResult> = flows.filter { it.flow.from == group || it.flow.to == group }
}

/**
 * Sends one sample packet of every flow through the blocks. What the packet carries decides whether it arrives, the
 * rate of the flow gives the load. A block that gets more than it can do loses a part, and that changes the load behind
 * it, so the network is walked several times until the figures settle. There is no chance here: the same scheme always
 * gives the same result.
 */
class Engine(private val world: World) {
    private val net = Net(world)
    private val hosts: Map<Int, Double> = net.parties.mapValues { it.value.hosts }
    private val wiresById = world.wires.associateBy { it.id }
    private var queues: Map<Int, Map<String, Report.PortQueue>> = emptyMap()
    /** Ports a packet has asked an MMU for, by MMU. */
    private var asked = HashMap<Int, HashMap<String, Double>>()
    /** Blocks and cables that get more than they can carry even without bursts. */
    private var jammed: Set<Int> = emptySet()
    private var load = HashMap<Int, Double>()
    private var shaped = HashMap<Int, Double>()
    private var portLoads = HashMap<String, Double>()
    /** The same of the walk before, for blocks that act on how busy a port is. */
    private var portLoads0: Map<String, Double> = emptyMap()
    private var classes = HashMap<Int, DoubleArray>()
    private var wireLoad = HashMap<Int, DoubleArray>()
    private var wireShaped = HashMap<Int, DoubleArray>()
    private var loadBefore: Map<Int, Double> = emptyMap()
    private var loss: Map<Int, Double> = emptyMap()
    private var classLoss: Map<Int, DoubleArray> = emptyMap()
    private var wireLoss: Map<Int, DoubleArray> = emptyMap()
    private var delays: Map<Int, Double> = emptyMap()
    private var classDelays: Map<Int, DoubleArray> = emptyMap()
    private var notes = HashMap<Int, HashMap<String, Double>>()
    private var samples = HashMap<Int, LinkedHashMap<String, Packet>>()
    private var leaks = HashMap<Int, Double>()
    private var publicHosts = 0.0
    /** Learned addresses stay from pass to pass, like in a switch. */
    private val macs = HashMap<Int, LinkedHashMap<String, String>>()
    private val macHosts = HashMap<Int, HashMap<String, Double>>()
    private val natHosts = HashMap<Int, HashMap<Int, Double>>()
    private val arpHosts = HashMap<Int, HashMap<String, Double>>()
    private val storms = HashSet<Int>()
    /** How much of its speed the sender of a flow keeps. Files and pages slow down when packets get lost, as TCP does; talks and attacks do not. */
    private var pace = DoubleArray(0)
    /** Share of a flow that got past the jams in the last walk. */
    private var through = DoubleArray(0)

    fun run(flows: List<Flow> = Demand.flows(world, net)): Report {
        var results = emptyList<FlowResult>()
        pace = DoubleArray(flows.size) { 1.0 }
        through = DoubleArray(flows.size) { 1.0 }
        fun look() {
            loadBefore = load; portLoads0 = portLoads; portLoads = HashMap()
            load = HashMap(); shaped = HashMap(); classes = HashMap(); wireLoad = HashMap(); wireShaped = HashMap()
            notes = HashMap(); samples = HashMap(); leaks = HashMap(); publicHosts = 0.0; asked = HashMap()
            results = flows.mapIndexed { i, f -> Walk(f, i).go() }
            settle()
        }
        // First the switches learn who is where, then the senders look for a speed the network can carry: smaller and smaller steps.
        repeat(5) { look() }
        for (step in STEPS) {
            if (pace.all { it == 1.0 } && through.all { it >= 0.92 }) break
            pace.indices.forEach { i -> pace[i] = (pace[i] * if (through[i] < 0.92) Math.exp(-step) else if (through[i] > 0.96) Math.exp(step) else 1.0).coerceAtMost(1.0) }
            repeat(3) { look() }
        }
        macs.forEach { (b, t) -> note(b, "records", macHosts[b].orEmpty().values.sum().coerceAtMost(net.blocks.getValue(b).let { it.type.recordsAt(it.level) }.toDouble())); note(b, "known", t.size.toDouble()) }
        natHosts.forEach { (b, t) -> note(b, "records", t.values.sum() * NAT_PER_HOST) }
        arpHosts.forEach { (b, t) -> note(b, "records", t.values.sum()) }
        // Cables of one LACP bundle carry equal parts.
        net.trunks.forEach { (lead, all) -> wireLoad[lead]?.let { l -> val part = DoubleArray(2) { l[it] / all.size }; all.forEach { wireLoad[it.id] = part } } }
        return Report(results, load, loss, wireLoad, notes, samples.mapValues { it.value.values.toList() }, leaks, publicHosts, storms.toSet(), net.lines, hosts,
            world.wires.associate { it.id to net.speed(it) / (net.trunks[it.id]?.size ?: 1) }, queues)
    }

    /** Divides the memory of every MMU: a port has its reserve and then not more than alpha of what is still free. */
    private fun buffers() {
        queues = asked.mapValues { (id, ports) ->
            val mmu = net.blocks.getValue(id)
            val memory = mmu.type.memoryAt(mmu.level)
            val count = net.boards(mmu.device).sumOf { it.type.access + it.type.fast }
            val reserve = minOf(mmu.setup.reserve.toDouble(), memory / count)
            val shared = memory - reserve * count
            val want = ports.mapValues { (ref, rate) ->
                val (speed, use) = beyond(ref, rate, load)
                Triple(speed * 125 * BURST * Math.pow(use.coerceAtMost(1.3), 4.0), use, speed)
            }
            var free = shared
            repeat(30) {
                val taken = want.values.sumOf { (need) -> (minOf(need, reserve + mmu.setup.alpha * free) - reserve).coerceAtLeast(0.0) }
                free = (free + (shared - taken).coerceIn(0.0, shared)) / 2
            }
            val limit = reserve + mmu.setup.alpha * free
            val old = queues[id]
            want.mapValues { (ref, x) ->
                val used = minOf(x.first, limit).let { u -> old?.get(ref)?.let { (it.used + u) / 2 } ?: u }
                Report.PortQueue(used, x.first, limit, x.second, used / (x.third * 125) * 1000)
            }
        }
    }

    /** Speed of what stands behind a port, and how busy it is: the port itself, or the slower port of the other network. */
    private fun beyond(ref: String, rate: Double, loads: Map<Int, Double>): Pair<Double, Double> {
        val (wire, to) = ref.split(':').let { net.far(it[0].toInt(), it[1]) } ?: return 1.0 to 0.0
        val own = net.speed(wire).coerceAtMost(1e6)
        val far = net.blocks.getValue(to.block)
        val use = rate / own
        if (far.type != BlockType.UPLINK) return own to use
        val there = (loads[far.id] ?: 0.0) / far.capacity
        return if (there > use) far.capacity to there else own to use
    }

    private fun settle() {
        storms.forEach { id -> net.blocks[id]?.let { load[id] = (load[id] ?: 0.0) + it.speed * 4 } }
        fun lossOf(load: Double, shaped: Double, speed: Double): Double {
            if (load <= 0 || speed <= 0) return 0.0
            val usable = speed * (BURSTY + (1 - BURSTY) * (shaped / load).coerceIn(0.0, 1.0))
            return (1 - usable / load).coerceAtLeast(0.0)
        }
        // A block may be crossed several times, so its losses are brought in by halves: otherwise they swing from pass to pass.
        fun mix(old: Double?, new: Double) = ((old ?: 0.0) + new) / 2
        buffers()
        val hot = HashSet<Int>()
        val newLoss = HashMap<Int, Double>()
        val newDelays = HashMap<Int, Double>()
        load.forEach { (id, l) ->
            val b = net.blocks[id] ?: return@forEach
            if (b.speed > 0 && l > b.capacity) hot += id
            if (b.type == BlockType.SCHEDULER) return@forEach
            // A queue keeps bursts, so it can be filled to the end, but a full one makes everybody wait.
            newLoss[id] = mix(loss[id], lossOf(l, if (b.type == BlockType.QUEUE) l else shaped[id] ?: 0.0, b.capacity))
            val use = if (b.speed <= 0) 0.0 else (l / b.capacity).coerceAtMost(1.0)
            newDelays[id] = if (b.type == BlockType.QUEUE) 1 + 90 * Math.pow(use, 5.0) else 0.3 + 5 * use * use * use
        }
        val newClassLoss = HashMap<Int, DoubleArray>()
        val newClassDelays = HashMap<Int, DoubleArray>()
        classes.forEach { (id, l) ->
            val speed = net.blocks.getValue(id).capacity
            var left = speed
            val lost = DoubleArray(3)
            val wait = DoubleArray(3)
            if (net.blocks.getValue(id).setup.isWeighted) {
                // Everybody has a share; what one does not take goes to the others.
                val got = DoubleArray(3)
                val need = l.copyOf()
                repeat(3) {
                    val open = (0..2).filter { need[it] > 0.001 }
                    val all = open.sumOf { WEIGHTS[it] }
                    val rest = speed - got.sum()
                    open.forEach { i -> val n = minOf(need[i], rest * WEIGHTS[i] / all); got[i] += n; need[i] -= n }
                }
                l.forEachIndexed { i, rate ->
                    lost[i] = mix(classLoss[id]?.get(i), if (rate <= 0) 0.0 else (1 - got[i] / rate).coerceAtLeast(0.0))
                    // A class that stays below its share waits only for the packet that is being sent.
                    val use = (rate / maxOf(speed * WEIGHTS[i], speed - l.sum() + rate)).coerceAtMost(1.0)
                    wait[i] = 2 + listOf(30.0, 50.0, 120.0)[i] * Math.pow(use, 5.0)
                }
            } else l.forEachIndexed { i, rate ->
                lost[i] = mix(classLoss[id]?.get(i), if (rate <= 0) 0.0 else (1 - left / rate).coerceAtLeast(0.0))
                val use = ((speed - left + rate) / speed).coerceAtMost(1.0)
                wait[i] = 0.5 + listOf(4.0, 30.0, 120.0)[i] * Math.pow(use, 5.0)
                left = (left - rate).coerceAtLeast(0.0)
            }
            newClassLoss[id] = lost
            newClassDelays[id] = wait
            newLoss[id] = (1 - speed / l.sum().coerceAtLeast(0.001)).coerceAtLeast(0.0)
        }
        wireLoss = wireLoad.mapNotNull { (id, l) ->
            val speed = wiresById[id]?.let { net.speed(it) }?.takeIf { it < 1e9 } ?: return@mapNotNull null
            if (speed <= 0) return@mapNotNull id to doubleArrayOf(1.0, 1.0)
            if (l.max() > speed) hot += id
            id to DoubleArray(2) { i -> mix(wireLoss[id]?.get(i), lossOf(l[i], wireShaped[id]?.get(i) ?: 0.0, speed)) }
        }.toMap()
        jammed = hot
        loss = newLoss; delays = newDelays; classLoss = newClassLoss; classDelays = newClassDelays
    }

    private fun note(block: Int, name: String, value: Double) { notes.getOrPut(block) { HashMap() }.merge(name, value, Double::plus) }

    private fun hasCpu(routes: Block): Boolean {
        val cpu = net.cpu(routes) ?: return false
        return (loss[cpu.id] ?: 0.0) < 0.3
    }

    /** A request "who has this address" leaves only when the outlet for unknown addresses leads through a copy to the ports. */
    private fun canAsk(arp: Block): Boolean {
        var at = net.far(arp.id, "unknown")?.second?.let { net.blocks[it.block] } ?: return false
        var isCopied = false
        repeat(5) {
            if (at.type.isBoard) return isCopied
            if (at.type == BlockType.COPY) isCopied = true
            val out = at.type.sockets.firstOrNull { it.way == Way.OUT && !it.isSide } ?: return false
            at = net.far(at.id, out.id)?.second?.let { net.blocks[it.block] } ?: return false
        }
        return false
    }

    private class Item(val block: Block, val socket: String, val packet: Packet, val share: Double, val step: Step?, val cause: Reason?, val depth: Int)

    private inner class Walk(val flow: Flow, val index: Int) {
        private val speed = pace[index]
        private val isElastic = flow.traffic == Traffic.WEB || flow.traffic == Traffic.VIDEO || flow.traffic == Traffic.BRANCH || flow.traffic == Traffic.SERVE
        private val queue = ArrayDeque<Item>()
        private var requested = 0.0
        private var arrived = 0.0
        private var success: Step? = null
        private var successShare = 0.0
        private var isExposed = false
        private val losses = LinkedHashMap<Pair<Reason, Int>, Pair<Double, Step>>()
        private val floods = HashSet<Pair<Int, Int>>()
        private var nextFlood = 1
        /** Somebody else's packet: our NAT leaves it alone. */
        private val isTransit = flow.traffic == Traffic.FOREIGN || net.blocks[flow.from]?.segment == Segment.ISP
        private val hasReply = flow.down > 0 && flow.traffic != Traffic.NOISE && flow.traffic != Traffic.JUNK && flow.traffic != Traffic.ATTACK

        fun go(): FlowResult {
            start()
            var steps = 0
            while (queue.isNotEmpty() && steps++ < 12_000) queue.removeFirst().let { if (it.share >= 0.0015 && it.depth < 1200) enter(it) }
            val share = (if (hasReply) arrived else requested).coerceIn(0.0, 1.0)
            val lost = losses.values.sumOf { it.first }
            val total = share * speed
            if (isElastic) {
                val jam = losses.filter { it.key.first in CONGESTION }.values.sumOf { it.first }
                through[index] = if (share + jam <= 0) 1.0 else share / (share + jam)
            }
            val scale = if (lost <= 0) 0.0 else ((1 - total) / lost).let { if (speed < 1) it else it.coerceAtMost(1.0) }
            val list = losses.map { (k, v) -> FlowResult.Loss(k.first, k.second, v.first * scale, v.second) }.filter { it.share > 0.001 }.sortedByDescending { it.share }
            return FlowResult(flow, total, success?.delay ?: 0.0, isExposed, list, success)
        }

        private fun start() {
            val t = flow.traffic
            val people = flow.from?.let { net.parties[flow.fromLine ?: it] }
            val from = people?.block
            if (from != null) {
                val ip = when {
                    t == Traffic.NOISE -> "255.255.255.255"
                    flow.to != null -> net.parties[flow.toLine ?: flow.to]?.let { net.ip(it) } ?: net.ip(net.blocks.getValue(flow.to))
                    else -> flow.dest.host
                }
                if (from.peer != null) net.exit(from.id)?.let { e ->
                    val fault = e.fault ?: Reason.NO_RETURN.takeIf { e.session?.announce != Session.Announce.ALL }
                    if (fault != null) return lose(fault, from.id, 1.0, Step(from.id, null, Packet(net.mac(people), "", net.ip(people), ip, t.proto, t.port), fault, null))
                }
                val p = Packet(net.mac(people), if (t == Traffic.NOISE) Net.BROADCAST else Net.GATEWAY, net.ip(people), ip, t.proto, t.port)
                if (people.wire == null && net.lines[from.id]?.let { it.wanted > 0 && world.bundles(from.id).isNotEmpty() } == true) return lose(Reason.NO_FREE_PORT, from.id, 1.0, Step(from.id, null, p, Reason.NO_FREE_PORT, null))
                leave(from, people.wire?.let { "line:${it.id}" } ?: "line", p, 1.0, null)
                return
            }
            if (flow.via != null) {
                // The neighbour believes that the way to the rest of the world lies through us.
                val exit = net.exit(flow.via)?.takeIf { it.device != null } ?: return
                val to = if (exit.kind == Peer.Kind.TRANSIT) Dest.VIDEO else Dest.REST
                val p = Packet(Net.GATEWAY, Net.routerMac(exit.device!!), Dest.NEIGHBOUR.host, to.host, t.proto, t.port, ttl = 57)
                return serve(Item(exit.block, "line", p, 1.0, null, null, 0)) { share, step -> leave(exit.block, "line", p, share, step) }
            }
            val target = flow.to ?: return
            val server = if (flow.isDevice) null else net.parties[flow.toLine ?: target]
            val key = if (flow.isDevice) "r$target" else Net.groupKey(server?.id ?: target)
            val ip = if (flow.isDevice) Net.deviceIp(target) else server?.let { net.ip(it) } ?: net.ip(net.blocks.getValue(target))
            val (exit, mac) = net.entry(key, flow.dest) ?: run {
                lose(Reason.NO_EXIT, target, 1.0, Step(target, null, Packet(Net.GATEWAY, "", flow.dest.host, ip, t.proto, t.port), Reason.NO_EXIT, null))
                return
            }
            val p = Packet(Net.GATEWAY, mac, if (t == Traffic.ATTACK) Net.ATTACKER else flow.dest.host, ip, t.proto, t.port, ttl = 57)
            serve(Item(exit, "line", p, 1.0, null, null, 0)) { share, step -> leave(exit, "line", p, share, step) }
        }

        private fun rate(i: Item): Double = (if (i.packet.isReply) flow.down else flow.up) * speed * i.share * if (i.packet.isEncrypted) 1.08 else 1.0

        private fun lose(reason: Reason, block: Int, share: Double, step: Step) {
            losses[reason to block] = (losses[reason to block]?.first ?: 0.0) + share to (losses[reason to block]?.second ?: step)
            note(block, "reason:${reason.name}", (if (step.packet.isReply) flow.down else flow.up) * speed * share)
        }

        private fun lose(i: Item, reason: Reason, share: Double = i.share) = lose(reason, i.block.id, share, Step(i.block.id, null, i.packet, reason, i.step))

        /** Counts the load of the block and lets through what it can carry. */
        private fun serve(i: Item, weight: Double = 1.0, next: (Double, Step?) -> Unit) {
            val b = i.block
            val r = rate(i) * weight
            load.merge(b.id, r, Double::plus)
            if (i.packet.smooth > 0) shaped.merge(b.id, r * i.packet.smooth, Double::plus)
            val lost = loss[b.id] ?: 0.0
            val limit = i.packet.limitedBy?.takeIf { b.type == BlockType.UPLINK && b.id !in jammed }
            if (lost > 0.001) { if (limit != null) lose(Reason.QUEUE_LIMIT, limit, i.share * lost, Step(limit, null, i.packet, Reason.QUEUE_LIMIT, i.step)) else lose(i, Reason.OVERLOAD, i.share * lost) }
            next(i.share * (1 - lost), i.step)
        }

        /** The packet leaves [b] through [socket]. [cause] explains why it took a side outlet. */
        private fun leave(b: Block, socket: String, p: Packet, share: Double, before: Step?, cause: Reason? = null, depth: Int = 0, wait: Double = delays[b.id] ?: 0.0) {
            if (share < 0.0015) return
            val step = Step(b.id, socket, p, null, before, (before?.delay ?: 0.0) + wait)
            val (wire, to) = net.far(b.id, socket) ?: run {
                val reason = cause ?: if (b.type.socket(socket)?.way == Way.LINE) Reason.NO_CABLE else Reason.NO_WIRE
                lose(reason, b.id, share, Step(b.id, socket, p, reason, before, step.delay))
                return
            }
            val target = net.blocks[to.block] ?: return
            val i = if (wire.a.block == b.id && wire.a.socket == socket.substringBefore(':')) 0 else 1
            val r = (if (p.isReply) flow.down else flow.up) * speed * share * if (p.isEncrypted) 1.08 else 1.0
            val many = if (p.isForAll && target.type == BlockType.SUBSCRIBERS) spread(wire.id) else 1.0
            wireLoad.getOrPut(wire.id) { DoubleArray(2) }[i] += r * many
            if (p.smooth > 0) wireShaped.getOrPut(wire.id) { DoubleArray(2) }[i] += r * p.smooth
            if (wire.brokenUntil > world.time) { lose(Reason.NO_CABLE, b.id, share, Step(b.id, socket, p, Reason.NO_CABLE, before, step.delay)); return }
            val lost = wireLoss[wire.id]?.get(i) ?: 0.0
            if (lost > 0.001) {
                val (reason, at) = if (p.limitedBy != null && wire.id !in jammed) Reason.QUEUE_LIMIT to p.limitedBy else (if (wire.link == Link.LOCAL) Reason.PORT_BUSY else Reason.LINE_BUSY) to b.id
                lose(reason, at, share * lost, Step(at, if (at == b.id) socket else null, p, reason, before, step.delay))
            }
            val q = if (wire.link == Link.LEASED && flow.traffic == Traffic.BRANCH && !p.isEncrypted) p.copy(isExposed = true) else p
            queue += Item(target, to.socket, q, share * (1 - lost), step, cause, depth + 1)
        }

        private fun spread(line: Int) = (1 + (hosts[line] ?: 0.0) / 12).coerceAtMost(12.0)

        private fun enter(i: Item) {
            val b = i.block
            val p = i.packet
            samples.getOrPut(b.id) { LinkedHashMap() }.let { if (it.size < 8) it.putIfAbsent("${p.srcIp}>${p.dstIp}:${p.port}", p) }
            fun on(socket: String, packet: Packet, share: Double, step: Step?, cause: Reason? = null) = leave(b, socket, packet, share, step, cause, i.depth)
            when (b.type) {
                BlockType.SUBSCRIBERS -> toSubscribers(i)
                BlockType.UPLINK -> toOutside(i)
                BlockType.TRUNK -> on(if (i.socket == "line") "far" else "line", p, i.share, i.step)
                BlockType.BGP -> Unit
                BlockType.PORTS, BlockType.PORTS48, BlockType.AGGREGATION, BlockType.PON -> if (i.socket == "tx") send(i) else receive(i)
                BlockType.LACP -> serve(i) { s, step -> on("out", p, s, step) }
                BlockType.MMU -> serve(i) { s, step -> on("out", p.copy(buffer = b.id), s, step) }
                BlockType.WRED -> serve(i) { s, step ->
                    val use = p.outPort?.let { beyond(it, portLoads0[it] ?: 0.0, loadBefore).second } ?: 0.0
                    val lost = if (!isElastic || p.mark == Mark.URGENT) 0.0 else ((use - 0.7) / 0.3).coerceIn(0.0, 1.0) * 0.12
                    note(b.id, "early", rate(i) * lost)
                    on("out", p, s * (1 - lost), step)
                    if (lost > 0.001) on("early", p, s * lost, step, Reason.EARLY_DROP)
                }
                BlockType.COPP -> {
                    // All packets for the processor share one limit.
                    val over = (1 - b.setup.limit / (loadBefore[b.id] ?: 0.0).coerceAtLeast(rate(i)).coerceAtLeast(0.01)).coerceAtLeast(0.0)
                    serve(i) { s, step ->
                        note(b.id, "over", rate(i) * over)
                        leave(b, "out", p, s * (1 - over), step, i.cause, i.depth)
                        if (over > 0) on("over", p, s * over, step, Reason.OVER_LIMIT)
                    }
                }
                BlockType.COPY -> serve(i) { s, step -> on("all", p.copy(isForAll = true, outPort = null), s, step) }
                BlockType.DROP -> {
                    note(b.id, "reason:${(i.cause ?: Reason.NO_WIRE).name}", rate(i))
                    load.merge(b.id, rate(i), Double::plus)
                    losses.merge((i.cause ?: Reason.NO_WIRE) to b.id, i.share to Step(b.id, null, p, i.cause ?: Reason.NO_WIRE, i.step)) { o, n -> o.first + n.first to o.second }
                }
                BlockType.MAC -> serve(i) { s, step -> mac(i, s, step) }
                BlockType.VLAN -> serve(i) { s, step ->
                    val own = p.inPort?.let { b.setup.vlans[it] }
                    val isForeign = if (own != null) p.vlan != null && p.vlan != own
                        else p.vlan != null && p.vlan !in b.setup.vlans.values && net.boards(b.device).sumOf { ports -> net.jacks(ports.id).count { "${ports.id}:$it" !in b.setup.vlans } } < 2
                    val q = p.copy(vlan = own ?: p.vlan, vlanBy = b.id)
                    note(b.id, "vlan:${q.vlan ?: 0}", rate(i))
                    if (isForeign) on("foreign", q, s, step, Reason.FOREIGN_VLAN) else on("own", q, s, step)
                }
                BlockType.ROUTES -> serve(i) { s, step -> route(i, s, step) }
                BlockType.ARP -> serve(i) { s, step ->
                    val isAsking = canAsk(b)
                    val key = p.nextMac ?: p.dstMac
                    arpHosts.getOrPut(b.id) { HashMap() }[key] = net.party(net.key(p.dstIp))?.hosts ?: 1.0
                    val miss = if (!isAsking) 1.0 else over(arpHosts.getValue(b.id).values.sum(), b)
                    on("known", p.copy(hasArp = true), s * (1 - miss), step)
                    if (miss > 0) on("unknown", p, s * miss, step, Reason.NO_ARP)
                    note(b.id, "miss", miss * rate(i))
                }
                BlockType.REWRITE -> serve(i) { s, step ->
                    when {
                        p.ttl <= 1 -> on("expired", p.copy(ttl = 0), s, step, Reason.TTL)
                        p.nextMac == null -> on("ready", p, s, step)
                        !p.hasArp -> lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.NO_ARP)
                        else -> on("ready", p.copy(
                            srcMac = if (net.party(net.key(p.dstIp))?.let { net.mac(it) } == p.nextMac) Net.GATEWAY else Net.routerMac(b.device ?: 0),
                            dstMac = p.nextMac, ttl = p.ttl - 1, isStale = false, nextMac = null
                        ), s, step)
                    }
                }
                BlockType.NAT -> serve(i) { s, step -> nat(i, s, step) }
                BlockType.ACL -> serve(i) { s, step ->
                    val n = b.setup.rules.indexOfFirst { fits(it.match, p) }
                    note(b.id, "rule:$n", rate(i))
                    if (n >= 0 && b.setup.rules[n].isPermit || b.setup.rules.isEmpty()) on("permit", p, s, step) else on("deny", p, s, step, Reason.DENIED)
                }
                BlockType.CPU -> serve(i) { s, step -> if (i.cause == null || i.cause == Reason.TO_DEVICE) { if (!flow.isDevice) lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.TO_DEVICE) } else lose(Item(b, i.socket, p, s, step, null, i.depth), i.cause) }
                BlockType.CLASSIFIER -> serve(i) { s, step ->
                    val mark = when {
                        p.mark != null -> p.mark
                        p.isEncrypted -> Mark.NORMAL
                        flow.traffic == Traffic.VOICE -> Mark.URGENT
                        flow.traffic == Traffic.BRANCH || flow.traffic == Traffic.SERVE -> Mark.IMPORTANT
                        else -> Mark.NORMAL
                    }
                    note(b.id, "class:${mark.name}", rate(i))
                    on(mark.name.lowercase(), p.copy(mark = mark), s, step)
                }
                BlockType.SCHEDULER -> {
                    val mark = Mark.entries.first { it.name.lowercase() == i.socket }
                    val r = rate(i)
                    load.merge(b.id, r, Double::plus)
                    classes.getOrPut(b.id) { DoubleArray(3) }[mark.ordinal] += r
                    note(b.id, "class:${mark.name}", r)
                    val lost = classLoss[b.id]?.get(mark.ordinal) ?: 0.0
                    leave(b, "out", p.copy(smooth = 1.0), i.share * (1 - lost), i.step, null, i.depth, classDelays[b.id]?.get(mark.ordinal) ?: 0.0)
                    if (lost > 0.001) on("over", p, i.share * lost, i.step, Reason.OVERFLOW)
                }
                BlockType.QUEUE -> {
                    load.merge(b.id, rate(i), Double::plus)
                    val lost = loss[b.id] ?: 0.0
                    on("out", p.copy(smooth = 1.0), i.share * (1 - lost), i.step)
                    if (lost > 0.001) on("over", p, i.share * lost, i.step, Reason.OVERFLOW)
                }
                BlockType.LIMITER -> serve(i) { s, step ->
                    val over = (1 - b.setup.limit / rate(i).coerceAtLeast(0.01)).coerceAtLeast(0.0)
                    note(b.id, "over", rate(i) * over)
                    on("ok", p, s * (1 - over), step)
                    if (over > 0) on("over", p, s * over, step, Reason.OVER_LIMIT)
                }
                BlockType.ANALYZER -> load.merge(b.id, rate(i), Double::plus)
                BlockType.CACHE -> serve(i) { s, step ->
                    val hit = if (p.isReply || p.isEncrypted || isTransit || !Net.isOutside(net.key(p.dstIp))) 0.0 else when (flow.traffic) {
                        Traffic.VIDEO -> 0.65 - 0.4 / b.level
                        Traffic.WEB -> 0.3 - 0.2 / b.level
                        else -> 0.0
                    }
                    note(b.id, "hit", hit * flow.down * speed * s)
                    note(b.id, "asked", if (p.isReply) 0.0 else flow.down * speed * s)
                    if (hit > 0) {
                        requested += s * hit
                        on("hit", reply(p, Net.GATEWAY).copy(isLocal = true, vlanBy = p.vlanBy), s * hit, step)
                    }
                    on("miss", p, s * (1 - hit), step)
                }
                BlockType.CRYPTO -> serve(i) { s, step ->
                    val isHome = net.party(net.key(p.dstIp))?.block?.place == b.place
                    val q = when {
                        p.isEncrypted && isHome -> p.copy(isEncrypted = false)
                        !p.isEncrypted && !isHome && flow.traffic == Traffic.BRANCH -> p.copy(isEncrypted = true)
                        else -> p
                    }
                    if (q.isEncrypted) note(b.id, "secret", rate(i))
                    on("out", q, s, step)
                }
                BlockType.BALANCER -> serve(i) { s, step ->
                    val outs = listOf("a", "b").filter { net.far(b.id, it) != null }.ifEmpty { listOf("a") }
                    outs.forEach { on(it, p, s / outs.size, step) }
                }
            }
        }

        private fun over(need: Double, b: Block) = (1 - b.type.recordsAt(b.level) / need.coerceAtLeast(1.0)).coerceAtLeast(0.0)

        private fun receive(i: Item) = serve(i) { s, step ->
            val b = i.block
            val p = i.packet
            note(b.id, "jack:${i.socket}", rate(i))
            if (p.flood != 0 && !floods.add(p.flood to (b.device ?: b.id))) {
                // The same frame has come back: without protection copies breed until nothing else fits.
                if (Research.LOOP_GUARD !in world.research) { storms += b.id; lose(i, Reason.LOOP, s) }
                return@serve
            }
            val q = p.copy(inPort = "${b.id}:${i.socket}")
            if (net.far(b.id, "mirror") != null) net.far(b.id, "mirror")?.let { (w, to) ->
                wireLoad.getOrPut(w.id) { DoubleArray(2) }[0] += rate(i)
                net.blocks[to.block]?.let { if (it.type == BlockType.ANALYZER) { load.merge(it.id, rate(i), Double::plus); note(it.id, "kind:${flow.traffic.name}", rate(i)) } }
            }
            leave(b, "rx", q, s, step, null, i.depth)
        }

        private fun send(i: Item) {
            val b = i.block
            val p = i.packet
            fun clean(ref: String): Packet {
                val own = p.vlanBy?.let { net.blocks[it]?.setup?.vlans?.get(ref) }
                return p.copy(inPort = null, outPort = null, isForAll = false, vlanBy = null, isRouted = false, nextMac = null, hasArp = false, isLocal = false, buffer = null, limitedBy = null,
                    vlan = if (own != null && own == p.vlan) null else p.vlan)
            }
            fun isOpen(ref: String): Boolean {
                val table = p.vlanBy?.let { net.blocks[it]?.setup?.vlans } ?: return true
                val own = table[ref] ?: return true
                return own == p.vlan
            }
            if (p.isForAll) {
                // All boards of a device hang on one bus, so a copy for everybody reaches the ports of each.
                val boards = net.boards(b.device).ifEmpty { listOf(b) }.associateWith { o -> net.jacks(o.id).filter { "${o.id}:$it" != p.inPort && isOpen("${o.id}:$it") } }
                val id = if (p.flood != 0) p.flood else nextFlood++
                floods.add(id to (b.device ?: b.id))
                if (boards.values.all { it.isEmpty() }) return serve(i) { s, step -> lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.NO_CABLE, s) }
                boards.filter { it.value.isNotEmpty() }.forEach { (o, jacks) ->
                    val weight = jacks.sumOf { j -> net.far(o.id, j)?.takeIf { net.blocks[it.second.block]?.type == BlockType.SUBSCRIBERS }?.let { spread(it.first.id) } ?: 1.0 }
                    serve(Item(o, "tx", p, i.share, i.step, i.cause, i.depth), weight) { s, step ->
                        jacks.forEach { j ->
                            note(o.id, "jack:$j", rate(i))
                            // Copies for many neighbours load the cable, the packet itself is one.
                            leave(o, j, clean("${o.id}:$j").copy(flood = id, isForAll = true), s, step, null, i.depth)
                        }
                    }
                }
                return
            }
            val out = p.outPort
            val o = out?.substringBefore(':')?.toIntOrNull()?.let { net.blocks[it] }?.takeIf { it.device == b.device } ?: b
            serve(Item(o, "tx", p, i.share, i.step, i.cause, i.depth)) { s, step ->
                when {
                    out == null -> lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.NO_PORT)
                    !isOpen(out) -> lose(Item(o, i.socket, p, s, step, null, i.depth), Reason.WRONG_VLAN)
                    else -> out.substringAfter(':').let { j ->
                        note(o.id, "jack:$j", rate(i))
                        portLoads.merge(out, rate(i), Double::plus)
                        var q = clean(out)
                        var wait = delays[o.id] ?: 0.0
                        if (p.buffer != null) {
                            asked.getOrPut(p.buffer) { HashMap() }.merge(out, rate(i), Double::plus)
                            queues[p.buffer]?.get(out)?.let { x ->
                                // A marked packet has a queue of its own on the port and does not wait behind the others.
                                wait += if (p.mark == Mark.URGENT) minOf(1.0, x.delay) else x.delay
                                q = q.copy(smooth = maxOf(q.smooth, x.share), limitedBy = p.buffer.takeIf { x.share < 0.97 })
                            }
                        }
                        leave(o, j, q, s, step, null, i.depth, wait)
                    }
                }
            }
        }

        private fun mac(i: Item, s: Double, step: Step?) {
            val b = i.block
            val p = i.packet
            val table = macs.getOrPut(b.id) { LinkedHashMap() }
            if (p.inPort != null && p.srcMac != Net.BROADCAST) {
                table.putIfAbsent(p.srcMac, p.inPort)
                macHosts.getOrPut(b.id) { HashMap() }[p.srcMac] = listOfNotNull(flow.from?.let { net.parties[flow.fromLine ?: it] }, flow.to?.takeIf { !flow.isDevice }?.let { net.parties[flow.toLine ?: it] }).firstOrNull { net.mac(it) == p.srcMac }?.hosts ?: 1.0
            }
            val out = table[p.dstMac]?.takeIf { ref -> ref.split(':').let { net.cable(it[0].toInt(), it[1]) != null } }
            val miss = if (p.dstMac == Net.BROADCAST || out == null) 1.0 else maxOf(0.02, over(macHosts[b.id].orEmpty().values.sum(), b))
            note(b.id, "miss", miss * rate(i))
            if (out != null && miss < 1) {
                // A frame for the side it came from stays there.
                if (out != p.inPort) leave(b, "found", p.copy(outPort = out), s * (1 - miss), step, null, i.depth)
                else if (p.flood == 0) lose(i, Reason.LOOP, s)
            }
            if (out != p.inPort || out == null) leave(b, "unknown", p, s * miss, step, Reason.UNKNOWN_MAC, i.depth)
        }

        private fun route(i: Item, s: Double, step: Step?) {
            val b = i.block
            val p = i.packet
            if (p.dstMac == Net.BROADCAST) return
            if (!p.isLocal && p.dstMac != Net.GATEWAY && p.dstMac != Net.routerMac(b.device ?: 0)) {
                // Flooded copies for others end here quietly.
                if (!p.isForAll && p.flood == 0) lose(i, Reason.WRONG_MAC, s)
                return
            }
            val key = net.key(p.dstIp)
            val people = net.party(key)
            val isSelf = key == "r${b.device}" || key[0] == 'n' && net.blocks[key.drop(1).toInt()]?.device == b.device
            note(b.id, "route:${if (isSelf) "self" else people?.let { Net.groupKey(it.block.id) } ?: key}", rate(i))
            if (isSelf) return leave(b, "self", p, s, step, Reason.TO_DEVICE, i.depth)
            val hop = lookup(b, key) ?: return leave(b, "none", p, s, step, Reason.NO_ROUTE, i.depth)
            leave(b, "route", p.copy(outPort = hop.jack, isForAll = false, isRouted = true, nextMac = hop.mac, hasArp = false, isStale = true, vlan = null, vlanBy = null, flood = 0), s, step, null, i.depth)
        }

        private fun lookup(b: Block, key: String): Net.Hop? {
            val device = b.device ?: return null
            val isAuto = b.setup.isAuto && Research.DYNAMIC in world.research && hasCpu(b)
            if (Net.isOutside(key)) {
                b.setup.routes[Net.INTERNET]?.let { return net.exitVia(device, it) }
                return net.exitFrom(device, Net.dest(key), hears = net.speaker(b) != null && hasCpu(b), knowsFar = isAuto)
            }
            b.setup.routes[net.party(key)?.let { Net.groupKey(it.block.id) } ?: key]?.let { ref -> return net.hop(device, key, ref) ?: Net.Hop(ref, Net.GATEWAY, 0.0, 0, true) }
            return net.hop(device, key)?.takeIf { it.isDirect && key[0] != 'n' || isAuto }
        }

        private fun nat(i: Item, s: Double, step: Step?) {
            val b = i.block
            val p = i.packet
            val mine = Net.natIp(b.id)
            if (i.socket == "outside") {
                if (p.dstIp != mine) return leave(b, "toInside", p, s, step, null, i.depth)
                if (p.nat != b.id || p.original == null) return leave(b, "none", p, s, step, Reason.NO_ENTRY, i.depth)
                return leave(b, "toInside", p.copy(dstIp = p.original, nat = null, original = null), s, step, null, i.depth)
            }
            val isServer = flow.to != null && flow.from == null
            if (!Net.isOutside(net.key(p.dstIp)) || isServer || isTransit || p.nat != null) return leave(b, "toOutside", p, s, step, null, i.depth)
            if (!p.isRouted) return leave(b, "none", p, s, step, Reason.NOT_ROUTED, i.depth)
            val table = natHosts.getOrPut(b.id) { HashMap() }
            flow.from?.let { table[flow.fromLine ?: it] = hosts[flow.fromLine ?: it] ?: 0.0 }
            val full = over(table.values.sum() * NAT_PER_HOST, b)
            note(b.id, "translated", rate(i) * (1 - full))
            leave(b, "toOutside", p.copy(srcIp = mine, nat = b.id, original = p.srcIp), s * (1 - full), step, null, i.depth)
            if (full > 0) leave(b, "none", p, s * full, step, Reason.TABLE_FULL, i.depth)
        }

        private fun fits(match: Rule.Match, p: Packet) = when (match) {
            Rule.Match.ANY -> true
            Rule.Match.PORT_445 -> !p.isEncrypted && p.port == 445
            Rule.Match.PORT_23 -> !p.isEncrypted && p.port == 23
            Rule.Match.ATTACKER_NET -> p.srcIp == Net.ATTACKER
            Rule.Match.PRIVATE_SOURCE -> Net.isPrivate(p.srcIp)
            Rule.Match.VOICE -> !p.isEncrypted && p.port == Traffic.VOICE.port
        }

        private fun reply(p: Packet, from: String) = Packet(
            srcMac = from, dstMac = p.srcMac, srcIp = p.dstIp, dstIp = p.srcIp, proto = p.proto, port = p.port, ttl = 57, vlan = p.vlan,
            isReply = true, nat = p.nat, original = p.original, isExposed = p.isExposed
        )

        private fun done(i: Item, step: Step?, s: Double) {
            if (s > successShare) { success = Step(i.block.id, null, i.packet, null, step); successShare = s }
            isExposed = isExposed || i.packet.isExposed
        }

        private fun toOutside(i: Item) {
            val b = i.block
            val p = i.packet
            if (p.dstMac == Net.BROADCAST) return serve(i) { _, _ -> }
            val key = net.key(p.dstIp)
            val isForNet = Net.isOutside(key)
            if (p.isStale && isForNet) return lose(i, Reason.WRONG_MAC)
            if (p.dstMac != Net.GATEWAY) { if (p.flood == 0 && !p.isForAll) lose(i, Reason.WRONG_MAC); return }
            if (!isForNet) return lose(i, Reason.NO_ROUTE)
            val exit = net.exit(b.id) ?: return
            exit.fault?.let { return lose(i, it) }
            val dest = Net.dest(key)
            if (!exit.carries(dest)) return lose(i, if (exit.isHijacked) Reason.HIJACKED else Reason.NO_ROUTE)
            if (p.isEncrypted) return lose(i, Reason.ENCRYPTED)
            if (Net.isPrivate(p.srcIp)) return lose(i, Reason.PRIVATE_SOURCE)
            serve(i) { s, step ->
                if (p.isReply) { arrived += s; done(i, step, s); return@serve }
                val fresh = s.coerceAtMost((1 - requested).coerceAtLeast(0.0))
                requested += fresh
                if (p.nat == null && flow.traffic == Traffic.WEB && flow.dest == Dest.REST && !isTransit) publicHosts += fresh * (hosts[flow.fromLine ?: flow.from] ?: 0.0)
                if (!hasReply) return@serve done(i, step, fresh)
                val seen = Step(b.id, null, p, null, step)
                val way = net.back(exit, dest) ?: return@serve lose(Reason.NO_RETURN, b.id, fresh, Step(b.id, null, p, Reason.NO_RETURN, seen))
                val from = way.block
                val back = reply(p, Net.GATEWAY).let { if (from.id == b.id) it else it.copy(dstMac = Net.routerMac(way.device!!)) }
                serve(Item(from, "line", back, fresh, seen, null, i.depth)) { s2, step2 -> leave(from, "line", back, s2, step2, null, i.depth, (delays[from.id] ?: 0.0) + (from.peer?.delay ?: 0.0)) }
            }
        }

        private fun toSubscribers(i: Item) {
            val b = i.block
            val p = i.packet
            val line = i.socket.substringAfter(':', "").toIntOrNull() ?: b.id
            val isMine = net.key(p.dstIp) == Net.groupKey(line)
            if (p.dstMac == Net.BROADCAST) return
            if (!isMine) {
                if (p.flood != 0 || p.isForAll) {
                    if (flow.from != b.id && flow.to != b.id) leaks.merge(b.id, rate(i), Double::plus)
                } else lose(i, Reason.WRONG_MAC)
                return
            }
            if (p.vlan != null) return lose(i, Reason.TAGGED)
            if (p.isEncrypted) return lose(i, Reason.ENCRYPTED)
            if (p.dstMac != net.mac(line)) return lose(i, Reason.WRONG_MAC)
            if (p.isReply) { arrived += i.share; done(i, i.step, i.share); return }
            val fresh = i.share.coerceAtMost((1 - requested).coerceAtLeast(0.0))
            requested += fresh
            if (!hasReply) return done(i, i.step, fresh)
            leave(b, i.socket, reply(p, net.mac(line)).copy(dstMac = Net.GATEWAY, ttl = 64), fresh, Step(b.id, null, p, null, i.step), null, i.depth)
        }
    }

    companion object {
        /** Traffic comes in bursts: without a queue before it a block uses only this part of its speed. */
        const val BURSTY = 0.8
        const val NAT_PER_HOST = 2.0
        private val STEPS = doubleArrayOf(0.5, 0.45, 0.4, 0.35, 0.3, 0.25, 0.2, 0.15, 0.1, 0.07, 0.05)
        private val CONGESTION = setOf(Reason.OVERLOAD, Reason.LINE_BUSY, Reason.OVERFLOW, Reason.PORT_BUSY, Reason.QUEUE_LIMIT, Reason.EARLY_DROP)
        /** Seconds of a burst a busy port has to keep. */
        private const val BURST = 0.02
        private val WEIGHTS = doubleArrayOf(0.6, 0.3, 0.1)
    }
}

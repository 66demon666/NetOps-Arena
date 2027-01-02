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
    /** A port of the own device gets more than it can send: no memory helps for long. */
    PORT_BUSY,
    /** The port is fast enough, but a burst does not fit into its queue in the MMU. */
    QUEUE_LIMIT,
    EARLY_DROP,
    /** Nobody has given the subscribers a port. */
    NO_FREE_PORT,
    /** The cable in the ground is torn. */
    DUG,
    /** The device has no power. */
    NO_POWER,
    /** The fitters have not finished the cable, or it is torn. */
    LINE_DOWN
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
    /** It has waited in the queue for this line already, so the line itself loses nothing more. */
    val isQueued: Boolean = false,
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
    /** Groups that share a segment with strangers: they see each other's broadcasts. */
    val mixed: Set<Int> = emptySet(),
    /** Subscribers with and without a port, by block, and how many are behind every cable. */
    val lines: Map<Int, Lines> = emptyMap(),
    val hosts: Map<Int, Double> = emptyMap(),
    /** Mbit/s every cable can carry in one direction. */
    val speeds: Map<Int, Double> = emptyMap(),
    /** Queues of ports in the memory of every MMU, by "board:jack", and [SHAPE] for what comes from other networks. */
    val queues: Map<Int, Map<String, PortQueue>> = emptyMap(),
    /** Mbit/s of the other direction: what a board sends and what comes from another network. */
    val back: Map<Int, Double> = emptyMap()
) {
    /** One queue of a port. [rate] is what comes, [wanted] what would come if nobody had slowed down, [service] what the line can take from it, Mbit/s; [used] and [limit] are KB of the memory, [delay] is ms. */
    class Queue(val rate: Double, val wanted: Double, val service: Double, val used: Double, val limit: Double, val delay: Double, val loss: Double) {
        val use: Double get() = if (service <= 0) (if (rate > 0) 2.0 else 0.0) else rate / service
        /** More wants to go than the line can ever send. */
        val isShort: Boolean get() = wanted > service
        /** Share of what wants to go that does not get through. Files and films slow down instead of being lost, so [loss] alone would show a full queue as a healthy one. */
        val missing: Double get() = if (wanted > 0 && (isShort || used >= limit * 0.95)) maxOf(loss, 1 - rate * (1 - loss) / wanted) else loss
    }

    /** Everything that waits for one port. Without a scheduler all packets stand in the last of the three queues, see [Mark]. */
    class PortQueue(val speed: Double, val queues: List<Queue>, val isSorted: Boolean) {
        val rate: Double get() = queues.sumOf { it.rate }
        val used: Double get() = queues.sumOf { it.used }
        val use: Double get() = if (speed <= 0) 0.0 else rate / speed
        val loss: Double get() = if (rate <= 0) 0.0 else queues.sumOf { it.rate * it.loss } / rate
        val missing: Double get() = queues.sumOf { it.wanted }.let { all -> if (all <= 0) 0.0 else queues.sumOf { it.wanted * it.missing } / all }
        val isShort: Boolean get() = queues.any { it.isShort }
    }

    companion object { const val SHAPE = "shape" }

    /** How busy a cable is in its heavier direction. */
    fun useOf(wire: Int): Double = (wires[wire]?.max() ?: 0.0) / (speeds[wire] ?: Double.MAX_VALUE)

    /** How busy a block is, 1 is the limit. */
    fun use(block: Block): Double = if (block.speed <= 0) 0.0 else (load[block.id] ?: 0.0) / block.speed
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
    /** Mbit/s of every mark that want to leave through a port, by MMU; the second three are the same without slowing down. */
    private var asked = HashMap<Int, HashMap<String, DoubleArray>>()
    /** What every block has got. Both directions of a board and of a cable to another network are counted apart: what a board sends and what comes from outside has the number with a minus. */
    private var load = HashMap<Int, Double>()
    private var wireLoad = HashMap<Int, DoubleArray>()
    private var loadBefore: Map<Int, Double> = emptyMap()
    private var loss: Map<Int, Double> = emptyMap()
    private var wireLoss: Map<Int, DoubleArray> = emptyMap()
    private var delays: Map<Int, Double> = emptyMap()
    /** Share of the packets of routing protocols that do not reach the processor, by processor. */
    private var deaf: Map<Int, Double> = emptyMap()
    private val memories: Map<Int?, Block> = world.blocks.filter { it.type == BlockType.MMU }.associateBy { it.device }
    private val schedulers: Map<Int?, Block> = world.blocks.filter { it.type == BlockType.SCHEDULER && net.isOn(it) }.associateBy { it.device }
    private var notes = HashMap<Int, HashMap<String, Double>>()
    private var samples = HashMap<Int, LinkedHashMap<String, Packet>>()
    private var leaks = HashMap<Int, Double>()
    private var publicHosts = 0.0
    private val mixed = HashSet<Int>()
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
    /** What has made the sender of a flow slow down: at a lower speed the jam itself is not seen any more. */
    private var jams = arrayOfNulls<Map<Pair<Reason, Int>, Pair<Double, Step>>>(0)

    fun run(flows: List<Flow> = Demand.flows(world, net)): Report {
        var results = emptyList<FlowResult>()
        pace = DoubleArray(flows.size) { 1.0 }
        through = DoubleArray(flows.size) { 1.0 }
        jams = arrayOfNulls(flows.size)
        fun look() {
            loadBefore = load
            load = HashMap(); wireLoad = HashMap()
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
        fun widest(m: Map<Int, Double>) = m.keys.map { Math.abs(it) }.toSet().associateWith { maxOf(m[it] ?: 0.0, m[-it] ?: 0.0) }
        return Report(results, widest(load), widest(loss), wireLoad, notes, samples.mapValues { it.value.values.toList() }, leaks, publicHosts, storms.toSet(), mixed.toSet(), net.lines, hosts,
            world.wires.associate { it.id to net.speed(it) / (net.trunks[it.id]?.size ?: 1) }, queues, load.filterKeys { it < 0 }.mapKeys { -it.key })
    }

    /** Speed of the line behind a port: the port, the channel to another point or the port of another network, whichever is slower. */
    private fun lineOf(ref: String): Double = lines.getOrPut(ref) {
        val (wire, to) = ref.split(':').let { net.far(it[0].toInt(), it[1]) } ?: return@getOrPut 1.0
        val own = net.speed(wire).coerceAtMost(1e6)
        val far = net.blocks.getValue(to.block)
        when (far.type) {
            BlockType.UPLINK -> minOf(own, far.speed)
            BlockType.TRUNK -> minOf(own, net.far(far.id, if (to.socket == "line") "far" else "line")?.let { net.speed(it.first) } ?: own)
            else -> own
        }
    }
    private val lines = HashMap<String, Double>()

    /** Divides the line between the queues and the memory of every MMU between the ports: a queue has its reserve and then not more than alpha of what is still free. */
    private fun buffers() {
        queues = asked.mapValues { (id, ports) ->
            val mmu = net.blocks.getValue(id)
            val order = schedulers[mmu.device]
            val memory = mmu.type.memoryAt(mmu.level)
            val count = net.boards(mmu.device).sumOf { it.type.access + it.type.fast }.coerceAtLeast(1)
            val reserve = minOf(mmu.setup.reserve.toDouble(), memory / count / 2)
            val shared = memory - reserve * count
            val speeds = ports.keys.associateWith { if (it == Report.SHAPE) order!!.setup.shape.toDouble() else lineOf(it) }
            val service = ports.mapValues { (ref, rates) -> divide(speeds.getValue(ref), rates.copyOf(3), order?.setup?.isWeighted == true) }
            val need = ports.mapValues { (ref, rates) -> DoubleArray(3) { i ->
                val s = service.getValue(ref)[i]
                val use = if (s <= 0) 1.3 else (rates[i] / s).coerceAtMost(1.3)
                if (rates[i] <= 0) 0.0 else s * 125 * (BURST * Math.pow(use, 4.0) + standing(use))
            } }
            var free = shared
            repeat(30) {
                val taken = need.values.sumOf { l -> l.sumOf { (minOf(it, reserve + mmu.setup.alpha * free) - reserve).coerceAtLeast(0.0) } }
                free = (free + (shared - taken).coerceIn(0.0, shared)) / 2
            }
            val limit = reserve + mmu.setup.alpha * free
            val old = queues[id]
            ports.mapValues { (ref, rates) ->
                val speed = speeds.getValue(ref)
                Report.PortQueue(speed, List(3) { i ->
                    val s = service.getValue(ref)[i]
                    val before = old?.get(ref)?.queues?.get(i)
                    val used = minOf(need.getValue(ref)[i], limit).let { u -> before?.let { (it.used + u) / 2 } ?: u }
                    val burst = s * 125 * BURST * Math.pow((if (s <= 0) 1.0 else rates[i] / s).coerceAtMost(1.3), 4.0)
                    val usable = s * (BURSTY + (1 - BURSTY) * if (burst <= 0) 1.0 else (limit / burst).coerceAtMost(1.0))
                    val lost = if (rates[i] <= 0) 0.0 else (1 - usable / rates[i]).coerceAtLeast(0.0)
                    Report.Queue(rates[i], rates[i + 3], s, used, limit, if (s <= 0) 0.0 else used / (s * 125) * 1000, ((before?.loss ?: 0.0) + lost) / 2)
                }, order != null)
            }
        }
    }

    /** What the line can take from each of the three queues: the first ones before the others, or everybody a share. */
    private fun divide(speed: Double, rates: DoubleArray, isWeighted: Boolean): DoubleArray {
        if (!isWeighted) {
            var left = speed
            return DoubleArray(3) { i -> left.also { left = (left - rates[i]).coerceAtLeast(0.0) } }
        }
        // What one does not take goes to the others.
        val got = DoubleArray(3)
        val need = rates.copyOf()
        repeat(3) {
            val open = (0..2).filter { need[it] > 0.001 }
            val all = open.sumOf { WEIGHTS[it] }
            val rest = speed - got.sum()
            open.forEach { i -> val n = minOf(need[i], rest * WEIGHTS[i] / all); got[i] += n; need[i] -= n }
        }
        return DoubleArray(3) { i -> maxOf(got[i], speed * WEIGHTS[i], speed - got.sum() + got[i]) .let { if (need[i] > 0.001) got[i] else it } }
    }

    private fun settle() {
        storms.forEach { id -> net.blocks[id]?.let { b -> listOf(id, -id).forEach { load[it] = (load[it] ?: 0.0) + b.speed * 4 } } }
        // The processor also works for its own protocols.
        val newDeaf = HashMap<Int, Double>()
        val ears = HashMap<Int, Double>()
        world.blocks.filter { it.type == BlockType.CPU }.forEach { cpu ->
            val guard = net.at(cpu.device, BlockType.COPP).firstOrNull { net.isOn(it) }
            val talks = net.at(cpu.device, BlockType.BGP).sumOf { it.setup.sessions.size } + net.at(cpu.device, BlockType.ROUTES).count { it.setup.isAuto }
            val kinds = mapOf(Control.ROUTING to talks * TALK, Control.ARP to 0.5)
            kinds.forEach { (c, rate) ->
                val got = guard?.let { minOf(rate, it.setup.limitOf(c).toDouble()) } ?: rate
                load.merge(cpu.id, got, Double::plus)
                note((guard ?: cpu).id, "control:${c.name}", rate)
                if (guard != null && rate > got) note(guard.id, "cut:${c.name}", rate - got)
                if (c == Control.ROUTING && rate > 0) ears[cpu.id] = got / rate
            }
        }
        // A block may be crossed several times, so its losses are brought in by halves: otherwise they swing from pass to pass.
        fun mix(old: Double?, new: Double) = ((old ?: 0.0) + new) / 2
        buffers()
        val newLoss = HashMap<Int, Double>()
        val newDelays = HashMap<Int, Double>()
        load.forEach { (id, l) ->
            val b = net.blocks[Math.abs(id)] ?: return@forEach
            if (b.speed <= 0) { newDelays[id] = 0.1; return@forEach }
            newLoss[id] = mix(loss[id], (1 - b.speed / l.coerceAtLeast(0.001)).coerceAtLeast(0.0))
            val use = (l / b.speed).coerceAtMost(1.0)
            // At the operator everybody waits in one queue.
            newDelays[id] = if (id < 0 && b.type == BlockType.UPLINK) 1000 * (BURST * Math.pow(use, 4.0) + standing(use)) else 0.1 + 2 * use * use * use
        }
        wireLoss = wireLoad.mapNotNull { (id, l) ->
            val speed = wiresById[id]?.let { net.speed(it) }?.takeIf { it < 1e9 } ?: return@mapNotNull null
            if (speed <= 0) return@mapNotNull id to doubleArrayOf(1.0, 1.0)
            id to DoubleArray(2) { i -> mix(wireLoss[id]?.get(i), (1 - speed / l[i].coerceAtLeast(0.001)).coerceAtLeast(0.0)) }
        }.toMap()
        loss = newLoss; delays = newDelays
        ears.forEach { (id, heard) -> newDeaf[id] = 1 - heard * (1 - (newLoss[id] ?: 0.0)); note(id, DEAF, newDeaf.getValue(id)) }
        deaf = newDeaf
    }

    private fun note(block: Int, name: String, value: Double) { notes.getOrPut(block) { HashMap() }.merge(name, value, Double::plus) }

    private fun hasCpu(routes: Block): Boolean {
        val cpu = net.cpu(routes) ?: return false
        return (deaf[cpu.id] ?: 0.0) < 0.3
    }

    /** A request "who has this address" leaves only when the outlet for unknown addresses leads through a copy to the ports. */
    private fun canAsk(arp: Block): Boolean {
        var at = net.far(arp.id, "unknown")?.second?.let { net.blocks[it.block] } ?: return false
        var isCopied = false
        repeat(12) {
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
            if (isElastic) {
                val jam = losses.filter { it.key.first in CONGESTION }.values.sumOf { it.first }
                through[index] = if (share + jam <= 0) 1.0 else share / (share + jam)
            }
            if (isElastic) losses.filter { it.key.first in CONGESTION && it.value.first > 0.02 }.let { if (it.isNotEmpty()) jams[index] = it else if (speed < 1) jams[index]?.forEach { (k, v) -> losses.putIfAbsent(k, v) } }
            val lost = losses.values.sumOf { it.first }
            val total = share * speed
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
                return serve(Item(exit.block, "line", p, 1.0, null, null, 0), isBack = true) { share, step -> leave(exit.block, "line", p, share, step, wait = delays[-exit.block.id] ?: 0.0) }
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
            serve(Item(exit, "line", p, 1.0, null, null, 0), isBack = true) { share, step -> leave(exit, "line", p, share, step, wait = delays[-exit.id] ?: 0.0) }
        }

        private fun rate(i: Item): Double = (if (i.packet.isReply) flow.down else flow.up) * speed * i.share * if (i.packet.isEncrypted) 1.08 else 1.0

        private fun lose(reason: Reason, block: Int, share: Double, step: Step) {
            losses[reason to block] = (losses[reason to block]?.first ?: 0.0) + share to (losses[reason to block]?.second ?: step)
            note(block, "reason:${reason.name}", (if (step.packet.isReply) flow.down else flow.up) * speed * share)
        }

        private fun lose(i: Item, reason: Reason, share: Double = i.share) = lose(reason, i.block.id, share, Step(i.block.id, null, i.packet, reason, i.step))

        /** Counts the load of the block and lets through what it can carry. [isBack] is the other direction of a board or of a cable to another network. */
        private fun serve(i: Item, isBack: Boolean = false, next: (Double, Step?) -> Unit) {
            val b = i.block
            val key = if (isBack) -b.id else b.id
            load.merge(key, rate(i), Double::plus)
            val lost = if (i.packet.isQueued) 0.0 else loss[key] ?: 0.0
            if (lost > 0.001) lose(i, Reason.OVERLOAD, i.share * lost)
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
            val many = if (p.isForAll) copies(wire) else 1.0
            wireLoad.getOrPut(wire.id) { DoubleArray(2) }[i] += r * many
            if (wire.brokenUntil > world.time) (if (wire.link == Link.LOCAL) Reason.NO_CABLE else Reason.LINE_DOWN).let { lose(it, b.id, share, Step(b.id, socket, p, it, before, step.delay)); return }
            if (net.isOff(to.block)) { lose(Reason.NO_POWER, to.block, share, Step(to.block, null, p, Reason.NO_POWER, step)); return }
            val lost = if (p.isQueued) 0.0 else wireLoss[wire.id]?.get(i) ?: 0.0
            if (lost > 0.001) (if (wire.link == Link.LOCAL) Reason.PORT_BUSY else Reason.LINE_BUSY).let { lose(it, b.id, share * lost, Step(b.id, socket, p, it, before, step.delay)) }
            val q = if (wire.link == Link.LEASED && flow.traffic == Traffic.BRANCH && !p.isEncrypted) p.copy(isExposed = true) else p
            queue += Item(target, to.socket, q, share * (1 - lost), step, cause, depth + 1)
        }

        /** A frame for everybody goes to every port of a bundle. */
        private fun copies(wire: Wire) = wire.ports.size.coerceAtLeast(1).toDouble()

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
                BlockType.LACP, BlockType.MMU, BlockType.SCHEDULER -> serve(i) { s, step -> on("out", p, s, step) }
                BlockType.WRED -> serve(i) { s, step ->
                    // The fuller the queue the packet is going to, the more often one is dropped.
                    val use = memories[b.device]?.let { queues[it.id] }?.let { q -> listOfNotNull(q[p.outPort], q[Report.SHAPE].takeIf { isShaped(b, p) }) }?.maxOfOrNull { it.queues[queueOf(b, p)].use } ?: 0.0
                    val lost = if (!isElastic || p.mark == Mark.URGENT) 0.0 else ((use - 0.9) / 0.1).coerceIn(0.0, 1.0) * 0.12
                    note(b.id, "early", rate(i) * lost)
                    on("out", p, s * (1 - lost), step)
                    if (lost > 0.001) on("early", p, s * lost, step, Reason.EARLY_DROP)
                }
                BlockType.COPP -> {
                    // Every kind has a limit of its own, so a flood of one kind does not take the place of the others.
                    val over = (1 - b.setup.limitOf(Control.OTHER) / (loadBefore[b.id] ?: 0.0).coerceAtLeast(rate(i)).coerceAtLeast(0.01)).coerceAtLeast(0.0)
                    serve(i) { s, step ->
                        note(b.id, "control:${Control.OTHER.name}", rate(i))
                        note(b.id, "cut:${Control.OTHER.name}", rate(i) * over)
                        leave(b, "out", p, s * (1 - over), step, i.cause, i.depth)
                        if (over > 0) on("over", p, s * over, step, Reason.OVER_LIMIT)
                    }
                }
                BlockType.COPY -> serve(i) { s, step -> on("all", p.copy(isForAll = true, outPort = null), s, step) }
                BlockType.BALANCER -> Unit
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
                        flow.traffic == Traffic.BRANCH -> Mark.IMPORTANT
                        else -> Mark.NORMAL
                    }
                    note(b.id, "class:${mark.name}", rate(i))
                    on(mark.name.lowercase(), p.copy(mark = mark), s, step)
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
            val q = p.copy(inPort = "${b.id}:${i.socket}", isQueued = false)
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
                return p.copy(inPort = null, outPort = null, isForAll = false, vlanBy = null, isRouted = false, nextMac = null, hasArp = false, isLocal = false,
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
                if (boards.values.all { it.isEmpty() }) return serve(i, isBack = true) { s, step -> lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.NO_CABLE, s) }
                boards.filter { it.value.isNotEmpty() }.forEach { (o, jacks) ->
                    serve(Item(o, "tx", p, i.share, i.step, i.cause, i.depth), isBack = true) { s, step ->
                        jacks.forEach { j ->
                            val ref = "${o.id}:$j"
                            note(o.id, "jack:$j", rate(i))
                            enqueue(o, ref, p, s, step, copies(net.far(o.id, j)!!.first)) { s2, ms -> leave(o, j, clean(ref).copy(flood = id, isForAll = true, isQueued = true), s2, step, null, i.depth, ms) }
                        }
                    }
                }
                return
            }
            val out = p.outPort
            val o = out?.substringBefore(':')?.toIntOrNull()?.let { net.blocks[it] }?.takeIf { it.device == b.device } ?: b
            serve(Item(o, "tx", p, i.share, i.step, i.cause, i.depth), isBack = true) { s, step ->
                when {
                    out == null -> lose(Item(b, i.socket, p, s, step, null, i.depth), Reason.NO_PORT)
                    !isOpen(out) -> lose(Item(o, i.socket, p, s, step, null, i.depth), Reason.WRONG_VLAN)
                    else -> out.substringAfter(':').let { j ->
                        note(o.id, "jack:$j", rate(i))
                        if (isShaped(o, p)) enqueue(o, Report.SHAPE, p, s, step) { s2, ms -> enqueue(o, out, p, s2, step) { s3, more -> leave(o, j, clean(out).copy(isQueued = true), s3, step, null, i.depth, ms + more) } }
                        else enqueue(o, out, p, s, step) { s2, ms -> leave(o, j, clean(out).copy(isQueued = true), s2, step, null, i.depth, ms) }
                    }
                }
            }
        }

        /** It comes from another network to the subscribers, and the scheduler holds such traffic back. */
        private fun isShaped(b: Block, p: Packet): Boolean = (schedulers[b.device]?.setup?.shape ?: 0) > 0 && fromOutside(p.inPort) && !fromOutside(p.outPort)
        private fun fromOutside(ref: String?): Boolean = ref != null && ref.split(':').let { net.far(it[0].toInt(), it[1]) }?.let { net.blocks[it.second.block]?.type == BlockType.UPLINK } == true

        private fun queueOf(b: Block, p: Packet): Int = if (schedulers[b.device] == null) Mark.NORMAL.ordinal else (p.mark ?: Mark.NORMAL).ordinal

        /** The packet stands in the queue [ref] of the memory: what does not fit is lost, the rest goes on after some milliseconds. */
        private fun enqueue(o: Block, ref: String, p: Packet, share: Double, step: Step?, many: Double = 1.0, next: (Double, Double) -> Unit) {
            val own = delays[-o.id] ?: 0.0
            val mmu = memories[o.device] ?: return next(share, own)
            val k = queueOf(o, p)
            val r = (if (p.isReply) flow.down else flow.up) * speed * share * if (p.isEncrypted) 1.08 else 1.0
            asked.getOrPut(mmu.id) { HashMap() }.getOrPut(ref) { DoubleArray(6) }.let { it[k] += r * many; it[k + 3] += r * many / speed }
            val port = queues[mmu.id]?.get(ref)
            val q = port?.queues?.get(k)
            val lost = q?.loss ?: 0.0
            if (lost > 0.001) {
                val reason = if (!q!!.isShort) Reason.QUEUE_LIMIT else if (ref != Report.SHAPE && net.blocks[ref.split(':').let { net.far(it[0].toInt(), it[1]) }?.second?.block]?.type == BlockType.TRUNK) Reason.LINE_BUSY else Reason.PORT_BUSY
                lose(reason, mmu.id, share * lost, Step(mmu.id, ref, p, reason, step, (step?.delay ?: 0.0) + own + q.delay))
            }
            next(share * (1 - lost), own + (q?.delay ?: 0.0))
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
            // A router ends broadcasts, but a switch in the same case passes them on to all its ports.
            if (p.dstMac == Net.BROADCAST) { if (net.far(b.id, "bridge") != null) leave(b, "bridge", p, s, step, null, i.depth); return }
            if (!p.isLocal && p.dstMac != Net.GATEWAY && p.dstMac != Net.routerMac(b.device ?: 0)) {
                if (net.far(b.id, "bridge") != null) return leave(b, "bridge", p, s, step, null, i.depth)
                // Flooded copies for others end here quietly.
                if (!p.isForAll && p.flood == 0) lose(i, Reason.WRONG_MAC, s)
                return
            }
            val key = net.key(p.dstIp)
            val people = net.party(key)
            val isSelf = key == "r${b.device}" || key[0] == 'n' && net.blocks[key.drop(1).toInt()]?.device == b.device
            note(b.id, "route:${if (isSelf) "self" else people?.let { Net.groupKey(it.block.id) } ?: key}", rate(i))
            if (isSelf) return leave(b, "self", p, s, step, Reason.TO_DEVICE, i.depth)
            val hops = lookup(b, key).ifEmpty { return leave(b, "none", p, s, step, Reason.NO_ROUTE, i.depth) }
            hops.forEach { hop -> leave(b, "route", p.copy(outPort = hop.jack, isForAll = false, isRouted = true, nextMac = hop.mac, hasArp = false, isStale = true, vlan = null, vlanBy = null, flood = 0), s / hops.size, step, null, i.depth) }
        }

        private fun lookup(b: Block, key: String): List<Net.Hop> {
            val device = b.device ?: return emptyList()
            val isAuto = b.setup.isAuto && Research.DYNAMIC in world.research && hasCpu(b)
            if (Net.isOutside(key)) {
                b.setup.routes[Net.INTERNET]?.let { return listOf(net.exitVia(device, it)) }
                val ways = net.waysFrom(device, Net.dest(key), hears = net.speaker(b) != null && hasCpu(b), knowsFar = isAuto)
                val split = net.at(device, BlockType.BALANCER).firstOrNull() ?: return ways.take(1)
                if (ways.size > 1) note(split.id, "ways", 1.0)
                return ways
            }
            b.setup.routes[net.party(key)?.let { Net.groupKey(it.block.id) } ?: key]?.let { ref -> return listOf(net.hop(device, key, ref) ?: Net.Hop(ref, Net.GATEWAY, 0.0, 0, true)) }
            return listOfNotNull(net.hop(device, key)?.takeIf { it.isDirect && key[0] != 'n' || isAuto })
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
                serve(Item(from, "line", back, fresh, seen, null, i.depth), isBack = true) { s2, step2 -> leave(from, "line", back, s2, step2, null, i.depth, (delays[-from.id] ?: 0.0) + (from.peer?.delay ?: 0.0)) }
            }
        }

        /** People of one building or of one client are not strangers to each other. */
        private fun isStranger(from: Int, b: Block): Boolean = Floor.root(world, net.blocks[from]?.place ?: 0)?.id != Floor.root(world, b.place)?.id || net.blocks[from]?.segment != b.segment

        private fun toSubscribers(i: Item) {
            val b = i.block
            val p = i.packet
            val line = i.socket.substringAfter(':', "").toIntOrNull() ?: b.id
            val isMine = net.key(p.dstIp) == Net.groupKey(line)
            if (p.dstMac == Net.BROADCAST) { if (flow.from != null && flow.from != b.id && isStranger(flow.from, b)) mixed += b.id; return }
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
        /** Traffic comes in bursts: a line whose queue keeps none of them is used only so far. */
        const val BURSTY = 0.8
        /** Share of the packets of routing protocols the processor misses; from 0.3 on the sessions fall. */
        const val DEAF = "deaf"
        const val NAT_PER_HOST = 2.0
        private val STEPS = doubleArrayOf(0.5, 0.45, 0.4, 0.35, 0.3, 0.25, 0.2, 0.15, 0.1, 0.07, 0.05)
        private val CONGESTION = setOf(Reason.OVERLOAD, Reason.LINE_BUSY, Reason.OVERFLOW, Reason.PORT_BUSY, Reason.QUEUE_LIMIT, Reason.EARLY_DROP)
        /** Seconds of a burst a busy port has to keep. */
        private const val BURST = 0.02
        /** Seconds of waiting in a line that is full all the time: senders keep the queue full. */
        private fun standing(use: Double) = 0.06 * Math.pow(((use - 0.9) / 0.1).coerceIn(0.0, 1.0), 2.0)
        /** Mbit/s of one session of a routing protocol. */
        private const val TALK = 1.0
        private val WEIGHTS = doubleArrayOf(0.6, 0.3, 0.1)
    }
}

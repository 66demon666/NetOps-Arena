package com.warfarellen.netops.arena.engine.provider

/** What one subscriber asks for, Mbit/s, and pays for, money a second when everything arrives. */
data class Need(val traffic: Traffic, val up: Double, val down: Double, val pay: Double, val dest: Dest = Dest.REST)

object Demand {
    val needs: Map<Segment, List<Need>> = mapOf(
        Segment.FLATS to listOf(
            Need(Traffic.WEB, 0.06, 0.35, 0.015, Dest.CLOUD), Need(Traffic.WEB, 0.04, 0.25, 0.011), Need(Traffic.VIDEO, 0.05, 1.4, 0.03, Dest.VIDEO), Need(Traffic.VOICE, 0.05, 0.05, 0.008, Dest.NEIGHBOUR)
        ),
        Segment.OFFICE to listOf(
            Need(Traffic.WEB, 0.2, 0.8, 0.033, Dest.CLOUD), Need(Traffic.WEB, 0.1, 0.4, 0.017), Need(Traffic.VOICE, 0.15, 0.15, 0.05, Dest.NEIGHBOUR), Need(Traffic.BRANCH, 0.4, 0.4, 0.08), Need(Traffic.VIDEO, 0.1, 0.6, 0.02, Dest.VIDEO)
        ),
        Segment.SERVERS to listOf(Need(Traffic.SERVE, 0.4, 4.0, 0.34)),
        // People of a small provider: they pay it, and it pays us much less for each.
        Segment.ISP to listOf(Need(Traffic.WEB, 0.06, 0.3, 0.003, Dest.CLOUD), Need(Traffic.WEB, 0.05, 0.3, 0.004), Need(Traffic.VIDEO, 0.04, 0.9, 0.005, Dest.VIDEO))
    )
    private val junk = mapOf(Segment.FLATS to 0.03, Segment.OFFICE to 0.08, Segment.SERVERS to 0.0, Segment.ISP to 0.0)
    private const val NOISE = 0.04
    /** Share of the speed of a port that strangers fill after a leak of routes. */
    private const val FOREIGN = 0.35

    fun pay(segment: Segment, flow: Flow): Double = needs.getValue(segment).firstOrNull { it.traffic == flow.traffic && (flow.to != null || it.dest == flow.dest) }?.pay ?: 0.0

    /** Everything that wants to cross the network in this second. */
    fun flows(world: World, net: Net = Net(world)): List<Flow> = buildList {
        val viral = if (world.events.any { it.kind == EventKind.VIRAL && it.from <= world.time }) 1.8 else 1.0
        val people = world.blocks.filter { it.type == BlockType.SUBSCRIBERS && (world.group(it.id)?.count ?: 0.0) > 0 }
        // Offices of one client site talk to each other, offices of the city to one another.
        val offices = people.filter { it.segment == Segment.OFFICE }.groupBy { b -> b.place.takeIf { world.place(it)?.kind == PlaceKind.CLIENT } }
        people.forEach { b ->
            val segment = b.segment ?: Segment.FLATS
            val isSite = world.place(b.place)?.kind == PlaceKind.CLIENT
            // Films are watched in the evening, calls are made by day.
            val evening = if (isSite || segment != Segment.FLATS) 0.0 else (world.peak - 1) * 0.7
            net.parties.values.filter { it.block.id == b.id }.forEach { party ->
            val n = party.hosts * if (isSite) 1.0 else world.peak
            val line = party.id
            needs.getValue(segment).forEach { need ->
                val up = need.up * n * if (need.traffic == Traffic.VOICE) 1 - evening else 1.0
                val down = need.down * n * if (need.traffic == Traffic.VIDEO && !isSite) viral * (1 + evening) else if (need.traffic == Traffic.VOICE) 1 - evening else 1.0
                when (need.traffic) {
                    Traffic.BRANCH -> {
                        val others = offices[b.place.takeIf { isSite }].orEmpty()
                        if (others.size > 1) others[(others.indexOf(b) + 1) % others.size].let { o ->
                            val far = net.parties.values.filter { it.block.id == o.id }
                            add(Flow(need.traffic, b.id, o.id, up, down, fromLine = line, toLine = far[party.index % far.size].id))
                        }
                    }
                    Traffic.SERVE -> add(Flow(need.traffic, null, b.id, up, down, toLine = line))
                    else -> add(Flow(need.traffic, b.id, null, up, down, need.dest, fromLine = line))
                }
            }
            if (segment != Segment.ISP) add(Flow(Traffic.NOISE, b.id, null, NOISE * n, 0.0, fromLine = line))
            junk.getValue(segment).let { if (it > 0) add(Flow(Traffic.JUNK, b.id, null, it * n, 0.0, fromLine = line)) }
            }
        }
        world.events.filter { it.from <= world.time }.forEach { e ->
            if (e.kind == EventKind.ATTACK && people.any { it.id == e.target }) add(Flow(Traffic.ATTACK, null, e.target, e.power, 0.0, toLine = net.parties.values.first { it.block.id == e.target }.id))
            if (e.kind == EventKind.ATTACK_DEVICE && world.device(e.target) != null) add(Flow(Traffic.ATTACK, null, e.target, e.power, 0.0, isDevice = true))
        }
        net.leaks.forEach { add(Flow(Traffic.FOREIGN, null, null, it.block.speed * FOREIGN, 0.0, via = it.block.id)) }
    }
}

/** What a group of subscribers gets now. [quality] is from 0 to 1, [income] is money a second. */
data class Service(val quality: Double, val income: Double, val voiceDelay: Double, val isLeaking: Boolean, /** An office shares a segment with strangers. */ val isMixed: Boolean, val isInfected: Boolean, val isExposed: Boolean, /** The main reason of losses. */ val worst: FlowResult.Loss?, /** Who has a port and who waits. */ val lines: Lines? = null) {
    /** What everybody who waits for a port would pay. */
    val missed: Double get() = lines?.let { l -> if (l.served > 0) income / l.served * l.waiting else 0.0 } ?: 0.0

    companion object {
        fun of(world: World, report: Report, block: Block): Service {
            val segment = block.segment ?: Segment.FLATS
            val own = report.flows.filter { f -> f.flow.from == block.id || f.flow.from == null && f.flow.to == block.id && !f.flow.isDevice }
            val lines = report.lines[block.id] ?: Lines.of(world, block)
            val paid = own.mapNotNull { f -> Demand.pay(segment, f.flow).takeIf { it > 0 }?.let { f to it } }
            var sum = 0.0
            var all = 0.0
            paid.forEach { (f, pay) ->
                val q = when (f.flow.traffic) {
                    Traffic.VOICE -> voice(f)
                    Traffic.BRANCH -> f.share * if (f.isExposed) 0.4 else 1.0
                    else -> f.share
                }
                val n = report.hosts[f.flow.line] ?: 0.0
                sum += pay * q * n
                all += pay * n
            }
            val rate = own.sumOf { it.rate }.coerceAtLeast(0.01)
            val isLeaking = (report.leaks[block.id] ?: 0.0) > 0.08 * rate + 0.3
            val isMixed = segment == Segment.OFFICE && block.id in report.mixed
            val isInfected = own.any { it.flow.traffic == Traffic.JUNK && it.share > 0.3 }
            val attack = own.filter { it.flow.traffic == Traffic.ATTACK }.sumOf { it.share * it.flow.up } / rate
            val isOffice = segment == Segment.OFFICE
            val quality = (if (all <= 0) 0.0 else sum / all) -
                (if (isLeaking) if (isOffice) 0.25 else 0.1 else 0.0) - (if (isInfected && isOffice) 0.15 else 0.0) - (if (isMixed) 0.15 else 0.0) - (if (attack > 0.3) 0.2 else 0.0)
            val worst = paid.flatMap { (f, pay) -> f.losses.map { it to it.share * pay * (report.hosts[f.flow.line] ?: 0.0) } }.maxByOrNull { it.second }?.first
            // Who has a cable but no port is not served at all; the first port makes the group a customer.
            val isOn = lines.served > 0
            return Service(if (isOn) (quality * (1 - lines.cut)).coerceIn(0.0, 1.0) else 0.0, if (!isOn) 0.0 else sum * (1 + Lines.BONUS * lines.twice / lines.served) * (1 + 0.1 * world.stars) * factor(world.city, segment) * (if (isOffice && isInfected) 0.8 else 1.0) * (if (isMixed) 0.75 else 1.0) * Staff.tariff(world),
                own.firstOrNull { it.flow.traffic == Traffic.VOICE }?.delay ?: 0.0, isLeaking, isMixed, isInfected, own.any { it.isExposed }, worst, lines)
        }

        private fun factor(city: City, segment: Segment) = when (segment) { Segment.FLATS -> city.flats; Segment.OFFICE -> city.office; Segment.SERVERS, Segment.ISP -> 1.0 }

        /** A talk breaks up from a few lost packets and from waiting, unlike a file. */
        fun voice(f: FlowResult): Double = (1 - 5 * (1 - f.share)).coerceIn(0.0, 1.0) * (1 - (f.delay - 45) / 110).coerceIn(0.0, 1.0)
    }
}

/** Money of one second. */
data class Money(val income: Double, val places: Double, val links: Double, val exits: Double, val addresses: Double, val wages: Double = 0.0, /** Help of the city, so that an empty purse never ends the game. */ val help: Double = 0.0) {
    val spent: Double get() = places + links + exits + addresses + wages
    val net: Double get() = income - spent + help

    companion object {
        const val PUBLIC_ADDRESS = 0.007
        /** Enough for an exit, ports and copying: the smallest network that earns. */
        const val MINIMUM = 130.0

        fun of(world: World, report: Report): Money {
            val site = world.places.filter { it.kind == PlaceKind.CLIENT }.map { it.id }.toSet()
            val money = Money(
                world.blocks.filter { it.type == BlockType.SUBSCRIBERS && it.place !in site }.sumOf { Service.of(world, report, it).income },
                world.places.sumOf { it.rent } * world.city.rent,
                world.wires.sumOf { rentOf(world, it) },
                world.blocks.filter { it.type == BlockType.UPLINK && it.place !in site }.sumOf { Peers.rent(world, it) },
                report.publicHosts * PUBLIC_ADDRESS,
                Staff.wages(world)
            )
            return when {
                // Nobody is hurried while the first network is being built.
                world.earned <= 0 && money.net < 0 -> money.copy(help = money.spent)
                world.money < MINIMUM && money.net <= 0 -> money.copy(help = money.spent - money.income + 1)
                else -> money
            }
        }

        fun rentOf(world: World, w: Wire): Double =
            if (w.link == Link.LOCAL) 0.0 else if (w.link == Link.FIBRE) (if (Streets.isCity(world, w)) Streets.rent(world, w.path, w.isPole) else 0.0) else rentOf(world, world.block(w.a.block)?.place ?: 0, world.block(w.b.block)?.place ?: 0, w.link, w.level)

        /** What a channel between two points costs a second. */
        fun rentOf(world: World, a: Int, b: Int, link: Link, level: Int = 1): Double = when (link) {
            Link.LOCAL -> 0.0
            Link.LEASED -> 0.35 * Math.pow(1.45, level - 1.0) * length(world, a, b)
            Link.FIBRE -> 0.0
        } * world.city.link

        fun linkPrice(world: World, a: Int, b: Int, link: Link, level: Int = 1): Double = when (link) {
            Link.LOCAL -> 0.0
            Link.LEASED -> 40.0 * Math.pow(1.45, level - 1.0)
            Link.FIBRE -> 60.0 * Math.pow(1.9, level - 1.0)
        }

        fun length(ax: Float, ay: Float, bx: Float, by: Float): Double = (Math.hypot((ax - bx).toDouble(), (ay - by).toDouble()) / 425).coerceIn(0.7, 8.0)

        /** Distance between two points, 1 for neighbours. */
        fun length(world: World, a: Int, b: Int): Double {
            val p = world.place(a) ?: return 1.0
            val q = world.place(b) ?: return 1.0
            return length(p.x, p.y, q.x, q.y)
        }
    }
}

package com.warfarellen.netops.arena.engine.provider

/** What one subscriber asks for, Mbit/s, and pays for, money a second when everything arrives. */
data class Need(val traffic: Traffic, val up: Double, val down: Double, val pay: Double)

object Demand {
    val needs: Map<Segment, List<Need>> = mapOf(
        Segment.FLATS to listOf(Need(Traffic.WEB, 0.1, 0.6, 0.026), Need(Traffic.VIDEO, 0.05, 1.4, 0.03), Need(Traffic.VOICE, 0.05, 0.05, 0.008)),
        Segment.OFFICE to listOf(Need(Traffic.WEB, 0.3, 1.2, 0.05), Need(Traffic.VOICE, 0.15, 0.15, 0.05), Need(Traffic.BRANCH, 0.4, 0.4, 0.08), Need(Traffic.VIDEO, 0.1, 0.6, 0.02)),
        Segment.SERVERS to listOf(Need(Traffic.SERVE, 0.4, 4.0, 0.34))
    )
    private val junk = mapOf(Segment.FLATS to 0.03, Segment.OFFICE to 0.08, Segment.SERVERS to 0.0)
    private const val NOISE = 0.04

    fun pay(segment: Segment, traffic: Traffic): Double = needs.getValue(segment).firstOrNull { it.traffic == traffic }?.pay ?: 0.0

    /** Everything that wants to cross the network in this second. */
    fun flows(world: World): List<Flow> = buildList {
        val viral = if (world.events.any { it.kind == EventKind.VIRAL && it.from <= world.time }) 1.8 else 1.0
        val people = world.blocks.filter { it.type == BlockType.SUBSCRIBERS && (world.group(it.id)?.count ?: 0.0) > 0 }
        // Offices of one client site talk to each other, offices of the city to one another.
        val offices = people.filter { it.segment == Segment.OFFICE }.groupBy { b -> b.place.takeIf { world.place(it)?.kind == PlaceKind.CLIENT } }
        people.forEach { b ->
            val segment = b.segment ?: Segment.FLATS
            val isSite = world.place(b.place)?.kind == PlaceKind.CLIENT
            val n = world.group(b.id)!!.count * if (isSite) 1.0 else world.peak
            needs.getValue(segment).forEach { need ->
                val up = need.up * n
                val down = need.down * n * if (need.traffic == Traffic.VIDEO && !isSite) viral else 1.0
                when (need.traffic) {
                    Traffic.BRANCH -> {
                        val others = offices[b.place.takeIf { isSite }].orEmpty()
                        if (others.size > 1) add(Flow(need.traffic, b.id, others[(others.indexOf(b) + 1) % others.size].id, up, down))
                    }
                    Traffic.SERVE -> add(Flow(need.traffic, null, b.id, up, down))
                    else -> add(Flow(need.traffic, b.id, null, up, down))
                }
            }
            add(Flow(Traffic.NOISE, b.id, null, NOISE * n, 0.0))
            junk.getValue(segment).let { if (it > 0) add(Flow(Traffic.JUNK, b.id, null, it * n, 0.0)) }
        }
        world.events.filter { it.from <= world.time }.forEach { e ->
            if (e.kind == EventKind.ATTACK && people.any { it.id == e.target }) add(Flow(Traffic.ATTACK, null, e.target, e.power, 0.0))
            if (e.kind == EventKind.ATTACK_DEVICE && world.place(e.target) != null) add(Flow(Traffic.ATTACK, null, e.target, e.power, 0.0, isDevice = true))
        }
    }
}

/** What a group of subscribers gets now. [quality] is from 0 to 1, [income] is money a second. */
data class Service(val quality: Double, val income: Double, val voiceDelay: Double, val isLeaking: Boolean, val isInfected: Boolean, val isExposed: Boolean, /** The main reason of losses. */ val worst: FlowResult.Loss?) {
    companion object {
        fun of(world: World, report: Report, block: Block): Service {
            val segment = block.segment ?: Segment.FLATS
            val own = report.flows.filter { f -> f.flow.from == block.id || f.flow.from == null && f.flow.to == block.id && !f.flow.isDevice }
            val n = world.group(block.id)?.count ?: 0.0
            val paid = own.mapNotNull { f -> Demand.pay(segment, f.flow.traffic).takeIf { it > 0 }?.let { f to it } }
            var sum = 0.0
            var all = 0.0
            paid.forEach { (f, pay) ->
                val q = when (f.flow.traffic) {
                    Traffic.VOICE -> voice(f)
                    Traffic.BRANCH -> f.share * if (f.isExposed) 0.4 else 1.0
                    else -> f.share
                }
                sum += pay * q
                all += pay
            }
            val rate = own.sumOf { it.rate }.coerceAtLeast(0.01)
            val isLeaking = (report.leaks[block.id] ?: 0.0) > 0.08 * rate + 0.3
            val isInfected = own.any { it.flow.traffic == Traffic.JUNK && it.share > 0.3 }
            val attack = own.filter { it.flow.traffic == Traffic.ATTACK }.sumOf { it.share * it.flow.up } / rate
            val isOffice = segment == Segment.OFFICE
            val quality = (if (all <= 0) 0.0 else sum / all) -
                (if (isLeaking) if (isOffice) 0.25 else 0.1 else 0.0) - (if (isInfected && isOffice) 0.15 else 0.0) - (if (attack > 0.3) 0.2 else 0.0)
            val worst = paid.flatMap { (f, pay) -> f.losses.map { it to it.share * pay } }.maxByOrNull { it.second }?.first
            return Service(quality.coerceIn(0.0, 1.0), sum * n * (1 + 0.1 * world.stars) * factor(world.city, segment) * if (isOffice && isInfected) 0.8 else 1.0,
                own.firstOrNull { it.flow.traffic == Traffic.VOICE }?.delay ?: 0.0, isLeaking, isInfected, own.any { it.isExposed }, worst)
        }

        private fun factor(city: City, segment: Segment) = when (segment) { Segment.FLATS -> city.flats; Segment.OFFICE -> city.office; Segment.SERVERS -> 1.0 }

        /** A talk breaks up from a few lost packets and from waiting, unlike a file. */
        fun voice(f: FlowResult): Double = (1 - 5 * (1 - f.share)).coerceIn(0.0, 1.0) * (1 - (f.delay - 45) / 110).coerceIn(0.0, 1.0)
    }
}

/** Money of one second. */
data class Money(val income: Double, val places: Double, val links: Double, val exits: Double, val addresses: Double, /** Help of the city, so that an empty purse never ends the game. */ val help: Double = 0.0) {
    val spent: Double get() = places + links + exits + addresses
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
                world.blocks.filter { it.type == BlockType.INTERNET && it.place !in site }.sumOf { exitRent(world, it) },
                report.publicHosts * PUBLIC_ADDRESS
            )
            return when {
                // Nobody is hurried while the first network is being built.
                world.earned <= 0 && money.net < 0 -> money.copy(help = money.spent)
                world.money < MINIMUM && money.net <= 0 -> money.copy(help = money.spent - money.income + 1)
                else -> money
            }
        }

        fun exitRent(world: World, b: Block): Double = 0.2 * Math.pow(1.5, b.level - 1.0) * if (world.place(b.place)?.kind == PlaceKind.DATACENTER) (if (Research.PEERING in world.research) 0.35 else 0.6) else 1.0

        fun rentOf(world: World, w: Wire): Double = when (w.link) {
            Link.LOCAL -> 0.0
            Link.LEASED -> 0.35 * Math.pow(1.45, w.level - 1.0) * length(world, w)
            Link.FIBRE -> 0.04 * length(world, w)
        } * world.city.link

        fun linkPrice(world: World, a: Int, b: Int, link: Link, level: Int = 1): Double = when (link) {
            Link.LOCAL -> 0.0
            Link.LEASED -> 40.0 * Math.pow(1.45, level - 1.0)
            Link.FIBRE -> 450.0 * length(world, a, b) * world.city.link * if (level == 1) 1.0 else 0.35 * Math.pow(1.7, level - 1.0)
        }

        private fun length(world: World, w: Wire) = length(world, world.block(w.a.block)?.place ?: 0, world.block(w.b.block)?.place ?: 0)

        /** Distance between two points, 1 for neighbours. */
        fun length(world: World, a: Int, b: Int): Double {
            val p = world.place(a) ?: return 1.0
            val q = world.place(b) ?: return 1.0
            return (Math.hypot((p.x - q.x).toDouble(), (p.y - q.y).toDouble()) / 1700).coerceIn(0.7, 8.0)
        }
    }
}

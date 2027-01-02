package com.warfarellen.netops.arena.engine.provider

/** Where traffic to the outside goes: three networks that can be reached directly and the rest of the world. */
enum class Dest(val host: String, val network: String) {
    VIDEO("192.0.2.10", "192.0.2.0/26"),
    CLOUD("192.0.2.80", "192.0.2.64/26"),
    /** The provider of the same city: calls between its people and ours. */
    NEIGHBOUR("192.0.2.140", "192.0.2.128/26"),
    REST("198.51.100.20", "0.0.0.0/0")
}

/**
 * Another network with which a cable can be agreed. [x] and [y] are its place on the map of the city, [load] is the
 * traffic with it, Mbit/s, that a private peer wants to see first. Numbers and addresses are those kept for documents.
 */
enum class Peer(
    val kind: Kind, val asn: Int, val speed: Double, val price: Double, val rent: Double, /** How the rent grows with a level. */ val growth: Double, val delay: Double,
    val x: Float, val y: Float, val research: Research? = null, val carries: Set<Dest> = Dest.entries.toSet(), val load: Double = 0.0
) {
    METRO(Kind.TRANSIT, 64500, 100.0, 60.0, 0.2, 1.5, 10.0, -420f, -40f),
    LONGHAUL(Kind.TRANSIT, 64501, 250.0, 180.0, 0.42, 1.45, 5.0, 420f, -420f, Research.OWN_AS),
    EXCHANGE(Kind.EXCHANGE, 64502, 1000.0, 250.0, 0.5, 1.35, 2.0, 900f, -180f, Research.EXCHANGE, setOf(Dest.VIDEO, Dest.CLOUD, Dest.NEIGHBOUR)),
    VIDEO(Kind.PRIVATE, 64503, 2000.0, 300.0, 0.15, 1.3, 1.0, 900f, 180f, Research.PRIVATE_PEERING, setOf(Dest.VIDEO), 150.0),
    CLOUD(Kind.PRIVATE, 64504, 2000.0, 300.0, 0.15, 1.3, 1.0, 900f, 480f, Research.PRIVATE_PEERING, setOf(Dest.CLOUD), 80.0),
    YARD(Kind.CUSTOMER, 64505, 0.0, 120.0, 0.0, 1.0, 0.0, -420f, 480f, Research.RESALE);

    enum class Kind { TRANSIT, EXCHANGE, PRIVATE, CUSTOMER }

    fun speedAt(level: Int): Double = speed * Math.pow(1.6, level - 1.0)
    fun priceAt(level: Int): Double = if (level <= 0) price else price * 0.75 * Math.pow(2.2, level.toDouble())
}

/** What we do with one neighbour over BGP. */
data class Session(/** Of several ways the one with the bigger number is taken. */ val preference: Int, val announce: Announce, /** Believe only the networks the neighbour may announce. */ val isFiltered: Boolean = false) {
    enum class Announce {
        NOTHING,
        /** Own networks and those of our customers. */
        OWN,
        /** Also everything we have heard from the others: right for a customer, a leak for anybody else. */
        ALL
    }

    companion object {
        val PREFERENCES = listOf(50, 100, 150, 200)

        /** The usual order: customers first, then peers, then the operator who takes money. */
        fun of(peer: Peer?): Session = when (peer?.kind) {
            Peer.Kind.CUSTOMER -> Session(200, Announce.ALL)
            Peer.Kind.EXCHANGE, Peer.Kind.PRIVATE -> Session(150, Announce.OWN)
            else -> Session(100, Announce.OWN)
        }
    }
}

/** Figures the other side keeps about a cable. */
data class Meter(
    /** Mbit/s, one measurement in ten seconds for the last ten minutes. */
    val samples: List<Float> = emptyList(),
    /** Since when we announce more to this neighbour than we may, 0 when we do not. */
    val leakSince: Long = 0,
    /** Second of the game until which the neighbour keeps the session closed. */
    val closedUntil: Long = 0
) {
    /** The five percent of the highest measurements are not paid: a short splash costs nothing. */
    val billed: Double get() = if (samples.isEmpty()) 0.0 else samples.sorted()[((samples.size * 0.95).toInt()).coerceAtMost(samples.size - 1)].toDouble()

    companion object {
        const val STEP = 10L
        const val SIZE = 60
        /** How long a neighbour watches a leak before it closes the session, and how long the session stays closed. */
        const val PATIENCE = 60L
        const val CLOSED = 180L
    }
}

object Peers {
    /** Share of the rent that is paid for the port itself, the rest depends on the speed that was agreed. */
    private const val PORT = 0.2
    private const val OVER = 1.8

    /** The speed that is paid whether it is used or not. */
    fun commit(b: Block): Double = if (b.setup.commit <= 0) b.speed else minOf(b.setup.commit.toDouble(), b.speed)

    /** What the cable [b] costs a second. */
    fun rent(w: World, b: Block): Double {
        val peer = b.peer ?: return 0.0
        val place = w.place(b.place) ?: return 0.0
        val isNear = place.kind == PlaceKind.DATACENTER
        val base = peer.rent * Math.pow(peer.growth, b.level - 1.0) * if (isNear) 0.6 else 1.0
        // The networks stand in data centres themselves, everybody else pays for the way to them.
        val way = if (isNear) 0.0 else 0.06 * (Money.length(peer.x, peer.y, place.x, place.y) - 1).coerceAtLeast(0.0) * w.city.link
        if (peer.kind != Peer.Kind.TRANSIT) return base + way
        val commit = commit(b)
        val over = ((w.meters[b.id]?.billed ?: 0.0) - commit).coerceAtLeast(0.0)
        return base * (PORT + (1 - PORT) * commit / b.speed + OVER * over / b.speed) + way
    }

    /** Mbit/s that go to and from [peer] now over any cable. */
    fun traffic(report: Report, peer: Peer): Double = peer.carries.singleOrNull()?.let { d -> report.flows.filter { it.flow.dest == d && it.flow.traffic != Traffic.JUNK }.sumOf { it.rate * it.share } } ?: 0.0

    /** Why the network refuses or the contract cannot be signed, null when it can. */
    fun refuses(w: World, report: Report?, peer: Peer, place: Int): Problem? {
        val p = w.place(place) ?: return Problem.OUTSIDE
        return when {
            p.kind == PlaceKind.CLIENT -> Problem.CLIENT_LIMIT
            !w.has(peer.research) -> Problem.NOT_STUDIED
            // Exchanges and big networks have their racks only in a data centre: the cable goes through its meet-me room.
            (peer.kind == Peer.Kind.EXCHANGE || peer.kind == Peer.Kind.PRIVATE) && p.kind != PlaceKind.DATACENTER -> Problem.NEEDS_DATACENTRE
            w.blocks.any { it.peer == peer && (it.place == place || peer.kind == Peer.Kind.PRIVATE) } -> Problem.ONE_LINK
            report != null && peer.load > 0 && traffic(report, peer) < peer.load -> Problem.LITTLE_TRAFFIC
            w.money < peer.price -> Problem.NO_MONEY
            else -> null
        }
    }
}

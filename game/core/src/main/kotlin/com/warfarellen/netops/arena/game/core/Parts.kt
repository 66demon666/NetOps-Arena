package com.warfarellen.netops.arena.game.core

import kotlinx.serialization.Serializable

/** What runs along a line. Only sockets of one kind can be joined, so the traffic never gets into the control by mistake. */
enum class Signal { TRAFFIC, /** For the device itself: its processor and what the processor talks to. */ SELF, ROUTES, /** A copy of the traffic for an instrument. */ COPY }

enum class Side { LEFT, RIGHT, TOP, BOTTOM }

data class Socket(val id: String, val signal: Signal, val isOut: Boolean, val side: Side)

private fun into(id: String, side: Side = Side.LEFT, signal: Signal = Signal.TRAFFIC) = Socket(id, signal, false, side)
private fun from(id: String, side: Side = Side.RIGHT, signal: Signal = Signal.TRAFFIC) = Socket(id, signal, true, side)

/** Blocks of a scheme. [speed] is in Mbit/s, 0 when the block does not limit anything; the next level of a block is four times faster. */
enum class Part(val speed: Int, val price: Int, val tech: Tech?, vararg val sockets: Socket) {
    PORTS(0, 0, null, from("rx"), into("tx", Side.RIGHT), from("mirror", Side.BOTTOM, Signal.COPY)),
    MAC(0, 20, null, into("in"), from("known"), from("unknown", Side.BOTTOM)),
    COPY(0, 10, null, into("in", Side.TOP), from("out")),
    VLAN(0, 30, Tech.VLAN, into("in"), from("out")),
    ROUTES(1000, 90, null, into("in"), from("out"), from("self", Side.BOTTOM, Signal.SELF), into("replies", Side.BOTTOM, Signal.SELF), into("routes", Side.TOP, Signal.ROUTES)),
    ARP(0, 25, null, into("in"), from("known"), from("unknown", Side.BOTTOM, Signal.SELF)),
    REWRITE(0, 25, null, into("in"), from("out"), from("expired", Side.BOTTOM, Signal.SELF)),
    NAT(400, 60, null, into("in"), from("out")),
    ACL(800, 50, Tech.FILTERS, into("in"), from("out")),
    LIMITER(1000, 40, Tech.LIMITER, into("in"), from("out")),
    CRYPTO(300, 120, Tech.CRYPTO, into("in"), from("out")),
    CLASSIFIER(0, 40, Tech.QUEUES, into("in"), from("urgent"), from("important"), from("normal")),
    WRED(0, 35, Tech.QUEUES, into("in"), from("out")),
    MMU(0, 40, null, into("urgent"), into("important"), into("normal"), from("out")),
    SCHEDULER(0, 40, Tech.QUEUES, into("in"), from("out")),
    CPU(20, 80, null, into("in", Side.TOP, Signal.SELF), from("replies", Side.TOP, Signal.SELF), from("sessions", Side.RIGHT, Signal.SELF)),
    COPP(0, 40, Tech.FILTERS, into("in", Side.TOP, Signal.SELF), from("out", Side.BOTTOM, Signal.SELF)),
    BGP(0, 150, Tech.BGP, into("cpu", Side.LEFT, Signal.SELF), from("routes", Side.TOP, Signal.ROUTES), from("peer", Side.BOTTOM, Signal.SELF)),
    DYNAMIC(0, 70, Tech.DYNAMIC, into("cpu", Side.LEFT, Signal.SELF), from("routes", Side.TOP, Signal.ROUTES)),

    /** Things outside the devices. Cables come to them as they come to ports. */
    HOME(0, 0, null),
    NEIGHBOUR(0, 0, null, into("session", Side.TOP, Signal.SELF)),
    CACHE(2000, 0, null),
    ANALYZER(0, 0, null, into("copy", Side.TOP, Signal.COPY));

    val isInside: Boolean get() = this < HOME
    /** A cable can be put into it. */
    val hasJacks: Boolean get() = this == PORTS || this == HOME || this == NEIGHBOUR || this == CACHE
    /** At most one in a device. */
    val isSingle: Boolean get() = this != ACL && this != LIMITER && this != BGP
    fun socket(id: String): Socket? = sockets.firstOrNull { it.id == id }
}

/** What a person in the laboratory of the company introduces. */
enum class Tech { VLAN, QUEUES, LIMITER, FILTERS, BUNDLE, DYNAMIC, BGP, BALANCE, CRYPTO, MIRROR, CACHE, PON, FIBRE, TEN_GIG }

/** What work teaches. */
enum class Field { SWITCHING, ROUTES, CABLES, PROTECTION, SERVICE }

enum class Queue { URGENT, IMPORTANT, NORMAL }

/** What subscribers do. [down] is its part of their traffic, [up] is traffic back for one Mbit/s down. An [isElastic] use slows down, the rest breaks up. */
enum class Use(val queue: Queue, val down: Double, val up: Double, val isElastic: Boolean) {
    VIDEO(Queue.NORMAL, 0.50, 0.04, true), CLOUD(Queue.NORMAL, 0.14, 0.5, true), WEB(Queue.IMPORTANT, 0.20, 0.12, true),
    GAME(Queue.URGENT, 0.06, 0.4, false), CALL(Queue.URGENT, 0.05, 1.0, false), CITY(Queue.IMPORTANT, 0.05, 0.6, true)
}

/** What comes from outside and is not wanted. */
enum class Threat { SCAN, FLOOD, SPOOF }

@Serializable data class Pin(val block: Int, val socket: String)
@Serializable data class Line(val id: Int, val from: Pin, val to: Pin)

/** A row of the table of routes that the player has written. [via] is a neighbour or the routing table of another device. */
@Serializable data class Static(val via: Int, val use: Use? = null)

@Serializable
data class Setup(
    /** Networks let through. */ val vlans: Set<Int> = emptySet(),
    val statics: List<Static> = emptyList(),
    /** Mbit/s for one subscriber. */ val limit: Int = 0,
    val denies: Set<Threat> = emptySet(),
    /** Ports: several cables to one neighbour work as one. Routes: equal ways share the traffic. */ val isJoined: Boolean = false,
    /** The first queue goes before the others always, otherwise the queues get parts 4, 2 and 1. */ val isStrict: Boolean = true,
    /** The order of neighbours for BGP, the best first. */ val prefers: List<Int> = emptyList()
)

/** [device] is null for what stands outside. [ref] is the building or the contract the block speaks for. */
@Serializable
data class Block(val id: Int, val part: Part, val device: Int?, val x: Float, val y: Float, val setup: Setup = Setup(), val level: Int = 0, val ref: Int? = null, /** One of several networks of a building. */ val vlan: Int = 1)

/** Joins two blocks that have jacks. [lanes] is how many ports it takes on each side. */
@Serializable
data class Cable(val id: Int, val a: Int, val b: Int, val lanes: Int = 1, /** Mbit/s of one port. */ val speed: Int = 1000, /** Ports taken at the device; less than [lanes] behind an optical splitter. */ val ports: Int = lanes) {
    fun other(block: Int): Int = if (block == a) b else a
    fun touches(block: Int): Boolean = a == block || b == block
}

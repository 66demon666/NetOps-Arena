package com.warfarellen.netops.arena.game.core

/** What people do with their hands. It takes real time, and somebody has to be free for it. */
enum class WorkKind {
    /** Cables of one floor or hall. */ RUN, /** A cable along the streets. */ STREET, /** A torn or spoiled cable. */ SPLICE,
    /** Dust, contacts, fans: the device is almost new again. */ SERVICE, /** Looking for a hidden fault with instruments. */ SEARCH
}

/** Departments. */
enum class Dept { INSTALL, SUPPORT, SALES, OPERATIONS }

/** A piece of work that one engine asks for and another one gives to people. [target] is what it is about. */
data class Need(val kind: WorkKind, val target: Int, val building: Int, val hours: Double)

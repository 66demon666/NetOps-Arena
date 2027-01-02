package com.warfarellen.netops.arena.game.learning

import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Tech
import kotlinx.serialization.Serializable

/** The first steps, in order. Each one is done on the real screens; the conductor says what has been done. */
enum class Step { /** Agree with the first house. */ HOUSE, MOUNT, SCHEME, PORTS, OPERATOR, UPLINK, FIRST_MONEY, FLOORS, ORDER, TIDY, SECOND_HOUSE, ROUTER, HIRE, LAB }

/** Experiments on a bench and broken networks of clients. Every one is a small scheme with a goal. */
enum class Exercise(val field: Field, /** The technology it shortens. */ val tech: Tech? = null, /** Not in the list of lessons: comes with an order. */ val isOrder: Boolean = false) {
    SWITCH(Field.SWITCHING), LEARNING(Field.SWITCHING), ROUTER(Field.ROUTES), ADDRESSES(Field.ROUTES), RESERVE(Field.ROUTES),
    VLAN(Field.SWITCHING, Tech.VLAN), QUEUES(Field.SWITCHING, Tech.QUEUES), LIMITER(Field.ROUTES, Tech.LIMITER), FILTERS(Field.PROTECTION, Tech.FILTERS), BUNDLE(Field.SWITCHING, Tech.BUNDLE), DYNAMIC(Field.ROUTES, Tech.DYNAMIC),
    BGP(Field.ROUTES, Tech.BGP), BALANCE(Field.ROUTES, Tech.BALANCE), CRYPTO(Field.PROTECTION, Tech.CRYPTO), MIRROR(Field.SWITCHING, Tech.MIRROR), CACHE(Field.ROUTES, Tech.CACHE), PON(Field.CABLES, Tech.PON), TEN_GIG(Field.SWITCHING, Tech.TEN_GIG),
    FIX_CUT(Field.SWITCHING, null, true), FIX_COPY(Field.SWITCHING, null, true), FIX_CPU(Field.ROUTES, null, true), FIX_NAT(Field.ROUTES, null, true), FIX_VLAN(Field.SWITCHING, null, true), FIX_QUEUE(Field.SWITCHING, null, true),
    FIX_ROUTE(Field.ROUTES, null, true), FIX_FLOOD(Field.PROTECTION, null, true), FIX_RESERVE(Field.ROUTES, null, true), FIX_BGP(Field.ROUTES, null, true);

    companion object {
        val lessons: List<Exercise> = entries.filter { !it.isOrder }
        fun ofOrder(name: String): Exercise? = entries.firstOrNull { it.isOrder && it.name == "FIX_${name.uppercase()}" }
        fun of(tech: Tech): Exercise? = entries.firstOrNull { it.tech == tech }
    }
}

@Serializable
data class Learning(val steps: Set<Step> = emptySet(), /** The player does not want to be led. */ val isSilent: Boolean = false, val passed: Set<Exercise> = emptySet()) {
    val step: Step? get() = if (isSilent) null else Step.entries.firstOrNull { it !in steps }
}

/** Leads through the first days. Knows nothing of the rest: [Done] is the only thing it asks. */
object Teacher {
    fun interface Done { fun isDone(step: Step): Boolean }

    /** A step done before its turn counts too, so nobody is made to do a thing twice. */
    fun look(l: Learning, d: Done): Pair<Learning, List<Step>> = Step.entries.filter { it !in l.steps && d.isDone(it) }.let { new -> if (new.isEmpty()) l to new else l.copy(steps = l.steps + new) to new }
    fun pass(l: Learning, e: Exercise): Learning = l.copy(passed = l.passed + e)
    /** Experience for an experiment: the second time it teaches nothing. */
    fun worth(l: Learning, e: Exercise, hints: Int): Int = if (e in l.passed) 0 else (3 - hints).coerceAtLeast(if (hints >= 3) 0 else 1)
}

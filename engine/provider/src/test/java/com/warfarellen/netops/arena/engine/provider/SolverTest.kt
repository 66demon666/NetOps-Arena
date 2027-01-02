package com.warfarellen.netops.arena.engine.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolverTest {
    private val flats = SiteGroup(Segment.FLATS, 30)
    private val office = SiteGroup(Segment.OFFICE, 20)
    private val servers = SiteGroup(Segment.SERVERS, 12)

    @Test fun commonWishesGetASolution() {
        val wishes = listOf(
            Site(listOf(flats.copy(hosts = 45)), 2, 0, 1, mapOf(Goal.SERVED to 92)),
            Site(listOf(office), 1, 0, 1, mapOf(Goal.SERVED to 92, Goal.ONE_ADDRESS to 1)),
            Site(listOf(office.copy(hosts = 40)), 1, 0, 1, mapOf(Goal.VOICE_DELAY to 40)),
            Site(listOf(office, flats), 3, 0, 1, mapOf(Goal.PRIVATE to 1, Goal.JUNK_BLOCKED to 1)),
            Site(listOf(flats, servers), 2, 0, 1, mapOf(Goal.SERVED to 90, Goal.PRIVATE to 1, Goal.ATTACK_BLOCKED to 1), 110),
            Site(listOf(servers), 2, 0, 1, mapOf(Goal.SERVED to 90, Goal.ATTACK_BLOCKED to 1), 100),
            Site(listOf(office, office, office), 3, 0, 1, mapOf(Goal.SERVED to 88, Goal.JUNK_BLOCKED to 1)),
            Site(listOf(flats.copy(hosts = 60)), 1, 0, 1, mapOf(Goal.VOICE_DELAY to 30, Goal.JUNK_BLOCKED to 1)),
            Site(listOf(office.copy(hosts = 8)), 2, 0, 1, mapOf(Goal.SERVED to 90)),
            Site(listOf(office.copy(hosts = 25)), 2, 0, 1, mapOf(Goal.VOICE_DELAY to 30, Goal.ONE_ADDRESS to 1, Goal.JUNK_BLOCKED to 1))
        )
        val failed = wishes.filter { Solver.settle(it) == null }
        assertEquals(emptyList<Site>(), failed)
        wishes.forEach { s -> Solver.settle(s)!!.let { (site, answer) -> assertTrue(Solver.works(site, answer)); assertTrue(answer.blocks.values.mapNotNull { it.research }.all { it in Orders.needs(site) }) } }
    }

    @Test fun anImpossibleWishIsRefused() = assertNull(Solver.settle(Site(listOf(flats.copy(hosts = 900)), 2, 0, 1, mapOf(Goal.SERVED to 95))))
}

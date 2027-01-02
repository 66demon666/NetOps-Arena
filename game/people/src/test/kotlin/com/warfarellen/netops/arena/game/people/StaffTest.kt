package com.warfarellen.netops.arena.game.people

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Need
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.WorkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StaffTest {
    private val run = Need(WorkKind.RUN, 1, 2, 0.5)

    @Test fun `alone the owner does everything, one thing at a time`() {
        val p = Staff.assign(Staff.add(Staff.add(People(), 1, run), 2, run.copy(target = 2)), 23 * Clock.HOUR)
        assertEquals(listOf(0, null), p.works.map { it.worker })
        assertTrue(p.works.first().doneAt - 23 * Clock.HOUR in 20 * Clock.MINUTE..40 * Clock.MINUTE)
        val (next, done) = Staff.finish(p, Clock.DAY)
        assertEquals(1, done.size)
        assertEquals(0, Staff.assign(next, Clock.DAY).works.single().worker)
    }

    @Test fun `a fitter comes in the morning, an emergency is mended at night`() {
        val p = People(workers = listOf(Worker(7, 1, Dept.INSTALL, 50, salary = 100), Worker(8, 2, Dept.OPERATIONS, 50, salary = 100)))
        val a = Staff.assign(Staff.add(p, 1, run), 23 * Clock.HOUR).works.single()
        assertEquals(7, a.worker)
        assertTrue(a.doneAt > Clock.DAY + 9 * Clock.HOUR)
        val b = Staff.assign(Staff.add(p, 1, Need(WorkKind.SPLICE, 1, 2, 2.0), isUrgent = true), 23 * Clock.HOUR).works.single()
        assertEquals(8, b.worker)
        assertTrue(b.doneAt < Clock.DAY + 2 * Clock.HOUR)
    }

    @Test fun `support copes with about a hundred and thirty people`() {
        val one = People(workers = listOf(Worker(1, 1, Dept.SUPPORT, 50, salary = 100)))
        assertTrue(Staff.load(People(), Dept.SUPPORT, 40, 0, 0) < 1)
        assertTrue(Staff.load(People(), Dept.SUPPORT, 70, 0, 0) > 1)
        assertTrue(Staff.load(one, Dept.SUPPORT, 120, 0, 0) < 1)
        assertTrue(Staff.load(one, Dept.SUPPORT, 180, 0, 0) > 1)
    }

    @Test fun `overloaded people leave`() {
        var p = People(workers = listOf(Worker(1, 1, Dept.SUPPORT, 50, salary = 100)))
        val r = Random(1); var days = 0
        while (p.workers.isNotEmpty() && days < 60) { p = Staff.pass(p, 24.0, 0, mapOf(Dept.SUPPORT to 2.0), r).first; days++ }
        assertTrue("$days", days in 3..15)
    }

    @Test fun `a technology needs experience, time and sometimes a thing from the shelf`() {
        assertTrue(Staff.Lacks.EXPERIENCE in Staff.lacks(People(), Tech.QUEUES, setOf("SWITCH")))
        val able = Staff.practise(People(), Field.SWITCHING, 10)
        assertEquals(listOf(Staff.Lacks.GEAR), Staff.lacks(able, Tech.QUEUES, emptySet()))
        fun days(p: People): Int { var x = Staff.begin(p, Tech.QUEUES); var d = 0; while (x.lab != null) { x = Staff.pass(x, 6.0, 0, emptyMap(), Random(1)).first; d++ }; assertTrue(Tech.QUEUES in x.techs); return d }
        assertTrue(days(able) in 8..16)
        assertTrue(days(Staff.tried(able, Tech.QUEUES)) < days(able))
        assertTrue(days(able.copy(workers = listOf(Worker(1, 1, Dept.OPERATIONS, 80, salary = 1)))) < days(able))
    }

    @Test fun `hours of the owner end`() {
        assertNull(Staff.spend(People(hours = 1.0), 2.0))
        assertEquals(10.0, Staff.midnight(People(hours = 1.0)).hours, 0.0)
    }
}

package com.warfarellen.netops.arena.ui.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.conductor.Fix
import com.warfarellen.netops.arena.game.conductor.Goal
import com.warfarellen.netops.arena.game.conductor.Why
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use
import com.warfarellen.netops.arena.game.core.WorkKind
import com.warfarellen.netops.arena.game.economy.Entry
import com.warfarellen.netops.arena.game.events.Entry as LogEntry
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.learning.Step
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Reel
import com.warfarellen.netops.arena.game.plant.Supplier
import com.warfarellen.netops.arena.game.traffic.Stop
import com.warfarellen.netops.arena.model.Talk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Names go by the order of the enums of the engines: a new member without a name fails here, not on the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameWordsTest {
    @Test fun everyMemberHasItsName() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        fun check(id: Int, size: Int) = assertEquals(res.getResourceEntryName(id), size, res.getStringArray(id).size)
        check(R.array.game_parts, Part.entries.size); check(R.array.game_parts_about, Part.entries.size); check(R.array.game_sockets, Words.SOCKETS.size); check(R.array.game_signals, Signal.entries.size)
        check(R.array.game_gears, Gear.entries.size); check(R.array.game_gears_about, Gear.entries.size); check(R.array.game_reels, Reel.entries.size); check(R.array.game_reels_about, Reel.entries.size); check(R.array.game_suppliers, Supplier.entries.size)
        check(R.array.game_partners, Partner.entries.size); check(R.array.game_partners_about, Partner.entries.size); check(R.array.game_kinds, Kind.entries.size); check(R.array.game_techs, Tech.entries.size); check(R.array.game_techs_about, Tech.entries.size)
        check(R.array.game_fields, Field.entries.size); check(R.array.game_uses, Use.entries.size); check(R.array.game_queues, Queue.entries.size); check(R.array.game_queues_about, Queue.entries.size); check(R.array.game_threats, Threat.entries.size)
        check(R.array.game_depts, Dept.entries.size); check(R.array.game_depts_about, Dept.entries.size); check(R.array.game_works, WorkKind.entries.size); check(R.array.game_whys, Why.entries.size); check(R.array.game_stops, Stop.entries.size)
        check(R.array.game_fixes, Fix.Kind.entries.size); check(R.array.game_goals, Goal.entries.size); check(R.array.game_entries, Entry.entries.size); check(R.array.game_steps, Step.entries.size); check(R.array.game_steps_about, Step.entries.size)
        check(R.array.game_lacks, Staff.Lacks.entries.size); check(R.array.game_entry_kinds, LogEntry.Kind.entries.size); check(R.array.game_marks, Talk.Mark.entries.size); check(R.array.game_grades, Exam.LAST + 1)
        check(R.array.game_exercises, Exercise.entries.size); check(R.array.game_exercises_about, Exercise.entries.size); check(R.array.game_exercises_hint, Exercise.entries.size)
    }

    @Test fun everySocketHasItsName() {
        val ids = Part.entries.flatMap { it.sockets.toList() }.map { it.id }.toSet()
        assertEquals(emptySet<String>(), ids - Words.SOCKETS.toSet())
    }
}

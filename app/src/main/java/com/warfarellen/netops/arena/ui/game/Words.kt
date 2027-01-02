package com.warfarellen.netops.arena.ui.game

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.city.Building
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Need
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.News
import com.warfarellen.netops.arena.game.conductor.Why
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use
import com.warfarellen.netops.arena.game.core.WorkKind
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.events.Trace
import com.warfarellen.netops.arena.game.events.Verb
import com.warfarellen.netops.arena.game.learning.Step
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Room
import com.warfarellen.netops.arena.game.plant.Shape
import com.warfarellen.netops.arena.game.plant.Zone
import com.warfarellen.netops.arena.game.scheme.Device
import com.warfarellen.netops.arena.game.traffic.Stop
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.model.AppText
import kotlin.math.abs
import kotlin.math.roundToInt

/** Names of everything in the game. Lists go by the order of the enums of the engines; GameWordsTest checks their lengths. */
internal object Words {
    private fun list(id: Int) = lazy { AppText.array(id) }
    private val parts by list(R.array.game_parts)
    private val partsAbout by list(R.array.game_parts_about)
    private val sockets by list(R.array.game_sockets)
    private val signals by list(R.array.game_signals)
    private val gears by list(R.array.game_gears)
    private val gearsAbout by list(R.array.game_gears_about)
    val reels by list(R.array.game_reels)
    val reelsAbout by list(R.array.game_reels_about)
    val suppliers by list(R.array.game_suppliers)
    private val partners by list(R.array.game_partners)
    private val partnersAbout by list(R.array.game_partners_about)
    private val kinds by list(R.array.game_kinds)
    private val streets by list(R.array.game_streets)
    private val techs by list(R.array.game_techs)
    private val techsAbout by list(R.array.game_techs_about)
    private val fields by list(R.array.game_fields)
    private val uses by list(R.array.game_uses)
    val queues by list(R.array.game_queues)
    val queuesAbout by list(R.array.game_queues_about)
    private val threats by list(R.array.game_threats)
    private val depts by list(R.array.game_depts)
    private val deptsAbout by list(R.array.game_depts_about)
    private val works by list(R.array.game_works)
    private val whys by list(R.array.game_whys)
    private val stops by list(R.array.game_stops)
    val fixes by list(R.array.game_fixes)
    val terms by list(R.array.game_terms)
    val goals by list(R.array.game_goals)
    val entries by list(R.array.game_entries)
    private val steps by list(R.array.game_steps)
    private val stepsAbout by list(R.array.game_steps_about)
    val lacks by list(R.array.game_lacks)
    val entryKinds by list(R.array.game_entry_kinds)
    private val zones by list(R.array.game_zones)
    val marks by list(R.array.game_marks)
    val exercises by list(R.array.game_exercises)
    val exercisesAbout by list(R.array.game_exercises_about)
    val exercisesHint by list(R.array.game_exercises_hint)
    val grades by list(R.array.game_grades)
    /** The order of [sockets]. */
    val SOCKETS = listOf("rx", "tx", "mirror", "in", "known", "unknown", "out", "self", "replies", "routes", "expired", "urgent", "important", "normal", "sessions", "cpu", "peer", "session", "copy")

    fun get(id: Int, vararg args: Any?): String = AppText.get(id, *args)

    fun of(p: Part) = parts[p.ordinal]
    fun about(p: Part) = partsAbout[p.ordinal]
    fun of(g: Gear) = gears[g.ordinal]
    fun about(g: Gear) = gearsAbout[g.ordinal]
    fun of(p: Partner) = partners[p.ordinal]
    fun about(p: Partner) = partnersAbout[p.ordinal]
    fun of(k: Kind) = kinds[k.ordinal]
    fun of(t: Tech) = techs[t.ordinal]
    fun about(t: Tech) = techsAbout[t.ordinal]
    fun of(f: Field) = fields[f.ordinal]
    fun of(u: Use) = uses[u.ordinal]
    fun of(t: Threat) = threats[t.ordinal]
    fun of(d: Dept) = depts[d.ordinal]
    fun about(d: Dept) = deptsAbout[d.ordinal]
    fun of(w: WorkKind) = works[w.ordinal]
    fun of(w: Why) = whys[w.ordinal]
    fun of(s: Stop) = stops[s.ordinal]
    fun of(s: Step) = steps[s.ordinal]
    fun about(s: Step) = stepsAbout[s.ordinal]
    fun of(s: Signal) = signals[s.ordinal]
    fun socket(id: String) = SOCKETS.indexOf(id).let { if (it < 0) id else sockets[it] }

    fun street(name: Int) = streets[name % streets.size]
    fun address(b: Building) = "${street(b.street)}, ${b.number}"
    /** A house is known by its address, anything else by what it is and where. */
    fun of(b: Building): String = if (b.kind == Kind.HOUSE) address(b) else if (b.kind == Kind.BASE || b.kind == Kind.CENTER) of(b.kind) else "${of(b.kind)}, ${address(b)}"
    fun of(d: Device): String = d.name.ifBlank { gears[Gear.valueOf(d.model.name).ordinal] + if (d.number > 1) " № ${d.number}" else "" }
    fun room(g: Game, r: Room): String {
        val b = g.city.building(r.building) ?: return ""
        val z = r.zone?.let { i -> Look.zones(b).firstOrNull { it.index == i } }
        return when { b.kind == Kind.CENTER -> get(R.string.game_room_center); z != null -> get(R.string.game_room_far, zone(b, z)); b.kind == Kind.HOUSE -> get(R.string.game_room_house); else -> get(R.string.game_room_main) }
    }
    fun zone(b: Building, z: Zone): String = when (Look.shape(b.kind)) {
        Shape.SMALL -> zones[1]; Shape.CLASSES -> (if (z.vlan == 10) zones[2] else zones[3]).format(z.floor + 1); Shape.HALL -> zones[4].format(z.index + 1); Shape.SHOPS -> zones[5].format(z.index + 1); else -> zones[0].format(z.floor + 1)
    }
    /** A block the way the player knows it: people by their building, an operator by its name. */
    fun of(g: Game, b: Block): String = when (b.part) {
        Part.HOME -> g.city.building(b.ref)?.let { x -> of(x) + network(x, b.vlan) } ?: get(R.string.game_bench_home, b.ref ?: 1)
        Part.NEIGHBOUR -> g.peering.deal(b.id)?.let { of(it.partner) } ?: of(b.part)
        else -> of(b.part)
    }
    private fun network(b: Building, vlan: Int) = if (b.kind == Kind.SCHOOL) ". " + get(if (vlan == 10) R.string.game_net_staff else R.string.game_net_pupils) else ""

    // ---------- numbers ----------

    fun number(v: Double): String = "%,d".format(AppLanguage.current.locale, v.roundToInt()).replace("-", "−")
    fun money(v: Double): String = get(R.string.game_money, number(v))
    fun money(v: Int): String = money(v.toDouble())
    fun signed(v: Double): String = (if (v.roundToInt() > 0) "+" else "") + money(v)
    fun price(v: Double): String = get(R.string.game_money, if (v % 1.0 == 0.0) number(v) else "%.1f".format(AppLanguage.current.locale, v))
    fun percent(v: Double): String = "${(v * 100).roundToInt()}%"
    fun speed(v: Double): String = if (v >= 1000) get(R.string.game_gbps, "%.1f".format(AppLanguage.current.locale, v / 1000)) else get(R.string.game_mbps, if (v in 0.05..9.95) "%.1f".format(AppLanguage.current.locale, v) else number(v))
    fun hours(v: Double): String = get(R.string.game_hours, if (v % 1.0 < 0.05) v.roundToInt().toString() else "%.1f".format(AppLanguage.current.locale, v))
    /** How long is left: minutes, hours or days. */
    fun left(ms: Long): String = (ms.coerceAtLeast(0) / Clock.MINUTE).let { m -> if (m < 60) get(R.string.game_left_minutes, m.coerceAtLeast(1)) else if (m < 48 * 60) get(R.string.game_left_hours, (m + 30) / 60) else get(R.string.game_left_days, (m + 720) / 1440) }
    fun clock(time: Long): String = Clock.hour(time).let { h -> "%02d:%02d".format(h.toInt(), ((h % 1) * 60).toInt()) }
    fun moment(time: Long): String = get(R.string.game_moment, Clock.day(time), clock(time))

    fun of(n: Need): String = when (n) {
        is Need.Subscribers -> get(R.string.game_need_subscribers, n.count); is Need.Served -> get(R.string.game_need_served, of(n.kind).lowercase()); is Need.Fame -> get(R.string.game_need_fame, n.level)
        is Need.Grade -> get(R.string.game_need_grade, grades[n.level].lowercase()); is Need.Knows -> get(R.string.game_need_knows, of(n.tech)); Need.Fitter -> get(R.string.game_need_fitter)
    }

    // ---------- events ----------

    private val mark = Regex("@([bgwp])([A-Za-z0-9_]+)")
    /** Texts of events carry marks in place of names: the bank knows nothing of the city. */
    fun fill(g: Game, text: String): String = mark.replace(text) { m ->
        val v = m.groupValues[2]
        when (m.groupValues[1]) { "b" -> g.city.building(v.toIntOrNull())?.let(::of); "g" -> Gear.entries.firstOrNull { it.name == v }?.let(::of); "p" -> Partner.entries.firstOrNull { it.name == v }?.let(::of); else -> v.toIntOrNull()?.let(::face) } ?: ""
    }
    private val bank get() = Bank.of(AppLanguage.current.tag)
    fun face(face: Int): String = bank.faces[face % bank.faces.size].name
    fun role(face: Int): String = bank.faces[face % bank.faces.size].role

    fun of(g: Game, t: Trace): String? {
        val by = (if (t.by > 0) "+" else "−") + abs(t.by)
        val what = fill(g, t.what)
        return when (t.verb) {
            Verb.MONEY -> signed(t.by.toDouble()); Verb.FAME -> get(R.string.game_trace_fame, by); Verb.ENERGY -> get(R.string.game_trace_energy, by); Verb.KNOW -> get(R.string.game_trace_know, Field.entries.firstOrNull { it.name.equals(t.what, true) }?.let(::of) ?: what, by)
            Verb.MOOD -> get(R.string.game_trace_mood, what, by); Verb.SKILL -> get(R.string.game_trace_skill, what, by); Verb.SALARY -> get(R.string.game_trace_salary, what, by); Verb.LEAVE -> get(R.string.game_trace_leave, what)
            Verb.CANDIDATE -> get(R.string.game_trace_candidate); Verb.OFFER -> get(R.string.game_trace_offer); Verb.SUBS -> get(R.string.game_trace_subs, by); Verb.RIVAL -> get(R.string.game_trace_rival); Verb.DEBT -> get(R.string.game_trace_debt); Verb.PAY -> get(R.string.game_trace_pay)
            Verb.TEAR -> get(R.string.game_trace_tear, what); Verb.SPOIL -> get(R.string.game_trace_spoil, what); Verb.BREAK -> get(R.string.game_trace_break, what); Verb.BLACKOUT -> get(R.string.game_trace_blackout, what); Verb.LIGHT -> get(R.string.game_trace_light); Verb.NEIGHBOUR -> get(R.string.game_trace_neighbour, what)
            Verb.ATTACK -> get(R.string.game_trace_attack); Verb.CALM -> get(R.string.game_trace_calm); Verb.CLEAN -> get(R.string.game_trace_clean, what); else -> null
        }
    }

    /** One line about what has happened. Null when it has its own place on the screen. */
    fun of(g: Game, n: News): Pair<String, String>? {
        val a = n.args.map { fill(g, it) }
        fun at(i: Int) = a.getOrElse(i) { "" }
        return when (n.kind) {
            News.Kind.INCIDENT -> at(0) to at(1)
            News.Kind.OFFER -> get(R.string.game_news_offer) to at(0); News.Kind.ORDER_LOST -> get(R.string.game_news_order_lost) to at(0); News.Kind.ARRIVED -> get(R.string.game_news_arrived) to a.joinToString(", ")
            News.Kind.WORK_DONE -> get(R.string.game_news_work) to "${of(WorkKind.valueOf(n.args[0]))}. ${at(1)}"; News.Kind.TECH -> get(R.string.game_news_tech) to of(Tech.valueOf(n.args[0]))
            News.Kind.CANDIDATE -> get(R.string.game_news_candidate) to at(0); News.Kind.WORKER_LEFT -> get(R.string.game_news_left, at(0)) to get(R.string.game_news_left_text)
            News.Kind.BUILT -> get(R.string.game_news_built) to at(0); News.Kind.TENDER -> get(R.string.game_news_tender) to get(R.string.game_news_tender_text, at(0)); News.Kind.WON -> get(R.string.game_news_won) to get(R.string.game_news_won_text, at(0)); News.Kind.LOST -> get(R.string.game_news_lost) to get(R.string.game_news_lost_text, at(0))
            News.Kind.RIVAL -> get(if (n.args.getOrNull(1) == "down") R.string.game_news_rival_down else R.string.game_news_rival_up) to get(R.string.game_news_rival_text, price(n.args[0].toDoubleOrNull() ?: 0.0)); News.Kind.CLIENT_LEFT -> get(R.string.game_news_client_left) to at(0)
            News.Kind.BROKEN -> get(R.string.game_news_broken, at(0)) to at(1); News.Kind.HELP -> get(R.string.game_news_help) to get(R.string.game_news_help_text); News.Kind.WARNING -> get(R.string.game_news_warning) to get(R.string.game_news_warning_text, n.args.getOrElse(0) { "1" })
            News.Kind.BANKRUPT -> get(R.string.game_news_bankrupt) to get(R.string.game_news_bankrupt_text); News.Kind.DAY -> get(R.string.game_news_day, at(0)) to get(R.string.game_news_day_text, signed(n.args.getOrElse(1) { "0" }.toDouble()))
            News.Kind.ROUTE_ADDED -> get(R.string.game_news_route) to get(R.string.game_news_route_text); News.Kind.STEP -> get(R.string.game_news_step) to of(Step.valueOf(n.args[0])); News.Kind.FIRST -> get(R.string.game_news_first) to get(R.string.game_news_first_text)
        }
    }
}

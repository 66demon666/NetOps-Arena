package com.warfarellen.netops.arena.game.people

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Need
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.WorkKind
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.random.Random

/** [face] is the number of a name and a character, the app knows the words. */
@Serializable
data class Worker(val id: Int, val face: Int, val dept: Dept, val skill: Int, val mood: Int = 70, val salary: Int, val isHead: Boolean = false, val since: Long = 0, /** What they have told in a talk. */ val isOpen: Boolean = false)

@Serializable data class Candidate(val face: Int, val dept: Dept, val skill: Int, val salary: Int, val until: Long)

/** [worker] is 0 for the owner, null while it waits for somebody free. */
@Serializable
data class Work(val id: Int, val kind: WorkKind, val target: Int, val building: Int, val hours: Double, val worker: Int? = null, val startedAt: Long = 0, val doneAt: Long = 0, val isUrgent: Boolean = false)

/** A new technology on the bench of the office. */
@Serializable data class Lab(val tech: Tech, /** Engineer hours left. */ val left: Double, val total: Double, val worker: Int, /** The player has done the experiment too. */ val isHelped: Boolean = false)

@Serializable
data class People(
    val workers: List<Worker> = emptyList(), val candidates: List<Candidate> = emptyList(), val works: List<Work> = emptyList(),
    /** Hours the owner can still give today, and strength from 0 to 100. */ val hours: Double = 10.0, val energy: Int = 80,
    val experience: Map<Field, Int> = emptyMap(), /** Examinations passed. */ val grade: Int = 0, val techs: Set<Tech> = emptySet(), val lab: Lab? = null, /** Experiments the player has done alone. */ val tried: Set<Tech> = emptySet()
) {
    fun of(d: Dept): List<Worker> = workers.filter { it.dept == d }
    fun worker(id: Int?): Worker? = workers.firstOrNull { it.id == id }
    fun level(f: Field): Int = experience[f] ?: 0
    val isOwnerBusy: Boolean get() = works.any { it.worker == 0 }
}

/** What a technology takes. [gear] is the name of a thing that must lie on the shelf for the bench. */
enum class Recipe(val tech: Tech, val days: Double, val price: Int, val field: Field, val level: Int, val gear: String? = null, val after: Tech? = null) {
    VLAN(Tech.VLAN, 1.0, 120, Field.SWITCHING, 3), QUEUES(Tech.QUEUES, 2.0, 260, Field.SWITCHING, 8, "SWITCH"), LIMITER(Tech.LIMITER, 1.0, 180, Field.ROUTES, 4), FILTERS(Tech.FILTERS, 2.0, 300, Field.PROTECTION, 3),
    BUNDLE(Tech.BUNDLE, 1.0, 220, Field.SWITCHING, 10, "SFP1"), DYNAMIC(Tech.DYNAMIC, 2.0, 380, Field.ROUTES, 9, "ROUTER"), BGP(Tech.BGP, 3.0, 600, Field.ROUTES, 12), BALANCE(Tech.BALANCE, 1.0, 320, Field.ROUTES, 18, null, Tech.BGP),
    CRYPTO(Tech.CRYPTO, 3.0, 520, Field.PROTECTION, 10, "ROUTER", Tech.FILTERS), MIRROR(Tech.MIRROR, 1.0, 160, Field.SWITCHING, 5), CACHE(Tech.CACHE, 3.0, 700, Field.ROUTES, 14), PON(Tech.PON, 4.0, 900, Field.CABLES, 15, null, Tech.FIBRE), FIBRE(Tech.FIBRE, 2.0, 420, Field.CABLES, 7), TEN_GIG(Tech.TEN_GIG, 5.0, 1400, Field.SWITCHING, 25, null, Tech.BUNDLE);

    companion object { fun of(t: Tech): Recipe = entries.first { it.tech == t } }
}

sealed interface PeopleNews {
    data class Done(val work: Work) : PeopleNews
    data class Learned(val tech: Tech) : PeopleNews
    data class Left(val worker: Worker) : PeopleNews
    data class Knocked(val candidate: Candidate) : PeopleNews
}

/** Employees, their work, and what the company knows. Knows nothing of devices and money. */
object Staff {
    const val OWNER_HOURS = 10.0
    /** Names in the lists of the app. */
    const val FACES = 24

    // ---------- work ----------

    fun add(p: People, id: Int, need: Need, isUrgent: Boolean = false): People = if (p.works.any { it.kind == need.kind && it.target == need.target }) p else p.copy(works = p.works + Work(id, need.kind, need.target, need.building, need.hours, isUrgent = isUrgent))
    fun cancel(p: People, kind: WorkKind, target: Int): People = p.copy(works = p.works.filter { it.kind != kind || it.target != target })

    private fun fits(kind: WorkKind): List<Dept> = when (kind) { WorkKind.RUN, WorkKind.STREET -> listOf(Dept.INSTALL); else -> listOf(Dept.OPERATIONS, Dept.INSTALL) }
    private fun pace(p: People, worker: Int): Double = if (worker == 0) 0.9 + p.level(Field.CABLES).coerceAtMost(40) * 0.015 else p.worker(worker)!!.let { w -> (0.55 + w.skill / 100.0) * (if (w.mood < 30) 0.7 else 1.0) * if (p.of(w.dept).any { it.isHead }) 1.2 else 1.0 }

    /** Employees work from eight to nine in the evening, the owner and the emergency team at any hour. */
    private fun end(from: Long, hours: Double, isAnyHour: Boolean): Long = if (isAnyHour) from + (hours * Clock.HOUR).toLong() else Clock.due(from, hours)

    /** Gives waiting work to those who are free; the owner does what nobody else can, or what the player has taken. */
    fun assign(p: People, time: Long): People {
        var now = p
        p.works.filter { it.worker == null }.sortedByDescending { it.isUrgent }.forEach { w ->
            val busy = now.works.mapNotNull { it.worker }.toSet() + listOfNotNull(now.lab?.worker)
            val depts = fits(w.kind)
            val who = now.workers.filter { it.dept in depts && it.id !in busy }.sortedWith(compareBy({ depts.indexOf(it.dept) }, { -it.skill })).firstOrNull()?.id
                ?: 0.takeIf { now.workers.none { it.dept in depts } && !now.isOwnerBusy && now.lab?.worker != 0 } ?: return@forEach
            now = now.start(w, who, time)
        }
        return now
    }
    private fun People.start(w: Work, who: Int, time: Long) = copy(works = works.map { if (it.id == w.id) it.copy(worker = who, startedAt = time, doneAt = end(time, w.hours / pace(this, who), who == 0 || w.isUrgent)) else it })

    /** The owner puts on overalls. */
    fun takeOver(p: People, work: Int, time: Long): People? = p.works.firstOrNull { it.id == work && it.worker == null }?.takeIf { !p.isOwnerBusy && p.lab?.worker != 0 }?.let { p.start(it, 0, time) }

    fun next(p: People): Long? = listOfNotNull(p.works.filter { it.worker != null }.minOfOrNull { it.doneAt }, p.candidates.minOfOrNull { it.until }).minOrNull()

    /** Work that has come to its end by [time]. */
    fun finish(p: People, time: Long): Pair<People, List<Work>> = p.works.filter { it.worker != null && it.doneAt <= time }.let { done ->
        if (done.isEmpty()) p to emptyList() else p.copy(works = p.works - done.toSet(), workers = p.workers.map { w -> if (done.any { it.worker == w.id } && w.skill < 95) w.copy(skill = w.skill + 1) else w }) to done
    }

    // ---------- departments ----------

    /** How much of its strength a department needs now: over 1 it cannot cope. */
    fun load(p: People, d: Dept, subscribers: Int, devices: Int, business: Int): Double {
        val power = p.of(d).sumOf { w -> (0.5 + w.skill / 100.0) * (if (w.mood < 30) 0.6 else 1.0) } * if (p.of(d).any { it.isHead }) 1.25 else 1.0
        // The owner answers the phone alone while there are few subscribers.
        val (need, own) = when (d) { Dept.SUPPORT -> subscribers / 125.0 to 0.5; Dept.OPERATIONS -> devices / 14.0 to 0.5; Dept.SALES -> business / 6.0 to 0.35; Dept.INSTALL -> p.works.filter { it.kind == WorkKind.RUN || it.kind == WorkKind.STREET }.sumOf { it.hours } / 10 to 0.3 }
        return need / (power + own)
    }
    fun installs(p: People): Double = 9 + p.of(Dept.INSTALL).sumOf { 12 * (0.5 + it.skill / 100.0) }
    fun wages(p: People): Double = p.workers.sumOf { it.salary.toDouble() * if (it.isHead) 1.3 else 1.0 }

    fun candidate(p: People, r: Random, time: Long, dept: Dept? = null): Candidate? {
        val taken = p.workers.map { it.face } + p.candidates.map { it.face }
        val face = (0 until FACES).filter { it !in taken }.randomOrNull(r) ?: return null
        val skill = 25 + r.nextInt(50)
        return Candidate(face, dept ?: Dept.entries.random(r), skill, ((50 + skill * 1.7) * (0.9 + r.nextDouble() * 0.2)).roundToInt(), Clock.due(time, 30.0))
    }
    fun hire(p: People, id: Int, face: Int, time: Long): People? = p.candidates.firstOrNull { it.face == face }?.let { c -> p.copy(workers = p.workers + Worker(id, c.face, c.dept, c.skill, 70, c.salary, since = time), candidates = p.candidates - c) }
    fun refuse(p: People, face: Int): People = p.copy(candidates = p.candidates.filter { it.face != face })
    fun dismiss(p: People, id: Int): People = p.copy(workers = p.workers.filter { it.id != id }.map { if (it.dept == p.worker(id)?.dept) it.copy(mood = (it.mood - 6).coerceAtLeast(0)) else it }, works = p.works.map { if (it.worker == id) it.copy(worker = null) else it }, lab = p.lab?.takeIf { it.worker != id })
    fun move(p: People, id: Int, d: Dept): People = p.copy(workers = p.workers.map { if (it.id == id) it.copy(dept = d, isHead = false) else it }, works = p.works.map { if (it.worker == id) it.copy(worker = null) else it })
    fun raise(p: People, id: Int, by: Int): People = p.copy(workers = p.workers.map { if (it.id == id) it.copy(salary = it.salary + by, mood = (it.mood + by).coerceAtMost(100)) else it })
    fun canLead(p: People, id: Int): Boolean = p.worker(id)?.let { w -> w.skill >= 60 && w.mood >= 45 && p.of(w.dept).size >= 2 && p.of(w.dept).none { it.isHead } } == true
    fun lead(p: People, id: Int): People? = if (!canLead(p, id)) null else p.copy(workers = p.workers.map { if (it.id == id) it.copy(isHead = true, mood = (it.mood + 10).coerceAtMost(100)) else it })
    fun mood(p: People, id: Int, by: Int): People = p.copy(workers = p.workers.map { if (it.id == id) it.copy(mood = (it.mood + by).coerceIn(0, 100)) else it })

    // ---------- knowledge ----------

    fun practise(p: People, f: Field, points: Int): People = p.copy(experience = p.experience + (f to (p.level(f) + points).coerceIn(0, 100)))
    fun spend(p: People, hours: Double): People? = if (hours > p.hours + 1e-9) null else p.copy(hours = p.hours - hours)

    enum class Lacks { KNOWN, BUSY, EXPERIENCE, FIRST, GEAR, NOBODY }
    fun lacks(p: People, t: Tech, shelf: Set<String>): List<Lacks> = Recipe.of(t).let { r ->
        buildList {
            if (t in p.techs) { add(Lacks.KNOWN); return@buildList }
            if (p.lab != null) add(Lacks.BUSY)
            if (p.level(r.field) < r.level) add(Lacks.EXPERIENCE)
            if (r.after != null && r.after !in p.techs) add(Lacks.FIRST)
            if (r.gear != null && r.gear !in shelf) add(Lacks.GEAR)
        }
    }
    /** The best free engineer does it, or the owner at half the speed. */
    fun begin(p: People, t: Tech): People {
        val who = p.of(Dept.OPERATIONS).filter { w -> p.works.none { it.worker == w.id } }.maxByOrNull { it.skill }?.id ?: 0
        val hours = Recipe.of(t).days * 8 * if (t in p.tried) 0.6 else 1.0
        return p.copy(lab = Lab(t, hours, hours, who, t in p.tried))
    }
    /** The experiment done by hand shortens the work on the same technology. */
    fun tried(p: People, t: Tech): People = if (t in p.tried) p else p.copy(tried = p.tried + t, lab = p.lab?.let { if (it.tech == t && !it.isHelped) it.copy(left = it.left * 0.6, isHelped = true) else it })

    // ---------- time ----------

    /** Hours of ordinary life: the bench, moods. [loads] says how hard every department has it. */
    fun pass(p: People, hours: Double, time: Long, loads: Map<Dept, Double>, r: Random): Pair<People, List<PeopleNews>> {
        val news = mutableListOf<PeopleNews>()
        var now = p
        p.lab?.let { l ->
            // Eight hours of a day on average, whoever is at the bench.
            val done = hours / 3 * if (l.worker == 0) 0.6 else 0.6 + (p.worker(l.worker)?.skill ?: 40) / 125.0
            now = if (l.left <= done) now.copy(lab = null, techs = now.techs + l.tech).also { news += PeopleNews.Learned(l.tech) } else now.copy(lab = l.copy(left = l.left - done))
        }
        val day = hours / 24
        val moods = now.workers.map { w ->
            val load = loads[w.dept] ?: 0.5
            val change = (if (load > 1.1) -14 * (load - 1).coerceAtMost(1.5) else 3.0) * day
            w.copy(mood = (w.mood + change.toInt() + if (r.nextDouble() < kotlin.math.abs(change % 1)) (if (change > 0) 1 else -1) else 0).coerceIn(0, if (load > 1.1) 100 else maxOf(w.mood, 85)))
        }
        val gone = moods.filter { it.mood < 15 && r.nextDouble() < day * 0.5 }
        gone.forEach { news += PeopleNews.Left(it) }
        now = now.copy(workers = moods - gone.toSet(), candidates = now.candidates.filter { it.until > time }, works = now.works.map { x -> if (gone.any { it.id == x.worker }) x.copy(worker = null) else x })
        return now to news
    }

    fun midnight(p: People): People = p.copy(hours = OWNER_HOURS, energy = (p.energy + 12).coerceAtMost(100))
}

/** Examinations open large clients. */
object Exam {
    const val QUESTIONS = 5
    const val TO_PASS = 4
    const val LAST = 4
    private val PRICE = listOf(60, 150, 400, 900)
    private val TOPICS = listOf(
        listOf("top_ethernet_arp", "top_ip_forwarding", "top_dhcp", "top_dns", "top_cidr_vlsm"),
        listOf("top_vlan_stp", "top_stp", "top_nat_conntrack", "top_acl_firewall", "top_dns_tcp"),
        listOf("top_ospf_core", "top_lacp_mtu", "top_vpn_wireguard", "top_load_balancing", "top_fhrp_bfd"),
        listOf("top_bgp_policy", "top_ipsec", "top_ecmp_clos", "top_quic_tls", "top_nac_ports")
    )
    fun price(grade: Int): Int = PRICE[grade - 1]
    fun topics(grade: Int): List<String> = TOPICS[grade - 1]
    /** Experience of all kinds together that lets the player sit the next one. */
    fun needs(grade: Int): Int = listOf(12, 35, 80, 150)[grade - 1]
    fun total(p: People): Int = p.experience.values.sum()
    fun isReady(p: People): Boolean = p.grade < LAST && total(p) >= needs(p.grade + 1)
}

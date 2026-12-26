package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.model.AppText


/** What the player is good at. Every job and repair belongs to one direction, and only work in it teaches it. */
enum class Field {
    SWITCHING, ROUTING, SERVICES, SECURITY;

    val key: String get() = name.lowercase()

    companion object {
        fun of(key: String): Field? = entries.firstOrNull { it.key == key }

        private val topics = mapOf(
            "top_dhcp" to SERVICES, "top_dns" to SERVICES, "top_dns_tcp" to SERVICES, "top_load_balancing" to SERVICES, "top_ethernet_arp" to SWITCHING, "top_vlan_stp" to SWITCHING,
            "top_ip_forwarding" to ROUTING, "top_cidr_vlsm" to ROUTING, "top_nat_conntrack" to ROUTING, "top_ospf_core" to ROUTING, "top_acl_firewall" to SECURITY, "top_vpn_wireguard" to SECURITY
        )
        fun of(plan: JobPlan): Field = if (plan.kind == JobPlan.Kind.HELP) checkNotNull(topics[plan.topic]) { plan.id } else of(plan.goals)
        fun of(goals: List<Goal>): Field = if (goals.any { it.verb == "apart" }) SECURITY else SWITCHING
        fun of(kind: FaultKind): Field = when (kind) {
            FaultKind.BAD_CABLE, FaultKind.DUPLEX, FaultKind.PORT_OFF, FaultKind.WRONG_VLAN -> SWITCHING
            FaultKind.ROGUE_DHCP, FaultKind.NO_LEASES, FaultKind.DNS -> SERVICES
            FaultKind.IP_CONFLICT, FaultKind.MTU, FaultKind.NO_ROUTE -> ROUTING
        }
    }
}

/** What a client has written after a job. From [GOOD] stars on it opens the way up, a bad one takes one good one away. */
data class Review(val client: String, val title: String, val stars: Int, val day: Int) {
    companion object { const val GOOD = 4; const val BAD = 2 }
}

/** An examination that has begun. The questions are always the same for [seed], and every one is answered once. */
data class Exam(val grade: Int, val seed: Long, val asked: Int = 0, val right: Int = 0)

/** A thing the player works with. Without it the client's money goes on a rented one. */
data class Gear(val id: String, val name: String, val gives: String, val price: Int) {
    val rent: Int get() = (price / 5).coerceAtLeast(1)

    companion object {
        const val KIT = "tool_kit"
        const val CONSOLE = "tool_console"
        const val ANALYZER = "tool_analyzer"
        val all = listOf(
            Gear(KIT, AppText.get(R.string.code_crimper_and_cable_tester), AppText.get(R.string.code_cables_and_switches_in_jobs_from), 10),
            Gear(CONSOLE, AppText.get(R.string.code_laptop_with_a_console_cable), AppText.get(R.string.code_routers_and_security_in_jobs_from), 20),
            Gear(ANALYZER, AppText.get(R.string.code_traffic_analyzer), AppText.get(R.string.code_network_services_from_difficulty_two_and), 40)
        )
        fun of(id: String): Gear? = all.firstOrNull { it.id == id }
        fun neededFor(plan: JobPlan): List<Gear> = if (plan.level < 2) emptyList() else setOfNotNull(
            when (Field.of(plan)) { Field.SWITCHING -> KIT; Field.SERVICES -> ANALYZER; else -> CONSOLE }, ANALYZER.takeIf { plan.level > 2 }
        ).map { of(it)!! }
    }
}

/** How the player and their name grow: practice, directions, examinations, reviews and tools. */
object Growth {
    const val LAST_GRADE = 4
    const val QUESTIONS = 5
    const val TO_PASS = 4
    const val EXAM_HOURS = 2
    /** Days before the next attempt after a failed one. */
    const val EXAM_WAIT = 2
    private const val WORN = 20
    private val TECH_CEILING = listOf(25, 45, 65, 85, 100)
    private val EXAM_PRICE = listOf(4, 12, 30, 60)
    private val RANKS = listOf(8, 30, 70)
    /** Good reviews and the communication they allow. */
    private val SOFT_CEILING = listOf(0 to 25, 4 to 45, 12 to 65, 25 to 85, 40 to 100)

    private val TOPICS = listOf(
        listOf("top_ethernet_arp", "top_ip_forwarding", "top_dhcp", "top_dns", "top_cidr_vlsm"),
        listOf("top_vlan_stp", "top_stp", "top_nat_conntrack", "top_acl_firewall", "top_dns_tcp"),
        listOf("top_ospf_core", "top_lacp_mtu", "top_vpn_wireguard", "top_load_balancing", "top_fhrp_bfd"),
        listOf("top_bgp_policy", "top_ipsec", "top_ecmp_clos", "top_quic_tls", "top_nac_ports")
    )
    /** One question from each topic. */
    fun topics(grade: Int): List<String> = TOPICS[grade - 1]
    fun examPrice(grade: Int): Int = EXAM_PRICE[grade - 1]

    /** Practice the step from [level] to the next one takes: the more one knows, the longer. */
    fun cost(level: Int): Int = 2 + level / 8

    /** The highest value [stat] can grow to now. What is already above it stays. */
    fun ceiling(s: CareerState, id: String, stat: Stat): Int = when {
        id == "me" && stat == Stat.TECH -> TECH_CEILING[s.grade]
        id == "me" && stat == Stat.SOFT -> SOFT_CEILING.last { s.fame >= it.first }.second
        id == "city" && stat == Stat.TRUST -> (33 + 3 * s.fame).coerceAtMost(100)
        else -> stat.range.last
    }
    /** Good reviews needed for the next ceiling of communication, or null at the top. */
    fun nextSoft(s: CareerState): Int? = SOFT_CEILING.firstOrNull { it.first > s.fame }?.first

    fun rank(s: CareerState, f: Field): Int = RANKS.count { (s.fields[f] ?: 0) >= it }
    fun nextRank(s: CareerState, f: Field): Int? = RANKS.firstOrNull { it > (s.fields[f] ?: 0) }

    /** How many directions of which rank an examination asks for. */
    data class Need(val rank: Int, val count: Int)
    fun needs(grade: Int): List<Need> = when (grade) {
        1 -> listOf(Need(1, 2))
        2 -> listOf(Need(1, 4))
        3 -> listOf(Need(2, 3))
        else -> listOf(Need(2, 4), Need(3, 1))
    }
    fun has(s: CareerState, n: Need): Boolean = Field.entries.count { rank(s, it) >= n.rank } >= n.count

    fun works(s: CareerState, gear: String): Boolean = (s[gear]?.get(Stat.CONDITION) ?: 0) >= WORN
    fun missing(s: CareerState, plan: JobPlan): List<Gear> = Gear.neededFor(plan).filter { !works(s, it.id) }

    /** Advice needs no visit when there is internet at the desk. */
    fun isRemote(s: CareerState, plan: JobPlan): Boolean = plan.kind == JobPlan.Kind.HELP && Firm(s).works("my_router")
    /** Failed attempts the client knows about: the first one happens on the test bench, if there is one. */
    fun triesSeen(s: CareerState, job: Job): Int = if (job.tries > 0 && Firm(s).works("my_lab")) job.tries - 1 else job.tries

    /** A rented tool has to be fetched; an experienced person is faster. */
    fun hours(s: CareerState, plan: JobPlan): Int = (plan.hours - (if (rank(s, Field.of(plan)) >= 2) 1 else 0) - (if (isRemote(s, plan)) 1 else 0) + if (missing(s, plan).isEmpty()) 0 else 1).coerceAtLeast(1)
    /** What comes of [money] after the rent and with the extra an expert asks for. */
    fun pay(s: CareerState, plan: JobPlan, money: Int): Int = if (money <= 0) 0 else (money * (10 + rank(s, Field.of(plan))) / 10 - missing(s, plan).sumOf { it.rent }).coerceAtLeast(1)

    /** Points of practice for the direction of a job; the same work a second time teaches half as much. */
    internal fun points(s: CareerState, plan: JobPlan): Int = (2 + 2 * plan.level).let { if ("done:${plan.id}" in s.facts) it / 2 else it } + if (plan.kind == JobPlan.Kind.MAP && Firm(s).works("my_lab")) 2 else 0

    /** Adds [points] to what is practised in [stat] and turns them into levels while the ceiling allows. */
    internal fun practise(s: CareerState, stat: Stat, points: Int): Pair<CareerState, Int> {
        val me = s["me"]!!
        val top = ceiling(s, "me", stat)
        var level = me[stat]
        var pool = (s.practice[stat] ?: 0) + points
        while (level < top && pool >= cost(level)) { pool -= cost(level); level++ }
        // Practice above the ceiling is kept only up to one step, so an examination is felt at once but skips nothing.
        if (level >= top) pool = pool.coerceAtMost(cost(level))
        return s.copy(practice = s.practice + (stat to pool), entities = s.entities.map { if (it.id == "me") it.with(stat, level) else it }) to level - me[stat]
    }

    /** What a game from before the examinations deserves for what it has already reached. */
    internal fun earned(s: CareerState): CareerState = s.copy(
        grade = TECH_CEILING.indexOfFirst { (s["me"]?.get(Stat.TECH) ?: 0) <= it }.coerceAtLeast(0),
        fame = maxOf(s.jobsDone, ((s["city"]?.get(Stat.TRUST) ?: 0) - 33) / 3, SOFT_CEILING.first { (s["me"]?.get(Stat.SOFT) ?: 0) <= it.second }.first),
        fields = Field.entries.associateWith { RANKS[0] }.takeIf { s.hasContract }.orEmpty()
    )
}

// ---------- examinations ----------

fun CareerEngine.examReady(s: CareerState): Boolean = s.grade < Growth.LAST_GRADE && Growth.needs(s.grade + 1).all { Growth.has(s, it) }
/** Days to wait after a failed attempt. */
fun CareerEngine.examWait(s: CareerState): Int = ((s.talks["exam"] ?: return 0) + Growth.EXAM_WAIT - s.day).coerceAtLeast(0)
fun CareerEngine.canSit(s: CareerState): Boolean = s.isRunning && s.exam == null && examReady(s) && examWait(s) == 0 && s.money >= Growth.examPrice(s.grade + 1) && hasHours(s, Growth.EXAM_HOURS)

/** The fee is paid and the first question is on the table. */
fun CareerEngine.sit(state: CareerState, title: String): Tick {
    if (!canSit(state)) return Tick(state, emptyList())
    val (rolled, random) = roll(state)
    return step(rolled, title, Growth.EXAM_HOURS, Growth.examPrice(state.grade + 1)) { s, _ -> s.copy(exam = Exam(s.grade + 1, random.nextLong())) to emptyList() }
}

/** One answer. After the last one the result is in the journal. */
fun CareerEngine.answerExam(state: CareerState, isRight: Boolean, title: String): Tick {
    val exam = state.exam?.takeIf { state.isRunning } ?: return Tick(state, emptyList())
    val next = exam.copy(asked = exam.asked + 1, right = exam.right + if (isRight) 1 else 0)
    if (next.asked < Growth.QUESTIONS) return Tick(state.copy(exam = next), emptyList())
    return step(state.copy(exam = null), title, 0) { s, _ ->
        if (next.right >= Growth.TO_PASS) s.copy(grade = exam.grade) to listOf(Shown(s["me"]!!.name, null, 0, Shown.Note.GRADE))
        else s.copy(talks = s.talks + ("exam" to s.day)) to listOf(Shown(s["me"]!!.name, null, 0, Shown.Note.EXAM_FAILED))
    }.let { t -> t.copy(state = t.state.copy(log = t.state.log.dropLast(1) + t.state.log.last().copy(result = AppText.get(R.string.code_correct_answers_of, next.right, Growth.QUESTIONS)))) }
}

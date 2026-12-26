package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.model.AppLanguage

/** What the people of the company do. [room] is where they sit on the map of the own network, [tool] is what they cannot work without. */
enum class Dept(val room: String, val tool: String) {
    INSTALL("my_install", "my_lab"), SUPPORT("my_support", "my_monitor"), SALES("my_sales", "my_phone");

    val key: String get() = name.lowercase()

    companion object {
        fun of(key: String): Dept? = entries.firstOrNull { it.key == key }
    }
}

/** Somebody who would work for the player. The entity is built only when they are hired. */
data class Candidate(val id: String, val skill: Int, val salary: Int, val until: Long) {
    val of: Entity get() = Firm.people.first { it.id == id }
}

/** A node of the own network as it is sold. [ports] is 0 for a thing with one socket. */
data class FirmNode(val node: NetNode, val price: Int, val ports: Int, val gives: String, val needs: List<Goal>)

/** Money of one day by where it comes from. */
enum class DayMoney { CLIENTS, BOSS, INSTALL, HOSTING, SALARIES }

/** The player's own network and people as they work at this moment. Everything is computed, nothing is stored here. */
class Firm(private val s: CareerState) {
    /** The own network as a small world, for the map and the checks. */
    val world: CareerState = world(s, s.base)

    val nodes: List<FirmNode> get() = nodesOf(s)
    fun check(id: String, net: Net = s.base): List<Pair<Goal, Boolean>> {
        val view = NetView.of(world(s, net), net)
        return of(id)?.needs.orEmpty().filter { it.isAbout(view) }.map { it to it.holds(view) }
    }

    /** The thing is there, it is on, and it is wired the way it has to be. */
    fun works(id: String): Boolean = (s[id]?.isUp ?: Dept.entries.any { it.room == id && staff(it).isNotEmpty() }) && check(id).all { it.second }

    fun staff(d: Dept): List<Entity> = s.roles.filterValues { it == d }.keys.mapNotNull { s[it] }
    fun head(d: Dept): Entity? = s[s.heads[d]]
    fun isEquipped(d: Dept): Boolean = s.has(d.tool) && works(d.tool) && works(d.room)

    /** Strength in skilled people: 1.0 is one perfect worker with everything at hand. Without tools it is a half. */
    fun power(d: Dept): Double = staff(d).sumOf { p -> p[Stat.SKILL] / 100.0 * if (p[Stat.STRESS] > 80 || p[Stat.TRUST] < 30) 0.5 else 1.0 } * (if (isEquipped(d)) 1.0 else 0.5) * if (head(d) != null) 1.3 else 1.0

    /** Small orders the town gives in a day: known companies and good sellers get more. */
    val demand: Int get() = 3 + (s["city"]?.get(Stat.TRUST) ?: 0) / 10 + (power(Dept.SALES) * 8).toInt()

    val day: List<Pair<DayMoney, Int>> get() = listOf(
        DayMoney.CLIENTS to (s["company"]?.get(Stat.INCOME) ?: 0), DayMoney.BOSS to ((s["boss"]?.get(Stat.TRUST) ?: 50) - 50) / 12,
        DayMoney.INSTALL to (power(Dept.INSTALL) * 7).toInt().coerceAtMost(demand), DayMoney.HOSTING to if (works("my_hosting")) sites else 0, DayMoney.SALARIES to -salaries
    ).filter { it.second != 0 }
    /** Sites of satisfied clients, a thousand a day from each: nobody hosts with a stranger. */
    val sites: Int get() = (s.fame / 3).coerceAtMost(MAX_SITES)
    val salaries: Int get() = s.of(EntityKind.STAFF).sumOf { it[Stat.SALARY] }

    /** Three departments with heads and everything they need: the player is not a must any more. */
    val isWhole: Boolean get() = Dept.entries.all { head(it) != null && isEquipped(it) }

    companion object {
        const val MAX_SITES = 5
        private fun read(name: String) = checkNotNull(Firm::class.java.getResourceAsStream("/${AppLanguage.current.dir("career")}/$name")).bufferedReader(Charsets.UTF_8).use { it.readLines() }.filter { '|' in it && !it.startsWith("#") }

        val catalog: List<FirmNode> by lazy {
            val (needs, nodes) = read("firm.txt").map { l -> l.split('|').map { it.trim() } }.partition { it[0].startsWith("need ") }
            nodes.map { p -> FirmNode(
                NetNode(p[0], NodeKind.valueOf(p[1]), p[2].toFloat(), p[3].toFloat(), p[0], p[4]), p[5].toInt(), p[6].toInt(), p[7],
                needs.filter { it[0].removePrefix("need ") == p[0] }.map { n -> requireNotNull(Goal.parse("${n[1]} | ${n[2]}")) { n } }
            ) }
        }
        fun of(id: String): FirmNode? = catalog.firstOrNull { it.node.id == id }
        /** What can be bought: the rest is always there or comes with people. */
        val shop: List<FirmNode> by lazy { catalog.filter { it.price > 0 } }

        val people: List<Entity> by lazy {
            read("people.txt").map { l -> l.split('|').map { it.trim() } }.map { p ->
                Entity(p[0], EntityKind.STAFF, p[1], p[2], mapOf(Stat.TRUST to p[5].toInt(), Stat.STRESS to 20, Stat.SKILL to p[3].toInt(), Stat.SALARY to p[4].toInt()), secret = p[6])
            }
        }

        private fun nodesOf(s: CareerState) = catalog.filter { n -> n.node.id == "my_internet" || n.node.id == "my_desk" || s.has(n.node.id) || Dept.entries.any { it.room == n.node.id && it in s.roles.values } }

        fun world(s: CareerState, net: Net): CareerState {
            val site = Site(nodesOf(s).map { it.node }, emptySet(), if (s.has("my_router")) listOf("my_router" to "my_internet") else emptyList())
            return CareerState.at(site, net).let { it.copy(entities = it.entities + s.of(EntityKind.OWN)) }
        }

        /** Things with more cables than sockets. */
        fun overfull(s: CareerState, net: Net): List<FirmNode> = nodesOf(s).filter { n -> net.cables.count { it.first == n.node.id || it.second == n.node.id } > n.ports.coerceAtLeast(1) }

        fun isOwn(c: NetChange): Boolean = when (c) {
            is NetChange.Wire -> c.a.startsWith("my_") || c.b.startsWith("my_")
            is NetChange.Vlan -> c.node.startsWith("my_")
            else -> false
        }
    }
}

package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.model.AppLanguage

/** A condition of an event: "debt:x", "fact:x", "has:x", "kind:staff", "boss.trust<40", "staff.stress>60" for anyone of a kind, "full:cable", "done:3" jobs done, "job:taken" one is being done, "clock:16-20" hours of the day, "calm:now" nothing is wrong; "!" turns it round. */
data class Condition(val isNegative: Boolean, val verb: String, val arg: String, val stat: Stat? = null, val limit: Int = 0) {
    fun holds(s: CareerState): Boolean = isNegative != when (verb) {
        "base" -> Goal.parse(arg)!!.holds(NetView.of(Firm(s).world, s.base))
        "perk" -> Firm(s).works(arg)
        "dept" -> Dept.of(arg) in s.roles.values
        "debt" -> s.debts.any { it.id == arg }
        "fact" -> arg in s.facts
        "has" -> s.has(arg)
        "kind" -> s.entities.any { it.kind.name.equals(arg, ignoreCase = true) }
        "<" -> subjects(s).any { it[stat!!] < limit }
        "done" -> s.jobsDone >= arg.toInt()
        "job" -> s.jobs.any { it.isTaken && it.worker == null }
        "clock" -> arg.split('-').let { (from, to) -> Math.floorMod(s.time, CareerState.DAY) / CareerState.HOUR in from.toLong() until to.toLong() }
        "calm" -> s.open.isEmpty() && s.faults.isEmpty() && s.infected.isEmpty() && s.entities.all { it.isUp }
        "full" -> Lab(s).flows.values.any { it.isFull }
        "net" -> Goal.parse(arg)!!.holds(NetView.of(s, s.net))
        ">" -> subjects(s).any { it[stat!!] > limit }
        else -> false
    }

    /** Whether [e] is one of those the condition is about: an event that needs somebody tired must be about the tired one. */
    fun fits(s: CareerState, e: Entity): Boolean = isNegative || when {
        (verb == "<" || verb == ">") && e.kind.name.equals(arg, ignoreCase = true) -> if (verb == "<") e[stat!!] < limit else e[stat!!] > limit
        else -> true
    }

    /** One entity by its id, or all of a kind by its name. */
    private fun subjects(s: CareerState): List<Entity> = s[arg]?.let { listOf(it) } ?: s.entities.filter { it.kind.name.equals(arg, ignoreCase = true) }

    companion object {
        private val compare = Regex("(\\w+)\\.(\\w+)\\s*([<>])\\s*(-?\\d+)")
        fun parse(raw: String): Condition? {
            val s = raw.trim().removePrefix("!")
            val negative = raw.trim().startsWith("!")
            compare.matchEntire(s)?.let { m -> return Condition(negative, m.groupValues[3], m.groupValues[1], Stat.of(m.groupValues[2]) ?: return null, m.groupValues[4].toInt()) }
            val parts = s.split(':', limit = 2).takeIf { it.size == 2 && it[0] in setOf("debt", "fact", "has", "kind", "net", "full", "base", "perk", "dept", "done", "job", "clock", "calm") } ?: return null
            if ((parts[0] == "net" || parts[0] == "base") && Goal.parse(parts[1]) == null) return null
            if (parts[0] == "done" && parts[1].toIntOrNull() == null || parts[0] == "clock" && !Regex("\\d+-\\d+").matches(parts[1])) return null
            return Condition(negative, parts[0], parts[1])
        }
    }
}

data class Outcome(val effects: List<Effect>, val text: String)

/** Chance of success in percent: fixed, or the skill or trust of the person the event is about. */
data class Chance(val percent: Int = 100, val stat: Stat? = null)

data class Choice(
    val text: String, val hours: Int, val money: Int, val needs: Pair<Stat, Int>?, val chance: Chance?,
    val success: Outcome, val failure: Outcome?,
    /** Work the player does by hand on the map, see [Work]. */
    val work: String? = null
)

data class CareerEvent(
    val id: String, val chapters: IntRange, val from: String, val title: String, val text: String,
    val isUrgent: Boolean, val hours: Double, val isOnce: Boolean, val isChained: Boolean, val with: EntityKind?,
    val needs: List<Condition>, val choices: List<Choice>, val ignored: Outcome,
    /** What happens to the world at the moment the event comes. */
    val onArrival: List<Effect> = emptyList(),
    /** Not needed for the event, but any of these makes it far likelier. */
    val likelier: List<Condition> = emptyList(),
    /** About the player and small jobs; every other event is about the office of the first big client. */
    val isLife: Boolean = false,
    /** What changes from one time to the next: rows of words the text names as {key}, one row is taken together. */
    val cast: List<List<Map<String, String>>> = emptyList()
)

/** The offline base: events, entities that can appear, and names of debts. */
class EventBank(val events: List<CareerEvent>, val entities: List<Entity>, val debts: Map<String, String>, val works: List<Work> = emptyList()) {
    private val byId = events.associateBy { it.id }
    operator fun get(id: String): CareerEvent? = byId[id]
    fun work(id: String?): Work? = works.firstOrNull { it.id == id }
    fun entity(id: String): Entity? = entities.firstOrNull { it.id == id }

    companion object {
        val builtIn: EventBank by lazy {
            fun read(name: String) = checkNotNull(EventBank::class.java.getResourceAsStream("/${AppLanguage.current.dir("career")}/$name")) { name }.bufferedReader(Charsets.UTF_8).use { it.readText() }
            EventBank(parseEvents(read("events.txt")), parseEntities(read("entities.txt")), parseDebts(read("debts.txt")), Work.parseAll(read("works.txt")))
        }

        fun parseDebts(raw: String): Map<String, String> =
            raw.lines().filter { '|' in it }.associate { it.substringBefore('|').trim() to it.substringAfter('|').trim() }

        fun parseEntities(raw: String): List<Entity> = raw.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val p = line.split('|').map { it.trim() }
            val kind = EntityKind.valueOf(p[1])
            Entity(
                p[0], kind, p[2], p[3],
                p[4].split(',').associate { s ->
                    val (k, v) = s.trim().split(' ')
                    val stat = requireNotNull(Stat.of(k)) { "${p[0]}: $k" }
                    require(kind in stat.kinds) { "${p[0]}: $k" }
                    stat to v.toInt()
                },
                secret = p.getOrElse(5) { "" }, ends = p.getOrElse(6) { "" }.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }

        fun parseEvents(raw: String): List<CareerEvent> =
            raw.split(Regex("(?m)^=== ")).drop(1).map { block -> parseEvent(block) }

        private class Draft(val head: String?) {
            val effects = mutableListOf<Effect>(); val text = mutableListOf<String>()
            val badEffects = mutableListOf<Effect>(); val badText = mutableListOf<String>()
            fun success() = Outcome(effects, text.joinToString(" "))
            fun failure() = if (badText.isEmpty()) null else Outcome(badEffects, badText.joinToString(" "))
        }

        private fun parseEvent(block: String): CareerEvent {
            val lines = block.lines()
            val id = lines.first().trim()
            fun bad(what: String): Nothing = throw IllegalArgumentException("$id: $what")
            fun effects(s: String) = s.split(',').filter { it.isNotBlank() }.map { Effect.parse(it) ?: bad("effect $it") }
            val fields = mutableMapOf<String, String>()
            val drafts = mutableListOf<Draft>()
            val casts = mutableListOf<List<Map<String, String>>>()
            lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() }.forEach { l ->
                when {
                    l.startsWith("* ") -> drafts += Draft(l.drop(2))
                    l == "-" -> drafts += Draft(null)
                    l.startsWith("!=") -> drafts.last().badEffects += effects(l.drop(2))
                    l.startsWith("!>") -> drafts.last().badText += l.drop(2).trim()
                    l.startsWith("=") -> drafts.last().effects += effects(l.drop(1))
                    l.startsWith(">") -> drafts.last().text += l.drop(1).trim()
                    l.startsWith("cast:") && drafts.isEmpty() -> casts += l.removePrefix("cast:").let { c ->
                        val keys = c.substringBefore('=').split('/').map { it.trim() }
                        c.substringAfter('=').split('|').map { row -> row.split('/').map { it.trim() }.also { if (it.size != keys.size) bad("cast $row") }.let { keys.zip(it).toMap() } }
                    }
                    ':' in l && drafts.isEmpty() -> fields[l.substringBefore(':').trim()] = l.substringAfter(':').trim()
                    else -> bad("line $l")
                }
            }
            fun field(name: String) = fields[name].orEmpty()
            val chapters = field("chapter").split('-').map { it.trim().toInt() }
            val urgent = field("urgent") == "yes"
            return CareerEvent(
                id = id, chapters = chapters.first()..chapters.last(), from = field("from"), title = field("title").ifEmpty { bad("title") }, text = field("text").ifEmpty { bad("text") },
                isUrgent = urgent, hours = fields["hours"]?.toDouble() ?: if (urgent) 0.75 else 6.0, isOnce = field("once") == "yes", isChained = field("chained") == "yes",
                with = fields["with"]?.let { w -> EntityKind.valueOf(w.uppercase()) },
                needs = field("needs").split(',').filter { it.isNotBlank() }.map { Condition.parse(it) ?: bad("condition $it") },
                choices = drafts.filter { it.head != null }.map { d ->
                    val parts = d.head!!.split('|').map { it.trim() }
                    fun part(name: String) = parts.drop(1).firstOrNull { it.startsWith("$name ") }?.substringAfter(' ')
                    parts.drop(1).forEach { p -> if (p.substringBefore(' ') !in setOf("hours", "money", "need", "chance", "work")) bad("part $p") }
                    Choice(
                        parts[0], part("hours")?.toInt() ?: 0, part("money")?.toInt() ?: 0,
                        part("need")?.split(' ')?.let { (Stat.of(it[0]) ?: bad("need $it")) to it[1].toInt() },
                        part("chance")?.let { c -> c.toIntOrNull()?.let { Chance(it) } ?: Chance(stat = Stat.of(c) ?: bad("chance $c")) },
                        d.success(), d.failure(), part("work")
                    ).also { if ((it.chance != null) != (it.failure != null)) bad("chance without a failure: ${parts[0]}") }
                },
                ignored = drafts.singleOrNull { it.head == null }?.success() ?: bad("no ignored outcome"),
                onArrival = effects(field("on")),
                isLife = field("life") == "yes", cast = casts,
                likelier = field("likelier").split(',').filter { it.isNotBlank() }.map { Condition.parse(it) ?: bad("condition $it") }
            )
        }
    }
}

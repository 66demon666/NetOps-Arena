package com.warfarellen.netops.arena.game.events

import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Threat
import kotlinx.serialization.Serializable

/** Everything an incident, a decision or a model may do. There is nothing outside this list. */
enum class Verb(/** The largest step a model may ask for; 0 means that the number has no meaning. */ val limit: Int, /** The state of the real network changes. */ val isWorld: Boolean = false) {
    MONEY(150), FAME(5), ENERGY(10), KNOW(3), MOOD(12), SKILL(3), SALARY(20), LEAVE(0), CANDIDATE(0), OFFER(0), SUBS(5), RIVAL(8),
    LATER(72), DEBT(0), PAY(0), FACT(0), DROP(0), REVIEW(5), /** The blogger measures what there is. */ SHOWDOWN(0),
    TEAR(0, true), SPOIL(0, true), BREAK(0, true), BLACKOUT(4, true), LIGHT(0, true), NEIGHBOUR(6, true), ATTACK(6, true), CALM(0, true), CLEAN(0, true);
}

/** One thing that happens: "money-60", "know.cables+2", "later:event@8", "tear". [target] is a word, [value] a number. */
@Serializable
data class Effect(val verb: Verb, val target: String = "", val value: Int = 0) {
    fun text(): String = when (verb) {
        Verb.KNOW -> "know.$target" + signed()
        Verb.MONEY, Verb.FAME, Verb.ENERGY, Verb.MOOD, Verb.SKILL, Verb.SALARY, Verb.SUBS, Verb.RIVAL -> verb.name.lowercase() + signed()
        Verb.REVIEW -> "review:$value"
        else -> verb.name.lowercase() + (if (target.isEmpty()) "" else ":$target") + if (value == 0) "" else "@$value"
    }
    private fun signed() = (if (value < 0) "-" else "+") + kotlin.math.abs(value)

    companion object {
        private val number = Regex("(\\w+?)(?:\\.(\\w+))?([+-])(\\d+)")
        private val word = Regex("(\\w+)(?::(\\w+))?(?:@(\\d+))?")
        private val counted = setOf(Verb.MONEY, Verb.FAME, Verb.ENERGY, Verb.KNOW, Verb.MOOD, Verb.SKILL, Verb.SALARY, Verb.SUBS, Verb.RIVAL)

        fun parse(raw: String): Effect? {
            val s = raw.trim()
            number.matchEntire(s)?.destructured?.let { (v, t, sign, n) ->
                val verb = verb(v)?.takeIf { it in counted } ?: return null
                if ((verb == Verb.KNOW) != t.isNotEmpty() || verb == Verb.KNOW && Field.entries.none { it.name.equals(t, true) }) return null
                return Effect(verb, t, (n.toIntOrNull() ?: return null) * if (sign == "-") -1 else 1)
            }
            return word.matchEntire(s)?.destructured?.let { (v, t, n) ->
                val verb = verb(v)?.takeIf { it !in counted } ?: return null
                val value = n.toIntOrNull() ?: if (verb == Verb.REVIEW) t.toIntOrNull()?.takeIf { it in 1..5 } ?: return null else 0
                if (verb in setOf(Verb.LATER, Verb.DEBT, Verb.PAY, Verb.FACT, Verb.DROP) && t.isEmpty() || verb == Verb.LATER && value == 0) return null
                if (verb == Verb.ATTACK && Threat.entries.none { it.name.equals(t, true) }) return null
                Effect(verb, if (verb == Verb.REVIEW) "" else t, value)
            }
        }
        private fun verb(s: String) = Verb.entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }
}

/** What events ask about the game. The conductor answers, so the events know nothing of other engines. */
interface Scene {
    /** fame, energy, money, subs, done, know, talk, hour. */ fun number(key: String): Int
    /** gear, cable, street, poles, neighbour, routed, big, order:taken, dept:x, calm. */ fun has(key: String): Boolean
    /** Employees as the events see them. */ val people: List<Person>
}
class Person(val id: Int, val name: String, val role: String, val dept: Dept, val skill: Int, val mood: Int, val secret: String = "")

@Serializable
data class Condition(val isNot: Boolean, val key: String, /** '<', '>' or ' ' for "there is". */ val sign: Char = ' ', val limit: Int = 0) {
    private val isPersonal get() = key == "mood" || key == "skill"
    internal fun holds(s: Scene, e: Events): Boolean = isNot != when {
        isPersonal -> s.people.any { fits(it) }
        sign != ' ' -> compare(s.number(key))
        key.startsWith("debt:") -> e.debts.any { it.id == key.drop(5) }
        key.startsWith("fact:") -> key.drop(5) in e.facts
        else -> s.has(key)
    }
    internal fun fits(p: Person): Boolean = !isPersonal || compare(if (key == "mood") p.mood else p.skill)
    private fun compare(v: Int) = if (sign == '<') v < limit else v > limit

    companion object {
        private val numbers = setOf("fame", "energy", "money", "subs", "done", "know", "talk", "mood", "skill")
        private val words = setOf("gear", "cable", "street", "poles", "neighbour", "routed", "big", "calm")
        fun parse(raw: String): Condition? {
            val not = raw.trim().startsWith("!")
            val s = raw.trim().removePrefix("!")
            Regex("(\\w+)([<>])(-?\\d+)").matchEntire(s)?.destructured?.let { (k, sign, n) -> return if (k in numbers) Condition(not, k, sign[0], n.toInt()) else null }
            if (s.startsWith("done:")) return s.drop(5).toIntOrNull()?.let { Condition(not, "done", '>', it - 1) }
            if (s.startsWith("dept:") && Dept.entries.none { it.name.equals(s.drop(5), true) }) return null
            return if (s in words || s == "order:taken" || listOf("debt:", "fact:", "dept:").any { s.startsWith(it) && s.length > it.length }) Condition(not, s) else null
        }
    }
}

@Serializable data class Outcome(val effects: List<Effect> = emptyList(), val text: String = "")
/** A number of percent, or "know" and "talk": then what the player can do decides. */
@Serializable data class Chance(val percent: Int = 0, val by: String = "")
@Serializable data class Choice(val text: String, val hours: Int = 0, val money: Int = 0, val needs: Pair<String, Int>? = null, val chance: Chance? = null, val success: Outcome = Outcome(), val failure: Outcome? = null)

@Serializable
data class Story(
    val id: String, /** city, self, monitor or worker. */ val from: String, val title: String, val text: String, val choices: List<Choice>, val ignored: Outcome,
    val isUrgent: Boolean = false, val hours: Double = 6.0, val isOnce: Boolean = false, val isChained: Boolean = false, val isPersonal: Boolean = false,
    val needs: List<Condition> = emptyList(), val likelier: List<Condition> = emptyList(), val onArrival: List<Effect> = emptyList(), /** What the repair of the real fault brings. */ val fixed: Outcome? = null,
    val cast: List<List<Map<String, String>>> = emptyList()
)

/** A person who may come for a job. */
class Face(val name: String, val role: String, val dept: Dept, val secret: String)
/** Work for a client: an [exercise] on a scheme, or [questions] on a [topic]. */
class Plan(val id: String, val level: Int, val client: String, val title: String, val text: String, val pay: Int, val hours: Int, val exercise: String, val topic: String, val questions: Int, val hint: String)

/** Texts and rules that do not need the network. One folder for a language, with the same ids in both. */
class Bank(val stories: List<Story>, val plans: List<Plan>, val faces: List<Face>) {
    private val byId = stories.associateBy { it.id }
    fun story(id: String): Story? = byId[id]
    fun plan(id: String): Plan? = plans.firstOrNull { it.id == id }

    companion object {
        private val cache = HashMap<String, Bank>()
        fun of(language: String): Bank = synchronized(cache) { cache.getOrPut(if (language == "ru") "ru" else "en") { load(if (language == "ru") "ru" else "en") } }
        private fun load(dir: String): Bank {
            fun read(name: String) = checkNotNull(Bank::class.java.getResourceAsStream("/game-events/$dir/$name.txt")) { "$dir/$name" }.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return Bank(stories(read("life")) + stories(read("network")), plans(read("orders")), read("faces").lines().filter { '|' in it && !it.startsWith("#") }.map { l -> l.split('|').map { it.trim() }.let { Face(it[0], it[1], Dept.valueOf(it[2]), it[3]) } })
        }

        private fun blocks(raw: String) = raw.split(Regex("(?m)^=== ")).drop(1).map { it.lines() }

        fun plans(raw: String): List<Plan> = blocks(raw).map { l ->
            val f = l.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
            fun need(k: String) = requireNotNull(f[k]) { "${l[0]}: $k" }
            Plan(l[0].trim(), need("level").toInt(), need("client"), need("title"), need("text"), need("pay").toInt(), need("hours").toInt(), f["exercise"].orEmpty(), f["topic"].orEmpty(), f["questions"]?.toInt() ?: 0, f["hint"].orEmpty())
        }

        fun stories(raw: String): List<Story> = blocks(raw).map(::story)

        private class Draft(val head: String) { val good = mutableListOf<Effect>(); val bad = mutableListOf<Effect>(); val goodText = mutableListOf<String>(); val badText = mutableListOf<String>()
            fun success() = Outcome(good, goodText.joinToString(" ")); fun failure() = if (badText.isEmpty()) null else Outcome(bad, badText.joinToString(" ")) }

        private fun story(lines: List<String>): Story {
            val id = lines.first().trim()
            fun bad(what: String): Nothing = throw IllegalArgumentException("$id: $what")
            fun effects(s: String) = s.split(',').filter { it.isNotBlank() }.map { Effect.parse(it) ?: bad("effect $it") }
            fun conditions(s: String?) = s.orEmpty().split(',').filter { it.isNotBlank() }.map { Condition.parse(it) ?: bad("condition $it") }
            val fields = HashMap<String, String>(); val drafts = mutableListOf<Draft>(); val cast = mutableListOf<List<Map<String, String>>>()
            lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { l ->
                when {
                    l.startsWith("* ") || l == "-" || l == "+" -> drafts += Draft(l)
                    l.startsWith("!=") -> drafts.last().bad += effects(l.drop(2)); l.startsWith("!>") -> drafts.last().badText += l.drop(2).trim()
                    l.startsWith("=") -> drafts.last().good += effects(l.drop(1)); l.startsWith(">") -> drafts.last().goodText += l.drop(1).trim()
                    l.startsWith("cast:") -> cast += l.drop(5).let { c -> val keys = c.substringBefore('=').split('/').map { it.trim() }; c.substringAfter('=').split('|').map { row -> row.split('/').map { it.trim() }.also { if (it.size != keys.size) bad("cast $row") }.let { keys.zip(it).toMap() } } }
                    ':' in l && drafts.isEmpty() -> fields[l.substringBefore(':').trim()] = l.substringAfter(':').trim()
                    else -> bad("line $l")
                }
            }
            val urgent = fields["urgent"] == "yes"
            return Story(
                id, fields["from"] ?: bad("from"), fields["title"] ?: bad("title"), fields["text"] ?: bad("text"),
                drafts.filter { it.head.startsWith("* ") }.map { d ->
                    val parts = d.head.drop(2).split('|').map { it.trim() }
                    parts.drop(1).forEach { if (it.substringBefore(' ') !in setOf("hours", "money", "need", "chance")) bad("part $it") }
                    fun part(n: String) = parts.drop(1).firstOrNull { it.startsWith("$n ") }?.substringAfter(' ')
                    Choice(parts[0], part("hours")?.toInt() ?: 0, part("money")?.toInt() ?: 0, part("need")?.split(' ')?.let { it[0] to it[1].toInt() }, part("chance")?.let { c -> c.toIntOrNull()?.let { Chance(it) } ?: Chance(by = c) }, d.success(), d.failure())
                        .also { if ((it.chance != null) != (it.failure != null)) bad("chance without a failure: ${it.text}") }
                },
                drafts.singleOrNull { it.head == "-" }?.success() ?: bad("nothing for silence"), urgent, fields["hours"]?.toDouble() ?: if (urgent) 2.0 else 6.0, fields["once"] == "yes", fields["chained"] == "yes", fields["with"] == "worker",
                conditions(fields["needs"]), conditions(fields["likelier"]), effects(fields["on"].orEmpty()), drafts.singleOrNull { it.head == "+" }?.success(), cast
            )
        }
    }
}

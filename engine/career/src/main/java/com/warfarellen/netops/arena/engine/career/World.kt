package com.warfarellen.netops.arena.engine.career

/** Everything in the game is an entity with a few numbers, so that rules and a model can act on all of them in one way. */
enum class EntityKind { COMPANY, PLAYER, BOSS, USERS, STAFF, CLIENT, SUPPLIER, DEVICE, LINK, /** What the town says about the player: it decides who comes with work. */ CITY, /** A thing in the player's own network, see [Firm]. */ OWN, /** What the player works with, see [Gear]. */ TOOL }

/** A number of an entity. [maxStep] limits one change, whoever makes it. */
enum class Stat(val kinds: Set<EntityKind>, val maxStep: Int, val range: IntRange = 0..100) {
    MONEY(setOf(EntityKind.COMPANY), 300, -100_000..100_000),
    INCOME(setOf(EntityKind.COMPANY, EntityKind.CLIENT), 20, -100..500),
    ENERGY(setOf(EntityKind.PLAYER), 25),
    HOURS(setOf(EntityKind.PLAYER), 8, 0..24),
    TECH(setOf(EntityKind.PLAYER), 10),
    SOFT(setOf(EntityKind.PLAYER), 10),
    TRUST(setOf(EntityKind.BOSS, EntityKind.USERS, EntityKind.STAFF, EntityKind.CLIENT, EntityKind.SUPPLIER, EntityKind.CITY), 30),
    /** How much of the work in town is done already: the more, the harder it is to find the next one. */
    SATURATION(setOf(EntityKind.CITY), 30),
    STRESS(setOf(EntityKind.STAFF), 30),
    SKILL(setOf(EntityKind.STAFF), 15),
    PRICE(setOf(EntityKind.SUPPLIER), 20, 50..200),
    /** Thousands a day. People who came with the office are paid from its budget. */
    SALARY(setOf(EntityKind.STAFF), 3, 0..15),
    CONDITION(setOf(EntityKind.DEVICE, EntityKind.OWN, EntityKind.TOOL), 60),
    QUALITY(setOf(EntityKind.LINK), 30),
    LOAD(setOf(EntityKind.DEVICE, EntityKind.LINK), 40);

    val key: String get() = name.lowercase()

    companion object {
        fun of(key: String): Stat? = entries.firstOrNull { it.key == key.trim().lowercase() }
    }
}

data class Entity(
    val id: String,
    val kind: EntityKind,
    val name: String,
    val role: String,
    val stats: Map<Stat, Int>,
    /** Hidden reason of a person's behaviour; the player learns it in a talk. */
    val secret: String = "",
    val isSecretKnown: Boolean = false,
    /** Devices and links can be down. */
    val isUp: Boolean = true,
    val ends: List<String> = emptyList()
) {
    operator fun get(stat: Stat): Int = stats[stat] ?: 0
    fun with(stat: Stat, value: Int): Entity = copy(stats = stats + (stat to value.coerceIn(stat.range)))
}

/** The closed list of things that can happen in the world. Events and, later, the model speak only in these. */
sealed interface Effect {
    /** The same notation [parse] reads. */
    fun text(): String = when (this) {
        is Change -> "$target.${stat.key}${if (delta < 0) "-" else "+"}${kotlin.math.abs(delta)}"
        is SetTo -> "$target.${stat.key}=$value"
        is Power -> (if (isUp) "up:" else "down:") + target
        is Add -> "add:$entity"
        is Remove -> "drop:$target"
        is Reveal -> "reveal:$target"
        is AddDebt -> "debt:$id"
        is PayDebt -> "pay:$id"
        is AddFact -> "fact:$id"
        is Schedule -> "later:$event@$hours"
        Promote -> "promote"
        BreakLoops -> "unloop"
        is Rewire -> change.text()
        is Outbreak -> "outbreak:$node"
        Clean -> "clean"
        is Orders -> if (isLate) "delay:orders" else "rush:orders"
        is Break -> if (kind == null) "fault:any" else "fault:${kind.name.lowercase()}@$at"
        Contract -> "contract"
        is Offer -> "offer:$plan"
        is Buy -> "buy:$node"
        is Candidate -> "candidate:$who"
        is Hire -> "hire:$who"
        is Assign -> (if (isHead) "head:" else "assign:") + "$who@${dept?.key ?: "none"}"
        is Mend -> if (at.isEmpty()) "mend" else "mend:$at"
        is Practise -> "practice:${field.key}${if (delta < 0) "-" else "+"}${kotlin.math.abs(delta)}"
        is Rate -> "review:$stars"
    }

    data class Change(val target: String, val stat: Stat, val delta: Int) : Effect
    data class SetTo(val target: String, val stat: Stat, val value: Int) : Effect
    data class Power(val target: String, val isUp: Boolean) : Effect
    data class Add(val entity: String) : Effect
    data class Remove(val target: String) : Effect
    data class Reveal(val target: String) : Effect
    data class AddDebt(val id: String) : Effect
    data class PayDebt(val id: String) : Effect
    data class AddFact(val id: String) : Effect
    data class Schedule(val event: String, val hours: Int) : Effect
    data object Promote : Effect
    data class Rewire(val change: NetChange) : Effect
    /** Pulls cables out until no loop is left. */
    data object BreakLoops : Effect
    /** A virus starts at a place of the map and goes wherever the wiring and the VLANs let it. */
    data class Outbreak(val node: String) : Effect
    data object Clean : Effect
    /** Ordered equipment comes a day later or a day earlier. */
    data class Orders(val isLate: Boolean) : Effect
    /** A hidden breakdown; without a kind it is the oldest one nobody has looked at, or a random new one. */
    data class Break(val kind: FaultKind?, val at: String) : Effect
    /** The first big client: the network of its office, its director and people come into the care of the player. */
    data object Contract : Effect
    /** A job appears on the board; "any" is a random one the player is good enough for. */
    data class Offer(val plan: String) : Effect
    /** A node for the own network; it gives nothing until it is wired. */
    data class Buy(val node: String) : Effect
    /** Somebody asks for a job; "any" is a random person. */
    data class Candidate(val who: String) : Effect
    data class Hire(val who: String) : Effect
    data class Assign(val who: String, val dept: Dept?, val isHead: Boolean) : Effect
    /** Without a point it is the breakdown of the event being closed. */
    data class Mend(val at: String) : Effect
    /** Practice in one direction. */
    data class Practise(val field: Field, val delta: Int) : Effect
    /** A client writes a review. */
    data class Rate(val stars: Int) : Effect

    companion object {
        private val change = Regex("([$\\w]+)\\.(\\w+)\\s*([+\\-=])\\s*(-?\\d+)")
        private val fault = Regex("fault:(\\w+)@(\\w+(?:-\\w+)?)")
        private val seat = Regex("(assign|head):([$\\w]+)@(\\w+)")
        private val practice = Regex("practice:(\\w+)([+\\-])(\\d+)")
        private val later = Regex("later:(\\w+)@(\\d+)")

        /** Reads "boss.trust+5", "sw1.condition=100", "down:isp1", "add:pavel", "debt:no_backup", "later:event@8", "promote". */
        fun parse(raw: String): Effect? {
            val s = raw.trim()
            if (s == "promote") return Promote
            if (s == "contract") return Contract
            if (s == "unloop") return BreakLoops
            if (s == "clean") return Clean
            if (s == "mend") return Mend("")
            if (s == "fault:any") return Break(null, "")
            fault.matchEntire(s)?.destructured?.let { (k, at) -> return FaultKind.entries.firstOrNull { it.name.equals(k, ignoreCase = true) }?.let { Break(it, at) } }
            seat.matchEntire(s)?.destructured?.let { (verb, who, dept) -> return if (dept == "none" && verb == "assign") Assign(who, null, false) else Dept.of(dept)?.let { Assign(who, it, verb == "head") } }
            practice.matchEntire(s)?.destructured?.let { (f, sign, n) -> return Field.of(f)?.let { Practise(it, (n.toIntOrNull() ?: return null) * if (sign == "-") -1 else 1) } }
            NetChange.parse(s)?.let { return Rewire(it) }
            later.matchEntire(s)?.let { return Schedule(it.groupValues[1], it.groupValues[2].toInt()) }
            change.matchEntire(s)?.let { m ->
                val (target, stat, op, number) = m.destructured
                val st = Stat.of(stat) ?: return null
                val n = number.toIntOrNull() ?: return null
                return when (op) { "+" -> Change(target, st, n); "-" -> Change(target, st, -n); else -> SetTo(target, st, n) }
            }
            val (verb, arg) = s.split(':', limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() } ?: return null
            return when (verb) {
                "up" -> Power(arg, true)
                "down" -> Power(arg, false)
                "outbreak" -> Outbreak(arg)
                "mend" -> Mend(arg)
                "delay" -> Orders(true).takeIf { arg == "orders" }
                "rush" -> Orders(false).takeIf { arg == "orders" }
                "add" -> Add(arg)
                "offer" -> Offer(arg)
                "review" -> arg.toIntOrNull()?.takeIf { it in 1..5 }?.let { Rate(it) }
                "buy" -> Buy(arg)
                "candidate" -> Candidate(arg)
                "hire" -> Hire(arg)
                "drop" -> Remove(arg)
                "reveal" -> Reveal(arg)
                "debt" -> AddDebt(arg)
                "pay" -> PayDebt(arg)
                "fact" -> AddFact(arg)
                else -> null
            }
        }
    }
}

/** What an applied effect did, for the player: "Директор, доверие, +5". */
data class Shown(val name: String, val stat: Stat?, val delta: Int, val note: Note? = null) {
    enum class Note { /** A day without work. */ IDLE, JOINED, LEFT, UP, DOWN, DEBT, DEBT_PAID, SECRET, WIRED, UNWIRED, SETUP, INFECTED, CLEANED, ORDERED, DELIVERED, LATE, SOONER, TROUBLE, MENDED, OFFER, CONTRACT, BOUGHT, CANDIDATE, INSTALL, SUPPORT, SALES, NO_DEPT, HEAD, /** Practice that is not a new level yet. */ PRACTICE, PRAISED, SCOLDED, GRADE, EXAM_FAILED, SWITCHING, ROUTING, SERVICES, SECURITY }
}

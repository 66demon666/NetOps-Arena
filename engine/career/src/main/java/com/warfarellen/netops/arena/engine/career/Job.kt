package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.model.AppLanguage
import org.json.JSONObject

/** The network of a client the player works in for one job. [plain] switches have no settings; [router] is the way out. */
class Site(val nodes: List<NetNode>, val plain: Set<String>, val providers: List<Pair<String, String>>) {
    val router: String = nodes.firstOrNull { it.kind == NodeKind.ROUTER }?.id.orEmpty()
}

/**
 * What a client may need: a network to be done by hand ([Kind.MAP]) or advice, which is questions on [topic] ([Kind.HELP]).
 * The story can be told anew by a model, the goals and the network cannot.
 */
data class JobPlan(
    val id: String, val kind: Kind, val level: Int, val client: String, val title: String, val text: String, val pay: Int, val hours: Int,
    val topic: String = "", val questions: Int = 0,
    val hint: String = "", val site: Site? = null, val start: Net = Net(), val goals: List<Goal> = emptyList(), val solution: List<NetChange> = emptyList()
) {
    enum class Kind { MAP, HELP }

    companion object {
        val all: List<JobPlan> by lazy {
            parseAll(checkNotNull(JobPlan::class.java.getResourceAsStream("/${AppLanguage.current.dir("career")}/jobs.txt")).bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
        private val byId by lazy { all.associateBy { it.id } }
        fun of(id: String): JobPlan? = byId[id]

        fun parseAll(raw: String): List<JobPlan> = raw.split(Regex("(?m)^=== ")).drop(1).map { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val id = lines[0]
            fun all(name: String) = lines.drop(1).filter { it.startsWith("$name:") }.map { it.substringAfter(':').trim() }
            fun one(name: String) = requireNotNull(all(name).firstOrNull()) { "$id: no $name" }
            fun changes(name: String) = all(name).flatMap { it.split(',') }.map { c -> requireNotNull(NetChange.parse(c.trim())) { "$id: $c" } }
            val kind = Kind.valueOf(one("kind").uppercase())
            val plan = JobPlan(id, kind, one("level").toInt(), one("client"), one("title"), one("text"), one("pay").toInt(), one("hours").toInt())
            if (kind == Kind.HELP) return@map plan.copy(topic = one("topic"), questions = one("questions").toInt())
            val nodes = all("node").map { l -> l.split('|').map { it.trim() }.let { NetNode(it[0], NodeKind.valueOf(it[1]), it[2].toFloat(), it[3].toFloat(), it[0], it[4]) } }
            val site = Site(nodes, all("plain").flatMap { it.split(',') }.map { it.trim() }.toSet(), all("provider").map { it.substringBefore('-').trim() to it.substringAfter('-').trim() })
            val empty = CareerState.at(site, Net())
            plan.copy(
                hint = one("hint"), site = site, start = changes("start").fold(Net()) { n, c -> n.with(c, empty) },
                goals = all("goal").map { requireNotNull(Goal.parse(it)) { "$id: $it" } }, solution = changes("solution")
            )
        }
    }
}

/** An offer on the board or a job the player has taken. [until] is when the offer goes away or when the job must be done. */
data class Job(
    val id: Int, val plan: String, val client: String, val title: String, val text: String, val pay: Int, val until: Long, val isTaken: Boolean = false,
    /** Failed attempts on the map. */
    val tries: Int = 0,
    /** Questions of an advice answered so far. They are always the same for [seed], so leaving the page changes nothing. */
    val asked: Int = 0, val right: Int = 0, val seed: Long = 0,
    /** The fitter who does it; [until] is then the moment they are done. */
    val worker: String? = null
) {
    val of: JobPlan get() = checkNotNull(JobPlan.of(plan)) { plan }

    /** What is left of the promised money after [seen] failed attempts: a client does not pay in full for guesses. See also [Growth.pay]. */
    fun payAfter(seen: Int): Int = if (of.kind == JobPlan.Kind.MAP) (pay * (10 - 2 * seen).coerceAtLeast(4) / 10).coerceAtLeast(1) else pay

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("plan", plan); put("client", client); put("title", title); put("text", text); put("pay", pay); put("until", until); put("taken", isTaken)
        put("tries", tries); put("asked", asked); put("right", right); put("seed", seed); putOpt("worker", worker)
    }

    /** How a model tells the story of a job from the list. */
    data class Draft(val plan: JobPlan, val client: String, val title: String, val text: String, val pay: Int)

    companion object {
        fun fromJson(o: JSONObject): Job? = JobPlan.of(o.optString("plan"))?.let {
            Job(o.getInt("id"), it.id, o.optString("client"), o.optString("title"), o.optString("text"), o.optInt("pay"), o.optLong("until"), o.optBoolean("taken"), o.optInt("tries"), o.optInt("asked"), o.optInt("right"), o.optLong("seed"), o.optString("worker").ifEmpty { null })
        }

        /** Null when there is no offer in [o]; what is wrong with it goes to [problems]. */
        fun read(o: JSONObject?, s: CareerState, problems: MutableList<String>): Draft? {
            if (o == null || o.length() == 0) return null
            val plan = JobPlan.of(o.optString("template")) ?: run { problems += "offer: there is no template \"${o.optString("template")}\""; return null }
            val client = o.optString("client").trim(); val title = o.optString("title").trim(); val text = o.optString("text").trim()
            when {
                plan.level > CareerEngine.jobLevel(s) -> problems += "offer: ${plan.id} is too hard for now"
                client.length !in 2..60 || title.length !in 3..70 || text.length !in 20..400 -> problems += "offer: client 2-60, title 3-70, text 20-400 characters"
                else -> return Draft(plan, client, title, text, o.optInt("pay", plan.pay).coerceIn(plan.pay * 7 / 10, plan.pay * 14 / 10))
            }
            return null
        }
    }
}

/** Who the player was before the game: what there is to start with. */
enum class Start(val money: Int, val tech: Int, val soft: Int, val energy: Int) {
    TECH(12, 22, 6, 80), PEOPLE(12, 8, 22, 80), SAVER(35, 10, 10, 80)
}

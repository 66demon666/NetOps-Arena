package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.model.AppLanguage
import org.json.JSONArray
import org.json.JSONObject

enum class CareerStatus { PLAYING, FIRED, REVOLT, BANKRUPT, BURNOUT, ALONE, /** Nobody in town remembers the player: only before the first permanent client. */ FORGOTTEN, WON, /** The own company does without its owner. */ FREE }

/**
 * Where an incident came from. The player sees it only after the incident has come. [acts] is what the
 * model changed together with it, [refused] how many of its actions broke the rules.
 */
data class Incident(
    val uid: Int, val wall: Long, val title: String, val source: Source, val model: String = "", val seconds: Int = 0,
    val acts: List<Shown> = emptyList(), val refused: Int = 0,
    /** The model was asked first and did not manage it; [error] says why. */
    val isInstead: Boolean = false, val error: String = ""
) {
    /** [CHAIN]: it grew out of an earlier decision by the rules. */
    enum class Source { BASE, AI, CHAIN }
}

data class Order(val target: String, val at: Long)

/** What makes trouble more frequent now, with its weight. */
enum class Pressure { DOWN, TROUBLE, INFECTED, WORN, OVERLOAD, DEBTS, BOSS, USERS, TEAM, MONEY, TIRED, SILENCE }

/** An unwanted leftover of a decision. The older it is, the likelier it comes back as an event. */
data class Debt(val id: String, val since: Long, val cause: Int)

/** An event waiting for a decision. Times are game time, see [CareerState.time]. */
data class OpenEvent(val uid: Int, val eventId: String, val arrivedAt: Long, val deadline: Long, val who: String? = null, val cause: Int? = null, /** Failed attempts to do the work of the event. */ val tries: Int = 0,
    /** Who and what it is about this time, see [CareerEvent.cast]. */ val cast: Map<String, String> = emptyMap())

data class Planned(val eventId: String, val at: Long, val who: String? = null, val cause: Int? = null)

data class LogEntry(
    val id: Int,
    val time: Long,
    val day: Int,
    val kind: Kind,
    val title: String,
    /** What the player chose; empty when the event was ignored. */
    val choice: String = "",
    val result: String = "",
    val shown: List<Shown> = emptyList(),
    /** The earlier decision this event grew from. */
    val cause: Int? = null,
    /** Uid of the event this entry closes. */
    val event: Int? = null
) {
    enum class Kind { DECISION, IGNORED, DAY, CHAPTER, INFO, /** A job for a client; [choice] is the client, empty when the job was not done. */ JOB, /** Somebody of the support has answered instead of the player. */ HANDLED }
}

/**
 * The whole game. [time] is real time that never stops: milliseconds since the midnight of the first day by the
 * player's clock. [lastWall] is the clock moment up to which it was counted.
 */
data class CareerState(
    val seed: Long,
    val time: Long = 0,
    val lastWall: Long,
    val status: CareerStatus = CareerStatus.PLAYING,
    val isFreePlay: Boolean = false,
    val chapter: Int = 1,
    /** Events decided in this chapter. */
    val handled: Int = 0,
    val entities: List<Entity>,
    val debts: List<Debt> = emptyList(),
    val facts: Set<String> = emptySet(),
    val open: List<OpenEvent> = emptyList(),
    val planned: List<Planned> = emptyList(),
    val nextEventAt: Long = 0,
    val usedEvents: List<String> = emptyList(),
    val log: List<LogEntry> = emptyList(),
    val nextId: Int = 1,
    val net: Net = Net(),
    /** Events that are not in the base: written by a model or grown from a promise. Kept until they are decided. */
    val custom: List<CareerEvent> = emptyList(),
    val promises: List<Promise> = emptyList(),
    /** Game day of the last talk with a person. */
    val talks: Map<String, Int> = emptyMap(),
    /** Share of incidents a model writes, in percent; the rest comes from the base. */
    val aiShare: Int = 50,
    /** An incident is due and the model has been asked for it since this moment. */
    val aiWantedAt: Long? = null,
    val incidents: List<Incident> = emptyList(),
    /** New equipment on its way: the device it replaces and the moment it comes. */
    val orders: List<Order> = emptyList(),
    /** Places and servers with a virus. */
    val infected: Set<String> = emptySet(),
    /** Breakdowns the player has not found yet. */
    val faults: List<Fault> = emptyList(),
    /** Work offered to the player and taken by them. */
    val jobs: List<Job> = emptyList(),
    val jobsDone: Int = 0,
    /** Wiring of the own network, see [Firm]. */
    val base: Net = Net(),
    val candidates: List<Candidate> = emptyList(),
    /** Who works in which department; people without one help everywhere a little and nowhere much. */
    val roles: Map<String, Dept> = emptyMap(),
    val heads: Map<Dept, String> = emptyMap(),
    /** Days in a row the company has done without its owner. */
    val freeDays: Int = 0,
    /** Days in a row the player has hardly worked. */
    val idleDays: Int = 0,
    /** Practice in each direction, see [Growth]. */
    val fields: Map<Field, Int> = emptyMap(),
    /** Practice of a skill on the way to its next level. */
    val practice: Map<Stat, Int> = emptyMap(),
    /** Examinations passed. */
    val grade: Int = 0,
    val exam: Exam? = null,
    val reviews: List<Review> = emptyList(),
    /** Good reviews without the bad ones: it decides how far the name can grow. */
    val fame: Int = 0,
    /** Set only while a job is looked at: then the map, the devices and the goals are those of the client. */
    val site: Site? = null,
    /** False for a game saved by an older version, until its time is set by the clock. */
    val isOnClock: Boolean = true
) {
    val day: Int get() = (time / DAY).toInt() + 1
    val isRunning: Boolean get() = status == CareerStatus.PLAYING || isFreePlay
    val isLost: Boolean get() = status != CareerStatus.PLAYING && !isWon
    val isWon: Boolean get() = status == CareerStatus.WON || status == CareerStatus.FREE

    operator fun get(id: String?): Entity? = entities.firstOrNull { it.id == id }
    /** The first big client is served; before that there is only the player and small jobs. */
    val hasContract: Boolean get() = has("boss")
    /** The network of [job] as a small world of its own, for the map and the checks. */
    fun at(job: Job): CareerState = job.of.let { at(it.site!!, it.start) }
    fun has(id: String): Boolean = entities.any { it.id == id }
    fun of(kind: EntityKind): List<Entity> = entities.filter { it.kind == kind }
    val money: Int get() = this["company"]?.get(Stat.MONEY) ?: 0
    val teamTrust: Int? get() = of(EntityKind.STAFF).takeIf { it.isNotEmpty() }?.let { s -> s.sumOf { it[Stat.TRUST] } / s.size }
    fun entry(id: Int?): LogEntry? = log.firstOrNull { it.id == id }

    /** The same game with every moment put through [f]. */
    internal fun moved(f: (Long) -> Long): CareerState = copy(
        time = f(time), nextEventAt = f(nextEventAt), aiWantedAt = aiWantedAt?.let(f), open = open.map { it.copy(arrivedAt = f(it.arrivedAt), deadline = f(it.deadline)) },
        planned = planned.map { it.copy(at = f(it.at)) }, debts = debts.map { it.copy(since = f(it.since)) }, promises = promises.map { it.copy(due = f(it.due)) }, log = log.map { it.copy(time = f(it.time)) },
        jobs = jobs.map { it.copy(until = f(it.until)) }, candidates = candidates.map { it.copy(until = f(it.until)) }, orders = orders.map { it.copy(at = f(it.at)) }, faults = faults.map { it.copy(since = f(it.since)) }
    )

    companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val LAST_CHAPTER = 4

        fun at(site: Site, net: Net): CareerState = CareerState(
            seed = 0, lastWall = 0, net = net, site = site,
            entities = site.providers.map { (a, b) -> Entity("$a-$b", EntityKind.LINK, b, "", mapOf(Stat.QUALITY to 100, Stat.LOAD to 0), ends = listOf(a, b)) }
        )
    }
}

object CareerCodec {
    fun encode(s: CareerState): String = JSONObject().apply {
        put("v", 2); put("lang", AppLanguage.current.tag); put("seed", s.seed); put("time", s.time); put("lastWall", s.lastWall); put("onClock", s.isOnClock); put("status", s.status.name); put("free", s.isFreePlay)
        put("chapter", s.chapter); put("handled", s.handled); put("nextEventAt", s.nextEventAt); put("nextId", s.nextId)
        put("facts", JSONArray(s.facts.toList())); put("used", JSONArray(s.usedEvents))
        put("entities", s.entities.array { e ->
            put("id", e.id); put("kind", e.kind.name); put("name", e.name); put("role", e.role); put("secret", e.secret); put("known", e.isSecretKnown); put("up", e.isUp)
            put("ends", JSONArray(e.ends)); put("stats", JSONObject().apply { e.stats.forEach { (k, v) -> put(k.name, v) } })
        })
        put("net", s.net.toJson()); put("aiShare", s.aiShare); putOpt("aiWantedAt", s.aiWantedAt); put("talks", JSONObject(s.talks as Map<*, *>))
        put("custom", JSONArray(s.custom.map { EventJson.encode(it) }))
        put("promises", s.promises.array { put("who", it.who); put("text", it.text); put("event", it.eventId); put("due", it.due) })
        put("debts", s.debts.array { put("id", it.id); put("since", it.since); put("cause", it.cause) })
        put("open", s.open.array { put("uid", it.uid); put("event", it.eventId); put("at", it.arrivedAt); put("deadline", it.deadline); putOpt("who", it.who); putOpt("cause", it.cause); put("tries", it.tries); if (it.cast.isNotEmpty()) put("cast", JSONObject(it.cast as Map<*, *>)) })
        put("planned", s.planned.array { put("event", it.eventId); put("at", it.at); putOpt("who", it.who); putOpt("cause", it.cause) })
        put("incidents", s.incidents.array { i ->
            put("uid", i.uid); put("wall", i.wall); put("title", i.title); put("source", i.source.name); put("model", i.model); put("seconds", i.seconds)
            put("acts", i.acts.array(::fillShown)); put("refused", i.refused); put("instead", i.isInstead); put("error", i.error)
        })
        put("orders", s.orders.array { put("target", it.target); put("at", it.at) }); put("infected", JSONArray(s.infected.toList())); put("jobs", JSONArray(s.jobs.map { it.toJson() })); put("jobsDone", s.jobsDone)
        put("fields", JSONObject(s.fields.mapKeys { it.key.name } as Map<*, *>)); put("practice", JSONObject(s.practice.mapKeys { it.key.name } as Map<*, *>)); put("grade", s.grade); put("fame", s.fame)
        s.exam?.let { e -> put("exam", JSONObject().put("grade", e.grade).put("seed", e.seed).put("asked", e.asked).put("right", e.right)) }
        put("reviews", s.reviews.array { put("client", it.client); put("title", it.title); put("stars", it.stars); put("day", it.day) })
        put("base", s.base.toJson()); put("freeDays", s.freeDays); put("idleDays", s.idleDays); put("candidates", s.candidates.array { put("id", it.id); put("skill", it.skill); put("salary", it.salary); put("until", it.until) })
        put("roles", JSONObject(s.roles.mapValues { it.value.name } as Map<*, *>)); put("heads", JSONObject(s.heads.entries.associate { it.key.name to it.value } as Map<*, *>))
        put("faults", s.faults.array { f ->
            put("kind", f.kind.name); put("at", f.at); put("who", f.who); put("since", f.since); putOpt("ticket", f.ticket); put("returns", f.returns); put("checks", f.checks)
            put("readings", f.readings.array { put("title", it.title); put("lines", JSONArray(it.lines)) })
        })
        put("log", s.log.array { l ->
            put("id", l.id); put("time", l.time); put("day", l.day); put("kind", l.kind.name); put("title", l.title); put("choice", l.choice); put("result", l.result); putOpt("cause", l.cause); putOpt("event", l.event)
            put("shown", l.shown.array(::fillShown))
        })
    }.toString()

    private fun fillShown(o: JSONObject, s: Shown) { o.put("name", s.name); o.putOpt("stat", s.stat?.name); o.put("delta", s.delta); o.putOpt("note", s.note?.name) }
    private fun shown(a: JSONArray?) = a.objects().map { Shown(it.optString("name"), enum<Stat>(it.optString("stat")), it.optInt("delta"), enum<Shown.Note>(it.optString("note"))) }

    /** Null when the text is not a saved game. Unknown entries of a newer version are skipped, not fatal. */
    fun decode(raw: String): CareerState? = runCatching {
        val o = JSONObject(raw)
        val read = CareerState(
            seed = o.getLong("seed"), time = o.getLong("time"), lastWall = o.getLong("lastWall"),
            status = enum<CareerStatus>(o.optString("status")) ?: CareerStatus.PLAYING, isFreePlay = o.optBoolean("free"),
            chapter = o.getInt("chapter"), handled = o.optInt("handled"), nextEventAt = o.optLong("nextEventAt"), nextId = o.getInt("nextId"),
            facts = o.optJSONArray("facts").strings().toSet(), usedEvents = o.optJSONArray("used").strings(),
            entities = o.getJSONArray("entities").objects().mapNotNull { e ->
                val stats = e.getJSONObject("stats")
                Entity(
                    e.getString("id"), enum<EntityKind>(e.optString("kind")) ?: return@mapNotNull null, e.optString("name"), e.optString("role"),
                    Stat.entries.filter { stats.has(it.name) }.associateWith { stats.getInt(it.name) }, e.optString("secret"), e.optBoolean("known"), e.optBoolean("up", true),
                    e.optJSONArray("ends").strings()
                )
            },
            debts = o.optJSONArray("debts").objects().map { Debt(it.getString("id"), it.optLong("since"), it.optInt("cause")) },
            open = o.optJSONArray("open").objects().map { OpenEvent(it.getInt("uid"), it.getString("event"), it.optLong("at"), it.optLong("deadline"), it.text("who"), it.int("cause"), it.optInt("tries"), it.optJSONObject("cast").texts().toMap()) },
            planned = o.optJSONArray("planned").objects().map { Planned(it.getString("event"), it.getLong("at"), it.text("who"), it.int("cause")) },
            custom = o.optJSONArray("custom").objects().mapNotNull { runCatching { EventJson.decode(it) }.getOrNull() },
            promises = o.optJSONArray("promises").objects().map { Promise(it.getString("who"), it.optString("text"), it.getString("event"), it.optLong("due")) },
            talks = o.optJSONObject("talks")?.let { t -> t.keys().asSequence().associateWith { t.getInt(it) } }.orEmpty(),
            aiShare = o.optInt("aiShare", 50), aiWantedAt = if (o.has("aiWantedAt")) o.getLong("aiWantedAt") else null, isOnClock = o.optBoolean("onClock"),
            orders = o.optJSONArray("orders").objects().map { Order(it.getString("target"), it.getLong("at")) },
            infected = o.optJSONArray("infected").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getString(it) } }.toSet(),
            jobs = o.optJSONArray("jobs").objects().mapNotNull { Job.fromJson(it) }, jobsDone = o.optInt("jobsDone"),
            fields = o.optJSONObject("fields").numbers().mapNotNull { (k, v) -> enum<Field>(k)?.let { it to v } }.toMap(), practice = o.optJSONObject("practice").numbers().mapNotNull { (k, v) -> enum<Stat>(k)?.let { it to v } }.toMap(),
            grade = o.optInt("grade").coerceIn(0, Growth.LAST_GRADE), fame = o.optInt("fame"),
            exam = o.optJSONObject("exam")?.let { Exam(it.optInt("grade", 1).coerceIn(1, Growth.LAST_GRADE), it.optLong("seed"), it.optInt("asked"), it.optInt("right")) },
            reviews = o.optJSONArray("reviews").objects().map { Review(it.optString("client"), it.optString("title"), it.optInt("stars"), it.optInt("day")) },
            base = o.optJSONObject("base")?.let { Net.fromJson(it) } ?: Net(), freeDays = o.optInt("freeDays"), idleDays = o.optInt("idleDays"),
            candidates = o.optJSONArray("candidates").objects().map { Candidate(it.getString("id"), it.optInt("skill"), it.optInt("salary"), it.optLong("until")) }.filter { c -> Firm.people.any { it.id == c.id } },
            roles = o.optJSONObject("roles").texts().mapNotNull { (k, v) -> enum<Dept>(v)?.let { k to it } }.toMap(), heads = o.optJSONObject("heads").texts().mapNotNull { (k, v) -> enum<Dept>(k)?.let { it to v } }.toMap(),
            faults = o.optJSONArray("faults").objects().mapNotNull { f ->
                Fault(
                    enum<FaultKind>(f.optString("kind")) ?: return@mapNotNull null, f.optString("at"), f.optString("who"), f.optLong("since"), f.int("ticket"), f.optInt("returns"),
                    f.optJSONArray("readings").objects().map { Reading(it.optString("title"), it.optJSONArray("lines").strings()) }, f.optInt("checks")
                )
            },
            incidents = o.optJSONArray("incidents").objects().map { i ->
                Incident(
                    i.getInt("uid"), i.optLong("wall"), i.optString("title"), enum<Incident.Source>(i.optString("source")) ?: Incident.Source.BASE, i.optString("model"), i.optInt("seconds"),
                    shown(i.optJSONArray("acts")), i.optInt("refused"), i.optBoolean("instead"), i.optString("error")
                )
            },
            log = o.optJSONArray("log").objects().mapNotNull { l ->
                LogEntry(
                    l.getInt("id"), l.optLong("time"), l.optInt("day"), enum<LogEntry.Kind>(l.optString("kind")) ?: return@mapNotNull null, l.optString("title"), l.optString("choice"), l.optString("result"),
                    shown(l.optJSONArray("shown")), l.int("cause"), l.int("event")
                )
            }
        )
        // A game saved before the map existed gets the usual wiring of its devices.
        // The town and its jobs came later than the office: an older game gets them too.
        val known = if (read.has("city")) read else read.copy(entities = read.entities + EventBank.builtIn.entity("city")!!)
        val grown = if (o.has("grade")) known else Growth.earned(known)
        val wired = grown.copy(net = o.optJSONObject("net")?.let { Net.fromJson(it) } ?: Net.default(known))
        // Games saved before the app learned English carry no language.
        val worded = if (o.optString("lang", AppLanguage.RU.tag) == AppLanguage.current.tag) wired else wired.reworded()
        if (read.isOnClock) worded else worded.stretched(o.optInt("from", 9), o.optInt("to", 21))
    }.getOrNull()

    /**
     * The game in the present language of the app: names of people and things come from the lists again. Events have
     * only ids in a saved game, but the words chosen for them are dropped. What is already written in the log stays.
     */
    private fun CareerState.reworded(): CareerState = copy(
        entities = entities.map { e ->
            val listed = EventBank.builtIn.entity(e.id) ?: Firm.people.firstOrNull { it.id == e.id }
            val own = Firm.of(e.id).takeIf { e.kind == EntityKind.OWN }
            when {
                listed != null -> e.copy(name = listed.name, role = listed.role, secret = listed.secret)
                own != null -> e.copy(name = own.node.name, role = own.gives)
                else -> e
            }
        },
        open = open.map { it.copy(cast = it.cast.filterKeys { key -> key == CareerEngine.CLIENT }) }
    )

    /** Older versions counted only the working hours: their days become real ones. */
    private fun CareerState.stretched(from: Int, to: Int): CareerState {
        val length = (to - from).coerceAtLeast(1) * CareerState.HOUR
        return moved { t -> Math.floorDiv(t, length) * CareerState.DAY + from * CareerState.HOUR + Math.floorMod(t, length) }
    }

    private inline fun <reified T : Enum<T>> enum(name: String): T? = enumValues<T>().firstOrNull { it.name == name }
    private fun JSONObject?.texts(): List<Pair<String, String>> = this?.keys()?.asSequence()?.map { it to getString(it) }?.toList().orEmpty()
    private fun JSONObject?.numbers(): List<Pair<String, Int>> = this?.keys()?.asSequence()?.map { it to getInt(it) }?.toList().orEmpty()
    private fun JSONObject.text(key: String): String? = if (has(key)) optString(key) else null
    private fun JSONObject.int(key: String): Int? = if (has(key)) optInt(key) else null
    private fun <T> List<T>.array(fill: JSONObject.(T) -> Unit): JSONArray = JSONArray().also { a -> forEach { x -> a.put(JSONObject().apply { fill(x) }) } }
    private fun JSONArray?.strings(): List<String> = (0 until (this?.length() ?: 0)).map { this!!.optString(it) }
    private fun JSONArray?.objects(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }
}

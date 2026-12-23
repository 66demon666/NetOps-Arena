package com.warfarellen.netops.arena.engine.career

import org.json.JSONArray
import org.json.JSONObject

enum class Pace(val gapMinutes: Int, val maxOpen: Int) { CALM(200, 2), NORMAL(95, 3), FLOOD(30, 6) }

enum class CareerStatus { PLAYING, FIRED, REVOLT, BANKRUPT, BURNOUT, ALONE, WON }

enum class PauseReason { PLAYER, AWAY }

/** An unwanted leftover of a decision. The older it is, the likelier it comes back as an event. */
data class Debt(val id: String, val since: Long, val cause: Int)

/** An event waiting for a decision. Times are game time, see [CareerState.time]. */
data class OpenEvent(val uid: Int, val eventId: String, val arrivedAt: Long, val deadline: Long, val who: String? = null, val cause: Int? = null, /** Failed attempts to do the work of the event. */ val tries: Int = 0)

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
    val cause: Int? = null
) {
    enum class Kind { DECISION, IGNORED, DAY, CHAPTER, INFO }
}

/**
 * The whole game. [time] counts only the hours when the game runs (inside the player's working hours and not on
 * pause), so nothing expires at night. [lastWall] is the clock moment up to which it was counted.
 */
data class CareerState(
    val seed: Long,
    val time: Long = 0,
    val lastWall: Long,
    val fromHour: Int = 9,
    val toHour: Int = 21,
    val pace: Pace = Pace.NORMAL,
    val paused: PauseReason? = null,
    /** Game time when the player last opened the game. */
    val seenAt: Long = 0,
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
    /** A model may act for the entities of this game. */
    val isDirected: Boolean = false,
    val directedAt: Long = 0
) {
    val dayLength: Long get() = (toHour - fromHour).coerceAtLeast(1) * HOUR
    val day: Int get() = (time / dayLength).toInt() + 1
    val isRunning: Boolean get() = paused == null && (status == CareerStatus.PLAYING || isFreePlay)
    val isLost: Boolean get() = status != CareerStatus.PLAYING && status != CareerStatus.WON

    operator fun get(id: String?): Entity? = entities.firstOrNull { it.id == id }
    fun has(id: String): Boolean = entities.any { it.id == id }
    fun of(kind: EntityKind): List<Entity> = entities.filter { it.kind == kind }
    val money: Int get() = this["company"]?.get(Stat.MONEY) ?: 0
    val teamTrust: Int? get() = of(EntityKind.STAFF).takeIf { it.isNotEmpty() }?.let { s -> s.sumOf { it[Stat.TRUST] } / s.size }
    fun entry(id: Int?): LogEntry? = log.firstOrNull { it.id == id }

    companion object {
        const val HOUR = 3_600_000L
        const val LAST_CHAPTER = 4
    }
}

object CareerCodec {
    fun encode(s: CareerState): String = JSONObject().apply {
        put("v", 1); put("seed", s.seed); put("time", s.time); put("lastWall", s.lastWall); put("from", s.fromHour); put("to", s.toHour)
        put("pace", s.pace.name); putOpt("paused", s.paused?.name); put("seenAt", s.seenAt); put("status", s.status.name); put("free", s.isFreePlay)
        put("chapter", s.chapter); put("handled", s.handled); put("nextEventAt", s.nextEventAt); put("nextId", s.nextId)
        put("facts", JSONArray(s.facts.toList())); put("used", JSONArray(s.usedEvents))
        put("entities", s.entities.array { e ->
            put("id", e.id); put("kind", e.kind.name); put("name", e.name); put("role", e.role); put("secret", e.secret); put("known", e.isSecretKnown); put("up", e.isUp)
            put("ends", JSONArray(e.ends)); put("stats", JSONObject().apply { e.stats.forEach { (k, v) -> put(k.name, v) } })
        })
        put("net", s.net.toJson()); put("directed", s.isDirected); put("directedAt", s.directedAt); put("talks", JSONObject(s.talks as Map<*, *>))
        put("custom", JSONArray(s.custom.map { EventJson.encode(it) }))
        put("promises", s.promises.array { put("who", it.who); put("text", it.text); put("event", it.eventId); put("due", it.due) })
        put("debts", s.debts.array { put("id", it.id); put("since", it.since); put("cause", it.cause) })
        put("open", s.open.array { put("uid", it.uid); put("event", it.eventId); put("at", it.arrivedAt); put("deadline", it.deadline); putOpt("who", it.who); putOpt("cause", it.cause); put("tries", it.tries) })
        put("planned", s.planned.array { put("event", it.eventId); put("at", it.at); putOpt("who", it.who); putOpt("cause", it.cause) })
        put("log", s.log.array { l ->
            put("id", l.id); put("time", l.time); put("day", l.day); put("kind", l.kind.name); put("title", l.title); put("choice", l.choice); put("result", l.result); putOpt("cause", l.cause)
            put("shown", l.shown.array { put("name", it.name); putOpt("stat", it.stat?.name); put("delta", it.delta); putOpt("note", it.note?.name) })
        })
    }.toString()

    /** Null when the text is not a saved game. Unknown entries of a newer version are skipped, not fatal. */
    fun decode(raw: String): CareerState? = runCatching {
        val o = JSONObject(raw)
        val read = CareerState(
            seed = o.getLong("seed"), time = o.getLong("time"), lastWall = o.getLong("lastWall"), fromHour = o.getInt("from"), toHour = o.getInt("to"),
            pace = enum<Pace>(o.optString("pace")) ?: Pace.NORMAL, paused = enum<PauseReason>(o.optString("paused")), seenAt = o.optLong("seenAt"),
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
            open = o.optJSONArray("open").objects().map { OpenEvent(it.getInt("uid"), it.getString("event"), it.optLong("at"), it.optLong("deadline"), it.text("who"), it.int("cause"), it.optInt("tries")) },
            planned = o.optJSONArray("planned").objects().map { Planned(it.getString("event"), it.getLong("at"), it.text("who"), it.int("cause")) },
            custom = o.optJSONArray("custom").objects().mapNotNull { runCatching { EventJson.decode(it) }.getOrNull() },
            promises = o.optJSONArray("promises").objects().map { Promise(it.getString("who"), it.optString("text"), it.getString("event"), it.optLong("due")) },
            talks = o.optJSONObject("talks")?.let { t -> t.keys().asSequence().associateWith { t.getInt(it) } }.orEmpty(),
            isDirected = o.optBoolean("directed"), directedAt = o.optLong("directedAt"),
            log = o.optJSONArray("log").objects().mapNotNull { l ->
                LogEntry(
                    l.getInt("id"), l.optLong("time"), l.optInt("day"), enum<LogEntry.Kind>(l.optString("kind")) ?: return@mapNotNull null, l.optString("title"), l.optString("choice"), l.optString("result"),
                    l.optJSONArray("shown").objects().map { Shown(it.optString("name"), enum<Stat>(it.optString("stat")), it.optInt("delta"), enum<Shown.Note>(it.optString("note"))) }, l.int("cause")
                )
            }
        )
        // A game saved before the map existed gets the usual wiring of its devices.
        read.copy(net = o.optJSONObject("net")?.let { Net.fromJson(it) } ?: Net.default(read))
    }.getOrNull()

    private inline fun <reified T : Enum<T>> enum(name: String): T? = enumValues<T>().firstOrNull { it.name == name }
    private fun JSONObject.text(key: String): String? = if (has(key)) optString(key) else null
    private fun JSONObject.int(key: String): Int? = if (has(key)) optInt(key) else null
    private fun <T> List<T>.array(fill: JSONObject.(T) -> Unit): JSONArray = JSONArray().also { a -> forEach { x -> a.put(JSONObject().apply { fill(x) }) } }
    private fun JSONArray?.strings(): List<String> = (0 until (this?.length() ?: 0)).map { this!!.optString(it) }
    private fun JSONArray?.objects(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }
}

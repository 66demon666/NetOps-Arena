package com.warfarellen.netops.arena.engine.provider

import org.json.JSONArray
import org.json.JSONObject

/** The game as JSON, for the database and a backup. Unknown names are skipped, so that a newer save still opens. */
object WorldCodec {
    private fun <T> JSONArray?.read(f: (JSONObject) -> T?): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }
    private fun JSONArray?.ints(): List<Int> = if (this == null) emptyList() else (0 until length()).map { getInt(it) }
    private fun <T> List<T>.write(f: (T) -> JSONObject) = JSONArray().also { a -> forEach { a.put(f(it)) } }
    private inline fun <reified T : Enum<T>> JSONObject.enum(key: String): T? = optString(key).let { n -> enumValues<T>().firstOrNull { it.name == n } }

    fun encode(w: World): String = JSONObject().apply {
        put("v", VERSION)
        put("time", w.time); put("money", w.money); put("points", w.points); put("earned", w.earned); put("city", w.city.name); put("stars", w.stars); put("cities", w.cities)
        put("ordersDone", w.ordersDone); put("nextId", w.nextId); put("edits", w.edits); put("seed", w.seed); put("lastWall", w.lastWall)
        put("places", w.places.write { p -> JSONObject().put("id", p.id).put("kind", p.kind.name).put("name", p.name).put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("level", p.level).put("laid", JSONObject(p.laid.entries.associate { it.key.toString() to it.value.name } as Map<*, *>)).put("ring", p.isRing) })
        put("blocks", w.blocks.write(::block)); put("wires", w.wires.write(::wire))
        put("devices", w.devices.write { d -> JSONObject().put("id", d.id).put("name", d.name).put("place", d.place).put("unit", d.unit).put("size", d.size.name) })
        put("groups", w.groups.write { g -> JSONObject().put("block", g.block).put("count", g.count).put("mood", g.mood) })
        if (w.lessons.isNotEmpty()) put("lessons", JSONArray(w.lessons.sorted()))
        put("research", JSONArray(w.research.map { it.name }))
        put("blueprints", w.blueprints.write { b -> JSONObject().put("name", b.name).put("blocks", b.blocks.write(::block)).put("wires", b.wires.write(::wire)) })
        put("events", w.events.write { e -> JSONObject().put("kind", e.kind.name).put("from", e.from).put("until", e.until).put("target", e.target).put("power", e.power) })
        put("orders", w.orders.write(::order))
        put("troubles", w.troubles.write { t -> JSONObject().put("block", t.block).put("reason", t.reason.name).put("since", t.since).put("edits", t.editsAt) })
        put("meters", JSONArray().also { a -> w.meters.forEach { (id, m) -> a.put(JSONObject().put("block", id).put("samples", JSONArray(m.samples.map { it.toDouble() })).put("leak", m.leakSince).put("closed", m.closedUntil)) } })
    }.toString()

    private const val VERSION = 3

    /** A game from before subscribers had ports of their own. [decode] converts it, a copy of the text is worth keeping. */
    fun isOld(text: String): Boolean = text.isNotBlank() && runCatching { JSONObject(text).optInt("v", 1) < VERSION }.getOrDefault(false)

    /** Null for an empty or broken text. */
    fun decode(text: String): World? = if (text.isBlank()) null else runCatching {
        val o = JSONObject(text)
        val blocks = o.optJSONArray("blocks").read(::block)
        val ids = blocks.map { it.id }.toSet()
        val known = o.optJSONArray("research").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) } }
        val world = World(
            time = o.getLong("time"), money = o.getDouble("money"), points = o.getDouble("points"), earned = o.getDouble("earned"), city = o.enum<City>("city") ?: City.HOME, stars = o.optInt("stars"),
            cities = o.optInt("cities", 1), ordersDone = o.optInt("ordersDone"), lessons = o.optJSONArray("lessons").ints().toSet(), nextId = o.getInt("nextId"), edits = o.optInt("edits"), seed = o.optLong("seed", 1), lastWall = o.optLong("lastWall"),
            places = o.optJSONArray("places").read { p -> p.enum<PlaceKind>("kind")?.let { Place(p.getInt("id"), it, p.optString("name"), p.getDouble("x").toFloat(), p.getDouble("y").toFloat(), p.optInt("level", 1),
                p.optJSONObject("laid")?.let { m -> m.keys().asSequence().mapNotNull { k -> m.enum<Cable>(k)?.let { k.toInt() to it } }.toMap() }.orEmpty(), p.optBoolean("ring")) } },
            blocks = blocks, wires = o.optJSONArray("wires").read(::wire).filter { it.a.block in ids && it.b.block in ids },
            devices = o.optJSONArray("devices").read { d -> Device(d.getInt("id"), d.optString("name"), d.getInt("place"), d.optInt("unit", 1), d.enum<Chassis>("size") ?: Chassis.SMALL) },
            groups = o.optJSONArray("groups").read { g -> Group(g.getInt("block"), g.getDouble("count"), g.optDouble("mood", 0.7)) },
            research = Research.entries.filter { it.name in known || "PEERING" in known && (it == Research.OWN_AS || it == Research.EXCHANGE) }.toSet(),
            blueprints = o.optJSONArray("blueprints").read { b -> Blueprint(b.optString("name"), b.optJSONArray("blocks").read(::block), b.optJSONArray("wires").read(::wire)) },
            events = o.optJSONArray("events").read { e -> e.enum<EventKind>("kind")?.let { Event(it, e.getLong("from"), e.getLong("until"), e.optInt("target"), e.optDouble("power", 1.0)) } },
            orders = o.optJSONArray("orders").read(::order),
            troubles = o.optJSONArray("troubles").read { t -> t.enum<Reason>("reason")?.let { Trouble(t.getInt("block"), it, t.optLong("since"), t.optInt("edits")) } },
            meters = o.optJSONArray("meters").read { m -> m.getInt("block") to Meter(m.optJSONArray("samples").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getDouble(it).toFloat() } }, m.optLong("leak"), m.optLong("closed")) }.toMap()
        )
        val version = o.optInt("v", 1)
        val inDevices = if (version < 2) Migration.toDevices(world) else world
        if (version < 3) Migration.toPorts(inDevices) else inDevices
    }.getOrNull()

    private fun block(b: Block) = JSONObject().put("id", b.id).put("type", b.type.name).put("place", b.place).put("x", b.x.toDouble()).put("y", b.y.toDouble()).put("level", b.level).apply {
        b.device?.let { put("device", it) }
        b.segment?.let { put("segment", it.name) }
        b.peer?.let { put("peer", it.name) }
        if (b.type.isBoard) { put("tx", b.tx.toDouble()); put("ty", b.ty.toDouble()) }
        if (b.dead.isNotEmpty()) put("dead", JSONArray(b.dead.sorted()))
        val s = b.setup
        if (s == Setup()) return@apply
        put("vlans", JSONObject(s.vlans as Map<*, *>)); put("routes", JSONObject(s.routes as Map<*, *>)); put("auto", s.isAuto); put("limit", s.limit); put("shape", s.shape); put("commit", s.commit)
        put("reserve", s.reserve); put("alpha", s.alpha); put("weighted", s.isWeighted); put("off", JSONArray(s.off.sorted()))
        if (s.sessions.isNotEmpty()) put("sessions", JSONObject().also { m -> s.sessions.forEach { (id, x) -> m.put("$id", JSONObject().put("pref", x.preference).put("announce", x.announce.name).put("filter", x.isFiltered)) } })
        put("rules", s.rules.write { JSONObject().put("match", it.match.name).put("permit", it.isPermit) })
    }

    private fun block(o: JSONObject): Block? {
        val type = o.enum<BlockType>("type") ?: BlockType.UPLINK.takeIf { o.optString("type") == "INTERNET" } ?: return null
        val setup = if (!o.has("rules")) Setup() else Setup(
            vlans = o.optJSONObject("vlans")?.let { m -> m.keys().asSequence().associateWith { m.getInt(it) } }.orEmpty(),
            rules = o.optJSONArray("rules").read { r -> r.enum<Rule.Match>("match")?.let { Rule(it, r.optBoolean("permit")) } },
            routes = o.optJSONObject("routes")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty(),
            isAuto = o.optBoolean("auto"), limit = o.optInt("limit", 50), shape = o.optInt("shape"), commit = o.optInt("commit"),
            sessions = o.optJSONObject("sessions")?.let { m -> m.keys().asSequence().associate { k -> k.toInt() to m.getJSONObject(k).let { Session(it.optInt("pref", 100), it.enum<Session.Announce>("announce") ?: Session.Announce.OWN, it.optBoolean("filter")) } } }.orEmpty(),
            reserve = o.optInt("reserve", 8), alpha = o.optDouble("alpha", 1.0), isWeighted = o.optBoolean("weighted"), off = o.optJSONArray("off").ints().toSet()
        )
        return Block(o.getInt("id"), type, o.optInt("place"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.optInt("level", 1), setup, if (o.has("device")) o.getInt("device") else null, o.enum<Segment>("segment"), o.enum<Peer>("peer"),
            o.optDouble("tx", 0.0).toFloat(), o.optDouble("ty", 0.0).toFloat(), o.optJSONArray("dead").ints().toSet())
    }

    private fun wire(w: Wire) = JSONObject().put("id", w.id).put("a", "${w.a.block}:${w.a.socket}").put("b", "${w.b.block}:${w.b.socket}").put("link", w.link.name).put("level", w.level).put("broken", w.brokenUntil).apply { if (w.ports.isNotEmpty()) put("ports", JSONArray(w.ports)) }
    private fun end(s: String) = End(s.substringBefore(':').toInt(), s.substringAfter(':'))
    private fun wire(o: JSONObject): Wire? = o.enum<Link>("link")?.let { Wire(o.getInt("id"), end(o.getString("a")), end(o.getString("b")), it, o.optInt("level", 1), o.optLong("broken"), o.optJSONArray("ports").ints()) }

    private fun order(x: Order) = JSONObject().put("id", x.id).put("need", x.need).put("money", x.money).put("points", x.points).put("title", x.title).put("text", x.text).put("client", x.client).put("ai", x.isAi).put("held", x.held).apply {
        x.goal?.let { put("goal", it.name) }
        x.place?.let { put("place", it) }
        x.site?.let { put("site", site(it)) }
    }

    private fun order(o: JSONObject): Order? {
        val site = o.optJSONObject("site")?.let(::site)
        val goal = o.enum<Goal>("goal")
        if (site == null && goal == null) return null
        return Order(o.getInt("id"), site, goal, o.optDouble("need", 0.0), o.optDouble("money", 0.0), o.optDouble("points", 0.0), o.optString("title"), o.optString("text"), o.optString("client"),
            o.optBoolean("ai"), if (o.has("place")) o.getInt("place") else null, o.optInt("held"))
    }

    private fun site(s: Site) = JSONObject().put("exit", s.exitLevel).put("slots", s.slots).put("blockLevel", s.blockLevel).put("attack", s.attack).put("preset", s.preset).put("building", s.building.name).put("uplinks", JSONArray(s.uplinks.map { it?.name ?: "" }))
        .put("groups", s.groups.write { JSONObject().put("segment", it.segment.name).put("hosts", it.hosts).put("name", it.name) }).put("goals", JSONObject(s.goals.mapKeys { it.key.name } as Map<*, *>))

    private fun site(o: JSONObject) = Site(
        o.optJSONArray("groups").read { g -> g.enum<Segment>("segment")?.let { SiteGroup(it, g.optInt("hosts"), g.optString("name")) } }, o.optInt("exit", 1), o.optInt("slots", 8), o.optInt("blockLevel", 1),
        o.optJSONObject("goals")?.let { m -> m.keys().asSequence().mapNotNull { k -> Goal.entries.firstOrNull { it.name == k }?.let { it to m.getInt(k) } }.toMap() }.orEmpty(), o.optInt("attack"),
        o.optJSONArray("uplinks")?.let { a -> (0 until a.length()).map { i -> Peer.entries.firstOrNull { it.name == a.optString(i) } } } ?: listOf(null), o.optInt("preset"), o.enum<Building>("building") ?: Building.OFFICE
    )
}

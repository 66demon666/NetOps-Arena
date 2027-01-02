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
        put("places", w.places.write { p -> JSONObject().put("id", p.id).put("kind", p.kind.name).put("name", p.name).put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("level", p.level).put("laid", JSONObject(p.laid.entries.associate { it.key.toString() to it.value.name } as Map<*, *>)).put("ring", p.isRing).apply {
            if (p.gear.isNotEmpty()) put("gear", p.gear.write { JSONObject().put("id", it.id).put("kind", it.kind.name).put("unit", it.unit) })
            put("inputs", p.inputs); put("cell", p.cell); p.hall?.let { put("hall", it.name) }; p.parent?.let { put("parent", it) }
            if (p.runs.isNotEmpty()) put("runs", p.runs.write { JSONObject().put("outlet", it.outlet).put("kind", it.kind.name).put("cells", JSONArray(it.cells)).put("ready", it.isReady) })
            if (p.trays.isNotEmpty()) put("trays", JSONObject(p.trays.mapKeys { it.key.toString() } as Map<*, *>))
        } })
        put("company", company(w.company)); put("cuts", w.cuts.write { JSONObject().put("street", it.street).put("pole", it.isPole).put("since", it.since) }); put("ducts", JSONArray(w.ducts.sorted()))
        put("blocks", w.blocks.write(::block)); put("wires", w.wires.write(::wire))
        put("devices", w.devices.write { d -> JSONObject().put("id", d.id).put("name", d.name).put("place", d.place).put("unit", d.unit).put("size", d.size.name).put("feeds", JSONArray(d.feeds)).put("dark", d.isOff) })
        put("groups", w.groups.write { g -> JSONObject().put("block", g.block).put("count", g.count).put("mood", g.mood) })
        if (w.lessons.isNotEmpty()) put("lessons", JSONArray(w.lessons.sorted()))
        put("research", JSONArray(w.research.map { it.name }))
        put("blueprints", w.blueprints.write { b -> JSONObject().put("name", b.name).put("blocks", b.blocks.write(::block)).put("wires", b.wires.write(::wire)) })
        put("events", w.events.write { e -> JSONObject().put("kind", e.kind.name).put("from", e.from).put("until", e.until).put("target", e.target).put("power", e.power) })
        put("orders", w.orders.write(::order))
        put("troubles", w.troubles.write { t -> JSONObject().put("block", t.block).put("reason", t.reason.name).put("since", t.since).put("edits", t.editsAt) })
        put("meters", JSONArray().also { a -> w.meters.forEach { (id, m) -> a.put(JSONObject().put("block", id).put("samples", JSONArray(m.samples.map { it.toDouble() })).put("leak", m.leakSince).put("closed", m.closedUntil)) } })
    }.toString()

    private const val VERSION = 5

    /** A game from before the levels of the city, the building, the rack and the chip. It cannot be continued. */
    fun isOld(text: String): Boolean = text.isNotBlank() && runCatching { JSONObject(text).optInt("v", 1) < VERSION }.getOrDefault(false)

    /** Null for an empty or broken text and for a game of an older kind. */
    fun decode(text: String): World? = if (text.isBlank() || isOld(text)) null else runCatching {
        val o = JSONObject(text)
        val blocks = o.optJSONArray("blocks").read(::block)
        val ids = blocks.map { it.id }.toSet()
        val known = o.optJSONArray("research").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) } }
        val world = World(
            time = o.getLong("time"), money = o.getDouble("money"), points = o.getDouble("points"), earned = o.getDouble("earned"), city = o.enum<City>("city") ?: City.HOME, stars = o.optInt("stars"),
            cities = o.optInt("cities", 1), ordersDone = o.optInt("ordersDone"), lessons = o.optJSONArray("lessons").ints().toSet(), nextId = o.getInt("nextId"), edits = o.optInt("edits"), seed = o.optLong("seed", 1), lastWall = o.optLong("lastWall"),
            places = o.optJSONArray("places").read { p -> p.enum<PlaceKind>("kind")?.let { Place(p.getInt("id"), it, p.optString("name"), p.getDouble("x").toFloat(), p.getDouble("y").toFloat(), p.optInt("level", 1),
                p.optJSONObject("laid")?.let { m -> m.keys().asSequence().mapNotNull { k -> m.enum<Cable>(k)?.let { k.toInt() to it } }.toMap() }.orEmpty(), p.optBoolean("ring"),
                p.optJSONArray("gear").read { g -> g.enum<GearKind>("kind")?.let { Gear(g.getInt("id"), it, g.optInt("unit")) } }, p.optInt("inputs", 1), p.enum<Hall>("hall"), if (p.has("parent")) p.getInt("parent") else null, p.optInt("cell"),
                p.optJSONArray("runs").read { r -> r.enum<RunKind>("kind")?.let { Run(r.getInt("outlet"), it, r.optJSONArray("cells").ints(), r.optBoolean("ready", true)) } },
                p.optJSONObject("trays")?.let { m -> m.keys().asSequence().associate { it.toInt() to m.getInt(it) } }.orEmpty()) } },
            company = o.optJSONObject("company")?.let(::company) ?: Company(), cuts = o.optJSONArray("cuts").read { Cut(it.getInt("street"), it.optBoolean("pole"), it.optLong("since")) }, ducts = o.optJSONArray("ducts").ints().toSet(),
            blocks = blocks, wires = o.optJSONArray("wires").read(::wire).filter { it.a.block in ids && it.b.block in ids },
            devices = o.optJSONArray("devices").read { d -> Device(d.getInt("id"), d.optString("name"), d.getInt("place"), d.optInt("unit", 1), d.enum<Chassis>("size") ?: Chassis.SMALL, d.optJSONArray("feeds").ints().ifEmpty { listOf(0) }, d.optBoolean("dark")) },
            groups = o.optJSONArray("groups").read { g -> Group(g.getInt("block"), g.getDouble("count"), g.optDouble("mood", 0.7)) },
            research = Research.entries.filter { it.name in known }.toSet(),
            blueprints = o.optJSONArray("blueprints").read { b -> Blueprint(b.optString("name"), b.optJSONArray("blocks").read(::block), b.optJSONArray("wires").read(::wire)) },
            events = o.optJSONArray("events").read { e -> e.enum<EventKind>("kind")?.let { Event(it, e.getLong("from"), e.getLong("until"), e.optInt("target"), e.optDouble("power", 1.0)) } },
            orders = o.optJSONArray("orders").read(::order),
            troubles = o.optJSONArray("troubles").read { t -> t.enum<Reason>("reason")?.let { Trouble(t.getInt("block"), it, t.optLong("since"), t.optInt("edits")) } },
            meters = o.optJSONArray("meters").read { m -> m.getInt("block") to Meter(m.optJSONArray("samples").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getDouble(it).toFloat() } }, m.optLong("leak"), m.optLong("closed")) }.toMap()
        )
        world
    }.getOrNull()

    private fun block(b: Block) = JSONObject().put("id", b.id).put("type", b.type.name).put("place", b.place).put("level", b.level).apply {
        b.device?.let { put("device", it) }
        b.segment?.let { put("segment", it.name) }
        b.peer?.let { put("peer", it.name) }
        if (b.dead.isNotEmpty()) put("dead", JSONArray(b.dead.sorted()))
        if (b.col != 0 || b.row != 0) { put("col", b.col); put("row", b.row) }
        if (b.pace < 1) put("pace", b.pace)
        val s = b.setup
        if (s == Setup()) return@apply
        put("vlans", JSONObject(s.vlans as Map<*, *>)); put("routes", JSONObject(s.routes as Map<*, *>)); put("auto", s.isAuto); put("limit", s.limit); put("shape", s.shape); put("commit", s.commit)
        put("reserve", s.reserve); put("alpha", s.alpha); put("weighted", s.isWeighted); put("off", JSONArray(s.off.sorted()))
        if (s.guard.isNotEmpty()) put("guard", JSONObject(s.guard.mapKeys { it.key.name } as Map<*, *>))
        if (s.sessions.isNotEmpty()) put("sessions", JSONObject().also { m -> s.sessions.forEach { (id, x) -> m.put("$id", JSONObject().put("pref", x.preference).put("announce", x.announce.name).put("filter", x.isFiltered)) } })
        put("rules", s.rules.write { JSONObject().put("match", it.match.name).put("permit", it.isPermit) })
    }

    private fun block(o: JSONObject): Block? {
        val type = o.enum<BlockType>("type") ?: return null
        val setup = if (!o.has("rules")) Setup() else Setup(
            vlans = o.optJSONObject("vlans")?.let { m -> m.keys().asSequence().associateWith { m.getInt(it) } }.orEmpty(),
            rules = o.optJSONArray("rules").read { r -> r.enum<Rule.Match>("match")?.let { Rule(it, r.optBoolean("permit")) } },
            routes = o.optJSONObject("routes")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty(),
            isAuto = o.optBoolean("auto"), limit = o.optInt("limit", 50), shape = o.optInt("shape"), commit = o.optInt("commit"),
            sessions = o.optJSONObject("sessions")?.let { m -> m.keys().asSequence().associate { k -> k.toInt() to m.getJSONObject(k).let { Session(it.optInt("pref", 100), it.enum<Session.Announce>("announce") ?: Session.Announce.OWN, it.optBoolean("filter")) } } }.orEmpty(),
            reserve = o.optInt("reserve", 8), alpha = o.optDouble("alpha", 1.0), isWeighted = o.optBoolean("weighted"), off = o.optJSONArray("off").ints().toSet(),
            guard = o.optJSONObject("guard")?.let { m -> Control.entries.filter { m.has(it.name) }.associateWith { m.getInt(it.name) } }.orEmpty()
        )
        return Block(o.getInt("id"), type, o.optInt("place"), o.optInt("level", 1), setup, if (o.has("device")) o.getInt("device") else null, o.enum<Segment>("segment"), o.enum<Peer>("peer"), o.optJSONArray("dead").ints().toSet(), o.optInt("col"), o.optInt("row"), o.optDouble("pace", 1.0))
    }

    private fun wire(w: Wire) = JSONObject().put("id", w.id).put("a", "${w.a.block}:${w.a.socket}").put("b", "${w.b.block}:${w.b.socket}").put("link", w.link.name).put("level", w.level).put("broken", w.brokenUntil).apply { if (w.ports.isNotEmpty()) put("ports", JSONArray(w.ports))
        w.module?.let { put("module", it.name) }; if (w.path.isNotEmpty()) put("path", JSONArray(w.path)); if (w.isLoose) put("loose", true); if (w.isPole) put("pole", true); if (w.isFlawed) put("flawed", true) }
    private fun end(s: String) = End(s.substringBefore(':').toInt(), s.substringAfter(':'))
    private fun wire(o: JSONObject): Wire? = o.enum<Link>("link")?.let { Wire(o.getInt("id"), end(o.getString("a")), end(o.getString("b")), it, o.optInt("level", 1), o.optLong("broken"), o.optJSONArray("ports").ints(), o.enum<Module>("module"), o.optBoolean("loose"), o.optJSONArray("path").ints(), o.optBoolean("pole"), o.optBoolean("flawed")) }

    private fun worker(p: Worker) = JSONObject().put("id", p.id).put("name", p.name).put("role", p.role.name).put("skill", p.skill).put("pay", p.pay).put("energy", p.energy).put("mood", p.mood).put("away", p.awayUntil).put("paid", p.paidSkill)
    private fun worker(o: JSONObject): Worker? = o.enum<Role>("role")?.let { Worker(o.getInt("id"), o.optInt("name"), it, o.getDouble("skill"), o.optDouble("pay", 0.0), o.optDouble("energy", 100.0), o.optDouble("mood", 0.7), o.optLong("away"), o.optDouble("paid", 0.5)) }

    private fun company(c: Company) = JSONObject().put("staff", c.staff.write(::worker)).put("applicants", c.applicants.write(::worker)).put("last", c.lastDecision).put("past", JSONArray(c.past.map { it.name })).put("tariff", c.tariff).put("tariffUntil", c.tariffUntil)
        .put("jobs", c.jobs.write { j -> JSONObject().put("id", j.id).put("kind", j.kind.name).put("target", j.target).put("place", j.place).put("work", j.work).put("done", j.done).put("pole", j.isPole).apply { j.worker?.let { put("worker", it) } } })
        .put("promises", c.promises.write { JSONObject().put("kind", it.kind.name).put("at", it.at).put("target", it.target).put("sum", it.sum) })
        .apply { c.decision?.let { put("decision", JSONObject().put("kind", it.kind.name).put("target", it.target).put("sum", it.sum)) } }

    private fun company(o: JSONObject) = Company(
        o.optJSONArray("staff").read(::worker).ifEmpty { Company().staff },
        o.optJSONArray("jobs").read { j -> j.enum<JobKind>("kind")?.let { Job(j.getInt("id"), it, j.optInt("target"), j.optInt("place"), j.getDouble("work"), j.optDouble("done", 0.0), if (j.has("worker")) j.getInt("worker") else null, j.optBoolean("pole")) } },
        o.optJSONArray("applicants").read(::worker), o.optJSONObject("decision")?.let { d -> d.enum<DecisionKind>("kind")?.let { Decision(it, d.optInt("target"), d.optDouble("sum", 0.0)) } }, o.optLong("last"),
        o.optJSONArray("past").let { a -> if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> DecisionKind.entries.firstOrNull { it.name == a.optString(i) } } },
        o.optJSONArray("promises").read { p -> p.enum<Promise.Kind>("kind")?.let { Promise(it, p.getLong("at"), p.optInt("target"), p.optDouble("sum", 0.0)) } }, o.optDouble("tariff", 1.0), o.optLong("tariffUntil")
    )

    private fun order(x: Order) = JSONObject().put("id", x.id).put("need", x.need).put("money", x.money).put("points", x.points).put("title", x.title).put("text", x.text).put("client", x.client).put("ai", x.isAi).put("held", x.held).apply {
        x.goal?.let { put("goal", it.name) }
        x.place?.let { put("place", it) }
        x.site?.let { put("site", site(it)) }
        x.hall?.let { put("hall", it.name).put("deadline", x.deadline) }
    }

    private fun order(o: JSONObject): Order? {
        val site = o.optJSONObject("site")?.let(::site)
        val goal = o.enum<Goal>("goal")
        val hall = o.enum<Hall>("hall")
        if (site == null && goal == null && hall == null) return null
        return Order(o.getInt("id"), site, goal, o.optDouble("need", 0.0), o.optDouble("money", 0.0), o.optDouble("points", 0.0), o.optString("title"), o.optString("text"), o.optString("client"),
            o.optBoolean("ai"), if (o.has("place")) o.getInt("place") else null, hall, o.optLong("deadline"), o.optInt("held"))
    }

    private fun site(s: Site) = JSONObject().put("exit", s.exitLevel).put("slots", s.slots).put("blockLevel", s.blockLevel).put("attack", s.attack).put("preset", s.preset).put("building", s.building.name).put("uplinks", JSONArray(s.uplinks.map { it?.name ?: "" }))
        .put("groups", s.groups.write { JSONObject().put("segment", it.segment.name).put("hosts", it.hosts).put("name", it.name) }).put("goals", JSONObject(s.goals.mapKeys { it.key.name } as Map<*, *>))

    private fun site(o: JSONObject) = Site(
        o.optJSONArray("groups").read { g -> g.enum<Segment>("segment")?.let { SiteGroup(it, g.optInt("hosts"), g.optString("name")) } }, o.optInt("exit", 1), o.optInt("slots", 8), o.optInt("blockLevel", 1),
        o.optJSONObject("goals")?.let { m -> m.keys().asSequence().mapNotNull { k -> Goal.entries.firstOrNull { it.name == k }?.let { it to m.getInt(k) } }.toMap() }.orEmpty(), o.optInt("attack"),
        o.optJSONArray("uplinks")?.let { a -> (0 until a.length()).map { i -> Peer.entries.firstOrNull { it.name == a.optString(i) } } } ?: listOf(null), o.optInt("preset"), o.enum<Building>("building") ?: Building.OFFICE
    )
}

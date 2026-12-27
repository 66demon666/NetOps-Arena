package com.warfarellen.netops.arena.engine.career

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a model may do in the game. It can act for every entity, but only with the actions listed by [actions], and
 * every action goes through [problem] and then through [CareerEngine.apply], as the built-in events do.
 */
object Director {
    const val PREFIX = "ai_"
    const val MAX_ACTS = 4

    data class Act(val effect: Effect, val why: String)
    /** The [event] comes at once. [cause] is the entry of the journal it grows from. */
    data class Turn(val acts: List<Act>, val event: CareerEvent, val cause: Int? = null, /** Work somebody offers at the same time. */ val offer: Job.Draft? = null)

    /** One step of the model is smaller than what the rules allow to the player's own decisions. */
    private val step = mapOf(
        Stat.MONEY to 15, Stat.INCOME to 2, Stat.ENERGY to 8, Stat.HOURS to 2, Stat.TECH to 2, Stat.SOFT to 2, Stat.TRUST to 7, Stat.STRESS to 10, Stat.SATURATION to 10,
        Stat.SKILL to 5, Stat.SALARY to 1, Stat.PRICE to 15, Stat.CONDITION to 25, Stat.QUALITY to 20, Stat.LOAD to 25
    )

    private fun addable(s: CareerState): List<String> = buildList {
        add("ups1")
        if (s.chapter >= 2) { add("isp2"); add("client1"); add("switch2") }
        if (s.chapter >= 3) add("svetlana")
    }.filter { !s.has(it) }

    /** The closed list of actions of every entity, for the prompt. Built from the same tables the check uses. */
    fun actions(s: CareerState, bank: EventBank): String = buildString {
        s.jobs.forEach { appendLine("- ${if (it.isTaken) "job taken by the player" else "job on offer"}: ${it.client}, \"${it.title}\", pays ${it.pay}") }
        if (s.jobs.count { !it.isTaken } < CareerEngine.MAX_OFFERS) appendLine("- work for the player: offer:any")
        appendLine("- what the player has practised: ${Field.entries.joinToString { "${it.key} ${s.fields[it] ?: 0}" }}. Actions: practice:direction+1..3 or -1..3")
        appendLine("- reviews of the player's work in the town, the latest first: ${s.reviews.asReversed().take(4).joinToString { "${it.client} ${it.stars}/5" }.ifEmpty { "none" }}. Actions: review:1..5 (a client writes about the work done; rarely)")
        if (s.candidates.size < MAX_CANDIDATES) appendLine("- people looking for a job: candidate:any${s.candidates.joinToString("") { "; waits for an answer: ${it.of.name}, ${it.of.role}" }}")
        s.entities.forEach { e ->
            val own = Stat.entries.filter { e.kind in it.kinds }.map { "${it.key}±${step.getValue(it)}" }.toMutableList()
            if (e.kind == EntityKind.DEVICE || e.kind == EntityKind.LINK || e.kind == EntityKind.OWN) own += if (e.isUp) "down:${e.id}" else "up:${e.id}"
            if (e.kind == EntityKind.STAFF && canLeave(e)) own += "drop:${e.id}"
            if (e.kind == EntityKind.STAFF) own += "assign:${e.id}@${Dept.entries.joinToString("|") { it.key }}|none"
            if (e.kind == EntityKind.CLIENT && canLeave(e)) own += "drop:${e.id}"
            appendLine("- ${e.id} (${e.kind.name.lowercase()}, ${e.name}, ${e.role}): ${e.stats.entries.joinToString { "${it.key.key} ${it.value}" }}${if (e.isUp) "" else ", DOWN"}${s.roles[e.id]?.let { ", works in ${it.key}" + if (s.heads[it] == e.id) " as its head" else "" }.orEmpty()}. Actions: ${own.joinToString()}")
        }
        if (s.of(EntityKind.OWN).isEmpty()) appendLine("- the player has no network of their own yet")
        else Firm(s).let { f ->
            appendLine("- the player's own network, apart from the client's: nodes ${f.nodes.joinToString { it.node.id + if (it.node.hasVlan) "@${s.base.vlan(it.node.id)}" else "" }}; cables ${s.base.cables.joinToString { "${it.first}-${it.second}" }}; work as they should: ${f.nodes.filter { s.has(it.node.id) && f.works(it.node.id) }.joinToString { it.node.id }.ifEmpty { "none" }}. Actions: unwire:my_a-my_b, wire:my_a-my_b, vlan:my_node@20")
        }
        if (!s.hasContract) { append("- the player has no permanent client yet"); return@buildString }
        addable(s).mapNotNull { bank.entity(it) }.forEach { appendLine("- not in the company yet: add:${it.id} (${it.name}, ${it.role})") }
        val v = NetView.of(s, s.net)
        appendLine("- network map: nodes ${v.nodes.joinToString { n -> n.id + if (n.hasVlan) "@${s.net.vlan(n.id)}" else "" }}; cables ${s.net.cables.joinToString { "${it.first}-${it.second}" }}; closed VLAN pairs ${s.net.closed.joinToString { "${it.first}-${it.second}" }.ifEmpty { "none" }}; STP on ${s.net.stp.joinToString().ifEmpty { "none" }}. Actions: wire:a-b, unwire:a-b, vlan:node@20, open:1-30, close:1-30, stp:switch, nostp:switch, outbreak:node (a virus at a place or a server; it spreads by itself wherever the map lets it; rarely)")
        appendLine("- capacity of the map. Second cable or faster tariff: ${s.net.wide.joinToString().ifEmpty { "none" }}; places with limited internet: ${s.net.limited.joinToString().ifEmpty { "none" }}; both providers at once: ${s.net.isSplit}. Busiest: ${Lab(s).flows.entries.sortedByDescending { it.value.percent }.take(4).joinToString { "${it.key} ${it.value.percent}%" }}. Actions: wide:a-b or wide:isp1, narrow:..., limit:place, nolimit:place, split:on, split:off")
        appendLine("- hidden breakdowns now: ${s.faults.joinToString { "${it.kind.name.lowercase()}@${it.at} (${it.who} complains)" }.ifEmpty { "none" }}. Actions: mend:point, and fault:kind@point, where the player has to find the cause with instruments and a complaint comes by itself, so do not name the cause anywhere: ${Lab(s).candidates().groupBy({ it.first }, { it.second }).entries.joinToString("; ") { (k, at) -> "${k.name.lowercase()}@{${at.joinToString("|")}}" }}")
        if (s.infected.isNotEmpty()) appendLine("- infected now: ${s.infected.joinToString()}. Actions: clean")
        if (s.orders.isNotEmpty()) appendLine("- equipment on its way for: ${s.orders.joinToString { it.target }}. Actions: delay:orders, rush:orders")
        append("- debts (postponed problems) now: ${s.debts.joinToString { it.id }.ifEmpty { "none" }}. Actions: debt:id, pay:id with an id from: ${bank.debts.entries.joinToString("; ") { "${it.key} = ${it.value}" }}")
    }

    private fun canLeave(e: Entity) = e[Stat.TRUST] < 35 || e[Stat.STRESS] > 80

    /** Why the model may not do this; null when it may. [scale] widens the step for outcomes of decisions. */
    fun problem(s: CareerState, effect: Effect, scale: Int = 1, isOutcome: Boolean = false): String? {
        fun missing(id: String) = if (s.has(id)) null else "there is no entity $id"
        return when (effect) {
            is Effect.Change -> missing(effect.target) ?: run {
                val e = s[effect.target]!!
                val max = step.getValue(effect.stat) * scale
                when {
                    e.kind !in effect.stat.kinds -> "${e.id} has no ${effect.stat.key}"
                    kotlin.math.abs(effect.delta) > max -> "${effect.text()}: at most $max at once"
                    // The world may press, but only the player's own decisions end the game.
                    !isOutcome && effect.delta < 0 && isLethal(s, e, effect) -> "${effect.text()} would end the game"
                    else -> null
                }
            }
            is Effect.Power -> missing(effect.target) ?: run {
                val kind = s[effect.target]!!.kind
                when {
                    kind != EntityKind.DEVICE && kind != EntityKind.LINK && kind != EntityKind.OWN -> "${effect.target} cannot be switched"
                    !effect.isUp && s.entities.any { !it.isUp } -> "one thing is down already"
                    !effect.isUp && isOutcome -> "${effect.text()}: an outcome cannot switch things off"
                    else -> null
                }
            }
            is Effect.Add -> if (effect.entity in addable(s)) null else "${effect.entity} cannot join now"
            is Effect.Remove -> missing(effect.target) ?: s[effect.target]!!.let { e ->
                if ((e.kind == EntityKind.STAFF || e.kind == EntityKind.CLIENT) && canLeave(e)) null else "${e.id} has no reason to leave"
            }
            is Effect.Reveal -> missing(effect.target) ?: if (isOutcome) null else "a secret is learned only through a decision"
            is Effect.AddDebt -> if (effect.id in EventBank.builtIn.debts) null else "unknown debt ${effect.id}"
            is Effect.PayDebt -> if (s.debts.any { it.id == effect.id }) null else "there is no debt ${effect.id}"
            is Effect.Candidate -> if (s.candidates.size >= MAX_CANDIDATES) "enough people wait for an answer" else if (effect.who == "any" || Firm.people.any { it.id == effect.who && !s.has(it.id) }) null else "no such person"
            is Effect.Assign -> missing(effect.who) ?: if (effect.isHead) "only the player appoints heads" else if (s[effect.who]!!.kind != EntityKind.STAFF) "${effect.who} is not on the staff" else null
            is Effect.Buy, is Effect.Hire -> "only the player spends money on that"
            is Effect.Rewire -> if (Firm.isOwn(effect.change)) {
                val world = Firm.world(s, s.base)
                val next = s.base.with(effect.change, world).within(world)
                if (next == s.base) "${effect.change.text()} changes nothing or is not possible" else if (Firm.overfull(s, next).isNotEmpty()) "${effect.change.text()}: no free sockets" else null
            } else when (val c = effect.change) {
                is NetChange.Wire -> listOf(c.a, c.b).firstOrNull { id -> id != "gw" && Net.nodes(s).none { it.id == id } }?.let { "no node $it on the map" }
                is NetChange.Vlan -> if (Net.nodes(s).any { it.id == c.node && it.hasVlan } && c.vlan in Net.VLANS) null else "${c.text()}: wrong node or VLAN"
                is NetChange.Stp -> if (Net.nodes(s).any { it.id == c.node && it.kind == NodeKind.SWITCH } && Net.isManaged(s, c.node)) null else "${c.node} has no STP"
                is NetChange.Pass -> if (s.hasContract) null else "there is no router"
                is NetChange.Wide, is NetChange.Limit, is NetChange.Split -> if (s.net.with(c, s).within(s) == s.net) "${c.text()} changes nothing or is not possible" else null
            }
            Effect.BreakLoops, Effect.Clean -> null
            is Effect.Outbreak -> if (isOutcome) "a virus starts only in acts" else if (Net.nodes(s).any { it.id == effect.node && it.hasVlan }) null else "no place or server ${effect.node}"
            is Effect.Orders -> if (s.orders.isEmpty()) "nothing is ordered" else null
            is Effect.Break -> if (isOutcome || effect.kind == null) "a breakdown starts only in acts and needs a kind" else if (s.faults.size >= CareerEngine.MAX_FAULTS || (effect.kind to effect.at) !in Lab(s).candidates()) "${effect.text()}: nothing can break there" else null
            is Effect.Mend -> if (s.faults.any { it.at == effect.at }) null else "nothing is broken at ${effect.at.ifEmpty { "an unnamed point" }}"
            is Effect.Offer -> if (s.jobs.count { !it.isTaken } >= CareerEngine.MAX_OFFERS) "the board is full" else if (effect.plan == "any" || JobPlan.of(effect.plan)?.let { it.level <= CareerEngine.jobLevel(s) } == true) null else "no such job"
            is Effect.Practise -> if (kotlin.math.abs(effect.delta) in 1..3) null else "${effect.text()}: at most 3 at once"
            is Effect.Rate -> if (s.jobsDone == 0) "nobody has seen the player's work yet" else null
            is Effect.SetTo, is Effect.AddFact, is Effect.Schedule, Effect.Promote, Effect.Contract -> "${effect.text()} is not available"
        }
    }

    private fun isLethal(s: CareerState, e: Entity, c: Effect.Change): Boolean {
        val left = e[c.stat] + c.delta
        return when {
            c.stat == Stat.MONEY -> left < -CareerEngine.maxLoss(s) / 2
            (e.kind == EntityKind.BOSS || e.kind == EntityKind.USERS) && c.stat == Stat.TRUST -> left < 10
            c.stat == Stat.ENERGY -> left < 10
            e.kind == EntityKind.CITY && c.stat == Stat.TRUST && !s.hasContract -> left < 5
            else -> false
        }
    }

    /** Reads a model's answer. Wrong acts are left out and named in [problems]. Null when there is no usable event. */
    fun read(raw: JSONObject, s: CareerState, problems: MutableList<String>): Turn? {
        val acts = raw.optJSONArray("acts").objects().take(MAX_ACTS).mapNotNull { o ->
            val text = o.optString("do")
            val effect = Effect.parse(text) ?: run { problems += "act \"$text\" is not in the list"; return@mapNotNull null }
            problem(s, effect)?.let { problems += it; return@mapNotNull null }
            Act(effect, o.optString("why").trim().take(200))
        }.distinctBy { it.effect }
        val o = raw.optJSONObject("event") ?: run { problems += "needs an event"; return null }
        val written = runCatching { paidOnce(EventJson.decode(o)) }.getOrElse { problems += "event \"${o.optString("title")}\": ${it.message}"; return null }
        // A neighbour or a passer-by has no entity of their own: such people are the town.
        val event = if (written.from == "self" || written.from == "monitor" || s.has(written.from) || !s.has("city")) written else written.copy(from = "city")
        val wrong = problemsOf(s, event) + listOfNotNull("this has already happened, write another story".takeIf { s.incidents.takeLast(CareerEngine.REMEMBERED).any { it.title.plain() == event.title.plain() } })
        if (wrong.isNotEmpty()) { problems += wrong.map { "event \"${event.title}\": $it" }; return null }
        return Turn(acts, event, o.optInt("because", 0).takeIf { it > 0 && s.entry(it) != null }, Job.read(raw.optJSONObject("offer"), s, problems))
    }

    private fun String.plain() = lowercase().filter { it.isLetterOrDigit() }

    /** A model tends to name the price twice: as the cost of the choice and again among its effects. */
    private fun paidOnce(e: CareerEvent): CareerEvent = e.copy(choices = e.choices.map { c ->
        fun Outcome.free() = copy(effects = effects.filterNot { it is Effect.Change && it.delta < 0 && (it.stat == Stat.MONEY && c.money > 0 || it.stat == Stat.HOURS && c.hours > 0) })
        c.copy(success = c.success.free(), failure = c.failure?.free())
    })

    fun problemsOf(s: CareerState, e: CareerEvent): List<String> = buildList {
        if (e.title.length !in 3..70) add("title needs 3-70 characters")
        if (e.text.length !in 20..500) add("text needs 20-500 characters")
        if (e.from != "monitor" && e.from != "self" && !s.has(e.from)) add("from: there is no entity ${e.from}")
        if (e.choices.size !in 2..4) add("needs 2-4 choices")
        if (e.choices.none { it.needs == null && it.money <= 0 }) add("needs a choice without money and skill")
        val outcomes = e.choices.flatMap { listOfNotNull(it.success, it.failure) } + e.ignored
        if (outcomes.any { it.text.length !in 5..400 }) add("every result needs 5-400 characters")
        outcomes.flatMap { it.effects }.distinct().mapNotNull { problem(s, it, scale = 2, isOutcome = true) }.forEach { add(it) }
        if (e.choices.any { it.success.effects.isEmpty() && it.failure == null && it.hours == 0 && it.money == 0 }) add("every choice needs a consequence")
        // Silence must never be the best answer.
        fun trust(o: Outcome) = o.effects.sumOf { if (it is Effect.Change && it.stat == Stat.TRUST) it.delta else 0 }
        if (trust(e.ignored) >= 0) add("ignoring must cost trust")
    }

    private fun JSONArray?.objects(): List<JSONObject> = (0 until (this?.length() ?: 0)).mapNotNull { this!!.optJSONObject(it) }
}

/** An event as JSON: how it is saved and how a model writes it. */
object EventJson {
    fun encode(e: CareerEvent): JSONObject = JSONObject().apply {
        put("id", e.id); put("title", e.title); put("text", e.text); put("from", e.from); put("urgent", e.isUrgent); put("hours", e.hours); putOpt("with", e.with?.name)
        put("choices", JSONArray(e.choices.map { c ->
            JSONObject().apply {
                put("text", c.text); put("hours", c.hours); put("money", c.money)
                c.needs?.let { put("need", "${it.first.key} ${it.second}") }
                c.chance?.let { put("chance", it.stat?.key ?: it.percent) }
                put("effects", effects(c.success)); put("result", c.success.text)
                c.failure?.let { put("fail_effects", effects(it)); put("fail_result", it.text) }
            }
        }))
        put("ignored", JSONObject().put("effects", effects(e.ignored)).put("result", e.ignored.text))
    }

    private fun effects(o: Outcome) = JSONArray(o.effects.map { it.text() })

    fun decode(o: JSONObject): CareerEvent {
        fun outcome(from: JSONObject, effects: String, text: String): Outcome {
            val list = from.optJSONArray(effects)
            return Outcome((0 until (list?.length() ?: 0)).map { i -> list!!.optString(i).let { requireNotNull(Effect.parse(it)) { "effect \"$it\" is not in the list" } } }, from.optString(text).trim())
        }
        val urgent = o.optBoolean("urgent")
        val choices = requireNotNull(o.optJSONArray("choices")) { "no choices" }
        return CareerEvent(
            id = o.optString("id", "ai"), chapters = 1..CareerState.LAST_CHAPTER, from = o.optString("from").trim(), title = o.optString("title").trim(), text = o.optString("text").trim(),
            isUrgent = urgent, hours = o.optDouble("hours", if (urgent) 0.75 else 6.0).let { if (it.isNaN()) 6.0 else it }.coerceIn(0.75, 12.0), isOnce = false, isChained = true,
            with = EntityKind.entries.firstOrNull { it.name == o.optString("with") }, needs = emptyList(),
            choices = (0 until choices.length()).map { i ->
                val c = requireNotNull(choices.optJSONObject(i)) { "choice ${i + 1} is not an object" }
                val failure = if (c.optString("fail_result").isNotBlank()) outcome(c, "fail_effects", "fail_result") else null
                val chance = c.opt("chance")?.toString()?.let { raw -> raw.toDoubleOrNull()?.let { Chance(it.toInt().coerceIn(5, 95)) } ?: Stat.of(raw)?.let { Chance(stat = it) } }
                val need = c.optString("need").trim().split(' ').takeIf { it.size == 2 }?.let { (stat, min) -> Stat.of(stat)?.takeIf { it == Stat.TECH || it == Stat.SOFT }?.let { st -> min.toIntOrNull()?.let { st to it.coerceIn(1, 60) } } }
                Choice(
                    c.optString("text").trim().also { require(it.length in 2..160) { "choice ${i + 1} needs a text up to 160 characters" } }, c.optInt("hours").coerceIn(0, 8), c.optInt("money").coerceIn(0, 100),
                    need, chance.takeIf { failure != null }, outcome(c, "effects", "result"), failure.takeIf { chance != null }
                )
            },
            ignored = outcome(requireNotNull(o.optJSONObject("ignored")) { "no ignored" }, "effects", "result")
        )
    }
}

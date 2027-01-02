package com.warfarellen.netops.arena.game.events

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** What a model may do. It writes a story from the same verbs, and every number goes through [problem]. */
object Director {
    /** Money and pressure are smaller than the rules allow to the decisions of the player. */
    fun problem(f: Effect, isOutcome: Boolean): String? = when {
        f.verb in setOf(Verb.LATER, Verb.FACT, Verb.DROP, Verb.DEBT, Verb.PAY, Verb.SHOWDOWN, Verb.LEAVE) -> "${f.text()} is not available"
        f.verb.limit > 0 && f.verb != Verb.REVIEW && kotlin.math.abs(f.value) > f.verb.limit -> "${f.text()}: at most ${f.verb.limit}"
        f.verb.isWorld && f.verb !in setOf(Verb.LIGHT, Verb.CALM, Verb.CLEAN) && isOutcome -> "${f.text()} can only be in \"happens\""
        !f.verb.isWorld && !isOutcome && f.verb != Verb.RIVAL -> "${f.text()} can only be an effect of a choice"
        (f.verb == Verb.BLACKOUT || f.verb == Verb.NEIGHBOUR || f.verb == Verb.ATTACK) && f.value < 1 -> "${f.text()}: needs hours, @1 to @${f.verb.limit}"
        else -> null
    }

    /** The closed list for the prompt, built from the same table as the check. */
    fun actions(s: Scene): String = buildString {
        appendLine("\"happens\" (at most one, optional, it really changes the network): ${listOfNotNull("tear (a street cable)".takeIf { s.has("street") }, "spoil (a cable loses packets; do not name the cause, the player has to find it)".takeIf { s.has("cable") }, "break (a device dies)".takeIf { s.has("gear") }, "blackout@1..4 (hours without power in a building)".takeIf { s.has("gear") }, "neighbour@1..6 (hours without the operator)".takeIf { s.has("neighbour") }, "attack:flood@1..6, attack:scan@1..6".takeIf { s.has("routed") }, "rival-1..8 or rival+1..8 (tenths of the tariff of the other provider)").joinToString("; ")}")
        append("effects of a choice: money±1..150, fame±1..5, energy±1..10, know.switching|routes|cables|protection|service+1..3, subs±1..5, offer, candidate, review:1..5, light, calm, clean")
        if (s.people.isNotEmpty()) append("; only when \"worker\" is given: mood±1..12, skill+1..3, salary+1..20")
    }

    /** Null when the answer cannot be used; what is wrong goes to [problems], so that the model can try again. */
    fun read(raw: String, s: Scene, e: Events, id: String, problems: MutableList<String>): Pair<Story, Int?>? {
        val o = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrElse { problems += "this is not JSON"; return null }
        val worker = o.text("worker").toIntOrNull()?.takeIf { w -> s.people.any { it.id == w } }
        fun effects(x: JsonElement?, isOutcome: Boolean): List<Effect> = (x as? JsonArray).orEmpty().mapNotNull { v ->
            val t = (v as? JsonPrimitive)?.contentOrNull.orEmpty()
            val f = Effect.parse(t) ?: run { problems += "\"$t\" is not in the list"; return@mapNotNull null }
            problem(f, isOutcome)?.let { problems += it; return@mapNotNull null }
            if (f.verb in setOf(Verb.MOOD, Verb.SKILL, Verb.SALARY) && worker == null) { problems += "${f.text()} needs \"worker\""; return@mapNotNull null }
            f
        }
        val happens = effects(o["happens"], false).take(1).filter { f -> when (f.verb) { Verb.TEAR -> s.has("street"); Verb.SPOIL -> s.has("cable"); Verb.BREAK, Verb.BLACKOUT -> s.has("gear"); Verb.NEIGHBOUR -> s.has("neighbour"); Verb.ATTACK -> s.has("routed"); else -> true } }
        val choices = (o["choices"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { c ->
            val fail = c.text("fail_result")
            val chance = c.text("chance").toIntOrNull()?.coerceIn(10, 90)
            val price = (c.text("money").toDoubleOrNull()?.toInt() ?: 0).coerceIn(0, 150)
            // A model likes to name the price twice, as "money" and as an effect; the player pays once.
            fun paidOnce(l: List<Effect>) = if (price == 0) l else l.filterNot { it.verb == Verb.MONEY && it.value < 0 }
            Choice(c.text("text"), (c.text("hours").toDoubleOrNull()?.toInt() ?: 0).coerceIn(0, 4), price, chance = chance?.takeIf { fail.isNotEmpty() }?.let { Chance(it) },
                success = Outcome(paidOnce(effects(c["effects"], true)), c.text("result")), failure = if (chance != null && fail.isNotEmpty()) Outcome(paidOnce(effects(c["fail_effects"], true)), fail) else null)
        }
        val quiet = (o["ignored"] as? JsonObject)?.let { Outcome(effects(it["effects"], true), it.text("result")) } ?: Outcome()
        val fixed = (o["fixed"] as? JsonObject)?.let { Outcome(effects(it["effects"], true), it.text("result")) }
        val before = problems.size
        fun need(ok: Boolean, what: String) { if (!ok) problems += what }
        need(o.text("title").length in 3..70, "title needs 3-70 characters"); need(o.text("text").length in 20..500, "text needs 20-500 characters"); need(choices.size in 2..4, "needs 2-4 choices")
        need(choices.any { it.money == 0 }, "needs a choice without money"); need(choices.all { it.text.length in 2..160 && it.success.text.length in 5..400 }, "every choice needs a text and a result")
        need(quiet.text.length in 5..400 && quiet.effects.any { it.verb == Verb.FAME && it.value < 0 || it.verb == Verb.MONEY && it.value < 0 }, "silence must cost fame or money")
        need(e.log.takeLast(25).none { it.title.equals(o.text("title"), true) }, "this has already happened, write another story")
        if (problems.size > before) return null
        val isReal = happens.any { it.verb in setOf(Verb.TEAR, Verb.SPOIL, Verb.BREAK) }
        return Story(id, if (worker != null) "worker" else o.text("from").takeIf { it in setOf("city", "self", "monitor") } ?: "city", o.text("title"), o.text("text"), choices, quiet, isUrgent = happens.isNotEmpty(), hours = 6.0, isOnce = false, isChained = true, isPersonal = worker != null, onArrival = happens,
            fixed = if (isReal) fixed ?: Outcome(listOf(Effect(Verb.FAME, value = 2)), choices.first().success.text) else null) to worker
    }

    private fun JsonObject.text(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}

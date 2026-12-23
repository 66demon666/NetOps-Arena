package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Director
import com.warfarellen.netops.arena.engine.career.Effect
import com.warfarellen.netops.arena.engine.career.Entity
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.EventBank
import com.warfarellen.netops.arena.engine.career.JobPlan
import com.warfarellen.netops.arena.engine.career.Lab
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.InterviewGuard
import com.warfarellen.netops.arena.model.TalkLine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** A mark with the player's words it rests on. */
data class TalkFinding(val mark: Talk.Mark, val quote: String)

data class TalkReview(val findings: List<TalkFinding>, val promise: Pair<Talk.PromiseKind, String>?)

/** AI side of the career game: acts for the world within [Director]'s list, plays the people, marks a finished talk. */
class CareerAi(private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>) {
    constructor(client: LiveNetworkSimulatorClient) : this({ config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    data class Reply(val text: String, val hasToldSecret: Boolean)

    /** An incident for this very moment. [refused] counts the actions that broke the rules. */
    data class Written(val turn: Director.Turn, val refused: Int)

    suspend fun turn(config: AiConfig, state: CareerState): Result<Written> = AiStages.retrying(attempts = 2) { previous ->
        complete(config, AiPrompt.CAREER_DIRECTOR_SYSTEM.text(), turnPrompt(state, config.depthFor(AiActivity.CAREER)) + AiErrors.retryNote(previous), 0.9).parsing { raw ->
            val problems = mutableListOf<String>()
            val turn = Director.read(JSONObject(raw), state, problems)
            if (turn == null) throw InvalidGeneratedContentException("turn", problems)
            Written(turn, problems.size)
        }
    }

    suspend fun reply(config: AiConfig, state: CareerState, who: Entity, about: String, lines: List<TalkLine>): Result<Reply> = AiStages.retrying(attempts = 2) {
        complete(config, AiPrompt.CAREER_PERSON_SYSTEM.text(), replyPrompt(state, who, about, lines), 0.8).parsing { raw ->
            val json = JSONObject(raw)
            Reply(json.optString("say").trim().ifEmpty { throw AiErrors.empty() }, json.optBoolean("told_reason"))
        }
    }

    suspend fun review(config: AiConfig, who: Entity, lines: List<TalkLine>): Result<TalkReview> = AiStages.retrying(attempts = 2) { previous ->
        complete(config, AiPrompt.CAREER_OBSERVER_SYSTEM.text(), reviewPrompt(who, lines) + AiErrors.retryNote(previous), 0.2).parsing { parseReview(it, lines) }
    }

    /** True with a comment when the mark stands after the player's objection. */
    suspend fun dispute(config: AiConfig, who: Entity, lines: List<TalkLine>, finding: TalkFinding, objection: String): Result<Pair<Boolean, String>> = AiStages.retrying(attempts = 2) {
        complete(config, AiPrompt.CAREER_OBSERVER_SYSTEM.text(), disputePrompt(who, lines, finding, objection), 0.2).parsing { raw ->
            val json = JSONObject(raw)
            if (!json.has("stands")) throw InvalidGeneratedContentException("dispute", listOf("needs \"stands\""))
            json.getBoolean("stands") to json.optString("comment").trim()
        }
    }

    companion object {

        private val chapters = listOf("a self-taught fixer who works alone, without an office or a permanent client, and lives on small jobs for shops, cafes and neighbours", "the owner of a tiny firm that looks after the network of a first permanent client, an office of 15 people", "the network engineer of a growing company with a branch", "a senior engineer with a first junior", "the head of the network department")

        private fun history(s: CareerState, count: Int): String = s.log.filter { it.kind != LogEntry.Kind.DAY }.takeLast(count).joinToString("\n") { l ->
            "- #${l.id}, day ${l.day}: ${l.title}. " + when (l.kind) {
                LogEntry.Kind.IGNORED -> "The player did not answer. "
                LogEntry.Kind.DECISION -> "The player chose: ${l.choice}. "
                else -> ""
            } + l.result
        }.ifEmpty { "- nothing yet" }

        private fun clock(s: CareerState): String = Math.floorMod(s.time, CareerState.DAY).let { "%02d:%02d".format(it / CareerState.HOUR, it % CareerState.HOUR / 60_000) }

        /**
         * What the next incident grows from. Left to itself a model keeps returning to the same slow server and crowded Wi-Fi,
         * so the subject is rolled here: the worse a thing is, the likelier it is to be the subject.
         */
        fun subject(s: CareerState, random: Random): String {
            val spots = mutableListOf<Pair<Int, String>>()
            val isNight = CareerEngine().isNight(s.time)
            s.entities.filter { !isNight || it.kind == EntityKind.DEVICE || it.kind == EntityKind.LINK || it.kind == EntityKind.OWN }.forEach { e ->
                fun bad(stat: Stat, isBadHigh: Boolean = false) = if (e.kind !in stat.kinds) 0 else (if (isBadHigh) e[stat] else 100 - e[stat]) / 10
                val name = "${e.id} (${e.name}, ${e.role})"
                when (e.kind) {
                    EntityKind.OWN -> spots += 2 + bad(Stat.CONDITION) to "$name: this thing in the player's own network, its age, its use or a client who depends on it"
                    EntityKind.DEVICE, EntityKind.LINK -> spots += 1 + maxOf(bad(Stat.CONDITION), bad(Stat.QUALITY), bad(Stat.LOAD, true)) to "$name: its numbers and age"
                    EntityKind.STAFF -> spots += 4 + maxOf(bad(Stat.TRUST), bad(Stat.STRESS, true)) to "$name: work, tiredness, relations or plans of this person"
                    EntityKind.CLIENT -> spots += 4 + bad(Stat.TRUST) to "$name: what this client wants or is unhappy with"
                    EntityKind.BOSS -> spots += 4 + bad(Stat.TRUST) to "$name: money, plans or expectations of this person"
                    EntityKind.USERS -> spots += 4 + bad(Stat.TRUST) to "$name: a request, a habit or a mistake of one employee, not a slow network"
                    EntityKind.SUPPLIER -> spots += 4 + bad(Stat.TRUST) to "$name: an offer, a delay, a bill or a replacement"
                    EntityKind.CITY -> spots += (if (s.hasContract) 4 else 14) to "$name: a client, a neighbour, a rival, a review, a late payment or a favour somebody asks for"
                    EntityKind.PLAYER -> if (!s.hasContract) spots += 6 to "$name: health, tools, learning, papers or money of a person who works alone"
                    else -> Unit
                }
            }
            s.debts.forEach { spots += 10 to "the postponed problem \"${EventBank.builtIn.debts[it.id]}\"" }
            if (!isNight) s.promises.forEach { spots += 8 to "the promise to ${it.who}: ${it.text}" }
            if (isNight) spots += 5 to "security: something strange in the logs or the traffic"
            else if (s.hasContract) {
                spots += 5 to "security: passwords, access, letters, strangers, updates"
                spots += 4 to "order in the work itself: documentation, backups, labels, access of former employees"
            }
            var left = random.nextInt(spots.sumOf { it.first })
            return spots.first { left -= it.first; left < 0 }.second
        }

        /** One time in four something breaks unseen. The point is rolled too, for the same reason. */
        private fun breakdown(s: CareerState, random: Random): Effect.Break? =
            if (s.faults.size >= CareerEngine.MAX_FAULTS || random.nextInt(4) != 0) null
            else Lab(s).candidates().groupBy({ it.first }, { it.second }).entries.toList().randomOrNull(random)?.let { (kind, at) -> Effect.Break(kind, at.random(random)) }

        /** Depth is how much of the past the world remembers. */
        fun turnPrompt(s: CareerState, depth: AiDepth = AiDepth.STANDARD, random: Random = Random.Default): String {
            val hidden = breakdown(s, random)
            val isNight = CareerEngine().isNight(s.time)
            val waiting = s.open.mapNotNull { o -> (EventBank.builtIn[o.eventId] ?: s.custom.firstOrNull { it.id == o.eventId })?.title } + s.custom.map { it.title }
            val subject = subject(s, random)
            return AiPrompt.CAREER_TURN.text(
                "player" to chapters[s.chapter], "clock" to clock(s), "day" to s.day, "entities" to Director.actions(s, EventBank.builtIn),
                "secrets" to s.entities.filter { it.secret.isNotBlank() }.joinToString("\n") { "- hidden reason of ${it.id} (${if (it.isSecretKnown) "the player knows it" else "the player does not know it; hint at it by behaviour, never state it"}): ${it.secret}" },
                "history" to history(s, when (depth) { AiDepth.FAST -> 6; AiDepth.STANDARD -> 12; AiDepth.DEEP -> 30 }),
                "promises" to s.promises.joinToString("; ") { "to ${it.who}: ${it.text}" }, "waiting" to waiting.distinct().joinToString("; "),
                "debts" to s.debts.sortedBy { it.since }.joinToString("; ") { d -> "${EventBank.builtIn.debts[d.id]} (since day ${(d.since / CareerState.DAY).toInt() + 1}, #${d.cause})" },
                "breakdown" to hidden?.text(), "subject" to subject, "night" to isNight, "alone" to !s.hasContract, "money" to s.money, "offers" to if (isNight) "" else offers(s, random)
            )
        }

        /** Every third time somebody new comes with work. What is wanted is fixed by the template, the story is the model's. */
        private fun offers(s: CareerState, random: Random): String =
            if (s.jobs.count { !it.isTaken } >= CareerEngine.MAX_OFFERS || random.nextInt(3) != 0) ""
            else JobPlan.all.filter { p -> p.level <= CareerEngine.jobLevel(s) && s.jobs.none { it.plan == p.id } }.shuffled(random).take(4).joinToString("; ") { p ->
                "${p.id} (usual pay ${p.pay}): ${p.title}. ${p.text}" + if (p.goals.isEmpty()) "" else " Wanted: ${p.goals.joinToString { it.text }}. Places on the map: ${p.site!!.nodes.joinToString { it.name }}"
            }

        private fun transcript(who: Entity, lines: List<TalkLine>) = lines.joinToString("\n") { (if (it.isPlayer) "PLAYER: " else "${who.name}: ") + it.text.take(1500) }

        /** What a person wants and what they never agree to; the numbers stay with the game in any case. */
        private fun character(who: Entity): String = when (who.kind) {
            EntityKind.BOSS -> "Wants the business to run without surprises and to understand what the money is for. Thinks in money, dates and risks, not in protocols. Never gives money or people in a talk: asks for a written proposal."
            EntityKind.CLIENT -> "Wants their tills to work around the clock and to know in advance about works. Compares with other providers. Does not agree to pay more in a talk."
            EntityKind.SUPPLIER -> "Wants to sell more today, hints at discounts and personal favours. Does not lower prices in a talk without a reason."
            else -> "Wants respect, clear tasks and a normal life outside work. Does not agree to unpaid overtime."
        }

        fun replyPrompt(s: CareerState, who: Entity, about: String, lines: List<TalkLine>): String = AiPrompt.CAREER_REPLY.text(
            "name" to who.name, "role" to who.role, "player" to chapters[s.chapter], "character" to character(who), "trust" to who[Stat.TRUST],
            "staff" to if (who.kind == EntityKind.STAFF) ", your tiredness is ${who[Stat.STRESS]} of 100, your skill ${who[Stat.SKILL]} of 100" else "",
            "secret_known" to who.secret.takeIf { who.isSecretKnown }, "secret" to who.secret.takeIf { !who.isSecretKnown }, "about" to about, "history" to history(s, 5),
            "promises" to s.promises.filter { it.who == who.id }.joinToString("; ") { it.text }, "talk" to transcript(who, lines).ifEmpty { "(the player has just come up to you)" }
        )

        fun reviewPrompt(who: Entity, lines: List<TalkLine>): String = AiPrompt.CAREER_TALK_REVIEW.text(
            "name" to who.name, "role" to who.role, "talk" to transcript(who, lines), "marks" to Talk.Mark.entries.joinToString("\n") { "- ${it.name}: ${it.meaning}" },
            "promise_kinds" to Talk.PromiseKind.entries.joinToString { "${it.name} (${it.meaning})" }
        )

        fun parseReview(raw: String, lines: List<TalkLine>): TalkReview {
            val json = JSONObject(raw)
            val said = lines.filter { it.isPlayer }.map { it.text }
            val marks: JSONArray = json.optJSONArray("marks") ?: throw InvalidGeneratedContentException("review", listOf("needs \"marks\""))
            val promise = json.optJSONObject("promise")?.let { p ->
                Talk.PromiseKind.entries.firstOrNull { it.name == p.optString("kind").trim().uppercase() }?.let { kind -> p.optString("text").trim().trim('.', '«', '»', '"').take(120).takeIf { it.isNotEmpty() }?.let { kind to it } }
            }
            val found = (0 until marks.length()).mapNotNull { marks.optJSONObject(it) }.mapNotNull { m ->
                val mark = Talk.Mark.entries.firstOrNull { it.name == m.optString("mark").trim().uppercase() } ?: return@mapNotNull null
                val quote = InterviewGuard.quote(m.optString("quote"), said).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TalkFinding(mark, quote)
            }.distinctBy { it.mark }.filter { it.mark != Talk.Mark.PROMISED || promise != null }
            return TalkReview(found, promise.takeIf { found.any { it.mark == Talk.Mark.PROMISED } })
        }

        fun disputePrompt(who: Entity, lines: List<TalkLine>, finding: TalkFinding, objection: String): String = AiPrompt.CAREER_DISPUTE.text(
            "name" to who.name, "talk" to transcript(who, lines), "mark" to "${finding.mark.name} (${finding.mark.meaning})", "quote" to finding.quote, "objection" to objection.take(600)
        )
    }
}

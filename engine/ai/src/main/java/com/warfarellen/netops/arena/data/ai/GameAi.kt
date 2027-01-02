package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.Window
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.events.Director
import com.warfarellen.netops.arena.game.events.Life
import com.warfarellen.netops.arena.game.events.Story
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.Talk
import kotlin.random.Random

/** AI side of the game "My company": tells events within [Director]'s list. Talks are held by [DialogAi], here is only what the people know. */
class GameAi(private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>) {
    constructor(client: LiveNetworkSimulatorClient) : this({ config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    /** An event for this very moment and the employee it is about. */
    suspend fun story(config: AiConfig, g: Game, bank: Bank, id: String): Result<Pair<Story, Int?>> = AiStages.retrying(attempts = 2) { previous ->
        complete(config, AiPrompt.CAREER_DIRECTOR_SYSTEM.text(), prompt(g, bank, config.depthFor(AiActivity.CAREER)) + AiErrors.retryNote(previous), 0.9).parsing { raw ->
            val problems = mutableListOf<String>()
            Director.read(raw, Window(g, bank), g.events, id, problems) ?: throw InvalidGeneratedContentException("event", problems)
        }
    }

    companion object {
        private val angles = listOf(
            "a misunderstanding: two sides are sure of different things", "an opportunity that will not wait", "an argument about money or about who pays",
            "an unexpected discovery during ordinary work", "a deadline that somebody else has set", "a conflict between two people, both partly right",
            "a mistake the player or their people made earlier comes to light", "papers, rules or an inspection", "somebody has already fixed it themselves, and badly",
            "a request for a favour that is awkward to refuse", "a success that brings a new trouble", "a temptation: quick, profitable and not quite honest",
            "a choice between two clients who need help at the same time", "a coincidence outside: weather, street works, a holiday, news in town"
        )
        private const val PAST = 25

        fun player(g: Game): String = when {
            g.economy.clients.isEmpty() -> "a self-taught fixer who works alone from a rented room and lives on small jobs for shops and cafes"
            g.people.workers.isEmpty() -> "the owner of a tiny internet provider who does everything alone"
            g.people.workers.size < 4 -> "the owner of a small internet provider with the first employees"
            else -> "the owner of a growing city internet provider with several departments"
        }

        /** The company in numbers: everything a story may lean on. */
        fun facts(g: Game, bank: Bank): List<String> = buildList {
            val look = Look.of(g)
            val kinds = g.economy.clients.mapNotNull { g.city.building(it.building)?.kind?.name?.lowercase() }.groupingBy { it }.eachCount()
            add("Clients: ${kinds.entries.joinToString { "${it.value} × ${it.key}" }.ifEmpty { "none yet, only small jobs" }}; ${g.economy.subscribers} flats pay ${g.economy.tariff} a day, the rival takes ${g.city.rival.tariff}; the name in the city is ${g.events.fame} of 100.")
            add("Network: ${g.scheme.devices.size} devices, ${g.plant.lays.count { it.streets.isNotEmpty() }} street cables, operators: ${g.peering.deals.joinToString { it.partner.name.lowercase().replace('_', ' ') }.ifEmpty { "none" }}; quality of the service now ${(look.report.quality * 100).toInt()} of 100.")
            look.troubles.firstOrNull()?.let { add("The worst trouble now: ${it.stop.name.lowercase().replace('_', ' ')}, it touches ${it.people} people.") }
            g.plant.items.filter { it.room != null && it.gear.life > 0 && it.condition < 40 }.let { if (it.isNotEmpty()) add("Old equipment: ${it.size} devices are close to the end of their life.") }
            Window(g, bank).people.forEach { add("Employee ${it.id}: ${it.name}, ${it.role}, department ${it.dept.name.lowercase()}, skill ${it.skill}, mood ${it.mood}.") }
            if (g.people.workers.isEmpty()) add("There are no employees.")
            if (g.events.debts.isNotEmpty()) add("Postponed problems: ${g.events.debts.joinToString { it.id }}.")
        }

        /** Left to itself a model keeps returning to the same slow network, so the subject is rolled here; what is bad is likelier. */
        fun subject(g: Game, bank: Bank, random: Random): String {
            val spots = mutableListOf(5 to "a request, a habit or a mistake of one subscriber", 4 to "a neighbour, a review, a favour somebody asks for", 3 to "papers: a contract, a licence, an inspection", 3 to "security: a strange letter, a password, a stranger near the equipment", 2 to "health, tiredness or plans of the player")
            if (g.economy.clients.any { it.isBusiness }) spots += 5 to "what a business client wants or is unhappy with"
            if (g.scheme.devices.isNotEmpty()) spots += 3 + g.plant.items.count { it.room != null && it.condition < 40 } to "equipment: its age, noise, dust, place or price"
            if (g.peering.deals.isNotEmpty()) spots += 4 to "the operator that sells the way out: a bill, works at night, an offer"
            if (g.plant.lays.any { it.streets.isNotEmpty() }) spots += 4 to "cables in the street: works, ducts, poles, other people's cables"
            spots += 4 to "the rival provider and its prices"
            Window(g, bank).people.forEach { spots += 3 + (100 - it.mood) / 15 to "employee ${it.id} (${it.name}): work, tiredness, relations or plans of this person" }
            var left = random.nextInt(spots.sumOf { it.first })
            return spots.first { left -= it.first; left < 0 }.second
        }

        private fun history(g: Game, count: Int): String = g.events.log.takeLast(count).joinToString("\n") { "- day ${Clock.day(it.at)}: ${it.title}. ${if (it.choice.isNotBlank()) "The player chose: ${it.choice}. " else ""}${it.result}" }.ifEmpty { "- nothing yet" }

        fun prompt(g: Game, bank: Bank, depth: AiDepth = AiDepth.STANDARD, random: Random = Random.Default): String {
            val scene = Window(g, bank)
            val life = Life(bank)
            val waiting = g.events.open.mapNotNull { o -> life.story(g.events, o.story)?.let { life.text(it.title, o, scene) } }
            return AiPrompt.GAME_TURN.text(
                "player" to player(g), "clock" to "%02d:00".format(Clock.hour(g.time).toInt()), "day" to g.day, "money" to g.economy.money.toInt(), "actions" to Director.actions(scene), "facts" to facts(g, bank).joinToString("\n") { "- $it" },
                "secrets" to g.people.workers.filter { !it.isOpen }.mapNotNull { w -> scene.people.firstOrNull { it.id == w.id }?.takeIf { it.secret.isNotBlank() } }.joinToString("\n") { "- hidden reason of ${it.name} (the player does not know it; hint at it by behaviour, never state it): ${it.secret}" },
                "history" to history(g, when (depth) { AiDepth.FAST -> 5; AiDepth.STANDARD -> 10; AiDepth.DEEP -> 25 }), "waiting" to waiting.joinToString("; "),
                "past" to (g.events.log.map { it.title }.distinct().takeLast(PAST) - waiting.toSet()).joinToString("; "), "subject" to subject(g, bank, random), "angle" to angles.random(random)
            )
        }

        /** A talk with an employee. [about] is the event they have come with, if any. */
        fun talk(g: Game, bank: Bank, worker: Int, about: String): DialogPlan? {
            val w = g.people.worker(worker) ?: return null
            val p = Window(g, bank).people.firstOrNull { it.id == worker } ?: return null
            return DialogPlan(
                DialogRole.COLLEAGUE, p.name, p.role, about, opening = "", topics = emptyList(), id = "${g.city.seed}:$worker:${g.day}", maxLines = Talk.MAX_LINES,
                scene = mapOf(
                    "name" to p.name, "role" to p.role, "player" to player(g), "character" to "Wants respect, clear tasks and a normal life outside work. Does not agree to unpaid overtime.", "trust" to p.mood.toString(),
                    "staff" to ", your skill is ${p.skill} of 100, you are paid ${w.salary} a day", "secret_known" to p.secret.takeIf { w.isOpen }.orEmpty(), "secret" to p.secret.takeIf { !w.isOpen }.orEmpty(), "about" to about, "history" to history(g, 5),
                    "promises" to g.events.promises.filter { it.worker == worker }.joinToString("; ") { it.text }
                )
            )
        }

    }
}

package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.provider.Building
import com.warfarellen.netops.arena.engine.provider.Goal
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Orders
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Scheme
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Site
import com.warfarellen.netops.arena.engine.provider.SiteGroup
import com.warfarellen.netops.arena.engine.provider.Solver
import com.warfarellen.netops.arena.engine.provider.World
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Writes jobs of clients for the game "Own provider": the model invents the client and the goals, [Solver] proves that the job can be done. */
class ProviderAi(private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>) {
    constructor(client: LiveNetworkSimulatorClient) : this({ config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    suspend fun order(config: AiConfig, world: World, request: String, level: String): Result<Order> = withContext(Dispatchers.Default) {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(if (config.depthFor(AiActivity.PROVIDER) == AiDepth.FAST) 2 else 3) {
            val prompt = prompt(world, request, level, problems) + if (problems.isEmpty()) AiErrors.retryNote(failure) else ""
            val answer = complete(config, AiPrompt.PROVIDER_ORDER_SYSTEM.text(), prompt, 0.9).parsing { read(JSONObject(it)) }
            answer.onFailure { if (!AiErrors.of(it).kind.canRetry) return@withContext Result.failure(it) else failure = it }
            val order = answer.getOrNull() ?: return@repeat
            problems = problems(order, world)
            if (problems.isEmpty()) Solver.settle(order.site!!)?.let { (site, scheme) -> return@withContext Result.success(pay(world, order.copy(site = site), scheme)) }
                ?: run { problems = listOf("no network reaches these goals or a plain hub already does: change the number of hosts or the goals") }
            failure = InvalidGeneratedContentException("provider order", problems)
        }
        Result.failure(failure ?: AiErrors.empty())
    }

    companion object {
        /** Goals whose blocks the player has studied. The first network of all needs only a MAC table. */
        fun goals(world: World): List<Goal> = Goal.entries.filter { g -> g.isSite && g != Goal.NO_LEAK && (Orders.needs(Site(listOf(SiteGroup(Segment.FLATS, 30), SiteGroup(Segment.FLATS, 30)), 1, 9, 1, mapOf(g to 1), uplinks = Orders.uplinksFor(setOf(g)))) - Research.SWITCHING).all { it in world.research } }

        fun segments(world: World): List<Segment> = Segment.entries.filter { it != Segment.ISP && (it != Segment.OFFICE || Research.NAT in world.research) }

        fun prompt(world: World, request: String, level: String, problems: List<String>): String = AiPrompt.PROVIDER_ORDER.text(
            "request" to request.trim(), "level" to level, "goals" to goals(world).joinToString(), "segments" to segments(world).joinToString(),
            "recent" to world.orders.map { it.title }.filter { it.isNotBlank() }.joinToString("; "), "problems" to problems.joinToString("; ")
        )

        fun read(o: JSONObject): Order {
            val goals = o.getJSONObject("goals").let { g -> g.keys().asSequence().mapNotNull { k -> Goal.entries.firstOrNull { it.isSite && it.name == k }?.let { it to if (g.get(k) == true) 1 else g.optInt(k) } }.toMap() }.filterValues { it > 0 }
            val groups = o.getJSONArray("groups").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { g -> SiteGroup(Segment.valueOf(g.getString("segment").trim().uppercase()), g.getInt("hosts"), g.optString("name").trim().take(24)) }
            val site = Site(groups, o.optInt("exit_level", 2).coerceIn(1, 7), 9, 1, goals, if (Goal.ATTACK_BLOCKED in goals) o.optInt("attack", 0) else 0, Orders.uplinksFor(goals.keys),
                // The kind of place only chooses the picture, so an unknown one is no reason to ask again.
                building = Building.entries.firstOrNull { it.name == o.optString("building").trim().uppercase() } ?: if (groups.any { it.segment == Segment.FLATS }) Building.HOUSE else Building.OFFICE)
            return Order(0, site = site, title = o.getString("title").trim().take(60), text = o.getString("text").trim().take(600), client = o.optString("client").trim().take(60), isAi = true)
        }

        /** What is wrong with a job before anybody tries to solve it, in words for the model. */
        fun problems(order: Order, world: World): List<String> = buildList {
            val site = order.site!!
            if (order.title.isBlank() || order.text.length < 20) add("title or text is empty")
            if (site.groups.size !in 1..3) add("there must be 1-3 groups")
            if (site.groups.any { it.hosts !in 3..90 }) add("a group must have 3-90 hosts")
            (site.groups.map { it.segment } - segments(world).toSet()).forEach { add("segment $it is not allowed") }
            if (site.goals.isEmpty() || site.goals.size > 3) add("1-3 goals are needed")
            (site.goals.keys - goals(world).toSet()).forEach { add("goal $it is not allowed") }
            if (Goal.PRIVATE in site.goals && site.groups.size < 2) add("PRIVATE needs two groups")
            if (Goal.ATTACK_BLOCKED in site.goals && (site.attack !in 50..200 || site.groups.first().segment == Segment.OFFICE)) add("ATTACK_BLOCKED needs attack 80-170 and a first group of FLATS or SERVERS")
            if (Goal.ONE_ADDRESS in site.goals && site.groups.any { it.segment == Segment.SERVERS }) add("ONE_ADDRESS is not for SERVERS")
            if (site.goals[Goal.SERVED]?.let { it !in 50..98 } == true) add("SERVED must be 85-96")
            if (site.goals[Goal.VOICE_DELAY]?.let { it !in 10..80 } == true) add("VOICE_DELAY must be 20-60")
            if (site.goals[Goal.SESSIONS]?.let { it != 2 } == true) add("SESSIONS must be 2")
            if (site.goals[Goal.PEERED]?.let { it !in 50..95 } == true) add("PEERED must be 70-95")
            if (Goal.PEERED in site.goals && site.groups.all { it.segment == Segment.SERVERS }) add("PEERED needs people who watch video: FLATS or OFFICE")
            if (listOf(Goal.SESSIONS, Goal.PEERED).any { it in site.goals } && listOf(Goal.VOICE_DELAY, Goal.PRIVATE, Goal.ATTACK_BLOCKED).any { it in site.goals }) add("SESSIONS and PEERED go only with SERVED, JUNK_BLOCKED and ONE_ADDRESS")
            if (isEmpty()) (Orders.needs(site) - world.research - Research.SWITCHING).takeIf { it.isNotEmpty() }?.let { add("the player has not studied ${it.joinToString()} yet, choose other goals or segments") }
            if (Goal.VOICE_DELAY in site.goals && (Goal.SERVED in site.goals || Goal.ATTACK_BLOCKED in site.goals)) add("VOICE_DELAY does not go with SERVED or ATTACK_BLOCKED")
        }

        private fun pay(world: World, order: Order, scheme: Scheme): Order {
            val weight = 0.7 + scheme.blocks.size * 0.07 + order.site!!.goals.size * 0.15
            return order.copy(money = Math.round((120 + world.earned * 0.05).coerceAtMost(15_000.0) * weight / 5) * 5.0, points = Math.round(12 + scheme.blocks.size * 2.5).toDouble())
        }
    }
}

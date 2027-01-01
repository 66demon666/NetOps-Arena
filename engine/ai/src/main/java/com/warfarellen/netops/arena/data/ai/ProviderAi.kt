package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Engine
import com.warfarellen.netops.arena.engine.provider.Goal
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Orders
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Rule
import com.warfarellen.netops.arena.engine.provider.Scheme
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.engine.provider.Site
import com.warfarellen.netops.arena.engine.provider.SiteGroup
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.World
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Writes jobs of clients for the game "Own provider". A job counts only when the model's own solution works in the engine of the game. */
class ProviderAi(private val complete: suspend (AiConfig, system: String, prompt: String, temperature: Double) -> Result<String>) {
    constructor(client: LiveNetworkSimulatorClient) : this({ config, system, prompt, temperature ->
        client.completeJson(config, system, listOf(SimTurnMessage("user", prompt)), temperature = temperature)
    })

    suspend fun order(config: AiConfig, world: World, request: String, level: String): Result<Order> = withContext(Dispatchers.Default) {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        val attempts = if (config.depthFor(AiActivity.PROVIDER) == AiDepth.FAST) 2 else 3
        repeat(attempts) {
            val prompt = prompt(world, request, level, problems) + if (problems.isEmpty()) AiErrors.retryNote(failure) else ""
            val job = complete(config, AiPrompt.PROVIDER_ORDER_SYSTEM.text(), prompt, 0.8).parsing { read(JSONObject(it)) }
            job.onFailure { if (!AiErrors.of(it).kind.canRetry) return@withContext Result.failure(it) else failure = it }
            val (order, scheme) = job.getOrNull() ?: return@repeat
            problems = problems(order, scheme, known(world))
            if (problems.isEmpty()) return@withContext Result.success(pay(world, order, scheme))
            failure = InvalidGeneratedContentException("provider order", problems)
        }
        Result.failure(failure ?: AiErrors.empty())
    }

    companion object {
        /** Blocks a job may need. Cache, encryption and balancer make no sense on one small site. */
        private val OTHERS = setOf(BlockType.SUBSCRIBERS, BlockType.INTERNET, BlockType.ANALYZER, BlockType.CACHE, BlockType.CRYPTO, BlockType.BALANCER, BlockType.CPU)

        fun known(world: World): Set<BlockType> = BlockType.entries.filter { it !in OTHERS && world.has(it.research) }.toSet()

        fun prompt(world: World, request: String, level: String, problems: List<String>): String = AiPrompt.PROVIDER_ORDER.text(
            "request" to request.trim(), "level" to level, "known" to known(world).joinToString(), "recent" to world.orders.map { it.title }.filter { it.isNotBlank() }.joinToString("; "),
            "problems" to problems.joinToString("; ")
        )

        fun read(o: JSONObject): Pair<Order, Scheme> {
            val goals = o.getJSONObject("goals").let { g -> g.keys().asSequence().mapNotNull { k -> Goal.entries.firstOrNull { it.isSite && it.name == k }?.let { it to g.getInt(k) } }.toMap() }.filterValues { it > 0 }
            val groups = o.getJSONArray("groups").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { g -> SiteGroup(Segment.valueOf(g.getString("segment").trim().uppercase()), g.getInt("hosts")) }
            val s = o.getJSONObject("solution")
            val blocks = s.getJSONObject("blocks").let { b -> b.keys().asSequence().associateWith { BlockType.valueOf(b.getString(it).trim().uppercase()) } }
            val wires = s.getJSONArray("wires").let { a -> (0 until a.length()).map { a.getString(it) } }
            fun part(name: String) = s.optJSONObject(name)
            val setups = blocks.keys.associateWith { name ->
                Setup(
                    vlans = part("vlans")?.optJSONObject(name)?.let { v -> v.keys().asSequence().associateWith { v.getInt(it) } }.orEmpty().filterValues { it > 0 },
                    rules = part("rules")?.optJSONArray(name)?.let { a -> (0 until a.length()).map { rule(a.getString(it)) } } ?: Setup().rules,
                    limit = part("limit")?.optInt(name, 0)?.takeIf { it > 0 } ?: Setup().limit, shape = part("shape")?.optInt(name, 0) ?: 0
                )
            }
            val site = Site(groups, o.getInt("exit_level"), blocks.size + 2, 1, goals, if (Goal.ATTACK_BLOCKED in goals) o.optInt("attack", 0) else 0)
            return Order(0, site = site, title = o.getString("title").trim().take(60), text = o.getString("text").trim().take(600), client = o.optString("client").trim().take(60), isAi = true) to Scheme(blocks, wires, setups)
        }

        private fun rule(line: String): Rule {
            val words = line.trim().split(Regex("\\s+"))
            return Rule(Rule.Match.valueOf(words.last().uppercase()), words.first().equals("permit", ignoreCase = true))
        }

        /** What is wrong with a job, in words for the model. Empty when its solution reaches every goal and a plain hub does not. */
        fun problems(order: Order, scheme: Scheme, known: Set<BlockType>): List<String> {
            val site = order.site ?: return listOf("no site")
            val found = mutableListOf<String>()
            if (order.title.isBlank() || order.text.length < 20) found += "title or text is empty"
            if (site.groups.size !in 1..3) found += "there must be 1-3 groups"
            if (site.groups.any { it.hosts !in 3..120 }) found += "a group must have 3-120 hosts"
            if (site.exitLevel !in 1..7) found += "exit_level must be 1-7"
            if (site.goals.isEmpty() || site.goals.size > 4) found += "1-4 goals are needed"
            if (Goal.PRIVATE in site.goals && site.groups.size < 2) found += "PRIVATE needs two groups"
            if (Goal.ATTACK_BLOCKED in site.goals && (site.attack !in 50..300 || site.groups.first().segment == Segment.OFFICE)) found += "ATTACK_BLOCKED needs attack 80-170 on a first group of FLATS or SERVERS"
            if (site.goals[Goal.SERVED]?.let { it !in 50..98 } == true) found += "SERVED must be 85-96"
            if (scheme.blocks.size > 16) found += "the solution must have at most 16 blocks"
            (scheme.blocks.values.toSet() - known).takeIf { it.isNotEmpty() }?.let { found += "these blocks are not allowed: ${it.joinToString()}" }
            if (found.isNotEmpty()) return found
            val start = Orders.sandbox(site)
            val place = start.places.first().id
            val built = scheme.build(start.copy(orders = listOf(order.copy(id = 1, place = place))), place, found)
            if (found.isNotEmpty()) return found.take(6)
            val report = Engine(built).run()
            val missed = Orders.check(built, report, place, site).filterValues { !it }.keys
            if (missed.isNotEmpty()) return listOf("the solution does not reach ${missed.joinToString()}: ${explain(built, report)}")
            val hub = Scheme(mapOf("p" to BlockType.PORTS, "c" to BlockType.COPY), listOf("p.rx > c.in", "c.all > p.tx", "p.j4 > internet.line") + site.groups.indices.map { "p.j${it + 1} > clients${if (it == 0) "" else "${it + 1}"}.line" })
            val simple = hub.build(Orders.sandbox(site), place)
            if (Orders.check(simple, Engine(simple).run(), place, site).values.all { it }) return listOf("a plain hub reaches every goal, make the job harder")
            return emptyList()
        }

        private fun explain(world: World, report: Report): String = report.flows.filter { it.flow.traffic != Traffic.NOISE }.take(8).joinToString(", ") { f ->
            val loss = f.losses.firstOrNull()?.let { l -> ", lost: ${l.reason} at ${world.block(l.block)?.type} (load ${(report.load[l.block] ?: 0.0).toInt()} of ${world.block(l.block)?.speed?.toInt()} Mbit/s)" }.orEmpty()
            "${f.flow.traffic} ${(f.share * 100).toInt()}% arrives, ${f.delay.toInt()} ms$loss"
        }

        private fun pay(world: World, order: Order, scheme: Scheme): Order {
            val weight = 0.7 + scheme.blocks.size * 0.07 + order.site!!.goals.size * 0.15
            return order.copy(money = Math.round((120 + world.earned * 0.05).coerceAtMost(15_000.0) * weight / 5) * 5.0, points = Math.round(12 + scheme.blocks.size * 2.5).toDouble())
        }
    }
}

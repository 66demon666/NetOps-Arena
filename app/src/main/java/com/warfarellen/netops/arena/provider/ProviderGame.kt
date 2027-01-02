package com.warfarellen.netops.arena.provider

import android.content.Context
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.local.NetOpsDao
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.data.local.ProviderGameEntity
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.provider.Away
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.City
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.Engine
import com.warfarellen.netops.arena.engine.provider.Money
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Service
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.engine.provider.WorldCodec
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.ui.provider.reasonTitle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The network and what it does at this moment. */
class Live(val world: World, val report: Report, val canUndo: Boolean = false, val canRedo: Boolean = false) {
    val money: Money = Money.of(world, report)
    val services: Map<Int, Service> = world.blocks.filter { it.type == BlockType.SUBSCRIBERS }.associate { it.id to Service.of(world, report, it) }
    /** Blocks that deserve a red mark: most of what somebody misses is lost there. Nothing is wrong yet while the first network is being built. */
    val faults: Set<Int> = if (world.earned <= 0) emptySet() else services.filter { it.value.quality < 0.8 }.map { it.value.worst?.block ?: it.key }.toSet()
}

/**
 * The game "Own provider" of this app. It lives in memory while it is open and goes to the database every few seconds,
 * after every change and when the player leaves. All changes go through one lock.
 */
class ProviderGame(
    private val dao: NetOpsDao,
    private val now: () -> Long = System::currentTimeMillis,
    private val prove: suspend (Evidence) -> Unit = {},
    private val work: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private val state = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = state

    private val newsFlow = MutableSharedFlow<News>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val news: SharedFlow<News> = newsFlow
    private val problemFlow = MutableSharedFlow<Problem>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val problems: SharedFlow<Problem> = problemFlow

    /** What the closed app has earned, until the player has seen it. */
    val away = MutableStateFlow<Away?>(null)

    /** Scheme of the network before and after one change, without people, money and time. */
    private class Edit(val before: Scheme, val after: Scheme, val money: Double)
    private data class Scheme(val blocks: List<Block>, val wires: List<Wire>, val devices: List<Device>)
    private fun World.scheme() = Scheme(blocks, wires, devices)

    private val undo = ArrayDeque<Edit>()
    private val redo = ArrayDeque<Edit>()
    private var savedAt = 0L

    /** Opens the saved game or begins a new one, and counts the time the app was closed. */
    suspend fun open() = guarded {
        val row = dao.getProvider()
        // The progress was reset while the game stayed in memory: begin anew.
        val known = if (row == null) null else state.value?.world ?: WorldCodec.decode(row.stateJson)
        if (row == null) { undo.clear(); redo.clear() }
        // The new version builds a game differently: the old one stays beside it, in case the conversion went wrong.
        else if (WorldCodec.isOld(row.stateJson)) dao.saveProvider(row.copy(id = OLD_COPY))
        val world = if (known == null) Provider.newGame(now(), now(), AppText.get(R.string.provider_first_place)) else {
            val (w, gain) = Provider.away(known, now())
            if (gain.counted >= 60 && gain.money >= 1) away.value = gain
            w
        }
        show(world)
        save()
    }

    /** Counts seconds while the screen is open. Ends with the coroutine that calls it. */
    suspend fun run() {
        open()
        try {
            while (true) {
                delay(1000)
                second()
            }
        } finally {
            withContext(NonCancellable) { guarded { save() } }
        }
    }

    suspend fun second() = guarded {
        val live = state.value ?: return@guarded
        val gone = now() - live.world.lastWall
        // The phone was asleep with the game on the screen: the same rule as for a closed app.
        if (gone > 60_000) { show(Provider.away(live.world, now()).first); return@guarded }
        val t = Provider.tick(live.world, live.report, now())
        // A place that has appeared or gone makes older steps meaningless.
        if (t.world.places.size != live.world.places.size) { undo.clear(); redo.clear() }
        show(Provider.weather(t.world))
        t.news.forEach { n ->
            newsFlow.tryEmit(n)
            if (n.kind == News.Kind.FIXED && n.reason != null) prove(proof(n.reason!!))
        }
        if (now() - savedAt > 10_000) save()
    }

    /** One change of the player. The result carries the reason when it could not be done. */
    suspend fun edit(op: (World) -> Turn): Turn? {
        var result: Turn? = null
        guarded {
            val before = state.value?.world ?: return@guarded
            val t = op(before)
            result = t
            t.problem?.let { problemFlow.tryEmit(it); return@guarded }
            val after = t.world
            val isOther = after.places.map { it.id } != before.places.map { it.id } || after.groups.map { it.block } != before.groups.map { it.block } || after.cities != before.cities
            if (isOther) { undo.clear(); redo.clear() }
            else if (after.scheme() != before.scheme()) {
                undo.addLast(Edit(before.scheme(), after.scheme(), after.money - before.money))
                if (undo.size > 60) undo.removeFirst()
                redo.clear()
            }
            show(Provider.weather(after))
            save()
        }
        return result
    }

    fun launch(op: (World) -> Turn) { scope.launch { edit(op) } }

    suspend fun undo() = step(undo, redo, isBack = true)
    suspend fun redo() = step(redo, undo, isBack = false)

    private suspend fun step(from: ArrayDeque<Edit>, to: ArrayDeque<Edit>, isBack: Boolean) = guarded {
        val w = state.value?.world ?: return@guarded
        val e = from.lastOrNull() ?: return@guarded
        val money = w.money + if (isBack) -e.money else e.money
        if (money < 0) { problemFlow.tryEmit(Problem.NO_MONEY); return@guarded }
        from.removeLast()
        to.addLast(e)
        val s = if (isBack) e.before else e.after
        show(Provider.weather(w.copy(money = money, blocks = s.blocks, wires = s.wires, devices = s.devices, edits = w.edits + 1)))
        save()
    }

    suspend fun offer(order: Order) = edit { Turn(Provider.offer(it, order)) }

    suspend fun newCity(city: City) = edit { Provider.newCity(it, city, AppText.get(R.string.provider_first_place)) }

    private fun show(world: World) { state.value = Live(world, Engine(world).run(), undo.isNotEmpty(), redo.isNotEmpty()) }

    private suspend fun save() {
        val w = state.value?.world ?: return
        savedAt = now()
        dao.saveProvider(ProviderGameEntity(stateJson = WorldCodec.encode(w), updatedAtMillis = now()))
    }

    private fun proof(reason: Reason) = Evidence(
        "provider:${reason.name}", Evidence.Mode.PROVIDER, setOf(Skill.DIAGNOSTICS, skillOf(reason)), AppText.get(reasonTitle(reason)),
        AppText.get(R.string.provider_proof), Evidence.points(1, isStrong = false), now()
    )

    private suspend fun guarded(block: suspend () -> Unit) = withContext(NonCancellable + work) { lock.withLock { block() } }

    companion object {
        /** Row of the database with the game as it was before version 1.1. */
        private const val OLD_COPY = 2

        fun skillOf(reason: Reason): Skill = when (reason) {
            Reason.NO_ROUTE, Reason.NOT_ROUTED, Reason.TTL, Reason.TO_DEVICE, Reason.WRONG_MAC, Reason.NO_EXIT,
            Reason.NO_SESSION, Reason.SESSION_CLOSED, Reason.OUTAGE, Reason.NO_RETURN -> Skill.ROUTING
            Reason.PRIVATE_SOURCE, Reason.NO_ENTRY, Reason.TABLE_FULL -> Skill.ADDRESSING
            Reason.DENIED, Reason.ENCRYPTED, Reason.HIJACKED -> Skill.SECURITY
            else -> Skill.SWITCHING
        }

        @Volatile private var instance: ProviderGame? = null

        fun shared(context: Context): ProviderGame = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                AppText.init(app)
                val dao = NetOpsDatabase.getInstance(app).netOpsDao()
                ProviderGame(dao, prove = { NetOpsRepository(dao, NetOpsEngines()).prove(it) }).also { instance = it }
            }
        }
    }
}

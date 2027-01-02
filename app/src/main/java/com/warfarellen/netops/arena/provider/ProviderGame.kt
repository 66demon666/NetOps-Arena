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
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.City
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.Engine
import com.warfarellen.netops.arena.engine.provider.Figure
import com.warfarellen.netops.arena.engine.provider.Lesson
import com.warfarellen.netops.arena.engine.provider.Money
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Service
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.engine.provider.Gear
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Run
import com.warfarellen.netops.arena.engine.provider.Staff
import com.warfarellen.netops.arena.engine.provider.Streets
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
class Live(val world: World, val report: Report, val canUndo: Boolean = false, val canRedo: Boolean = false, /** The task of the training stand that is on the screen instead of the own network. */ val practice: Practice? = null,
    /** The last minute of every queue, by "mmu/port", see [Sample]. */ val past: Map<String, List<Sample>> = emptyMap()) {
    val money: Money = Money.of(world, report)
    val services: Map<Int, Service> = world.blocks.filter { it.type == BlockType.SUBSCRIBERS }.associate { it.id to Service.of(world, report, it) }
    /** Blocks that deserve a red mark: most of what somebody misses is lost there. Nothing is wrong yet while the first network is being built. */
    val faults: Set<Int> = if (world.earned <= 0) emptySet() else services.filter { it.value.quality < 0.8 }.map { it.value.worst?.block ?: it.key }.toSet()
}

/** A queue of a port at one second: KB taken by every class, the limit of one class and the share of each class that does not get through. */
class Sample(val used: List<Double>, val limit: Double, val loss: List<Double>)

/** A task of the stand. [before] and [after] are its figures at the beginning and now. */
data class Practice(val number: Int, val before: Map<Figure, Double>, val after: Map<Figure, Double> = before, /** How many of the three hints have been read, the last one is the solution. */ val hints: Int = 0, val isDone: Boolean = false, /** Points given for it now. */ val got: Int = 0) {
    val lesson: Lesson get() = Stand.lessons[number]
    val worth: Int get() = Provider.worth(number, hints)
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
    private data class Scheme(val blocks: List<Block>, val wires: List<Wire>, val devices: List<Device>, val places: Map<Int, Site>, val ducts: Set<Int>)
    /** What the player has changed in a point: cables, trays, gear. */
    private data class Site(val laid: Map<Int, Cable>, val isRing: Boolean, val gear: List<Gear>, val inputs: Int, val cell: Int, val runs: List<Run>, val trays: Map<Int, Int>)
    private val past = HashMap<String, ArrayDeque<Sample>>()
    private var pastAt = -1L
    private fun World.scheme() = Scheme(blocks.map { it.copy(pace = 1.0) }, wires.map { it.copy(brokenUntil = 0) }, devices.map { it.copy(isOff = false) }, places.associate { it.id to Site(it.laid, it.isRing, it.gear, it.inputs, it.cell, it.runs, it.trays) }, ducts)

    /** The network of a step back or forward. Work that has lost its cable is dropped, and a cable that is not laid yet gets its fitters again. */
    private fun World.with(s: Scheme, money: Double): World {
        val next = copy(money = money, blocks = s.blocks, wires = s.wires, devices = s.devices, edits = edits + 1, ducts = s.ducts, places = places.map { p -> s.places[p.id]?.let { p.copy(laid = it.laid, isRing = it.isRing, gear = it.gear, inputs = it.inputs, cell = it.cell, runs = it.runs, trays = it.trays) } ?: p })
        val waiting = next.places.flatMap { p -> p.runs.filter { !it.isReady }.map { p.id to it.outlet } }.toSet()
        val now = next.copy(company = company.copy(jobs = company.jobs.filter { j ->
            when (j.kind) { JobKind.CHANNEL, JobKind.CORD, JobKind.SPLICE -> next.wires.any { it.id == j.target }; JobKind.RUN -> (j.place to j.target) in waiting; else -> true }
        }))
        val fresh = s.wires.filter { x -> x.link == Link.FIBRE && wires.none { it.id == x.id } && Streets.isCity(now, x) }
        val laid = fresh.fold(now) { w, x -> Staff.add(w, JobKind.CHANNEL, x.id, w.block(x.a.block)?.place ?: 0, (x.path.size - 1) * if (x.isPole) 3.0 else 6.0) }
        return waiting.fold(laid) { w, (place, outlet) -> if (w.company.jobs.any { it.kind == JobKind.RUN && it.place == place && it.target == outlet }) w else Staff.add(w, JobKind.RUN, outlet, place, 4.0) }
    }

    private val undo = ArrayDeque<Edit>()
    private val redo = ArrayDeque<Edit>()
    private var savedAt = 0L
    /** The own network while a task of the stand is open: it stands still and is saved as it was. */
    private var own: World? = null

    /** Opens the saved game or begins a new one, and counts the time the app was closed. */
    suspend fun open() = guarded {
        if (own != null) return@guarded
        val row = dao.getProvider()
        // The progress was reset while the game stayed in memory: begin anew.
        val known = if (row == null) null else state.value?.world ?: WorldCodec.decode(row.stateJson)
        if (row == null) { undo.clear(); redo.clear() }
        // A game of an older version cannot be read: a new one begins, and the old one stays beside it.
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
        live.practice?.let { p ->
            own = own?.copy(lastWall = now())
            show(Provider.weather(Staff.drill(live.world.copy(time = live.world.time + 1))), p)
            if (now() - savedAt > 10_000) save()
            return@guarded
        }
        // Time stands still while the player thinks over a question.
        if (live.world.company.decision != null) { state.value = Live(live.world.copy(lastWall = now()), live.report, live.canUndo, live.canRedo, past = live.past); return@guarded }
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
            val practice = state.value?.practice
            val seen = Provider.weather(after, isNew = false)
            if (practice != null) show(seen, practice) else show(seen)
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
        if (money < 0 && own == null) { problemFlow.tryEmit(Problem.NO_MONEY); return@guarded }
        from.removeLast()
        to.addLast(e)
        val s = if (isBack) e.before else e.after
        val next = Provider.weather(w.with(s, money), isNew = false)
        val practice = state.value?.practice
        if (practice != null) show(next, practice) else show(next)
        save()
    }

    suspend fun offer(order: Order) = edit { Turn(Provider.offer(it, order)) }

    suspend fun newCity(city: City) = edit { Provider.newCity(it, city, AppText.get(R.string.provider_first_place)) }

    // ---------------------------------------------------------------- the training stand

    /** Puts a task on the screen. The own network waits. */
    suspend fun openLesson(number: Int) = guarded {
        val lesson = Stand.lessons.getOrNull(number) ?: return@guarded
        if (own == null) own = state.value?.world ?: return@guarded
        undo.clear(); redo.clear()
        val w = lesson.world().named()
        val report = Engine(w).run()
        past.clear()
        state.value = Live(w, report, practice = Practice(number, lesson.measure(w, report)), past = remember(w, report))
    }

    private fun World.named() = copy(places = places.mapIndexed { i, p -> if (p.parent != null) p else p.copy(name = AppText.get(R.string.provider_stand_short) + if (onMap.size > 1) " ${i + 1}" else "") })

    /** Gives the next hint. The last one shows the solution, and there are no points for it. */
    suspend fun hint() = guarded {
        val live = state.value ?: return@guarded
        val p = live.practice?.takeIf { !it.isDone && it.hints < 3 } ?: return@guarded
        val next = p.copy(hints = p.hints + 1)
        if (next.hints < 3) { state.value = Live(live.world, live.report, live.canUndo, live.canRedo, next, live.past); return@guarded }
        undo.clear(); redo.clear()
        show(p.lesson.solved().named().copy(time = live.world.time), next)
    }

    suspend fun closeLesson() = guarded {
        val w = own ?: return@guarded
        own = null
        undo.clear(); redo.clear(); past.clear()
        show(w.copy(lastWall = now()))
        save()
    }

    /** Writes down how full the queues are. An edit within the same second replaces the last mark. */
    private fun remember(w: World, r: Report): Map<String, List<Sample>> {
        val isNew = w.time != pastAt
        pastAt = w.time
        val now = r.queues.flatMap { (mmu, ports) -> ports.map { (ref, q) -> "$mmu/$ref" to Sample(q.queues.map { it.used }, q.queues.first().limit, q.queues.map { it.missing }) } }.toMap()
        past.keys.retainAll(now.keys)
        now.forEach { (key, s) -> past.getOrPut(key) { ArrayDeque() }.let { l -> if (!isNew) l.removeLastOrNull(); l.addLast(s); if (l.size > MINUTE) l.removeFirst() } }
        return past.mapValues { it.value.toList() }
    }

    private fun show(world: World, practice: Practice) {
        val report = Engine(world).run()
        val after = practice.lesson.measure(world, report)
        var next = practice.copy(after = after)
        if (!practice.isDone && practice.lesson.isComplete(world) && practice.lesson.isDone(world, report)) {
            val mine = own
            next = next.copy(isDone = true, got = if (mine != null && practice.number !in mine.lessons) practice.worth else 0)
            // Somebody who has seen the solution may come back for the points.
            if (next.got > 0 && mine != null) own = Provider.passLesson(mine, practice.number, practice.hints)
        }
        state.value = Live(world, report, undo.isNotEmpty(), redo.isNotEmpty(), next, remember(world, report))
    }

    /** Tasks that have been done, also while one is open. */
    fun passed(): Set<Int> = (own ?: state.value?.world)?.lessons.orEmpty()

    private fun show(world: World) { val r = Engine(world).run(); state.value = Live(world, r, undo.isNotEmpty(), redo.isNotEmpty(), past = remember(world, r)) }

    private suspend fun save() {
        val w = own ?: state.value?.world ?: return
        savedAt = now()
        dao.saveProvider(ProviderGameEntity(stateJson = WorldCodec.encode(w), updatedAtMillis = now()))
    }

    private fun proof(reason: Reason) = Evidence(
        "provider:${reason.name}", Evidence.Mode.PROVIDER, setOf(Skill.DIAGNOSTICS, skillOf(reason)), AppText.get(reasonTitle(reason)),
        AppText.get(R.string.provider_proof), Evidence.points(1, isStrong = false), now()
    )

    private suspend fun guarded(block: suspend () -> Unit) = withContext(NonCancellable + work) { lock.withLock { block() } }

    companion object {
        /** Row of the database with the game as it was before its format changed. */
        private const val OLD_COPY = 2
        /** Marks of a queue that are kept, one for every second. */
        private const val MINUTE = 60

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

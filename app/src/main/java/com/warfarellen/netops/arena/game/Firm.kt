package com.warfarellen.netops.arena.game

import android.content.Context
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.local.FirmGameEntity
import com.warfarellen.netops.arena.data.local.NetOpsDao
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.game.conductor.Advance
import com.warfarellen.netops.arena.game.conductor.Bench
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.News
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Turn
import com.warfarellen.netops.arena.game.conductor.Why
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.economy.Ledger
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.events.Entry
import com.warfarellen.netops.arena.game.events.Story
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.people.People
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Plant
import com.warfarellen.netops.arena.game.scheme.Scheme
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import java.util.TimeZone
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

/** An experiment on the bench, or the broken network of a client when there is an [order]. */
data class Practice(val exercise: Exercise, val order: Int? = null, val hints: Int = 0, val isDone: Boolean = false, val worth: Int = 0)

/** What the screens show: a game and what its network does now. With a [practice] it is the bench instead of the company. */
class Live(val game: Game, val look: Look, val canUndo: Boolean = false, val canRedo: Boolean = false, val practice: Practice? = null) {
    /** How much every line of the book brings in a day as things are now. */
    val rate: Double by lazy { Ledger.rate(game.economy, look.facts).values.sum() }
    val income: Double by lazy { Ledger.rate(game.economy, look.facts).filterKeys { it.isIncome }.values.sum() }
    /** What is left of a day after everything that is paid at midnight and the wear. */
    val left: Double by lazy { rate - look.facts.wear - game.peering.deals.sumOf { it.bill } - income * Ledger.TAX }
}

/**
 * The game "My company" of this app. It lives in memory while the process lives; the screen, the alarm and a model all go
 * through one lock, and everything is saved after every change.
 */
class Firm(
    private val dao: NetOpsDao,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: (Long) -> Long = { TimeZone.getDefault().getOffset(it).toLong() },
    /** Clock moment of the next thing that happens by itself. */
    private val schedule: (Long?) -> Unit = {},
    private val notify: (Game, List<News>) -> Unit = { _, _ -> },
    private val prove: suspend (Evidence) -> Unit = {},
    private val hasAi: suspend () -> Boolean = { false },
    /** An event is due and a model has to write it, see [FirmWriter]. */
    private val askAi: () -> Unit = {},
    private val work: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    /** Held while a model writes, on the screen or in the background. */
    internal val writing = Mutex()

    val bank: Bank get() = Bank.of(if (AppLanguage.current == AppLanguage.RU) "ru" else "en")
    private val rules get() = Advance(bank.also { Advance.language = if (AppLanguage.current == AppLanguage.RU) "ru" else "en" })

    private val state = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = state
    /** The saved game has been looked for: without one the screen offers to begin. */
    val isRead = MutableStateFlow(false)
    private val newsFlow = MutableSharedFlow<List<News>>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val news: SharedFlow<List<News>> = newsFlow
    private val refusals = MutableSharedFlow<Why>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val refused: SharedFlow<Why> = refusals

    /** Notifications are for the time when the game is not in front of the player. */
    @Volatile var isOnScreen = false
    /** The incident the player asked to open from a notification. */
    val toOpen = MutableStateFlow<Int?>(null)

    /** The company while the bench is on the screen. Time goes on for it. */
    private var own: Game? = null
    private val company: Game? get() = own ?: state.value?.game

    /** The things a step back restores. Time, people and the city are never turned back. */
    private class Step(val scheme: Scheme, val plant: Plant, val people: People, val money: Double)
    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()
    private fun Game.step() = Step(scheme, plant, people, economy.money)
    /** Something that a step back must not touch has changed: a cable is ready, a delivery has come. */
    private fun isSame(a: Game, b: Game) = a.scheme == b.scheme && a.people.works.map { it.id to it.worker } == b.people.works.map { it.id to it.worker } && a.plant.items.map { Triple(it.id, it.room, it.isBroken) } == b.plant.items.map { Triple(it.id, it.room, it.isBroken) } && a.plant.lays == b.plant.lays && a.plant.runs == b.plant.runs && a.peering.deals.map { it.id } == b.peering.deals.map { it.id }

    // ---------- time ----------

    /** Counts while the screen is open; ends with the coroutine that calls it. */
    suspend fun run() {
        refresh()
        while (true) { delay(1000); refresh() }
    }

    /** Brings the company up to this moment, also from the alarm. */
    suspend fun refresh(): Game? { guarded { read(); tick() }; return company }

    private suspend fun read() {
        val row = dao.getFirm()
        // The progress was reset while the game stayed in memory.
        if (row == null) { forget() } else if (company == null) Game.decode(row.stateJson)?.let { show(it) }
        isRead.value = true
    }
    private fun forget() { state.value = null; own = null; undo.clear(); redo.clear() }

    private suspend fun tick(isExact: Boolean = false) {
        val before = company ?: return
        if (before.isOver) return
        val wall = now()
        val isWriting = before.events.aiShare > 0 && hasAi()
        val t = rules.to(before, wall, zone(wall), isWriting, isExact)
        // A passing second alone is not worth a picture or a write.
        if (t.game.time == before.time && t.news.isEmpty()) return
        if (!isSame(before, t.game)) { undo.clear(); redo.clear() }
        put(t.game)
        save()
        tell(t)
    }

    private fun tell(t: Turn) {
        if (t.news.isEmpty()) return
        newsFlow.tryEmit(t.news)
        if (!isOnScreen) notify(t.game, t.news)
    }

    /** A new state of the company; the bench stays on the screen if it is there. */
    private fun put(g: Game) { if (own != null) own = g else show(g) }
    private fun show(g: Game) { state.value = Live(g, Look.of(g), undo.isNotEmpty(), redo.isNotEmpty()) }

    private suspend fun save() {
        val g = company ?: return
        dao.saveFirm(FirmGameEntity(stateJson = Game.encode(g), updatedAtMillis = now()))
        schedule(if (g.isOver) null else wallOf(g, rules.moment(g)).coerceAtLeast(now() + 30_000))
        if (!g.isOver && g.events.aiWantedAt != null) askAi()
    }
    /** When a moment of the game comes by the clock of the phone. */
    fun wallOf(g: Game, time: Long): Long = g.wall + (time - g.time)
    fun clock(): Long = now()

    // ---------- commands ----------

    suspend fun start(seed: Long = now()) = guarded { forget(); val wall = now(); show(Game.start(seed, wall, zone(wall))); save() }
    suspend fun leave() = guarded { forget(); dao.clearFirm(); schedule(null) }

    /** One command of the player. On the bench it goes to the bench. */
    suspend fun play(isQuiet: Boolean = false, op: Advance.(Game) -> Turn): Turn? {
        var result: Turn? = null
        guarded {
            val practice = state.value?.practice
            if (practice != null) { result = practise(practice, op); return@guarded }
            tick(isExact = true)
            val before = company?.takeIf { !it.isOver } ?: return@guarded
            val t = rules.settle(rules.op(before))
            result = t
            if (!t.isDone) { if (!isQuiet) t.why?.let { refusals.tryEmit(it) }; return@guarded }
            if (!isSame(before, t.game)) {
                // Clients, contracts and what has been bought cannot be taken back, the drawing can.
                val isDrawing = before.economy.clients.size == t.game.economy.clients.size && before.peering.deals.size == t.game.peering.deals.size && before.plant.deliveries == t.game.plant.deliveries && before.plant.rooms == t.game.plant.rooms
                if (isDrawing) { undo.addLast(before.step()); if (undo.size > 40) undo.removeFirst(); redo.clear() } else { undo.clear(); redo.clear() }
            }
            show(t.game)
            save()
            tell(t)
        }
        return result
    }
    fun launch(op: Advance.(Game) -> Turn) { scope.launch { play(op = op) } }
    fun async(block: suspend Firm.() -> Unit) { scope.launch { block() } }

    /** Takes a neighbour away for twenty seconds and gives it back, even if the screen is closed meanwhile. */
    fun probe(deal: Int) { scope.launch { if (play { Play.probe(it, deal) }?.isDone == true) { delay(Play.PROBE + 200); play(isQuiet = true) { Turn(it) } } } }

    suspend fun undo() = back(undo, redo)
    suspend fun redo() = back(redo, undo)
    private suspend fun back(from: ArrayDeque<Step>, to: ArrayDeque<Step>) = guarded {
        val live = state.value ?: return@guarded
        val s = from.lastOrNull() ?: return@guarded
        val g = live.game
        from.removeLast(); to.addLast(g.step())
        val ages = g.plant.items.associate { it.id to it.condition }
        val next = g.copy(scheme = s.scheme, plant = s.plant.copy(items = s.plant.items.map { it.copy(condition = ages[it.id] ?: it.condition) }, deliveries = g.plant.deliveries, blackouts = g.plant.blackouts), people = g.people.copy(works = s.people.works), economy = g.economy.copy(money = s.money + (g.economy.money - to.last().money)))
        if (live.practice != null) { state.value = Live(next, Look.of(next), undo.isNotEmpty(), redo.isNotEmpty(), live.practice); return@guarded }
        show(next); save()
    }

    // ---------- the bench ----------

    suspend fun practise(e: Exercise, order: Int? = null) = guarded {
        if (own == null) own = state.value?.game ?: return@guarded
        undo.clear(); redo.clear()
        val g = Bench.open(e)
        state.value = Live(g, Look.of(g), practice = Practice(e, order))
    }

    private fun practise(p: Practice, op: Advance.(Game) -> Turn): Turn {
        val before = state.value!!.game
        val t = rules.op(before)
        if (!t.isDone) { t.why?.let { refusals.tryEmit(it) }; return t }
        if (before.scheme != t.game.scheme) { undo.addLast(before.step()); redo.clear() }
        check(t.game, p)
        return t
    }

    private fun check(g: Game, p: Practice) {
        var next = p
        if (!p.isDone && p.hints < SOLUTION && Bench.isDone(g)) {
            own = own?.let { mine ->
                if (p.order != null) mine else Play.passed(mine, p.exercise, p.hints).game.let { after -> next = p.copy(worth = after.people.experience.values.sum() - mine.people.experience.values.sum()); after }
            }
            next = next.copy(isDone = true)
            if (p.order == null) scope.launch { prove(proof("bench:${p.exercise}", p.exercise, if (p.hints == 0) 2 else 1)) }
        }
        state.value = Live(g, Look.of(g), undo.isNotEmpty(), redo.isNotEmpty(), next)
    }

    /** The next hint. The last one draws the solution, and then there is nothing to earn. */
    suspend fun hint() = guarded {
        val live = state.value ?: return@guarded
        val p = live.practice?.takeIf { !it.isDone && it.hints < SOLUTION } ?: return@guarded
        val next = p.copy(hints = p.hints + 1)
        if (next.hints < SOLUTION) { state.value = Live(live.game, live.look, live.canUndo, live.canRedo, next); return@guarded }
        undo.clear(); redo.clear()
        val g = Bench.solved(p.exercise)
        state.value = Live(g, Look.of(g), practice = next)
    }

    /** Back to the company. A mended network of a client is paid for. */
    suspend fun closeBench(): Entry? {
        var entry: Entry? = null
        guarded {
            val p = state.value?.practice ?: return@guarded
            var mine = own ?: return@guarded
            own = null; undo.clear(); redo.clear()
            if (p.order != null && (p.isDone || p.hints > 0)) {
                repeat(p.hints) { mine = rules.failed(mine, p.order).game }
                if (p.isDone) rules.paid(mine, p.order).let { t ->
                    if (t.isDone) { mine = t.game; entry = mine.events.log.lastOrNull { it.id == t.id }; prove(proof("order:${p.exercise}", p.exercise, 2)) } else t.why?.let { refusals.tryEmit(it) }
                }
            }
            show(rules.settle(Turn(mine)).game)
            tick(); save()
        }
        return entry
    }

    private fun proof(id: String, e: Exercise, points: Int) = Evidence("game:$id", Evidence.Mode.CAREER, setOf(Skill.DIAGNOSTICS, skillOf(e.field)), AppText.array(R.array.game_exercises)[e.ordinal], AppText.get(R.string.game_proof), points, now())

    /** A proof from another mode teaches in the company too. Words for the player, or null when nothing has changed. */
    suspend fun gain(e: Evidence): String? {
        if (e.mode == Evidence.Mode.CAREER || e.mode == Evidence.Mode.PROVIDER || refresh() == null) return null
        val field = if (e.mode == Evidence.Mode.LIE) (Field.entries.firstOrNull { f -> skillOf(f) in e.skills } ?: Field.PROTECTION) else Field.SERVICE
        var text: String? = null
        guarded {
            val g = company?.takeIf { !it.isOver && "gain:${e.id}" !in it.events.facts } ?: return@guarded
            put(g.copy(people = Staff.practise(g.people, field, 1), events = g.events.copy(facts = g.events.facts + "gain:${e.id}")))
            save()
            text = AppText.get(R.string.game_gain, AppText.array(R.array.game_fields)[field.ordinal])
        }
        return text
    }

    // ---------- a model ----------

    suspend fun arrive(s: Story, worker: Int?) = guarded {
        val g = company?.takeIf { !it.isOver } ?: return@guarded
        val t = rules.arrive(g, s, worker)
        put(t.game); save()
        if (t.isDone) tell(Turn(t.game, news = listOf(News(News.Kind.INCIDENT, listOf(s.title, s.text), false, t.id))))
    }
    /** The model has not managed: a story of the bank comes instead. */
    suspend fun aiFailed() = guarded { val g = company ?: return@guarded; put(g.copy(events = g.events.copy(aiWantedAt = null, nextAt = g.time))); tick(); save() }

    private suspend fun guarded(block: suspend () -> Unit) = withContext(NonCancellable + work) { lock.withLock { block() } }
    /** For tests: lets the write in progress finish and begins no other. */
    internal suspend fun hold() = lock.lock()

    companion object {
        const val SOLUTION = 2
        fun skillOf(f: Field): Skill = when (f) { Field.SWITCHING, Field.CABLES -> Skill.SWITCHING; Field.ROUTES -> Skill.ROUTING; Field.PROTECTION -> Skill.SECURITY; Field.SERVICE -> Skill.LEADING }

        @Volatile private var instance: Firm? = null
        fun shared(context: Context): Firm = instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } }
        private fun create(app: Context): Firm {
            AppText.init(app)
            val dao = NetOpsDatabase.getInstance(app).netOpsDao()
            return Firm(
                dao, schedule = { FirmReceiver.schedule(app, it) }, notify = FirmNotifications(app)::show, prove = { NetOpsRepository(dao, NetOpsEngines()).prove(it) },
                hasAi = { FirmWriter.config(app).isConfigured }, askAi = { FirmJobService.schedule(app) }
            )
        }
    }
}

package com.warfarellen.netops.arena.career

import android.content.Context
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.local.CareerGameEntity
import com.warfarellen.netops.arena.data.local.NetOpsDao
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.career.CareerCodec
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.Dept
import com.warfarellen.netops.arena.engine.career.answerExam
import com.warfarellen.netops.arena.engine.career.assign
import com.warfarellen.netops.arena.engine.career.buy
import com.warfarellen.netops.arena.engine.career.delegate
import com.warfarellen.netops.arena.engine.career.dismiss
import com.warfarellen.netops.arena.engine.career.hire
import com.warfarellen.netops.arena.engine.career.promote
import com.warfarellen.netops.arena.engine.career.rebuildBase
import com.warfarellen.netops.arena.engine.career.recruit
import com.warfarellen.netops.arena.engine.career.refuse
import com.warfarellen.netops.arena.engine.career.renew
import com.warfarellen.netops.arena.engine.career.sit
import com.warfarellen.netops.arena.engine.career.Director
import com.warfarellen.netops.arena.engine.career.Fault
import com.warfarellen.netops.arena.engine.career.FaultKind
import com.warfarellen.netops.arena.engine.career.Happening
import com.warfarellen.netops.arena.engine.career.Job
import com.warfarellen.netops.arena.engine.career.JobPlan
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Net
import com.warfarellen.netops.arena.engine.career.NetChange
import com.warfarellen.netops.arena.engine.career.Shown
import com.warfarellen.netops.arena.engine.career.Start
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.engine.career.Tick
import com.warfarellen.netops.arena.engine.career.Tool
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.TimeZone

/** What the screens show: the game itself, if there is one, and what earlier games left. */
data class CareerSave(
    val state: CareerState? = null,
    val bestChapter: Int = 0,
    val endings: Set<CareerStatus> = emptySet(),
    val gamesStarted: Int = 0
)

/**
 * The career game of this app. The database holds the only copy of it: the screen, the alarm and a restored backup
 * all go through [change], one at a time, so none of them can overwrite another.
 */
class CareerGame(
    private val dao: NetOpsDao,
    val engine: CareerEngine = CareerEngine(),
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: (Long) -> Long = { TimeZone.getDefault().getOffset(it).toLong() },
    /** Clock moment of the next thing that happens by itself, or null when nothing does. */
    private val schedule: (Long?) -> Unit = {},
    private val notify: (CareerState, List<Happening>) -> Unit = { _, _ -> },
    private val award: suspend (chapter: Int, solved: Int, total: Int) -> Unit = { _, _, _ -> },
    private val prove: suspend (Evidence) -> Unit = {},
    /** A model can be asked for incidents now. */
    private val hasAi: suspend () -> Boolean = { false },
    /** An incident is due and a model has to write it, see [CareerWriter]. */
    private val askAi: () -> Unit = {}
) {
    /** Decisions must be saved even when the player leaves the screen at once. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    /** Held while a model writes an incident, on the screen or in the background. */
    internal val writing = Mutex()

    /** Notifications are for the time when the game is not in front of the player. */
    @Volatile var isOnScreen = false

    /** Event the player asked to open from a notification. */
    val eventToOpen = MutableStateFlow<Int?>(null)

    val saved: Flow<CareerSave> = dao.observeCareer().distinctUntilChanged().map(::read).flowOn(Dispatchers.Default)

    private fun read(row: CareerGameEntity?): CareerSave = if (row == null) CareerSave() else CareerSave(
        CareerCodec.decode(row.stateJson), row.bestChapter,
        row.endingsCsv.split(',').mapNotNull { n -> CareerStatus.entries.firstOrNull { it.name == n } }.toSet(), row.gamesStarted
    )

    fun wallOf(state: CareerState, time: Long): Long = engine.wallOf(state, time)
    fun clock(): Long = now()

    suspend fun start(aiShare: Int = 0, from: Start = Start.TECH): Unit = guarded {
        val before = read(dao.getCareer())
        val wall = now()
        save(engine.tick(engine.start(wall, wall, zone(wall), aiShare, from), wall, zone(wall), aiShare > 0 && hasAi()), before.copy(bestChapter = before.bestChapter, gamesStarted = before.gamesStarted + 1))
    }

    /** Forgets the game, keeps the record. */
    suspend fun leave(): Unit = guarded {
        dao.getCareer()?.let { dao.upsertCareer(it.copy(stateJson = "", updatedAtMillis = now())) }
        schedule(null)
    }

    /** Brings the game up to date. */
    suspend fun refresh() = change { it }

    /** How many incidents of a hundred a model writes. */
    suspend fun setAiShare(percent: Int) = change { it.copy(aiShare = percent.coerceIn(0, 100)) }

    suspend fun freePlay() = change { engine.freePlay(it) }

    /** Entry of the journal with the outcome, or null when the event has gone in the meantime. */
    suspend fun decide(uid: Int, choice: Int): LogEntry? {
        var id: Int? = null
        val state = play { s ->
            id = s.nextId.takeIf { s.open.any { it.uid == uid } }
            engine.decide(s, uid, choice)
        }
        return state?.entry(id)
    }

    /** Does the work of an event on the map. The entry of the journal, or null when the map is not right yet. */
    suspend fun attempt(uid: Int, choice: Int, net: Net): LogEntry? {
        var id: Int? = null
        val state = play { s ->
            id = s.nextId
            engine.attempt(s, uid, choice, net)
        }
        return state?.takeIf { s -> s.open.none { it.uid == uid } }?.log?.lastOrNull { it.id >= (id ?: 0) && it.kind == LogEntry.Kind.DECISION }
    }

    /** One look through an instrument at the breakdown of the event [uid]. */
    suspend fun look(uid: Int, tool: Tool, from: String, to: String?) = play { engine.look(it, uid, tool, from, to) }

    /** Repairs what the player thinks is broken. The entry of the journal, or null when it was something else. */
    suspend fun repair(uid: Int, choice: Int, kind: FaultKind, at: String): LogEntry? {
        var id: Int? = null
        var found: Pair<Fault, Int>? = null
        val state = play { s ->
            id = s.nextId
            found = engine.fault(s, uid)?.let { f -> f to (s.open.firstOrNull { it.uid == uid }?.tries ?: 0) }
            engine.repair(s, uid, choice, kind, at)
        }
        val entry = state?.takeIf { s -> s.open.none { it.uid == uid } }?.log?.lastOrNull { it.id >= (id ?: 0) && it.kind == LogEntry.Kind.DECISION }
        if (entry != null) found?.let { (fault, tries) -> found(kind, entry, fault.checks, tries) }
        return entry
    }

    private suspend fun found(kind: FaultKind, entry: LogEntry, checks: Int, tries: Int) = prove(
        Evidence(
            "career:${now() / 1000}:${entry.id}", Evidence.Mode.CAREER, setOf(Skill.DIAGNOSTICS, skillOf(kind)), entry.title,
            AppText.get(if (tries == 0) R.string.proof_fault_clean else R.string.proof_fault, kind.fix, checks), Evidence.points(if (tries == 0) 2 else 1, isStrong = checks in 1..6 && tries == 0), now()
        )
    )

    private fun skillOf(kind: FaultKind): Skill = when (kind) {
        FaultKind.BAD_CABLE, FaultKind.DUPLEX, FaultKind.PORT_OFF, FaultKind.WRONG_VLAN -> Skill.SWITCHING
        FaultKind.ROGUE_DHCP, FaultKind.NO_LEASES, FaultKind.DNS -> Skill.SERVICES
        FaultKind.IP_CONFLICT -> Skill.ADDRESSING
        FaultKind.MTU, FaultKind.NO_ROUTE -> Skill.ROUTING
    }

    /** The person the player has gone to teach. */
    @Volatile var student: String? = null

    /** A proof from another mode counts in the company too. The entry of the journal, or null when it does not count now. */
    suspend fun gain(e: Evidence): LogEntry? {
        val (what, title) = when (e.mode) {
            Evidence.Mode.EXPLAIN -> CareerEngine.Gain.TAUGHT to R.string.career_gain_taught
            Evidence.Mode.LIE -> CareerEngine.Gain.CAUGHT to R.string.career_gain_caught
            Evidence.Mode.INTERVIEW -> CareerEngine.Gain.HIRED to R.string.career_gain_hired
            Evidence.Mode.CAREER, Evidence.Mode.PROVIDER -> return null
        }
        var id: Int? = null
        val state = play { s -> id = s.nextId.takeIf { engine.canGain(s, what, e.id) }; engine.gain(s, what, e.id, e.points, AppText.get(title, e.title), student) }
        if (what == CareerEngine.Gain.TAUGHT) student = null
        return state?.entry(id)
    }

    /** One setting of the map at once: a second cable, a tariff, a limit. */
    suspend fun tune(change: NetChange, title: String) = play { engine.tune(it, change, title) }

    /** Planned works on the map without any event. */
    suspend fun rebuild(net: Net, title: String) = play { engine.rebuild(it, net, title) }

    /** A look inside a device or a call to a provider; null when it cannot be done now. */
    suspend fun care(id: String, title: String): LogEntry? = step { engine.care(it, id, title) }

    /** Buys a new device in place of [id]. */
    suspend fun order(id: String, title: String): LogEntry? = step { engine.order(it, id, title) }

    suspend fun cure(title: String): LogEntry? = step { engine.cure(it, title) }

    suspend fun ask(who: String, choice: Int): LogEntry? = step { engine.ask(it, who, choice) }

    /** An hour of looking for work; false when nobody has answered. */
    suspend fun search(): Boolean {
        var before = 0
        return (play { s -> before = s.jobs.size; engine.search(s) }?.jobs?.size ?: 0) > before
    }

    suspend fun take(job: Int) = play { engine.take(it, job) }

    suspend fun giveUp(job: Int, title: String) = play { engine.giveUp(it, job, title) }

    /** Hands over the network of a client. The entry with the pay, or null when something is not right yet. */
    suspend fun finish(job: Int, net: Net): LogEntry? = closing(job) { engine.finish(it, job, net) }

    suspend fun answer(job: Int, isRight: Boolean) = play { engine.answer(it, job, isRight) }

    /** The entry with the pay for an advice. */
    suspend fun settle(job: Int): LogEntry? = closing(job) { engine.settle(it, job) }

    /** Pays for an examination; its questions are then in the state. */
    suspend fun sit(title: String) = play { engine.sit(it, title) }

    /** One answer of the examination. The entry with the result after the last one. */
    suspend fun answerExam(isRight: Boolean, title: String): LogEntry? {
        var id: Int? = null
        val state = play { s -> id = s.nextId.takeIf { s.exam != null }; engine.answerExam(s, isRight, title) }
        return state?.takeIf { it.exam == null }?.entry(id)
    }

    // The player as an owner, see FirmRules.kt.
    suspend fun buy(id: String, title: String) = play { engine.buy(it, id, title) }
    suspend fun renew(id: String, title: String) = play { engine.renew(it, id, title) }
    suspend fun rebuildBase(net: Net, title: String) = play { engine.rebuildBase(it, net, title) }
    suspend fun recruit(title: String) = play { engine.recruit(it, title) }
    suspend fun hire(id: String, dept: Dept, title: String) = play { engine.hire(it, id, dept, title) }
    suspend fun refuse(id: String) = play { engine.refuse(it, id) }
    suspend fun dismiss(id: String, title: String) = play { engine.dismiss(it, id, title) }
    suspend fun assign(id: String, dept: Dept?, title: String) = play { engine.assign(it, id, dept, title) }
    suspend fun promote(id: String, title: String) = play { engine.promote(it, id, title) }
    suspend fun delegate(job: Int, worker: String) = play { engine.delegate(it, job, worker) }

    private suspend fun closing(id: Int, op: (CareerState) -> Tick): LogEntry? {
        var entry: Int? = null
        var job: Job? = null
        val state = play { s -> entry = s.nextId; job = s.jobs.firstOrNull { it.id == id }; op(s) }
        return state?.takeIf { s -> s.jobs.none { it.id == id } }?.entry(entry)?.also { e -> job?.let { proven(it, e) } }
    }

    /** Clean work for a client is a proof of the skill it needed. */
    private suspend fun proven(job: Job, entry: LogEntry) {
        val plan = job.of
        if (entry.shown.none { it.note == Shown.Note.PRAISED }) return
        prove(Evidence(
            "career:job:${plan.id}", Evidence.Mode.CAREER, setOf(if (plan.kind == JobPlan.Kind.MAP) Skill.SWITCHING else Skill.of("${plan.topic} ${plan.title}".replace('_', ' ')).firstOrNull() ?: Skill.DIAGNOSTICS), entry.title,
            AppText.get(R.string.proof_job, job.client), Evidence.points(plan.level, isStrong = plan.kind == JobPlan.Kind.MAP && job.tries == 0), now()
        ))
    }

    private suspend fun step(op: (CareerState) -> Tick): LogEntry? {
        var id: Int? = null
        return play { s -> id = s.nextId; op(s) }?.let { s -> s.entry(id) ?: s.log.lastOrNull { it.event != null && it.event == id } }
    }

    suspend fun arrive(turn: Director.Turn, title: String, model: String, seconds: Int, refused: Int) = play { engine.arrive(it, turn, title, model, seconds, refused) }

    suspend fun aiFailed(error: String, model: String) = play { engine.aiFailed(it, error, model) }

    /** The entry of the journal with what the talk has changed, or null when it cannot count any more. */
    suspend fun finishTalk(who: String, talk: Talk, title: String): LogEntry? {
        var id: Int? = null
        val state = play { s -> id = s.nextId.takeIf { engine.canFinishTalk(s, who) }; engine.finishTalk(s, who, talk, title) }
        return state?.entry(id)
    }

    fun launch(block: suspend CareerGame.() -> Unit) { scope.launch { block() } }

    private suspend fun change(op: (CareerState) -> CareerState): CareerState? = play { Tick(op(it), emptyList()) }

    private suspend fun play(op: (CareerState) -> Tick): CareerState? {
        var result: CareerState? = null
        guarded {
            val record = read(dao.getCareer())
            val before = record.state ?: return@guarded
            val wall = now()
            val isDue = before.aiShare > 0 && engine.nextMoment(before)?.let { engine.wallOf(before, it) <= wall } == true
            val ticked = engine.tick(before, wall, zone(wall), isDue && hasAi())
            val done = op(ticked.state)
            result = done.state
            // A passing minute alone is not worth a write: the next reading counts it again.
            if (done.state.copy(time = before.time, lastWall = before.lastWall) == before) {
                plan(before)
                return@guarded
            }
            save(Tick(done.state, ticked.happenings + done.happenings), record)
        }
        return result
    }

    private suspend fun save(t: Tick, record: CareerSave) {
        val s = t.state
        val before = record.state
        dao.upsertCareer(
            CareerGameEntity(
                stateJson = CareerCodec.encode(s),
                bestChapter = maxOf(record.bestChapter, s.chapter),
                endingsCsv = (record.endings + s.status - CareerStatus.PLAYING).joinToString(",") { it.name },
                gamesStarted = record.gamesStarted,
                updatedAtMillis = now()
            )
        )
        plan(s)
        if (before != null && (s.chapter > before.chapter || s.isWon && !before.isWon)) {
            val entries = s.log.filter { it.kind == LogEntry.Kind.DECISION || it.kind == LogEntry.Kind.IGNORED }.takeLast(before.handled + 1)
            val solved = entries.count { it.kind == LogEntry.Kind.DECISION }
            award(before.chapter, solved, entries.size)
            prove(Evidence(
                "career:chapter:${before.chapter}", Evidence.Mode.CAREER, setOf(Skill.LEADING), AppText.get(R.string.career_xp_label, before.chapter),
                AppText.get(R.string.proof_chapter, solved, entries.size), Evidence.points(before.chapter, isStrong = solved == entries.size), now()
            ))
        }
        if (!isOnScreen && t.happenings.isNotEmpty()) notify(s, t.happenings)
    }

    private fun plan(s: CareerState) {
        schedule(engine.nextMoment(s)?.let { maxOf(wallOf(s, it), now() + 1000) })
        if (s.isRunning && s.aiWantedAt != null) askAi()
    }

    /** For tests: lets the write in progress finish and begins no other, so that the database can be closed. */
    internal suspend fun hold() = lock.lock()

    private suspend fun guarded(block: suspend () -> Unit) = withContext(NonCancellable + Dispatchers.Default) { lock.withLock { block() } }

    companion object {
        @Volatile private var instance: CareerGame? = null

        fun shared(context: Context): CareerGame = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(app: Context): CareerGame {
            AppText.init(app)
            val dao = NetOpsDatabase.getInstance(app).netOpsDao()
            val notifications = CareerNotifications(app)
            return CareerGame(
                dao,
                schedule = { CareerReceiver.schedule(app, it) },
                notify = notifications::show,
                award = { chapter, solved, total ->
                    NetOpsRepository(dao, NetOpsEngines()).awardLabXp(
                        app.getString(R.string.career_title), app.getString(R.string.career_xp_label, chapter), 0, solved, total, 0
                    )
                },
                prove = { NetOpsRepository(dao, NetOpsEngines()).prove(it) },
                hasAi = { CareerWriter.config(app).isConfigured },
                askAi = { CareerJobService.schedule(app) }
            )
        }
    }
}

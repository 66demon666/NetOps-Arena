package com.warfarellen.netops.arena.ui.career

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.RunningWithErrors
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.career.CareerNotifications
import com.warfarellen.netops.arena.career.CareerSave
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.Firm
import com.warfarellen.netops.arena.engine.career.Incident
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.OpenEvent
import com.warfarellen.netops.arena.engine.career.Pressure
import com.warfarellen.netops.arena.engine.career.Start
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.canSit
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MetricCell
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.work.AiWorkNotifications
import kotlinx.coroutines.delay

private const val MAIN = ""
private const val PEOPLE = "people"
private const val NETWORK = "network"
private const val DEBTS = "debts"
private const val JOURNAL = "journal"
private const val INCIDENTS = "incidents"
private const val EVENT = "event:"
private const val ENTRY = "entry:"
private const val WORK = "work:"
private const val TALK = "talk:"
private const val ASK = "ask:"
private const val REBUILD = "rebuild"
private const val JOBS = "jobs"
private const val JOB = "job:"
private const val BASE = "base"
private const val BASE_WIRE = "base_wire"
private const val TEAM = "team"
private const val ME = "me"
private const val EXAM = "exam"

/**
 * The career game: a new game, the main page of a running one, its events and lists, and the end. [onWrite] asks a model
 * for the incident the game waits for.
 */
@Composable
fun CareerScreen(game: CareerGame, talk: DialogController, onWrite: (CareerGame) -> Unit, hasModel: Boolean, onOpenMode: (Evidence.Mode) -> Unit = {}, onExit: () -> Unit) {
    val context = LocalContext.current
    val save by game.saved.collectAsStateWithLifecycle(initialValue = null)
    // Pages from the main one to the current one, separated by spaces.
    var path by rememberSaveable { mutableStateOf("") }
    val page = path.substringAfterLast(' ')
    var wall by remember { mutableLongStateOf(game.clock()) }
    var isResumed by remember { mutableStateOf(false) }
    var networkTab by rememberSaveable { mutableStateOf(0) }
    var newChapter by rememberSaveable { mutableStateOf(false) }
    val state = save?.state
    fun open(next: String) { path = "$path $next".trim() }
    val back = {
        newChapter = false
        if (page == MAIN) onExit() else path = path.substringBeforeLast(' ', "")
    }

    LifecycleResumeEffect(game) {
        game.isOnScreen = true
        isResumed = true
        onPauseOrDispose { game.isOnScreen = false; isResumed = false }
    }
    LaunchedEffect(isResumed, hasModel) {
        while (isResumed) {
            wall = game.clock()
            game.refresh()?.let { CareerNotifications(context).clear(it); if (it.aiWantedAt != null) onWrite(game) }
            delay(10_000)
        }
    }
    LaunchedEffect(Unit) {
        game.eventToOpen.collect { uid ->
            if (uid != null) { game.eventToOpen.value = null; newChapter = false; path = "$EVENT$uid" }
        }
    }
    BackHandler { back() }

    Column(Modifier.fillMaxSize().testTag("career_screen")) {
        ScreenTopBar(
            title = when (page) {
                PEOPLE -> stringResource(R.string.career_people)
                NETWORK -> stringResource(R.string.career_network)
                REBUILD -> stringResource(R.string.career_rebuild)
                BASE, BASE_WIRE -> stringResource(R.string.career_base)
                TEAM -> stringResource(R.string.career_team_page)
                ME -> stringResource(R.string.career_me)
                EXAM -> stringResource(R.string.career_exam)
                JOBS -> stringResource(R.string.career_jobs)
                "$JOB${page.substringAfter(JOB)}" -> stringResource(R.string.career_job)
                DEBTS -> stringResource(R.string.career_debts)
                JOURNAL -> stringResource(R.string.career_journal)
                INCIDENTS -> stringResource(R.string.career_incidents)
                "$ASK${page.substringAfter(ASK)}" -> stringResource(R.string.career_ask_title, state?.get(page.removePrefix(ASK))?.name.orEmpty())
                "$TALK${page.substringAfter(TALK)}" -> state?.get(page.removePrefix(TALK))?.name.orEmpty()
                else -> stringResource(R.string.career_title)
            },
            onBack = back,
            backTag = "career_back",
            applyStatusBarInsets = false,
            actions = {
                if (page == MAIN) AiModeButton(AiActivity.CAREER)
                if (state != null && page == MAIN) GameMenu(state, game)
            }
        )
        val s = save
        when {
            s == null -> Unit
            state == null -> StartPage(game, hasModel)
            page.startsWith(EVENT) -> EventPage(
                state, game, wall, uid = page.removePrefix(EVENT).toIntOrNull() ?: 0,
                onDecided = { entry, isNewChapter -> newChapter = isNewChapter; path = (path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}").trim() },
                onOpenEntry = { open("$ENTRY$it") }, onGone = { path = "" }, onWork = { open("$WORK$it") }, onTalk = if (hasModel) { { open("$TALK$it") } } else null
            )
            page.startsWith(WORK) -> page.removePrefix(WORK).split('.').mapNotNull { it.toIntOrNull() }.let { (uid, choice) ->
                val done = { entry: LogEntry -> path = "$ENTRY${entry.id}" }
                if (game.engine.fault(state, uid) != null) FaultPage(state, game, wall, uid, choice, done) else WorkPage(state, game, wall, uid, choice, done, onGone = { path = "" })
            }
            page == JOBS -> JobsPage(state, game, wall) { open("$JOB$it") }
            page.startsWith(JOB) -> JobPage(
                state, game, wall, page.removePrefix(JOB).toIntOrNull() ?: 0,
                onDone = { entry -> path = (path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}").trim() }, onGone = back
            )
            page == BASE -> BasePage(state, game) { open(BASE_WIRE) }
            page == BASE_WIRE -> BaseWirePage(state, game, back)
            page == TEAM -> TeamPage(state, game) { open(BASE) }
            page == ME -> MePage(state, game) { open(EXAM) }
            page == EXAM -> ExamPage(state, game, onDone = { entry -> path = (path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}").trim() }, onGone = back)
            page == REBUILD -> RebuildPage(state, game) { path = NETWORK }
            page.startsWith(ENTRY) -> state.entry(page.removePrefix(ENTRY).toIntOrNull())?.let { e ->
                EntryPage(state, e, if (newChapter) stringResource(R.string.career_new_chapter, chapterName(state.chapter)) else null, { open("$ENTRY$it") }, back)
            }
            page.startsWith(TALK) -> TalkPage(state, game, talk, page.removePrefix(TALK), onDone = { entry -> path = path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}"; path = path.trim() }, onLeave = back)
            page == PEOPLE -> PeoplePage(state, game, hasModel, onAsk = { open("$ASK$it") }, onMode = { mode, who -> game.student = who; onOpenMode(mode) }) { open("$TALK$it") }
            page.startsWith(ASK) -> AskPage(state, game, page.removePrefix(ASK), onDone = { entry -> path = (path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}").trim() })
            page == NETWORK -> NetworkPage(state, game, networkTab, { networkTab = it }, onRebuild = { open(REBUILD) }, onOpenEvent = { open("$EVENT$it") }, onOpenEntry = { open("$ENTRY$it") })
            page == DEBTS -> DebtsPage(state) { open("$ENTRY$it") }
            page == INCIDENTS -> IncidentsPage(state, game, hasModel, onOpenEntry = { open("$ENTRY$it") }, onOpenEvent = { open("$EVENT$it") })
            page == JOURNAL -> JournalPage(state) { open("$ENTRY$it") }
            state.status != CareerStatus.PLAYING && !state.isFreePlay -> EndPage(state, game) { open("$ENTRY$it") }
            else -> MainPage(state, game, wall, ::open)
        }
    }
}

@Composable
internal fun chapterName(chapter: Int): String = stringResource(
    when (chapter) { 0 -> R.string.career_chapter_0; 1 -> R.string.career_chapter_1; 2 -> R.string.career_chapter_2; 3 -> R.string.career_chapter_3; else -> R.string.career_chapter_4 }
)

@Composable
private fun GameMenu(state: CareerState, game: CareerGame) {
    var isOpen by remember { mutableStateOf(false) }
    var asksNew by remember { mutableStateOf(false) }
    val isOver = state.status != CareerStatus.PLAYING && !state.isFreePlay
    if (!isOver) {
        Box {
            IconButton(onClick = { isOpen = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.career_menu)) }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.career_new_game)) }, onClick = { isOpen = false; asksNew = true })
            }
        }
    }
    if (asksNew) AlertDialog(
        onDismissRequest = { asksNew = false },
        title = { Text(stringResource(R.string.career_new_title)) },
        text = { Text(stringResource(R.string.career_new_text)) },
        confirmButton = { TextButton(onClick = { asksNew = false; game.launch { leave() } }) { Text(stringResource(R.string.career_new_game)) } },
        dismissButton = { TextButton(onClick = { asksNew = false }) { Text(stringResource(R.string.career_cancel)) } }
    )
}

@Composable
private fun StartPage(game: CareerGame, hasModel: Boolean) {
    var aiShare by rememberSaveable { mutableStateOf(50) }
    var isStarting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var from by rememberSaveable { mutableStateOf(Start.TECH) }
    val begin = { isStarting = true; game.launch { start(aiShare, from) } }
    // The game begins whatever the answer is: without notifications the events still wait inside.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f).gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(stringResource(R.string.career_intro), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.career_intro_rules), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { SectionTitle(stringResource(R.string.career_from)) }
        items(Start.entries) { s ->
            PickCard(from == s, "career_from_${s.name.lowercase()}", { from = s }) {
                Text(stringResource(when (s) { Start.TECH -> R.string.career_from_tech; Start.PEOPLE -> R.string.career_from_people; Start.SAVER -> R.string.career_from_saver }), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.career_from_stats, s.money, s.tech, s.soft), style = MaterialTheme.typography.bodySmall)
            }
        }
        item { PlainCard { SourceSlider(aiShare, hasModel) { aiShare = it } } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        Button(
            onClick = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AiWorkNotifications(context).canPost) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else begin() },
            enabled = !isStarting, modifier = Modifier.weight(1f).testTag("career_start")
        ) { Text(stringResource(R.string.career_start)) }
    }
    }
}

/** Who invents the incidents: five positions from the model alone to the base alone. */
@Composable
internal fun SourceSlider(aiShare: Int, hasModel: Boolean, onChange: (Int) -> Unit) {
    val position = (4 - aiShare / 25).coerceIn(0, 4)
    val names = listOf(R.string.career_source_ai, R.string.career_source_more_ai, R.string.career_source_equal, R.string.career_source_more_base, R.string.career_source_base)
    val label = stringResource(R.string.career_source)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(names[position]), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Slider(
            value = position.toFloat(), onValueChange = { v -> (100 - Math.round(v) * 25).let { if (it != aiShare) onChange(it) } }, valueRange = 0f..4f, steps = 3,
            modifier = Modifier.fillMaxWidth().testTag("career_source").semantics { contentDescription = label }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(R.string.career_source_left, R.string.career_source_right).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(
            stringResource(if (hasModel) R.string.career_source_note else R.string.career_source_no_model), style = MaterialTheme.typography.bodySmall,
            color = if (hasModel || aiShare == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary
        )
    }
}

@Composable
private fun MainPage(state: CareerState, game: CareerGame, wall: Long, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(AiWorkNotifications(context).canPost) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canPost = it }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_main"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "events") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.career_events))
                if (state.open.isEmpty()) PlainCard {
                    Text(stringResource(R.string.career_quiet), style = MaterialTheme.typography.bodyMedium)
                } else ListGroup {
                    state.open.sortedBy { it.deadline }.forEachIndexed { i, e ->
                        if (i > 0) ListDivider()
                        val event = game.engine.event(state, e)
                        val isUrgent = event?.isUrgent == true
                        ListRow(
                            game.engine.text(state, event?.title.orEmpty(), e.who, e.uid),
                            subtitle = senderName(state, game, e) + " · " + deadlineText(state, game, e, wall),
                            icon = if (isUrgent) Icons.Rounded.PriorityHigh else Icons.Rounded.Schedule,
                            accent = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            tag = "career_event_$i", onClick = { onOpen("$EVENT${e.uid}") }
                        )
                    }
                }
            }
        }
        item(key = "jobs") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.career_jobs))
                ListGroup {
                    state.jobs.filter { it.isTaken && it.worker == null }.sortedBy { it.until }.forEach { j ->
                        ListRow(
                            j.title, subtitle = j.client + " · " + momentText(state, game, j.until, wall), icon = Icons.Rounded.Handyman,
                            accent = MaterialTheme.colorScheme.tertiary, tag = "career_taken_${j.id}", onClick = { onOpen("$JOB${j.id}") }
                        )
                        ListDivider()
                    }
                    ListRow(stringResource(R.string.career_board), subtitle = stringResource(R.string.career_board_sub, state.jobs.count { !it.isTaken }), icon = Icons.Rounded.Search, tag = "career_board", onClick = { onOpen(JOBS) })
                }
            }
        }
        item(key = "status") { StatusCard(state) }
        if (!state.hasContract) item(key = "growth") { GrowthCard(state, game) }
        item(key = "pressure") { PressureCard(remember(state) { game.engine.pressure(state) }) }
        item(key = "world") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.career_world))
                ListGroup {
                    ListRow(
                        stringResource(R.string.career_me), icon = Icons.Rounded.School, tag = "career_me_row", onClick = { onOpen(ME) },
                        accent = if (state.exam != null || game.engine.canSit(state)) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        subtitle = if (state.exam != null) stringResource(R.string.career_exam_going) else if (game.engine.canSit(state)) stringResource(R.string.career_exam_ready) else stringResource(R.string.career_me_sub, state["me"]?.get(Stat.TECH) ?: 0, state["me"]?.get(Stat.SOFT) ?: 0)
                    )
                    ListDivider()
                    ListRow(stringResource(R.string.career_people), subtitle = stringResource(R.string.career_people_sub), icon = Icons.Rounded.Groups, tag = "career_people", onClick = { onOpen(PEOPLE) })
                    ListDivider()
                    val firm = remember(state) { Firm(state) }
                    val owned = Firm.shop.filter { state.has(it.node.id) }
                    val idle = owned.count { !firm.works(it.node.id) }
                    ListRow(
                        stringResource(R.string.career_base), icon = Icons.Rounded.Dns, tag = "career_base_row",
                        subtitle = if (owned.isEmpty()) stringResource(R.string.career_base_sub_none) else stringResource(R.string.career_base_sub, owned.size - idle, owned.size),
                        accent = if (idle > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary, onClick = { onOpen(BASE) }
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.career_team_page), icon = Icons.Rounded.Badge, tag = "career_team_row",
                        subtitle = if (state.candidates.isNotEmpty()) stringResource(R.string.career_team_sub_wait, state.candidates.size) else stringResource(R.string.career_team_sub, state.of(EntityKind.STAFF).size), onClick = { onOpen(TEAM) }
                    )
                    ListDivider()
                    if (state.hasContract) {
                    val down = state.entities.count { !it.isUp } + state.infected.size
                    ListRow(
                        stringResource(R.string.career_network), icon = Icons.Rounded.Hub, tag = "career_network",
                        subtitle = if (down > 0) stringResource(R.string.career_network_down, down) else stringResource(R.string.career_network_sub),
                        accent = if (down > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, onClick = { onOpen(NETWORK) }
                    )
                    ListDivider()
                    }
                    ListRow(
                        stringResource(R.string.career_debts), icon = Icons.Rounded.RunningWithErrors, accent = MaterialTheme.colorScheme.tertiary, tag = "career_debts",
                        subtitle = if (state.debts.isEmpty()) stringResource(R.string.career_debts_none) else stringResource(R.string.career_debts_sub, state.debts.size),
                        onClick = { onOpen(DEBTS) }
                    )
                    ListDivider()
                    ListRow(
                        stringResource(R.string.career_journal), subtitle = stringResource(R.string.career_journal_sub, state.log.count { it.kind == LogEntry.Kind.DECISION }),
                        icon = Icons.Rounded.EventNote, tag = "career_journal", onClick = { onOpen(JOURNAL) }
                    )
                    ListDivider()
                    val byAi = state.incidents.count { it.source == Incident.Source.AI }
                    ListRow(
                        stringResource(R.string.career_incidents), subtitle = stringResource(R.string.career_incidents_sub, state.incidents.size, byAi),
                        icon = Icons.Rounded.History, tag = "career_incidents", onClick = { onOpen(INCIDENTS) }
                    )
                }
            }
        }
        if (!canPost && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) item(key = "notifications") {
            InfoNote(
                stringResource(R.string.career_no_notifications), icon = Icons.Rounded.NotificationsOff,
                trailing = { TextButton(onClick = { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.career_allow_notifications)) } }
            )
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatusCard(state: CareerState) = PlainCard {
    Text(chapterName(state.chapter), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        stringResource(if (state.isFreePlay) R.string.career_free else R.string.career_day, state.day),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val income = remember(state) { Firm(state).day.sumOf { it.second } }
        MetricCell(
            "${state.money}", stringResource(R.string.career_money) + "\n" + stringResource(R.string.career_income, income), Modifier.weight(1f),
            if (state.money < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        MetricCell("${state["me"]?.get(Stat.HOURS) ?: 0}", stringResource(R.string.career_hours_left), Modifier.weight(1f))
    }
    DayMoneyLines(state)
    Meter(stringResource(R.string.career_energy), state["me"]?.get(Stat.ENERGY) ?: 0)
    Meter(stringResource(R.string.career_reputation), state["city"]?.get(Stat.TRUST) ?: 0)
    state["boss"]?.let { Meter(stringResource(R.string.career_boss), it[Stat.TRUST]) }
    state["users"]?.let { Meter(stringResource(R.string.career_users), it[Stat.TRUST]) }
    state.teamTrust?.let { Meter(stringResource(R.string.career_team), it) }
    state.of(EntityKind.CLIENT).takeIf { it.isNotEmpty() }?.let { c -> Meter(stringResource(R.string.career_clients), c.sumOf { it[Stat.TRUST] } / c.size) }
}

/** Why trouble is more or less frequent now. Only what is true at this moment, nothing about what is coming. */
@Composable
private fun PressureCard(pressure: Pair<Int, List<Pair<Pressure, Int>>>) = PlainCard(Modifier.testTag("career_pressure")) {
    val (level, reasons) = pressure
    Text(stringResource(R.string.career_pressure), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Meter(stringResource(when { level < 30 -> R.string.career_pressure_low; level < 60 -> R.string.career_pressure_middle; else -> R.string.career_pressure_high }), level, isGoodWhenLow = true)
    Text(
        if (reasons.isEmpty()) stringResource(R.string.career_pressure_none)
        else stringResource(R.string.career_pressure_why, reasons.map { stringResource(pressureText(it.first)) }.joinToString(", ")),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun pressureText(p: Pressure): Int = when (p) {
    Pressure.DOWN -> R.string.career_pressure_down
    Pressure.TROUBLE -> R.string.career_pressure_trouble
    Pressure.INFECTED -> R.string.career_pressure_infected
    Pressure.WORN -> R.string.career_pressure_worn
    Pressure.OVERLOAD -> R.string.career_pressure_overload
    Pressure.DEBTS -> R.string.career_pressure_debts
    Pressure.BOSS -> R.string.career_pressure_boss
    Pressure.USERS -> R.string.career_pressure_users
    Pressure.TEAM -> R.string.career_pressure_team
    Pressure.MONEY -> R.string.career_pressure_money
    Pressure.TIRED -> R.string.career_pressure_tired
    Pressure.SILENCE -> R.string.career_pressure_silence
}

/** A number from 0 to 100; it turns red where the game may end because of it. */
@Composable
internal fun Meter(label: String, value: Int, isGoodWhenLow: Boolean = false) {
    val level = if (isGoodWhenLow) 100 - value else value
    val color: Color = when { level < 25 -> MaterialTheme.colorScheme.error; level < 45 -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.primary }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("$value", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = if (level < 25) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
        LinearProgressIndicator(progress = { value / 100f }, modifier = Modifier.fillMaxWidth(), color = color, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
    }
}

@Composable
internal fun senderName(state: CareerState, game: CareerGame, open: OpenEvent): String = game.engine.sender(state, open)?.name
    ?: stringResource(if (game.engine.event(state, open)?.from == "self") R.string.career_from_self else R.string.career_from_monitor)

@Composable
internal fun deadlineText(state: CareerState, game: CareerGame, open: OpenEvent, wall: Long): String = momentText(state, game, open.deadline, wall)

@Composable
internal fun momentText(state: CareerState, game: CareerGame, moment: Long, wall: Long): String {
    val end = remember(moment, state.lastWall, state.time) { game.wallOf(state, moment) }
    val left = (end - wall).coerceAtLeast(0)
    val format = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
    return when {
        left < CareerState.HOUR -> stringResource(R.string.career_minutes_left, (left / 60_000).toInt())
        android.text.format.DateUtils.isToday(end) -> stringResource(R.string.career_until, format.format(end))
        else -> stringResource(R.string.career_until_later, format.format(end), java.text.SimpleDateFormat("d MMMM", AppLanguage.current.locale).format(end))
    }
}

@Composable
private fun EndPage(state: CareerState, game: CareerGame, onOpenEntry: (Int) -> Unit) {
    val points = remember(state) { game.engine.turningPoints(state) }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_end"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard(accent = if (state.isLost) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) {
                Text(stringResource(endingTitle(state.status)), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(endingText(state.status)), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.career_end_stats, state.day, state.log.count { it.kind == LogEntry.Kind.DECISION }, state.log.count { it.kind == LogEntry.Kind.IGNORED }),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (points.isNotEmpty()) {
            item { SectionTitle(stringResource(if (state.isLost) R.string.career_end_led else R.string.career_end_cost)) }
            items(points, key = { it.id }) { e -> EntryCard(e) { onOpenEntry(e.id) } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isWon) Button(onClick = { game.launch { freePlay() } }, modifier = Modifier.fillMaxWidth().testTag("career_free")) { Text(stringResource(R.string.career_free_play)) }
                OutlinedButton(onClick = { game.launch { leave() } }, modifier = Modifier.fillMaxWidth().testTag("career_again")) { Text(stringResource(R.string.career_new_game)) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

internal fun endingTitle(status: CareerStatus): Int = when (status) {
    CareerStatus.FIRED -> R.string.career_end_fired
    CareerStatus.REVOLT -> R.string.career_end_revolt
    CareerStatus.BANKRUPT -> R.string.career_end_bankrupt
    CareerStatus.BURNOUT -> R.string.career_end_burnout
    CareerStatus.ALONE -> R.string.career_end_alone
    CareerStatus.FORGOTTEN -> R.string.career_end_forgotten
    CareerStatus.FREE -> R.string.career_end_free
    CareerStatus.WON, CareerStatus.PLAYING -> R.string.career_end_won
}

private fun endingText(status: CareerStatus): Int = when (status) {
    CareerStatus.FIRED -> R.string.career_end_fired_text
    CareerStatus.REVOLT -> R.string.career_end_revolt_text
    CareerStatus.BANKRUPT -> R.string.career_end_bankrupt_text
    CareerStatus.BURNOUT -> R.string.career_end_burnout_text
    CareerStatus.ALONE -> R.string.career_end_alone_text
    CareerStatus.FORGOTTEN -> R.string.career_end_forgotten_text
    CareerStatus.FREE -> R.string.career_end_free_text
    CareerStatus.WON, CareerStatus.PLAYING -> R.string.career_end_won_text
}

/** The way into the game from Practice. */
@Composable
fun CareerCard(game: CareerGame, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val save by game.saved.collectAsStateWithLifecycle(initialValue = CareerSave())
    val s = save.state
    val isRunning = s != null && (s.status == CareerStatus.PLAYING || s.isFreePlay)
    ListGroup(modifier) {
        ListRow(
            stringResource(R.string.career_title),
            subtitle = when {
                s == null -> stringResource(R.string.career_card_new)
                !isRunning -> stringResource(endingTitle(s.status))
                s.open.isEmpty() -> chapterName(s.chapter) + ". " + stringResource(R.string.career_card_quiet)
                else -> chapterName(s.chapter) + ". " + stringResource(R.string.career_card_waiting, s.open.size)
            },
            icon = Icons.Rounded.Groups,
            accent = if (isRunning && s!!.open.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            tag = "open_career", onClick = onOpen
        )
    }
}

/** "Management" in the profile: how the player does as a head, apart from the technical rating. */
@Composable
fun CareerProfileCard(game: CareerGame) {
    val save by game.saved.collectAsStateWithLifecycle(initialValue = CareerSave())
    PlainCard(Modifier.testTag("profile_career")) {
        Text(stringResource(R.string.career_profile_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (save.gamesStarted == 0) {
            Text(stringResource(R.string.career_profile_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@PlainCard
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCell(chapterName(save.bestChapter), stringResource(R.string.career_profile_best), Modifier.weight(2f))
            MetricCell("${save.gamesStarted}", stringResource(R.string.career_profile_games), Modifier.weight(1f))
        }
        save.state?.let { s ->
            Meter(stringResource(R.string.career_profile_soft), s["me"]?.get(Stat.SOFT) ?: 0)
            Meter(stringResource(R.string.career_profile_tech), s["me"]?.get(Stat.TECH) ?: 0)
            val decided = s.log.count { it.kind == LogEntry.Kind.DECISION }
            val all = decided + s.log.count { it.kind == LogEntry.Kind.IGNORED }
            if (all > 0) Meter(stringResource(R.string.career_profile_answered), decided * 100 / all)
        }
        Text(stringResource(R.string.career_profile_endings, save.endings.size, CareerStatus.entries.size - 1), style = MaterialTheme.typography.bodyMedium)
        if (save.endings.isNotEmpty()) Text(
            save.endings.map { stringResource(endingTitle(it)) }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

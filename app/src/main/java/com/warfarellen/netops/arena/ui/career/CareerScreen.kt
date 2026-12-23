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
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.RunningWithErrors
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.career.CareerNotifications
import com.warfarellen.netops.arena.career.CareerSave
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.OpenEvent
import com.warfarellen.netops.arena.engine.career.Pace
import com.warfarellen.netops.arena.engine.career.PauseReason
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MetricCell
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.work.AiWorkNotifications
import kotlinx.coroutines.delay

private const val MAIN = ""
private const val PEOPLE = "people"
private const val NETWORK = "network"
private const val DEBTS = "debts"
private const val JOURNAL = "journal"
private const val EVENT = "event:"
private const val ENTRY = "entry:"
private const val WORK = "work:"
private const val TALK = "talk:"
private const val REBUILD = "rebuild"

/** The career game: a new game, the main page of a running one, its events and lists, and the end. */
@Composable
fun CareerScreen(game: CareerGame, ai: CareerAiController, hasModel: Boolean, onExit: () -> Unit) {
    val context = LocalContext.current
    val save by game.saved.collectAsStateWithLifecycle(initialValue = null)
    // Pages from the main one to the current one, separated by spaces.
    var path by rememberSaveable { mutableStateOf("") }
    val page = path.substringAfterLast(' ')
    var wall by remember { mutableLongStateOf(game.clock()) }
    var isResumed by remember { mutableStateOf(false) }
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
            game.refresh(isSeen = true)?.let { CareerNotifications(context).clear(it); if (hasModel) ai.direct(game, it) }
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
                DEBTS -> stringResource(R.string.career_debts)
                JOURNAL -> stringResource(R.string.career_journal)
                "$TALK${page.substringAfter(TALK)}" -> state?.get(page.removePrefix(TALK))?.name.orEmpty()
                else -> stringResource(R.string.career_title)
            },
            onBack = back,
            backTag = "career_back",
            applyStatusBarInsets = false,
            actions = {
                if (page == MAIN) AiModeButton(AiActivity.CAREER)
                if (state != null && page == MAIN) GameMenu(state, game, hasModel)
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
                WorkPage(state, game, wall, uid, choice, onDone = { entry -> path = "$ENTRY${entry.id}" }, onGone = { path = "" })
            }
            page == REBUILD -> RebuildPage(state, game) { path = NETWORK }
            page.startsWith(ENTRY) -> state.entry(page.removePrefix(ENTRY).toIntOrNull())?.let { e ->
                EntryPage(state, e, if (newChapter) stringResource(R.string.career_new_chapter, chapterName(state.chapter)) else null, { open("$ENTRY$it") }, back)
            }
            page.startsWith(TALK) -> TalkPage(state, game, ai, page.removePrefix(TALK), onDone = { entry -> path = path.substringBeforeLast(' ', "") + " $ENTRY${entry.id}"; path = path.trim() }, onLeave = back)
            page == PEOPLE -> PeoplePage(state, game, hasModel) { open("$TALK$it") }
            page == NETWORK -> NetworkPage(state) { open(REBUILD) }
            page == DEBTS -> DebtsPage(state) { open("$ENTRY$it") }
            page == JOURNAL -> JournalPage(state) { open("$ENTRY$it") }
            state.status != CareerStatus.PLAYING && !state.isFreePlay -> EndPage(state, game) { open("$ENTRY$it") }
            else -> MainPage(state, game, wall, ai, ::open)
        }
    }
}

@Composable
internal fun chapterName(chapter: Int): String = stringResource(
    when (chapter) { 1 -> R.string.career_chapter_1; 2 -> R.string.career_chapter_2; 3 -> R.string.career_chapter_3; else -> R.string.career_chapter_4 }
)

@Composable
private fun paceName(pace: Pace): String = stringResource(
    when (pace) { Pace.CALM -> R.string.career_pace_calm; Pace.NORMAL -> R.string.career_pace_normal; Pace.FLOOD -> R.string.career_pace_flood }
)

@Composable
private fun GameMenu(state: CareerState, game: CareerGame, hasModel: Boolean) {
    var isOpen by remember { mutableStateOf(false) }
    var asksNew by remember { mutableStateOf(false) }
    val isOver = state.status != CareerStatus.PLAYING && !state.isFreePlay
    if (!isOver) {
        IconButton(onClick = { game.launch { setPaused(state.paused == null) } }, modifier = Modifier.testTag("career_pause")) {
            if (state.paused == null) Icon(Icons.Rounded.Pause, stringResource(R.string.career_pause))
            else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.career_resume))
        }
        Box {
            IconButton(onClick = { isOpen = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.career_menu)) }
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                Pace.entries.forEach { p ->
                    DropdownMenuItem(
                        text = { Text(paceName(p), fontWeight = if (p == state.pace) FontWeight.Bold else null) },
                        onClick = { isOpen = false; game.launch { setPace(p) } }
                    )
                }
                if (hasModel || state.isDirected) DropdownMenuItem(
                    text = { Text(stringResource(if (state.isDirected) R.string.career_ai_off else R.string.career_ai_on)) },
                    onClick = { isOpen = false; game.launch { setDirected(!state.isDirected) } }, modifier = Modifier.testTag("career_ai_toggle")
                )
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
    var isDirected by rememberSaveable { mutableStateOf(true) }
    var pace by rememberSaveable { mutableStateOf(Pace.NORMAL) }
    var from by rememberSaveable { mutableIntStateOf(9) }
    var to by rememberSaveable { mutableIntStateOf(21) }
    var isStarting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val begin = { isStarting = true; game.launch { start(pace, from, to, isDirected && hasModel) } }
    // The game begins whatever the answer is: without notifications the events still wait inside.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    val hours = (0..24).toList()
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(stringResource(R.string.career_intro), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.career_intro_rules), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            PlainCard {
                FilterDropdown(stringResource(R.string.career_pace), Pace.entries.map { paceName(it) }, pace.ordinal, { pace = Pace.entries[it] }, tag = "career_pace")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val starts = hours.filter { it <= 24 - MIN_HOURS }
                    FilterDropdown(stringResource(R.string.career_from), starts.map { stringResource(R.string.career_hour, it) }, starts.indexOf(from), { from = starts[it]; to = maxOf(to, from + MIN_HOURS) })
                    val ends = hours.filter { it >= from + MIN_HOURS }
                    FilterDropdown(stringResource(R.string.career_to), ends.map { stringResource(R.string.career_hour, it) }, ends.indexOf(to), { to = ends[it] })
                }
                Text(stringResource(R.string.career_hours_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.career_ai), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(if (hasModel) R.string.career_ai_note else R.string.career_ai_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val label = stringResource(R.string.career_ai)
                    Switch(checked = isDirected && hasModel, onCheckedChange = { isDirected = it }, enabled = hasModel, modifier = Modifier.semantics { contentDescription = label })
                }
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AiWorkNotifications(context).canPost) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else begin()
                    },
                    enabled = !isStarting,
                    modifier = Modifier.fillMaxWidth().testTag("career_start")
                ) { Text(stringResource(R.string.career_start)) }
            }
        }
    }
}

/** A shorter day would turn into several game days within an evening. */
private const val MIN_HOURS = 4

@Composable
private fun MainPage(state: CareerState, game: CareerGame, wall: Long, ai: CareerAiController, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(AiWorkNotifications(context).canPost) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canPost = it }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_main"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.paused != null) item(key = "paused") {
            InfoNote(
                stringResource(if (state.paused == PauseReason.AWAY) R.string.career_away else R.string.career_paused), icon = Icons.Rounded.PauseCircle,
                trailing = { TextButton(onClick = { game.launch { setPaused(false) } }, modifier = Modifier.testTag("career_resume")) { Text(stringResource(R.string.career_resume)) } }
            )
        }
        item(key = "director") {
            val busy by ai.ui.collectAsStateWithLifecycle()
            if (state.isDirected && busy.directorError != null) InfoNote(
                stringResource(R.string.career_ai_failed, busy.directorError.orEmpty()), accent = MaterialTheme.colorScheme.error,
                trailing = { TextButton(onClick = { ai.direct(game, state, isRetry = true) }) { Text(stringResource(R.string.career_ai_retry)) } }
            )
        }
        item(key = "events") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.career_events))
                if (state.open.isEmpty()) PlainCard {
                    val now = remember(wall) { java.util.Calendar.getInstance().apply { timeInMillis = wall }.get(java.util.Calendar.HOUR_OF_DAY) }
                    val isNight = now < state.fromHour || now >= state.toHour
                    Text(
                        if (isNight) stringResource(R.string.career_quiet_night, state.fromHour) else stringResource(R.string.career_quiet),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (state.paused == null) OutlinedButton(onClick = { game.launch { skip() } }, modifier = Modifier.testTag("career_skip")) { Text(stringResource(R.string.career_skip)) }
                } else ListGroup {
                    state.open.sortedBy { it.deadline }.forEachIndexed { i, e ->
                        if (i > 0) ListDivider()
                        val event = game.engine.event(state, e)
                        val isUrgent = event?.isUrgent == true
                        ListRow(
                            game.engine.text(state, event?.title.orEmpty(), e.who),
                            subtitle = senderName(state, game, e) + " · " + deadlineText(state, game, e, wall),
                            icon = if (isUrgent) Icons.Rounded.PriorityHigh else Icons.Rounded.Schedule,
                            accent = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            tag = "career_event_$i", onClick = { onOpen("$EVENT${e.uid}") }
                        )
                    }
                }
            }
        }
        item(key = "status") { StatusCard(state) }
        item(key = "world") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.career_world))
                ListGroup {
                    ListRow(stringResource(R.string.career_people), subtitle = stringResource(R.string.career_people_sub), icon = Icons.Rounded.Groups, tag = "career_people", onClick = { onOpen(PEOPLE) })
                    ListDivider()
                    val down = state.entities.count { !it.isUp }
                    ListRow(
                        stringResource(R.string.career_network), icon = Icons.Rounded.Hub, tag = "career_network",
                        subtitle = if (down > 0) stringResource(R.string.career_network_down, down) else stringResource(R.string.career_network_sub),
                        accent = if (down > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, onClick = { onOpen(NETWORK) }
                    )
                    ListDivider()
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
    Text(stringResource(R.string.career_chapter, state.chapter, chapterName(state.chapter)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        stringResource(if (state.isFreePlay) R.string.career_free else R.string.career_day, state.day),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val income = state["company"]?.get(Stat.INCOME) ?: 0
        MetricCell(
            "${state.money}", stringResource(R.string.career_money) + "\n" + stringResource(R.string.career_income, income), Modifier.weight(1f),
            if (state.money < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        MetricCell("${state["me"]?.get(Stat.HOURS) ?: 0}", stringResource(R.string.career_hours_left), Modifier.weight(1f))
    }
    Meter(stringResource(R.string.career_energy), state["me"]?.get(Stat.ENERGY) ?: 0)
    Meter(stringResource(R.string.career_boss), state["boss"]?.get(Stat.TRUST) ?: 0)
    Meter(stringResource(R.string.career_users), state["users"]?.get(Stat.TRUST) ?: 0)
    state.teamTrust?.let { Meter(stringResource(R.string.career_team), it) }
    state.of(EntityKind.CLIENT).takeIf { it.isNotEmpty() }?.let { c -> Meter(stringResource(R.string.career_clients), c.sumOf { it[Stat.TRUST] } / c.size) }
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
internal fun deadlineText(state: CareerState, game: CareerGame, open: OpenEvent, wall: Long): String {
    val end = remember(open, state.lastWall, state.time) { game.wallOf(state, open.deadline) }
    val left = (end - wall).coerceAtLeast(0)
    val format = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
    return when {
        state.paused != null -> (open.deadline - state.time).coerceAtLeast(0).let { stringResource(R.string.career_time_left, (it / CareerState.HOUR).toInt(), (it % CareerState.HOUR / 60_000).toInt()) }
        left < CareerState.HOUR -> stringResource(R.string.career_minutes_left, (left / 60_000).toInt())
        android.text.format.DateUtils.isToday(end) -> stringResource(R.string.career_until, format.format(end))
        else -> stringResource(R.string.career_until_later, format.format(end), java.text.SimpleDateFormat("d MMMM", java.util.Locale.getDefault()).format(end))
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
                if (state.status == CareerStatus.WON) Button(onClick = { game.launch { freePlay() } }, modifier = Modifier.fillMaxWidth().testTag("career_free")) { Text(stringResource(R.string.career_free_play)) }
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
    CareerStatus.WON, CareerStatus.PLAYING -> R.string.career_end_won
}

private fun endingText(status: CareerStatus): Int = when (status) {
    CareerStatus.FIRED -> R.string.career_end_fired_text
    CareerStatus.REVOLT -> R.string.career_end_revolt_text
    CareerStatus.BANKRUPT -> R.string.career_end_bankrupt_text
    CareerStatus.BURNOUT -> R.string.career_end_burnout_text
    CareerStatus.ALONE -> R.string.career_end_alone_text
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
                s.paused != null -> chapterName(s.chapter) + ". " + stringResource(R.string.career_card_paused)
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

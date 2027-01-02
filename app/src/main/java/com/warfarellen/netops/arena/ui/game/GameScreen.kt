package com.warfarellen.netops.arena.ui.game

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.FirmNotifications
import com.warfarellen.netops.arena.game.FirmWriter
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.conductor.Bench
import com.warfarellen.netops.arena.game.conductor.News
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MetricCell
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.work.AiWorkNotifications
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A line that appears over the screen for a few seconds. */
private class Note(val title: String, val text: String, val tone: Tone)

/** The whole game "My company". */
@Composable
fun GameScreen(firm: Firm, talk: DialogController, isAppDark: Boolean, hasAi: Boolean, onOpenMode: (String) -> Unit, onOpenAiSettings: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { GamePrefs(context) }
    var style by remember { mutableStateOf(prefs.style) }
    val live by firm.live.collectAsStateWithLifecycle()
    val isRead by firm.isRead.collectAsStateWithLifecycle()
    val desk = rememberSaveable(saver = Desk.Saver) { Desk() }
    val canvas = rememberSaveable(saver = Camera.Saver) { Camera() }
    val city = rememberSaveable(saver = Camera.Saver) { Camera() }
    val bench = remember(live?.practice?.exercise) { Camera() }
    val notes = remember { mutableStateListOf<Note>() }
    val owner = LocalLifecycleOwner.current
    val links = CompanyLinks(talk, hasAi, onOpenMode, style, { style = it; prefs.style = it }, onOpenAiSettings)

    LifecycleResumeEffect(firm) { firm.isOnScreen = true; FirmNotifications(context).clear(); onPauseOrDispose { firm.isOnScreen = false } }
    LaunchedEffect(firm) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { firm.run() } }
    LaunchedEffect(firm, hasAi, live?.game?.events?.aiWantedAt) { if (hasAi && live?.game?.events?.aiWantedAt != null) firm.async { FirmWriter.shared(context).write() } }
    LaunchedEffect(firm) {
        launch { firm.refused.collect { notes.clear(); notes += Note("", Words.of(it), Tone.WARN) } }
        launch { firm.news.collect { l -> firm.live.value?.let { x -> l.filter { it.kind != News.Kind.STEP && (it.kind != News.Kind.DAY || l.size == 1) }.forEach { n -> Words.of(x.game, n)?.let { (a, b) -> notes += Note(a, b, if (n.isUrgent) Tone.BAD else Tone.ACCENT) } } } } }
        launch { firm.toOpen.collect { id -> if (id != null) { firm.toOpen.value = null; if (firm.live.value?.practice != null) firm.closeBench(); desk.go(Page.Kind.EVENT, id) } } }
    }
    LaunchedEffect(notes.size) { if (notes.isNotEmpty()) { delay(if (notes.size > 2) 2200 else 4200); notes.removeAt(0) } }
    LaunchedEffect(live?.game?.scheme, live?.game?.plant) { live?.let { desk.tidy(it.game) } }
    val leaveBench = { firm.async { val p = live?.practice; val e = closeBench(); desk.pick = null; if (p?.order != null) { if (e != null) notes += Note(Words.fill(live!!.game, e.title), Words.fill(live!!.game, e.result), Tone.GOOD); desk.go(Page.Kind.ORDERS) } } }
    val back: () -> Unit = { val x = live; if (x?.practice != null) { if (desk.sheet != null || desk.pick != null) desk.back(x.game) else leaveBench() } else if (x == null || x.game.isOver || !desk.back(x.game)) onExit() }
    BackHandler(onBack = back)

    GameTheme(style, isAppDark) {
        Box(Modifier.fillMaxSize().ground(skin).testTag("game_screen")) {
            val x = live
            when {
                !isRead -> Unit
                x == null -> StartPage(firm, onExit)
                x.game.isOver -> OverPage(firm, x, onExit)
                x.practice != null -> {
                    Column(Modifier.fillMaxSize()) {
                        Bar(Words.exercises[x.practice.exercise.ordinal], stringResource(if (x.practice.order == null) R.string.game_bench_title else R.string.game_bench_order), null, back)
                        BenchPanel(firm, x, leaveBench)
                        LogicTab(firm, x, desk, bench, Modifier.weight(1f))
                        Push(stringResource(R.string.game_add_block), Modifier.fillMaxWidth().padding(8.dp).testTag("game_add"), PushKind.QUIET) { desk.sheet = Sheet.Blocks(desk.pick?.let { p -> if (p.kind == Pick.Kind.DEVICE) p.id else x.game.scheme.block(p.id)?.device }) }
                    }
                    Sheets(firm, x, desk)
                }
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        Header(firm, x, desk, back)
                        x.game.learning.step?.takeIf { !x.game.learning.isSilent && desk.tab != Tab.COMPANY }?.let { step ->
                            Row(Modifier.fillMaxWidth().background(skin.pick).clickable(role = Role.Button) { desk.sheet = Sheet.Step() }.testTag("game_step").heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                                Text("→", style = skin.text(16, FontWeight.Bold, skin.onPick)); Text(Words.of(step), Modifier.weight(1f), style = skin.text(14, FontWeight.Bold, skin.onPick)); Text("›", style = skin.text(18, color = skin.onPick))
                            }
                        }
                        when (desk.tab) {
                            Tab.LOGIC -> LogicTab(firm, x, desk, canvas, Modifier.weight(1f))
                            Tab.PHYSICS -> PhysicsTab(firm, x, desk, city, Modifier.weight(1f))
                            Tab.COMPANY -> CompanyTab(firm, x, desk, links, Modifier.weight(1f))
                        }
                        Tabs(x, desk)
                    }
                    Sheets(firm, x, desk)
                }
            }
            notes.firstOrNull()?.let { n ->
                Panel(Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp, vertical = 64.dp).testTag("game_note").semantics { liveRegion = LiveRegionMode.Polite }, n.tone, { notes.remove(n) }) { if (n.title.isNotEmpty()) Text(n.title, style = skin.text(14, FontWeight.Bold)); if (n.text.isNotEmpty()) Small(n.text, tone = Tone.PLAIN) }
            }
        }
    }
}

@Composable
private fun Bar(title: String, sub: String, value: String?, onBack: () -> Unit, valueTone: Tone = Tone.ACCENT, subValue: String? = null, onValue: () -> Unit = {}) {
    val s = skin
    val name = stringResource(R.string.game_back)
    Row(Modifier.fillMaxWidth().background(s.bar).border(0.5.dp, s.line).padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = name, onClick = onBack).testTag("game_back").padding(horizontal = 14.dp), Alignment.Center) { Text("‹", style = s.text(26, FontWeight.Bold)) }
        Column(Modifier.weight(1f)) { Text(title, style = s.text(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(sub, style = s.text(12, color = s.sub), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (value != null) Column(Modifier.clickable(role = Role.Button, onClick = onValue).testTag("game_purse").heightIn(min = 48.dp).padding(horizontal = 8.dp), Arrangement.Center, Alignment.End) { Text(value, style = s.text(16, FontWeight.Bold, s.of(valueTone))); if (subValue != null) Text(subValue, style = s.text(12, color = s.sub)) }
    }
}

@Composable
private fun Header(firm: Firm, live: Live, desk: Desk, onBack: () -> Unit) {
    val g = live.game
    // Money runs with the clock between the saves.
    var wall by remember { mutableLongStateOf(firm.clock()) }
    LaunchedEffect(firm) { while (true) { wall = firm.clock(); delay(1000) } }
    val since = (wall - g.wall).coerceIn(0, Clock.HOUR)
    val money = g.economy.money + live.rate * since / Clock.DAY
    val title = when { desk.tab == Tab.COMPANY -> stringResource(titleOf(desk.page)); else -> stringResource(R.string.game_title) }
    val sub = stringResource(R.string.game_sub, g.day, Words.clock(g.time + since), if (g.economy.clients.isEmpty()) stringResource(R.string.game_sub_start) else stringResource(R.string.game_sub_subs, g.economy.subscribers))
    Bar(title, sub, Words.money(money), onBack, if (money < 0) Tone.BAD else Tone.ACCENT, stringResource(R.string.game_a_day, Words.signed(live.left))) { desk.go(Page.Kind.MONEY) }
}

/** Three views of one network and the main action of the open one. */
@Composable
private fun Tabs(live: Live, desk: Desk) {
    val s = skin; val g = live.game
    Row(Modifier.fillMaxWidth().background(s.bar).border(0.5.dp, s.line).padding(6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Tab.entries.forEach { t ->
            val isOn = t == desk.tab
            val count = if (t == Tab.COMPANY) g.events.open.size + g.people.candidates.size + (if (Exam.isReady(g.people)) 1 else 0) else 0
            Box(Modifier.weight(1f).heightIn(min = 52.dp).background(if (isOn) s.pick else s.bar, s.shape).clickable(role = Role.Tab) { desk.turnTo(t, g) }.testTag("game_tab_${t.name}"), Alignment.Center) {
                Text(stringResource(listOf(R.string.game_tab_logic, R.string.game_tab_physics, R.string.game_tab_company)[t.ordinal]), style = s.text(13, FontWeight.Bold, if (isOn) s.onPick else s.sub), textAlign = TextAlign.Center)
                if (count > 0) Text("$count", Modifier.align(Alignment.TopEnd).padding(2.dp).background(s.bad, androidx.compose.foundation.shape.CircleShape).padding(horizontal = 6.dp, vertical = 1.dp), style = s.text(12, FontWeight.Bold, s.card))
            }
        }
        when (desk.tab) {
            Tab.LOGIC -> Push(stringResource(R.string.game_add_short), Modifier.testTag("game_add")) { desk.sheet = Sheet.Blocks(desk.pick?.let { p -> if (p.kind == Pick.Kind.DEVICE) p.id else if (p.kind == Pick.Kind.BLOCK) g.scheme.block(p.id)?.device else null }) }
            Tab.PHYSICS -> Push(stringResource(R.string.game_buy_short), Modifier.testTag("game_buy")) { desk.sheet = Sheet.Shop }
            Tab.COMPANY -> Push(stringResource(R.string.game_day, g.day), Modifier.testTag("game_day")) { desk.go(Page.Kind.DAY) }
        }
    }
}

/** The task of the bench: what is to be reached, hints, and the way out. */
@Composable
private fun BenchPanel(firm: Firm, live: Live, onLeave: () -> Unit) {
    val p = live.practice ?: return
    var isShort by rememberSaveable(p.exercise) { mutableStateOf(false) }
    Panel(Modifier.padding(8.dp).testTag("game_bench_panel"), if (p.isDone) Tone.GOOD else null, { isShort = !isShort }) {
        if (!isShort && !p.isDone) Body(Words.exercisesAbout[p.exercise.ordinal])
        Bench.check(live.game).forEach { (goal, ok) -> Small((if (ok) "✓ " else "○ ") + Words.goals[goal.ordinal], tone = if (ok) Tone.GOOD else Tone.PLAIN) }
        if (p.hints > 0 && !p.isDone) Body(if (p.hints >= Firm.SOLUTION) stringResource(R.string.game_bench_solution) else Words.exercisesHint[p.exercise.ordinal].split("|").let { it[(p.hints - 1).coerceAtMost(it.lastIndex)].trim() }, Modifier.testTag("game_hint"), Tone.ACCENT)
        if (p.isDone) Body(if (p.order != null) stringResource(R.string.game_bench_mended) else if (p.worth > 0) stringResource(R.string.game_bench_done, p.worth) else stringResource(R.string.game_bench_done_again), tone = Tone.GOOD)
        if (p.isDone || p.hints >= Firm.SOLUTION) Push(stringResource(if (p.order != null && p.isDone) R.string.game_order_hand_over else R.string.game_bench_finish), Modifier.fillMaxWidth().testTag("game_bench_finish"), onClick = onLeave)
        else if (!isShort) Push(stringResource(if (p.hints == Firm.SOLUTION - 1) R.string.game_bench_show else R.string.game_bench_hint), Modifier.fillMaxWidth().testTag("game_bench_hint"), PushKind.QUIET) { firm.async { hint() } }
    }
}

@Composable
private fun StartPage(firm: Firm, onExit: () -> Unit) {
    val context = LocalContext.current
    var isStarting by remember { mutableStateOf(false) }
    val begin = { isStarting = true; firm.async { start() } }
    // The game begins whatever the answer is: without notifications the events still wait inside.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    Column(Modifier.fillMaxSize()) {
        Bar(stringResource(R.string.game_title), stringResource(R.string.game_start_sub), null, onExit)
        Pages(Modifier.weight(1f), "game_start_page") {
            listOf(R.string.game_start_1 to R.string.game_start_1_text, R.string.game_start_2 to R.string.game_start_2_text, R.string.game_start_3 to R.string.game_start_3_text, R.string.game_start_4 to R.string.game_start_4_text).forEach { (a, b) -> item { Panel { Title(stringResource(a)); Body(stringResource(b)) } } }
        }
        Push(stringResource(R.string.game_start), Modifier.fillMaxWidth().padding(12.dp).testTag("game_start"), isEnabled = !isStarting) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AiWorkNotifications(context).canPost) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else begin() }
    }
}

@Composable
private fun OverPage(firm: Firm, live: Live, onExit: () -> Unit) {
    val g = live.game
    Column(Modifier.fillMaxSize()) {
        Bar(stringResource(R.string.game_title), stringResource(R.string.game_over), null, onExit)
        Pages(Modifier.weight(1f), "game_over") {
            item { Panel(tone = Tone.BAD) { Title(stringResource(R.string.game_over)); Body(stringResource(R.string.game_over_text)) } }
            item { Panel { Fact(stringResource(R.string.game_over_days), "${g.day}"); Fact(stringResource(R.string.game_over_subs), Words.number((g.economy.history.maxOfOrNull { it.income } ?: 0.0))); Fact(stringResource(R.string.game_loan), Words.money(g.economy.loan)) } }
        }
        Push(stringResource(R.string.game_new), Modifier.fillMaxWidth().padding(12.dp).testTag("game_again")) { firm.async { start() } }
    }
}

// ---------- outside the game ----------

/** The row of the game in "Practice". */
@Composable
fun GameCard(firm: Firm, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    LaunchedEffect(firm) { firm.refresh() }
    val live by firm.live.collectAsStateWithLifecycle()
    val g = live?.takeIf { it.practice == null }?.game
    ListGroup(modifier) {
        ListRow(
            stringResource(R.string.game_title),
            subtitle = when { g == null -> stringResource(R.string.game_card_new); g.isOver -> stringResource(R.string.game_over); g.events.open.isNotEmpty() -> stringResource(R.string.game_card_waits, g.day, g.events.open.size); else -> stringResource(R.string.game_card_day, g.day, g.economy.subscribers) },
            icon = Icons.Rounded.Groups, accent = if (g?.events?.open?.isNotEmpty() == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, tag = "open_career", onClick = onOpen
        )
    }
}

/** The company in the profile. */
@Composable
fun GameProfileCard(firm: Firm) {
    LaunchedEffect(firm) { firm.refresh() }
    val live by firm.live.collectAsStateWithLifecycle()
    val g = live?.takeIf { it.practice == null }?.game
    PlainCard(Modifier.testTag("profile_career")) {
        Text(stringResource(R.string.game_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (g == null) { Text(stringResource(R.string.game_card_new), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); return@PlainCard }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            MetricCell("${g.day}", stringResource(R.string.game_profile_days), Modifier.weight(1f)); MetricCell("${g.economy.subscribers}", stringResource(R.string.game_profile_subs), Modifier.weight(1f)); MetricCell("${g.people.techs.size}", stringResource(R.string.game_profile_techs), Modifier.weight(1f))
        }
        Text(Words.grades[g.people.grade], style = MaterialTheme.typography.bodyMedium)
    }
}

package com.warfarellen.netops.arena.ui.provider

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.Dest
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Floor
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Level
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import com.warfarellen.netops.arena.provider.Practice
import com.warfarellen.netops.arena.provider.ProviderGame
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.LoadingPage
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What lies over the lower part of a page. */
internal sealed interface Panel {
    /** New points and other networks. */
    data object Build : Panel
    /** Only an address: it opens the page of research. */
    data object ResearchTree : Panel
    data object MoneyFlow : Panel
    /** What to put into a rack, at this unit when one has been touched. */
    data class AddDevice(val unit: Int = 0) : Panel
    /** Everything that fits into a device, or only its boards. */
    data class Offers(val device: Int, val type: BlockType? = null) : Panel
    /** A bought block that waits for its place. */
    data class Place(val device: Int, val type: BlockType) : Panel
    /** A socket of a block that has been touched. */
    data class OfOutlet(val end: End) : Panel
    /** A line inside a device. */
    data class OfInner(val wire: Int) : Panel
    data class OfGear(val place: Int, val id: Int) : Panel
    /** Which module goes into a fast port. */
    data class OfModules(val a: End, val b: End) : Panel
    /** How to join two points; [path] are the crossings a finger went through. */
    data class Lay(val a: Int, val b: Int, val path: List<Int> = emptyList()) : Panel
    data class OfStreet(val street: Int) : Panel
    /** A node of a big object, and the sockets of a wall with the node a cable should come from. */
    data class OfNode(val id: Int) : Panel
    data class OfRun(val place: Int, val outlet: Int, val node: Int? = null) : Panel
    /** A cabinet that waits for a cell of the plan. */
    data class NewCloset(val place: Int) : Panel
    data class OfJob(val id: Int) : Panel
    data class OfBlock(val id: Int) : Panel
    data class OfDevice(val id: Int) : Panel
    data class OfWire(val id: Int) : Panel
    /** A port of a board in the rack. */
    data class OfPort(val port: End) : Panel
    /** Where a cable from this end can go. */
    data class Connect(val end: End) : Panel
    /** A floor, a street, a row or a room, and a home there. */
    data class OfZone(val place: Int, val zone: Int, val block: Int?, val home: Int?) : Panel
    data class OfPlace(val id: Int) : Panel
    /** Another network, with the point the cable should come to when it is already chosen. */
    data class OfPeer(val peer: Peer, val place: Int? = null) : Panel
    /** A flow is looked up again every second: its figures change, its ends do not. */
    data class OfFlow(val traffic: Traffic, val from: Int?, val to: Int?, val dest: Dest) : Panel
    data class OfIll(val key: String) : Panel
}

/** Sections of the game. */
private enum class Section(val title: Int, val icon: ImageVector, val tag: String) {
    NET(R.string.provider_section_net, Icons.Rounded.Hub, "provider_net"),
    PEOPLE(R.string.provider_section_people, Icons.Rounded.Groups, "provider_people"),
    TASKS(R.string.provider_section_tasks, Icons.AutoMirrored.Rounded.Assignment, "provider_tasks"),
    GROWTH(R.string.provider_section_growth, Icons.Rounded.Science, "provider_growth")
}

/** The game "Own provider": the map, a point with its rack, the inside of a device and its queues. */
@Composable
internal fun ProviderScreen(game: ProviderGame, ai: ProviderAiState, hasAi: Boolean, onAsk: (String) -> Unit, onExit: () -> Unit, camera: Camera = rememberSaveable(saver = Camera.Saver) { Camera() }) {
    val owner = LocalLifecycleOwner.current
    // Seconds are counted only while the player looks at the network.
    LaunchedEffect(game, owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { game.run() } }
    val live = game.live.collectAsStateWithLifecycle().value ?: return LoadingPage()
    ProviderContent(game, live, ai, hasAi, onAsk, onExit, camera)
}

@Composable
private fun ProviderContent(game: ProviderGame, live: Live, ai: ProviderAiState, hasAi: Boolean, onAsk: (String) -> Unit, onExit: () -> Unit, camera: Camera) {
    val w = live.world
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val snack = remember { SnackbarHostState() }
    val practice = live.practice
    var section by rememberSaveable { mutableStateOf(Section.NET) }
    var viewKey by rememberSaveable { mutableStateOf(View.City.key) }
    // A finished job takes its point away while the player still looks into it.
    val view = View.of(viewKey).alive(w)
    // A task about people lets the player go to them and back.
    val isCompany = practice?.lesson?.level == Level.COMPANY
    val isNet = section == Section.NET || practice != null && !(isCompany && section == Section.PEOPLE)
    var panel by remember { mutableStateOf<Panel?>(null) }
    /** The card of the map from which a channel or a contract is being led. */
    var from by remember { mutableStateOf<End?>(null) }
    var count by remember { mutableStateOf(0) }
    var layer by rememberSaveable { mutableStateOf(CityLayer.CABLES) }
    var walk by remember { mutableStateOf<Walk?>(null) }
    val away by game.away.collectAsStateWithLifecycle()
    val ills = remember(live) { if (practice == null) Ill.all(live) else emptyList() }
    // "All is well" is not said while somebody loses something.
    val step = if (practice == null) firstStep(w)?.takeIf { !it.isDone || ills.isEmpty() } else null
    // Once everything is joined the guide only waits, and nothing is held back any more.
    val task = step?.takeIf { !it.isDone }
    camera.turnTo(if (practice == null) "c" else "l${practice.number}")
    // The first contract is signed on the layer where other networks are.
    LaunchedEffect(task?.peer) { if (task?.peer != null) layer = CityLayer.JOINTS }

    fun say(text: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(text, duration = SnackbarDuration.Short) } }
    LaunchedEffect(game) { game.problems.collect { snack.currentSnackbarData?.dismiss(); launch { snack.showSnackbar(res.getString(problemText(it))) } } }
    LaunchedEffect(game) { game.news.collect { n -> newsText(n)?.let { text -> launch { snack.showSnackbar(text, duration = SnackbarDuration.Short) } } } }

    /** Opens another page. What was marked on the old one means nothing there. */
    fun open(v: View, next: Panel? = null) {
        section = Section.NET
        from = null
        walk = null
        count = 0
        viewKey = v.key
        panel = next
    }
    fun show(next: Panel?) {
        if (next == Panel.ResearchTree) { if (practice == null) { panel = null; section = Section.GROWTH } } else { walk = null; panel = next }
    }
    fun close() { panel = null; from = null }
    // The network may have changed since this frame was drawn: what has just been built is looked for in the newest one.
    fun look(block: Int, next: Panel?) { game.live.value?.world?.block(block)?.let { open(View.of(it), next) } }
    fun atRack(end: End, next: Panel) { game.live.value?.world?.block(end.block)?.let { open(View.Point(it.place), next) } }
    fun lesson(number: Int) { scope.launch { game.openLesson(number); game.live.value?.let { now -> now.practice?.let { p ->
        layer = CityLayer.CABLES
        open(startOf(p, now.world))
        if (p.lesson.level == Level.COMPANY) section = Section.PEOPLE
    } } } }
    fun leaveLesson() { scope.launch { game.closeLesson(); open(View.City); section = Section.TASKS } }
    /** Joins two cards of the map: two own points by a channel along the streets of [path], a point and a stranger by a contract. */
    fun joinCards(a: End, b: End, path: List<Int>) {
        from = null
        val places = listOfNotNull(Board.placeOf(a), Board.placeOf(b))
        val peer = Board.peerOf(a) ?: Board.peerOf(b)
        if (places.size == 2) show(Panel.Lay(places[0], places[1], path)) else if (peer != null) show(Panel.OfPeer(peer, places.firstOrNull()))
    }
    fun find(p: Panel.OfFlow): FlowResult? = Walk(p.traffic, p.dest, p.from, p.to).find(live)
    fun addDevice(place: Int, size: Chassis, unit: Int) {
        scope.launch { val t = game.edit { Provider.addDevice(it, place, size, unit) }; if (t?.problem == null) open(View.Point(place)) }
    }
    /** Shows where a loss happens: the queue itself, or its place together with the ways out. */
    fun showIll(t: Ill) { if (t.view == View.City) layer = CityLayer.CABLES; open(t.view, if (t.view is View.Queue || t.view == view) null else Panel.OfIll(t.key)) }
    /** Leads a packet of this flow through a device, at once to the place where it dies. */
    fun follow(f: FlowResult, device: Int) {
        open(View.Inside(device))
        walk = Walk(f).copy(at = stops(live, device, f).indexOfFirst { it.step.reason != null }.coerceAtLeast(0))
    }
    val actions = PanelActions(
        edit = { op -> game.launch(op) }, addDevice = ::addDevice,
        stamp = { i -> view.place(w)?.let { place -> close(); game.launch { now -> now.blueprints.getOrNull(i)?.let { Provider.stamp(now, it, place) } ?: Turn(now) } } },
        open = { open(it) }, panel = ::show, showBlock = { look(it, Panel.OfBlock(it)) }, look = { look(it, panel) }, showPlace = { open(View.Object(it)) }, channel = { a, b -> layer = CityLayer.CABLES; open(View.City, Panel.Lay(a, b)) },
        save = { id, name -> game.launch { Provider.save(it, id, name) }; say(res.getString(R.string.provider_scheme_saved, name)) },
        trace = { f -> show(Panel.OfFlow(f.flow.traffic, f.flow.from, f.flow.to, f.flow.dest)) }, close = ::close,
        lead = { atRack(it, Panel.Connect(it)) }, join = { a, b ->
            // With one module that fits there is nothing to choose.
            if (Provider.modules(w, a, b).count { it.second == null } > 1) show(Panel.OfModules(a, b)) else { close(); val n = count; game.launch { Provider.join(it, a, b, count = n) } }
        }, showPort = { atRack(it, Panel.OfPort(it)) },
        showLine = { people, line ->
            w.block(people)?.let { b ->
                val place = w.place(b.place)
                val home = place?.let { Plan(w, it).home(b, line) }
                if (place != null) open(View.Object(Floor.root(w, place.id)?.id ?: place.id), home?.let { Panel.OfZone(place.id, it.zone, people, it.homes.first) })
            }
        }, lesson = ::lesson, only = practice?.lesson?.takeIf { it.level == Level.DEVICE }?.blocks, isOwn = practice == null, count = count, setCount = { count = it }, people = { close(); section = Section.PEOPLE }
    )
    /** Opens what the guide asks for, without looking for it on the page. */
    fun go(s: Step) = when {
        s.peer != null -> { layer = CityLayer.JOINTS; open(View.City, Panel.OfPeer(s.peer)) }
        s.isCase -> open(s.view, Panel.AddDevice())
        s.from != null -> open(s.view, Panel.Connect(s.from))
        else -> open(s.view)
    }

    // A task about a device keeps its rack one step aside and not above; the others have all levels below their own.
    val up = when {
        practice == null -> view.up(w)
        practice.lesson.level == Level.DEVICE -> when (view) { is View.Queue -> View.Inside(view.id); is View.Point -> View.Inside(practice.lesson.device(w)); else -> null }
        view == startOf(practice, w) -> null
        else -> view.up(w)
    }
    fun back() {
        when { walk != null -> walk = null; panel != null || from != null -> close(); !isNet -> section = Section.NET; up != null -> open(up); practice != null -> leaveLesson(); else -> onExit() }
    }
    BackHandler(enabled = walk != null || panel != null || from != null || !isNet || up != null || practice != null) { back() }

    // What the panel is about may have gone: a removed block, a finished job, a healed loss.
    val shown = when (val p = panel) {
        is Panel.OfBlock -> p.takeIf { w.block(p.id) != null }
        is Panel.Offers -> p.takeIf { w.device(p.device) != null && view is View.Inside }
        is Panel.OfDevice -> p.takeIf { w.device(p.id) != null }
        is Panel.OfWire -> p.takeIf { w.wires.any { it.id == p.id } }
        is Panel.OfPort -> p.takeIf { w.block(p.port.block) != null && view is View.Point }
        is Panel.Connect -> p.takeIf { w.block(p.end.block) != null && view is View.Point }
        is Panel.AddDevice, is Panel.OfModules -> p.takeIf { view is View.Point }
        is Panel.Place -> p.takeIf { view is View.Inside && w.device(p.device) != null }
        is Panel.OfOutlet -> p.takeIf { view is View.Inside && w.block(p.end.block) != null }
        is Panel.OfInner -> p.takeIf { w.wires.any { it.id == p.wire } }
        is Panel.OfGear -> p.takeIf { w.place(p.place)?.gear?.any { it.id == p.id } == true }
        is Panel.Lay, is Panel.OfStreet -> p.takeIf { view == View.City }
        is Panel.OfNode -> p.takeIf { w.place(p.id) != null && view is View.Object }
        is Panel.OfRun, is Panel.NewCloset -> p.takeIf { view is View.Object }
        is Panel.OfJob -> p.takeIf { w.company.jobs.any { it.id == p.id } }
        is Panel.OfZone -> p.takeIf { w.place(p.place) != null && view is View.Object }
        is Panel.OfPlace -> p.takeIf { w.place(p.id) != null }
        is Panel.OfFlow -> p.takeIf { find(p) != null }
        is Panel.OfIll -> p.takeIf { ills.any { it.key == p.key } }
        else -> p
    }
    val body: @Composable ColumnScope.() -> Unit = {
        if (walk != null && view is View.Inside) WalkPanel(live, view.id, walk) { walk = it }
        else if (shown != null) PanelBody(game, live, shown, view, task, actions, camera, ::find, ills, ::showIll, ::follow)
    }
    val isOpen = walk != null && view is View.Inside || shown != null

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).testTag("provider_screen")) {
        val isWide = maxWidth > maxHeight
        val panelHeight = maxHeight * 0.5f
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Header(
                    live, view, isNet, section, onBack = { if (walk != null || panel != null) { walk = null; close() }; if (!isNet) section = Section.NET else if (up != null) open(up) else if (practice != null) leaveLesson() else onExit() },
                    onMoney = { show(Panel.MoneyFlow) }, onPoints = { close(); section = Section.GROWTH }, onUndo = { scope.launch { game.undo() } }, onRedo = { scope.launch { game.redo() } },
                    onMore = when (view) { is View.Object -> { { show(Panel.OfPlace(view.id)) } }; is View.Point -> { { show(Panel.OfPlace(view.id)) } }; is View.Inside -> { { show(Panel.OfDevice(view.id)) } }; else -> null }.takeIf { practice == null },
                    onWalk = (view as? View.Inside)?.let { v -> Walk.all(live, v.id).firstOrNull()?.let { f -> { panel = null; walk = Walk(f) } } }
                )
                if (isNet && practice == null) Notices(live, step, view, from, onCancel = { from = null }, onGo = ::go)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !isNet && section == Section.TASKS -> Page("provider_tasks_page") {
                            OrderList(live, actions) { o: Order ->
                                scope.launch {
                                    val t = game.edit { if (o.hall != null) Provider.plant(it, o.id, orderTitle(o)) else Provider.take(it, o.id, orderTitle(o), 0f, 260f) }
                                    if (t != null && t.problem == null) t.world.orders.firstOrNull { it.id == o.id }?.place?.let { open(View.Object(it)) }
                                }
                            }
                            if (hasAi) { AskOrder(ai, onAsk); AiModeButton(AiActivity.PROVIDER) }
                            Lessons(game.passed(), actions)
                        }
                        !isNet && section == Section.PEOPLE -> Page("provider_people_page") { CompanyPage(live, actions) }
                        !isNet -> Page("provider_growth_page") { Growth(live, actions) }
                        view is View.City -> Map(game, live, camera, layer, { close(); layer = it }, from, shown, task, actions, onFrom = { from = it; if (it != null) panel = null }, onJoin = ::joinCards)
                        view is View.Object -> w.place(view.id)?.let { p -> ObjectPage(live, p, choose(w, p, shown), shown, actions, Modifier.fillMaxSize()) }
                        view is View.Point -> w.place(view.id)?.let { p -> RackPage(live, p, choose(w, p, shown), shown, task?.takeIf { it.view == view }, actions, Modifier.fillMaxSize()) }
                        view is View.Inside -> w.device(view.id)?.let { d -> DevicePage(live, d, walk, shown, actions, Modifier.fillMaxSize()) }
                        view is View.Queue -> QueuePage(live, view.id, view.ref, actions, 0.dp, Modifier.fillMaxSize())
                    }
                }
                // News take their own line: over the page they would hide the buttons under them.
                SnackbarHost(snack, Modifier.padding(horizontal = 8.dp))
                if (isOpen && !isWide) PanelBox(Modifier.fillMaxWidth().heightIn(max = panelHeight), body)
                else if (practice != null) LessonSheet(live, practice, Modifier.heightIn(max = panelHeight),
                    onHint = { close(); scope.launch { game.hint() } }, onAgain = { lesson(practice.number) }, onNext = { lesson(practice.number + 1) },
                    hasPath = practice.lesson.level == Level.DEVICE,
                    onPath = { practice.lesson.trouble(live.report)?.let { f -> follow(f, practice.lesson.device(w)) } ?: say(res.getString(R.string.provider_walk_none)) },
                    other = when (practice.lesson.level) { Level.DEVICE -> if (view is View.Point) R.string.provider_open_inside else R.string.provider_lesson_rack; Level.COMPANY -> if (isNet) R.string.provider_section_people else R.string.provider_section_net; else -> null },
                    onOther = { if (isCompany) { close(); section = if (isNet) Section.PEOPLE else Section.NET } else open(if (view is View.Point) View.Inside(practice.lesson.device(w)) else View.Point(w.places.first().id)) })
                else if (isNet && task == null && from == null && ills.any { it.isOn(w, view) }) IllCard(live, ills.first { it.isOn(w, view) }, actions)
                if (practice == null && (!isOpen || isWide) && (!isNet || view is View.City)) Tabs(live, if (isNet) Section.NET else section, step == null) { s -> if (s == Section.NET && isNet) open(View.City) else { close(); section = s } }
            }
            if (isOpen && isWide) PanelBox(Modifier.fillMaxHeight().width(380.dp), body)
        }
    }

    // The answer may change a lot, so nothing else is done until it is given.
    if (practice == null) w.company.decision?.let { DecisionDialog(live, it, actions) }
    away?.let { a ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { game.away.value = null }, title = { Text(stringResource(R.string.provider_away_title)) },
            text = { Text(stringResource(R.string.provider_away_text, stringResource(R.string.provider_away_time, (a.seconds / 3600).toInt(), (a.seconds % 3600 / 60).toInt()), credits(a.money))) },
            confirmButton = { Button(onClick = { game.away.value = null }) { Text(stringResource(R.string.provider_done)) } }
        )
    }
}

/** Where a task begins. */
private fun startOf(p: Practice, w: World): View = when (p.lesson.level) {
    Level.DEVICE -> View.Inside(p.lesson.device(w))
    Level.RACK -> View.Point(w.places.first().id)
    Level.BUILDING -> View.Object(w.places.first().id)
    Level.CITY, Level.COMPANY -> View.City
}

private fun newsText(n: News): String? = when (n.kind) {
    News.Kind.ORDER_DONE -> n.order?.let { AppText.get(R.string.provider_news_order, orderTitle(it), short(it.money)) }
    News.Kind.FIXED -> n.reason?.let { AppText.get(R.string.provider_news_fixed, AppText.get(reasonTitle(it))) }
    News.Kind.LEAVING -> AppText.get(R.string.provider_news_leaving, n.reason?.let { AppText.get(reasonTitle(it)) } ?: "")
    News.Kind.BROKE -> AppText.get(R.string.provider_news_broke)
    News.Kind.SESSION_CLOSED -> AppText.get(R.string.provider_news_session_closed)
    News.Kind.EVENT_OVER -> n.event?.let { AppText.get(R.string.provider_event_over, AppText.get(eventTitle(it.kind))) }
    // An event stands in the line under the header from the warning to its end.
    News.Kind.EVENT -> null
    News.Kind.JOB_DONE -> n.job?.let { AppText.get(R.string.provider_news_job, AppText.get(when (it.kind) { JobKind.CHANNEL, JobKind.RUN -> R.string.provider_done_cable; JobKind.TIDY -> R.string.provider_done_tidy; JobKind.CUT -> R.string.provider_done_cut; JobKind.CORD -> R.string.provider_done_cord; JobKind.SPLICE -> R.string.provider_done_splice })) }
    News.Kind.QUIT -> AppText.get(R.string.provider_news_quit, workerName(n.block))
    // The question itself is on the screen.
    News.Kind.DECISION -> null
    News.Kind.TORN -> AppText.get(R.string.provider_news_torn)
    News.Kind.KEPT -> AppText.get(R.string.provider_news_kept, credits(n.sum))
    News.Kind.BROKEN -> AppText.get(R.string.provider_news_broken, credits(n.sum))
}

@Composable
private fun PanelBox(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(modifier.testTag("provider_panel"), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp, shadowElevation = 8.dp) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun Page(tag: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun PanelBody(
    game: ProviderGame, live: Live, panel: Panel, view: View, task: Step?, act: PanelActions, camera: Camera, find: (Panel.OfFlow) -> FlowResult?, ills: List<Ill>, onShow: (Ill) -> Unit, onFollow: (FlowResult, Int) -> Unit
) {
    val w = live.world
    val scope = rememberCoroutineScope()
    when (panel) {
        Panel.Build -> {
            val name = stringResource(R.string.provider_new_place)
            CityBuildPanel(live, act) { kind ->
                scope.launch {
                    val title = AppText.get(placeTitle(kind))
                    val t = game.edit { Provider.openPlace(it, kind, String.format(name, title, it.places.size + 1), camera.x + camera.width / 2 / camera.zoom - 110, camera.y + camera.height * 0.3f / camera.zoom) }
                    if (t != null && t.problem == null) { act.close(); camera.fit(Board(t.world).bounds(), Camera.READABLE) }
                }
            }
        }
        Panel.ResearchTree -> Unit
        Panel.MoneyFlow -> MoneyPanel(live, act) { city -> act.panel(null); scope.launch { game.newCity(city) } }
        is Panel.AddDevice -> w.place(view.place(w) ?: 0)?.let { AddDevicePanel(live, it, panel.unit, task, act) }
        is Panel.Offers -> OffersPanel(live, panel, act)
        is Panel.Place -> PlacePanelOf(live, panel, act)
        is Panel.OfOutlet -> OutletPanel(live, panel.end, act)
        is Panel.OfInner -> w.wires.firstOrNull { it.id == panel.wire }?.let { InnerPanel(live, it, act) }
        is Panel.OfGear -> GearPanel(live, panel.place, panel.id, act)
        is Panel.OfModules -> ModulesPanel(live, panel.a, panel.b, act)
        is Panel.Lay -> LayPanel(live, panel, act)
        is Panel.OfStreet -> StreetPanel(live, panel.street, act)
        is Panel.OfNode -> NodePanel(live, panel.id, act)
        is Panel.OfRun -> RunPanel(live, panel, act)
        is Panel.NewCloset -> ClosetPanel(act)
        is Panel.OfJob -> JobPanel(live, panel.id, act)
        is Panel.OfBlock -> w.block(panel.id)?.let { BlockPanel(live, it, act) }
        is Panel.OfDevice -> DevicePanel(live, panel.id, act)
        is Panel.OfWire -> w.wires.firstOrNull { it.id == panel.id }?.let { WirePanel(live, it, act) }
        is Panel.OfPort -> PortPanel(live, panel.port, act)
        is Panel.Connect -> ConnectPanel(live, panel.end, act)
        is Panel.OfZone -> w.place(panel.place)?.let { ZonePanel(live, it, panel.zone, panel.block, panel.home, act) }
        is Panel.OfPlace -> w.place(panel.id)?.let { PlacePanel(live, it, act) }
        is Panel.OfPeer -> PeerPanel(live, panel.peer, panel.place, act)
        is Panel.OfFlow -> find(panel)?.let { TracePanel(live, it, act) }
        is Panel.OfIll -> ills.firstOrNull { it.key == panel.key }?.let { i -> IllPanel(live, i, act, { onShow(i) }) { i.trouble?.let { t -> w.block(t.block)?.device?.let { d -> t.flow?.let { onFollow(it, d) } } } } }
    }
}

/** The map of the city: own points, other networks and the lines between them. */
@Composable
private fun Map(game: ProviderGame, live: Live, camera: Camera, layer: CityLayer, onLayer: (CityLayer) -> Unit, from: End?, shown: Panel?, task: Step?, act: PanelActions, onFrom: (End?) -> Unit, onJoin: (End, End, List<Int>) -> Unit) {
    val w = live.world
    val board = remember(w.blocks, w.wires, w.devices, w.places, w.cuts, w.ducts, layer) { Board(w, layer) }
    val marks = Marks(
        card = when (shown) { is Panel.OfPlace -> "p${shown.id}"; is Panel.OfPeer -> shown.peer.name; else -> null }, wire = (shown as? Panel.OfWire)?.id,
        hint = if (task == null) null else task.peer?.name ?: (task.view as? View.Point)?.let { "p${it.id}" }, faults = live.faults, from = from
    )
    val onTap: (Hit) -> Unit = { hit ->
        when (hit) {
            is Hit.OnSpot -> if (from != null && from != hit.spot.end && fits(board, from, hit.spot.end)) onJoin(from, hit.spot.end, emptyList()) else onFrom(hit.spot.end.takeIf { it != from })
            is Hit.OnNode -> {
                // While a line is being led, the whole card is its end.
                val end = hit.node.spot?.end?.takeIf { from != null && fits(board, from, it) }
                if (end != null) onJoin(from!!, end, emptyList()) else hit.node.place?.let { act.open(View.Object(it.id)) } ?: act.panel(Panel.OfPeer(hit.node.peer!!))
            }
            is Hit.OnLine -> act.panel(hit.line.wire?.let { Panel.OfWire(it.id) } ?: Panel.OfBlock(hit.line.cable!!.id))
            is Hit.OnStreet -> act.panel(Panel.OfStreet(hit.street))
            Hit.Nothing -> act.close()
        }
    }
    Box(Modifier.fillMaxSize()) {
        ProviderCanvas(live, board, camera, marks, CanvasActions(onTap, onJoin) { n, x, y -> n.place?.let { p -> game.launch { Provider.movePlace(it, p.id, x, y) } } }, Modifier.fillMaxSize())
        // A small map helps only when the big one does not fit.
        if (w.places.size > 6) MiniMap(board, camera, live.faults, Modifier.align(Alignment.TopEnd).padding(8.dp).size(104.dp, 76.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)))
        Row(Modifier.align(Alignment.TopStart).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CityLayer.entries.forEach { l -> FilterChip(selected = layer == l, onClick = { onLayer(l) }, label = { Text(stringResource(l.title)) }, colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.heightIn(min = 48.dp).testTag("provider_city_${l.name}")) }
        }
        if (shown != null) return@Box
        Surface(onClick = { camera.fit(board.bounds()) }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).size(52.dp).testTag("provider_fit")) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.FitScreen, stringResource(R.string.provider_fit)) }
        }
        if (task == null) Button(onClick = { act.panel(Panel.Build) }, modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).heightIn(min = 52.dp).testTag("provider_build")) {
            Icon(Icons.Rounded.Add, null)
            Text(stringResource(R.string.provider_add_place), Modifier.padding(start = 4.dp))
        }
    }
}

// -------------------------------------------------------------------- what stands around a page

@Composable
private fun Header(
    live: Live, view: View, isNet: Boolean, section: Section, onBack: () -> Unit, onMoney: () -> Unit, onPoints: () -> Unit, onUndo: () -> Unit, onRedo: () -> Unit, onMore: (() -> Unit)?, onWalk: (() -> Unit)?
) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val practice = live.practice
    IconButton(onClick = onBack, modifier = Modifier.testTag("provider_exit")) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.provider_back)) }
    val isMap = isNet && view == View.City
    if (isMap || !isNet) {
        Text(stringResource(if (isNet) Section.NET.title else section.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        val net = live.money.net
        Chip(onMoney, "provider_money") {
            Text(credits(w.money), style = MaterialTheme.typography.labelLarge)
            Text((if (net >= 0) "+" else "−") + stringResource(R.string.provider_per_second, short(abs(net))), style = MaterialTheme.typography.labelMedium, color = if (net >= 0) c.secondary else c.error)
        }
        Chip(onPoints, "provider_points") { Icon(Icons.Rounded.Science, stringResource(R.string.provider_research), Modifier.size(16.dp), tint = c.primary); Text(short(w.points), style = MaterialTheme.typography.labelLarge) }
    } else Column(Modifier.weight(1f)) {
        Text(viewTitle(w, view), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("provider_title"))
        val about = when {
            (view is View.Point || view is View.Object) && practice == null -> w.place(view.place(w) ?: 0)?.let { p -> stringResource(placeTitle(p.kind)) + ", " + perSecond(w.blocks.filter { (it.place == p.id || view is View.Object && w.place(it.place)?.parent == p.id) && it.type == BlockType.SUBSCRIBERS }.sumOf { live.services[it.id]?.income ?: 0.0 } - if (p.kind == PlaceKind.CLIENT) 0.0 else p.rent * w.city.rent) }
            view is View.Inside -> w.device(view.id)?.let { d -> (if (practice == null) credits(w.money) + ", " else "") + stringResource(R.string.provider_slots_short, Provider.room(w, d).coerceAtLeast(0)) }
            view is View.Queue -> w.device(view.id)?.let { deviceName(w, it) }
            else -> null
        }
        if (about != null) Text(about, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (isNet && live.canUndo) IconButton(onClick = onUndo, modifier = Modifier.testTag("provider_undo")) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.provider_undo)) }
    if (isNet && live.canRedo) IconButton(onClick = onRedo, modifier = Modifier.testTag("provider_redo")) { Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.provider_redo)) }
    if (isNet && onWalk != null) Chip(onWalk, "provider_walk") { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.provider_walk_start), Modifier.size(20.dp), tint = c.primary); Text(stringResource(R.string.provider_walk), style = MaterialTheme.typography.labelLarge) }
    if (isNet && onMore != null) IconButton(onClick = onMore, modifier = Modifier.testTag("provider_more")) { Icon(Icons.Rounded.MoreVert, stringResource(if (view is View.Point || view is View.Object) R.string.provider_place_more else R.string.provider_device_more)) }
}

@Composable
private fun Chip(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) = Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 6.dp).heightIn(min = 40.dp).testTag(tag)) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/** One line at a time: a line being led, what to do first, an accident, or the most expensive loss. The job of a client keeps its goals in sight. */
@Composable
private fun Notices(live: Live, step: Step?, view: View, from: End?, onCancel: () -> Unit, onGo: (Step) -> Unit) = Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val event = w.events.firstOrNull { it.until != Long.MAX_VALUE }
    val site = (view.place(w))?.let { p -> w.orders.firstOrNull { it.place == p } }
    when {
        from != null -> Line(c.primaryContainer, stringResource(R.string.provider_pick_target), stringResource(R.string.provider_cancel), "provider_cancel", onCancel)
        step != null && !step.isDone -> Line(c.primaryContainer, stringResource(step.text), stringResource(R.string.provider_step_do), "provider_step", { onGo(step) })
        event != null -> stringResource(eventTitle(event.kind)).let { t ->
            if (event.from > w.time) Line(c.tertiaryContainer, stringResource(R.string.provider_event_soon, t, (event.from - w.time).toInt())) else Line(c.errorContainer, stringResource(R.string.provider_event_now, t, (event.until - w.time).toInt()))
        }
    }
    if (step != null && step.isDone && view.device == null && event == null && from == null) Line(c.secondaryContainer, stringResource(step.text))
    if (site != null) Surface(shape = RoundedCornerShape(14.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { OrderGoals(live, site) } }
}

@Composable
private fun Line(color: Color, text: String, button: String? = null, tag: String = "", onClick: () -> Unit = {}) = Surface(shape = RoundedCornerShape(14.dp), color = color, modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (button != null) TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp).testTag(tag)) { Text(button) }
    }
}

@Composable
private fun Tabs(live: Live, now: Section, isFree: Boolean, onPick: (Section) -> Unit) = NavigationBar(Modifier.height(72.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
    val w = live.world
    val canStudy = Research.entries.any { r -> r !in w.research && w.points >= r.cost && r.before?.let { it in w.research } != false }
    Section.entries.forEach { s ->
        NavigationBarItem(
            selected = s == now, onClick = { onPick(s) }, modifier = Modifier.testTag(s.tag),
            icon = { BadgedBox(badge = { if (s == Section.PEOPLE && w.company.jobs.any { it.worker == null }) Badge() else if (s == Section.TASKS && w.orders.isNotEmpty()) Badge { Text(w.orders.size.toString()) } else if (s == Section.GROWTH && canStudy && isFree) Badge() }) { Icon(s.icon, null) } },
            label = { Text(stringResource(s.title), style = MaterialTheme.typography.labelMedium) }
        )
    }
}

/** The task of the stand: what is wrong, how far the figures are from the goal, hints when they are asked for. */
@Composable
private fun LessonSheet(live: Live, p: Practice, modifier: Modifier, onHint: () -> Unit, onAgain: () -> Unit, onNext: () -> Unit, hasPath: Boolean, onPath: () -> Unit, other: Int?, onOther: () -> Unit) {
    var isOpen by rememberSaveable(p.number) { mutableStateOf(true) }
    val c = MaterialTheme.colorScheme
    // The result is always shown.
    LaunchedEffect(p.isDone, p.hints) { if (p.isDone || p.hints > 0) isOpen = true }
    Surface(modifier.fillMaxWidth().testTag("provider_practice"), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = if (p.isDone) c.secondaryContainer else c.surfaceContainer, shadowElevation = 8.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { isOpen = !isOpen }.heightIn(min = 48.dp).testTag("provider_practice_fold"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${p.number + 1}. " + stringResource(lessonTitle(p.number)), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.provider_lesson_of, p.number + 1, Stand.lessons.size) + if (!p.isDone) ", " + stringResource(R.string.provider_lesson_worth, p.worth) else if (p.got > 0) ", " + stringResource(R.string.provider_lesson_got, p.got) else "", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Icon(if (isOpen) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, stringResource(if (isOpen) R.string.provider_lesson_fold else R.string.provider_lesson_unfold))
            }
            val isBuilding = !p.lesson.isComplete(live.world)
            p.lesson.targets.forEach { t ->
                val v = p.after[t.figure] ?: 0.0
                val isMet = !isBuilding && t.isMet(v)
                val now = if (isBuilding) stringResource(R.string.provider_figure_building) else figureValue(t.figure, v)
                Row(Modifier.fillMaxWidth().testTag("provider_target_${t.figure.name}"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(figureTitle(t.figure)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(if (isMet) "$now ✓" else stringResource(if (t.isMost) R.string.provider_figure_need_most else R.string.provider_figure_need, now, figureValue(t.figure, t.value)), style = MaterialTheme.typography.labelLarge, color = if (isMet) c.secondary else c.tertiary)
                }
            }
            if (!isOpen) return@Column
            if (p.isDone) Text(stringResource(lessonDone(p.number)), Modifier.testTag("provider_practice_text"), style = MaterialTheme.typography.bodyMedium)
            else {
                Text(stringResource(lessonTask(p.number)), Modifier.testTag("provider_practice_text"), style = MaterialTheme.typography.bodyMedium)
                if (p.hints >= 1) Text("1. " + stringResource(lessonHint1(p.number)), style = MaterialTheme.typography.bodyMedium, color = c.primary)
                if (p.hints >= 2) Text("2. " + stringResource(lessonHint2(p.number)), style = MaterialTheme.typography.bodyMedium, color = c.primary)
            }
            if (p.hints >= 3) Body(stringResource(R.string.provider_lesson_solved_shown))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tall = Modifier.heightIn(min = 48.dp)
                if (p.isDone && p.number < Stand.lessons.lastIndex) Button(onClick = onNext, modifier = tall.testTag("provider_practice_next")) { Text(stringResource(R.string.provider_lesson_next)) }
                if (!p.isDone && p.hints < 3) Button(onClick = onHint, modifier = tall.testTag("provider_practice_hint")) { Text(if (p.hints < 2) stringResource(R.string.provider_lesson_hint, p.hints + 1) else stringResource(R.string.provider_lesson_solution)) }
                if (other != null) OutlinedButton(onClick = onOther, modifier = tall.testTag("provider_practice_other")) { Text(stringResource(other)) }
                if (hasPath) OutlinedButton(onClick = onPath, modifier = tall.testTag("provider_practice_path")) { Text(stringResource(R.string.provider_lesson_path)) }
                OutlinedButton(onClick = onAgain, modifier = tall) { Text(stringResource(R.string.provider_lesson_again)) }
            }
        }
    }
}

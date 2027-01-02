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
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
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
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Stage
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
    data object AddDevice : Panel
    /** What fits into a step of a device. */
    data class Offers(val device: Int, val stage: Stage) : Panel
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
    data class OfTrouble(val key: String) : Panel
}

/** Three sections of the game. */
private enum class Section(val title: Int, val icon: ImageVector, val tag: String) {
    NET(R.string.provider_section_net, Icons.Rounded.Hub, "provider_net"),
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
    val isNet = section == Section.NET || practice != null
    var panel by remember { mutableStateOf<Panel?>(null) }
    /** The card of the map from which a channel or a contract is being led. */
    var from by remember { mutableStateOf<End?>(null) }
    var link by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var walk by remember { mutableStateOf<Walk?>(null) }
    val away by game.away.collectAsStateWithLifecycle()
    val troubles = remember(live) { if (practice == null) Trouble.all(live) else emptyList() }
    // "All is well" is not said while somebody loses something.
    val step = if (practice == null) firstStep(w)?.takeIf { !it.isDone || troubles.isEmpty() } else null
    // Once everything is joined the guide only waits, and nothing is held back any more.
    val task = step?.takeIf { !it.isDone }
    camera.turnTo("c")

    fun say(text: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(text, duration = SnackbarDuration.Short) } }
    LaunchedEffect(game) { game.problems.collect { snack.currentSnackbarData?.dismiss(); launch { snack.showSnackbar(res.getString(problemText(it))) } } }
    LaunchedEffect(game) { game.news.collect { n -> newsText(n)?.let { text -> launch { snack.showSnackbar(text, duration = SnackbarDuration.Short) } } } }

    /** Opens another page. What was marked on the old one means nothing there. */
    fun open(v: View, next: Panel? = null) {
        section = Section.NET
        from = null
        walk = null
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
    fun lesson(number: Int) { scope.launch { game.openLesson(number); game.live.value?.let { now -> now.practice?.let { open(View.Inside(it.lesson.device(now.world))) } } } }
    fun leaveLesson() { scope.launch { game.closeLesson(); open(View.City); section = Section.TASKS } }
    /** Joins two cards of the map: two own points by a channel, a point and a stranger by a contract. */
    fun joinCards(a: End, b: End) {
        from = null
        val places = listOfNotNull(Board.placeOf(a), Board.placeOf(b))
        val peer = Board.peerOf(a) ?: Board.peerOf(b)
        if (places.size == 2) link = places[0] to places[1] else if (peer != null) show(Panel.OfPeer(peer, places.firstOrNull()))
    }
    fun find(p: Panel.OfFlow): FlowResult? = Walk(p.traffic, p.dest, p.from, p.to).find(live)
    fun addDevice(place: Int, size: Chassis) {
        scope.launch { val t = game.edit { Provider.addDevice(it, place, size) }; if (t?.problem == null) open(View.Point(place)) }
    }
    /** Shows where a loss happens: the queue itself, or its place together with the ways out. */
    fun showTrouble(t: Trouble) = t.view(live).let { v -> open(v, if (v is View.Queue) null else Panel.OfTrouble(t.key)) }
    /** Leads a packet of this flow through a device, at once to the place where it dies. */
    fun follow(f: FlowResult, device: Int) {
        open(View.Inside(device))
        walk = Walk(f).copy(at = stops(live, device, f).indexOfFirst { it.step.reason != null }.coerceAtLeast(0))
    }
    val actions = PanelActions(
        edit = { op -> game.launch(op) }, addDevice = ::addDevice,
        stamp = { i -> view.place(w)?.let { place -> close(); game.launch { now -> now.blueprints.getOrNull(i)?.let { Provider.stamp(now, it, place) } ?: Turn(now) } } },
        open = { open(it) }, panel = ::show, showBlock = { look(it, Panel.OfBlock(it)) }, look = { look(it, panel) }, showPlace = { open(View.Point(it)) }, channel = { a, b -> link = a to b },
        save = { id, name -> game.launch { Provider.save(it, id, name) }; say(res.getString(R.string.provider_scheme_saved, name)) },
        trace = { f -> show(Panel.OfFlow(f.flow.traffic, f.flow.from, f.flow.to, f.flow.dest)) }, close = ::close,
        lead = { atRack(it, Panel.Connect(it)) }, join = { a, b -> close(); game.launch { Provider.join(it, a, b) } }, showPort = { atRack(it, Panel.OfPort(it)) },
        showLine = { people, line ->
            w.block(people)?.let { b ->
                val place = w.place(b.place)
                val home = place?.let { Plan(w, it).home(b, line) }
                if (place != null) open(View.Point(place.id), home?.let { Panel.OfZone(place.id, it.zone, people, it.homes.first) })
            }
        }, lesson = ::lesson, only = practice?.lesson?.blocks
    )
    /** Opens what the guide asks for, without looking for it on the page. */
    fun go(s: Step) = when {
        s.peer != null -> open(View.City, Panel.OfPeer(s.peer))
        s.isCase -> open(s.view, Panel.AddDevice)
        s.from != null -> open(s.view, Panel.Connect(s.from))
        else -> open(s.view)
    }

    // A task is about a device, so its rack is one step aside from it and not above.
    val up = if (practice == null) view.up(w) else when (view) { is View.Queue -> View.Inside(view.id); is View.Point -> View.Inside(practice.lesson.device(w)); else -> null }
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
        is Panel.AddDevice -> p.takeIf { view is View.Point }
        is Panel.OfZone -> p.takeIf { w.place(p.place) != null && view is View.Point }
        is Panel.OfPlace -> p.takeIf { w.place(p.id) != null }
        is Panel.OfFlow -> p.takeIf { find(p) != null }
        is Panel.OfTrouble -> p.takeIf { troubles.any { it.key == p.key } }
        else -> p
    }
    val body: @Composable ColumnScope.() -> Unit = {
        if (walk != null && view is View.Inside) WalkPanel(live, view.id, walk) { walk = it }
        else if (shown != null) PanelBody(game, live, shown, view, task, actions, camera, ::find, troubles, ::follow)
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
                    onMore = when (view) { is View.Point -> { { show(Panel.OfPlace(view.id)) } }; is View.Inside -> { { show(Panel.OfDevice(view.id)) } }; else -> null }.takeIf { practice == null },
                    onWalk = (view as? View.Inside)?.let { v -> Walk.all(live, v.id).firstOrNull()?.let { f -> { panel = null; walk = Walk(f) } } }
                )
                if (isNet && practice == null) Notices(live, step, view, from, troubles.firstOrNull()?.takeIf { (view is View.City || view is View.Point) && task == null && shown !is Panel.OfTrouble }, onCancel = { from = null }, onGo = ::go, onTrouble = ::showTrouble)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        !isNet && section == Section.TASKS -> Page("provider_tasks_page") {
                            OrderList(live, actions) { o: Order ->
                                scope.launch {
                                    val t = game.edit { Provider.take(it, o.id, orderTitle(o), 0f, 260f) }
                                    if (t != null && t.problem == null) t.world.places.lastOrNull { it.kind == PlaceKind.CLIENT }?.let { open(View.Point(it.id)) }
                                }
                            }
                            if (hasAi) { AskOrder(ai, onAsk); AiModeButton(AiActivity.PROVIDER) }
                            Lessons(game.passed(), actions)
                        }
                        !isNet -> Page("provider_growth_page") { Growth(live, actions) }
                        view is View.City -> Map(game, live, camera, from, shown, task, actions, onFrom = { from = it; if (it != null) panel = null }, onJoin = ::joinCards)
                        view is View.Point -> w.place(view.id)?.let { p -> PointPage(live, p, choose(w, p, shown), (shown as? Panel.Connect)?.end, task?.takeIf { it.view == view }, actions, 0.dp, Modifier.fillMaxSize()) }
                        view is View.Inside -> w.device(view.id)?.let { d -> DevicePage(live, d, walk, practice?.takeIf { it.hints > 0 && !it.isDone }?.lesson?.stage, actions, 0.dp, Modifier.fillMaxSize()) }
                        view is View.Queue -> QueuePage(live, view.id, view.ref, actions, 0.dp, Modifier.fillMaxSize())
                    }
                }
                // News take their own line: over the page they would hide the buttons under them.
                SnackbarHost(snack, Modifier.padding(horizontal = 8.dp))
                if (isOpen && !isWide) PanelBox(Modifier.fillMaxWidth().heightIn(max = panelHeight), body)
                else if (practice != null) LessonSheet(live, practice, view, Modifier.heightIn(max = panelHeight),
                    onHint = { close(); scope.launch { game.hint() } }, onAgain = { lesson(practice.number) }, onNext = { lesson(practice.number + 1) },
                    onPath = { practice.lesson.trouble(live.report)?.let { f -> follow(f, practice.lesson.device(w)) } ?: say(res.getString(R.string.provider_walk_none)) },
                    onOther = { open(if (view is View.Point) View.Inside(practice.lesson.device(w)) else View.Point(w.places.first().id)) })
                else if (!isNet || view is View.City || view is View.Point) Tabs(live, if (isNet) Section.NET else section, step == null) { s -> if (s == Section.NET && isNet) open(View.City) else { close(); section = s } }
            }
            if (isOpen && isWide) PanelBox(Modifier.fillMaxHeight().width(380.dp), body)
        }
    }

    link?.let { (a, b) ->
        if (w.place(a) != null && w.place(b) != null) LinkDialog(live, a, b, { link = null }) { kind ->
            scope.launch {
                val t = game.edit { Provider.channel(it, a, b, kind) }
                if (t?.problem == null) say(res.getString(R.string.provider_channel_ready))
            }
        }
    }
    away?.let { a ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { game.away.value = null }, title = { Text(stringResource(R.string.provider_away_title)) },
            text = { Text(stringResource(R.string.provider_away_text, stringResource(R.string.provider_away_time, (a.seconds / 3600).toInt(), (a.seconds % 3600 / 60).toInt()), credits(a.money))) },
            confirmButton = { Button(onClick = { game.away.value = null }) { Text(stringResource(R.string.provider_done)) } }
        )
    }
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
}

@Composable
private fun PanelBox(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(modifier.testTag("provider_panel"), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp, shadowElevation = 8.dp) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun Page(tag: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun PanelBody(
    game: ProviderGame, live: Live, panel: Panel, view: View, task: Step?, act: PanelActions, camera: Camera, find: (Panel.OfFlow) -> FlowResult?, troubles: List<Trouble>, onFollow: (FlowResult, Int) -> Unit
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
        Panel.AddDevice -> w.place(view.place(w) ?: 0)?.let { AddDevicePanel(live, it, task, act) }
        is Panel.Offers -> OffersPanel(live, panel.device, panel.stage, act)
        is Panel.OfBlock -> w.block(panel.id)?.let { BlockPanel(live, it, act) }
        is Panel.OfDevice -> DevicePanel(live, panel.id, act)
        is Panel.OfWire -> w.wires.firstOrNull { it.id == panel.id }?.let { WirePanel(live, it, act) }
        is Panel.OfPort -> PortPanel(live, panel.port, act)
        is Panel.Connect -> ConnectPanel(live, panel.end, act)
        is Panel.OfZone -> w.place(panel.place)?.let { ZonePanel(live, it, panel.zone, panel.block, panel.home, act) }
        is Panel.OfPlace -> w.place(panel.id)?.let { PlacePanel(live, it, act) }
        is Panel.OfPeer -> PeerPanel(live, panel.peer, panel.place, act)
        is Panel.OfFlow -> find(panel)?.let { TracePanel(live, it, act) }
        is Panel.OfTrouble -> troubles.firstOrNull { it.key == panel.key }?.let { t -> TroublePanel(live, t, act) { w.block(t.block)?.device?.let { d -> onFollow(t.flow!!, d) } } }
    }
}

/** The map of the city: own points, other networks and the lines between them. */
@Composable
private fun Map(game: ProviderGame, live: Live, camera: Camera, from: End?, shown: Panel?, task: Step?, act: PanelActions, onFrom: (End?) -> Unit, onJoin: (End, End) -> Unit) {
    val w = live.world
    val board = remember(w.blocks, w.wires, w.devices, w.places) { Board(w) }
    val marks = Marks(
        card = when (shown) { is Panel.OfPlace -> "p${shown.id}"; is Panel.OfPeer -> shown.peer.name; else -> null }, wire = (shown as? Panel.OfWire)?.id,
        hint = if (task == null) null else task.peer?.name ?: (task.view as? View.Point)?.let { "p${it.id}" }, faults = live.faults, from = from
    )
    val onTap: (Hit) -> Unit = { hit ->
        when (hit) {
            is Hit.OnSpot -> if (from != null && from != hit.spot.end && fits(board, from, hit.spot.end)) onJoin(from, hit.spot.end) else onFrom(hit.spot.end.takeIf { it != from })
            is Hit.OnNode -> {
                // While a line is being led, the whole card is its end.
                val end = hit.node.spot?.end?.takeIf { from != null && fits(board, from, it) }
                if (end != null) onJoin(from!!, end) else hit.node.place?.let { act.open(View.Point(it.id)) } ?: act.panel(Panel.OfPeer(hit.node.peer!!))
            }
            is Hit.OnLine -> act.panel(hit.line.wire?.let { Panel.OfWire(it.id) } ?: Panel.OfBlock(hit.line.cable!!.id))
            Hit.Nothing -> act.close()
        }
    }
    Box(Modifier.fillMaxSize()) {
        ProviderCanvas(live, board, camera, marks, CanvasActions(onTap, onJoin) { n, x, y -> n.place?.let { p -> game.launch { Provider.movePlace(it, p.id, x, y) } } }, Modifier.fillMaxSize())
        // A small map helps only when the big one does not fit.
        if (w.places.size > 6) MiniMap(board, camera, live.faults, Modifier.align(Alignment.TopEnd).padding(8.dp).size(104.dp, 76.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)))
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
            view is View.Point && practice == null -> w.place(view.id)?.let { p -> stringResource(placeTitle(p.kind)) + ", " + perSecond(w.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }.sumOf { live.services[it.id]?.income ?: 0.0 } - if (p.kind == PlaceKind.CLIENT) 0.0 else p.rent * w.city.rent) }
            view is View.Inside -> w.device(view.id)?.let { d -> (if (practice == null) credits(w.money) + ", " else "") + stringResource(R.string.provider_slots_short, Provider.room(w, d).coerceAtLeast(0)) }
            view is View.Queue -> w.device(view.id)?.let { deviceName(w, it) }
            else -> null
        }
        if (about != null) Text(about, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (isNet && live.canUndo) IconButton(onClick = onUndo, modifier = Modifier.testTag("provider_undo")) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.provider_undo)) }
    if (isNet && live.canRedo) IconButton(onClick = onRedo, modifier = Modifier.testTag("provider_redo")) { Icon(Icons.AutoMirrored.Rounded.Redo, stringResource(R.string.provider_redo)) }
    if (isNet && onWalk != null) Chip(onWalk, "provider_walk") { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.provider_walk_start), Modifier.size(20.dp), tint = c.primary); Text(stringResource(R.string.provider_walk), style = MaterialTheme.typography.labelLarge) }
    if (isNet && onMore != null) IconButton(onClick = onMore, modifier = Modifier.testTag("provider_more")) { Icon(Icons.Rounded.MoreVert, stringResource(if (view is View.Point) R.string.provider_place_more else R.string.provider_device_more)) }
}

@Composable
private fun Chip(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) = Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 6.dp).heightIn(min = 40.dp).testTag(tag)) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/** One line at a time: a line being led, what to do first, an accident, or the most expensive loss. The job of a client keeps its goals in sight. */
@Composable
private fun Notices(live: Live, step: Step?, view: View, from: End?, trouble: Trouble?, onCancel: () -> Unit, onGo: (Step) -> Unit, onTrouble: (Trouble) -> Unit) = Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
    if (trouble != null && from == null) TroubleLine(live, trouble) { onTrouble(trouble) }
    else if (step != null && step.isDone && view.device == null && event == null) Line(c.secondaryContainer, stringResource(step.text))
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
            icon = { BadgedBox(badge = { if (s == Section.TASKS && w.orders.isNotEmpty()) Badge { Text(w.orders.size.toString()) } else if (s == Section.GROWTH && canStudy && isFree) Badge() }) { Icon(s.icon, null) } },
            label = { Text(stringResource(s.title), style = MaterialTheme.typography.labelMedium) }
        )
    }
}

/** The task of the stand: what is wrong, how far the figures are from the goal, hints when they are asked for. */
@Composable
private fun LessonSheet(live: Live, p: Practice, view: View, modifier: Modifier, onHint: () -> Unit, onAgain: () -> Unit, onNext: () -> Unit, onPath: () -> Unit, onOther: () -> Unit) {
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
                OutlinedButton(onClick = onOther, modifier = tall.testTag("provider_practice_other")) { Text(stringResource(if (view is View.Point) R.string.provider_open_inside else R.string.provider_lesson_rack)) }
                OutlinedButton(onClick = onPath, modifier = tall.testTag("provider_practice_path")) { Text(stringResource(R.string.provider_lesson_path)) }
                OutlinedButton(onClick = onAgain, modifier = tall) { Text(stringResource(R.string.provider_lesson_again)) }
            }
        }
    }
}

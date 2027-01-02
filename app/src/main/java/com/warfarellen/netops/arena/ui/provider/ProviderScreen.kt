package com.warfarellen.netops.arena.ui.provider

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.HighlightAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.Dest
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Event
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Shape
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import com.warfarellen.netops.arena.provider.Practice
import com.warfarellen.netops.arena.provider.ProviderGame
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.LoadingPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal sealed interface Panel {
    data object Build : Panel
    data object Places : Panel
    data object Joints : Panel
    data object ResearchTree : Panel
    data object OrderList : Panel
    data object MoneyFlow : Panel
    data class OfBlock(val id: Int) : Panel
    data class OfDevice(val id: Int) : Panel
    data class OfWire(val id: Int) : Panel
    /** A port of a board in the rack. */
    data class OfPort(val port: End) : Panel
    /** A floor, a street, a row or a room, and a home there. */
    data class OfZone(val place: Int, val zone: Int, val block: Int?, val home: Int?) : Panel
    /** What to put behind an outlet. */
    data class After(val from: End) : Panel
    /** Tasks of the training stand. */
    data object Lessons : Panel
    data class OfPlace(val id: Int) : Panel
    /** Another network, with the point the cable should come to when it is already chosen. */
    data class OfPeer(val peer: Peer, val place: Int? = null) : Panel
    /** A flow is looked up again every second: its figures change, its ends do not. */
    data class OfFlow(val traffic: Traffic, val from: Int?, val to: Int?, val dest: Dest) : Panel
}

/** The game "Own provider": the network on a big canvas, everything else lies over it. */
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
    var viewKey by rememberSaveable { mutableStateOf(View.City.key) }
    // A finished job takes its point away while the player still looks into it.
    val view = View.of(viewKey).alive(w)
    val practice = live.practice
    // The stand has its own networks: where the player looked at them is not mixed up with the own one.
    fun lookAs(v: View, number: Int? = practice?.number) = if (number == null) v.key else "l$number${v.key}"
    camera.turnTo(lookAs(view))
    val board = remember(w.blocks, w.wires, w.devices, w.places, view) { Board(w, view) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var from by remember { mutableStateOf<End?>(null) }
    var isSelecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var link by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    /** The unit of the rack chosen for a new case. */
    var unit by remember { mutableStateOf(0) }
    /** What a double tap on a point opens: the last of its two pictures the player has used. */
    var isRack by rememberSaveable { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Set<Int>?>(null) }
    val away by game.away.collectAsStateWithLifecycle()
    val step = if (practice == null) firstStep(w) else null
    // Once everything is joined the guide only waits, and nothing is held back any more.
    val task = step?.takeIf { !it.isDone }
    var noticesHeight by remember { mutableStateOf(0) }
    var isWide by remember { mutableStateOf(false) }

    fun say(text: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(text, duration = SnackbarDuration.Short) } }
    LaunchedEffect(game) { game.problems.collect { snack.currentSnackbarData?.dismiss(); launch { snack.showSnackbar(res.getString(problemText(it))) } } }
    LaunchedEffect(game) { game.news.collect { n -> newsText(n)?.let { text -> launch { snack.showSnackbar(text, duration = SnackbarDuration.Short) } } } }

    val density = LocalDensity.current.density
    fun cover(isOpen: Boolean) {
        val top = maxOf(if (isWide) 150f else 176f, noticesHeight / density + 4)
        // The text of a task folds and unfolds: the scheme under it goes along and stays in sight.
        if (practice != null && camera.isPlaced && View.of(viewKey) is View.Inside) camera.y -= (top - camera.top) / camera.zoom
        camera.top = top
        camera.bottom = if (isOpen && !isWide) camera.height * 0.52f else 64f
        // The rack and the drawing of an object take the whole width: their tools stand in a row above.
        camera.right = if (isOpen && isWide) 380f else if (View.of(viewKey).let { it is View.Point || it is View.Around }) 0f else 56f
    }
    /** Opens another scheme. What was marked on the old one means nothing there. */
    fun open(v: View, next: Panel? = null) {
        if (v.key != viewKey) { from = null; isSelecting = false; picked = emptySet() }
        viewKey = v.key
        if (v is View.Point) isRack = true else if (v is View.Around) isRack = false
        unit = 0
        panel = next
        cover(next != null)
    }
    /** Into a point or a device by a double tap. */
    fun dive(v: View) = open(if (v is View.Around && (isRack || task?.view is View.Point)) View.Point(v.id) else v)
    fun close() { panel = null; from = null; unit = 0 }
    // The network may have changed since this frame was drawn: what has just been built is looked for in the newest one.
    fun look(block: Int, next: Panel?) {
        val now = game.live.value?.world ?: return
        val b = now.block(block) ?: return
        open(View.of(b), next)
        camera.turnTo(lookAs(View.of(b), game.live.value?.practice?.number))
        Board(now, View.of(b)).node(block)?.let { camera.lookAt(it.x + it.width / 2, it.y + it.height / 2, maxOf(camera.zoom, 0.8f)); camera.isPlaced = true }
    }
    /** Opens the rack at a port. */
    fun showPort(port: End, next: Panel? = Panel.OfPort(port)) {
        val now = game.live.value?.world ?: return
        val place = now.block(port.block)?.place ?: return
        open(View.Point(place), next)
        camera.turnTo(lookAs(View.Point(place), game.live.value?.practice?.number))
        Board(now, View.Point(place)).let { b ->
            camera.frame = b.frame()
            b.spots[port]?.let { s -> b.nodes.first { n -> s in n.spots }.let { n -> camera.zoom = 0.1f; camera.lookAt(Front.WIDTH / 2, n.y + n.height / 2, camera.zoom); camera.isPlaced = true } }
        }
    }
    /** Begins a cable: the player goes to the rack and chooses the other end there. */
    fun lead(end: End) { showPort(end, null); from = end }
    fun lesson(number: Int) {
        scope.launch {
            game.openLesson(number)
            game.live.value?.let { now -> now.practice?.let { open(View.Inside(it.lesson.device(now.world))) } }
        }
    }
    fun leaveLesson() { scope.launch { game.closeLesson(); open(View.City) } }
    fun join(a: End, b: End) {
        if (panel is Panel.After) panel = null
        from = null
        val places = listOfNotNull(Board.placeOf(a), Board.placeOf(b))
        val peer = Board.peerOf(a) ?: Board.peerOf(b)
        when {
            places.size == 2 -> link = places[0] to places[1]
            peer != null -> panel = Panel.OfPeer(peer, places.firstOrNull())
            else -> scope.launch { game.edit { Provider.join(it, a, b) } }
        }
    }
    fun find(p: Panel.OfFlow): FlowResult? = live.report.flows.firstOrNull { it.flow.traffic == p.traffic && it.flow.from == p.from && it.flow.to == p.to && it.flow.dest == p.dest && !it.flow.isDevice && it.flow.via == null }
    /** The middle of what the player sees. */
    fun middle(width: Float, height: Float): Pair<Float, Float> = camera.x + (camera.width - camera.right) / 2 / camera.zoom - width / 2 to camera.y + (camera.top + camera.height * 0.48f) / 2 / camera.zoom - height / 2
    /** Shows what an action has just put on the scheme. */
    fun show(t: Turn?, block: (World) -> Int?) {
        if (t == null || t.problem != null) return
        if (!isWide) panel = null
        cover(panel != null)
        block(t.world)?.let { camera.reveal(Board(t.world, view), it) }
    }
    fun build(type: BlockType) {
        val device = (view as? View.Inside)?.id ?: return
        // The first scheme is drawn from left to right like a flowchart.
        val (x, y) = if (task?.build == type) (if (type == BlockType.PORTS) 0f else 260f) to 0f else middle(Shape.WIDTH, 120f)
        scope.launch {
            val t = game.edit { Provider.build(it, type, device, x, y) }
            show(t) { it.blocks.last().id }
            if (t?.problem == null && task == null) picked = setOfNotNull(t?.world?.blocks?.last()?.id)
        }
    }
    fun addCase(size: Chassis, into: Int) {
        val place = view.place(w) ?: return
        scope.launch {
            val t = game.edit { Provider.addDevice(it, place, size, into) }
            // An empty case asks to be filled, so it opens at once for a beginner.
            if (t?.problem == null) t?.world?.devices?.last()?.let { d -> if (task != null) open(View.Inside(d.id)) else open(View.Point(place), Panel.OfDevice(d.id)) }
        }
    }
    fun after(type: BlockType, end: End) {
        scope.launch {
            val t = game.edit { Provider.buildAfter(it, type, end) }
            if (t?.problem == null) from = null
            show(t) { it.blocks.last().id }
        }
    }
    fun stamp(index: Int) {
        val (x, y) = middle(Shape.WIDTH, 130f)
        val into = unit
        scope.launch {
            val t = game.edit { now ->
                val scheme = now.blueprints.getOrNull(index)
                when {
                    scheme == null -> Turn(now)
                    view is View.Point -> Provider.stamp(now, scheme, view.id, into)
                    view is View.Inside -> Provider.insert(now, scheme, view.id, x, y)
                    else -> Turn(now)
                }
            }
            show(t) { it.blocks.lastOrNull()?.id }
        }
    }
    val actions = PanelActions(
        edit = { op -> game.launch(op) }, build = ::build, addCase = ::addCase, stamp = ::stamp, open = { open(it) }, panel = { panel = it; cover(it != null) },
        showBlock = { look(it, Panel.OfBlock(it)) }, look = { look(it, panel) }, showPlace = { open(View.Around(it)) }, channel = { a, b -> link = a to b },
        save = { ids, name -> game.launch { Provider.save(it, ids, name) }; say(res.getString(R.string.provider_scheme_saved, name)) },
        trace = { f -> panel = Panel.OfFlow(f.flow.traffic, f.flow.from, f.flow.to, f.flow.dest) }, close = ::close,
        lead = ::lead, join = ::join, after = ::after, showPort = { showPort(it) },
        showLine = { people, line ->
            w.block(people)?.let { b ->
                val place = w.place(b.place)
                val home = place?.let { Plan(w, it).home(b, line) }
                if (place != null) open(View.Around(place.id), home?.let { Panel.OfZone(place.id, it.zone, people, it.homes.first) })
            }
        }, lesson = ::lesson, only = practice?.lesson?.blocks
    )
    val up = view.up(w).takeIf { practice == null || view is View.Inside }
    BackHandler(enabled = panel != null || from != null || isSelecting || up != null || practice != null) {
        if (panel != null) close() else if (from != null) from = null else if (isSelecting) { isSelecting = false; picked = emptySet() } else if (up != null) open(up) else leaveLesson()
    }

    // What the panel is about may have gone: a removed block, a finished job.
    val shown = when (val p = panel) {
        is Panel.OfBlock -> p.takeIf { w.block(p.id) != null }
        is Panel.OfDevice -> p.takeIf { w.device(p.id) != null }
        is Panel.OfWire -> p.takeIf { w.wires.any { it.id == p.id } }
        is Panel.OfPort -> p.takeIf { w.block(p.port.block) != null && view is View.Point }
        is Panel.OfZone -> p.takeIf { w.place(p.place) != null && view is View.Around }
        is Panel.After -> p.takeIf { w.block(p.from.block) != null && view is View.Inside }
        is Panel.OfPlace -> p.takeIf { w.place(p.id) != null }
        is Panel.OfFlow -> p.takeIf { find(p) != null }
        else -> p
    }
    val path = (shown as? Panel.OfFlow)?.let { find(it)?.trace?.path() }.orEmpty()
    val isHere = step?.view == view
    val port = (shown as? Panel.OfPort)?.port
    val inPort = port?.let { if (it.socket[0] == 'a') w.wireIn(it.block, it.socket.drop(1).toInt()) else w.wireAt(it.block, it.socket) }
    val zone = shown as? Panel.OfZone
    val marks = Marks(
        blocks = picked + setOfNotNull((shown as? Panel.OfBlock)?.id), wire = (shown as? Panel.OfWire)?.id ?: inPort?.id,
        zone = zone?.zone, home = if (zone?.block != null && zone.home != null) zone.block to (zone.zone to zone.home) else null,
        port = port, lineOf = if (inPort == null || port.socket[0] != 'a') null else board.line(inPort, port.socket.drop(1).toInt())?.let { it.end.block to it.index },
        unit = unit.takeIf { it > 0 && view is View.Point },
        card = when (shown) { is Panel.OfDevice -> "d${shown.id}"; is Panel.OfPlace -> "p${shown.id}"; is Panel.OfPeer -> shown.peer.name; else -> null },
        hint = if (isHere) step?.peer?.name else when (val v = step?.view) { is View.Point -> "p${v.id}".takeIf { view == View.City }; is View.Inside -> "d${v.id}".takeIf { view is View.Point }; else -> null },
        faults = live.faults, from = from, hints = if (!isHere) emptySet() else if (from == null) setOfNotNull(step?.from, step?.to) else setOfNotNull(step?.to),
        path = path.map { it.block }.distinct(),
        pathWires = path.mapNotNull { s -> s.socket?.let { w.wireAt(s.block, it)?.id } }.toSet(), lostAt = path.lastOrNull()?.takeIf { it.reason != null }?.block, isSelecting = isSelecting
    )
    /** A port, a line of a patch panel or a place on the cross has been touched. Busy ones tell who is there, free ones begin a cable. */
    fun inRack(s: Spot) {
        val wire = board.wireAt(s)
        val isBoard = s.type?.isBoard == true
        from = null
        panel = when {
            isBoard && (wire != null || s.socket?.id?.startsWith("a") == true && s.index + 1 in w.block(s.end.block)?.dead.orEmpty()) -> Panel.OfPort(s.end)
            wire != null && !isBoard && s.index >= 0 -> board.port(s.end.block, s.index)?.let { (x, n) -> Panel.OfPort(End(if (x.a.block == s.end.block) x.b.block else x.a.block, "a$n")) }
            wire != null -> Panel.OfBlock(s.end.block)
            else -> { from = s.end; null }
        }
    }
    val onTap: (Hit) -> Unit = { hit ->
        val start = from
        when {
            hit is Hit.OnFault -> look(hit.block, Panel.OfBlock(hit.block))
            hit is Hit.OnSpot && !isSelecting -> when {
                start == hit.spot.end -> close()
                start != null && fits(board, start, hit.spot.end) -> join(start, hit.spot.end)
                view is View.Point -> inRack(hit.spot)
                else -> {
                    from = hit.spot.end
                    // The list behind "+" would hide the second end the guide shows.
                    panel = if (view is View.Inside && hit.spot.socket?.way == Way.OUT && task == null && practice?.step != Practice.Step.LOOK) Panel.After(hit.spot.end) else null
                }
            }
            isSelecting && (hit is Hit.OnNode || hit is Hit.OnSpot) -> {
                val ids = (hit as? Hit.OnNode)?.node?.ids ?: setOf((hit as Hit.OnSpot).spot.end.block)
                picked = if (picked.containsAll(ids)) picked - ids else picked + ids
            }
            hit is Hit.OnUnit -> { from = null; unit = hit.unit; panel = Panel.Build }
            hit is Hit.OnRack -> (view as? View.Around)?.let { open(View.Point(it.id)) }
            hit is Hit.OnZone -> (view as? View.Around)?.let { panel = Panel.OfZone(it.id, hit.zone, hit.block, hit.home) }
            hit is Hit.OnNode && hit.node.shelf != null -> close()
            hit is Hit.OnNode -> {
                val n = hit.node
                // While a line is being led, the whole card of the map is its end.
                val end = n.spots.singleOrNull()?.end?.takeIf { start != null && it.block < 0 && fits(board, start, it) }
                // A second touch of the chosen card opens it, however slow it was.
                if (end != null) join(start!!, end) else if (n.door != null && shown != null && n.key == marks.card) dive(n.door!!) else {
                    from = null; picked = emptySet()
                    panel = n.device?.let { Panel.OfDevice(it.id) } ?: n.place?.let { Panel.OfPlace(it.id) } ?: n.peer?.let { Panel.OfPeer(it) } ?: Panel.OfBlock(n.block!!.id)
                }
            }
            hit is Hit.OnLine && view is View.Point -> {
                from = null
                // A cord is the same as the port it is in.
                panel = hit.line.wire?.let { x -> listOf(x.a, x.b).firstOrNull { w.block(it.block)?.type?.isBoard == true }?.let { e -> Panel.OfPort(if (e.socket[0] == 'a' && x.ports.isNotEmpty()) End(e.block, "a${x.ports.first()}") else e) } }
            }
            hit is Hit.OnLine -> { from = null; panel = hit.line.wire?.let { Panel.OfWire(it.id) } ?: Panel.OfBlock(hit.line.cable!!.id) }
            else -> { close(); if (!isSelecting) picked = emptySet() }
        }
    }

    // The card a panel tells about must not hide under that panel.
    LaunchedEffect(noticesHeight) { cover(shown != null); camera.clamp() }
    LaunchedEffect(shown, view.key) {
        cover(shown != null)
        val n = when (shown) { is Panel.OfBlock -> board.node(shown.id); is Panel.OfPort -> board.node(shown.port.block); is Panel.After -> board.node(shown.from.block); is Panel.OfFlow -> marks.lostAt?.let { board.node(it) }; is Panel.OfZone -> board.plan?.rooms?.firstOrNull { it.zone == shown.zone }?.at?.let { Node(it.x, it.y, it.width, it.height, emptyList(), emptyList(), shelf = Rack.Shelf(Rack.Panel.PATCH, 0, 0)) }; null -> null; else -> marks.card?.let { key -> board.nodes.firstOrNull { it.key == key } } }
        if (n == null || !camera.isPlaced) return@LaunchedEffect
        // The card must not run away from under a second quick tap.
        delay(350)
        camera.uncover(n)
    }

    val onFit = { cover(shown != null); camera.fit(board.bounds()) }
    val onBottleneck = {
        val hot = live.faults.firstOrNull() ?: w.blocks.filter { it.speed > 0 && it.type != BlockType.ANALYZER }.maxByOrNull { live.report.use(it) }?.takeIf { live.report.use(it) > 0.75 }?.id
        if (hot == null) say(res.getString(R.string.provider_no_bottleneck)) else look(hot, Panel.OfBlock(hot))
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("provider_screen")) {
        isWide = maxWidth > maxHeight
        val panelHeight = maxHeight * 0.52f
        ProviderCanvas(live, board, camera, marks, CanvasActions(
            onTap, onDive = ::dive, ::join, onMove = { to -> game.launch { Provider.move(it, to) } },
            onMoveCard = { n, x, y -> game.launch { world -> n.device?.let { Provider.moveDevice(world, it.id, board.unit(it, y)) } ?: Provider.movePlace(world, n.place!!.id, x, y) } }
        ), Modifier.fillMaxSize())

        Column(Modifier.align(Alignment.TopStart).fillMaxWidth(if (isWide) 0.6f else 1f).onSizeChanged { noticesHeight = it.height }.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBar(live, onBack = { if (up != null) open(up) else if (practice != null) leaveLesson() else onExit() }, onMoney = { panel = Panel.MoneyFlow }, onPoints = { panel = Panel.ResearchTree })
            Crumbs(w, view, practice != null) { open(it) }
            val place = view.place(w)
            if (view is View.Around || view is View.Point) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tabs(view is View.Point, isMarked = task != null && !isHere) { open(if (it) View.Point(place!!) else View.Around(place!!)) }
                Tool(Icons.Rounded.Speed, R.string.provider_bottleneck, "provider_bottleneck", onClick = onBottleneck)
                if (view is View.Around) Tool(Icons.Rounded.FitScreen, R.string.provider_fit, "provider_fit", onClick = onFit)
                Tool(Icons.AutoMirrored.Rounded.Undo, R.string.provider_undo, "provider_undo", isEnabled = live.canUndo) { scope.launch { game.undo() } }
                if (live.canRedo) Tool(Icons.AutoMirrored.Rounded.Redo, R.string.provider_redo, "provider_redo") { scope.launch { game.redo() } }
            }
            if (practice != null) PracticeNotice(live, practice, from != null, onCancel = ::close, onLook = {
                practice.lesson.trouble(live.report)?.let { actions.trace(it) }
                scope.launch { game.lookedAt() }
            }, onAnswer = { scope.launch { close(); game.showAnswer(); cover(false); camera.isPlaced = false } }, onAgain = { lesson(practice.number) }, onNext = { lesson(practice.number + 1) }, onLeave = ::leaveLesson)
            else Notices(live, step, view, from, onCancel = { from = null }, onGo = { open(it) })
            if (view is View.Around && shown == null) Legend(live, view.id)
        }
        if (view !is View.Around && view !is View.Point && (shown == null || !isWide)) Tools(live, board, camera, isSelecting, isPanelOpen = shown != null,
            Modifier.align(Alignment.TopEnd).padding(end = 8.dp, top = if (isWide) 8.dp else with(LocalDensity.current) { noticesHeight.toDp() }.coerceAtLeast(176.dp)),
            onFit = onFit, onBottleneck = onBottleneck,
            onSelect = if (view !is View.Inside) null else { { isSelecting = !isSelecting; picked = emptySet(); panel = null; from = null } },
            onArrange = (view as? View.Inside)?.let { v -> { scope.launch { game.edit { Provider.arrange(it, v.id) }; cover(shown != null); camera.isPlaced = false } } },
            onUndo = { scope.launch { game.undo() } }, onRedo = { scope.launch { game.redo() } })

        val body: @Composable ColumnScope.(Panel) -> Unit = { PanelBody(game, live, it, view, ai, hasAi, task, unit, actions, camera, ::find, onAsk) }
        Column(Modifier.align(if (isWide) Alignment.BottomStart else Alignment.BottomCenter).fillMaxWidth().padding(end = if (isWide && shown != null) 380.dp else 0.dp)) {
            SnackbarHost(snack, Modifier.padding(horizontal = 8.dp))
            if (isSelecting) SelectionBar(
                picked.size, onCopy = { w.blocks.filter { it.id in picked }.let { b -> if (b.isNotEmpty()) game.launch { Provider.copyOf(it, picked, b.minOf { it.x } + 60, b.minOf { it.y } + 60) } } },
                onDelete = { val ids = picked; picked = emptySet(); game.launch { Provider.remove(it, ids) } },
                onSave = { naming = picked }, onDone = { isSelecting = false; picked = emptySet() }
            )
            if (shown != null && !isWide) PanelBox(Modifier.fillMaxWidth().heightIn(max = panelHeight)) { body(shown) }
            else BottomBar(live, if (isHere) step else null) { from = null; unit = 0; panel = it; cover(true) }
        }
        if (shown != null && isWide) PanelBox(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(380.dp)) { body(shown) }
    }

    link?.let { (a, b) ->
        if (w.place(a) != null && w.place(b) != null) LinkDialog(live, a, b, { link = null }) { kind ->
            scope.launch {
                val t = game.edit { Provider.channel(it, a, b, kind) }
                if (t?.problem == null) say(res.getString(R.string.provider_channel_ready))
            }
        }
    }
    naming?.let { ids ->
        NameDialog(stringResource(R.string.provider_save_scheme), stringResource(R.string.provider_scheme_name, w.blueprints.size + 1), { naming = null }) { name ->
            actions.save(ids, name)
            isSelecting = false
            picked = emptySet()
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
    // An event stands in the line under the money from the warning to its end.
    News.Kind.EVENT -> null
}

@Composable
private fun PanelBox(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(modifier.testTag("provider_panel"), shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp, shadowElevation = 8.dp) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun PanelBody(
    game: ProviderGame, live: Live, panel: Panel, view: View, ai: ProviderAiState, hasAi: Boolean, step: Step?, unit: Int, act: PanelActions, camera: Camera, find: (Panel.OfFlow) -> FlowResult?, onAsk: (String) -> Unit
) {
    val w = live.world
    val scope = rememberCoroutineScope()
    when (panel) {
        Panel.Build -> when (view) {
            View.City -> {
                val name = stringResource(R.string.provider_new_place)
                CityBuildPanel(live, step, act) { kind ->
                    scope.launch {
                        val title = AppText.get(placeTitle(kind))
                        val t = game.edit { Provider.openPlace(it, kind, String.format(name, title, it.places.size + 1), camera.x + camera.width / 2 / camera.zoom - 110, camera.y + camera.height * 0.3f / camera.zoom) }
                        if (t != null && t.problem == null) t.world.places.last().let { p -> act.panel(Panel.OfPlace(p.id)); camera.fit(Board(t.world).bounds(), Camera.READABLE) }
                    }
                }
            }
            is View.Point, is View.Around -> PointBuildPanel(live, w.place(view.place(w)!!)!!, step, unit, act)
            is View.Inside -> BuildPanel(live, w.device(view.id)!!, step?.build, act)
        }
        Panel.Places -> PlacesPanel(live, act)
        Panel.Joints -> JointsPanel(live, act)
        Panel.ResearchTree -> ResearchPanel(live, act)
        Panel.OrderList -> {
            OrdersPanel(live, ai, hasAi, act, onTake = { o: Order ->
                scope.launch {
                    val t = game.edit { Provider.take(it, o.id, orderTitle(o), 0f, 260f) }
                    if (t != null && t.problem == null) t.world.places.lastOrNull { it.kind == PlaceKind.CLIENT }?.let { act.showPlace(it.id) }
                }
            }, onGo = act.showPlace, onAsk = onAsk)
            if (hasAi) AiModeButton(AiActivity.PROVIDER)
        }
        Panel.MoneyFlow -> MoneyPanel(live, act) { city -> act.panel(null); scope.launch { game.newCity(city) } }
        is Panel.OfBlock -> w.block(panel.id)?.let { BlockPanel(live, it, act) }
        is Panel.OfDevice -> DevicePanel(live, panel.id, act)
        is Panel.OfWire -> w.wires.firstOrNull { it.id == panel.id }?.let { WirePanel(live, it, act) }
        is Panel.OfPort -> PortPanel(live, panel.port, act)
        is Panel.OfZone -> w.place(panel.place)?.let { ZonePanel(live, it, panel.zone, panel.block, panel.home, act) }
        is Panel.After -> AfterPanel(live, panel.from, act)
        Panel.Lessons -> StandPanel(live, game.passed(), act)
        is Panel.OfPlace -> w.place(panel.id)?.let { PlacePanel(live, it, act) }
        is Panel.OfPeer -> PeerPanel(live, panel.peer, panel.place, act)
        is Panel.OfFlow -> find(panel)?.let { TracePanel(live, it, act) }
    }
}

/** Where the open scheme is: every level above can be touched. */
@Composable
private fun Crumbs(w: World, view: View, isPractice: Boolean, onOpen: (View) -> Unit) {
    val levels = generateSequence(view) { it.up(w) }.filter { !isPractice || it != View.City }.toList().asReversed()
    val scroll = rememberScrollState()
    // The name of the open scheme is seen whole, the levels above can be scrolled to.
    LaunchedEffect(view.key, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)) {
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            levels.forEachIndexed { i, v ->
                if (i > 0) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val isLast = i == levels.lastIndex
                TextButton(onClick = { if (!isLast) onOpen(v) }, modifier = Modifier.testTag("provider_level_$i")) {
                    Text(viewTitle(w, v), style = MaterialTheme.typography.labelLarge, maxLines = 1, color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Two pictures of one point. */
@Composable
private fun Tabs(isRack: Boolean, isMarked: Boolean, onPick: (Boolean) -> Unit) = Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)) {
    Row(Modifier.padding(3.dp)) {
        listOf(false to R.string.provider_tab_object, true to R.string.provider_tab_rack).forEach { (v, title) ->
            val isOn = v == isRack
            Box(Modifier.clip(RoundedCornerShape(11.dp)).background(if (isOn) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable(role = Role.Tab) { if (!isOn) onPick(v) }.heightIn(min = 40.dp).padding(horizontal = 14.dp).testTag(if (v) "provider_tab_rack" else "provider_tab_object"), contentAlignment = Alignment.Center) {
                BadgedBox(badge = { if (!isOn && isMarked) Badge() }) { Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = if (isOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** What the colours on the drawing of an object mean, and how many homes have each. */
@Composable
private fun Legend(live: Live, place: Int) {
    val counts = remember(live) { stateCounts(live, place) }.filterValues { it > 0 }.toSortedMap()
    if (counts.isNotEmpty()) Line(MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag("provider_legend"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            counts.forEach { (s, n) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(stateColor(s, MaterialTheme.colorScheme)))
                    Text(stringResource(stateTitle(s)) + " " + n, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** A task of the stand: look, heal, compare. The text folds away when it hides the scheme. */
@Composable
private fun PracticeNotice(live: Live, p: Practice, isLeading: Boolean, onCancel: () -> Unit, onLook: () -> Unit, onAnswer: () -> Unit, onAgain: () -> Unit, onNext: () -> Unit, onLeave: () -> Unit) {
    var isOpen by remember(p.number, p.step) { mutableStateOf(true) }
    val isDone = p.step == Practice.Step.DONE
    Line(if (isDone) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.testTag("provider_practice"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().clickable { isOpen = !isOpen }.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${p.number + 1}. " + stringResource(lessonTitle(p.number)), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.provider_lesson_step, p.step.ordinal + 1), style = MaterialTheme.typography.labelMedium)
                Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, stringResource(if (isOpen) R.string.provider_fold else R.string.provider_unfold), Modifier.size(22.dp))
            }
            if (isOpen && !isLeading) Text(stringResource(when (p.step) { Practice.Step.LOOK -> lessonLook(p.number); Practice.Step.HEAL -> lessonHeal(p.number); Practice.Step.DONE -> lessonDone(p.number) }), Modifier.testTag("provider_practice_text"), style = MaterialTheme.typography.bodyMedium)
            p.before.forEach { (f, before) ->
                val after = p.after[f] ?: before
                val value = if (p.step == Practice.Step.LOOK || figureValue(f, before) == figureValue(f, after)) figureValue(f, after) else figureValue(f, before) + " → " + figureValue(f, after)
                Text(stringResource(figureTitle(f)) + ": " + value, style = MaterialTheme.typography.labelLarge)
            }
            if (p.isNew) Text(stringResource(R.string.provider_lesson_points, p.lesson.points), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
            if (isLeading) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.provider_pick_target), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onCancel) { Text(stringResource(R.string.provider_cancel)) }
            } else if (isOpen) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (p.step) {
                    Practice.Step.LOOK -> Button(onClick = onLook, modifier = Modifier.testTag("provider_practice_look")) { Text(stringResource(if (p.lesson.trouble(live.report) == null) R.string.provider_lesson_go else R.string.provider_lesson_trouble)) }
                    Practice.Step.HEAL -> {
                        OutlinedButton(onClick = onAnswer, modifier = Modifier.testTag("provider_practice_answer")) { Text(stringResource(R.string.provider_lesson_answer)) }
                        OutlinedButton(onClick = onAgain) { Text(stringResource(R.string.provider_lesson_again)) }
                    }
                    Practice.Step.DONE -> {
                        if (p.number < Stand.lessons.lastIndex) Button(onClick = onNext, modifier = Modifier.testTag("provider_practice_next")) { Text(stringResource(R.string.provider_lesson_next)) }
                        OutlinedButton(onClick = onAgain) { Text(stringResource(R.string.provider_lesson_again)) }
                    }
                }
                TextButton(onClick = onLeave, modifier = Modifier.testTag("provider_practice_leave")) { Text(stringResource(R.string.provider_lesson_leave)) }
            }
        }
    }
}

@Composable
private fun Chip(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) = Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f), modifier = Modifier.heightIn(min = 40.dp).testTag(tag)) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun StatusBar(live: Live, onBack: () -> Unit, onMoney: () -> Unit, onPoints: () -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Surface(onClick = onBack, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f), modifier = Modifier.size(40.dp).testTag("provider_exit")) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.provider_back), Modifier.size(20.dp)) }
    }
    if (live.practice != null) {
        Chip({}, "provider_stand_on") { Text(stringResource(R.string.provider_stand), style = MaterialTheme.typography.labelLarge); Text(stringResource(R.string.provider_stand_paused), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return@Row
    }
    val net = live.money.net
    Chip(onMoney, "provider_money") {
        Text(credits(live.world.money), style = MaterialTheme.typography.labelLarge)
        Text((if (net >= 0) "+" else "−") + stringResource(R.string.provider_per_second, short(Math.abs(net))), style = MaterialTheme.typography.labelMedium, color = if (net >= 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
    }
    Chip(onPoints, "provider_points") {
        Icon(Icons.Rounded.Science, stringResource(R.string.provider_research), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Text(short(live.world.points), style = MaterialTheme.typography.labelLarge)
    }
    Text(stringResource(R.string.provider_clock, live.world.hour), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** One line under the money: what to do first, a wire being led, an event, or the job of a client. */
@Composable
private fun Notices(live: Live, step: Step?, view: View, from: End?, onCancel: () -> Unit, onGo: (View) -> Unit) {
    val w = live.world
    val event: Event? = w.events.firstOrNull { it.until != Long.MAX_VALUE }
    val site = w.orders.firstOrNull { it.place != null }
    if (event != null) Line(if (event.from > w.time) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer) {
        val title = stringResource(eventTitle(event.kind))
        Text(if (event.from > w.time) stringResource(R.string.provider_event_soon, title, (event.from - w.time).toInt()) else stringResource(R.string.provider_event_now, title, (event.until - w.time).toInt()), style = MaterialTheme.typography.bodyMedium)
    }
    when {
        from != null -> Line(MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.provider_pick_target), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onCancel) { Text(stringResource(R.string.provider_cancel)) }
            }
        }
        step != null -> Line(MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(step.text), Modifier.weight(1f, fill = false).testTag("provider_step"), style = MaterialTheme.typography.bodyMedium)
                if (step.view != view) TextButton(onClick = { onGo(step.view) }, modifier = Modifier.testTag("provider_step_go")) { Text(stringResource(R.string.provider_go)) }
            }
        }
        site != null -> Line(MaterialTheme.colorScheme.surfaceContainerHigh) { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Text(orderTitle(site), style = MaterialTheme.typography.labelLarge); OrderGoals(live, site) } }
    }
}

@Composable
private fun Line(color: Color, content: @Composable () -> Unit) = Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.95f), modifier = Modifier.widthIn(max = 460.dp)) { Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { content() } }

@Composable
private fun Tools(
    live: Live, board: Board, camera: Camera, isSelecting: Boolean, isPanelOpen: Boolean, modifier: Modifier,
    onFit: () -> Unit, onBottleneck: () -> Unit, onSelect: (() -> Unit)?, onArrange: (() -> Unit)?, onUndo: () -> Unit, onRedo: () -> Unit
) = Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // Networks of the stand are small, and a map of them would only hide the next outlet.
    if (!isPanelOpen && live.practice == null) MiniMap(board, camera, live.faults, Modifier.size(104.dp, 76.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)))
    Tool(Icons.Rounded.Speed, R.string.provider_bottleneck, "provider_bottleneck", onClick = onBottleneck)
    Tool(Icons.Rounded.FitScreen, R.string.provider_fit, "provider_fit", onClick = onFit)
    if (isPanelOpen) return@Column
    if (onSelect != null) Tool(Icons.Rounded.HighlightAlt, R.string.provider_select, "provider_select", isOn = isSelecting, onClick = onSelect)
    if (onArrange != null) Tool(Icons.Rounded.AccountTree, R.string.provider_arrange, "provider_arrange", onClick = onArrange)
    Tool(Icons.AutoMirrored.Rounded.Undo, R.string.provider_undo, "provider_undo", isEnabled = live.canUndo, onClick = onUndo)
    if (live.canRedo) Tool(Icons.AutoMirrored.Rounded.Redo, R.string.provider_redo, "provider_redo", onClick = onRedo)
}

@Composable
private fun Tool(icon: ImageVector, title: Int, tag: String, isOn: Boolean = false, isEnabled: Boolean = true, onClick: () -> Unit) = Surface(
    onClick = onClick, enabled = isEnabled, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(44.dp).testTag(tag),
    color = if (isOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
) { Box(contentAlignment = Alignment.Center) { Icon(icon, stringResource(title), Modifier.size(22.dp), tint = if (isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline) } }

@Composable
private fun BottomBar(live: Live, step: Step?, onPanel: (Panel) -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.97f)) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        val w = live.world
        BarItem(Icons.Rounded.AddBox, R.string.provider_build, "provider_build", isMarked = step != null && (step.build != null || step.isCase || step.peer != null)) { onPanel(Panel.Build) }
        if (live.practice != null) {
            BarItem(Icons.Rounded.School, R.string.provider_stand_short, "provider_stand") { onPanel(Panel.Lessons) }
            return@Row
        }
        BarItem(Icons.Rounded.Apartment, R.string.provider_places, "provider_places") { onPanel(Panel.Places) }
        BarItem(Icons.Rounded.Hub, R.string.provider_joints, "provider_joints") { onPanel(Panel.Joints) }
        val canStudy = com.warfarellen.netops.arena.engine.provider.Research.entries.any { r -> r !in w.research && w.points >= r.cost && r.before?.let { it in w.research } != false }
        BarItem(Icons.Rounded.Science, R.string.provider_research, "provider_research", isMarked = canStudy && step == null) { onPanel(Panel.ResearchTree) }
        BarItem(Icons.AutoMirrored.Rounded.Assignment, R.string.provider_orders, "provider_orders", count = w.orders.size) { onPanel(Panel.OrderList) }
        BarItem(Icons.Rounded.School, R.string.provider_stand_short, "provider_stand") { onPanel(Panel.Lessons) }
    }
}

@Composable
private fun BarItem(icon: ImageVector, title: Int, tag: String, isMarked: Boolean = false, count: Int = 0, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).widthIn(min = 48.dp).heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 4.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally
) {
    BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } else if (isMarked) Badge() }) { Icon(icon, null, Modifier.size(24.dp), tint = if (isMarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(stringResource(title), style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center, color = if (isMarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SelectionBar(count: Int, onCopy: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit, onDone: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.provider_selected, count), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = onDone, modifier = Modifier.testTag("provider_select_done")) { Text(stringResource(R.string.provider_done)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSave, enabled = count > 0, modifier = Modifier.testTag("provider_save")) { Text(stringResource(R.string.provider_save_scheme)) }
            OutlinedButton(onClick = onCopy, enabled = count > 0) { Text(stringResource(R.string.provider_copy_blocks)) }
            OutlinedButton(onClick = onDelete, enabled = count > 0) { Text(stringResource(R.string.provider_delete)) }
        }
    }
}

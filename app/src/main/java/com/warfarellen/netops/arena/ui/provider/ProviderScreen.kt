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
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Dashboard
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
import androidx.compose.ui.platform.LocalContext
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
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Event
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.News
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import com.warfarellen.netops.arena.provider.ProviderGame
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.LoadingPage
import kotlinx.coroutines.launch

private sealed interface Panel {
    data object Build : Panel
    data object Places : Panel
    data object Schemes : Panel
    data object ResearchTree : Panel
    data object OrderList : Panel
    data object MoneyFlow : Panel
    data class OfBlock(val id: Int) : Panel
    data class OfDevice(val id: Int) : Panel
    data class OfWire(val id: Int) : Panel
    data class OfPlace(val id: Int) : Panel
    /** A flow is looked up again every second: its figures change, its ends do not. */
    data class OfFlow(val traffic: Traffic, val from: Int?, val to: Int?) : Panel
}

/** The game "Own provider": the network on a big canvas, everything else lies over it. */
@Composable
fun ProviderScreen(game: ProviderGame, ai: ProviderAiState, hasAi: Boolean, onAsk: (String) -> Unit, onExit: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    // Seconds are counted only while the player looks at the network.
    LaunchedEffect(game, owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { game.run() } }
    val live = game.live.collectAsStateWithLifecycle().value ?: return LoadingPage()
    ProviderContent(game, live, ai, hasAi, onAsk, onExit)
}

@Composable
private fun ProviderContent(game: ProviderGame, live: Live, ai: ProviderAiState, hasAi: Boolean, onAsk: (String) -> Unit, onExit: () -> Unit) {
    val w = live.world
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val snack = remember { SnackbarHostState() }
    val camera = rememberSaveable(saver = Camera.Saver) { Camera() }
    val board = remember(w.blocks, w.wires, w.devices, w.places) { Board(w) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var from by remember { mutableStateOf<End?>(null) }
    var isSelecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var link by remember { mutableStateOf<Pair<End, End>?>(null) }
    var naming by remember { mutableStateOf<Pair<Set<Int>, Boolean>?>(null) }
    val away by game.away.collectAsStateWithLifecycle()
    val step = firstStep(w)
    var isWide by remember { mutableStateOf(false) }

    fun say(text: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(text, duration = SnackbarDuration.Short) } }
    LaunchedEffect(game) { game.problems.collect { snack.currentSnackbarData?.dismiss(); launch { snack.showSnackbar(res.getString(problemText(it))) } } }
    LaunchedEffect(game) { game.news.collect { n -> newsText(n)?.let { text -> launch { snack.showSnackbar(text, duration = SnackbarDuration.Short) } } } }

    fun close() { panel = null; from = null }
    fun cover(isOpen: Boolean) {
        camera.top = if (isWide) 20f else 130f
        camera.bottom = if (isOpen && !isWide) camera.height * 0.52f else 64f
        camera.right = if (isOpen && isWide) 380f else 56f
    }
    // The network may have changed since this frame was drawn: a new point is looked for in the newest one.
    fun goTo(block: Int) { cover(true); game.live.value?.world?.let { Board(it).node(block) }?.let { camera.lookAt(it.x + it.width / 2, it.y + it.height / 2, maxOf(camera.zoom, 0.8f)) } }
    fun goToPlace(id: Int, isOpen: Boolean = panel != null) { cover(isOpen); game.live.value?.world?.let { Board(it) }?.let { b -> if (b.world.place(id) != null) camera.fit(b.bounds(id), Camera.READABLE) } }
    fun nearest() = board.placeNear(camera.x + camera.width / 2 / camera.zoom, camera.y + camera.height / 2 / camera.zoom)
    fun join(a: End, b: End) {
        from = null
        val x = w.block(a.block)?.place
        val y = w.block(b.block)?.place
        if (x != y && Provider.fits(w, a, b) == null) link = a to b else scope.launch { game.edit { Provider.join(it, a, b) } }
    }
    fun find(p: Panel.OfFlow): FlowResult? = live.report.flows.firstOrNull { it.flow.traffic == p.traffic && it.flow.from == p.from && it.flow.to == p.to && !it.flow.isDevice }
    fun build(type: BlockType) {
        val p = nearest() ?: return
        // In the middle of what the player sees, or in the point they look at from afar.
        // The first blocks go into one column beside the people, so that the whole network fits on a phone.
        val guided = if (step?.build != type) null else when (type) { BlockType.PORTS -> 70f; BlockType.COPY -> 300f; else -> 450f }
        val x = if (guided != null) p.x + 290 else camera.x + camera.width / 2 / camera.zoom - 95
        val y = if (guided != null) p.y + guided else camera.y + camera.height * 0.35f / camera.zoom - 60
        scope.launch {
            val t = game.edit { Provider.build(it, type, p.id, if (p.holds(x, y)) x else p.x + p.width / 2 - 95, if (p.holds(x, y)) y else p.y + p.height / 2 - 60) } ?: return@launch
            if (t.problem == null) t.world.blocks.last().let { b -> if (!isWide) panel = null; cover(isWide); camera.reveal(Board(t.world), b.id); if (step == null) picked = setOf(b.id) }
        }
    }
    val actions = PanelActions(
        edit = { op -> game.launch(op) }, build = ::build, showBlock = { id -> panel = Panel.OfBlock(id); goTo(id) }, showPlace = { id -> panel = Panel.OfPlace(id); goToPlace(id, true) },
        showResearch = { panel = Panel.ResearchTree }, trace = { f -> panel = Panel.OfFlow(f.flow.traffic, f.flow.from, f.flow.to) }, close = ::close
    )
    BackHandler(enabled = panel != null || from != null || isSelecting) { if (from != null) from = null else if (panel != null) panel = null else { isSelecting = false; picked = emptySet() } }

    // What the panel is about may have gone: a removed block, a finished job.
    val shown = when (val p = panel) {
        is Panel.OfBlock -> p.takeIf { w.block(p.id) != null }
        is Panel.OfDevice -> p.takeIf { w.devices.any { it.id == p.id } }
        is Panel.OfWire -> p.takeIf { w.wires.any { it.id == p.id } }
        is Panel.OfPlace -> p.takeIf { w.place(p.id) != null }
        is Panel.OfFlow -> p.takeIf { find(p) != null }
        else -> p
    }
    val path = (shown as? Panel.OfFlow)?.let { find(it)?.trace?.path() }.orEmpty()
    val marks = Marks(
        blocks = picked + setOfNotNull((shown as? Panel.OfBlock)?.id) + ((shown as? Panel.OfDevice)?.let { d -> w.blocks.filter { it.device == d.id }.map { it.id } }.orEmpty()),
        wire = (shown as? Panel.OfWire)?.id, place = (shown as? Panel.OfPlace)?.id, from = from,
        hints = if (from == null) setOfNotNull(step?.from, step?.to) else setOfNotNull(step?.to),
        path = path.map { it.block }.distinct(),
        pathWires = path.mapNotNull { s -> s.socket?.let { w.wireAt(s.block, it)?.id } }.toSet(), lostAt = path.lastOrNull()?.takeIf { it.reason != null }?.block, isSelecting = isSelecting
    )
    val onTap: (Hit) -> Unit = { hit ->
        val start = from
        when {
            hit is Hit.OnSpot && !isSelecting -> when {
                start == null -> { from = hit.spot.end; panel = null }
                start == hit.spot.end -> from = null
                else -> if (fits(board, start, hit.spot.end)) join(start, hit.spot.end) else from = hit.spot.end
            }
            isSelecting && (hit is Hit.OnNode || hit is Hit.OnSpot) -> {
                val ids = (hit as? Hit.OnNode)?.node?.ids ?: setOf((hit as Hit.OnSpot).spot.end.block)
                picked = if (picked.containsAll(ids)) picked - ids else picked + ids
            }
            hit is Hit.OnNode -> { from = null; picked = emptySet(); panel = hit.node.device?.let { Panel.OfDevice(it.id) } ?: Panel.OfBlock(hit.node.block!!.id) }
            hit is Hit.OnWire -> { from = null; panel = Panel.OfWire(hit.wire.id) }
            hit is Hit.OnHeader -> if (camera.isFar) goToPlace(hit.place.id) else { from = null; panel = Panel.OfPlace(hit.place.id) }
            else -> { close(); if (!isSelecting) picked = emptySet() }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().testTag("provider_screen")) {
        isWide = maxWidth > maxHeight
        val panelHeight = maxHeight * 0.52f
        ProviderCanvas(live, board, camera, marks, CanvasActions(
            onTap, ::join,
            onMove = { to, device -> game.launch { world -> if (device != null) to.values.first().let { Provider.moveDevice(world, device, it.first, it.second) } else Provider.move(world, to) } },
            onMovePlace = { id, x, y -> game.launch { Provider.movePlace(it, id, x, y) } }
        ), Modifier.fillMaxSize())

        Column(Modifier.align(Alignment.TopStart).fillMaxWidth(if (isWide) 0.6f else 1f).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBar(live, onExit, onMoney = { panel = Panel.MoneyFlow }, onPoints = { panel = Panel.ResearchTree })
            Notices(live, step, from, onCancel = { from = null })
        }
        if (shown == null || !isWide) Tools(live, board, camera, isSelecting, isPanelOpen = shown != null,
            Modifier.align(Alignment.TopEnd).padding(end = 8.dp, top = if (isWide) 8.dp else 132.dp),
            onFit = { cover(shown != null); camera.fit(board.bounds()) },
            onBottleneck = {
                val hot = w.blocks.filter { it.speed > 0 && it.type != BlockType.ANALYZER }.maxByOrNull { live.report.use(it) }?.takeIf { live.report.use(it) > 0.75 }?.id
                    ?: live.services.filter { it.value.quality < 0.8 }.minByOrNull { it.value.quality }?.let { it.value.worst?.block ?: it.key }
                if (hot == null) say(res.getString(R.string.provider_no_bottleneck)) else { goTo(hot); panel = Panel.OfBlock(hot) }
            },
            onSelect = { isSelecting = !isSelecting; picked = emptySet(); panel = null; from = null },
            onUndo = { scope.launch { game.undo() } }, onRedo = { scope.launch { game.redo() } })

        Column(Modifier.align(if (isWide) Alignment.BottomStart else Alignment.BottomCenter).fillMaxWidth().padding(end = if (isWide && shown != null) 380.dp else 0.dp)) {
            SnackbarHost(snack, Modifier.padding(horizontal = 8.dp))
            if (isSelecting) SelectionBar(
                picked.size, onCopy = {
                    val first = picked.firstOrNull()?.let { w.block(it) }
                    val place = nearest()
                    if (first != null && place != null) game.launch { Provider.copyOf(it, picked, place.id, if (first.place == place.id) first.x + 60 else place.x + 60, if (first.place == place.id) first.y + 60 else place.y + 80) }
                },
                onDelete = { val ids = picked; picked = emptySet(); game.launch { Provider.remove(it, ids) } },
                onFold = { naming = picked to true }, onSave = { naming = picked to false }, onDone = { isSelecting = false; picked = emptySet() }
            )
            if (shown != null && !isWide) PanelBox(Modifier.fillMaxWidth().heightIn(max = panelHeight)) { PanelBody(game, live, shown, ai, hasAi, step, nearest(), actions, ::find, onAsk, { goToPlace(it) }, { ids -> isSelecting = true; picked = ids; panel = null }, { ids, name -> game.launch { Provider.save(it, ids, name) }; say(res.getString(R.string.provider_scheme_saved, name)) }, { panel = it }) }
            else BottomBar(live, step, { panel = it })
        }
        if (shown != null && isWide) PanelBox(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(380.dp)) { PanelBody(game, live, shown, ai, hasAi, step, nearest(), actions, ::find, onAsk, { goToPlace(it) }, { ids -> isSelecting = true; picked = ids; panel = null }, { ids, name -> game.launch { Provider.save(it, ids, name) }; say(res.getString(R.string.provider_scheme_saved, name)) }, { panel = it }) }
    }

    link?.let { (a, b) ->
        val x = w.block(a.block)?.place
        val y = w.block(b.block)?.place
        if (x != null && y != null) LinkDialog(live, x, y, { link = null }) { kind: Link -> scope.launch { game.edit { Provider.join(it, a, b, kind) } } }
    }
    naming?.let { (ids, isFold) ->
        NameDialog(stringResource(if (isFold) R.string.provider_fold else R.string.provider_save_scheme), stringResource(R.string.provider_scheme_name, w.blueprints.size + w.devices.size + 1), { naming = null }) { name ->
            game.launch { if (isFold) Provider.fold(it, ids, name) else Provider.save(it, ids, name) }
            if (!isFold) say(res.getString(R.string.provider_scheme_saved, name))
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
    game: ProviderGame, live: Live, panel: Panel, ai: ProviderAiState, hasAi: Boolean, step: Step?, near: com.warfarellen.netops.arena.engine.provider.Place?, act: PanelActions, find: (Panel.OfFlow) -> FlowResult?,
    onAsk: (String) -> Unit, goToPlace: (Int) -> Unit, onSelect: (Set<Int>) -> Unit, onSave: (Set<Int>, String) -> Unit, onPanel: (Panel?) -> Unit
) {
    val w = live.world
    val scope = rememberCoroutineScope()
    when (panel) {
        Panel.Build -> BuildPanel(live, step?.build, act, near)
        Panel.Places -> {
            val name = stringResource(R.string.provider_new_place)
            PlacesPanel(live, act) { kind ->
                scope.launch {
                    val title = AppText.get(placeTitle(kind))
                    val t = game.edit { Provider.openPlace(it, kind, String.format(name, title, it.places.size + 1), near?.x ?: 0f, (near?.y ?: 0f) + 400) }
                    if (t != null && t.problem == null) { onPanel(null); t.world.places.last().let { p -> goToPlaceOf(p.id, goToPlace) } }
                }
            }
        }
        Panel.Schemes -> SchemesPanel(live, act) { i -> near?.let { p -> game.launch { world -> world.blueprints.getOrNull(i)?.let { Provider.stamp(world, it, p.id, p.x + 240, p.y + 80, isFolded = false) } ?: com.warfarellen.netops.arena.engine.provider.Turn(world) }; onPanel(null) } }
        Panel.ResearchTree -> ResearchPanel(live, act)
        Panel.OrderList -> {
            OrdersPanel(live, ai, hasAi, act, onTake = { o: Order ->
                scope.launch {
                    val t = game.edit { Provider.take(it, o.id, orderTitle(o), near?.x ?: 0f, (near?.y ?: 0f) + 400) }
                    if (t != null && t.problem == null) { onPanel(null); t.world.places.lastOrNull { it.kind == PlaceKind.CLIENT }?.let { goToPlaceOf(it.id, goToPlace) } }
                }
            }, onGo = { onPanel(null); goToPlace(it) }, onAsk = onAsk)
            if (hasAi) AiModeButton(AiActivity.PROVIDER)
        }
        Panel.MoneyFlow -> MoneyPanel(live, act) { city -> onPanel(null); scope.launch { game.newCity(city) } }
        is Panel.OfBlock -> w.block(panel.id)?.let { BlockPanel(live, it, act) }
        is Panel.OfDevice -> DevicePanel(live, panel.id, act, onSave)
        is Panel.OfWire -> w.wires.firstOrNull { it.id == panel.id }?.let { WirePanel(live, it, act) }
        is Panel.OfPlace -> w.place(panel.id)?.let { p -> PlacePanel(live, p, act) { onSelect(w.blocks.filter { it.place == p.id && !it.type.isOwnedByPlace }.map { it.id }.toSet()) } }
        is Panel.OfFlow -> find(panel)?.let { TracePanel(live, it, act) }
    }
}

private fun goToPlaceOf(id: Int, go: (Int) -> Unit) = go(id)

@Composable
private fun Chip(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) = Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f), modifier = Modifier.heightIn(min = 40.dp).testTag(tag)) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun StatusBar(live: Live, onExit: () -> Unit, onMoney: () -> Unit, onPoints: () -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Surface(onClick = onExit, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f), modifier = Modifier.size(40.dp).testTag("provider_exit")) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.provider_back), Modifier.size(20.dp)) }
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
private fun Notices(live: Live, step: Step?, from: End?, onCancel: () -> Unit) {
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
        step != null -> Line(MaterialTheme.colorScheme.primaryContainer) { Text(stringResource(step.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("provider_step")) }
        site != null -> Line(MaterialTheme.colorScheme.surfaceContainerHigh) { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Text(orderTitle(site), style = MaterialTheme.typography.labelLarge); OrderGoals(live, site) } }
    }
}

@Composable
private fun Line(color: Color, content: @Composable () -> Unit) = Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.95f), modifier = Modifier.widthIn(max = 460.dp)) { Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { content() } }

@Composable
private fun Tools(
    live: Live, board: Board, camera: Camera, isSelecting: Boolean, isPanelOpen: Boolean, modifier: Modifier,
    onFit: () -> Unit, onBottleneck: () -> Unit, onSelect: () -> Unit, onUndo: () -> Unit, onRedo: () -> Unit
) = Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (!isPanelOpen) MiniMap(live, board, camera, Modifier.size(104.dp, 76.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)))
    Tool(Icons.Rounded.Speed, R.string.provider_bottleneck, "provider_bottleneck", onClick = onBottleneck)
    Tool(Icons.Rounded.FitScreen, R.string.provider_fit, "provider_fit", onClick = onFit)
    if (isPanelOpen) return@Column
    Tool(Icons.Rounded.HighlightAlt, R.string.provider_select, "provider_select", isOn = isSelecting, onClick = onSelect)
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
        BarItem(Icons.Rounded.AddBox, R.string.provider_build, "provider_build", isMarked = step?.build != null) { onPanel(Panel.Build) }
        BarItem(Icons.Rounded.Apartment, R.string.provider_places, "provider_places") { onPanel(Panel.Places) }
        BarItem(Icons.Rounded.Dashboard, R.string.provider_schemes, "provider_schemes") { onPanel(Panel.Schemes) }
        val canStudy = com.warfarellen.netops.arena.engine.provider.Research.entries.any { r -> r !in w.research && w.points >= r.cost && r.before?.let { it in w.research } != false }
        BarItem(Icons.Rounded.Science, R.string.provider_research, "provider_research", isMarked = canStudy && step == null) { onPanel(Panel.ResearchTree) }
        BarItem(Icons.AutoMirrored.Rounded.Assignment, R.string.provider_orders, "provider_orders", count = w.orders.size) { onPanel(Panel.OrderList) }
    }
}

@Composable
private fun BarItem(icon: ImageVector, title: Int, tag: String, isMarked: Boolean = false, count: Int = 0, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).widthIn(min = 62.dp).heightIn(min = 48.dp).padding(4.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally
) {
    BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } else if (isMarked) Badge() }) { Icon(icon, null, Modifier.size(24.dp), tint = if (isMarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(stringResource(title), style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center, color = if (isMarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SelectionBar(count: Int, onCopy: () -> Unit, onDelete: () -> Unit, onFold: () -> Unit, onSave: () -> Unit, onDone: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.provider_selected, count), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = onDone, modifier = Modifier.testTag("provider_select_done")) { Text(stringResource(R.string.provider_done)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onFold, enabled = count > 1, modifier = Modifier.testTag("provider_fold")) { Text(stringResource(R.string.provider_fold)) }
            OutlinedButton(onClick = onSave, enabled = count > 0, modifier = Modifier.testTag("provider_save")) { Text(stringResource(R.string.provider_save_scheme)) }
            OutlinedButton(onClick = onCopy, enabled = count > 0) { Text(stringResource(R.string.provider_copy_blocks)) }
            OutlinedButton(onClick = onDelete, enabled = count > 0) { Text(stringResource(R.string.provider_delete)) }
        }
    }
}

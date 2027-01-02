package com.warfarellen.netops.arena.ui.provider

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Area
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.EventKind
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Peers
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Streets
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where the player looks: the left top corner of the screen on the canvas and the zoom, 1 is one dp for a unit. */
@Stable
internal class Camera(x: Float = -40f, y: Float = -90f, zoom: Float = 0.8f) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var zoom by mutableFloatStateOf(zoom)
    /** Size of the canvas in dp. */
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
    /** What the bars and an open panel cover, in dp. */
    var top = 12f
    var bottom = 76f
    var right = 0f
    /** False until the scheme has been shown whole for the first time. */
    var isPlaced by mutableStateOf(false)
    /** The open scheme, and where the player looked at the others. */
    private var key = ""
    private val memory = HashMap<String, List<Float>>()

    /** Every scheme remembers its own position and zoom. */
    fun turnTo(next: String) {
        if (next == key) return
        if (key.isNotEmpty() && isPlaced) memory[key] = listOf(x, y, zoom)
        key = next
        val m = memory[next]
        isPlaced = m != null
        if (m != null) { x = m[0]; y = m[1]; zoom = m[2] }
    }

    fun lookAt(cx: Float, cy: Float, z: Float = zoom) {
        zoom = z.coerceIn(MIN, MAX)
        x = cx - (width - right) / 2 / zoom
        y = cy - (top + height - bottom) / 2 / zoom
    }

    /** Shows the whole rectangle in what the bars and the panel leave free. */
    fun fit(b: FloatArray, least: Float = MIN) {
        if (width <= 0 || height <= 0) return
        val free = (height - top - bottom).coerceAtLeast(height * 0.25f)
        val z = minOf((width - right) / (b[2] - b[0] + 60), free / (b[3] - b[1] + 40)).coerceIn(least, 1f)
        // What does not fit at a readable size is shown from its left top corner.
        lookAt(minOf((b[0] + b[2]) / 2, b[0] + (width - right) / 2 / z), minOf((b[1] + b[3]) / 2, b[1] + free / 2 / z), z)
        isPlaced = true
    }

    fun zoomAt(factor: Float, px: Float, py: Float) {
        val wx = x + px / zoom
        val wy = y + py / zoom
        zoom = (zoom * factor).coerceIn(MIN, MAX)
        x = wx - px / zoom
        y = wy - py / zoom
    }

    companion object {
        const val MIN = 0.2f
        const val MAX = 2.2f
        /** The map is opened at least at this zoom. */
        const val READABLE = 0.3f
        val Saver: Saver<Camera, Any> = listSaver(
            save = { c -> c.key.let { k -> if (c.isPlaced) c.memory[k] = listOf(c.x, c.y, c.zoom) }; listOf(c.key) + c.memory.flatMap { (k, v) -> listOf(k, v.joinToString(",")) } },
            restore = { l -> Camera().apply { l.drop(1).chunked(2).forEach { (k, v) -> memory[k] = v.split(',').map { it.toFloat() } }; turnTo(l.first()) } }
        )
    }
}

/** What the canvas tells the screen. */
internal class CanvasActions(
    val onTap: (Hit) -> Unit,
    /** Two cards, and the streets the finger went through between them. */
    val onJoin: (End, End, List<Int>) -> Unit,
    /** A point has been moved. */
    val onMoveCard: (Node, Float, Float) -> Unit
)

/** What is marked on the map now. */
internal class Marks(
    /** The card or the channel whose panel is open. */
    val card: String? = null,
    val wire: Int? = null,
    /** The card the first steps ask to touch. */
    val hint: String? = null,
    /** Blocks where packets are lost: their points get a red mark. */
    val faults: Set<Int> = emptySet(),
    /** The card from which the player leads a line by taps. */
    val from: End? = null
)

private class Dragging {
    /** A point on the move. */
    var card by mutableStateOf<String?>(null)
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    var wireFrom by mutableStateOf<Spot?>(null)
    var wx by mutableFloatStateOf(0f)
    var wy by mutableFloatStateOf(0f)
    /** Crossings a cable has been led through. */
    var path by mutableStateOf<List<Int>>(emptyList())
    fun clear() { card = null; dx = 0f; dy = 0f; wireFrom = null; path = emptyList() }
}

@Composable
internal fun ProviderCanvas(live: Live, board: Board, camera: Camera, marks: Marks, actions: CanvasActions, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val colors = MaterialTheme.colorScheme
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val measurer = remember(resolver, direction) { TextMeasurer(resolver, Density(TEXT_SCALE), direction, 900) }
    val drag = remember { Dragging() }
    val now by rememberUpdatedState(board)
    val marksNow by rememberUpdatedState(marks)
    val act by rememberUpdatedState(actions)
    val phase by rememberInfiniteTransition(label = "traffic").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val label = AppText.get(R.string.provider_canvas_label, live.world.places.size, live.world.blocks.size, perSecond(live.money.net))
    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun wx(o: Offset) = camera.x + o.x / density / camera.zoom
            fun wy(o: Offset) = camera.y + o.y / density / camera.zoom
            val slop = 16f / camera.zoom.coerceAtLeast(0.5f)
            val hit = now.hit(wx(down.position), wy(down.position), slop)
            var moved = 0f
            var isPan = false
            var isMulti = false
            var last = down.position
            var tap: Hit? = null
            while (true) {
                val event = try { withTimeout(if (drag.wireFrom != null || drag.card != null) 16L else 60_000L) { awaitPointerEvent() } } catch (_: PointerEventTimeoutCancellationException) { null }
                if (event == null) {
                    // A finger at the edge moves the canvas under it.
                    val edge = 44f * density
                    val sx = when { last.x < edge -> -1f; last.x > size.width - edge -> 1f; else -> 0f } * 7f / camera.zoom
                    val sy = when { last.y < edge -> -1f; last.y > size.height - edge -> 1f; else -> 0f } * 7f / camera.zoom
                    if (sx != 0f || sy != 0f) {
                        camera.x += sx; camera.y += sy
                        if (drag.wireFrom != null) { drag.wx = wx(last); drag.wy = wy(last); drag.path = now.follow(drag.path, drag.wx, drag.wy) } else { drag.dx += sx; drag.dy += sy }
                    }
                    continue
                }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size > 1) {
                    isMulti = true
                    drag.clear()
                    val c = event.calculateCentroid()
                    val pan = event.calculatePan()
                    camera.x -= pan.x / density / camera.zoom
                    camera.y -= pan.y / density / camera.zoom
                    if (c != Offset.Unspecified) camera.zoomAt(event.calculateZoom(), c.x / density, c.y / density)
                    event.changes.forEach { it.consume() }
                    continue
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                if (pressed.isEmpty() || change.changedToUp()) {
                    val from = drag.wireFrom
                    when {
                        isMulti -> Unit
                        from != null -> {
                            // The finger may have moved since the last frame: the wire ends where it was lifted.
                            drag.wx = wx(change.position); drag.wy = wy(change.position)
                            val target = now.hit(drag.wx, drag.wy, slop * 1.4f)
                            val end = (target as? Hit.OnSpot)?.spot?.end ?: (target as? Hit.OnNode)?.node?.spot?.end?.takeIf { fits(now, from.end, it) }
                            if (end != null && end != from.end) {
                                val to = Board.placeOf(end)?.let { now.world.place(it) }?.let { Streets.of(it) }
                                act.onJoin(from.end, end, if (to == null || drag.path.isEmpty()) emptyList() else now.follow(drag.path, Streets.x(to), Streets.y(to)))
                            }
                        }
                        drag.card != null -> now.nodes.firstOrNull { it.key == drag.card }?.let { act.onMoveCard(it, it.x + drag.dx, it.y + drag.dy) }
                        !isPan -> tap = hit
                    }
                    drag.clear()
                    change.consume()
                    break
                }
                if (isMulti || !change.positionChanged()) continue
                val delta = change.position - last
                last = change.position
                moved += hypot(delta.x, delta.y)
                if (moved < viewConfiguration.touchSlop) continue
                if (!isPan && drag.wireFrom == null && drag.card == null) when {
                    hit is Hit.OnSpot -> { drag.wireFrom = hit.spot; drag.path = Board.placeOf(hit.spot.end)?.takeIf { now.hasStreets }?.let { now.world.place(it) }?.let { listOf(Streets.of(it)) }.orEmpty() }
                    hit is Hit.OnNode && hit.node.place != null -> drag.card = hit.node.key
                    else -> isPan = true
                }
                when {
                    drag.wireFrom != null -> { drag.wx = wx(change.position); drag.wy = wy(change.position); drag.path = now.follow(drag.path, drag.wx, drag.wy) }
                    isPan -> { camera.x -= delta.x / density / camera.zoom; camera.y -= delta.y / density / camera.zoom }
                    else -> { drag.dx += delta.x / density / camera.zoom; drag.dy += delta.y / density / camera.zoom }
                }
                change.consume()
            }
            tap?.let { act.onTap(it) }
        }
    }
    LaunchedEffect(camera.isPlaced, camera.width > 0) { if (!camera.isPlaced) camera.fit(now.bounds(), Camera.READABLE) }
    Box(modifier.clipToBounds().testTag("provider_canvas").semantics { contentDescription = label }
        .onSizeChanged { camera.width = it.width / density; camera.height = it.height / density }.then(gestures)) {
        val painter = remember(live, board, colors, measurer) { Painter(live, board, colors, measurer) }
        // Lines move all the time, blocks change once a second: two layers keep the work small.
        Canvas(Modifier.fillMaxSize()) { world(camera, density) { painter.grid(this, camera); if (board.hasStreets) painter.streets(this, camera); painter.wires(this, camera, marks, phase) { n -> shift(drag, n) } } }
        Canvas(Modifier.fillMaxSize()) {
            world(camera, density) {
                painter.nodes(this, camera, marks, drag.wireFrom?.end ?: marks.from) { n -> shift(drag, n) }
                drag.wireFrom?.let { s ->
                    val path = drag.path
                    if (path.size > 1) painter.led(this, path, Offset(drag.wx, drag.wy)) else drawLine(colors.primary, Offset(s.x, s.y), Offset(drag.wx, drag.wy), 3f / camera.zoom.coerceAtMost(1f), StrokeCap.Round)
                    drawCircle(colors.primary, 7f, Offset(drag.wx, drag.wy))
                }
            }
        }
    }
}

private fun shift(drag: Dragging, n: Node): Pair<Float, Float> = if (n.key == drag.card) drag.dx to drag.dy else 0f to 0f

private fun DrawScope.world(camera: Camera, density: Float, block: DrawScope.() -> Unit) = withTransform({
    scale(density * camera.zoom, density * camera.zoom, Offset.Zero)
    translate(-camera.x, -camera.y)
}) { block() }

/** Text is measured bigger than one unit, so that it stays sharp when the canvas is zoomed in. */
private const val TEXT_SCALE = 3f
internal fun loadColor(use: Double, c: ColorScheme): Color = when { use > 0.97 -> c.error; use > 0.75 -> c.tertiary; else -> c.secondary }

/** Draws one state of the network. Everything is in units of the canvas. */
internal class Painter(val live: Live, val board: Board?, val c: ColorScheme, val measurer: TextMeasurer) {
    private val w = live.world
    private val report = live.report
    private val net = Net(w)

    /** Nothing is written smaller than this, in units of the canvas: 12 sp on the screen. */
    var least = 0f

    fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Color, width: Float = 400f, isBold: Boolean = false, isRight: Boolean = false, isCentred: Boolean = false, lines: Int = 1): Float {
        if (s.isEmpty() || width < 4) return 0f
        val l: TextLayoutResult = measurer.measure(s, TextStyle(fontSize = maxOf(size, least).sp, fontWeight = if (isBold) FontWeight.SemiBold else FontWeight.Normal, textAlign = if (isCentred) TextAlign.Center else TextAlign.Start), TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = (width * TEXT_SCALE).toInt()))
        val lw = l.size.width / TEXT_SCALE
        withTransform({
            translate(if (isRight) x - lw else if (isCentred) x - lw / 2 else x, y)
            scale(1 / TEXT_SCALE, 1 / TEXT_SCALE, Offset.Zero)
        }) { drawText(l, color) }
        return l.size.height / TEXT_SCALE
    }

    fun isSeen(k: Camera, x: Float, y: Float, width: Float, height: Float) = x < k.x + k.width / k.zoom && x + width > k.x && y < k.y + k.height / k.zoom && y + height > k.y

    fun grid(d: DrawScope, k: Camera) = with(d) {
        drawRect(c.surfaceContainerLowest, Offset(k.x, k.y), Size(k.width / k.zoom + 1, k.height / k.zoom + 1))
        least = 12f / k.zoom
        if (k.zoom < 0.45f || board?.hasStreets == true) return@with
        val step = 2 * Provider.CELL
        val dot = c.outlineVariant.copy(alpha = 0.6f)
        var gx = Math.floor((k.x / step).toDouble()).toFloat() * step
        while (gx < k.x + k.width / k.zoom) {
            var gy = Math.floor((k.y / step).toDouble()).toFloat() * step
            while (gy < k.y + k.height / k.zoom) { drawCircle(dot, 1.2f, Offset(gx, gy)); gy += step }
            gx += step
        }
    }

    /** Streets, ducts under them, manholes, and the places where a break is waiting or has happened. */
    fun streets(d: DrawScope, k: Camera) = with(d) {
        val i0 = Math.floor((k.x / Streets.STEP_X).toDouble()).toInt().coerceIn(-Streets.HALF, Streets.HALF); val i1 = Math.ceil(((k.x + k.width / k.zoom) / Streets.STEP_X).toDouble()).toInt().coerceIn(-Streets.HALF, Streets.HALF)
        val j0 = Math.floor((k.y / Streets.STEP_Y).toDouble()).toInt().coerceIn(-Streets.HALF, Streets.HALF); val j1 = Math.ceil(((k.y + k.height / k.zoom) / Streets.STEP_Y).toDouble()).toInt().coerceIn(-Streets.HALF, Streets.HALF)
        val all = (i0..i1).flatMap { i -> (j0..j1).flatMap { j -> val a = Streets.crossing(i, j); listOfNotNull(if (i < i1) a to Streets.crossing(i + 1, j) else null, if (j < j1) a to Streets.crossing(i, j + 1) else null) } }
        fun at(c: Int) = Offset(Streets.x(c), Streets.y(c))
        all.forEach { (a, b) -> drawLine(c.surfaceContainerHigh, at(a), at(b), 52f) }
        all.forEach { (a, b) -> Streets.street(a, b).let { s -> if (Streets.hasDuct(w, s)) drawLine(if (s in w.ducts) c.secondary.copy(alpha = 0.55f) else c.outline.copy(alpha = 0.55f), at(a), at(b), 16f) } }
        for (i in i0..i1) for (j in j0..j1) at(Streets.crossing(i, j)).let { drawCircle(c.surfaceContainerLowest, 14f, it); drawCircle(c.outline, 14f, it, style = Stroke(4f)) }
        board?.shared?.forEach { (s, _) -> Streets.ends(s).let { (a, b) -> drawLine(c.error.copy(alpha = 0.25f), at(a), at(b), 60f) } }
    }

    /** Words about streets lie over the cables. */
    private fun DrawScope.warnings(k: Camera) {
        // Of several streets with the same trouble the word goes to one that no card covers.
        fun isFree(s: Int) = Streets.ends(s).let { (a, b) -> isBare((Streets.x(a) + Streets.x(b)) / 2, (Streets.y(a) + Streets.y(b)) / 2, maxOf(75f, least * 5.5f), 12f) }
        fun sign(s: Int, text: String, isFull: Boolean) = Streets.ends(s).let { (a, b) ->
            val x = (Streets.x(a) + Streets.x(b)) / 2; val y = (Streets.y(a) + Streets.y(b)) / 2
            val h = maxOf(22f, least * 1.5f); val width = maxOf(150f, least * 11)
            drawRoundRect(if (isFull) c.error else c.surfaceContainerLowest, Offset(x - width / 2, y - h / 2), Size(width, h), CornerRadius(8f))
            drawRoundRect(c.error, Offset(x - width / 2, y - h / 2), Size(width, h), CornerRadius(8f), style = Stroke(2.5f))
            text(text, x, y - h / 2 + 2, 13f, if (isFull) c.onError else c.error, width - 6, isBold = true, isCentred = true)
        }
        w.cuts.forEach { sign(it.street, AppText.get(R.string.provider_street_torn), true) }
        if (k.zoom > 0.3f) board?.shared?.keys?.filter { s -> w.cuts.none { it.street == s } }?.sorted()?.let { l -> l.firstOrNull { isFree(it) } ?: l.firstOrNull() }?.let { sign(it, AppText.get(R.string.provider_street_shared), false) }
    }

    /** A cable on its way through the streets, with its length and price. */
    fun led(d: DrawScope, path: List<Int>, finger: Offset) = with(d) {
        val problem = Streets.problem(w, path, false)
        val isPole = problem == Problem.NO_DUCT
        val color = if (problem == Problem.DARK) c.error else if (isPole) c.tertiary else c.primary
        drawPath(bent(path.map { Offset(Streets.x(it), Streets.y(it)) } + finger, 14f), color, style = Stroke(9f, pathEffect = if (isPole) PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) else null))
        drawCircle(color, 11f, finger)
        val words = metres((path.size - 1) * Streets.METRES) + ", " + if (problem == Problem.DARK) AppText.get(R.string.provider_too_long) else credits(Streets.price(w, path, isPole)) + if (isPole) " " + AppText.get(R.string.provider_by_poles) else ""
        val size = maxOf(15f, least * 1.15f)
        val width = size * 15
        drawRoundRect(c.surfaceContainerHighest, Offset(finger.x - width / 2, finger.y - size * 5), Size(width, size * 1.7f), CornerRadius(10f))
        text(words, finger.x, finger.y - size * 4.8f, size, if (problem == Problem.DARK) c.error else c.onSurface, width - 8, isBold = true, isCentred = true)
    }

    private fun isBare(x: Float, y: Float, half: Float, high: Float) = board?.nodes.orEmpty().none { n -> x + half > n.x && x - half < n.x + n.width && y + high > n.y && y - high < n.y + n.height }

    /** A spot on the line where so many letters do not run into a card, or null. */
    private fun room(curve: Curve, letters: Int): Pair<Float, Float>? = listOf(0.5f, 0.4f, 0.6f, 0.3f, 0.7f, 0.2f, 0.8f).map { curve.at(it) }.firstOrNull { (x, y) ->
        val half = maxOf(12f, least) * 0.3f * letters; val high = maxOf(12f, least) * 0.7f
        isBare(x, y - 12, half, high) && said.none { (sx, sy) -> kotlin.math.abs(sx - x) < 2 * half && kotlin.math.abs(sy - y) < 2 * high }
    }?.also { said += it }

    /** Where something is written already in this frame. */
    private val said = ArrayList<Pair<Float, Float>>()

    fun wires(d: DrawScope, k: Camera, marks: Marks, phase: Float, shift: (Node) -> Pair<Float, Float>) = with(d) {
        said.clear()
        board?.lines?.forEach { l ->
            val curve = l.trail(shift)
            val box = curve.box
            if (!isSeen(k, box[0], box[1] - 20, box[2] - box[0], box[3] - box[1] + 40)) return@forEach
            val wire = l.wire
            // A contract shows the cable that stands on the cross panel.
            val load = if (wire != null) report.wires[wire.id] else w.wireAt(l.cable!!.id, "line")?.let { report.wires[it.id] }
            val rate = load?.sum() ?: 0.0
            val isWork = wire != null && w.company.jobs.any { it.kind == JobKind.CHANNEL && it.target == wire.id }
            val isBroken = if (wire != null) wire.brokenUntil > w.time && !isWork else net.exit(l.cable!!.id)?.fault.let { it == Reason.OUTAGE || it == Reason.SESSION_CLOSED }
            val isMarked = wire != null && marks.wire == wire.id
            val use = if (wire != null) load?.let { maxOf(it[0], it[1]) / wire.speed } ?: 0.0 else report.use(l.cable!!)
            val color = when { isBroken -> c.error; isMarked -> c.primary; rate > 0.05 -> loadColor(use, c); isWork || wire?.isPole == true -> c.tertiary; else -> c.onSurfaceVariant }
            val path = curve.path()
            val thick = if (isMarked) 8f else 6f
            drawPath(path, color.copy(alpha = if (rate > 0.05 && !isBroken) 0.55f else 1f), style = Stroke(thick, pathEffect = if (isBroken || rate <= 0.05) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null, cap = StrokeCap.Round))
            // The dashes run the way the traffic goes, the heavier direction.
            if (rate > 0.05 && !isBroken) drawPath(path, color, style = Stroke(thick, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 18f), (if (load!![1] > load[0]) phase else -phase) * 24f), cap = StrokeCap.Round))
            if (k.zoom > 0.3f) room(curve, if (isWork || isBroken) 16 else 10)?.let { (x, y) ->
                if (isWork) text(AppText.get(R.string.provider_link_laying), x, y - 8 - maxOf(12f, least), 12f, c.tertiary, 220f, isBold = true, isCentred = true)
                else if (isBroken && wire?.path.orEmpty().isNotEmpty()) Unit
                else if (isBroken) text(AppText.get(if (wire != null) R.string.provider_link_broken else R.string.provider_joint_silent), x, y - 8 - maxOf(12f, least), 12f, c.error, 220f, isBold = true, isCentred = true)
                else if (rate > 0.05) text(speed(rate), x, y - 8 - maxOf(12f, least), 12f, c.onSurface, isCentred = true)
            }
        }
        if (board?.hasStreets == true) warnings(k)
    }

    fun nodes(d: DrawScope, k: Camera, marks: Marks, from: End?, shift: (Node) -> Pair<Float, Float>) = with(d) {
        board?.nodes?.forEach { n ->
            val (dx, dy) = shift(n)
            if (isSeen(k, n.x + dx, n.y + dy, n.width, n.height)) withTransform({ translate(dx, dy) }) { node(n, marks, from) }
        }
    }

    private fun DrawScope.node(n: Node, marks: Marks, from: End?) {
        val isMarked = n.key == marks.card || n.key == marks.hint
        val isStranger = n.peer != null && n.ids.isEmpty()
        val a = if (isStranger && !isMarked && !w.has(n.peer!!.research)) 0.5f else 1f
        val fault = n.peer == null && n.ids.any { it in marks.faults }
        val at = Offset(n.x, n.y)
        val size = Size(n.width, n.height)
        val radius = CornerRadius(if (n.peer != null) 40f else 14f)
        if (n.key == marks.hint) drawRoundRect(c.primary.copy(alpha = 0.18f), Offset(n.x - 10, n.y - 10), Size(n.width + 20, n.height + 20), CornerRadius(24f))
        drawRoundRect(if (n.peer != null) c.surfaceContainer else c.surfaceContainerHigh, at, size, radius, alpha = a)
        drawRoundRect(when { fault -> c.error; isMarked -> c.primary; n.place?.kind == PlaceKind.CLIENT -> c.tertiary; n.peer != null && !isStranger -> c.primary; else -> c.outline }, at, size, radius, style = Stroke(if (isMarked || fault) 3.5f else 1.5f), alpha = a)
        // As many lines as fit at this zoom: the name always, details when there is room.
        val lines = n.place?.let(::point) ?: stranger(n, n.peer!!)
        val step = maxOf(21f, least * 1.35f)
        val title = maxOf(15f, least * 1.1f)
        // From far away only names are read: they stand under the cards, where there is room for them.
        if (least > 18f) {
            text(lines.first().first, n.x + n.width / 2, n.y + n.height + 16, title, c.onSurface.copy(alpha = a), n.width * 1.7f, isBold = true, isCentred = true, lines = 2)
            if (least < 45f) lines.drop(1).take(((n.height - 12) / step).toInt()).let { l -> l.forEachIndexed { i, (s, color) -> text(s, n.x + n.width / 2, n.y + (n.height - l.size * step) / 2 + i * step, 13f, color.copy(alpha = color.alpha * a), n.width - 16, isCentred = true) } }
        }
        else {
            var y = n.y + 8 + text(lines.first().first, n.x + n.width / 2, n.y + 8, title, c.onSurface.copy(alpha = a), n.width - 16, isBold = true, isCentred = true, lines = 2)
            lines.drop(1).forEach { (s, color) -> if (y + step <= n.y + n.height - 6) { text(s, n.x + n.width / 2, y, 13f, color.copy(alpha = color.alpha * a), n.width - 16, isCentred = true); y += step } }
        }
        n.spot?.let { spot(it, marks, from, a) }
    }

    /** What is said about an own point: the most important first. */
    private fun point(p: Place): List<Pair<String, Color>> {
        val people = w.blocks.filter { (it.place == p.id || w.place(it.place)?.parent == p.id) && it.type == BlockType.SUBSCRIBERS }
        val quality = people.minOfOrNull { live.services[it.id]?.quality ?: 0.0 } ?: 1.0
        val served = people.sumOf { live.services[it.id]?.lines?.served ?: 0.0 }.roundToInt()
        val waiting = people.sumOf { live.services[it.id]?.lines?.waiting ?: 0.0 }.roundToInt()
        val mood = if (served == 0 && waiting > 0) c.tertiary else if (served == 0) c.onSurfaceVariant else if (quality > 0.8) c.secondary else if (quality > 0.5) c.tertiary else c.error
        return listOfNotNull(
            p.name to c.onSurface,
            (if (served == 0 && waiting > 0) AppText.get(R.string.provider_map_all_wait, waiting) else if (served == 0) AppText.get(R.string.provider_map_nobody) else if (quality > 0.95) AppText.get(R.string.provider_map_fine) else AppText.get(R.string.provider_map_quality, (quality * 100).roundToInt())) to mood,
            if (p.kind == PlaceKind.CLIENT) AppText.get(placeTitle(p.kind)) to c.tertiary else perSecond(people.sumOf { live.services[it.id]?.income ?: 0.0 } - p.rent * w.city.rent) to c.onSurface,
            if (served == 0 && waiting > 0) null else if (waiting > 0) AppText.get(R.string.provider_map_waiting, served, waiting) to c.tertiary else AppText.get(R.string.provider_people, served) to c.onSurfaceVariant
        )
    }

    /** What is said about somebody else's network. */
    private fun stranger(n: Node, p: Peer): List<Pair<String, Color>> {
        val isOut = w.events.any { it.kind == EventKind.OUTAGE && it.target == p.ordinal && it.from <= w.time }
        val rate = n.ids.sumOf { report.load[it] ?: 0.0 }
        return listOfNotNull(
            AppText.get(peerTitle(p)) to c.onSurface,
            when {
                isOut -> AppText.get(R.string.provider_joint_silent) to c.error
                n.ids.isNotEmpty() -> (if (p.speed > 0) AppText.get(R.string.provider_load_value, short(rate), speed(n.ids.sumOf { w.block(it)?.speed ?: 0.0 })) else speed(rate)) to c.secondary
                !w.has(p.research) -> AppText.get(R.string.provider_needs_short) to c.onSurfaceVariant
                else -> AppText.get(R.string.provider_no_contract) to c.primary
            },
            AppText.get(peerKind(p.kind)) to c.onSurfaceVariant
        )
    }

    private fun DrawScope.spot(s: Spot, marks: Marks, from: End?, a: Float) {
        val isPicked = from == s.end
        val isFit = from == null || isPicked || fits(board!!, from, s.end)
        val color = (if (isPicked || from != null && isFit) c.primary else c.outline).copy(alpha = if (isFit) a else 0.25f * a)
        drawCircle(c.surfaceContainerHigh, 12f, Offset(s.x, s.y))
        drawCircle(color, 12f, Offset(s.x, s.y), style = Stroke(2.5f))
        drawLine(color, Offset(s.x - 5, s.y), Offset(s.x + 5, s.y), 2.5f)
        drawLine(color, Offset(s.x, s.y - 5), Offset(s.x, s.y + 5), 2.5f)
    }

    fun DrawScope.bar(x: Float, y: Float, width: Float, height: Float, value: Double, color: Color, alpha: Float = 1f) {
        drawRoundRect(c.surfaceContainerLowest, Offset(x, y), Size(width, height), CornerRadius(height / 2), alpha = alpha)
        if (value > 0) drawRoundRect(color, Offset(x, y), Size((width * value.coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(height), height), CornerRadius(height / 2), alpha = alpha)
    }
}

/** A destination of the route table in words. */
internal fun networkName(live: Live, net: Net, key: String): String = when {
    key == Net.INTERNET -> AppText.get(R.string.provider_route_internet)
    key == "self" || key[0] == 'r' -> AppText.get(R.string.provider_socket_self)
    key[0] == 'n' -> Net.natIp(key.drop(1).toInt())
    else -> live.world.block(key.drop(1).toInt())?.let { net.ip(it).substringBeforeLast('.') + ".0/24" }.orEmpty()
}

/** What a cable of a board leads to, with the ports it takes: "1-16 Flats". */
internal fun cableName(w: World, board: Block, x: com.warfarellen.netops.arena.engine.provider.Wire): String {
    val own = if (x.a.block == board.id) x.a else x.b
    val far = (if (x.a.block == board.id) x.b else x.a).let { w.block(it.block) }
    return portsOf(x, own) + " " + (far?.device?.let { id -> w.device(id)?.let { deviceName(w, it) } } ?: far?.let { blockName(w, it) }.orEmpty())
}

/** "1-16" for a bundle, "1G 2" for a fast port. */
internal fun portsOf(x: com.warfarellen.netops.arena.engine.provider.Wire, own: End): String = when {
    own.socket[0] == 'u' -> portTitle(own.socket)
    x.ports.isEmpty() -> own.socket.drop(1)
    x.ports.size == 1 -> x.ports[0].toString()
    x.ports.last() - x.ports.first() == x.ports.size - 1 -> "${x.ports.first()}-${x.ports.last()}"
    else -> "${x.ports.first()}…${x.ports.last()}"
}

/** Speed of all access ports to that of the joined uplinks, "2.4:1". Null without an uplink. */
internal fun oversubscription(w: World, b: Block): String? {
    val cables = w.wires.filter { x -> x.a.block == b.id || x.b.block == b.id }
    val people = cables.filter { x -> listOf(x.a, x.b).any { it.socket == "line" && w.block(it.block)?.isNative == true } }
    val up = (cables - people.toSet()).sumOf { x -> (if (x.a.block == b.id) x.a else x.b).socket.let { if (it[0] == 'u') b.type.fastSpeed else if (it[0] == 'a') b.type.accessSpeed else 0.0 } }
    return if (up <= 0) null else String.format(java.util.Locale.getDefault(), "%.1f:1", people.sumOf { it.ports.size } * b.type.accessSpeed / up)
}

private val VLAN_COLORS = listOf(Color(0xFF5CCBFF), Color(0xFF3DDC97), Color(0xFFFFB84D), Color(0xFFB79CFF), Color(0xFFFF8FB1), Color(0xFF7FE3D2))
internal fun vlanColor(id: Int): Color = if (id == 0) Color(0xFF98A3B3) else VLAN_COLORS[(id / 10 - 1).mod(VLAN_COLORS.size)]

/** The open scheme from above, with the part that is on the screen. */
@Composable
internal fun MiniMap(board: Board, camera: Camera, faults: Set<Int>, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val b = board.bounds()
    val now by rememberUpdatedState(b)
    val label = AppText.get(R.string.provider_map)
    Canvas(modifier.testTag("provider_map").semantics { contentDescription = label }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun jump(o: Offset) {
                val s = minOf(size.width / (now[2] - now[0]), size.height / (now[3] - now[1]))
                camera.lookAt((now[0] + now[2]) / 2 + (o.x - size.width / 2) / s, (now[1] + now[3]) / 2 + (o.y - size.height / 2) / s)
            }
            jump(down.position); down.consume()
            while (true) {
                val e = awaitPointerEvent()
                e.changes.forEach { if (it.pressed) jump(it.position); it.consume() }
                if (e.changes.none { it.pressed }) break
            }
        }
    }) {
        val s = minOf(size.width / (b[2] - b[0]), size.height / (b[3] - b[1]))
        fun at(x: Float, y: Float) = Offset(size.width / 2 + (x - (b[0] + b[2]) / 2) * s, size.height / 2 + (y - (b[1] + b[3]) / 2) * s)
        board.lines.forEach { l -> l.trail().let { drawLine(c.outline, at(it.ax, it.ay), at(it.bx, it.by), 2f) } }
        board.nodes.forEach { n ->
            val color = when {
                n.peer == null && n.ids.any { it in faults } -> c.error
                n.place != null -> c.secondary
                n.peer != null && n.ids.isEmpty() -> c.outlineVariant
                else -> c.primary
            }
            drawRoundRect(color, at(n.x, n.y), Size(n.width * s, n.height * s), CornerRadius(3f))
        }
        drawRect(c.onSurface, at(camera.x, camera.y), Size(camera.width / camera.zoom * s, camera.height / camera.zoom * s), style = Stroke(2f))
    }
}

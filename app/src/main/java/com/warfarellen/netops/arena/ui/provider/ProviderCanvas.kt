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
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.EventKind
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Peers
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Shape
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
    var top = 130f
    var bottom = 64f
    var right = 56f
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

    private fun sees(n: Node): Boolean {
        val left = (n.x - x) * zoom
        val up = (n.y - y) * zoom
        return left >= 0 && up >= top && left + n.width * zoom <= width - right && up + n.height * zoom <= height - bottom
    }

    /** Brings a block that has just been placed into view: with the rest of the scheme when that stays readable, else alone. */
    fun reveal(board: Board, block: Int) {
        val n = board.node(block) ?: return
        if (zoom >= READABLE && sees(n)) return
        fit(board.bounds(), READABLE)
        if (!sees(n)) lookAt(n.x + n.width / 2, n.y + n.height / 2, maxOf(zoom, READABLE))
    }

    /** Moves the scheme just enough to show the card. */
    fun uncover(n: Node) {
        if (sees(n)) return
        x = x.coerceIn(minOf(n.x + n.width - (width - right - 8) / zoom, n.x - 8 / zoom), n.x - 8 / zoom)
        y = y.coerceIn(minOf(n.y + n.height - (height - bottom - 8) / zoom, n.y - top / zoom), n.y - top / zoom)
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
        /** The live contents of blocks are drawn from here on. */
        const val READABLE = 0.5f
        val Saver: Saver<Camera, Any> = listSaver(
            save = { c -> c.key.let { k -> if (c.isPlaced) c.memory[k] = listOf(c.x, c.y, c.zoom) }; listOf(c.key) + c.memory.flatMap { (k, v) -> listOf(k, v.joinToString(",")) } },
            restore = { l -> Camera().apply { l.drop(1).chunked(2).forEach { (k, v) -> memory[k] = v.split(',').map { it.toFloat() } }; turnTo(l.first()) } }
        )
    }
}

/** What the canvas tells the screen. */
internal class CanvasActions(
    val onTap: (Hit) -> Unit,
    /** A double tap on something with a scheme inside. */
    val onDive: (View) -> Unit,
    val onJoin: (End, End) -> Unit,
    val onMove: (Map<Int, Pair<Float, Float>>) -> Unit,
    /** A device or a point has been moved. */
    val onMoveCard: (Node, Float, Float) -> Unit
)

/** What is marked on the canvas now. */
internal class Marks(
    val blocks: Set<Int> = emptySet(),
    val wire: Int? = null,
    /** Device, point or network whose panel is open, by [Node.key]. */
    val card: String? = null,
    /** What the first steps ask to touch, by [Node.key]. */
    val hint: String? = null,
    /** Blocks where packets are lost: their boxes get a red mark on every level. */
    val faults: Set<Int> = emptySet(),
    /** Socket from which the player leads a wire by taps. */
    val from: End? = null,
    /** Sockets the first steps point at. */
    val hints: Set<End> = emptySet(),
    /** Blocks of a shown way of a packet in the order of the walk, and the block where it was lost. */
    val path: List<Int> = emptyList(),
    val pathWires: Set<Int> = emptySet(),
    val lostAt: Int? = null,
    val isSelecting: Boolean = false
)

private class Dragging {
    var ids by mutableStateOf<Set<Int>>(emptySet())
    /** A device or a point on the move. */
    var card by mutableStateOf<String?>(null)
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    var wireFrom by mutableStateOf<Spot?>(null)
    var wx by mutableFloatStateOf(0f)
    var wy by mutableFloatStateOf(0f)
    fun clear() { ids = emptySet(); card = null; dx = 0f; dy = 0f; wireFrom = null }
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
            val hit = now.hit(wx(down.position), wy(down.position), slop, marksNow.faults)
            var moved = 0f
            var isPan = false
            var isMulti = false
            var last = down.position
            var tap: Hit? = null
            while (true) {
                val event = try { withTimeout(if (drag.wireFrom != null || drag.ids.isNotEmpty() || drag.card != null) 16L else 60_000L) { awaitPointerEvent() } } catch (_: PointerEventTimeoutCancellationException) { null }
                if (event == null) {
                    // A finger at the edge moves the canvas under it.
                    val edge = 44f * density
                    val sx = when { last.x < edge -> -1f; last.x > size.width - edge -> 1f; else -> 0f } * 7f / camera.zoom
                    val sy = when { last.y < edge -> -1f; last.y > size.height - edge -> 1f; else -> 0f } * 7f / camera.zoom
                    if (sx != 0f || sy != 0f) {
                        camera.x += sx; camera.y += sy
                        if (drag.wireFrom != null) { drag.wx = wx(last); drag.wy = wy(last) } else { drag.dx += sx; drag.dy += sy }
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
                            val end = (target as? Hit.OnSpot)?.spot?.end ?: (target as? Hit.OnNode)?.node?.let { n -> n.spots.filter { fits(now, from.end, it.end) }.singleOrNull()?.end }
                            if (end != null && end != from.end) act.onJoin(from.end, end)
                        }
                        drag.ids.isNotEmpty() -> act.onMove(drag.ids.mapNotNull { id -> now.world.block(id)?.let { id to (it.x + drag.dx to it.y + drag.dy) } }.toMap())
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
                if (!isPan && drag.wireFrom == null && drag.ids.isEmpty() && drag.card == null) when {
                    hit is Hit.OnSpot -> drag.wireFrom = hit.spot
                    hit is Hit.OnNode && hit.node.block != null -> drag.ids = if (marksNow.isSelecting && hit.node.block.id in marksNow.blocks) marksNow.blocks else hit.node.ids
                    hit is Hit.OnNode && hit.node.peer == null -> drag.card = hit.node.key
                    else -> isPan = true
                }
                when {
                    drag.wireFrom != null -> { drag.wx = wx(change.position); drag.wy = wy(change.position) }
                    isPan -> { camera.x -= delta.x / density / camera.zoom; camera.y -= delta.y / density / camera.zoom }
                    else -> { drag.dx += delta.x / density / camera.zoom; drag.dy += delta.y / density / camera.zoom }
                }
                change.consume()
            }
            val first = tap ?: return@awaitEachGesture
            // A short wait for the second tap, only where it means something.
            val door = (first as? Hit.OnNode)?.node?.door?.takeIf { !marksNow.isSelecting }
            val second = if (door == null) null else withTimeoutOrNull(DOUBLE_TAP) { awaitFirstDown() }
            if (second == null) return@awaitEachGesture act.onTap(first)
            second.consume()
            do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
            act.onDive(door!!)
        }
    }
    LaunchedEffect(board.view, camera.isPlaced, camera.width > 0) { if (!camera.isPlaced) camera.fit(now.bounds(), Camera.READABLE) }
    Box(modifier.clipToBounds().testTag("provider_canvas").semantics { contentDescription = label }
        .onSizeChanged { camera.width = it.width / density; camera.height = it.height / density }.then(gestures)) {
        val painter = remember(live, board, colors, measurer) { Painter(live, board, colors, measurer) }
        // Lines move all the time, blocks change once a second: two layers keep the work small.
        Canvas(Modifier.fillMaxSize()) { world(camera, density) { painter.grid(this, camera); painter.cross(this); painter.wires(this, camera, marks, phase) { n -> shift(drag, n) } } }
        Canvas(Modifier.fillMaxSize()) {
            world(camera, density) {
                painter.nodes(this, camera, marks, drag.wireFrom?.end ?: marks.from) { n -> shift(drag, n) }
                drag.wireFrom?.let { s ->
                    drawLine(colors.primary, Offset(s.x, s.y), Offset(drag.wx, drag.wy), 3f / camera.zoom.coerceAtMost(1f), StrokeCap.Round)
                    drawCircle(colors.primary, 7f, Offset(drag.wx, drag.wy))
                }
            }
        }
    }
}

private fun shift(drag: Dragging, n: Node): Pair<Float, Float> = if (n.key == drag.card || n.block != null && n.block.id in drag.ids) drag.dx to drag.dy else 0f to 0f

private fun DrawScope.world(camera: Camera, density: Float, block: DrawScope.() -> Unit) = withTransform({
    scale(density * camera.zoom, density * camera.zoom, Offset.Zero)
    translate(-camera.x, -camera.y)
}) { block() }

/** Text is measured bigger than one unit, so that it stays sharp when the canvas is zoomed in. */
private const val TEXT_SCALE = 3f
private const val DOUBLE_TAP = 300L

internal fun loadColor(use: Double, c: ColorScheme): Color = when { use > 0.97 -> c.error; use > 0.75 -> c.tertiary; else -> c.secondary }

/** Draws one state of the network. Everything is in units of the canvas. */
private class Painter(val live: Live, val board: Board, val c: ColorScheme, val measurer: TextMeasurer) {
    private val w = live.world
    private val report = live.report
    private val net = Net(w)

    private fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Color, width: Float = 400f, isBold: Boolean = false, isRight: Boolean = false, isCentred: Boolean = false) {
        if (s.isEmpty() || width < 4) return
        val l: TextLayoutResult = measurer.measure(s, TextStyle(fontSize = size.sp, fontWeight = if (isBold) FontWeight.SemiBold else FontWeight.Normal), TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (width * TEXT_SCALE).toInt()))
        val lw = l.size.width / TEXT_SCALE
        withTransform({
            translate(if (isRight) x - lw else if (isCentred) x - lw / 2 else x, y)
            scale(1 / TEXT_SCALE, 1 / TEXT_SCALE, Offset.Zero)
        }) { drawText(l, color) }
    }

    private fun isSeen(k: Camera, x: Float, y: Float, width: Float, height: Float) = x < k.x + k.width / k.zoom && x + width > k.x && y < k.y + k.height / k.zoom && y + height > k.y

    fun grid(d: DrawScope, k: Camera) = with(d) {
        drawRect(c.surfaceContainerLowest, Offset(k.x, k.y), Size(k.width / k.zoom + 1, k.height / k.zoom + 1))
        if (k.zoom < 0.45f) return@with
        val step = 40f
        val dot = c.outlineVariant.copy(alpha = 0.6f)
        var gx = Math.floor((k.x / step).toDouble()).toFloat() * step
        while (gx < k.x + k.width / k.zoom) {
            var gy = Math.floor((k.y / step).toDouble()).toFloat() * step
            while (gy < k.y + k.height / k.zoom) { drawCircle(dot, 1.2f, Offset(gx, gy)); gy += step }
            gx += step
        }
    }

    /** The frame of the cross panel: where cables from outside come into a point. */
    fun cross(d: DrawScope) = with(d) {
        if (board.view !is View.Point) return@with
        val list = board.nodes.filter { it.block?.type == BlockType.UPLINK || it.block?.type == BlockType.TRUNK }
        if (list.isEmpty()) return@with
        val at = Offset(list.minOf { it.x } - 16, list.minOf { it.y } - 34)
        val size = Size(list.maxOf { it.x + it.width } + 16 - at.x, list.maxOf { it.y + it.height } + 14 - at.y)
        drawRoundRect(c.surfaceContainerLow, at, size, CornerRadius(18f))
        drawRoundRect(c.outlineVariant, at, size, CornerRadius(18f), style = Stroke(1.5f))
        text(AppText.get(R.string.provider_cross), at.x + 16, at.y + 9, 12f, c.onSurfaceVariant, size.width - 32, isBold = true)
    }

    fun wires(d: DrawScope, k: Camera, marks: Marks, phase: Float, shift: (Node) -> Pair<Float, Float>) = with(d) {
        board.lines.forEach { l ->
            val curve = l.curve(shift)
            val left = minOf(curve.ax, curve.bx, curve.cx, curve.dx)
            val top = minOf(curve.ay, curve.by, curve.cy, curve.dy) - 20
            if (!isSeen(k, left, top, maxOf(curve.ax, curve.bx, maxOf(curve.cx, curve.dx)) - left, maxOf(curve.ay, curve.by, maxOf(curve.cy, curve.dy)) + 20 - top)) return@forEach
            val wire = l.wire
            val isMap = board.view == View.City
            // A contract on the map shows the cable that stands on the cross panel.
            val load = if (wire != null) report.wires[wire.id] else w.wireAt(l.cable!!.id, "line")?.let { report.wires[it.id] }
            val rate = load?.sum() ?: 0.0
            val socket = wire?.let { w.block(it.a.block)?.type?.socket(it.a.socket) }
            val isCable = wire == null || socket?.way == Way.LINE
            val isBroken = if (wire != null) wire.brokenUntil > w.time else net.exit(l.cable!!.id)?.fault.let { it == Reason.OUTAGE || it == Reason.SESSION_CLOSED }
            val isMarked = if (wire != null) marks.wire == wire.id || wire.id in marks.pathWires else l.cable!!.id in marks.blocks || l.cable.id in marks.path
            val use = if (l.cable != null) report.use(l.cable) else load?.let { maxOf(it[0], it[1]) / wire!!.speed } ?: 0.0
            val color = when {
                isBroken -> c.error
                isMarked -> c.primary
                isMap -> if (rate > 0.05) loadColor(use, c) else c.outline
                rate <= 0.05 -> c.outline
                socket?.isSide == true -> c.tertiary
                isCable -> c.secondary
                else -> c.primary.copy(alpha = 0.75f)
            }
            val path = Path().apply { moveTo(curve.ax, curve.ay); cubicTo(curve.cx, curve.cy, curve.dx, curve.dy, curve.bx, curve.by) }
            val thick = if (isMap) 6f else if (isCable) 4f else 2.5f
            val dim = if (marks.path.isNotEmpty() && !isMarked) 0.3f else 1f
            drawPath(path, color.copy(alpha = color.alpha * dim * if (rate > 0.05 && !isBroken) 0.55f else 1f), style = Stroke(thick + if (isMarked) 2f else 0f, pathEffect = if (isBroken || rate <= 0.05) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null, cap = StrokeCap.Round))
            if (rate > 0.05 && !isBroken) {
                // The dashes run the way the traffic goes; a cable shows its heavier direction.
                val isBack = load != null && load[1] > load[0]
                drawPath(path, color.copy(alpha = dim), style = Stroke(thick, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 18f), (if (isBack) phase else -phase) * 24f), cap = StrokeCap.Round))
            }
            if (k.zoom > 0.45f) curve.at(0.5f).let { (x, y) ->
                if (isBroken) text(AppText.get(if (wire != null) R.string.provider_link_broken else R.string.provider_joint_silent), x, y - 17, 11f, c.error, 220f, isBold = true, isCentred = true)
                else if (rate > 0.05 && hypot(curve.ax - curve.bx, curve.ay - curve.by) > 77) text(short(rate), x, y - 17, 11f, c.onSurfaceVariant.copy(alpha = dim), isCentred = true)
            }
        }
    }

    fun nodes(d: DrawScope, k: Camera, marks: Marks, from: End?, shift: (Node) -> Pair<Float, Float>) = with(d) {
        board.nodes.forEach { n ->
            val (dx, dy) = shift(n)
            if (!isSeen(k, n.x + dx, n.y + dy, n.width, n.height)) return@forEach
            withTransform({ translate(dx, dy) }) { node(this, n, k, marks, from) }
        }
    }

    private fun node(d: DrawScope, n: Node, k: Camera, marks: Marks, from: End?) = with(d) {
        val isMarked = n.key == marks.card || n.block != null && n.block.id in marks.blocks
        val isHinted = n.key == marks.hint
        val hot = (if (n.peer != null) emptyList() else n.ids.mapNotNull { w.block(it) }).filter { it.speed > 0 }.maxByOrNull { report.use(it) }
        val use = hot?.let { report.use(it) } ?: 0.0
        val isLost = n.peer == null && marks.lostAt in n.ids
        val isStranger = n.peer != null && n.ids.isEmpty()
        val dim = if (marks.path.isNotEmpty() && n.ids.none { it in marks.path }) 0.35f else if (isStranger && !isHinted && !isMarked && !w.has(n.peer!!.research)) 0.5f else 1f
        val at = Offset(n.x, n.y)
        val size = Size(n.width, n.height)
        val edge = when { isLost -> c.error; isMarked || isHinted -> c.primary; n.place?.kind == PlaceKind.CLIENT -> c.tertiary; n.block != null && use > 0.97 -> c.error; else -> c.outline }
        val radius = CornerRadius(if (n.peer != null) 40f else 14f)
        if (isHinted) drawRoundRect(c.primary.copy(alpha = 0.18f), Offset(n.x - 10, n.y - 10), Size(n.width + 20, n.height + 20), CornerRadius(24f))
        drawRoundRect(if (n.peer != null) c.surfaceContainer else c.surfaceContainerHigh, at, size, radius, alpha = if (dim < 0.5f) dim else 1f)
        drawRoundRect(edge, at, size, radius, style = Stroke(if (isMarked || isLost || isHinted) 3.5f else 1.5f), alpha = dim)
        when {
            n.place != null -> point(n, n.place, k, dim)
            n.peer != null -> stranger(n, n.peer, k, dim)
            n.device != null -> front(n, n.device, use, hot, dim)
            else -> block(n, n.block!!, use, dim)
        }
        marks.path.indexOfFirst { it in n.ids }.takeIf { it >= 0 && n.peer == null }?.let { i ->
            drawCircle(if (isLost) c.error else c.primary, 12f, Offset(n.x, n.y))
            text("${i + 1}", n.x, n.y - 8, 12f, if (isLost) c.onError else c.onPrimary, isBold = true, isCentred = true)
        }
        if (k.zoom >= 0.42f) n.spots.forEach { s -> socket(n, s, marks, from, dim) }
        if (board.fault(n, marks.faults) != null) {
            drawCircle(c.error, Board.FAULT, Offset(n.x + n.width, n.y))
            text("!", n.x + n.width, n.y - 10, 15f, c.onError, isBold = true, isCentred = true)
        }
        if (n.block != null && k.zoom >= 0.42f) body(n.block, n.x + 12, n.y + Shape.HEAD, n.width - 24, dim)
    }

    private fun DrawScope.block(n: Node, b: Block, use: Double, dim: Float) {
        text(blockName(w, b), n.x + 12, n.y + 8, 14f, c.onSurface.copy(alpha = dim), if (b.speed > 0) 120f else n.width - 24, isBold = true)
        if (b.speed <= 0) return
        text(AppText.get(R.string.provider_level, b.level), n.x + n.width - 10, n.y + 10, 11f, c.onSurfaceVariant.copy(alpha = dim), 56f, isRight = true)
        bar(n.x + 12, n.y + 33, n.width - 24, 5f, use, loadColor(use, c), dim)
    }

    /** A card of an own point on the map. */
    private fun DrawScope.point(n: Node, p: Place, k: Camera, dim: Float) {
        val people = n.ids.mapNotNull { w.block(it) }.filter { it.type == BlockType.SUBSCRIBERS }
        val quality = people.minOfOrNull { live.services[it.id]?.quality ?: 0.0 } ?: 1.0
        val mood = (if (quality > 0.8) c.secondary else if (quality > 0.5) c.tertiary else c.error).copy(alpha = dim)
        val grey = c.onSurfaceVariant.copy(alpha = dim)
        drawCircle(mood, 6f, Offset(n.x + 18, n.y + 19))
        text(p.name, n.x + 32, n.y + 9, if (k.zoom < 0.42f) 20f else 14f, c.onSurface.copy(alpha = dim), n.width - 46, isBold = true)
        if (k.zoom < 0.42f) return
        text(AppText.get(placeTitle(p.kind)), n.x + 14, n.y + 32, 11.5f, grey, n.width - 28)
        text(AppText.get(R.string.provider_people, people.sumOf { w.group(it.id)?.count ?: 0.0 }.roundToInt()), n.x + 14, n.y + 54, 11.5f, grey, 110f)
        if (p.kind != PlaceKind.CLIENT) text(perSecond(people.sumOf { live.services[it.id]?.income ?: 0.0 } - p.rent * w.city.rent), n.x + n.width - 14, n.y + 54, 11.5f, mood, 90f, isRight = true)
        bar(n.x + 14, n.y + 76, n.width - 28, 5f, quality, mood)
        text(AppText.get(R.string.provider_rack, w.used(p.id), p.units), n.x + 14, n.y + 88, 11.5f, grey, 120f)
        text(AppText.get(R.string.provider_devices_n, w.devices.count { it.place == p.id }), n.x + n.width - 14, n.y + 88, 11.5f, grey, 90f, isRight = true)
    }

    /** A card of somebody else's network. */
    private fun DrawScope.stranger(n: Node, p: Peer, k: Camera, dim: Float) {
        val grey = c.onSurfaceVariant.copy(alpha = dim)
        text(AppText.get(peerTitle(p)), n.x + n.width / 2, n.y + 14, if (k.zoom < 0.42f) 20f else 14f, c.onSurface.copy(alpha = dim), n.width - 40, isBold = true, isCentred = true)
        if (k.zoom < 0.42f) return
        text(AppText.get(peerKind(p.kind)) + " · AS" + p.asn, n.x + n.width / 2, n.y + 40, 11.5f, grey, n.width - 30, isCentred = true)
        val isOut = w.events.any { it.kind == EventKind.OUTAGE && it.target == p.ordinal && it.from <= w.time }
        val (line, color) = when {
            isOut -> AppText.get(R.string.provider_joint_silent) to c.error
            n.ids.isNotEmpty() -> AppText.get(R.string.provider_contracts_n, n.ids.size) to c.secondary
            !w.has(p.research) -> AppText.get(R.string.provider_needs_short) to grey
            else -> AppText.get(R.string.provider_no_contract) to c.primary
        }
        text(line, n.x + n.width / 2, n.y + 64, 11.5f, color.copy(alpha = dim), n.width - 30, isCentred = true)
        val rate = n.ids.sumOf { report.load[it] ?: 0.0 }
        if (rate > 0.05) text(speed(rate), n.x + n.width / 2, n.y + 86, 11.5f, c.onSurface.copy(alpha = dim), n.width - 40, isCentred = true)
    }

    /** The front panel of a device: what it is, how busy, and its jacks. */
    private fun DrawScope.front(n: Node, d: Device, use: Double, hot: Block?, dim: Float) {
        val inside = w.inside(d.id)
        val (kind, missing) = Kind.of(w, d.id)
        text(deviceName(w, d), n.x + 12, n.y + 8, 14f, c.onSurface.copy(alpha = dim), n.width - 70, isBold = true)
        text(AppText.get(R.string.provider_slots, inside.size, d.size.slots), n.x + n.width - 12, n.y + 10, 11f, c.onSurfaceVariant.copy(alpha = dim), 60f, isRight = true)
        bar(n.x + 12, n.y + 33, n.width - 24, 5f, use, loadColor(use, c), dim)
        val note = when {
            inside.isEmpty() -> AppText.get(R.string.provider_case_empty)
            missing.isNotEmpty() -> AppText.get(R.string.provider_kind_missing, missing.joinToString { AppText.get(blockTitle(it)) })
            hot != null && use > 0.75 -> AppText.get(R.string.provider_hottest, AppText.get(blockTitle(hot.type)), (use * 100).roundToInt())
            d.name.isNotBlank() -> AppText.get(kindTitle(kind))
            else -> AppText.get(R.string.provider_loaded_n, (use * 100).roundToInt())
        }
        text(note, n.x + 12, n.y + 46, 11.5f, (if (missing.isNotEmpty()) c.error else if (use > 0.75) c.tertiary else c.onSurfaceVariant).copy(alpha = dim), n.width - 24)
        val rows = maxOf(1, inside.count { it.type == BlockType.PORTS })
        drawRoundRect(c.surfaceContainerLowest, Offset(n.x + 8, n.y + Shape.deviceHeight(1) - Shape.JACK_ROW - 14), Size(n.width - 16, rows * Shape.JACK_ROW + 10), CornerRadius(8f), alpha = dim)
        if (n.spots.isEmpty()) text(AppText.get(R.string.provider_no_jacks), n.x + n.width / 2, n.y + 92, 11.5f, c.onSurfaceVariant.copy(alpha = dim), n.width - 30, isCentred = true)
    }

    private fun DrawScope.socket(n: Node, s: Spot, marks: Marks, from: End?, dim: Float) {
        val isPicked = from == s.end
        val fits = from == null || isPicked || fits(board, from, s.end)
        val isTarget = isPicked || from != null && fits || s.end in marks.hints
        if (s.end in marks.hints) drawCircle(c.primary.copy(alpha = 0.25f), 18f, Offset(s.x, s.y))
        if (s.socket == null) {
            // The place on the edge of a card from which a channel or a contract is led.
            val color = if (isTarget) c.primary else c.outline
            drawCircle(c.surfaceContainerHigh, 11f, Offset(s.x, s.y))
            drawCircle(color, 11f, Offset(s.x, s.y), if (fits) dim else 0.25f * dim, Stroke(2.5f))
            drawLine(color, Offset(s.x - 5, s.y), Offset(s.x + 5, s.y), 2.5f)
            drawLine(color, Offset(s.x, s.y - 5), Offset(s.x, s.y + 5), 2.5f)
            return
        }
        val wire = w.wireAt(s.end.block, s.end.socket)
        val a = (if (fits) 1f else 0.25f) * dim
        if (s.side == Side.DOWN) {
            // A jack on the front panel: dark without a cable, bright with traffic.
            val rate = report.note(s.end.block, "jack:${s.end.socket}")
            val color = if (isTarget) c.primary else if (wire == null) c.outline else if (rate > 0.05) c.secondary else c.onSurfaceVariant
            val corner = Offset(s.x - 14, s.y - 12)
            drawRoundRect(if (wire == null) c.surfaceContainerHigh else color.copy(alpha = 0.3f), corner, Size(28f, 24f), CornerRadius(5f), alpha = a)
            drawRoundRect(color, corner, Size(28f, 24f), CornerRadius(5f), style = Stroke(if (isTarget) 3f else 1.5f), alpha = a)
            text(s.end.socket.drop(1), s.x, s.y - 9, 12f, (if (isTarget) c.primary else c.onSurface).copy(alpha = a), isCentred = true)
            return
        }
        val color = when {
            isTarget -> c.primary
            s.socket.isSide -> c.tertiary
            s.socket.way == Way.LINE -> c.secondary
            else -> c.onSurfaceVariant
        }
        val r = if (isTarget) 8f else 5.5f
        drawCircle(c.surfaceContainerHigh, r, Offset(s.x, s.y))
        // An outlet without a wire is hollow: its packets are lost there.
        drawCircle(color.copy(alpha = a), r, Offset(s.x, s.y), style = if (wire == null) Stroke(2f) else androidx.compose.ui.graphics.drawscope.Fill)
        val title = if (board.view is View.Inside && s.socket.way == Way.LINE) jackTitle(w, s.end) else socketTitle(s.type!!, s.end.socket)
        text(title, if (s.side == Side.LEFT) s.x + 12 else s.x - 12, s.y - 8, 11f, color.copy(alpha = a), n.width * 0.47f, isRight = s.side == Side.RIGHT)
    }

    private fun DrawScope.bar(x: Float, y: Float, width: Float, height: Float, value: Double, color: Color, alpha: Float = 1f) {
        drawRoundRect(c.surfaceContainerLowest, Offset(x, y), Size(width, height), CornerRadius(height / 2), alpha = alpha)
        if (value > 0) drawRoundRect(color, Offset(x, y), Size((width * value.coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(height), height), CornerRadius(height / 2), alpha = alpha)
    }

    /** The live contents of a block: every type shows what it is busy with. */
    private fun DrawScope.body(b: Block, x: Float, y: Float, width: Float, a: Float) {
        val dim = c.onSurfaceVariant.copy(alpha = a)
        val bright = c.onSurface.copy(alpha = a)
        fun note(name: String) = report.note(b.id, name)
        fun line(i: Int, left: String, right: String = "", color: Color = dim) {
            text(left, x, y + 2 + i * 17, 11.5f, color, if (right.isEmpty()) width else width * 0.66f)
            text(right, x + width, y + 2 + i * 17, 11.5f, bright, width * 0.5f, isRight = true)
        }
        val load = report.load[b.id] ?: 0.0
        when (b.type) {
            BlockType.SUBSCRIBERS -> {
                val g = w.group(b.id)
                val s = live.services[b.id]
                val market = w.place(b.place)?.let { if (it.kind == PlaceKind.CLIENT) g?.count else Provider.marketOf(it, b.segment) } ?: 0.0
                line(0, AppText.get(R.string.provider_count_of, g?.count?.roundToInt() ?: 0, market.roundToInt()), s?.let { AppText.get(R.string.provider_per_second, short(it.income)) } ?: "")
                val q = s?.quality ?: 0.0
                bar(x, y + 24, width, 7f, q, if (q > 0.8) c.secondary else if (q > 0.5) c.tertiary else c.error, a)
                line(2, s?.worst?.takeIf { q < 0.9 }?.let { AppText.get(reasonTitle(it.reason)) } ?: AppText.get(R.string.provider_mood, ((g?.mood ?: 0.0) * 100).roundToInt()), color = if (q < 0.5) c.error.copy(alpha = a) else dim)
            }
            BlockType.UPLINK -> {
                line(0, AppText.get(R.string.provider_load_value, short(load), speed(b.speed)))
                val fault = net.exit(b.id)?.fault
                line(1, fault?.let { AppText.get(reasonTitle(it)) } ?: b.peer?.let { AppText.get(peerKind(it.kind)) + " · AS" + it.asn } ?: AppText.get(R.string.provider_client_operator), color = if (fault != null) c.error.copy(alpha = a) else dim)
                if (b.peer != null && !w.isSite(b.place)) line(2, AppText.get(R.string.provider_rent, perSecond(Peers.rent(w, b))))
            }
            BlockType.TRUNK -> w.wireAt(b.id, "far")?.let { x ->
                line(0, AppText.get(R.string.provider_load_value, short(report.wires[x.id]?.max() ?: 0.0), speed(x.speed)))
                line(1, AppText.get(if (x.brokenUntil > w.time) R.string.provider_link_broken else if (x.link == Link.FIBRE) R.string.provider_link_fibre else R.string.provider_link_leased), color = if (x.brokenUntil > w.time) c.error.copy(alpha = a) else dim)
            }
            BlockType.BGP -> {
                val own = net.exits.filter { it.device == b.device }
                if (own.isEmpty()) line(0, AppText.get(R.string.provider_no_sessions))
                own.take(3).forEachIndexed { i, e -> line(i, e.block.peer?.let { AppText.get(peerTitle(it)) } ?: AppText.get(R.string.provider_client_operator), e.preference.toString(), if (e.fault != null) c.error.copy(alpha = a) else dim) }
            }
            BlockType.PORTS -> BlockType.JACKS.forEachIndexed { i, j ->
                // A lamp for every jack: dark without a cable, brighter with traffic.
                val isOn = w.wireAt(b.id, j) != null
                val rate = note("jack:$j")
                val lx = x + i * (width / 6)
                drawRoundRect(if (!isOn) c.surfaceContainerLowest else if (rate > 0.05) c.secondary else c.outline, Offset(lx, y + 4), Size(width / 6 - 5, 9f), CornerRadius(2f), alpha = a)
                text(if (rate > 0.05) short(rate) else "", lx + (width / 6 - 5) / 2, y + 15, 9.5f, dim, width / 6, isCentred = true)
            }
            BlockType.MAC -> {
                line(0, AppText.get(R.string.provider_entries, note("records").roundToInt(), b.type.recordsAt(b.level)))
                bar(x, y + 20, width, 4f, note("records") / b.type.recordsAt(b.level), c.primary, a)
                report.samples[b.id].orEmpty().lastOrNull { it.inPort != null }?.let { line(2, it.srcMac.takeLast(8), AppText.get(R.string.provider_socket_jack, it.inPort!!.substringAfter(":j"))) } ?: line(2, AppText.get(R.string.provider_empty_table))
                line(3, if (load > 0) AppText.get(R.string.provider_missed, (note("miss") / load * 100).roundToInt()) else "")
            }
            BlockType.VLAN -> {
                val seen = report.notes[b.id].orEmpty().filterKeys { it.startsWith("vlan:") }.entries.sortedByDescending { it.value }.take(4)
                if (seen.isEmpty()) line(0, AppText.get(R.string.provider_no_packets))
                seen.forEachIndexed { i, (key, v) ->
                    val id = key.substringAfter(':').toInt()
                    drawRoundRect(vlanColor(id), Offset(x, y + 4 + i * 17), Size(8f, 11f), CornerRadius(2f), alpha = a)
                    text(if (id == 0) AppText.get(R.string.provider_vlan_none) else AppText.get(R.string.provider_vlan_n, id), x + 14, y + 2 + i * 17, 11.5f, dim, width * 0.6f)
                    text(short(v), x + width, y + 2 + i * 17, 11.5f, bright, isRight = true)
                }
            }
            BlockType.QUEUE -> {
                val q = report.use(b).coerceAtMost(1.0)
                repeat(10) { i -> drawRoundRect(if (i < Math.pow(q, 3.0) * 10) loadColor(q, c) else c.surfaceContainerLowest, Offset(x + i * width / 10, y + 4), Size(width / 10 - 3, 14f), CornerRadius(2f), alpha = a) }
                line(1, AppText.get(R.string.provider_wait_of, (1 + 90 * Math.pow(q, 5.0)).roundToInt()), if (b.setup.shape > 0) AppText.get(R.string.provider_limit_of, short(b.capacity)) else "")
            }
            BlockType.ROUTES -> {
                val seen = report.notes[b.id].orEmpty().filterKeys { it.startsWith("route:") }.entries.sortedByDescending { it.value }.take(3)
                if (seen.isEmpty()) line(0, AppText.get(R.string.provider_no_packets))
                seen.forEachIndexed { i, (key, v) -> line(i, network(key.substringAfter(':')), short(v)) }
                if (b.setup.isAuto) line(3, AppText.get(R.string.provider_auto), if (Net(w).far(b.id, "self")?.second?.let { w.block(it.block)?.type } == BlockType.CPU) "" else AppText.get(R.string.provider_auto_wait), c.primary.copy(alpha = a))
            }
            BlockType.ARP, BlockType.NAT -> {
                val size = b.type.recordsAt(b.level)
                line(0, AppText.get(R.string.provider_entries, note("records").roundToInt(), size))
                bar(x, y + 20, width, 4f, note("records") / size, if (note("records") > size) c.error else c.primary, a)
                if (b.type == BlockType.NAT) {
                    line(2, Net.natIp(b.id))
                    report.samples[b.id].orEmpty().lastOrNull { it.original == null && Net.isPrivate(it.srcIp) }?.let { line(3, "← " + it.srcIp) }
                } else report.samples[b.id].orEmpty().lastOrNull()?.let { line(2, it.dstIp, (it.nextMac ?: it.dstMac).takeLast(8)) }
            }
            BlockType.ACL -> {
                b.setup.rules.take(4).forEachIndexed { i, r ->
                    drawCircle(if (r.isPermit) c.secondary else c.error, 3.5f, Offset(x + 4, y + 10 + i * 17), alpha = a)
                    text(AppText.get(ruleTitle(r.match)), x + 14, y + 2 + i * 17, 11.5f, dim, width * 0.66f)
                    text(short(note("rule:$i")), x + width, y + 2 + i * 17, 11.5f, bright, isRight = true)
                }
            }
            BlockType.CPU -> {
                line(0, AppText.get(R.string.provider_load), "${(report.use(b) * 100).roundToInt()}%")
                bar(x, y + 24, width, 8f, report.use(b), loadColor(report.use(b), c), a)
                if (w.events.any { it.kind == EventKind.ATTACK_DEVICE && it.target == b.device && it.from <= w.time }) line(2, AppText.get(R.string.provider_traffic_attack), color = c.error)
            }
            BlockType.CLASSIFIER, BlockType.SCHEDULER -> {
                val all = Mark.entries.sumOf { note("class:${it.name}") }.coerceAtLeast(0.01)
                Mark.entries.forEachIndexed { i, m ->
                    text(AppText.get(markTitle(m)), x, y + 2 + i * 17, 11.5f, dim, 62f)
                    bar(x + 66, y + 7 + i * 17, width - 104, 5f, note("class:${m.name}") / all, listOf(c.error, c.tertiary, c.primary)[i], a)
                    text(short(note("class:${m.name}")), x + width, y + 2 + i * 17, 11.5f, bright, 36f, isRight = true)
                }
            }
            BlockType.LIMITER -> { line(0, AppText.get(R.string.provider_limit_of, speed(b.setup.limit.toDouble()))); line(1, AppText.get(R.string.provider_socket_over), short(note("over"))) }
            BlockType.DROP -> reasons(b).take(3).ifEmpty { null }?.forEachIndexed { i, (r, v) -> line(i, AppText.get(reasonTitle(r)), short(v)) } ?: line(0, AppText.get(R.string.provider_no_packets))
            BlockType.ANALYZER -> {
                val kinds = Traffic.entries.map { it to note("kind:${it.name}") }.filter { it.second > 0 }.sortedByDescending { it.second }
                if (kinds.isEmpty()) line(0, AppText.get(R.string.provider_no_packets))
                kinds.take(3).forEachIndexed { i, (t, v) -> line(i, AppText.get(trafficTitle(t)), short(v)) }
            }
            BlockType.CACHE -> {
                val share = if (note("asked") > 0) note("hit") / note("asked") else 0.0
                line(0, AppText.get(R.string.provider_hits, (share * 100).roundToInt()), short(note("hit")))
                bar(x, y + 24, width, 6f, share, c.secondary, a)
            }
            BlockType.CRYPTO -> line(0, AppText.get(R.string.provider_secret_now, short(note("secret"))))
            else -> line(0, AppText.get(R.string.provider_load_value, short(load), speed(b.speed)))
        }
    }

    private fun reasons(b: Block): List<Pair<Reason, Double>> = report.notes[b.id].orEmpty().filterKeys { it.startsWith("reason:") }.map { (k, v) -> Reason.valueOf(k.substringAfter(':')) to v }.sortedByDescending { it.second }

    private fun network(key: String): String = networkName(live, net, key)
}

/** A destination of the route table in words. */
internal fun networkName(live: Live, net: Net, key: String): String = when {
    key == Net.INTERNET -> AppText.get(R.string.provider_route_internet)
    key == "self" || key[0] == 'r' -> AppText.get(R.string.provider_socket_self)
    key[0] == 'n' -> Net.natIp(key.drop(1).toInt())
    else -> live.world.block(key.drop(1).toInt())?.let { net.ip(it).substringBeforeLast('.') + ".0/24" }.orEmpty()
}

/** What the cable in a jack leads to: "2 Flats". Inside a device nothing else is seen of the world around. */
internal fun jackTitle(w: World, jack: End): String = jack.socket.drop(1) + " " + (neighbour(w, jack)?.let { far ->
    far.device?.let { id -> w.device(id)?.let { deviceName(w, it) } } ?: blockName(w, far)
} ?: AppText.get(R.string.provider_jack_free))

/** The block at the other end of the cable in a jack. */
internal fun neighbour(w: World, jack: End): Block? = w.wireAt(jack.block, jack.socket)?.other(jack.block, jack.socket)?.let { w.block(it.block) }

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
        board.lines.forEach { l -> l.curve().let { drawLine(c.outline, at(it.ax, it.ay), at(it.bx, it.by), 2f) } }
        board.nodes.forEach { n ->
            val color = when {
                board.fault(n, faults) != null -> c.error
                n.place != null || n.block?.type == BlockType.SUBSCRIBERS -> c.secondary
                n.peer != null && n.ids.isEmpty() -> c.outlineVariant
                else -> c.primary
            }
            drawRoundRect(color, at(n.x, n.y), Size(n.width * s, n.height * s), CornerRadius(3f))
        }
        drawRect(c.onSurface, at(camera.x, camera.y), Size(camera.width / camera.zoom * s, camera.height / camera.zoom * s), style = Stroke(2f))
    }
}

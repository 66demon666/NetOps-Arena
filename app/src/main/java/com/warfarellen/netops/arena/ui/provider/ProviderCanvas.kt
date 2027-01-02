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
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Peers
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Segment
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
    /** The rack is moved only inside this rectangle and never gets narrower than the screen. */
    var frame: FloatArray? = null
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
        frame = null
        if (m != null) { x = m[0]; y = m[1]; zoom = m[2] }
    }

    fun lookAt(cx: Float, cy: Float, z: Float = zoom) {
        zoom = z.coerceIn(MIN, MAX)
        x = cx - (width - right) / 2 / zoom
        y = cy - (top + height - bottom) / 2 / zoom
        clamp()
    }

    fun clamp() {
        val f = frame ?: return
        if (width <= 0) return
        val free = width - right
        val least = (free / (f[2] - f[0])).coerceAtMost(1.15f)
        if (zoom < least) zoom = least
        val spare = f[2] - f[0] - free / zoom
        x = if (spare <= 0) f[0] + spare / 2 else x.coerceIn(f[0], f[0] + spare)
        val high = f[1] - (top + 6) / zoom
        val low = f[3] - (height - bottom - 10) / zoom
        y = if (low <= high) high else y.coerceIn(high, low)
    }

    /** Shows the whole rectangle in what the bars and the panel leave free. */
    fun fit(b: FloatArray, least: Float = MIN) {
        if (width <= 0 || height <= 0) return
        if (frame != null) { zoom = 0.1f; x = 0f; y = -1e6f; clamp(); isPlaced = true; return }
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
        clamp()
    }

    fun zoomAt(factor: Float, px: Float, py: Float) {
        val wx = x + px / zoom
        val wy = y + py / zoom
        zoom = (zoom * factor).coerceIn(MIN, MAX)
        x = wx - px / zoom
        y = wy - py / zoom
        clamp()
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
    val isSelecting: Boolean = false,
    /** Zone of the drawing of an object whose panel is open, and a home there: the block, the zone and the number. */
    val zone: Int? = null,
    val home: Pair<Int, Pair<Int, Int>>? = null,
    /** A port and a line of a patch panel that belong together. */
    val port: End? = null,
    val lineOf: Pair<Int, Int>? = null,
    /** Unit of the rack where something is going to be put. */
    val unit: Int? = null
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
                        camera.clamp()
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
                        drag.ids.isNotEmpty() -> act.onMove(targets(now, drag))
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
                    // The rack is scrolled by a finger anywhere on it: a busy port leads no new cable, and a device is taken by holding it.
                    now.frame() != null && (hit is Hit.OnSpot && now.wireAt(hit.spot) != null || hit is Hit.OnNode && change.uptimeMillis - down.uptimeMillis < HOLD) -> isPan = true
                    hit is Hit.OnSpot -> drag.wireFrom = hit.spot
                    hit is Hit.OnNode && hit.node.block != null -> drag.ids = if (marksNow.isSelecting && hit.node.block.id in marksNow.blocks) now.nodes.filter { it.block?.id in marksNow.blocks }.mapNotNull { it.moving }.toSet() else setOf(hit.node.moving!!)
                    hit is Hit.OnNode && (hit.node.device != null || hit.node.place != null) -> drag.card = hit.node.key
                    else -> isPan = true
                }
                when {
                    drag.wireFrom != null -> { drag.wx = wx(change.position); drag.wy = wy(change.position) }
                    isPan -> { camera.x -= delta.x / density / camera.zoom; camera.y -= delta.y / density / camera.zoom; camera.clamp() }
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
    camera.frame = board.frame()
    LaunchedEffect(board.view, camera.isPlaced, camera.width > 0) { if (!camera.isPlaced) camera.fit(now.bounds(), Camera.READABLE) }
    Box(modifier.clipToBounds().testTag("provider_canvas").semantics { contentDescription = label }
        .onSizeChanged { camera.width = it.width / density; camera.height = it.height / density }.then(gestures)) {
        val painter = remember(live, board, colors, measurer) { Painter(live, board, colors, measurer) }
        // Lines move all the time, blocks change once a second: two layers keep the work small.
        Canvas(Modifier.fillMaxSize()) { world(camera, density) { painter.grid(this, camera); board.plan?.let { painter.plan(this, it, camera, marks) }; painter.wires(this, camera, marks, phase) { n -> shift(drag, n) } } }
        // Where a block would stand when the finger lets it go.
        val ghost = if (drag.ids.isEmpty()) emptyMap() else targets(board, drag)
        val isFree = remember(ghost, board) { ghost.isEmpty() || Provider.canStand(board.world, ghost) }
        Canvas(Modifier.fillMaxSize()) {
            world(camera, density) {
                if (ghost.isNotEmpty()) board.nodes.forEach { n -> ghost[n.moving]?.let { (x, y) ->
                    val color = if (isFree) colors.primary else colors.error
                    drawRoundRect(color.copy(alpha = 0.15f), Offset(x, y), Size(n.width, n.height), CornerRadius(14f))
                    drawRoundRect(color, Offset(x, y), Size(n.width, n.height), CornerRadius(14f), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                } }
                marks.unit?.let { u -> board.frame()?.let { f -> drawRoundRect(colors.primary, Offset(Front.LEFT, f[3] - u * Front.UNIT), Size(Front.FACE, Front.UNIT), CornerRadius(5f), style = Stroke(3f)) } }
                drag.card?.let { key -> board.nodes.firstOrNull { it.key == key }?.device }?.let { d ->
                    val unit = board.unit(d, board.nodes.first { it.device == d }.y + drag.dy)
                    drawRoundRect(colors.primary, Offset(Front.LEFT, ((board.frame()!![3] / Front.UNIT) - unit - d.size.units + 1) * Front.UNIT), Size(Front.FACE, d.size.units * Front.UNIT), CornerRadius(6f), style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                }
                painter.nodes(this, camera, marks, drag.wireFrom?.end ?: marks.from) { n -> shift(drag, n) }
                drag.wireFrom?.let { s ->
                    drawLine(colors.primary, Offset(s.x, s.y), Offset(drag.wx, drag.wy), 3f / camera.zoom.coerceAtMost(1f), StrokeCap.Round)
                    drawCircle(colors.primary, 7f, Offset(drag.wx, drag.wy))
                }
            }
        }
    }
}

private fun shift(drag: Dragging, n: Node): Pair<Float, Float> = if (n.key == drag.card || n.moving != null && n.moving in drag.ids) (if (n.device != null) 0f else drag.dx) to drag.dy else 0f to 0f

/** Cells of the grid nearest to the blocks under the finger. */
private fun targets(board: Board, drag: Dragging): Map<Int, Pair<Float, Float>> = board.nodes.filter { it.moving != null && it.moving in drag.ids }.associate { it.moving!! to (Provider.snap(it.x + drag.dx) to Provider.snap(it.y + drag.dy)) }

private fun DrawScope.world(camera: Camera, density: Float, block: DrawScope.() -> Unit) = withTransform({
    scale(density * camera.zoom, density * camera.zoom, Offset.Zero)
    translate(-camera.x, -camera.y)
}) { block() }

/** Text is measured bigger than one unit, so that it stays sharp when the canvas is zoomed in. */
private const val TEXT_SCALE = 3f
/** How long a device in the rack is held before it moves, ms. */
private const val HOLD = 350L
private const val DOUBLE_TAP = 300L

internal fun loadColor(use: Double, c: ColorScheme): Color = when { use > 0.97 -> c.error; use > 0.75 -> c.tertiary; else -> c.secondary }

/** Draws one state of the network. Everything is in units of the canvas. */
internal class Painter(val live: Live, val board: Board, val c: ColorScheme, val measurer: TextMeasurer) {
    private val w = live.world
    private val report = live.report
    private val net = Net(w)

    fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Color, width: Float = 400f, isBold: Boolean = false, isRight: Boolean = false, isCentred: Boolean = false) {
        if (s.isEmpty() || width < 4) return
        val l: TextLayoutResult = measurer.measure(s, TextStyle(fontSize = size.sp, fontWeight = if (isBold) FontWeight.SemiBold else FontWeight.Normal), TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (width * TEXT_SCALE).toInt()))
        val lw = l.size.width / TEXT_SCALE
        withTransform({
            translate(if (isRight) x - lw else if (isCentred) x - lw / 2 else x, y)
            scale(1 / TEXT_SCALE, 1 / TEXT_SCALE, Offset.Zero)
        }) { drawText(l, color) }
    }

    fun isSeen(k: Camera, x: Float, y: Float, width: Float, height: Float) = x < k.x + k.width / k.zoom && x + width > k.x && y < k.y + k.height / k.zoom && y + height > k.y

    fun grid(d: DrawScope, k: Camera) = with(d) {
        drawRect(c.surfaceContainerLowest, Offset(k.x, k.y), Size(k.width / k.zoom + 1, k.height / k.zoom + 1))
        board.frame()?.let { rack(this, it, k); return@with }
        if (k.zoom < 0.45f || board.plan != null) return@with
        val step = if (board.view is View.Inside && k.zoom > 0.7f) Shape.CELL else 2 * Shape.CELL
        val dot = c.outlineVariant.copy(alpha = 0.6f)
        var gx = Math.floor((k.x / step).toDouble()).toFloat() * step
        while (gx < k.x + k.width / k.zoom) {
            var gy = Math.floor((k.y / step).toDouble()).toFloat() * step
            while (gy < k.y + k.height / k.zoom) { drawCircle(dot, 1.2f, Offset(gx, gy)); gy += step }
            gx += step
        }
    }

    /** The frame of the rack: rails with numbers of units, free units between them and the channel for cords. */
    private fun rack(d: DrawScope, f: FloatArray, k: Camera) = with(d) {
        val units = (f[3] / Front.UNIT).roundToInt()
        drawRoundRect(c.surfaceContainerLow, Offset(-2f, -10f), Size(Front.WIDTH + 2, f[3] + 20), CornerRadius(8f))
        drawRoundRect(c.outline, Offset(-2f, -10f), Size(Front.WIDTH + 2, f[3] + 20), CornerRadius(8f), style = Stroke(2f))
        drawRoundRect(c.surfaceContainerLowest, Offset(Front.LEFT, 0f), Size(Front.FACE, f[3]), CornerRadius(3f))
        drawRoundRect(c.surfaceContainerLowest, Offset(Front.LEFT + Front.FACE + 3, 0f), Size(Front.WIDTH - Front.LEFT - Front.FACE - 7, f[3]), CornerRadius(3f))
        for (u in 1..units) {
            val y = (units - u) * Front.UNIT
            if (!isSeen(k, 0f, y, Front.WIDTH, Front.UNIT)) continue
            text(u.toString(), Front.LEFT - 4, y + Front.UNIT / 2 - 7, 10.5f, c.onSurfaceVariant, 18f, isRight = true)
            drawLine(c.outlineVariant.copy(alpha = 0.5f), Offset(Front.LEFT, y + Front.UNIT), Offset(Front.LEFT + Front.FACE, y + Front.UNIT), 1f)
            drawCircle(c.outlineVariant, 2f, Offset(Front.LEFT + 5, y + Front.UNIT / 2))
            drawCircle(c.outlineVariant, 2f, Offset(Front.LEFT + Front.FACE - 5, y + Front.UNIT / 2))
            if (board.nodes.none { y + 1 >= it.y && y < it.y + it.height }) text("+", Front.LEFT + Front.FACE / 2, y + Front.UNIT / 2 - 11, 17f, c.outline.copy(alpha = 0.6f), isCentred = true)
        }
    }

    fun wires(d: DrawScope, k: Camera, marks: Marks, phase: Float, shift: (Node) -> Pair<Float, Float>) = with(d) {
        board.lines.forEach { l ->
            val curve = l.trail(shift)
            val box = curve.box
            if (!isSeen(k, box[0], box[1] - 20, box[2] - box[0], box[3] - box[1] + 40)) return@forEach
            val wire = l.wire
            val isMap = board.view == View.City
            // A contract on the map shows the cable that stands on the cross panel.
            val load = if (wire != null) report.wires[wire.id] else w.wireAt(l.cable!!.id, "line")?.let { report.wires[it.id] }
            val rate = load?.sum() ?: 0.0
            val socket = wire?.let { w.block(it.a.block)?.type?.socket(it.a.socket) }
            val isCable = wire == null || socket?.way == Way.LINE
            val isBroken = if (wire != null) wire.brokenUntil > w.time else net.exit(l.cable!!.id)?.fault.let { it == Reason.OUTAGE || it == Reason.SESSION_CLOSED }
            val isMarked = if (wire != null) marks.wire == wire.id || wire.id in marks.pathWires else l.cable!!.id in marks.blocks || l.cable.id in marks.path
            val use = if (l.cable != null) report.use(l.cable) else wire?.let { if (it.link == Link.LOCAL) report.useOf(it.id) else load?.let { l -> maxOf(l[0], l[1]) / wire.speed } } ?: 0.0
            val color = when {
                isBroken -> c.error
                isMarked -> c.primary
                isMap -> if (rate > 0.05) loadColor(use, c) else c.outline
                rate <= 0.05 -> c.outline
                socket?.isSide == true -> c.tertiary
                isCable -> loadColor(use, c)
                else -> c.primary.copy(alpha = 0.75f)
            }
            val path = curve.path()
            val isCord = board.view is View.Point
            val thick = if (isMap) 6f else if (isCord) (2f + (wire?.ports?.size ?: 1) / 10f).coerceAtMost(4.5f) else if (isCable) 4f else 2.5f
            val dim = if (marks.path.isNotEmpty() && !isMarked) 0.3f else 1f
            drawPath(path, color.copy(alpha = color.alpha * dim * if (rate > 0.05 && !isBroken) 0.55f else 1f), style = Stroke(thick + if (isMarked) 2f else 0f, pathEffect = if (isBroken || rate <= 0.05) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null, cap = StrokeCap.Round))
            if (rate > 0.05 && !isBroken) {
                // The dashes run the way the traffic goes; a cable shows its heavier direction.
                val isBack = load != null && load[1] > load[0]
                drawPath(path, color.copy(alpha = dim), style = Stroke(thick, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 18f), (if (isBack) phase else -phase) * 24f), cap = StrokeCap.Round))
            }
            if (k.zoom > 0.45f && !isCord) curve.at(0.5f).let { (x, y) ->
                if (isBroken) text(AppText.get(if (wire != null) R.string.provider_link_broken else R.string.provider_joint_silent), x, y - 17, 11f, c.error, 220f, isBold = true, isCentred = true)
                else if (rate > 0.05 && hypot(curve.ax - curve.bx, curve.ay - curve.by) > 77) text(short(rate), x + if (isMap) 0f else 4f, y - 15, 11f, c.onSurfaceVariant.copy(alpha = dim), isCentred = isMap)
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
        val radius = CornerRadius(if (n.peer != null) 40f else if (n.shelf != null || n.device != null) 5f else 14f)
        if (isHinted) drawRoundRect(c.primary.copy(alpha = 0.18f), Offset(n.x - 10, n.y - 10), Size(n.width + 20, n.height + 20), CornerRadius(24f))
        drawRoundRect(if (n.peer != null) c.surfaceContainer else c.surfaceContainerHigh, at, size, radius, alpha = if (dim < 0.5f) dim else 1f)
        drawRoundRect(edge, at, size, radius, style = Stroke(if (isMarked || isLost || isHinted) 3.5f else 1.5f), alpha = dim)
        when {
            n.place != null -> point(n, n.place, k, dim)
            n.peer != null -> stranger(n, n.peer, k, dim)
            n.device != null -> front(n, n.device, use, hot, dim)
            n.shelf != null -> text(AppText.get(if (n.shelf.kind == Rack.Panel.CROSS) R.string.provider_cross else R.string.provider_patch_n, n.shelf.number + 1), n.x + 10, n.y + 2, 10.5f, c.onSurfaceVariant.copy(alpha = dim), n.width - 20, isBold = true)
            n.isSend -> sender(n, n.block!!, k, dim)
            else -> block(n, n.block!!, use, dim)
        }
        marks.path.indexOfFirst { it in n.ids }.takeIf { it >= 0 && n.peer == null && !n.isSend }?.let { i ->
            drawCircle(if (isLost) c.error else c.primary, 12f, Offset(n.x, n.y))
            text("${i + 1}", n.x, n.y - 8, 12f, if (isLost) c.onError else c.onPrimary, isBold = true, isCentred = true)
        }
        if (k.zoom >= 0.42f) n.spots.forEach { s -> socket(n, s, marks, from, dim) }
        if (board.fault(n, marks.faults) != null) {
            drawCircle(c.error, Board.FAULT, Offset(n.x + n.width, n.y))
            text("!", n.x + n.width, n.y - 10, 15f, c.onError, isBold = true, isCentred = true)
        }
        if (n.block != null && !n.isSend && k.zoom >= 0.42f) body(n.block, n.x + 12, n.y + Shape.HEAD, n.width - 24, dim)
    }

    private fun DrawScope.block(n: Node, b: Block, use: Double, dim: Float) {
        text(blockName(w, b) + if (b.type.isBoard) ": " + AppText.get(R.string.provider_half_receive) else "", n.x + 12, n.y + 8, 14f, c.onSurface.copy(alpha = dim), if (b.speed > 0) 128f else n.width - 24, isBold = true)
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

    /** The front of a device: a name and the load on top, ports of its boards below, one board on a unit. */
    private fun DrawScope.front(n: Node, d: Device, use: Double, hot: Block?, dim: Float) {
        val inside = w.inside(d.id)
        val (_, missing) = Kind.of(w, d.id)
        val boards = inside.filter { it.type.isBoard }
        val grey = c.onSurfaceVariant.copy(alpha = dim)
        text(deviceName(w, d), n.x + 10, n.y + 2, 11.5f, c.onSurface.copy(alpha = dim), if (boards.isEmpty()) 200f else 128f, isBold = true)
        fun title(b: Block) = AppText.get(blockTitle(b.type)) + " " + AppText.get(R.string.provider_ports_busy, taken(b), b.type.access)
        if (boards.isNotEmpty()) text(title(boards[0]), n.x + n.width - 52, n.y + 3, 10f, grey, 110f, isRight = true)
        bar(n.x + n.width - 44, n.y + 8, 34f, 4f, use, loadColor(use, c), dim)
        boards.drop(1).take(d.size.units - 1).forEachIndexed { i, b -> text(title(b), n.x + 10, n.y + (i + 1) * Front.UNIT + 3, 10f, grey, 200f) }
        // Units without a board tell what is going on inside.
        if (d.size.units <= boards.size && boards.isNotEmpty()) return
        val y = n.y + boards.size * Front.UNIT + if (boards.isEmpty()) 22 else 8
        val note = when {
            inside.isEmpty() -> AppText.get(R.string.provider_case_empty)
            boards.isEmpty() -> AppText.get(R.string.provider_no_jacks)
            missing.isNotEmpty() -> AppText.get(R.string.provider_kind_missing, missing.joinToString { AppText.get(blockTitle(it)) })
            hot != null && use > 0.75 -> AppText.get(R.string.provider_hottest, AppText.get(blockTitle(hot.type)), (use * 100).roundToInt())
            else -> AppText.get(R.string.provider_slots, inside.size, d.size.slots)
        }
        text(note, n.x + 10, y, 11f, (if (missing.isNotEmpty() && inside.isNotEmpty()) c.error else c.onSurfaceVariant).copy(alpha = dim), n.width - 20)
    }

    private fun taken(b: Block) = w.wires.filter { it.a.block == b.id || it.b.block == b.id }.sumOf { it.ports.size }

    /** The half of a board that sends: how full every cable is. */
    private fun DrawScope.sender(n: Node, b: Block, k: Camera, dim: Float) {
        text(blockName(w, b) + ": " + AppText.get(R.string.provider_half_send), n.x + 12, n.y + 8, 14f, c.onSurface.copy(alpha = dim), n.width - 24, isBold = true)
        if (k.zoom < 0.42f) return
        cables(b).take(5).forEachIndexed { i, x ->
            val y = n.y + Shape.HEAD - 4 + i * 16
            val use = report.useOf(x.id)
            text(cableName(w, b, x), n.x + 12, y, 11f, c.onSurfaceVariant.copy(alpha = dim), 108f)
            bar(n.x + 126, y + 6, 40f, 4f, use, loadColor(use, c), dim)
            text("${(use * 100).roundToInt()}%", n.x + n.width - 8, y, 10.5f, c.onSurface.copy(alpha = dim), 34f, isRight = true)
        }
    }

    private fun cables(b: Block) = w.wires.filter { x -> listOf(x.a, x.b).any { it.block == b.id && b.type.socket(it.socket)?.way == Way.LINE } }.sortedByDescending { report.useOf(it.id) }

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
        val wire = board.wireAt(s)
        val a = (if (fits) 1f else 0.25f) * dim
        if (s.side == Side.DOWN) {
            jack(s, wire, marks, isTarget, a)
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
        if (wire == null && s.side == Side.RIGHT && s.end.socket != "mirror") {
            // A free outlet offers to put the next block behind it.
            val (px, py) = s.x + 1 to s.y
            drawCircle(c.surfaceContainerHigh, 9f, Offset(px, py))
            drawCircle(c.primary.copy(alpha = a), 9f, Offset(px, py), style = Stroke(1.8f))
            drawLine(c.primary.copy(alpha = a), Offset(px - 4.5f, py), Offset(px + 4.5f, py), 1.8f)
            drawLine(c.primary.copy(alpha = a), Offset(px, py - 4.5f), Offset(px, py + 4.5f), 1.8f)
        } else
        drawCircle(color.copy(alpha = a), r, Offset(s.x, s.y), style = if (wire == null) Stroke(2f) else androidx.compose.ui.graphics.drawscope.Fill)
        val title = socketTitle(s.type!!, s.end.socket)
        text(title, if (s.side == Side.LEFT) s.x + 12 else s.x - 12, s.y - 8, 11f, color.copy(alpha = a), n.width * 0.47f, isRight = s.side == Side.RIGHT)
    }

    /** A port, a line of a patch panel or a place on the cross. Dark is free, colour is the load, yellow waits for a port. */
    private fun DrawScope.jack(s: Spot, wire: com.warfarellen.netops.arena.engine.provider.Wire?, marks: Marks, isTarget: Boolean, a: Float) {
        val b = w.block(s.end.block) ?: return
        val isBoard = b.type.isBoard
        val port = s.end.socket.drop(1).toIntOrNull() ?: 0
        val isDead = isBoard && s.end.socket[0] == 'a' && port in b.dead
        val isOff = isBoard && s.end.socket[0] == 'a' && port in b.setup.off
        val lines = live.report.lines[b.id]
        val isWaiting = !isBoard && b.type == BlockType.SUBSCRIBERS && s.index >= 0 && wire == null && lines != null && s.index < Math.ceil(lines.direct.wanted / com.warfarellen.netops.arena.engine.provider.Lines.perPort(w, b, BlockType.PORTS))
        val use = wire?.let { report.useOf(it.id) } ?: 0.0
        val isLit = wire != null && (report.wires[wire.id]?.sum() ?: 0.0) > 0.05
        val quality = if (isBoard) 1.0 else live.services[b.id]?.quality ?: 1.0
        val isPicked = marks.port == s.end && isBoard || marks.lineOf == b.id to s.index && !isBoard
        val color = when {
            isTarget || isPicked -> c.primary
            isDead -> c.error
            isOff -> c.outline
            isWaiting -> c.tertiary
            wire == null -> c.outlineVariant
            isLit -> if (!isBoard && quality < 0.5) c.error else loadColor(use, c)
            else -> c.onSurfaceVariant
        }
        val corner = Offset(s.x - s.width / 2, s.y - s.height / 2)
        val size = Size(s.width, s.height)
        drawRoundRect(if (wire != null && !isOff && !isDead) color.copy(alpha = if (isLit) 0.45f else 0.2f) else c.surfaceContainerHighest, corner, size, CornerRadius(2.5f), alpha = a)
        drawRoundRect(color, corner, size, CornerRadius(2.5f), style = Stroke(if (isPicked || wire != null && wire.id == marks.wire) 2.5f else if (isTarget) 2f else 1f), alpha = a)
        val label = when {
            isDead -> "×"
            isBoard -> if (s.width < 11) "" else port.toString()
            s.index < 0 -> blockName(w, b)
            else -> w.place(b.place)?.let { p -> if (p.kind == PlaceKind.CLIENT || b.segment != Segment.FLATS || p.kind != PlaceKind.CABINET) (s.index + 1).toString() else flats.getOrNull(s.index)?.toString() }.orEmpty()
        }
        text(label, s.x, s.y - 7.5f, if (s.index < 0) 10.5f else 9f, (if (isPicked || isTarget) c.primary else if (wire == null && !isWaiting) c.onSurfaceVariant else c.onSurface).copy(alpha = a), s.width, isCentred = true)
    }

    /** Numbers of flats on the lines of the patch panels. */
    private val flats: List<Int> by lazy { (board.view as? View.Point)?.let { w.place(it.id) }?.let { p -> Area.order(p, Segment.FLATS, Cable.DIRECT).map { (z, i) -> z * Area.FLATS + i + 1 } }.orEmpty() }

    fun DrawScope.bar(x: Float, y: Float, width: Float, height: Float, value: Double, color: Color, alpha: Float = 1f) {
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
            BlockType.PORTS, BlockType.PORTS48, BlockType.AGGREGATION, BlockType.PON -> {
                line(0, AppText.get(R.string.provider_ports_busy, taken(b), b.type.access), if (b.dead.isNotEmpty()) AppText.get(R.string.provider_ports_dead, b.dead.size) else "")
                val step = width / (b.type.access / 2)
                for (i in 0 until b.type.access) {
                    val x0 = w.wireIn(b.id, i + 1)
                    val isOn = x0 != null && (report.wires[x0.id]?.sum() ?: 0.0) > 0.05
                    drawRoundRect(if (i + 1 in b.dead) c.error else if (x0 == null) c.surfaceContainerLowest else if (isOn) loadColor(report.useOf(x0.id), c) else c.outline, Offset(x + i / 2 * step, y + 22 + i % 2 * 11), Size(step - 2, 8f), CornerRadius(1.5f), alpha = a)
                }
                for (i in 0 until b.type.fast) {
                    val x0 = w.wireAt(b.id, "u${i + 1}")
                    drawRoundRect(if (x0 == null) c.surfaceContainerLowest else loadColor(report.useOf(x0.id), c), Offset(x + i * (width / b.type.fast), y + 48), Size(width / b.type.fast - 4, 10f), CornerRadius(2f), alpha = a)
                }
                text(oversubscription(w, b)?.let { AppText.get(R.string.provider_oversubscription, it) } ?: AppText.get(R.string.provider_no_uplink), x, y + 62, 11f, dim, width)
            }
            BlockType.MMU -> {
                val queues = report.queues[b.id].orEmpty().entries.sortedByDescending { it.value.need }
                val memory = b.type.memoryAt(b.level)
                val used = queues.sumOf { it.value.used }
                line(0, AppText.get(R.string.provider_memory_of, short(used), short(memory)), "${(used / memory * 100).roundToInt()}%")
                // A column for every port: how much it keeps, the line is its limit.
                queues.take(8).forEachIndexed { i, (ref, q) ->
                    val cx = x + i * (width / 8)
                    val h = 40f
                    drawRoundRect(c.surfaceContainerLowest, Offset(cx, y + 20), Size(width / 8 - 4, h), CornerRadius(2f), alpha = a)
                    val full = (q.used / q.limit.coerceAtLeast(1.0)).coerceIn(0.0, 1.0).toFloat()
                    drawRoundRect(if (q.share < 0.97) c.error else loadColor(full * 0.9, c), Offset(cx, y + 20 + h * (1 - full)), Size(width / 8 - 4, h * full), CornerRadius(2f), alpha = a)
                    text(ref.substringAfter(':').removePrefix("a"), cx + (width / 8 - 4) / 2, y + 61, 9.5f, dim, width / 8, isCentred = true)
                }
                if (queues.isEmpty()) line(2, AppText.get(R.string.provider_no_packets))
            }
            BlockType.WRED -> line(0, AppText.get(R.string.provider_socket_early), short(note("early")))
            BlockType.COPP -> { line(0, AppText.get(R.string.provider_limit_of, speed(b.setup.limit.toDouble())), ""); line(1, AppText.get(R.string.provider_socket_over), short(note("over"))) }
            BlockType.LACP -> line(0, AppText.get(R.string.provider_bundles_n, net.trunks.values.count { t -> t.any { x -> w.block(x.a.block)?.device == b.device || w.block(x.b.block)?.device == b.device } }))
            BlockType.MAC -> {
                line(0, AppText.get(R.string.provider_entries, note("records").roundToInt(), b.type.recordsAt(b.level)))
                bar(x, y + 20, width, 4f, note("records") / b.type.recordsAt(b.level), c.primary, a)
                report.samples[b.id].orEmpty().lastOrNull { it.inPort != null }?.let { line(2, it.srcMac.takeLast(8), portTitle(it.inPort!!.substringAfter(':'))) } ?: line(2, AppText.get(R.string.provider_empty_table))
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

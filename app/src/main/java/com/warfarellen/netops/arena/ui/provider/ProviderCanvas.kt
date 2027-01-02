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
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.EventKind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Shape
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Wire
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
    /** False until the network has been shown whole for the first time. */
    var isPlaced = false

    val isFar: Boolean get() = zoom < FAR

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

    /** Brings a block that has just been placed into view: with the rest of its point when that stays readable, else alone. */
    fun reveal(board: Board, block: Int) {
        val n = board.node(block) ?: return
        if (zoom >= READABLE && sees(n)) return
        fit(board.bounds(n.inside.first().place), READABLE)
        if (!sees(n)) lookAt(n.x + n.width / 2, n.y + n.height / 2, maxOf(zoom, READABLE))
    }

    fun zoomAt(factor: Float, px: Float, py: Float) {
        val wx = x + px / zoom
        val wy = y + py / zoom
        zoom = (zoom * factor).coerceIn(MIN, MAX)
        x = wx - px / zoom
        y = wy - py / zoom
    }

    companion object {
        const val MIN = 0.07f
        const val MAX = 2.2f
        const val FAR = 0.3f
        /** The live contents of blocks are drawn from here on. */
        const val READABLE = 0.5f
        val Saver: Saver<Camera, Any> = listSaver(save = { listOf(it.x, it.y, it.zoom, if (it.isPlaced) 1f else 0f) }, restore = { Camera(it[0], it[1], it[2]).apply { isPlaced = it[3] == 1f } })
    }
}

/** What the canvas tells the screen. */
internal class CanvasActions(
    val onTap: (Hit) -> Unit,
    val onJoin: (End, End) -> Unit,
    val onMove: (Map<Int, Pair<Float, Float>>, device: Int?) -> Unit,
    val onMovePlace: (Int, Float, Float) -> Unit
)

/** What is marked on the canvas now. */
internal class Marks(
    val blocks: Set<Int> = emptySet(),
    val wire: Int? = null,
    val place: Int? = null,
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
    var device by mutableStateOf<Int?>(null)
    var place by mutableStateOf<Int?>(null)
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    var wireFrom by mutableStateOf<Spot?>(null)
    var wx by mutableFloatStateOf(0f)
    var wy by mutableFloatStateOf(0f)
    fun clear() { ids = emptySet(); device = null; place = null; dx = 0f; dy = 0f; wireFrom = null }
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
            val hit = now.hit(wx(down.position), wy(down.position), slop, camera.isFar)
            var moved = 0f
            var isPan = false
            var isMulti = false
            var last = down.position
            while (true) {
                val event = try { withTimeout(if (drag.wireFrom != null || drag.ids.isNotEmpty() || drag.device != null) 16L else 60_000L) { awaitPointerEvent() } } catch (_: PointerEventTimeoutCancellationException) { null }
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
                            val target = now.hit(drag.wx, drag.wy, slop * 1.4f, false)
                            val end = (target as? Hit.OnSpot)?.spot?.end ?: (target as? Hit.OnNode)?.node?.let { n -> n.spots.filter { fits(now, from.end, it.end) }.singleOrNull()?.end }
                            if (end != null && end != from.end) act.onJoin(from.end, end)
                        }
                        drag.ids.isNotEmpty() -> act.onMove(drag.ids.mapNotNull { id -> now.world.block(id)?.let { id to (it.x + drag.dx to it.y + drag.dy) } }.toMap(), null)
                        drag.device != null -> now.world.devices.firstOrNull { it.id == drag.device }?.let { act.onMove(mapOf(0 to (it.x + drag.dx to it.y + drag.dy)), it.id) }
                        drag.place != null -> now.world.place(drag.place!!)?.let { act.onMovePlace(it.id, it.x + drag.dx, it.y + drag.dy) }
                        !isPan -> act.onTap(hit)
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
                if (!isPan && drag.wireFrom == null && drag.ids.isEmpty() && drag.device == null && drag.place == null) when {
                    hit is Hit.OnSpot -> drag.wireFrom = hit.spot
                    hit is Hit.OnNode && !camera.isFar -> if (hit.node.device != null) drag.device = hit.node.device.id else drag.ids = if (marksNow.isSelecting && hit.node.block!!.id in marksNow.blocks) marksNow.blocks.filter { now.world.block(it)?.device == null }.toSet() else hit.node.ids
                    hit is Hit.OnHeader && marksNow.place == hit.place.id -> drag.place = hit.place.id
                    else -> isPan = true
                }
                when {
                    drag.wireFrom != null -> { drag.wx = wx(change.position); drag.wy = wy(change.position) }
                    isPan -> { camera.x -= delta.x / density / camera.zoom; camera.y -= delta.y / density / camera.zoom }
                    else -> { drag.dx += delta.x / density / camera.zoom; drag.dy += delta.y / density / camera.zoom }
                }
                change.consume()
            }
        }
    }
    Box(modifier.clipToBounds().testTag("provider_canvas").semantics { contentDescription = label }
        .onSizeChanged { camera.width = it.width / density; camera.height = it.height / density; if (!camera.isPlaced) camera.fit(board.bounds(), Camera.READABLE) }.then(gestures)) {
        val painter = remember(live, board, colors, measurer) { Painter(live, board, colors, measurer) }
        // Lines move all the time, blocks change once a second: two layers keep the work small.
        Canvas(Modifier.fillMaxSize()) { world(camera, density) { painter.grid(this, camera); painter.places(this, camera, marks, drag.place, drag.dx, drag.dy); painter.wires(this, camera, marks, phase) { id -> shift(drag, board, id) } } }
        Canvas(Modifier.fillMaxSize()) {
            world(camera, density) {
                painter.nodes(this, camera, marks, drag.wireFrom?.end ?: marks.from) { id -> shift(drag, board, id) }
                drag.wireFrom?.let { s ->
                    drawLine(colors.primary, Offset(s.x, s.y), Offset(drag.wx, drag.wy), 3f / camera.zoom.coerceAtMost(1f), StrokeCap.Round)
                    drawCircle(colors.primary, 7f, Offset(drag.wx, drag.wy))
                }
            }
        }
    }
}

private fun shift(drag: Dragging, board: Board, block: Int): Pair<Float, Float> {
    val b = board.world.block(block) ?: return 0f to 0f
    val isMoving = b.id in drag.ids || b.device != null && b.device == drag.device || b.place == drag.place
    return if (isMoving) drag.dx to drag.dy else 0f to 0f
}

internal fun fits(board: Board, a: End, b: End): Boolean = Provider.fits(board.world, a, b) == null

private fun DrawScope.world(camera: Camera, density: Float, block: DrawScope.() -> Unit) = withTransform({
    scale(density * camera.zoom, density * camera.zoom, Offset.Zero)
    translate(-camera.x, -camera.y)
}) { block() }

/** Text is measured bigger than one unit, so that it stays sharp when the canvas is zoomed in. */
private const val TEXT_SCALE = 3f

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

    fun places(d: DrawScope, k: Camera, marks: Marks, moving: Int?, dx: Float, dy: Float) = with(d) {
        w.places.forEach { p ->
            val x = p.x + if (moving == p.id) dx else 0f
            val y = p.y + if (moving == p.id) dy else 0f
            if (!isSeen(k, x, y, p.width, p.height)) return@forEach
            val accent = if (p.kind == PlaceKind.CLIENT) c.tertiary else c.primary
            val at = Offset(x, y)
            val size = Size(p.width, p.height)
            drawRoundRect(c.surfaceContainerLow, at, size, CornerRadius(26f))
            drawRoundRect(if (marks.place == p.id) accent else c.outlineVariant, at, size, CornerRadius(26f), style = Stroke(if (marks.place == p.id) 4f else 2f))
            val people = w.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }
            val quality = people.minOfOrNull { live.services[it.id]?.quality ?: 0.0 } ?: 1.0
            val mood = if (quality > 0.8) c.secondary else if (quality > 0.5) c.tertiary else c.error
            if (k.isFar) {
                // From afar a point is a name, its people and how they are doing.
                drawRoundRect(mood.copy(alpha = 0.16f), at, size, CornerRadius(26f))
                val s = (15f / k.zoom).coerceAtMost(120f)
                text(p.name, x + p.width / 2, y + p.height / 2 - s * 1.5f, s, c.onSurface, p.width - 20, isBold = true, isCentred = true)
                text(people.sumOf { w.group(it.id)?.count ?: 0.0 }.roundToInt().toString() + "  ·  " + perSecond(people.sumOf { live.services[it.id]?.income ?: 0.0 } - p.rent), x + p.width / 2, y + p.height / 2 + s * 0.2f, s * 0.85f, mood, p.width - 20, isCentred = true)
                return@forEach
            }
            drawCircle(mood, 7f, Offset(x + 24, y + 25))
            text(p.name, x + 42, y + 14, 16f, c.onSurface, p.width * 0.4f, isBold = true)
            text(AppText.get(placeTitle(p.kind)), x + 48 + p.width * 0.4f, y + 16, 13f, c.onSurfaceVariant, p.width * 0.25f)
            text(AppText.get(R.string.provider_rack, w.used(p.id), Provider.slotsOf(w, p)), x + p.width - 20, y + 16, 13f, if (w.used(p.id) >= Provider.slotsOf(w, p)) c.tertiary else c.onSurfaceVariant, 160f, isRight = true)
            drawLine(c.outlineVariant, Offset(x, y + Board.HEADER), Offset(x + p.width, y + Board.HEADER), 1f)
        }
    }

    fun wires(d: DrawScope, k: Camera, marks: Marks, phase: Float, shift: (Int) -> Pair<Float, Float>) = with(d) {
        w.wires.forEach { wire ->
            if (k.isFar && wire.link == Link.LOCAL) return@forEach
            val curve = board.curve(wire, shift) ?: return@forEach
            val left = minOf(curve.ax, curve.bx) - 260
            val top = minOf(curve.ay, curve.by) - 20
            if (!isSeen(k, left, top, maxOf(curve.ax, curve.bx) + 260 - left, maxOf(curve.ay, curve.by) + 20 - top)) return@forEach
            val load = report.wires[wire.id]
            val rate = load?.sum() ?: 0.0
            val isCable = w.block(wire.a.block)?.type?.socket(wire.a.socket)?.way == Way.LINE
            val isSide = w.block(wire.a.block)?.type?.socket(wire.a.socket)?.isSide == true
            val isBroken = wire.brokenUntil > w.time
            val isMarked = marks.wire == wire.id || wire.id in marks.pathWires
            val use = load?.let { maxOf(it[0], it[1]) / wire.speed } ?: 0.0
            val color = when {
                isBroken -> c.error
                isMarked -> c.primary
                wire.link != Link.LOCAL -> loadColor(use, c)
                rate <= 0.05 -> c.outline
                isSide -> c.tertiary
                isCable -> c.secondary
                else -> c.primary.copy(alpha = 0.75f)
            }
            val path = Path().apply { moveTo(curve.ax, curve.ay); cubicTo(curve.cx, curve.ay, curve.dx, curve.by, curve.bx, curve.by) }
            val thick = if (k.isFar) 4f / k.zoom else if (wire.link != Link.LOCAL) 7f else if (isCable) 4f else 2.5f
            val dim = if (marks.path.isNotEmpty() && !isMarked) 0.3f else 1f
            drawPath(path, color.copy(alpha = color.alpha * dim * if (rate > 0.05 && !isBroken) 0.55f else 1f), style = Stroke(thick + if (isMarked) 2f else 0f, pathEffect = if (isBroken || rate <= 0.05) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null, cap = StrokeCap.Round))
            if (rate > 0.05 && !isBroken && !k.isFar) {
                // The dashes run the way the traffic goes; a cable shows its heavier direction.
                val isBack = load != null && load[1] > load[0]
                drawPath(path, color.copy(alpha = dim), style = Stroke(thick, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 18f), (if (isBack) phase else -phase) * 24f), cap = StrokeCap.Round))
            }
            if (k.zoom > 0.5f || k.isFar && wire.link != Link.LOCAL) curve.at(0.5f).let { (x, y) ->
                val s = if (k.isFar) 11f / k.zoom else 11f
                if (isBroken) text(AppText.get(R.string.provider_link_broken), x, y - s * 1.5f, s, c.error, s * 20, isBold = true, isCentred = true)
                else if (rate > 0.05 && hypot(curve.ax - curve.bx, curve.ay - curve.by) > s * 7) text(short(rate), x, y - s * 1.5f, s, c.onSurfaceVariant.copy(alpha = dim), isCentred = true)
            }
        }
    }

    fun nodes(d: DrawScope, k: Camera, marks: Marks, from: End?, shift: (Int) -> Pair<Float, Float>) = with(d) {
        if (k.isFar) return@with
        board.nodes.forEach { n ->
            val (dx, dy) = shift(n.inside.first().id)
            if (!isSeen(k, n.x + dx, n.y + dy, n.width, n.height)) return@forEach
            withTransform({ translate(dx, dy) }) { node(this, n, k, marks, from) }
        }
    }

    private fun node(d: DrawScope, n: Node, k: Camera, marks: Marks, from: End?) = with(d) {
        val isMarked = n.ids.any { it in marks.blocks }
        val hot = n.inside.maxByOrNull { report.use(it) }!!
        val use = report.use(hot)
        val isLost = marks.lostAt in n.ids
        val dim = if (marks.path.isNotEmpty() && n.ids.none { it in marks.path }) 0.35f else 1f
        val at = Offset(n.x, n.y)
        val size = Size(n.width, n.height)
        val edge = when { isLost -> c.error; isMarked -> c.primary; use > 0.97 -> c.error; else -> c.outline }
        drawRoundRect(c.surfaceContainerHigh, at, size, CornerRadius(14f), alpha = dim)
        drawRoundRect(edge, at, size, CornerRadius(14f), style = Stroke(if (isMarked || isLost) 3.5f else 1.5f), alpha = dim)
        val title = n.device?.name ?: AppText.get(if (n.block!!.type == BlockType.SUBSCRIBERS) segmentTitle(n.block.segment!!) else blockTitle(n.block.type))
        text(title, n.x + 12, n.y + 8, 14f, c.onSurface.copy(alpha = dim), 120f, isBold = true)
        if (hot.speed > 0) {
            text(if (n.device != null) "${(use * 100).roundToInt()}%" else AppText.get(R.string.provider_level, hot.level), n.x + n.width - 10, n.y + 10, 11f, c.onSurfaceVariant.copy(alpha = dim), 56f, isRight = true)
            bar(n.x + 12, n.y + 33, n.width - 24, 5f, use, loadColor(use, c), dim)
        }
        marks.path.indexOfFirst { it in n.ids }.takeIf { it >= 0 }?.let { i ->
            drawCircle(if (isLost) c.error else c.primary, 12f, Offset(n.x, n.y))
            text("${i + 1}", n.x, n.y - 8, 12f, if (isLost) c.onError else c.onPrimary, isBold = true, isCentred = true)
        }
        if (k.zoom < 0.42f) return@with
        if (n.device != null) text(AppText.get(R.string.provider_device_blocks, n.inside.size), n.x + 12, n.y + 46, 11f, c.onSurfaceVariant, n.width - 24)
        else body(n.block!!, n.x + 12, n.y + Shape.HEAD, n.width - 24, dim)
        n.spots.forEach { s ->
            val isPicked = from == s.end
            val fits = from == null || isPicked || fits(board, from, s.end)
            val isFree = w.wireAt(s.end.block, s.end.socket) == null
            val color = when {
                isPicked || from != null && fits || s.end in marks.hints -> c.primary
                s.socket.isSide -> c.tertiary
                s.socket.way == Way.LINE -> c.secondary
                else -> c.onSurfaceVariant
            }
            val a = (if (fits) 1f else 0.25f) * dim
            val r = if (isPicked || from != null && fits || s.end in marks.hints) 8f else 5.5f
            if (s.end in marks.hints) drawCircle(c.primary.copy(alpha = 0.25f), 16f, Offset(s.x, s.y))
            drawCircle(c.surfaceContainerHigh, r, Offset(s.x, s.y))
            // An outlet without a wire is hollow: its packets are lost there.
            drawCircle(color.copy(alpha = a), r, Offset(s.x, s.y), style = if (isFree) Stroke(2f) else androidx.compose.ui.graphics.drawscope.Fill)
            text(socketTitle(s.type, s.end.socket), if (s.isLeft) s.x + 12 else s.x - 12, s.y - 8, 11f, color.copy(alpha = a), n.width * 0.47f, isRight = !s.isLeft)
        }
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
            BlockType.INTERNET -> line(0, AppText.get(R.string.provider_load_value, short(load), speed(b.speed)))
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
                if (w.events.any { it.kind == EventKind.ATTACK_DEVICE && it.target == b.place && it.from <= w.time }) line(2, AppText.get(R.string.provider_traffic_attack), color = c.error)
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

private val VLAN_COLORS = listOf(Color(0xFF5CCBFF), Color(0xFF3DDC97), Color(0xFFFFB84D), Color(0xFFB79CFF), Color(0xFFFF8FB1), Color(0xFF7FE3D2))
internal fun vlanColor(id: Int): Color = if (id == 0) Color(0xFF98A3B3) else VLAN_COLORS[(id / 10 - 1).mod(VLAN_COLORS.size)]

/** The network from above: points, links and the part that is on the screen. */
@Composable
internal fun MiniMap(live: Live, board: Board, camera: Camera, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val b = board.area().let { floatArrayOf(it[0] - 200, it[1] - 200, it[2] + 200, it[3] + 200) }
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
        live.world.wires.filter { it.link != Link.LOCAL }.forEach { w ->
            val p = board.spots[w.a] ?: return@forEach
            val q = board.spots[w.b] ?: return@forEach
            drawLine(if (w.brokenUntil > live.world.time) c.error else c.secondary, at(p.x, p.y), at(q.x, q.y), 3f)
        }
        live.world.places.forEach { p ->
            val q = live.world.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }.minOfOrNull { live.services[it.id]?.quality ?: 0.0 } ?: 1.0
            drawRoundRect(if (q > 0.8) c.secondary else if (q > 0.5) c.tertiary else c.error, at(p.x, p.y), Size(p.width * s, p.height * s), CornerRadius(4f))
        }
        drawRect(c.onSurface, at(camera.x, camera.y), Size(camera.width / camera.zoom * s, camera.height / camera.zoom * s), style = Stroke(2f))
    }
}

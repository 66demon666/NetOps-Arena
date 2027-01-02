package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/** Where the player looks on a large drawing. [x] and [y] are the corner of the view, [k] is pixels in one unit divided by the density. */
@Stable
internal class Camera(x: Float = 0f, y: Float = 0f, k: Float = 0f, private val least: Float = 0.25f, private val most: Float = 3.2f) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    /** 0 until something has been shown for the first time. */
    var k by mutableFloatStateOf(k)
    var view by mutableStateOf(Size.Zero)
    var density = 1f
    val isSet: Boolean get() = k > 0f
    val scale: Float get() = (if (k > 0f) k else 1f) * density

    fun toView(px: Float, py: Float) = Offset((px - x) * scale, (py - y) * scale)
    fun toWorld(o: Offset) = Offset(o.x / scale + x, o.y / scale + y)
    fun pan(by: Offset) { x -= by.x / scale; y -= by.y / scale }
    fun zoom(by: Float, at: Offset) { val p = toWorld(at); k = (k * by).coerceIn(least, most); x = p.x - at.x / scale; y = p.y - at.y / scale }
    /** Shows a rectangle whole, but not larger than [limit]. */
    fun show(left: Float, top: Float, right: Float, bottom: Float, limit: Float = 1.6f, pad: Float = 24f) {
        if (view.width <= 0f) return
        val w = (right - left).coerceAtLeast(1f); val h = (bottom - top).coerceAtLeast(1f)
        k = minOf((view.width / density - pad * 2) / w, (view.height / density - pad * 2) / h).coerceIn(least, limit)
        x = left - (view.width / scale - w) / 2; y = top - (view.height / scale - h) / 2
    }

    companion object { val Saver = listSaver<Camera, Float>({ listOf(it.x, it.y, it.k) }, { Camera(it[0], it[1], it[2]) }) }
}

/** What a finger holds on a drawing, and where the finger is, in units of the drawing. */
@Stable
internal class Hand<G : Any> {
    var held by mutableStateOf<G?>(null)
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
}

/** What can be done with a drawing. Everything a drag does has its way by touches too. */
internal class Grips<G : Any>(
    val onTap: (Float, Float) -> Unit,
    val onDoubleTap: (Float, Float) -> Unit = { _, _ -> },
    /** What begins to move at once: a line, a cord. */ val pull: (Float, Float) -> G? = { _, _ -> null },
    /** What is lifted by a long touch: a block, a device. */ val lift: (Float, Float) -> G? = { _, _ -> null },
    val onDrop: (G, Float, Float) -> Unit = { _, _, _ -> }
)

/** Touches, drags, long touches, moving and zooming of a large drawing. */
@Composable
internal fun <G : Any> Modifier.surface(camera: Camera, hand: Hand<G>, grips: Grips<G>, isFixed: Boolean = false): Modifier {
    val now by rememberUpdatedState(grips)
    val haptic = LocalHapticFeedback.current
    camera.density = LocalDensity.current.density
    return clipToBounds().onSizeChanged { camera.view = Size(it.width.toFloat(), it.height.toFloat()) }.pointerInput(camera, hand, isFixed) {
        var lastTap = 0L
        var lastAt = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown()
            val at = camera.toWorld(down.position)
            var held = now.pull(at.x, at.y)
            var isTap = false
            var isPan = false
            try {
                withTimeout(if (held == null) viewConfiguration.longPressTimeoutMillis else Long.MAX_VALUE / 2) {
                    while (!isTap && !isPan) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: e.changes.first()
                        when {
                            e.changes.size > 1 -> { held = null; isPan = true }
                            c.changedToUp() -> { c.consume(); isTap = true }
                            c.isConsumed -> { held = null; isPan = true }
                            (c.position - down.position).getDistance() > viewConfiguration.touchSlop -> { isPan = true; if (!isFixed || held != null) c.consume() }
                        }
                    }
                }
            } catch (_: PointerEventTimeoutCancellationException) {
                held = now.lift(at.x, at.y)
                if (held != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            if (isTap) {
                val isSecond = down.uptimeMillis - lastTap < 320 && (down.position - lastAt).getDistance() < 24 * density
                lastTap = if (isSecond) 0 else down.uptimeMillis; lastAt = down.position
                if (isSecond) now.onDoubleTap(at.x, at.y) else now.onTap(at.x, at.y)
                return@awaitEachGesture
            }
            val g = held
            if (g == null) {
                if (isFixed) return@awaitEachGesture
                do {
                    val e = awaitPointerEvent()
                    val zoom = e.calculateZoom()
                    if (e.calculateCentroidSize(false) > 0 && zoom != 1f) camera.zoom(zoom, e.calculateCentroid(false))
                    camera.pan(e.calculatePan())
                    e.changes.forEach { if (it.positionChanged()) it.consume() }
                } while (e.changes.any { it.pressed })
                return@awaitEachGesture
            }
            var last = currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: down.position
            fun follow() { camera.toWorld(last).let { hand.x = it.x; hand.y = it.y } }
            follow()
            hand.held = g
            try {
                while (true) {
                    val e = try { withTimeout(16L) { awaitPointerEvent() } } catch (_: PointerEventTimeoutCancellationException) { null }
                    if (e == null) {
                        if (isFixed) continue
                        // A finger at the edge moves the drawing under it.
                        val edge = 44f * density; val by = 7f * density
                        val move = Offset(if (last.x < edge) by else if (last.x > size.width - edge) -by else 0f, if (last.y < edge) by else if (last.y > size.height - edge) -by else 0f)
                        if (move != Offset.Zero) { camera.pan(move); follow() }
                        continue
                    }
                    val c = e.changes.firstOrNull { it.id == down.id } ?: e.changes.first()
                    last = c.position
                    c.consume()
                    follow()
                    if (!c.pressed) { now.onDrop(g, hand.x, hand.y); break }
                }
            } finally { hand.held = null }
        }
    }
}

/** A line with right angles; [radius] makes its corners round. */
internal fun bent(points: List<Offset>, radius: Float): Path = Path().apply {
    val p = points.filterIndexed { i, o -> i == 0 || o != points[i - 1] }
    if (p.isEmpty()) return@apply
    moveTo(p[0].x, p[0].y)
    for (i in 1 until p.size - 1) {
        fun toward(a: Offset, b: Offset): Offset { val d = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(0.01f); val r = minOf(radius, d / 2); return Offset(a.x + (b.x - a.x) * r / d, a.y + (b.y - a.y) * r / d) }
        val a = toward(p[i], p[i - 1])
        val b = toward(p[i], p[i + 1])
        lineTo(a.x, a.y)
        quadraticTo(p[i].x, p[i].y, b.x, b.y)
    }
    lineTo(p.last().x, p.last().y)
}

/** How far a point is from a line of straight parts. */
internal fun far(points: List<Offset>, x: Float, y: Float): Float = points.zipWithNext().minOfOrNull { (a, b) ->
    val dx = b.x - a.x
    val dy = b.y - a.y
    val t = if (dx == 0f && dy == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
    hypot(a.x + t * dx - x, a.y + t * dy - y)
} ?: Float.MAX_VALUE

/** A line of the scheme in the manner of the skin. Dashes run the way the traffic goes when there is a [phase]. */
internal fun DrawScope.wire(path: Path, color: Color, s: Skin, thick: Float, isDashed: Boolean = false, phase: Float? = null) {
    val dash = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(thick * 3f, thick * 2.2f)) else null
    if (!s.isDraft) drawPath(path, color.copy(alpha = 0.2f), style = Stroke(thick * 2.2f, join = StrokeJoin.Round, cap = StrokeCap.Round))
    drawPath(path, color, style = Stroke(thick, join = StrokeJoin.Round, pathEffect = dash))
    if (phase != null && !isDashed) { val n = thick * 9; drawPath(path, if (s.isDraft) s.accent else Color.White, style = Stroke(thick * 0.6f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(thick * 1.5f, n), -phase * (thick * 1.5f + n)))) }
}

/** One line of text that never leaves its width. Returns the width it has taken. */
internal fun DrawScope.label(m: TextMeasurer, text: String, style: TextStyle, x: Float, y: Float, width: Float, align: Int = 0): Float {
    if (width < 14f || text.isEmpty()) return 0f
    // Widths are rounded so that the measured texts are found in the cache while the drawing is being zoomed.
    val r = m.measure(text, style, TextOverflow.Ellipsis, false, 1, Constraints(maxWidth = (width / 8).toInt() * 8 + 8))
    drawText(r, topLeft = Offset(when (align) { 0 -> x; 1 -> x + (width - r.size.width) / 2; else -> x + width - r.size.width }, y))
    return r.size.width.toFloat()
}

internal fun Modifier.heightExact(dp: Float): Modifier = this.then(Modifier.height(dp.dp))
@Composable internal fun Modifier.scrolled(state: ScrollState): Modifier = verticalScroll(state)

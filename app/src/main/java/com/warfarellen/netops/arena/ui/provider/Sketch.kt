package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.math.hypot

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
    /** What begins to move at once: a line, a cord. */
    val pull: (Float, Float) -> G? = { _, _ -> null },
    /** What is lifted by a long touch: a block, a device. */
    val lift: (Float, Float) -> G? = { _, _ -> null },
    val onMove: (G, Float, Float) -> Unit = { _, _, _ -> },
    val onDrop: (G, Float, Float) -> Unit = { _, _, _ -> }
)

/** Touches, drags and long touches on a drawing that scrolls up and down. [unit] is dp in one unit of the drawing. */
@Composable
internal fun <G : Any> Modifier.grips(hand: Hand<G>, unit: Float, scroll: ScrollState?, grips: Grips<G>): Modifier {
    val now by rememberUpdatedState(grips)
    val k by rememberUpdatedState(unit * LocalDensity.current.density)
    val haptic = LocalHapticFeedback.current
    return pointerInput(hand) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val (fx, fy) = down.position.x / k to down.position.y / k
            var held = now.pull(fx, fy)
            var last = down.position
            var isTap = false
            var isMoved = false
            try {
                withTimeout(if (held == null) viewConfiguration.longPressTimeoutMillis else Long.MAX_VALUE / 2) {
                    while (!isTap && !isMoved) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id } ?: e.changes.first()
                        when {
                            e.changes.size > 1 -> { held = null; isMoved = true }
                            c.changedToUp() -> { c.consume(); isTap = true }
                            c.isConsumed -> { held = null; isMoved = true }
                            (c.position - down.position).getDistance() > viewConfiguration.touchSlop -> { last = c.position; isMoved = true; if (held != null) c.consume() }
                        }
                    }
                }
            } catch (_: PointerEventTimeoutCancellationException) {
                held = now.lift(fx, fy)
                if (held != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            if (isTap) { now.onTap(fx, fy); return@awaitEachGesture }
            val g = held ?: return@awaitEachGesture
            fun follow() { hand.x = last.x / k; hand.y = last.y / k; now.onMove(g, hand.x, hand.y) }
            hand.held = g
            follow()
            try {
                while (true) {
                    val e = try { withTimeout(16L) { awaitPointerEvent() } } catch (_: PointerEventTimeoutCancellationException) { null }
                    if (e == null) {
                        // A finger at the edge moves the drawing under it.
                        val s = scroll ?: continue
                        val at = last.y - s.value
                        val edge = 56f * density
                        val by = when { at < edge -> -9f * density; at > s.viewportSize - edge -> 9f * density; else -> continue }
                        val done = s.dispatchRawDelta(by)
                        if (done != 0f) { last = last.copy(y = last.y + done); follow() }
                        continue
                    }
                    val c = e.changes.firstOrNull { it.id == down.id } ?: e.changes.first()
                    last = c.position
                    c.consume()
                    if (!c.pressed) { hand.x = last.x / k; hand.y = last.y / k; now.onDrop(g, hand.x, hand.y); break }
                    follow()
                }
            } finally { hand.held = null }
        }
    }
}

/** Sizes of texts on a canvas do not depend on its zoom. */
@Composable
internal fun rememberMeasurer(): TextMeasurer {
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    return remember(resolver, direction) { TextMeasurer(resolver, Density(3f), direction, 400) }
}

/** A line with right angles and round corners. */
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

/** A line that carries something: dashes run the way the traffic goes. */
internal fun DrawScope.stream(path: Path, color: Color, thick: Float, phase: Float?, isDashed: Boolean = false) {
    drawPath(path, color, style = Stroke(thick, cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(thick * 2.5f, thick * 2f)) else null))
    if (phase != null && !isDashed) drawPath(path, Color.White.copy(alpha = 0.55f), style = Stroke((thick * 0.35f).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(thick, 30f), -phase * (thick + 30f))))
}

/** The end of a line that comes down into something. */
internal fun DrawScope.arrow(at: Offset, size: Float, color: Color, isUp: Boolean = false) = drawPath(Path().apply {
    val s = if (isUp) -1 else 1
    moveTo(at.x, at.y); lineTo(at.x - size, at.y - size * 1.5f * s); lineTo(at.x + size, at.y - size * 1.5f * s); close()
}, color)

internal fun near(a: Float, b: Float, by: Float) = abs(a - b) <= by

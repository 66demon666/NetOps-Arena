package com.warfarellen.netops.arena.ui.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.warfarellen.netops.arena.game.city.Kind

private fun DrawScope.path(at: Offset, size: Float, color: Color, thick: Float, build: Path.(u: Float) -> Unit) {
    val p = Path().apply { build(size / 20f); translate(at) }
    drawPath(p, color, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A small sign of a building: its outline tells what it is. Drawn in a square of 20 parts. */
internal fun DrawScope.house(kind: Kind, at: Offset, size: Float, color: Color, thick: Float) = path(at, size, color, thick) { u ->
    fun box(l: Int, t: Int, r: Int, b: Int) { moveTo(l * u, t * u); lineTo(r * u, t * u); lineTo(r * u, b * u); lineTo(l * u, b * u); close() }
    fun line(vararg p: Int) { moveTo(p[0] * u, p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u) }
    when (kind) {
        Kind.HOUSE -> { line(0, 10, 10, 1, 20, 10); line(3, 8, 3, 20, 17, 20, 17, 8); line(8, 20, 8, 14, 12, 14, 12, 20) }
        Kind.CAFE -> { line(1, 7, 3, 2, 17, 2, 19, 7, 1, 7); line(3, 7, 3, 20, 17, 20, 17, 7); line(7, 7, 7, 10); line(13, 7, 13, 10) }
        Kind.SCHOOL -> { box(0, 9, 20, 20); line(10, 9, 10, 0, 16, 3, 10, 6); line(5, 14, 6, 14); line(14, 14, 15, 14) }
        Kind.OFFICE, Kind.BASE -> { box(3, 1, 17, 20); listOf(6, 11, 15).forEach { y -> line(7, y, 8, y); line(12, y, 13, y) } }
        Kind.WAREHOUSE -> { line(0, 20, 0, 7, 10, 1, 20, 7, 20, 20, 0, 20); box(5, 11, 15, 20); line(5, 15, 15, 15) }
        Kind.PLANT -> { line(0, 20, 0, 9, 6, 13, 6, 9, 12, 13, 12, 9, 15, 11, 15, 1, 19, 1, 20, 20, 0, 20) }
        Kind.CENTER -> { box(2, 1, 18, 20); line(2, 7, 18, 7); line(2, 14, 18, 14); line(5, 4, 6, 4); line(5, 10, 6, 10); line(5, 17, 6, 17) }
    }
}

internal fun DrawScope.globe(at: Offset, size: Float, color: Color, thick: Float) {
    val c = at + Offset(size / 2, size / 2)
    drawCircle(color, size / 2, c, style = Stroke(thick))
    drawLine(color, Offset(at.x, c.y), Offset(at.x + size, c.y), thick)
    drawOval(color, Offset(c.x - size / 5, at.y), Size(size * 0.4f, size), style = Stroke(thick))
}

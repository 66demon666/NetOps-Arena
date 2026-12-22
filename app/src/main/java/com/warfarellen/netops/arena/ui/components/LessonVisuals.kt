package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.BorderStroke
import com.warfarellen.netops.arena.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.max

/**
 * Native visuals for lessons, written as fenced blocks so both built-in courses and AI lessons can use them:
 * ```sequence  A -> B: SYN   (--> dashed reply, "note: text" full-width note)
 * ```flow      one step per line, or A -> B -> C; a line starting with "?" is a decision
 * ```packet    Field: bits, or Field: 46-1500 bytes   (packed into 32-bit rows like RFC header diagrams)
 * ```stack     outer header first: Ethernet | IP | UDP | VXLAN | inner frame (encapsulation)
 * ```bars      label: value [unit]
 */
object LessonVisuals {
    private val arrow = Regex("""^(.+?)\s*(-->|->)\s*(.+?)\s*(?::\s*(.*))?$""")
    private val fieldSize = Regex("""(\d+)(?:\s*(?:[-–—]|\.\.+)\s*(\d+))?\s*(bytes?|octets?|байт\p{L}*|октет\p{L}*|B(?![\p{L}]))?""", RegexOption.IGNORE_CASE)
    private val payloadName = Regex("payload|\\bdata\\b|данные|нагрузк", RegexOption.IGNORE_CASE)
    private val number = Regex("""-?\d+(?:[.,]\d+)?""")
    val KINDS = setOf("sequence", "flow", "packet", "stack", "bars")

    data class SeqStep(val from: String, val to: String, val label: String, val dashed: Boolean, val note: Boolean = false)

    fun parseSequence(lines: List<String>): Pair<List<String>, List<SeqStep>> {
        val actors = mutableListOf<String>()
        val steps = mutableListOf<SeqStep>()
        lines.map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (line.startsWith("note:", ignoreCase = true)) {
                steps += SeqStep("", "", line.substringAfter(':').trim(), dashed = false, note = true)
                return@forEach
            }
            val m = arrow.find(line) ?: return@forEach
            val (a, op, b, label) = m.destructured
            listOf(a.trim(), b.trim()).forEach { if (it !in actors) actors += it }
            steps += SeqStep(a.trim(), b.trim(), label.trim(), dashed = op == "-->")
        }
        return actors.take(5) to steps.filter { it.note || (it.from in actors.take(5) && it.to in actors.take(5)) }
    }

    fun parseFlow(lines: List<String>): List<String> =
        lines.flatMap { line -> line.split("->").map { it.trim() } }.filter { it.isNotEmpty() }

    /** [bytes] is set when the size is given in bytes, e.g. "46–1500"; the diagram then shows bytes. */
    data class Field(val name: String, val bits: Int, val bytes: String? = null)

    fun parsePacket(lines: List<String>): List<Field> = lines.mapNotNull { line ->
        val parts = line.split(':', '|').map { it.trim() }
        if (parts.size < 2) return@mapNotNull null
        val m = fieldSize.find(parts[1]) ?: return@mapNotNull null
        val (from, to, unit) = m.destructured
        val size = from.toIntOrNull()?.coerceIn(1, 100_000) ?: return@mapNotNull null
        // Payload is always whole bytes, so "Payload: 46" is the 46-byte Ethernet minimum without its unit.
        val inBytes = unit.isNotEmpty() || (size % 8 != 0 && payloadName.containsMatchIn(parts[0]))
        if (inBytes) Field(parts[0], size * 8, if (to.isEmpty()) from else "$from–$to") else Field(parts[0], size)
    }

    /** Layout weight of a field: its bits, but never too narrow to hold a short label (1-bit flags). */
    fun fieldWeight(f: Field): Float = f.bits.coerceAtMost(32).toFloat().coerceAtLeast(MIN_FIELD_WEIGHT)

    private const val MIN_FIELD_WEIGHT = 4f

    /** Packs fields into 32-bit rows; a field longer than a row gets a row of its own. */
    fun packRows(fields: List<Field>): List<List<Field>> {
        val rows = mutableListOf<MutableList<Field>>()
        var used = 32
        fields.forEach { f ->
            if (f.bits >= 32) { rows += mutableListOf(f); used = 32; return@forEach }
            if (used + f.bits > 32) { rows += mutableListOf<Field>(); used = 0 }
            rows.last() += f; used += f.bits
        }
        return rows
    }

    fun parseStack(lines: List<String>): List<String> =
        lines.flatMap { it.split('|') }.map { it.trim() }.filter { it.isNotEmpty() }

    data class Bar(val label: String, val value: Double, val unit: String)

    fun parseBars(lines: List<String>): List<Bar> = lines.mapNotNull { line ->
        val label = line.substringBefore(':').trim()
        val rest = line.substringAfter(':', "").trim()
        val num = number.find(rest) ?: return@mapNotNull null
        val value = num.value.replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
        Bar(label, value, rest.substring(num.range.last + 1).trim())
    }.take(12)
}

@Composable
fun LessonVisual(kind: String, lines: List<String>, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("lesson_visual_$kind"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(Modifier.padding(12.dp)) {
            when (kind) {
                "sequence" -> SequenceDiagram(lines)
                "flow" -> FlowDiagram(LessonVisuals.parseFlow(lines))
                "packet" -> PacketDiagram(LessonVisuals.parsePacket(lines))
                "stack" -> StackDiagram(LessonVisuals.parseStack(lines))
                "bars" -> BarsDiagram(LessonVisuals.parseBars(lines))
            }
        }
    }
}

@Composable
private fun SequenceDiagram(lines: List<String>) {
    val (actors, steps) = remember(lines) { LessonVisuals.parseSequence(lines) }
    if (actors.size < 2) return
    val measurer = rememberTextMeasurer()
    val lineColor = MaterialTheme.colorScheme.outline
    val arrowColor = MaterialTheme.colorScheme.primary
    val replyColor = MaterialTheme.colorScheme.secondary
    val noteColor = MaterialTheme.colorScheme.tertiary
    val textColor = MaterialTheme.colorScheme.onSurface
    val labelStyle = TextStyle(fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily, color = textColor)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            actors.forEach { a ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            a, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val width = constraints.maxWidth.toFloat()
            val colW = width / actors.size
            fun x(a: String) = colW * actors.indexOf(a) + colW / 2
            // Labels wrap instead of being cut, so every row is as tall as its own text.
            val labels = remember(steps, width, labelStyle, noteColor, density) {
                steps.map { st ->
                    val maxW = if (st.note) width else max(abs(x(st.to) - x(st.from)) - 8f, colW * 0.9f)
                    measurer.measure(
                        st.label, if (st.note) labelStyle.copy(color = noteColor) else labelStyle,
                        constraints = Constraints(maxWidth = maxW.toInt().coerceAtLeast(1)), density = density
                    )
                }
            }
            val gap = with(density) { 18.dp.toPx() }
            val baselines = labels.runningFold(0f) { y, l -> y + l.size.height + gap }.drop(1)
            val height = with(density) { (baselines.lastOrNull() ?: 0f).toDp() } + 12.dp
            Canvas(Modifier.fillMaxWidth().height(height)) {
                actors.forEach { a ->
                    drawLine(lineColor, Offset(x(a), 0f), Offset(x(a), size.height), strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                }
                steps.forEachIndexed { i, st ->
                    val y = baselines[i]
                    val layout = labels[i]
                    if (st.note) {
                        drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2, y - layout.size.height))
                        return@forEachIndexed
                    }
                    val x1 = x(st.from); val x2 = x(st.to)
                    drawArrow(Offset(x1, y), Offset(x2, y), if (st.dashed) replyColor else arrowColor, st.dashed)
                    val cx = (x1 + x2) / 2 - layout.size.width / 2
                    drawText(layout, topLeft = Offset(cx.coerceIn(0f, size.width - layout.size.width), y - layout.size.height - 2.dp.toPx()))
                }
            }
        }
    }
}

private fun abs(v: Float) = if (v < 0) -v else v

private fun DrawScope.drawArrow(from: Offset, to: Offset, color: Color, dashed: Boolean) {
    drawLine(color, from, to, strokeWidth = 2.5f, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) else null)
    val dir = if (to.x >= from.x) 1f else -1f
    val head = 9.dp.toPx()
    drawLine(color, to, Offset(to.x - dir * head, to.y - head / 1.6f), strokeWidth = 2.5f)
    drawLine(color, to, Offset(to.x - dir * head, to.y + head / 1.6f), strokeWidth = 2.5f)
}

@Composable
private fun FlowDiagram(steps: List<String>) {
    val palette = diagramPalette()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        steps.forEachIndexed { i, raw ->
            val decision = raw.startsWith("?")
            val text = raw.removePrefix("?").trim()
            val (bg, fg) = if (decision) palette[2] else palette[1]
            Surface(
                shape = RoundedCornerShape(if (decision) 18.dp else 10.dp),
                color = bg,
                modifier = Modifier.fillMaxWidth(0.88f)
            ) {
                Text(
                    (if (decision) "◇ " else "") + text,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = fg,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (i < steps.lastIndex) Text("↓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** [preferred] when it reads well on [background], otherwise black or white. Some phones' dynamic palettes pair them badly. */
internal fun readableOn(background: Color, preferred: Color): Color {
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
    if (contrast(preferred, background) >= 4.5f) return preferred
    return if (contrast(Color.Black, background) >= contrast(Color.White, background)) Color.Black else Color.White
}

/** Container colours of the diagrams, each with a text colour that is readable on it. */
@Composable
private fun diagramPalette(): List<Pair<Color, Color>> = with(MaterialTheme.colorScheme) {
    listOf(
        primaryContainer to onPrimaryContainer,
        secondaryContainer to onSecondaryContainer,
        tertiaryContainer to onTertiaryContainer
    ).map { (bg, fg) -> bg to readableOn(bg, fg) }
}

@Composable
private fun fieldSizeText(f: LessonVisuals.Field): String =
    if (f.bytes != null) stringResource(R.string.bytes_count, f.bytes) else stringResource(R.string.bits_count, f.bits)

@Composable
private fun PacketDiagram(fields: List<LessonVisuals.Field>) {
    val rows = remember(fields) { LessonVisuals.packRows(fields) }
    val palette = diagramPalette()
    val gap = 3.dp
    val cellPadding = 3.dp
    val labelStyle = MaterialTheme.typography.labelSmall
    val nameStyle = labelStyle.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = maxWidth
        // Fields too narrow for their name or size are spelled out under the diagram.
        val legend = mutableListOf<LessonVisuals.Field>()
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth()) {
                Text("0", style = labelStyle, modifier = Modifier.weight(1f))
                Text("15", style = labelStyle, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Text("31", style = labelStyle, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
            var colorIdx = 0
            rows.forEach { row ->
                val spare = (32 - row.sumOf { it.bits }).coerceAtLeast(0)
                val totalWeight = row.sumOf { LessonVisuals.fieldWeight(it).toDouble() }.toFloat() + spare
                val cells = row.size + if (spare > 0) 1 else 0
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { f ->
                        val (bg, fg) = palette[colorIdx++ % palette.size]
                        val weight = LessonVisuals.fieldWeight(f)
                        val room = with(density) { ((full - gap * (cells - 1)) * (weight / totalWeight) - cellPadding * 2).toPx() }
                        fun fits(text: String, style: TextStyle) =
                            text.split(' ').all { measurer.measure(it, style, softWrap = false).size.width <= room }
                        val size = fieldSizeText(f)
                        val sizeFits = measurer.measure(size, labelStyle, softWrap = false).size.width <= room
                        if (!sizeFits || !fits(f.name, nameStyle)) legend += f
                        Column(
                            Modifier.weight(weight).fillMaxHeight().heightIn(min = 40.dp)
                                .background(bg, RoundedCornerShape(6.dp)).padding(horizontal = cellPadding, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(f.name, style = nameStyle, color = fg, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (sizeFits) size else f.bytes ?: f.bits.toString(), style = labelStyle, color = fg, maxLines = 1)
                        }
                    }
                    if (spare > 0) Box(Modifier.weight(spare.toFloat()))
                }
            }
            if (legend.isNotEmpty()) {
                val parts = legend.map { "${it.name} — ${fieldSizeText(it)}" }
                Text(
                    parts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).testTag("packet_legend")
                )
            }
        }
    }
}

@Composable
private fun StackDiagram(layers: List<String>) {
    val colors = diagramPalette() +
        (MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface)
    @Composable
    fun Layer(i: Int) {
        val (bg, fg) = colors[i % colors.size]
        Column(
            Modifier.fillMaxWidth().background(bg, RoundedCornerShape(10.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(layers[i], style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = fg)
            if (i < layers.lastIndex) Layer(i + 1)
        }
    }
    if (layers.isNotEmpty()) Layer(0)
}

@Composable
private fun BarsDiagram(bars: List<LessonVisuals.Bar>) {
    val maxV = bars.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        bars.forEach { b ->
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text(b.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val v = if (b.value % 1.0 == 0.0) b.value.toLong().toString() else b.value.toString()
                    Text("$v ${b.unit}".trim(), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth((b.value / maxV).toFloat().coerceIn(0.02f, 1f)).height(8.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}

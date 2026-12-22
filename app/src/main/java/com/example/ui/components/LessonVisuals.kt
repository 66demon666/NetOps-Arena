package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import com.example.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.max

/**
 * Native visuals for lessons, written as fenced blocks so both built-in courses and AI lessons can use them:
 * ```sequence  A -> B: SYN   (--> dashed reply, "note: text" full-width note)
 * ```flow      one step per line, or A -> B -> C; a line starting with "?" is a decision
 * ```packet    Field: bits   (packed into 32-bit rows like RFC header diagrams)
 * ```stack     outer header first: Ethernet | IP | UDP | VXLAN | inner frame (encapsulation)
 * ```bars      label: value [unit]
 */
object LessonVisuals {
    private val arrow = Regex("""^(.+?)\s*(-->|->)\s*(.+?)\s*(?::\s*(.*))?$""")
    private val digits = Regex("\\d+")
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

    data class Field(val name: String, val bits: Int)

    fun parsePacket(lines: List<String>): List<Field> = lines.mapNotNull { line ->
        val parts = line.split(':', '|').map { it.trim() }
        if (parts.size < 2) return@mapNotNull null
        val bits = digits.find(parts[1])?.value?.toIntOrNull() ?: return@mapNotNull null
        Field(parts[0], bits.coerceIn(1, 4096))
    }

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
        Row(Modifier.fillMaxWidth()) {
            actors.forEach { a ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            a, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        val rowH = 54.dp
        Canvas(Modifier.fillMaxWidth().height(rowH * steps.size + 8.dp)) {
            val colW = size.width / actors.size
            fun x(a: String) = colW * actors.indexOf(a) + colW / 2
            actors.forEach { a ->
                drawLine(lineColor, Offset(x(a), 0f), Offset(x(a), size.height), strokeWidth = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
            steps.forEachIndexed { i, st ->
                val y = rowH.toPx() * (i + 1) - 6.dp.toPx()
                if (st.note) {
                    val layout = measurer.measure(st.label, labelStyle.copy(color = noteColor), constraints = Constraints(maxWidth = size.width.toInt()))
                    drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2, y - layout.size.height))
                    return@forEachIndexed
                }
                val x1 = x(st.from); val x2 = x(st.to)
                val color = if (st.dashed) replyColor else arrowColor
                drawArrow(Offset(x1, y), Offset(x2, y), color, st.dashed)
                val maxW = max(abs(x2 - x1) - 8f, colW * 0.9f).toInt()
                val layout = measurer.measure(st.label, labelStyle, constraints = Constraints(maxWidth = maxW), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val cx = (x1 + x2) / 2 - layout.size.width / 2
                drawText(layout, topLeft = Offset(cx.coerceIn(0f, size.width - layout.size.width), y - layout.size.height - 2.dp.toPx()))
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
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        steps.forEachIndexed { i, raw ->
            val decision = raw.startsWith("?")
            val text = raw.removePrefix("?").trim()
            Surface(
                shape = RoundedCornerShape(if (decision) 18.dp else 10.dp),
                color = if (decision) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(0.88f)
            ) {
                Text(
                    (if (decision) "◇ " else "") + text,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (decision) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (i < steps.lastIndex) Text("↓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PacketDiagram(fields: List<LessonVisuals.Field>) {
    val rows = remember(fields) { LessonVisuals.packRows(fields) }
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer
    )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text("0", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Text("15", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text("31", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        var colorIdx = 0
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val total = row.sumOf { it.bits }.coerceAtLeast(1)
                row.forEach { f ->
                    val c = palette[colorIdx++ % palette.size]
                    Box(
                        Modifier.weight(if (f.bits >= 32) 32f else f.bits.toFloat()).heightIn(min = 40.dp)
                            .background(c, RoundedCornerShape(6.dp)).padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(f.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
                            Text(stringResource(R.string.bits_count, f.bits), style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFontFamily)
                        }
                    }
                }
                if (total < 32) Box(Modifier.weight((32 - total).toFloat()))
            }
        }
    }
}

@Composable
private fun StackDiagram(layers: List<String>) {
    val colors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.surfaceContainerHighest
    )
    @Composable
    fun Layer(i: Int) {
        Column(
            Modifier.fillMaxWidth().background(colors[i % colors.size], RoundedCornerShape(10.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(layers[i], style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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

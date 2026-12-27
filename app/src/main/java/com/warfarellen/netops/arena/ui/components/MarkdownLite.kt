package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.BorderStroke
import com.warfarellen.netops.arena.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/** Blocks of the light markdown used by lessons (AI-written and hand-written). */
sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>, val start: Int = 1) : MdBlock
    data class Code(val code: String, val lang: String = "") : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    /** Diagram written as a fenced block (see LessonVisuals). */
    data class Visual(val kind: String, val lines: List<String>) : MdBlock
    /** "> [!KEY] text" style highlight box. */
    data class Callout(val kind: CalloutKind, val text: String) : MdBlock
}

enum class CalloutKind { NOTE, TIP, WARN, KEY, TLDR }

object MarkdownLite {
    private val calloutMarker = Regex("""^\[!(\w+)]\s*""")
    private val tableDivider = Regex(":?-{2,}:?")
    private val whitespace = Regex("\\s+")
    private val numbered = Regex("^\\s*\\d{1,3}[.)]\\s+")
    private val bullet = Regex("^\\s*[-*•]\\s+")

    fun parse(text: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val lines = text.replace("\r", "").lines()
        var i = 0
        val para = StringBuilder()
        fun flushPara() {
            if (para.isNotBlank()) blocks += MdBlock.Paragraph(para.toString().trim())
            para.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    val lang = trimmed.removePrefix("```").trim().lowercase()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        code.appendLine(lines[i]); i++
                    }
                    blocks += if (lang in LessonVisuals.KINDS) {
                        MdBlock.Visual(lang, code.lines().map { it.trim() }.filter { it.isNotEmpty() })
                    } else MdBlock.Code(code.toString().trimEnd(), lang)
                }
                trimmed.startsWith(">") -> {
                    flushPara()
                    val quote = StringBuilder()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quote.append(lines[i].trim().removePrefix(">").trim()).append(' '); i++
                    }
                    i--
                    var body = quote.toString().trim()
                    val marker = calloutMarker.find(body)
                    val kind = when (marker?.groupValues?.get(1)?.uppercase()) {
                        "TIP" -> CalloutKind.TIP
                        "WARN", "WARNING", "CAUTION" -> CalloutKind.WARN
                        "KEY", "IMPORTANT" -> CalloutKind.KEY
                        "TLDR", "SUMMARY" -> CalloutKind.TLDR
                        else -> CalloutKind.NOTE
                    }
                    if (marker != null) body = body.substring(marker.range.last + 1).trim()
                    if (body.isNotEmpty()) blocks += MdBlock.Callout(kind, body)
                }
                trimmed.startsWith("#") -> {
                    flushPara()
                    blocks += MdBlock.Heading(trimmed.trimStart('#').trim())
                }
                trimmed.startsWith("|") -> {
                    flushPara()
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val cells = lines[i].trim().trim('|').split('|').map { it.trim() }
                        if (!cells.all { it.matches(tableDivider) }) rows += cells
                        i++
                    }
                    i--
                    if (rows.isNotEmpty()) blocks += MdBlock.Table(rows.first(), rows.drop(1))
                }
                bullet.find(line) != null -> {
                    flushPara()
                    val (items, next) = readList(lines, i, bullet)
                    blocks += MdBlock.Bullets(items)
                    i = next - 1
                }
                numbered.find(line) != null -> {
                    flushPara()
                    val start = line.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 1
                    val (items, next) = readList(lines, i, numbered)
                    blocks += MdBlock.Numbered(items, start)
                    i = next - 1
                }
                trimmed.isEmpty() -> flushPara()
                else -> para.append(if (para.isEmpty()) trimmed else " $trimmed")
            }
            i++
        }
        flushPara()
        return blocks
    }

    /**
     * Reads list items from [from]; returns them with the index of the first line after the list.
     * A wrapped source line stays in its item, and a blank line between two items does not split the list.
     */
    private fun readList(lines: List<String>, from: Int, marker: Regex): Pair<List<String>, Int> {
        val items = mutableListOf<String>()
        var i = from
        while (i < lines.size) {
            val line = lines[i]
            when {
                marker.find(line) != null -> items += line.replaceFirst(marker, "").trim()
                line.isBlank() -> {
                    val next = (i until lines.size).firstOrNull { lines[it].isNotBlank() } ?: return items to lines.size
                    if (marker.find(lines[next]) == null) return items to i
                    i = next
                    continue
                }
                startsBlock(line) -> return items to i
                else -> items[items.lastIndex] = "${items.last()} ${line.trim()}".trim()
            }
            i++
        }
        return items to i
    }

    private fun startsBlock(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("```") || t.startsWith(">") || t.startsWith("#") || t.startsWith("|") ||
            bullet.find(line) != null || numbered.find(line) != null
    }

    /** **bold**, *italic* and `code` inline spans; bold and italic may contain the other spans. */
    fun inline(text: String, codeColor: Color): AnnotatedString = buildAnnotatedString { appendInline(text, codeColor) }

    private fun AnnotatedString.Builder.appendInline(text: String, codeColor: Color) {
        var i = 0
        while (i < text.length) {
            val italicEnd = if (text[i] == '*') italicEnd(text, i) else -1
            when {
                text.startsWith("**", i) && text.indexOf("**", i + 2) > i -> {
                    val end = text.indexOf("**", i + 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { appendInline(text.substring(i + 2, end), codeColor) }
                    i = end + 2
                }
                italicEnd > 0 -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(text.substring(i + 1, italicEnd), codeColor) }
                    i = italicEnd + 1
                }
                text[i] == '`' && text.indexOf('`', i + 1) > i -> {
                    val end = text.indexOf('`', i + 1)
                    withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, color = codeColor)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                }
                else -> { append(text[i]); i++ }
            }
        }
    }

    /**
     * End of an *italic* span opened at [open], or -1. Asterisks that are not emphasis stay as they are:
     * multicast "(*, G)" and "(*,G)", "2*3*4", "* * *".
     */
    private fun italicEnd(text: String, open: Int): Int {
        if (open > 0 && (text[open - 1].isLetterOrDigit() || text[open - 1] == '*')) return -1
        val first = text.getOrNull(open + 1) ?: return -1
        if (!first.isLetterOrDigit() && first !in "«“\"(`") return -1
        var j = open + 1
        while (j < text.length) {
            when {
                text[j] == '`' -> j = text.indexOf('`', j + 1).takeIf { it > 0 } ?: return -1
                text[j] == '*' -> {
                    val closes = !text[j - 1].isWhitespace() && text[j - 1] !in "(," &&
                        text.getOrNull(j + 1).let { it == null || (!it.isLetterOrDigit() && it != '*') }
                    return if (closes) j else -1
                }
            }
            j++
        }
        return -1
    }

    fun wordCount(text: String): Int = text.split(whitespace).count { it.isNotBlank() }
}

/** Lesson text renderer. Everything is shown in place: the reading pages have no collapsed parts. */
@Composable
fun MarkdownLiteText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { MarkdownLite.parse(text) }
    val codeColor = MaterialTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { MdBlockView(it, codeColor) }
    }
}

@Composable
private fun MdBlockView(block: MdBlock, codeColor: Color) {
    when (block) {
        is MdBlock.Heading -> Text(
            MarkdownLite.inline(block.text, codeColor),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )
        is MdBlock.Paragraph -> Text(MarkdownLite.inline(block.text, codeColor), style = MaterialTheme.typography.bodyLarge)
        is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEach { item -> ListItemRow("•", 18.dp, item, codeColor) }
        }
        is MdBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEachIndexed { idx, item -> ListItemRow("${block.start + idx}.", 26.dp, item, codeColor) }
        }
        is MdBlock.Code -> CliTerminalBox(code = block.code, headerLabel = block.lang.ifBlank { stringResource(R.string.md_code_example) })
        is MdBlock.Table -> MdTable(block, codeColor)
        is MdBlock.Visual -> LessonVisual(block.kind, block.lines)
        is MdBlock.Callout -> CalloutBox(block, codeColor)
    }
}

/** Marker and text share the paragraph style, so list text matches the body and the baselines line up. */
@Composable
private fun ListItemRow(marker: String, markerWidth: Dp, item: String, codeColor: Color) {
    Row {
        Text(marker, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.widthIn(min = markerWidth))
        Text(MarkdownLite.inline(item, codeColor), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CalloutBox(c: MdBlock.Callout, codeColor: Color) {
    val (accent, label) = when (c.kind) {
        CalloutKind.TIP -> MaterialTheme.colorScheme.secondary to stringResource(R.string.md_callout_tip)
        CalloutKind.WARN -> MaterialTheme.colorScheme.error to stringResource(R.string.md_callout_warn)
        CalloutKind.KEY -> MaterialTheme.colorScheme.tertiary to stringResource(R.string.md_callout_key)
        CalloutKind.TLDR -> MaterialTheme.colorScheme.primary to stringResource(R.string.md_callout_tldr)
        CalloutKind.NOTE -> MaterialTheme.colorScheme.outline to stringResource(R.string.md_callout_note)
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("md_callout_${c.kind.name.lowercase()}")
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.Bold)
            Text(MarkdownLite.inline(c.text, codeColor), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MdTable(table: MdBlock.Table, codeColor: Color) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        // Wide comparison tables scroll sideways inside their own box; text never gets clipped.
        Column(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val all = listOf(table.header) + table.rows
            all.forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { cell ->
                        Text(
                            MarkdownLite.inline(cell, codeColor),
                            style = if (r == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(if (row.size <= 2) 150.dp else 120.dp)
                        )
                    }
                }
            }
        }
    }
}

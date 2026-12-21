package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import com.example.R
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily

/** Blocks of the light markdown used by lessons (AI-written and hand-written). */
sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>) : MdBlock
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
    private val numbered = Regex("^\\s*\\d+[.)]\\s+")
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
                bullet.find(line)?.range?.first == 0 -> {
                    flushPara()
                    val items = mutableListOf<String>()
                    while (i < lines.size && bullet.find(lines[i])?.range?.first == 0) {
                        items += lines[i].replaceFirst(bullet, "").trim(); i++
                    }
                    i--
                    blocks += MdBlock.Bullets(items)
                }
                numbered.find(line)?.range?.first == 0 -> {
                    flushPara()
                    val items = mutableListOf<String>()
                    while (i < lines.size && numbered.find(lines[i])?.range?.first == 0) {
                        items += lines[i].replaceFirst(numbered, "").trim(); i++
                    }
                    i--
                    blocks += MdBlock.Numbered(items)
                }
                trimmed.isEmpty() -> flushPara()
                else -> para.append(if (para.isEmpty()) trimmed else " $trimmed")
            }
            i++
        }
        flushPara()
        return blocks
    }

    /** **bold** and `code` inline spans. */
    fun inline(text: String, codeColor: Color): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) && text.indexOf("**", i + 2) > i -> {
                    val end = text.indexOf("**", i + 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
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

    fun wordCount(text: String): Int = text.split(whitespace).count { it.isNotBlank() }
}

/**
 * Lesson text renderer. Long texts with several headings fold into sections (the first one open),
 * so a long lesson reads as a list of short parts instead of a wall of text.
 */
@Composable
fun MarkdownLiteText(text: String, modifier: Modifier = Modifier, foldLongSections: Boolean = true) {
    val blocks = remember(text) { MarkdownLite.parse(text) }
    val codeColor = MaterialTheme.colorScheme.primary
    val headings = blocks.count { it is MdBlock.Heading }
    val fold = foldLongSections && headings >= 2 && MarkdownLite.wordCount(text) > 350
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!fold) {
            blocks.forEach { MdBlockView(it, codeColor) }
        } else {
            val preface = blocks.takeWhile { it !is MdBlock.Heading }
            preface.forEach { MdBlockView(it, codeColor) }
            val groups = mutableListOf<Pair<MdBlock.Heading, MutableList<MdBlock>>>()
            blocks.drop(preface.size).forEach { b ->
                if (b is MdBlock.Heading) groups += b to mutableListOf() else groups.last().second += b
            }
            groups.forEachIndexed { gi, (head, body) ->
                FoldSection(head.text, body, codeColor, initiallyOpen = gi == 0)
            }
        }
    }
}

@Composable
private fun FoldSection(title: String, body: List<MdBlock>, codeColor: Color, initiallyOpen: Boolean) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { androidx.compose.runtime.mutableStateOf(initiallyOpen) }
    val words = remember(body) {
        body.sumOf { b ->
            when (b) {
                is MdBlock.Paragraph -> MarkdownLite.wordCount(b.text)
                is MdBlock.Bullets -> b.items.sumOf { MarkdownLite.wordCount(it) }
                is MdBlock.Numbered -> b.items.sumOf { MarkdownLite.wordCount(it) }
                is MdBlock.Callout -> MarkdownLite.wordCount(b.text)
                else -> 0
            }
        }
    }
    val visuals = body.count { it is MdBlock.Visual || it is MdBlock.Table }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (open) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.testTag("md_fold"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(MarkdownLite.inline(title, codeColor), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.md_read_minutes, (words / 180).coerceAtLeast(1)) + if (visuals > 0) " • " + stringResource(R.string.md_visuals_count, visuals) else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(if (open) "▴" else "▾", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (open) body.forEach { MdBlockView(it, codeColor) }
        }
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
        is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEach { item ->
                Row {
                    Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(18.dp))
                    Text(MarkdownLite.inline(item, codeColor), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is MdBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { idx, item ->
                Row {
                    Text("${idx + 1}.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(24.dp))
                    Text(MarkdownLite.inline(item, codeColor), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is MdBlock.Code -> CliTerminalBox(code = block.code, headerLabel = block.lang.ifBlank { stringResource(R.string.md_code_example) })
        is MdBlock.Table -> MdTable(block, codeColor)
        is MdBlock.Visual -> LessonVisual(block.kind, block.lines)
        is MdBlock.Callout -> CalloutBox(block, codeColor)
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

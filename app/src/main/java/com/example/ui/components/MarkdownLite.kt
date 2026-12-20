package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
    data class Code(val code: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
}

object MarkdownLite {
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
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        code.appendLine(lines[i]); i++
                    }
                    blocks += MdBlock.Code(code.toString().trimEnd())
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
                        if (!cells.all { it.matches(Regex(":?-{2,}:?")) }) rows += cells
                        i++
                    }
                    i--
                    if (rows.isNotEmpty()) blocks += MdBlock.Table(rows.first(), rows.drop(1))
                }
                bullet.containsMatchIn(line) && bullet.find(line)!!.range.first == 0 -> {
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

    fun wordCount(text: String): Int = text.split(Regex("\\s+")).count { it.isNotBlank() }
}

@Composable
fun MarkdownLiteText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { MarkdownLite.parse(text) }
    val codeColor = MaterialTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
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
                is MdBlock.Code -> CliTerminalBox(code = block.code, headerLabel = "пример")
                is MdBlock.Table -> MdTable(block, codeColor)
            }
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

package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiPromptEdits
import com.warfarellen.netops.arena.data.ai.PromptProblem
import com.warfarellen.netops.arena.data.ai.PromptTemplate
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

private enum class PromptTab(val title: Int) {
    TEXT(R.string.ai_prompt_tab_text), PREVIEW(R.string.ai_prompt_tab_preview), STANDARD(R.string.ai_prompt_tab_standard)
}

/** One prompt: its text with values, what the model will really get, and the way back to the standard text. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiPromptEditor(prompt: AiPrompt, edits: AiPromptEdits, onSave: (String?) -> Unit, onBack: () -> Unit) {
    val saved = edits[prompt]?.text ?: prompt.defaultText
    var draft by rememberSaveable(prompt, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(saved)) }
    var tab by rememberSaveable { mutableStateOf(PromptTab.TEXT) }
    var askLeave by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    val problems = remember(prompt, draft.text) { prompt.problems(draft.text) }
    val canSave = problems.none { it.isFatal }
    val isChanged = draft.text.trim('\n') != saved
    val leave = { if (isChanged) askLeave = true else onBack() }
    BackHandler(onBack = leave)

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding().testTag("ai_prompt_editor"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Problems(prompt, problems)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (draft.text != prompt.defaultText || prompt in edits.changed) {
                        OutlinedButton(onClick = { askReset = true }, modifier = Modifier.weight(1f).testTag("ai_prompt_reset")) {
                            Text(stringResource(R.string.ai_prompt_reset_short))
                        }
                    }
                    Button(onClick = { onSave(draft.text); onBack() }, enabled = isChanged && canSave, modifier = Modifier.weight(1f).testTag("ai_prompt_save")) {
                        Text(stringResource(R.string.device_anatomy_sohranit))
                    }
                }
            }
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            ScreenTopBar(title = prompt.title, onBack = leave, backTag = "ai_prompt_back", applyStatusBarInsets = false)
            val tabs = PromptTab.entries.filter { it != PromptTab.STANDARD || draft.text != prompt.defaultText }
            val shown = tab.takeIf { it in tabs } ?: PromptTab.TEXT
            PrimaryTabRow(selectedTabIndex = tabs.indexOf(shown), containerColor = MaterialTheme.colorScheme.background) {
                tabs.forEach { t ->
                    Tab(selected = t == shown, onClick = { tab = t }, text = { Text(stringResource(t.title), maxLines = 1) }, modifier = Modifier.testTag("ai_prompt_tab_${t.name}"))
                }
            }
            if (shown == PromptTab.TEXT) InsertButtons(prompt, draft) { draft = it }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (shown) {
                    PromptTab.TEXT -> {
                        if (prompt.about.isNotBlank()) Note(prompt.about)
                        if (edits.isOutdated(prompt)) Note(stringResource(R.string.ai_prompt_outdated_text), MaterialTheme.colorScheme.tertiary)
                        val known = remember(prompt) { prompt.placeholders.map { it.name }.toSet() }
                        val colors = MaterialTheme.colorScheme
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            visualTransformation = remember(known, colors) { TagColors(known, colors.primary, colors.error) },
                            isError = !canSave,
                            modifier = Modifier.fillMaxWidth().testTag("ai_prompt_text")
                        )
                    }
                    PromptTab.PREVIEW -> {
                        Note(stringResource(if (prompt.hasBeenSent) R.string.ai_prompt_preview_sent else R.string.ai_prompt_preview_empty))
                        PlainPrompt(remember(prompt, draft.text) { prompt.preview(draft.text) }, "ai_prompt_preview")
                    }
                    PromptTab.STANDARD -> PlainPrompt(prompt.defaultText, "ai_prompt_standard")
                }
            }
        }
    }

    if (askReset) {
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text(stringResource(R.string.ai_prompt_reset_title)) },
            text = { Text(stringResource(R.string.ai_prompt_reset_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askReset = false
                        draft = TextFieldValue(prompt.defaultText)
                        onSave(null)
                    },
                    modifier = Modifier.testTag("ai_prompt_reset_confirm")
                ) { Text(stringResource(R.string.ai_prompt_reset)) }
            },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
        )
    }
    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text(stringResource(R.string.ai_prompt_leave_title)) },
            confirmButton = {
                // A text that cannot be used is not saved, so the only other way is to go on editing.
                if (canSave) TextButton(onClick = { askLeave = false; onSave(draft.text); onBack() }, modifier = Modifier.testTag("ai_prompt_leave_save")) {
                    Text(stringResource(R.string.device_anatomy_sohranit))
                } else TextButton(onClick = { askLeave = false }) { Text(stringResource(R.string.ai_prompt_leave_stay)) }
            },
            dismissButton = {
                TextButton(onClick = { askLeave = false; onBack() }, modifier = Modifier.testTag("ai_prompt_leave_discard")) {
                    Text(stringResource(R.string.ai_prompt_leave_discard))
                }
            }
        )
    }
}

@Composable
private fun PlainPrompt(text: String, tag: String) = SelectionContainer {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily), modifier = Modifier.fillMaxWidth().testTag(tag))
}

/** Puts a value or a condition at the cursor; a condition goes around the selected text. */
@Composable
private fun InsertButtons(prompt: AiPrompt, draft: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    fun insert(before: String, after: String, keepSelected: Boolean) {
        val from = draft.selection.min
        val to = draft.selection.max
        val inside = if (keepSelected) draft.text.substring(from, to) else ""
        onChange(TextFieldValue(draft.text.replaceRange(from, to, before + inside + after), TextRange(from + before.length + inside.length)))
    }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InsertMenu(prompt, R.string.ai_prompt_insert_value, "ai_prompt_value") { insert("{{$it}}", "", keepSelected = false) }
        InsertMenu(prompt, R.string.ai_prompt_insert_condition, "ai_prompt_condition") { insert("{{#if $it}}", "{{/if}}", keepSelected = true) }
    }
}

@Composable
private fun InsertMenu(prompt: AiPrompt, title: Int, tag: String, onPick: (String) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) { Text("+ " + stringResource(title)) }
    DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
        prompt.placeholders.forEach { value ->
            DropdownMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(value.name, style = MaterialTheme.typography.bodyMedium, fontFamily = JetBrainsMonoFontFamily)
                        Note(value.about)
                    }
                },
                onClick = { open = false; onPick(value.name) },
                modifier = Modifier.testTag("${tag}_${value.name}")
            )
        }
    }
}

@Composable
private fun Problems(prompt: AiPrompt, problems: List<PromptProblem>) {
    val error = MaterialTheme.colorScheme.error
    problems.filter { it.isFatal }.take(3).forEach {
        when (it) {
            PromptProblem.Empty -> Note(stringResource(R.string.ai_prompt_empty), error)
            is PromptProblem.UnknownPlaceholder -> Note(stringResource(R.string.ai_prompt_unknown, it.name), error)
            is PromptProblem.BrokenCondition -> Note(stringResource(R.string.ai_prompt_condition, it.tag), error)
            else -> Unit
        }
    }
    val missing = problems.filterIsInstance<PromptProblem.MissingPlaceholder>()
    if (missing.isNotEmpty()) {
        Note(stringResource(R.string.ai_prompt_missing, missing.joinToString("; ") { m -> prompt.placeholders.firstOrNull { it.name == m.name }?.about ?: m.name }))
    }
    val fields = problems.filterIsInstance<PromptProblem.MissingField>()
    if (fields.isNotEmpty()) Note(stringResource(R.string.ai_prompt_missing_fields, fields.joinToString { it.name }), MaterialTheme.colorScheme.tertiary)
}

/** Colours the tags of a template; names the app does not know get the error colour. */
private class TagColors(private val known: Set<String>, private val color: Color, private val unknown: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText = TransformedText(
        buildAnnotatedString {
            append(text)
            PromptTemplate.TAG.findAll(text.text).forEach { m ->
                val tag = m.groupValues[1].trim()
                val ok = tag == "else" || tag == "/if" || tag.removePrefix("#if").trim() in known
                addStyle(SpanStyle(color = if (ok) color else unknown, fontWeight = FontWeight.Bold), m.range.first, m.range.last + 1)
            }
        },
        OffsetMapping.Identity
    )
}

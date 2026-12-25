package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiPromptEdits
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.ui.AiSettingsPage
import com.warfarellen.netops.arena.ui.coach.ModelListUi
import com.warfarellen.netops.arena.ui.components.AiActivityControls
import com.warfarellen.netops.arena.ui.components.AiModeSettings
import com.warfarellen.netops.arena.ui.components.AiModelsCard
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.LoadingPage
import com.warfarellen.netops.arena.ui.components.LocalAiModeSettings
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.reasoningChoiceText
import com.warfarellen.netops.arena.ui.components.titleRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything about AI in one place: models with keys, the settings of every mode and all prompts. */
@Composable
fun AiSettingsScreen(
    pages: List<AiSettingsPage>,
    names: ModelListUi,
    onOpen: (AiSettingsPage) -> Unit,
    onBack: () -> Unit,
    /** Content of [AiSettingsPage.Usage], [AiSettingsPage.Speed], [AiSettingsPage.UsageRun], [AiSettingsPage.Voice] and [AiSettingsPage.Recordings], which have their own data. */
    usage: @Composable (AiSettingsPage) -> Unit = {},
    /** Who reads theory aloud now; null = the section is not available. */
    voice: String? = null
) {
    val settings = LocalAiModeSettings.current?.copy(
        onOpenAll = { onOpen(AiSettingsPage.Main) }
    ) ?: return
    val page = pages.lastOrNull() ?: return
    BackHandler(onBack = onBack)
    // Keeps the scroll and the search of a page while another one is open over it. A closed page must be forgotten:
    // its unsaved draft would come back otherwise.
    val states = rememberSaveableStateHolder()
    val keys = pages.mapIndexed { i, p -> "$i $p" }
    val kept = remember { mutableSetOf<String>() }
    LaunchedEffect(keys) {
        (kept - keys.toSet()).forEach(states::removeState)
        kept.clear()
        kept += keys
    }
    // SaveableStateProvider alone reuses the layout of the previous page for the next one. On a phone the reused
    // layout was never drawn again: the page opened and took taps while the screen showed the old one.
    key(keys.last()) {
        states.SaveableStateProvider(keys.last()) {
            if (page is AiSettingsPage.Prompt) {
                val prompt = page.prompt
                AiPromptEditor(prompt, settings.config.prompts, onSave = { settings.actions.setPrompt(prompt, it) }, onBack = onBack)
            } else {
                Scaffold(
                    modifier = Modifier.fillMaxSize().testTag("ai_connection_screen"),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { inner ->
                    Column(Modifier.fillMaxSize().padding(inner)) {
                        ScreenTopBar(title = pageTitle(page), onBack = onBack, backTag = "ai_connection_back", applyStatusBarInsets = false)
                        when (page) {
                            AiSettingsPage.Main -> MainPage(settings, names, voice, onOpen)
                            is AiSettingsPage.Mode -> ModePage(page.activity, settings, onOpen)
                            is AiSettingsPage.Prompts -> PromptsPage(page.activity, settings, onOpen)
                            AiSettingsPage.Usage, AiSettingsPage.Speed, is AiSettingsPage.UsageRun, AiSettingsPage.Voice, AiSettingsPage.Recordings -> usage(page)
                            is AiSettingsPage.Prompt -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun pageTitle(page: AiSettingsPage): String = when (page) {
    is AiSettingsPage.Mode -> stringResource(page.activity.titleRes())
    is AiSettingsPage.Prompts -> stringResource(R.string.ai_prompts_title)
    AiSettingsPage.Usage -> stringResource(R.string.ai_usage_title)
    AiSettingsPage.Speed -> stringResource(R.string.ai_speed_title)
    AiSettingsPage.Voice -> stringResource(R.string.voice_title)
    AiSettingsPage.Recordings -> stringResource(R.string.voice_recordings)
    is AiSettingsPage.UsageRun -> stringResource(R.string.ai_usage_run_title)
    else -> stringResource(R.string.ai_settings_title)
}

@Composable
private fun PageColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) { content() }
}

@Composable
private fun MainPage(settings: AiModeSettings, names: ModelListUi, voice: String?, onOpen: (AiSettingsPage) -> Unit) = PageColumn {
    val config = settings.config
    AiModelsCard(config.models, settings.actions, names, settings.isTesting, settings.testStatus)
    ListGroup {
        ListRow(
            stringResource(R.string.ai_usage_title),
            subtitle = stringResource(R.string.ai_usage_subtitle),
            icon = Icons.Rounded.Payments,
            tag = "ai_settings_usage",
            onClick = { onOpen(AiSettingsPage.Usage) }
        )
        if (voice != null) {
            ListDivider()
            ListRow(
                stringResource(R.string.voice_title),
                subtitle = voice,
                icon = Icons.Rounded.RecordVoiceOver,
                tag = "ai_settings_voice",
                onClick = { onOpen(AiSettingsPage.Voice) }
            )
        }
    }
    SectionTitle(stringResource(R.string.ai_settings_modes), caption = stringResource(R.string.ai_settings_modes_caption))
    ListGroup {
        AiActivity.modes.forEachIndexed { i, activity ->
            if (i > 0) ListDivider(inset = 14.dp)
            ListRow(
                stringResource(activity.titleRes()),
                subtitle = modeSummary(activity, config),
                tag = "ai_settings_${activity.name}",
                onClick = { onOpen(AiSettingsPage.Mode(activity)) }
            )
        }
    }
    SectionTitle(stringResource(R.string.ai_prompts_title))
    ListGroup {
        ListRow(
            stringResource(R.string.ai_prompts_all),
            subtitle = promptCount(AiPrompt.entries, config.prompts),
            icon = Icons.Rounded.EditNote,
            tag = "ai_settings_prompts",
            onClick = { onOpen(AiSettingsPage.Prompts(null)) }
        )
    }
}

/** "gemini-3.5-flash-lite · размышления: низкий · Стандарт" */
@Composable
private fun modeSummary(activity: AiActivity, config: AiConfig): String {
    val model = config.models.forActivity(activity)?.takeIf { it.isConfigured } ?: return stringResource(R.string.ai_settings_mode_no_model)
    val support = ReasoningSupport.of(model.modelName)
    val depth = config.depthFor(activity)
    val thinking = if (support.thinks) reasoningChoiceText(support.fit(config.effortFor(activity).at(depth)), support) else null
    return listOfNotNull(
        model.modelName,
        thinking?.let { stringResource(R.string.ai_models_thinking, it) },
        stringResource(depth.titleRes()).lowercase()
    ).joinToString(" · ")
}

@Composable
private fun promptCount(prompts: List<AiPrompt>, edits: AiPromptEdits): String {
    val changed = prompts.count { it in edits.changed }
    return if (changed == 0) stringResource(R.string.ai_prompts_count, prompts.size)
    else stringResource(R.string.ai_prompts_count_changed, prompts.size, changed)
}

@Composable
private fun ModePage(activity: AiActivity, settings: AiModeSettings, onOpen: (AiSettingsPage) -> Unit) = PageColumn {
    AiActivityControls(activity, settings)
    val prompts = AiPrompt.entries.filter { it.activity == activity }
    if (prompts.isNotEmpty()) {
        ListGroup {
            ListRow(
                stringResource(R.string.ai_prompts_title),
                subtitle = promptCount(prompts, settings.config.prompts),
                icon = Icons.Rounded.EditNote,
                tag = "ai_settings_mode_prompts",
                onClick = { onOpen(AiSettingsPage.Prompts(activity)) }
            )
        }
    }
}

/** The prompts of a page by mode; the shared rules also work in every mode, so they are listed with its prompts. */
private fun findPrompts(activity: AiActivity?, search: String, edits: AiPromptEdits): List<Pair<AiActivity?, List<AiPrompt>>> =
    AiPrompt.entries.filter { p ->
        (activity == null || p.activity == activity || p.activity == null) && (search.isBlank() ||
            listOf(p.title, p.about, edits[p]?.text ?: p.defaultText).any { it.contains(search.trim(), ignoreCase = true) })
    }.groupBy { it.activity }.toList()

@Composable
private fun PromptsPage(activity: AiActivity?, settings: AiModeSettings, onOpen: (AiSettingsPage) -> Unit) {
    val edits = settings.config.prompts
    var search by rememberSaveable { mutableStateOf("") }
    var askReset by remember { mutableStateOf(false) }
    val groups by produceState(
        // A page the player comes back to is there at once, so that it keeps its scroll.
        initialValue = remember { if (AiPrompt.isLoaded) findPrompts(activity, search, edits) else null }, activity, search, edits
    ) {
        value = withContext(Dispatchers.Default) {
            AiPrompt.loadAll()
            findPrompts(activity, search, edits)
        }
    }
    val shown = groups ?: return LoadingPage()
    LazyColumn(
        Modifier.fillMaxSize().imePadding().testTag("ai_prompts_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(stringResource(R.string.ai_prompts_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ai_prompts_search")
            )
        }
        if (shown.isEmpty()) item(key = "nothing") { Text(stringResource(R.string.ai_prompts_nothing), style = MaterialTheme.typography.bodyMedium) }
        items(shown, key = { (group, _) -> group?.name ?: "shared" }) { (group, prompts) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(group?.titleRes() ?: R.string.ai_prompts_shared))
                ListGroup {
                    prompts.forEachIndexed { i, p ->
                        if (i > 0) ListDivider(inset = 14.dp)
                        ListRow(
                            p.title,
                            subtitle = p.about.ifBlank { null },
                            tag = "ai_prompt_${p.name}",
                            trailing = { PromptState(p, edits) },
                            onClick = { onOpen(AiSettingsPage.Prompt(p)) }
                        )
                    }
                }
            }
        }
        if (edits.changed.isNotEmpty()) item(key = "reset") {
            TextButton(onClick = { askReset = true }, modifier = Modifier.testTag("ai_prompts_reset_all")) {
                Text(stringResource(R.string.ai_prompts_reset_all), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (askReset) {
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text(stringResource(R.string.ai_prompts_reset_all_title)) },
            text = { Text(stringResource(R.string.ai_prompts_reset_all_text, edits.changed.size)) },
            confirmButton = {
                TextButton(onClick = { askReset = false; settings.actions.resetPrompts() }, modifier = Modifier.testTag("ai_prompts_reset_all_confirm")) {
                    Text(stringResource(R.string.ai_prompt_reset))
                }
            },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
        )
    }
}

@Composable
private fun PromptState(prompt: AiPrompt, edits: AiPromptEdits) {
    val edit = edits[prompt] ?: return
    when {
        !prompt.isUsable(edit.text) -> Note(stringResource(R.string.ai_prompts_broken), MaterialTheme.colorScheme.error)
        edits.isOutdated(prompt) -> Note(stringResource(R.string.ai_prompts_outdated), MaterialTheme.colorScheme.tertiary)
        else -> Note(stringResource(R.string.ai_prompts_changed), MaterialTheme.colorScheme.primary)
    }
}

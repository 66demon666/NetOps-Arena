package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.ui.AiModelActions
import com.warfarellen.netops.arena.ui.coach.ModelListUi

/** Where the model lives and how it thinks: "api.openai.com · размышления: высокий". */
@Composable
private fun aiModelDetails(model: AiModel): String {
    val place = if (model.baseUrl.trimEnd('/') == AiProvider.GEMINI.defaultBaseUrl) AiProvider.GEMINI.titleRu
    else model.baseUrl.substringAfter("://").substringBefore('/')
    val support = ReasoningSupport.of(model.modelName)
    val choice = support.fit(model.reasoning)
    val thinking = if (support.thinks && model.reasoning.byDepth) {
        stringResource(R.string.ai_models_thinking, stringResource(R.string.ai_models_thinking_by_depth))
    } else when (choice) {
        ReasoningChoice.ModelDefault -> null
        ReasoningChoice.Off -> stringResource(R.string.ai_models_thinking_off)
        is ReasoningChoice.Level ->
            stringResource(R.string.ai_models_thinking, stringResource(reasoningTitleRes(choice.effort)).lowercase())
    }
    return listOfNotNull(place, thinking).joinToString(" · ")
}

/** Short names by id; the same model saved twice also shows what is different about each copy. */
@Composable
internal fun aiModelLabels(models: List<AiModel>): Map<String, String> = models.associate { m ->
    m.id to if (models.count { it.modelName == m.modelName } > 1) "${m.modelName}, ${aiModelDetails(m)}" else m.modelName
}

/** The list of saved models. While it is empty the form is right here, so the first setup is one step. */
@Composable
fun AiModelsCard(
    models: AiModels,
    actions: AiModelActions,
    names: ModelListUi,
    isTesting: Boolean,
    testStatus: String?,
    modifier: Modifier = Modifier
) {
    var editing by remember { mutableStateOf<AiModel?>(null) }
    var firstModel by remember { mutableStateOf(AiModel()) }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("ai_models_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ai_models_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Note(stringResource(if (models.list.isEmpty()) R.string.ai_models_empty else R.string.ai_models_subtitle))
            if (models.list.isEmpty()) {
                AiModelForm(firstModel, models, actions, names, isTesting, testStatus, onDone = { firstModel = AiModel() })
                return@Column
            }
            models.list.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().clickable { editing = m }.testTag("ai_model_${m.id}").padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.modelName, style = MaterialTheme.typography.bodyLarge)
                        if (m.isConfigured) Note(aiModelDetails(m))
                        else Note(stringResource(R.string.ai_models_no_key), MaterialTheme.colorScheme.error)
                    }
                    if (m.id == models.default?.id) {
                        Text(
                            stringResource(R.string.ai_models_default),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(
                // Most often a second model comes from the same provider, so its address and key are filled in.
                onClick = {
                    val base = models.default
                    editing = if (base == null) AiModel()
                    else AiModel(provider = base.provider, apiKey = base.apiKey, modelName = "", baseUrl = base.baseUrl)
                },
                modifier = Modifier.testTag("ai_model_add")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.ai_models_add), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    editing?.let { model ->
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    stringResource(if (models.find(model.id) == null) R.string.ai_models_new else R.string.ai_models_edit),
                    style = MaterialTheme.typography.titleLarge
                )
                AiModelForm(model, models, actions, names, isTesting, testStatus, onDone = { editing = null })
            }
        }
    }
}

@Composable
private fun AiModelForm(
    initial: AiModel,
    models: AiModels,
    actions: AiModelActions,
    names: ModelListUi,
    isTesting: Boolean,
    testStatus: String?,
    onDone: () -> Unit
) {
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var keyTyped by remember(initial.id) { mutableStateOf(false) }
    var tested by remember(initial.id) { mutableStateOf<AiModel?>(null) }
    var showKey by remember(initial.id) { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    val saved = models.find(initial.id) != null

    /** A key filled in from another model must not follow the player to a different address. */
    fun moveTo(next: AiModel) {
        draft = when {
            keyTyped -> next
            // Correcting the address of a saved model keeps its key.
            saved && next.provider == initial.provider -> next.copy(apiKey = initial.apiKey)
            else -> next.copy(apiKey = models.list.firstOrNull { it.isConfigured && it.endpoint == next.endpoint }?.apiKey.orEmpty())
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FilterDropdown(
            label = stringResource(R.string.ai_models_provider),
            options = AiProvider.entries.map { it.titleRu },
            selectedIndex = draft.provider.ordinal,
            onSelect = { i ->
                val p = AiProvider.entries[i]
                if (p != draft.provider) {
                    val isDefaultName = draft.modelName.isBlank() || AiProvider.entries.any { it.defaultModel == draft.modelName }
                    moveTo(draft.copy(provider = p, baseUrl = p.defaultBaseUrl, modelName = if (isDefaultName) p.defaultModel else draft.modelName))
                }
            },
            tags = AiProvider.entries.map { "ai_provider_${it.name}" },
            tag = "ai_provider"
        )
        OutlinedTextField(
            value = draft.baseUrl,
            onValueChange = { moveTo(draft.copy(baseUrl = it)) },
            label = { Text("Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai_base_url_input")
        )
        OutlinedTextField(
            value = draft.apiKey,
            onValueChange = { keyTyped = true; draft = draft.copy(apiKey = it) },
            label = { Text(stringResource(R.string.live_sim_api_klyuch)) },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(R.string.live_sim_pokazat_klyuch)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("ai_api_key_input")
        )
        ModelNameField(draft, names, actions.loadNames) { draft = draft.copy(modelName = it) }
        if (draft.modelName.isNotBlank()) {
            AiReasoningSettingsCard(
                modelName = draft.modelName,
                support = ReasoningSupport.of(draft.modelName),
                reasoning = draft.reasoning,
                onChange = { draft = draft.copy(reasoning = it) }
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { tested = draft; actions.test(draft) },
                enabled = !isTesting && draft.isConfigured,
                modifier = Modifier.weight(1f).testTag("test_ai_connection_button")
            ) {
                if (isTesting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.device_anatomy_proverit))
            }
            Button(
                onClick = { actions.save(draft); onDone() },
                enabled = draft.isConfigured,
                modifier = Modifier.weight(1f).testTag("save_ai_config_button")
            ) { Text(stringResource(R.string.device_anatomy_sohranit)) }
        }
        // The status belongs to the last check, which may have been about another model or older values.
        if (tested == draft && testStatus != null) {
            Text(
                testStatus,
                style = MaterialTheme.typography.bodySmall,
                color = if (testStatus.startsWith("OK:")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
            )
        }
        if (saved) {
            if (initial.id == models.default?.id) Note(stringResource(R.string.ai_models_is_default))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { askDelete = true }, modifier = Modifier.testTag("ai_model_delete")) {
                    Text(stringResource(R.string.ai_models_delete), color = MaterialTheme.colorScheme.error)
                }
                if (initial.id != models.default?.id) {
                    TextButton(
                        onClick = { actions.save(draft); actions.makeDefault(initial.id); onDone() },
                        enabled = draft.isConfigured,
                        modifier = Modifier.testTag("ai_model_make_default")
                    ) { Text(stringResource(R.string.ai_models_make_default)) }
                }
            }
        }
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(stringResource(R.string.ai_models_delete_title)) },
            text = { Text(stringResource(R.string.ai_models_delete_text, initial.modelName)) },
            confirmButton = {
                Button(
                    onClick = { askDelete = false; actions.delete(initial.id); onDone() },
                    modifier = Modifier.testTag("ai_model_delete_confirm")
                ) { Text(stringResource(R.string.ai_models_delete)) }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) } }
        )
    }
}

/** Free text plus a menu with the names the provider offers for this key. */
@Composable
private fun ModelNameField(draft: AiModel, names: ModelListUi, onLoad: (AiModel) -> Unit, onChange: (String) -> Unit) {
    // The list may still hold the answer for another key.
    val list = if (names.forKey == draft.apiKey.trim()) names else ModelListUi()
    var menu by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(false) }
    LaunchedEffect(list.models) {
        if (requested && list.models.isNotEmpty()) menu = true
    }
    Box {
        OutlinedTextField(
            value = draft.modelName,
            onValueChange = { onChange(it); if (list.models.isNotEmpty()) menu = true },
            label = { Text(stringResource(R.string.live_sim_model)) },
            singleLine = true,
            trailingIcon = {
                if (list.isLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else IconButton(
                    onClick = {
                        requested = true
                        if (list.models.isNotEmpty()) menu = true else onLoad(draft)
                    },
                    enabled = draft.apiKey.isNotBlank(),
                    modifier = Modifier.testTag("ai_load_models")
                ) {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.live_sim_zagruzit_spisok_modeley))
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("ai_model_input")
        )
        DropdownMenu(menu && list.models.isNotEmpty(), onDismissRequest = { menu = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            val typed = draft.modelName.trim()
            list.models.filter { typed.isEmpty() || typed in list.models || it.contains(typed, ignoreCase = true) }.forEach { name ->
                DropdownMenuItem(text = { Text(name, maxLines = 1) }, onClick = { onChange(name); menu = false })
            }
        }
    }
    when {
        list.error != null -> Note(list.error, MaterialTheme.colorScheme.error)
        list.models.isNotEmpty() -> Note(stringResource(R.string.live_sim_dostupno_modeley_nazhmite_chtoby, list.models.size))
        else -> Note(stringResource(R.string.live_sim_vvedite_klyuch_i_nazhmite))
    }
}

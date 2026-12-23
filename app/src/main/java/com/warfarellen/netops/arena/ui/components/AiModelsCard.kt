package com.warfarellen.netops.arena.ui.components

import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModelTier
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.AiService
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.data.ai.at
import com.warfarellen.netops.arena.data.ai.manual
import com.warfarellen.netops.arena.data.ai.service
import com.warfarellen.netops.arena.ui.AiModelActions
import com.warfarellen.netops.arena.ui.coach.ModelListUi

/** The formats a server set up by hand may speak, in the order of the menu. */
private val MANUAL_FORMATS = listOf(AiProvider.OPENAI_COMPATIBLE, AiProvider.GEMINI)

@StringRes
private fun tierRes(tier: AiModelTier): Int = when (tier) {
    AiModelTier.FAST -> R.string.ai_models_tier_fast
    AiModelTier.BALANCED -> R.string.ai_models_tier_balanced
    AiModelTier.STRONG -> R.string.ai_models_tier_strong
    AiModelTier.TURBO -> R.string.ai_models_tier_turbo
}

/** Where the model lives and how it thinks: "DeepSeek · размышления: высокий". */
@Composable
private fun aiModelDetails(model: AiModel): String {
    val place = model.service?.titleRu ?: model.baseUrl.substringAfter("://").substringBefore('/')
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
    // An empty address would be saved as the one of OpenAI or Google, which the player did not choose.
    val isReady = draft.isConfigured && draft.baseUrl.isNotBlank()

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
        val service = draft.service
        val services = AiService.entries
        FilterDropdown(
            label = stringResource(R.string.ai_models_service),
            options = services.map { it.titleRu } + stringResource(R.string.ai_models_manual_openai) + stringResource(R.string.ai_models_manual_gemini),
            selectedIndex = service?.ordinal ?: (services.size + MANUAL_FORMATS.indexOf(draft.provider)),
            onSelect = { i ->
                val picked = services.getOrNull(i)
                val format = MANUAL_FORMATS.getOrNull(i - services.size)
                when {
                    picked != null -> if (picked != service) moveTo(draft.at(picked))
                    format != null -> if (service != null || format != draft.provider) moveTo(draft.manual(format))
                }
            },
            tags = services.map { "ai_service_${it.name}" } + MANUAL_FORMATS.map { "ai_service_manual_${it.name}" },
            tag = "ai_service"
        )
        if (service == null) Note(stringResource(R.string.ai_models_manual_hint))
        else service.keyHintRu?.let { Note(it) }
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
        if (service != null && draft.apiKey.isBlank()) {
            val uriHandler = LocalUriHandler.current
            // A device without a browser has nothing to open the page with.
            TextButton(onClick = { runCatching { uriHandler.openUri(service.keyUrl) } }, modifier = Modifier.testTag("ai_get_key")) {
                Text(stringResource(R.string.ai_models_get_key))
            }
        }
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
                enabled = !isTesting && isReady,
                modifier = Modifier.weight(1f).testTag("test_ai_connection_button")
            ) {
                if (isTesting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.device_anatomy_proverit))
            }
            Button(
                onClick = { actions.save(draft); onDone() },
                enabled = isReady,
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
                        enabled = isReady,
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

/** Free text plus a menu: the suggested models of the service first, then every name it offers for this key. */
@Composable
private fun ModelNameField(draft: AiModel, names: ModelListUi, onLoad: (AiModel) -> Unit, onChange: (String) -> Unit) {
    val suggested = draft.service?.models.orEmpty()
    // The list may still hold the answer for another key.
    val list = if (names.forKey == draft.apiKey.trim()) names else ModelListUi()
    var menu by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(false) }
    LaunchedEffect(list.models) {
        if (requested && list.models.isNotEmpty()) menu = true
    }
    fun load() {
        requested = true
        onLoad(draft)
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
                    onClick = { if (suggested.isNotEmpty() || list.models.isNotEmpty()) menu = true else load() },
                    enabled = suggested.isNotEmpty() || draft.apiKey.isNotBlank(),
                    modifier = Modifier.testTag("ai_load_models")
                ) {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.ai_models_choose))
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("ai_model_input")
        )
        DropdownMenu(
            menu && (suggested.isNotEmpty() || list.models.isNotEmpty()),
            onDismissRequest = { menu = false },
            modifier = Modifier.heightIn(max = 360.dp)
        ) {
            suggested.forEach { model ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(model.name, maxLines = 1)
                            val notes = listOfNotNull(model.tier?.let(::tierRes), R.string.ai_models_paid_only.takeIf { model.paidOnly })
                            if (notes.isNotEmpty()) Note(notes.map { stringResource(it) }.joinToString(", "))
                        }
                    },
                    onClick = { onChange(model.name); menu = false },
                    modifier = Modifier.testTag("ai_preset_${model.name}")
                )
            }
            val typed = draft.modelName.trim()
            val isChosen = typed in list.models || suggested.any { it.name == typed }
            val others = list.models.filter { name ->
                suggested.none { it.name == name } && (typed.isEmpty() || isChosen || name.contains(typed, ignoreCase = true))
            }
            if (suggested.isNotEmpty() && others.isNotEmpty()) HorizontalDivider()
            others.forEach { name ->
                DropdownMenuItem(text = { Text(name, maxLines = 1) }, onClick = { onChange(name); menu = false })
            }
            if (list.models.isEmpty() && draft.apiKey.isNotBlank()) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ai_models_all)) },
                    onClick = { menu = false; load() },
                    modifier = Modifier.testTag("ai_all_models")
                )
            }
        }
    }
    when {
        list.error != null -> Note(list.error, MaterialTheme.colorScheme.error)
        list.models.isNotEmpty() -> Note(stringResource(R.string.live_sim_dostupno_modeley_nazhmite_chtoby, list.models.size))
        suggested.isNotEmpty() -> Note(stringResource(R.string.ai_models_name_hint))
        else -> Note(stringResource(R.string.live_sim_vvedite_klyuch_i_nazhmite))
    }
}

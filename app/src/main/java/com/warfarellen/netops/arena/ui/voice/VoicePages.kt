package com.warfarellen.netops.arena.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiPrices
import com.warfarellen.netops.arena.data.ai.voice.DriveClient
import com.warfarellen.netops.arena.data.ai.voice.DriveErrorKind
import com.warfarellen.netops.arena.data.ai.voice.StatedLimit
import com.warfarellen.netops.arena.data.ai.voice.VoiceApi
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceService
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import com.warfarellen.netops.arena.podcast.CacheHealth
import com.warfarellen.netops.arena.podcast.DriveState
import com.warfarellen.netops.arena.podcast.LimitNotice
import com.warfarellen.netops.arena.podcast.PodcastController
import com.warfarellen.netops.arena.podcast.Recording
import com.warfarellen.netops.arena.podcast.VoiceLibrary
import com.warfarellen.netops.arena.podcast.VoiceWork
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.LoadingPage
import com.warfarellen.netops.arena.ui.components.MetricCell
import com.warfarellen.netops.arena.ui.components.Note
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.usage.AiUsageTotals
import com.warfarellen.netops.arena.ui.usage.Balances
import com.warfarellen.netops.arena.ui.usage.KeyBalance
import com.warfarellen.netops.arena.ui.usage.count
import com.warfarellen.netops.arena.ui.usage.moment
import com.warfarellen.netops.arena.ui.usage.money
import kotlin.math.ceil

/** What the pages of the section can do. */
class VoiceActions(
    val save: (VoiceModel) -> Unit = {},
    val remove: (String) -> Unit = {},
    /** null: the phone's voice. */
    val choose: (String?) -> Unit = {},
    val usePhoneOnFailure: (Boolean) -> Unit = {},
    val loadCatalog: (VoiceModel) -> Unit = {},
    val listen: (VoiceModel) -> Unit = {},
    val stopPreview: () -> Unit = {},
    val refreshBalances: () -> Unit = {},
    val setLimit: (Int) -> Unit = {},
    val setStorage: (VoiceStorage) -> Unit = {},
    val delete: (Set<String>) -> Unit = {},
    val signIn: (id: String, secret: String) -> Unit = { _, _ -> },
    val cancelSignIn: () -> Unit = {},
    val signOut: () -> Unit = {},
    val sync: () -> Unit = {}
)

private fun VoiceController.actions() = VoiceActions(
    save = ::save, remove = ::remove, choose = ::choose, usePhoneOnFailure = ::usePhoneOnFailure, loadCatalog = ::loadCatalog, listen = ::listen,
    stopPreview = ::stopPreview, refreshBalances = { refreshBalances(settings.value?.voices.orEmpty()) }, setLimit = ::setLimit, setStorage = ::setStorage,
    delete = ::delete, signIn = ::signIn, cancelSignIn = ::cancelSignIn, signOut = ::signOut, sync = ::refreshDrive
)

@Composable
fun VoiceRoute(controller: VoiceController, models: List<AiModel>, onOpenRecordings: () -> Unit, onOpenUsage: () -> Unit) {
    val settings = controller.settings.collectAsStateWithLifecycle().value ?: return LoadingPage()
    val counters by controller.counters.collectAsStateWithLifecycle(null)
    val recordings by controller.library.recordings.collectAsStateWithLifecycle()
    val keys = settings.voices.map { it.endpoint to it.apiKey }
    LaunchedEffect(keys) { controller.refreshBalances(settings.voices) }
    LaunchedEffect(Unit) { controller.library.load() }
    DisposableEffect(Unit) { onDispose { controller.stopPreview() } }
    VoicePage(
        settings, models, controller.catalog.collectAsStateWithLifecycle().value, controller.preview.collectAsStateWithLifecycle().value, counters,
        controller.balances.collectAsStateWithLifecycle().value, controller.library.limits.collectAsStateWithLifecycle().value, recordings,
        remember(controller) { controller.actions() }, onOpenRecordings, onOpenUsage
    )
}

@Composable
fun RecordingsRoute(controller: VoiceController) {
    val settings = controller.settings.collectAsStateWithLifecycle().value ?: return LoadingPage()
    LaunchedEffect(Unit) { controller.openRecordings(settings) }
    RecordingsPage(
        settings, controller.library.recordings.collectAsStateWithLifecycle().value, controller.library.driveState.collectAsStateWithLifecycle().value,
        controller.signIn.collectAsStateWithLifecycle().value, remember(controller) { controller.actions() },
        controller.library.work.collectAsStateWithLifecycle().value, controller.library.quotaWait.collectAsStateWithLifecycle().value,
        controller.library.health.collectAsStateWithLifecycle().value
    )
}

@Composable
private fun size(bytes: Long): String {
    val mb = bytes / 1024.0 / 1024.0
    fun text(value: Double) = (if (value >= 10) "%.0f" else "%.1f").format(AppLanguage.current.locale, value)
    return if (mb >= 1024) stringResource(R.string.voice_size_gb, text(mb / 1024)) else stringResource(R.string.voice_size_mb, text(mb))
}

@Composable
private fun minutes(millis: Long): String = stringResource(R.string.voice_minutes, ceil(millis / 60_000.0).toInt())

/** "нейросеть · голос" or the phone, for the row that opens the section. */
@Composable
fun voiceSummary(settings: VoiceSettings?): String = settings?.active?.title ?: stringResource(R.string.voice_phone)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoicePage(
    settings: VoiceSettings,
    /** Text models whose keys may fit a voice of the same service. */
    models: List<AiModel>,
    catalog: CatalogUi,
    preview: PreviewUi,
    counters: VoiceCounters?,
    balances: List<KeyBalance>,
    limits: Map<String, LimitNotice>,
    recordings: List<Recording>,
    actions: VoiceActions,
    onOpenRecordings: () -> Unit = {},
    onOpenUsage: () -> Unit = {}
) {
    var editing by remember { mutableStateOf<VoiceModel?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp).testTag("voice_page"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle(stringResource(R.string.voice_who))
        ListGroup {
            PhoneRow(isChosen = settings.active == null) { actions.choose(null) }
            settings.voices.forEach { voice ->
                ListDivider(inset = 0.dp)
                VoiceRow(voice, isChosen = settings.active?.id == voice.id, onChoose = { if (voice.isConfigured) actions.choose(voice.id) else editing = voice }) { editing = voice }
            }
            ListDivider(inset = 0.dp)
            TextButton(onClick = { editing = newVoice(settings, models) }, modifier = Modifier.padding(horizontal = 4.dp).testTag("voice_add")) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.voice_add), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (settings.voices.isNotEmpty()) FailureSwitch(settings.usePhoneOnFailure, actions.usePhoneOnFailure)
        ListGroup {
            ListRow(
                stringResource(R.string.voice_recordings),
                subtitle = if (recordings.isEmpty()) stringResource(R.string.voice_recordings_none) else stringResource(
                    R.string.voice_recordings_summary, size(recordings.filter { it.file != null }.sumOf { it.bytes }), minutes(recordings.sumOf { it.durationMs })
                ),
                icon = Icons.Rounded.LibraryMusic, tag = "voice_recordings", onClick = onOpenRecordings
            )
            ListDivider()
            ListRow(stringResource(R.string.voice_usage_all), icon = Icons.Rounded.Payments, tag = "voice_usage", onClick = onOpenUsage)
        }
        if (counters != null && counters.month.requests > 0) Spending(counters)
        if (balances.isNotEmpty()) {
            Balances(balances, actions.refreshBalances)
            Limits(settings.voices.filter { it.isConfigured }, limits, counters)
        }
    }
    editing?.let { voice ->
        ModalBottomSheet(
            onDismissRequest = { editing = null; actions.stopPreview() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isSaved = settings.voices.any { it.id == voice.id }
                Text(stringResource(if (isSaved) R.string.voice_edit else R.string.voice_new), style = MaterialTheme.typography.titleLarge)
                VoiceForm(voice, isSaved, settings, models, catalog, preview, actions, onDone = { editing = null; actions.stopPreview() })
            }
        }
    }
}

/** Starts with a service the player already has a key for. */
private fun newVoice(settings: VoiceSettings, models: List<AiModel>): VoiceModel {
    val last = settings.voices.lastOrNull()?.takeIf { it.service != null }
    if (last != null) return last.copy(id = AiModel.newId())
    val service = VoiceService.entries.firstOrNull { keyFor(VoiceModel().at(it), settings, models).isNotEmpty() } ?: VoiceService.GEMINI
    return VoiceModel().at(service).let { it.copy(apiKey = keyFor(it, settings, models)) }
}

/** A key is offered only to the very host it was entered for. */
private fun keyFor(voice: VoiceModel, settings: VoiceSettings, models: List<AiModel>): String {
    if (voice.host.isEmpty()) return ""
    return settings.voices.firstOrNull { it.endpoint == voice.endpoint && it.apiKey.isNotBlank() }?.apiKey
        ?: models.firstOrNull { it.apiKey.isNotBlank() && it.baseUrl.trim().trimEnd('/') == voice.baseUrl.trim().trimEnd('/') }?.apiKey.orEmpty()
}

@Composable
private fun PhoneRow(isChosen: Boolean, onChoose: () -> Unit) {
    val context = LocalContext.current
    ChoiceRow(isChosen, stringResource(R.string.voice_phone), "voice_phone", onChoose, about = { Note(stringResource(R.string.voice_phone_about)) }) {
        IconButton(
            onClick = { PodcastController.ttsSettingsIntents().firstOrNull { runCatching { context.startActivity(it) }.isSuccess } },
            modifier = Modifier.testTag("voice_phone_settings")
        ) { Icon(Icons.Rounded.Tune, stringResource(R.string.podcast_open_tts_settings)) }
    }
}

@Composable
private fun VoiceRow(voice: VoiceModel, isChosen: Boolean, onChoose: () -> Unit, onEdit: () -> Unit) =
    ChoiceRow(isChosen, voice.voiceTitle.ifBlank { voice.voice }, "voice_${voice.id}", onChoose, about = {
        Note((voice.service?.titleRu ?: voice.host) + " · " + voice.modelName)
        if (!voice.isConfigured) Note(stringResource(R.string.voice_no_key), MaterialTheme.colorScheme.error)
    }) {
        IconButton(onClick = onEdit, modifier = Modifier.testTag("voice_edit_${voice.id}")) { Icon(Icons.Rounded.Tune, stringResource(R.string.voice_edit)) }
    }

@Composable
private fun ChoiceRow(isChosen: Boolean, title: String, tag: String, onChoose: () -> Unit, about: @Composable () -> Unit, trailing: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(isChosen, role = Role.RadioButton, onClick = onChoose).testTag(tag).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    RadioButton(selected = isChosen, onClick = null)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        about()
    }
    trailing()
}

@Composable
private fun FailureSwitch(isOn: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange).testTag("voice_on_failure"),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.voice_on_failure), style = MaterialTheme.typography.bodyLarge)
        Note(stringResource(R.string.voice_on_failure_about))
    }
    Switch(checked = isOn, onCheckedChange = null)
}

@Composable
private fun Spending(counters: VoiceCounters) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(stringResource(R.string.voice_spent))
    PlainCard(Modifier.testTag("voice_spending")) {
        Period(stringResource(R.string.voice_today), counters.today)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Period(stringResource(R.string.voice_month), counters.month)
        if (counters.month.unpriced > 0) Note(stringResource(R.string.voice_unpriced, counters.month.unpriced), MaterialTheme.colorScheme.tertiary)
        Note(stringResource(R.string.ai_usage_estimate))
    }
}

@Composable
private fun Period(title: String, totals: AiUsageTotals) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCell(totals.costUsd?.let { money(it) } ?: "—", stringResource(R.string.ai_usage_cost), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        val tokens = totals.input + totals.output
        // Most services count characters, and Gemini counts tokens.
        if (tokens > 0) MetricCell(count(tokens), stringResource(R.string.ai_usage_tokens), Modifier.weight(1.2f))
        else MetricCell(count(totals.characters), stringResource(R.string.ai_usage_characters), Modifier.weight(1.2f))
        MetricCell(count(totals.requests.toLong()), stringResource(R.string.ai_usage_requests), Modifier.weight(0.9f))
    }
}

@Composable
private fun Limits(voices: List<VoiceModel>, limits: Map<String, LimitNotice>, counters: VoiceCounters?) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionTitle(stringResource(R.string.voice_limits))
    val known = voices.distinctBy(VoiceLibrary::limitKey).mapNotNull { v -> limits[VoiceLibrary.limitKey(v)]?.let { v to it } }
    if (known.isEmpty()) Note(stringResource(R.string.voice_limits_none))
    known.forEach { (voice, notice) ->
        PlainCard(Modifier.testTag("voice_limit_${voice.modelName}")) {
            Text(voice.modelName, style = MaterialTheme.typography.titleSmall)
            notice.limits.forEach { Text(limitText(it), style = MaterialTheme.typography.bodyMedium) }
            Note(stringResource(R.string.voice_limit_stated, moment(notice.atMillis), counters?.requestsToday?.get(VoiceLibrary.limitKey(voice)) ?: 0))
        }
    }
}

@Composable
private fun limitText(limit: StatedLimit): String = stringResource(
    when {
        limit.isTokens -> if (limit.isPerDay) R.string.voice_limit_tokens_day else R.string.voice_limit_tokens_minute
        else -> if (limit.isPerDay) R.string.voice_limit_requests_day else R.string.voice_limit_requests_minute
    },
    count(limit.value)
)

private val MANUAL_APIS = listOf(VoiceApi.OPENAI, VoiceApi.GEMINI)

/** Apart from its sheet, because screen tests hang on text fields inside dialogs. */
@Composable
internal fun VoiceForm(
    initial: VoiceModel, isSaved: Boolean, settings: VoiceSettings, models: List<AiModel>, catalog: CatalogUi, preview: PreviewUi, actions: VoiceActions, onDone: () -> Unit
) {
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var keyTyped by remember(initial.id) { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    /** A key filled in from elsewhere must not follow the player to a different address. */
    fun moveTo(next: VoiceModel) {
        draft = when {
            next.endpoint == draft.endpoint -> next
            // Correcting a typed address keeps a typed key.
            keyTyped && next.service == null && draft.service == null -> next
            next.endpoint == initial.endpoint && initial.apiKey.isNotEmpty() -> next.copy(apiKey = initial.apiKey)
            else -> next.copy(apiKey = keyFor(next, settings, models))
        }
    }

    val service = draft.service
    val services = VoiceService.entries
    FilterDropdown(
        label = stringResource(R.string.ai_models_service),
        options = services.map { it.titleRu } + stringResource(R.string.voice_service_manual_openai) + stringResource(R.string.voice_service_manual_gemini),
        selectedIndex = service?.ordinal ?: (services.size + MANUAL_APIS.indexOf(draft.api)),
        onSelect = { i ->
            val picked = services.getOrNull(i)
            if (picked != null) { if (picked != service) { keyTyped = false; moveTo(draft.at(picked)) } }
            else MANUAL_APIS.getOrNull(i - services.size)?.let { api -> if (service != null || api != draft.api) { keyTyped = false; moveTo(draft.manual(api)) } }
        },
        tags = services.map { "voice_service_${it.name}" } + MANUAL_APIS.map { "voice_service_manual_${it.name}" },
        tag = "voice_service"
    )
    if (service == null) {
        Note(stringResource(R.string.voice_manual_hint))
        OutlinedTextField(
            draft.baseUrl, { moveTo(draft.copy(baseUrl = it)) }, label = { Text("Base URL") }, placeholder = { Text("https://example.com/v1") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("voice_url")
        )
    } else service.keyHintRu?.let { Note(it) }
    OutlinedTextField(
        draft.apiKey, { keyTyped = true; draft = draft.copy(apiKey = it) },
        label = { Text(stringResource(R.string.live_sim_api_klyuch)) },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { showKey = !showKey }) {
                Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(R.string.live_sim_pokazat_klyuch))
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("voice_key")
    )
    if (service != null && draft.apiKey.isBlank()) {
        val uriHandler = LocalUriHandler.current
        TextButton(onClick = { runCatching { uriHandler.openUri(service.keyUrl) } }) { Text(stringResource(R.string.ai_models_get_key)) }
    }

    val offered = catalog.takeIf { it.fits(draft) } ?: CatalogUi()
    val canLoad = draft.host.isNotEmpty() && (draft.apiKey.isNotBlank() || service == null || service == VoiceService.OPENROUTER) &&
        service != VoiceService.YANDEX && service != VoiceService.MINIMAX
    val load = if (canLoad) ({ actions.loadCatalog(draft) }) else null
    if (service == null || service.hasModels) {
        val suggested = service?.models.orEmpty().map { it.name }
        NameField(
            draft.modelName, stringResource(R.string.live_sim_model), "voice_model", (suggested + offered.catalog.models).distinct().map { it to it }, offered.isLoading, load,
            onType = { draft = draft.copy(modelName = it) }
        ) { name, _ -> draft = withModel(draft, name) }
    }
    // The list of a service belongs to its first model when every model has voices of its own.
    val preset = service?.voices.orEmpty().takeIf { service != VoiceService.OPENROUTER || "gemini" in draft.modelName }.orEmpty()
    val voices = (preset + offered.catalog.voices).distinctBy { it.id }
    NameField(
        voices.firstOrNull { it.id == draft.voice }?.title ?: draft.voiceTitle.ifBlank { draft.voice }, stringResource(R.string.voice_voice), "voice_name",
        voices.map { it.id to it.title }, offered.isLoading, load, onType = { draft = draft.copy(voice = it, voiceTitle = it) }
    ) { id, title -> draft = draft.copy(voice = id, voiceTitle = title) }
    when {
        offered.error != null -> Note(offered.error, MaterialTheme.colorScheme.error)
        offered.catalog.models.isNotEmpty() -> Note(stringResource(R.string.voice_loaded, offered.catalog.models.size, offered.catalog.voices.size))
    }
    if (draft.hasStyle) {
        OutlinedTextField(
            draft.style, { draft = draft.copy(style = it) }, label = { Text(stringResource(R.string.voice_style)) },
            supportingText = { Text(stringResource(R.string.voice_style_about)) }, modifier = Modifier.fillMaxWidth().testTag("voice_style")
        )
    }
    Note(priceText(draft))

    val state = preview.takeIf { it.voice == draft } ?: PreviewUi()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { actions.listen(draft) }, enabled = draft.isConfigured, modifier = Modifier.weight(1f).testTag("voice_listen")) {
            BusyButtonIcon(state.isLoading, if (state.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow)
            Text(stringResource(if (state.isPlaying) R.string.voice_stop else R.string.voice_listen), maxLines = 1)
        }
        Button(onClick = { actions.save(draft); onDone() }, enabled = draft.isConfigured, modifier = Modifier.weight(1f).testTag("voice_save")) {
            Text(stringResource(R.string.device_anatomy_sohranit))
        }
    }
    if (state.error != null) Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("voice_error"))
    else Note(stringResource(R.string.voice_listen_about))
    if (isSaved) {
        TextButton(onClick = { askDelete = true }, modifier = Modifier.testTag("voice_delete")) {
            Text(stringResource(R.string.voice_delete), color = MaterialTheme.colorScheme.error)
        }
    }
    if (askDelete) Confirm(
        stringResource(R.string.voice_delete), stringResource(R.string.voice_delete_text, initial.title), "voice_delete_confirm", onDismiss = { askDelete = false }
    ) { askDelete = false; actions.remove(initial.id); onDone() }
}

/** On OpenRouter a voice belongs to its model, so another model starts without one. */
private fun withModel(draft: VoiceModel, name: String): VoiceModel {
    if (draft.service != VoiceService.OPENROUTER || ("gemini" in name && "gemini" in draft.modelName) || name == draft.modelName) return draft.copy(modelName = name)
    val first = VoiceService.OPENROUTER.voices.first().takeIf { "gemini" in name }
    return draft.copy(modelName = name, voice = first?.id.orEmpty(), voiceTitle = first?.title.orEmpty())
}

/** 25 tokens of sound a second, as Google counts them. */
private const val TOKENS_PER_HOUR = 25 * 3600

@Composable
private fun priceText(voice: VoiceModel): String {
    val price = AiPrices.standard(voice.host, voice.modelName) ?: return stringResource(R.string.voice_price_unknown)
    if (price.characters == 0.0 && price.output == 0.0) return stringResource(R.string.voice_price_free)
    if (voice.service == VoiceService.FISH) return stringResource(R.string.voice_price_bytes, money(price.characters))
    return if (price.characters > 0) stringResource(R.string.voice_price_characters, money(price.characters))
    else stringResource(R.string.voice_price_hour, money(price.output * TOKENS_PER_HOUR / 1_000_000))
}

/** Free text with a menu of [options] (id and title) and, at its end, a request for the whole list. */
@Composable
private fun NameField(
    value: String, label: String, tag: String, options: List<Pair<String, String>>, isLoading: Boolean, onLoad: (() -> Unit)?, onType: (String) -> Unit, onPick: (String, String) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value, onType, label = { Text(label) }, singleLine = true,
            trailingIcon = {
                if (isLoading) BusySpinner(size = 20.dp)
                else IconButton(onClick = { menu = true }, enabled = options.isNotEmpty() || onLoad != null, modifier = Modifier.testTag("${tag}_menu")) {
                    Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.ai_models_choose))
                }
            },
            modifier = Modifier.fillMaxWidth().testTag(tag)
        )
        DropdownMenu(menu, onDismissRequest = { menu = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            if (onLoad != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.voice_load)) }, onClick = { menu = false; onLoad() }, modifier = Modifier.testTag("${tag}_load"))
                if (options.isNotEmpty()) HorizontalDivider()
            }
            options.forEach { (id, title) ->
                DropdownMenuItem(text = { Text(title, maxLines = 1) }, onClick = { onPick(id, title); menu = false }, modifier = Modifier.testTag("${tag}_$id"))
            }
        }
    }
}

@Composable
private fun Confirm(title: String, text: String, tag: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = {
        TextButton(onClick = onConfirm, modifier = Modifier.testTag(tag)) { Text(stringResource(R.string.voice_delete_confirm), color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.drive_cancel)) } }
)

private val LIMITS_MB = listOf(100, 250, 500, 1000, 2000, 0)

@Composable
internal fun RecordingsPage(
    settings: VoiceSettings, recordings: List<Recording>, drive: DriveState, signIn: DriveSignInUi, actions: VoiceActions,
    work: List<VoiceWork> = emptyList(), quotaWait: Int = 0, health: CacheHealth = CacheHealth()
) {
    var askAll by remember { mutableStateOf(false) }
    var showDrive by rememberSaveable { mutableStateOf(false) }
    val isSignedIn = settings.drive?.isSignedIn == true
    val lessons = remember(recordings) { recordings.groupBy { it.episode to it.voice }.values.sortedByDescending { l -> l.maxOf { it.usedAtMillis } } }
    LazyColumn(
        Modifier.fillMaxSize().imePadding().testTag("recordings_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (work.isNotEmpty()) item(key = "work") { WorkCard(work, quotaWait) }
        if (health != CacheHealth()) item(key = "health") { HealthCard(health) }
        item(key = "storage") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterDropdown(
                    label = stringResource(R.string.voice_storage),
                    options = listOf(stringResource(R.string.voice_storage_phone), stringResource(R.string.voice_storage_drive)),
                    selectedIndex = if (settings.storage == VoiceStorage.DRIVE || showDrive) 1 else 0,
                    onSelect = {
                        showDrive = it == 1
                        // Without a sign-in there is nowhere to send yet: the card below asks for it.
                        if (it == 0) actions.setStorage(VoiceStorage.PHONE) else if (isSignedIn) actions.setStorage(VoiceStorage.DRIVE)
                    },
                    tags = listOf("voice_storage_phone", "voice_storage_drive"),
                    tag = "voice_storage"
                )
                if (settings.storage == VoiceStorage.DRIVE && isSignedIn) Note(stringResource(R.string.voice_storage_drive_about, DriveClient.FOLDER))
            }
        }
        if (isSignedIn || showDrive || settings.storage == VoiceStorage.DRIVE) item(key = "drive") { DriveCard(settings, drive, signIn, actions) }
        item(key = "limit") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val options = if (settings.limitMb in LIMITS_MB) LIMITS_MB else LIMITS_MB + settings.limitMb
                FilterDropdown(
                    label = stringResource(R.string.voice_limit),
                    options = options.map { if (it == 0) stringResource(R.string.voice_limit_any) else stringResource(R.string.voice_size_mb, count(it.toLong())) },
                    selectedIndex = options.indexOf(settings.limitMb),
                    onSelect = { actions.setLimit(options[it]) },
                    tags = options.map { "voice_limit_mb_$it" },
                    tag = "voice_limit_mb"
                )
                Note(stringResource(R.string.voice_limit_about))
            }
        }
        if (recordings.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.voice_recordings_empty), style = MaterialTheme.typography.bodyMedium) }
            return@LazyColumn
        }
        item(key = "total") {
            SectionTitle(
                stringResource(R.string.voice_recordings),
                caption = stringResource(
                    R.string.voice_recordings_summary, size(recordings.filter { it.file != null }.sumOf { it.bytes }), minutes(recordings.sumOf { it.durationMs })
                )
            )
        }
        items(lessons, key = { l -> l.first().let { "${it.episode} ${it.voice}" } }) { lesson -> LessonRow(lesson) { actions.delete(lesson.map { it.key }.toSet()) } }
        item(key = "delete_all") {
            TextButton(onClick = { askAll = true }, modifier = Modifier.testTag("recordings_delete_all")) {
                Text(stringResource(R.string.voice_delete_all), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (askAll) Confirm(
        stringResource(R.string.voice_delete_all), stringResource(R.string.voice_delete_all_text), "recordings_delete_confirm", onDismiss = { askAll = false }
    ) { askAll = false; actions.delete(recordings.map { it.key }.toSet()) }
}

@Composable
private fun LessonRow(lesson: List<Recording>, onDelete: () -> Unit) {
    val first = lesson.first()
    Row(Modifier.fillMaxWidth().testTag("recording_${first.episode}"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(first.title.ifBlank { stringResource(R.string.voice_recording_unnamed) }, style = MaterialTheme.typography.bodyLarge)
            if (first.topicTitle != first.title) Note(first.topicTitle)
            Note(
                listOfNotNull(
                    minutes(lesson.sumOf { it.durationMs }), size(lesson.sumOf { it.bytes }), stringResource(R.string.voice_on_phone).takeIf { lesson.any { it.file != null } },
                    stringResource(R.string.voice_on_drive).takeIf { lesson.any { it.driveId != null } }
                ).joinToString(" · ")
            )
            if (first.voice.isNotBlank()) Note(first.voice)
        }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("recording_delete_${first.episode}")) {
            Icon(Icons.Rounded.Delete, stringResource(R.string.voice_delete_recording))
        }
    }
}

@Composable
internal fun driveErrorText(kind: DriveErrorKind): String = stringResource(
    when (kind) {
        DriveErrorKind.SIGNED_OUT -> R.string.drive_error_signed_out
        DriveErrorKind.BAD_CLIENT -> R.string.drive_error_bad_client
        DriveErrorKind.DENIED -> R.string.drive_error_denied
        DriveErrorKind.EXPIRED -> R.string.drive_error_expired
        DriveErrorKind.API_OFF -> R.string.drive_error_api_off
        DriveErrorKind.FULL -> R.string.drive_error_full
        DriveErrorKind.NO_NETWORK -> R.string.drive_error_no_network
        DriveErrorKind.OTHER -> R.string.drive_error_other
    }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriveCard(settings: VoiceSettings, drive: DriveState, signIn: DriveSignInUi, actions: VoiceActions) = PlainCard(Modifier.testTag("drive_card")) {
    val uriHandler = LocalUriHandler.current
    Text(stringResource(R.string.drive_title), style = MaterialTheme.typography.titleSmall)
    val code = signIn.code
    val access = settings.drive
    // A sign-in Google has withdrawn needs the form again.
    val isConnected = access?.isSignedIn == true && drive.error != DriveErrorKind.SIGNED_OUT
    when {
        code != null -> {
            @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
            Text(stringResource(R.string.drive_code), style = MaterialTheme.typography.bodyMedium)
            Text(code.code, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("drive_code"))
            Note(code.url)
            Button(onClick = { clipboard.setText(AnnotatedString(code.code)); runCatching { uriHandler.openUri(code.url) } }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.drive_open_page))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BusySpinner(size = 16.dp)
                Note(stringResource(R.string.drive_waiting))
                TextButton(onClick = actions.cancelSignIn) { Text(stringResource(R.string.drive_cancel)) }
            }
        }
        isConnected -> {
            val space = signIn.space
            val limit = space?.limit
            Text(stringResource(R.string.drive_connected), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            if (space != null) Note(if (limit != null) stringResource(R.string.drive_space, size(space.used), size(limit)) else stringResource(R.string.drive_space_used, size(space.used)))
            when {
                drive.error != null -> Note(driveErrorText(drive.error), MaterialTheme.colorScheme.error)
                drive.isBusy && drive.waiting > 0 -> {
                    val all = drive.sent + drive.waiting
                    WorkBar(drive.sent.toFloat() / all, Modifier.testTag("drive_progress"))
                    Note(stringResource(R.string.drive_sending, drive.sent, all))
                }
                drive.isBusy -> Note(stringResource(R.string.drive_syncing))
                settings.storage == VoiceStorage.DRIVE -> Note(if (drive.waiting > 0) stringResource(R.string.drive_waiting_files, drive.waiting) else stringResource(R.string.drive_all_sent))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = actions.sync, enabled = !drive.isBusy, modifier = Modifier.testTag("drive_sync")) { Text(stringResource(R.string.drive_sync)) }
                TextButton(onClick = actions.signOut, modifier = Modifier.testTag("drive_sign_out")) { Text(stringResource(R.string.drive_sign_out)) }
            }
        }
        else -> {
            var id by rememberSaveable { mutableStateOf(access?.clientId.orEmpty()) }
            var secret by remember { mutableStateOf(access?.clientSecret.orEmpty()) }
            Note(stringResource(R.string.drive_about))
            TextButton(onClick = { runCatching { uriHandler.openUri(CONSOLE) } }) { Text(stringResource(R.string.drive_console)) }
            OutlinedTextField(id, { id = it }, label = { Text(stringResource(R.string.drive_client_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("drive_client_id"))
            OutlinedTextField(
                secret, { secret = it }, label = { Text(stringResource(R.string.drive_client_secret)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().testTag("drive_client_secret")
            )
            (signIn.error ?: drive.error)?.let { Note(driveErrorText(it), MaterialTheme.colorScheme.error) }
            Button(
                onClick = { actions.signIn(id, secret) }, enabled = id.isNotBlank() && secret.isNotBlank() && !signIn.isBusy,
                modifier = Modifier.fillMaxWidth().testTag("drive_sign_in")
            ) {
                BusyButtonIcon(signIn.isBusy)
                Text(stringResource(R.string.drive_sign_in))
            }
        }
    }
}

private const val CONSOLE = "https://console.cloud.google.com/auth/clients"

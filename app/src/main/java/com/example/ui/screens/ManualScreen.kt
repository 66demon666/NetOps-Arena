package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.content.ChallengeBank
import com.example.data.local.EngineerNoteEntity
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
import com.example.ui.NetOpsUiState
import com.example.ui.components.BlueprintCollapsibleCard
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.CliTerminalBox
import com.example.ui.components.ManualAnatomyEmbedSection
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ManualScreen(
    uiState: NetOpsUiState,
    onIpChange: (String) -> Unit,
    onPrefixChange: (Int) -> Unit,
    onAddNote: (String, String, NetworkDomain) -> Unit,
    onUpdateNote: (Long, String, String, NetworkDomain) -> Unit = { _, _, _, _ -> },
    onDeleteNote: (Long) -> Unit,
    onOpenPacketLab: (String) -> Unit = {},
    onOpenDeviceAnatomy: (DeviceArchitectureType) -> Unit = {},
    onGenerateArticleAnatomy: (ManualArticle, DeviceArchitectureType, String) -> Unit = { _, _, _ -> },
    onClearArticleAnatomy: (ManualArticle) -> Unit = {},
    onClearArticleAnatomyError: () -> Unit = {},
    onSaveArticle: (ManualArticle) -> Unit = {},
    onDeleteOrHideArticle: (String) -> Unit = {},
    onRestoreBuiltInArticle: (String) -> Unit = {},
    onRestoreAllArticles: () -> Unit = {},
    onGenerateOrEditArticleWithAi: (
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onClearArticleEditorAiDraft: () -> Unit = {},
    onClearArticleEditorAiError: () -> Unit = {},
    onConsumeFocusedTopic: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Tabs: 0 = Теория, 1 = Гайды, 2 = CIDR, 3 = Заметки
    var selectedTab by remember { mutableIntStateOf(0) }
    var theorySubFilter by remember { mutableStateOf<ManualSection?>(null) }
    var highlightedArticleId by remember { mutableStateOf<String?>(null) }

    var showArticleEditor by remember { mutableStateOf(false) }
    var editingArticle by remember { mutableStateOf<ManualArticle?>(null) }

    var showNoteDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<EngineerNoteEntity?>(null) }

    LaunchedEffect(uiState.focusedManualTopicId, uiState.focusedManualSection, uiState.manualArticles) {
        val targetTopicId = uiState.focusedManualTopicId
        val targetSection = uiState.focusedManualSection
        if (targetTopicId != null) {
            val match = uiState.manualArticles.firstOrNull { it.topicId == targetTopicId }
            selectedTab = if (match != null && match.section != ManualSection.GUIDE) 0 else 1
            if (match != null && match.section != ManualSection.GUIDE) {
                theorySubFilter = null
            }
            highlightedArticleId = match?.id
            onConsumeFocusedTopic()
        } else if (targetSection != null) {
            selectedTab = if (targetSection == ManualSection.GUIDE) 1 else 0
            if (targetSection != ManualSection.GUIDE) {
                theorySubFilter = targetSection
            }
            onConsumeFocusedTopic()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        floatingActionButton = {
            when (selectedTab) {
                0, 1 -> {
                    FloatingActionButton(
                        onClick = {
                            editingArticle = null
                            showArticleEditor = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_manual_article_fab")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Добавить тему или гайд")
                    }
                }
                3 -> {
                    FloatingActionButton(
                        onClick = {
                            editingNote = null
                            showNoteDialog = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_note_fab")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Добавить заметку")
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            BlueprintScreenHeader(
                eyebrow = "THEORY • RFC REFERENCE • CIDR • NOTES",
                title = "Справочник NOC",
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                trailingActions = {
                    FilterChip(
                        selected = false,
                        onClick = { onOpenDeviceAnatomy(DeviceArchitectureType.SWITCH_L2) },
                        label = { Text("ASIC/CPU") },
                        modifier = Modifier.testTag("manual_open_anatomy")
                    )
                    FilterChip(
                        selected = false,
                        onClick = { onOpenPacketLab("proto_ipv4") },
                        label = { Text("Wire Lab") }
                    )
                }
            )

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 4),
                    label = { Text("Теория", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("manual_tab_theory")
                )
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 4),
                    label = { Text("Гайды", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("manual_tab_guides")
                )
                SegmentedButton(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 4),
                    label = { Text("CIDR", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("manual_tab_cidr")
                )
                SegmentedButton(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    shape = SegmentedButtonDefaults.itemShape(3, 4),
                    label = { Text("Заметки", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("manual_tab_notes")
                )
            }

            when (selectedTab) {
                0 -> ArticlesBrowserTab(
                    uiState = uiState,
                    isTheoryMode = true,
                    theorySubFilter = theorySubFilter,
                    onTheorySubFilterChange = { theorySubFilter = it },
                    highlightedArticleId = highlightedArticleId,
                    onOpenDeviceAnatomy = onOpenDeviceAnatomy,
                    onGenerateArticleAnatomy = onGenerateArticleAnatomy,
                    onClearArticleAnatomy = onClearArticleAnatomy,
                    onClearArticleAnatomyError = onClearArticleAnatomyError,
                    onEditArticle = { article ->
                        editingArticle = article
                        showArticleEditor = true
                    },
                    onDeleteOrHideArticle = onDeleteOrHideArticle,
                    onRestoreAllArticles = onRestoreAllArticles
                )
                1 -> ArticlesBrowserTab(
                    uiState = uiState,
                    isTheoryMode = false,
                    theorySubFilter = null,
                    onTheorySubFilterChange = {},
                    highlightedArticleId = highlightedArticleId,
                    onOpenDeviceAnatomy = onOpenDeviceAnatomy,
                    onGenerateArticleAnatomy = onGenerateArticleAnatomy,
                    onClearArticleAnatomy = onClearArticleAnatomy,
                    onClearArticleAnatomyError = onClearArticleAnatomyError,
                    onEditArticle = { article ->
                        editingArticle = article
                        showArticleEditor = true
                    },
                    onDeleteOrHideArticle = onDeleteOrHideArticle,
                    onRestoreAllArticles = onRestoreAllArticles
                )
                2 -> CidrCalculatorTab(
                    uiState = uiState,
                    onIpChange = onIpChange,
                    onPrefixChange = onPrefixChange
                )
                else -> EngineerNotesTab(
                    notes = uiState.notes,
                    onEditNote = { note ->
                        editingNote = note
                        showNoteDialog = true
                    },
                    onDeleteNote = onDeleteNote
                )
            }
        }
    }

    if (showArticleEditor) {
        val defaultSec = if (selectedTab == 0) {
            theorySubFilter ?: ManualSection.THEORY_NETWORK
        } else {
            ManualSection.GUIDE
        }
        ManualArticleEditorSheet(
            uiState = uiState,
            editingArticle = editingArticle,
            defaultSection = defaultSec,
            onSaveArticle = onSaveArticle,
            onDeleteOrHideArticle = onDeleteOrHideArticle,
            onRestoreBuiltInArticle = onRestoreBuiltInArticle,
            onGenerateOrEditWithAi = onGenerateOrEditArticleWithAi,
            onClearAiDraft = onClearArticleEditorAiDraft,
            onClearAiError = onClearArticleEditorAiError,
            onDismiss = { showArticleEditor = false }
        )
    }

    if (showNoteDialog) {
        NoteEditorDialog(
            editingNote = editingNote,
            onDismiss = { showNoteDialog = false },
            onSave = { title, cmd, domain ->
                val current = editingNote
                if (current == null) {
                    onAddNote(title, cmd, domain)
                } else {
                    onUpdateNote(current.id, title, cmd, domain)
                }
                showNoteDialog = false
            }
        )
    }
}

@Composable
private fun CidrCalculatorTab(
    uiState: NetOpsUiState,
    onIpChange: (String) -> Unit,
    onPrefixChange: (Int) -> Unit
) {
    val calc = uiState.calcResult

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "cidr_input_card", contentType = "card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = uiState.calcIpInput,
                        onValueChange = onIpChange,
                        label = { Text("IPv4 адрес") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cidr_ip_input")
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Префикс маски",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "/${uiState.calcPrefixInput}",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Slider(
                        value = uiState.calcPrefixInput.toFloat(),
                        onValueChange = { onPrefixChange(it.toInt()) },
                        valueRange = 8f..32f,
                        steps = 23,
                        modifier = Modifier.testTag("cidr_prefix_slider")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(16, 22, 24, 26, 28, 30, 31).forEach { preset ->
                            FilterChip(
                                selected = uiState.calcPrefixInput == preset,
                                onClick = { onPrefixChange(preset) },
                                label = { Text("/$preset", fontFamily = JetBrainsMonoFontFamily) }
                            )
                        }
                    }
                }
            }
        }

        if (!calc.isValid) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = "Введите корректный IPv4-адрес, например 10.24.18.67",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            item(key = "cidr_output_card", contentType = "card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = calc.ipClassNote,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        CalcRow("Network ID", "${calc.networkAddress}/${calc.prefix}")
                        CalcRow("Subnet Mask", calc.subnetMask)
                        CalcRow("Wildcard Mask", calc.wildcardMask)
                        CalcRow("Broadcast", calc.broadcastAddress)
                        CalcRow("Первый хост", calc.firstHost)
                        CalcRow("Последний хост", calc.lastHost)
                        CalcRow("Доступно хостов", calc.usableHosts.toString())
                    }
                }
            }

            item(key = "cidr_binary_card", contentType = "terminal") {
                BlueprintCollapsibleCard(
                    title = "Бинарное представление IP",
                    badgeText = "32-BIT",
                    initiallyExpanded = false,
                    testTag = "cidr_binary_collapsible"
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF070B12),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "БИНАРНОЕ ПРЕДСТАВЛЕНИЕ IP",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPrimary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = calc.binaryOctets.joinToString(" . "),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFBAE6FD)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ArticlesBrowserTab(
    uiState: NetOpsUiState,
    isTheoryMode: Boolean,
    theorySubFilter: ManualSection?,
    onTheorySubFilterChange: (ManualSection?) -> Unit,
    highlightedArticleId: String? = null,
    onOpenDeviceAnatomy: (DeviceArchitectureType) -> Unit,
    onGenerateArticleAnatomy: (ManualArticle, DeviceArchitectureType, String) -> Unit,
    onClearArticleAnatomy: (ManualArticle) -> Unit,
    onClearArticleAnatomyError: () -> Unit,
    onEditArticle: (ManualArticle) -> Unit,
    onDeleteOrHideArticle: (String) -> Unit,
    onRestoreAllArticles: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val baseSectionArticles = remember(uiState.manualArticles, isTheoryMode, theorySubFilter) {
        uiState.manualArticles.filter { article ->
            if (isTheoryMode) {
                when (theorySubFilter) {
                    ManualSection.THEORY_NETWORK -> article.section == ManualSection.THEORY_NETWORK
                    ManualSection.THEORY_DEVICE -> article.section == ManualSection.THEORY_DEVICE
                    else -> article.section == ManualSection.THEORY_NETWORK || article.section == ManualSection.THEORY_DEVICE
                }
            } else {
                article.section == ManualSection.GUIDE
            }
        }
    }

    val filteredArticles by remember(baseSectionArticles, query, selectedCategoryId) {
        derivedStateOf {
            val q = query.trim().lowercase()
            baseSectionArticles.filter { article ->
                val matchesCat = selectedCategoryId == null ||
                    article.categoryId == selectedCategoryId ||
                    article.domain.name == selectedCategoryId
                val matchesQuery = q.isEmpty() ||
                    article.title.lowercase().contains(q) ||
                    article.summary.lowercase().contains(q) ||
                    article.cliSnippet.lowercase().contains(q) ||
                    article.sources.any { it.lowercase().contains(q) } ||
                    article.keyPoints.any { it.lowercase().contains(q) }
                matchesCat && matchesQuery
            }
        }
    }

    val bookmarkedQuestions = remember(uiState.bookmarkedQuestionIds, uiState.allEditableQuestions) {
        val pool = uiState.allEditableQuestions.ifEmpty { ChallengeBank.allQuestions }
        pool.filter { it.id in uiState.bookmarkedQuestionIds }
    }

    LaunchedEffect(highlightedArticleId, filteredArticles) {
        val targetId = highlightedArticleId ?: return@LaunchedEffect
        val idxInArticles = filteredArticles.indexOfFirst { it.id == targetId }
        if (idxInArticles >= 0) {
            listState.animateScrollToItem(idxInArticles + 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "search_header", contentType = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = {
                    Text(
                        if (isTheoryMode) "Поиск по теории L1–L7, ASIC, FIB, BGP..."
                        else "Поиск по гайдам, CLI и RFC (напр. BGP, 4271, VXLAN)..."
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_search_input")
            )

            if (isTheoryMode) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = theorySubFilter == null,
                        onClick = { onTheorySubFilterChange(null) },
                        label = { Text("Все (${uiState.manualArticles.count { it.section != ManualSection.GUIDE }})") },
                        modifier = Modifier.testTag("theory_filter_all")
                    )
                    FilterChip(
                        selected = theorySubFilter == ManualSection.THEORY_NETWORK,
                        onClick = { onTheorySubFilterChange(ManualSection.THEORY_NETWORK) },
                        label = { Text("Сети L1–L7") },
                        modifier = Modifier.testTag("theory_filter_network")
                    )
                    FilterChip(
                        selected = theorySubFilter == ManualSection.THEORY_DEVICE,
                        onClick = { onTheorySubFilterChange(ManualSection.THEORY_DEVICE) },
                        label = { Text("Устройства и ASIC") },
                        modifier = Modifier.testTag("theory_filter_device")
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategoryId == null,
                    onClick = { selectedCategoryId = null },
                    label = { Text("Домены: Все (${baseSectionArticles.size})") }
                )
                uiState.categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategoryId == cat.id,
                        onClick = {
                            selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id
                        },
                        label = { Text(cat.shortCode) }
                    )
                }
            }
        }

        if (uiState.hiddenBuiltInArticleIds.isNotEmpty()) {
            item(key = "restore_articles_banner", contentType = "banner") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Скрыто стандартных статей: ${uiState.hiddenBuiltInArticleIds.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRestoreAllArticles,
                            modifier = Modifier.testTag("restore_hidden_articles_button")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Вернуть все")
                        }
                    }
                }
            }
        }

        if (!isTheoryMode && bookmarkedQuestions.isNotEmpty() && query.isBlank() && selectedCategoryId == null) {
            item(key = "bookmarked_collapsible", contentType = "bookmark") {
                BlueprintCollapsibleCard(
                    title = "Сохранённые разборы задач",
                    badgeText = "${bookmarkedQuestions.size}",
                    icon = Icons.Rounded.Bookmark,
                    accent = MaterialTheme.colorScheme.tertiary,
                    initiallyExpanded = false
                ) {
                    bookmarkedQuestions.forEach { q ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = q.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = q.postMortem,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        items(filteredArticles, key = { it.id }, contentType = { "article" }) { article ->
            ManualArticleCard(
                article = article,
                categoryShortCode = uiState.categories.firstOrNull { it.id == article.categoryId }?.shortCode
                    ?: article.domain.shortCode,
                initiallyExpanded = article.id == highlightedArticleId,
                isAiConfigured = uiState.aiConfig.isConfigured,
                isGeneratingAnatomy = uiState.isGeneratingArticleAnatomyId == article.id,
                anatomyError = if (uiState.isGeneratingArticleAnatomyId == null) uiState.articleAnatomyError else null,
                onGenerateAnatomy = { archType, instruction ->
                    onGenerateArticleAnatomy(article, archType, instruction)
                },
                onClearCustomAnatomy = { onClearArticleAnatomy(article) },
                onOpenFullAnatomyLab = onOpenDeviceAnatomy,
                onClearAnatomyError = onClearArticleAnatomyError,
                onEditArticle = { onEditArticle(article) },
                onDeleteOrHideArticle = { onDeleteOrHideArticle(article.id) }
            )
        }

        item(key = "manual_articles_bottom_spacer", contentType = "spacer") {
            Spacer(Modifier.height(72.dp))
        }
    }
}

@Composable
private fun ManualArticleCard(
    article: ManualArticle,
    categoryShortCode: String,
    initiallyExpanded: Boolean = false,
    isAiConfigured: Boolean,
    isGeneratingAnatomy: Boolean,
    anatomyError: String?,
    onGenerateAnatomy: (DeviceArchitectureType, String) -> Unit,
    onClearCustomAnatomy: () -> Unit,
    onOpenFullAnatomyLab: (DeviceArchitectureType) -> Unit,
    onClearAnatomyError: () -> Unit,
    onEditArticle: () -> Unit,
    onDeleteOrHideArticle: () -> Unit
) {
    var expanded by remember(article.id, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val hasInlineAnatomy = !article.anatomyScenarioId.isNullOrBlank() || article.anatomyEmbedJson.isNotBlank()

    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_article_${article.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (initiallyExpanded) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = categoryShortCode,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = article.section.shortBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (article.isCustom || article.isOverridden) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = if (article.isOverridden) "Изм." else article.sourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (hasInlineAnatomy) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "ASIC схема",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (article.sources.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${article.sources.size} источн.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = article.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Свернуть" else "Развернуть"
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    CliTerminalBox(code = article.cliSnippet, headerLabel = "reference-sheet")
                    Spacer(Modifier.height(12.dp))
                    article.keyPoints.forEach { point ->
                        Text(
                            text = "• $point",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    ManualAnatomyEmbedSection(
                        article = article,
                        isAiConfigured = isAiConfigured,
                        isGeneratingThisArticle = isGeneratingAnatomy,
                        anatomyError = anatomyError,
                        onGenerateWithAi = onGenerateAnatomy,
                        onClearCustomAnatomy = onClearCustomAnatomy,
                        onOpenFullAnatomyLab = onOpenFullAnatomyLab,
                        onClearError = onClearAnatomyError
                    )

                    if (article.sources.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Первоисточники и стандарты",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                article.sources.forEachIndexed { idx, source ->
                                    Text(
                                        text = "${idx + 1}. $source",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEditArticle,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("edit_article_${article.id}")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Редактировать")
                        }
                        OutlinedButton(
                            onClick = onDeleteOrHideArticle,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("delete_article_${article.id}")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = if (article.isCustom) "Удалить" else "Скрыть",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (article.isCustom) "Удалить" else "Скрыть",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineerNotesTab(
    notes: List<EngineerNoteEntity>,
    onEditNote: (EngineerNoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit
) {
    if (notes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.NoteAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Личных заметок пока нет",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Нажмите +, чтобы сохранить полезную CLI-команду, BGP-шаблон или заметку после инцидента.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(notes, key = { it.id }, contentType = { "note" }) { note ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = note.domainName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = note.title,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { onEditNote(note) },
                                modifier = Modifier.testTag("edit_note_${note.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Редактировать заметку"
                                )
                            }
                            IconButton(
                                onClick = { onDeleteNote(note.id) },
                                modifier = Modifier.testTag("delete_note_${note.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Удалить заметку",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    CliTerminalBox(code = note.commandOrSnippet, headerLabel = "saved-snippet")
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun NoteEditorDialog(
    editingNote: EngineerNoteEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, NetworkDomain) -> Unit
) {
    var title by remember(editingNote?.id) { mutableStateOf(editingNote?.title.orEmpty()) }
    var command by remember(editingNote?.id) { mutableStateOf(editingNote?.commandOrSnippet.orEmpty()) }
    var domain by remember(editingNote?.id) {
        mutableStateOf(
            NetworkDomain.entries.firstOrNull { it.name == editingNote?.domainName }
                ?: NetworkDomain.ROUTING_L3
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingNote == null) "Новая заметка инженера" else "Редактирование заметки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название (напр. Проверка BGP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Команда или заметка") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NetworkDomain.entries.forEach { d ->
                        FilterChip(
                            selected = domain == d,
                            onClick = { domain = d },
                            label = { Text(d.shortCode) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, command, domain) },
                enabled = title.isNotBlank() && command.isNotBlank()
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

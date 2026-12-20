package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.NetOpsUiState
import com.example.ui.coach.RevisionUi
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.gutter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Лаборатория": every interactive instrument in one place, plus AI settings and the content bank. */
@Composable
fun LabScreen(
    uiState: NetOpsUiState,
    onOpenLive: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenWireLab: () -> Unit,
    onOpenAnatomy: () -> Unit,
    onOpenCidr: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenQuestionBank: () -> Unit,
    onOpenAiCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("lab_screen"),
        contentPadding = PaddingValues(bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            TabRootHeader(
                eyebrow = "Стенды • визуализации • ИИ",
                title = "Лаборатория",
                subtitle = "Интерактивные инструменты. Всё содержимое можно править вручную или с ИИ."
            )
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Живая сеть и топологии")
                ListGroup {
                    ListRow(
                        "Живая сеть", subtitle = if (uiState.aiConfig.isConfigured) "Инцидент в реальном времени • ${uiState.aiConfig.displayModelLabel}" else "Нужен API-ключ — настройка внутри",
                        icon = Icons.Rounded.AutoAwesome, accent = tertiary, tag = "lab_live", onClick = onOpenLive
                    )
                    ListDivider()
                    ListRow(
                        "Студия топологий", subtitle = "Редактор схем, генерация по ТЗ и ИИ-ревью архитектуры",
                        icon = Icons.Rounded.Schema, accent = primary, tag = "open_topology_studio", onClick = onOpenStudio
                    )
                }
            }
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Внутри устройств и пакетов")
                ListGroup {
                    ListRow(
                        "Wire Lab", subtitle = "Заголовки протоколов по битам • протоколов: ${uiState.protocols.size}",
                        icon = Icons.Rounded.Memory, accent = secondary, tag = "open_packet_lab", onClick = onOpenWireLab
                    )
                    ListDivider()
                    ListRow(
                        "Анатомия устройств", subtitle = "Путь пакета через ASIC, CAM, FIB, CPU",
                        icon = Icons.Rounded.DeveloperBoard, accent = secondary, tag = "open_device_anatomy", onClick = onOpenAnatomy
                    )
                    ListDivider()
                    ListRow(
                        "CIDR-калькулятор", subtitle = "Подсети, маски, диапазоны",
                        icon = Icons.Rounded.Calculate, accent = tertiary, tag = "lab_cidr", onClick = onOpenCidr
                    )
                }
            }
        }
        item {
            Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Контент и данные")
                ListGroup {
                    ListRow(
                        "Банк задач", subtitle = "Кейсов: ${uiState.allEditableQuestions.size} • правка вручную и с ИИ",
                        icon = Icons.Rounded.EditNote, accent = primary, tag = "arena_open_quiz_manager", onClick = onOpenQuestionBank
                    )
                    ListDivider()
                    ListRow(
                        "Заметки инженера", subtitle = "Команды и сниппеты: ${uiState.notes.size}",
                        icon = Icons.Rounded.StickyNote2, accent = secondary, onClick = onOpenNotes
                    )
                    ListDivider()
                    ListRow(
                        "AI-кеш", subtitle = "Сохранено задач от ИИ: ${uiState.aiCachedQuestionsCount}",
                        icon = Icons.Rounded.Storage, accent = secondary, tag = "ai_cache_quick_button", onClick = onOpenAiCache
                    )
                    ListDivider()
                    ListRow(
                        "Настройки ИИ", subtitle = if (uiState.aiConfig.isConfigured) "Подключено: ${uiState.aiConfig.displayModelLabel}" else "API-ключ не задан",
                        icon = Icons.Rounded.Key, accent = tertiary, tag = "lab_ai_settings", onClick = onOpenLive
                    )
                }
            }
        }
    }
}

/** Learn tab: curriculum map and the reference (theory/guides/CIDR/notes) as two tabs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(
    tracks: @Composable () -> Unit,
    manual: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: Int = 0,
    specializationTitle: String = "",
    onManagePlan: () -> Unit = {}
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    Column(modifier.fillMaxSize()) {
        TabRootHeader(
            eyebrow = "Трек: $specializationTitle",
            title = "Обучение",
            actions = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = onManagePlan,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("learn_manage_plan")
                ) {
                    androidx.compose.material3.Icon(Icons.Rounded.Tune, null, Modifier.padding(end = 6.dp))
                    Text("План")
                }
            }
        )
        PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Учебный план") }, modifier = Modifier.testTag("learn_tab_plan"))
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Справочник") }, modifier = Modifier.testTag("learn_tab_manual"))
        }
        Column(Modifier.weight(1f)) {
            if (tab == 0) tracks() else manual()
        }
    }
}

/** Content history: every change is snapshotted; any version (or the original) can be restored. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionsSheet(
    title: String,
    revisions: List<RevisionUi>,
    onRestore: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("История: $title", style = MaterialTheme.typography.titleLarge)
            if (revisions.isEmpty()) {
                Text(
                    "Изменений пока не было. Каждое сохранение (вручную или ИИ) попадает сюда, и его можно откатить.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Версии до изменения. Восстановление само сохраняет текущую версию, так что откат тоже можно отменить.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(revisions, key = { it.id }) { rev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("revision_${rev.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (rev.isOriginal) "Исходная версия (до первой правки)" else rev.title,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "${fmt.format(Date(rev.createdAtMillis))} • перед изменением: ${rev.origin}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { onRestore(rev.id) }) {
                                androidx.compose.material3.Icon(Icons.Rounded.Restore, null)
                                Spacer(Modifier.width(4.dp))
                                Text("Вернуть")
                            }
                        }
                    }
                }
            }
        }
    }
}

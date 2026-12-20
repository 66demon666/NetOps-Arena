package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.EngineerLevel
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.TopicMasteryState
import com.example.ui.coach.CoachState
import com.example.ui.components.CliTerminalBox
import com.example.ui.components.InfoNote
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.MonoBadge
import com.example.ui.components.PlainCard
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionTitle

/**
 * Topic page: lesson(s) first, then practice at the right level, then AI mentoring — and every piece
 * can be edited by hand, generated/improved by AI, or rolled back through history.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicScreen(
    topic: TopicMasteryState,
    articles: List<ManualArticle>,
    coach: CoachState,
    aiConfigured: Boolean,
    onBack: () -> Unit,
    onPractice: (EngineerLevel?) -> Unit,
    onAiQuiz: () -> Unit,
    onLiveIncident: () -> Unit,
    onOpenPacketLab: (String) -> Unit,
    onAsk: (String) -> Unit,
    onEditArticle: (ManualArticle?) -> Unit,
    onArticleHistory: (ManualArticle) -> Unit,
    onEditTopic: () -> Unit,
    onTopicHistory: () -> Unit,
    topicTaskCount: Int = topic.totalQuestions,
    onGenerateTasks: (withLesson: Boolean, startAfter: Boolean) -> Unit = { _, _ -> },
    onDeepenLesson: (ManualArticle) -> Unit = {}
) {
    val gen = coach.topicGen.takeIf { it.topicId == topic.topic.id }
    BackHandler { onBack() }
    val t = topic.topic
    val skill = coach.skills[t.id]
    var menuOpen by remember { mutableStateOf(false) }
    val theory = articles.filter { it.section != ManualSection.GUIDE }
    val guides = articles.filter { it.section == ManualSection.GUIDE }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            ScreenTopBar(
                title = t.titleRu,
                subtitle = "${t.categoryTitle} • уровень ${t.tier}",
                onBack = onBack,
                backTag = "topic_back"
            ) {
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("topic_menu")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Действия с темой")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Изменить тему") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = { menuOpen = false; onEditTopic() }
                        )
                        DropdownMenuItem(
                            text = { Text("Улучшить описание с ИИ") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                            onClick = {
                                menuOpen = false
                                onAsk("Предложи улучшенное описание темы «${t.titleRu}» (topic_id=${t.id}) и 2 недостающие подтемы. Если уместно — создай тему через create_topic.")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("История изменений") },
                            leadingIcon = { Icon(Icons.Rounded.History, null) },
                            onClick = { menuOpen = false; onTopicHistory() }
                        )
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.testTag("topic_screen")
            ) {
                item(key = "about") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t.descriptionRu, style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MonoBadge(text = skill?.level?.titleRu ?: "не начато")
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (skill != null && skill.answered > 0) "верно ${skill.correct} из ${skill.answered} • рейтинг ${skill.rating.toInt()}"
                                else "Кейсов в банке: ${topic.totalQuestions}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (topic.totalQuestions > 0 && topic.attempts > 0) {
                            LinearProgressIndicator(
                                progress = { topic.masteredQuestions.toFloat() / topic.totalQuestions },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(99.dp)),
                                strokeCap = StrokeCap.Round,
                                gapSize = 0.dp,
                                drawStopIndicator = {}
                            )
                        }
                    }
                }

                gen?.message?.let { msg ->
                    item(key = "gen_status") {
                        InfoNote(
                            text = msg,
                            accent = if (gen.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                            icon = if (gen.isRunning) null else Icons.Rounded.AutoAwesome,
                            trailing = if (gen.isRunning) ({
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            }) else null,
                            modifier = Modifier.testTag("topic_gen_status")
                        )
                    }
                }
                item(key = "theory_title") {
                    SectionTitle(
                        title = "1. Теория",
                        caption = if (theory.isEmpty()) "Урока пока нет — добавьте вручную или с ИИ" else "Прочитайте перед практикой",
                        actionLabel = "+ Урок",
                        actionTag = "topic_add_lesson",
                        onAction = { onEditArticle(null) }
                    )
                }
                if (theory.isEmpty()) {
                    item(key = "theory_empty") {
                        InfoNote(
                            text = if (aiConfigured) "ИИ напишет урок (теория, факты, команды, источники) и сразу задачи по нему."
                            else "Добавьте урок вручную или настройте ИИ, чтобы он написал урок и задачи.",
                            icon = Icons.Rounded.AutoAwesome,
                            onClick = if (aiConfigured) ({ onGenerateTasks(true, false) }) else null,
                            trailing = if (aiConfigured) ({ Text("Урок + задачи", color = MaterialTheme.colorScheme.primary) }) else null,
                            modifier = Modifier.testTag("topic_generate_lesson_tasks")
                        )
                    }
                }
                theory.forEach { art ->
                    item(key = "art_${art.id}") {
                        LessonCard(
                            article = art,
                            initiallyExpanded = theory.size == 1,
                            onEdit = { onEditArticle(art) },
                            onHistory = { onArticleHistory(art) },
                            onImproveWithAi = {
                                onAsk("Что в уроке «${art.title}» (тема ${t.id}) стоит понять глубже на моём уровне? Задай мне пару проверочных вопросов.")
                            },
                            onDeepen = if (aiConfigured && gen?.isRunning != true) ({ onDeepenLesson(art) }) else null
                        )
                    }
                }
                if (guides.isNotEmpty()) {
                    item(key = "guides") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Полевые гайды", style = MaterialTheme.typography.titleSmall)
                            guides.forEach { g ->
                                LessonCard(
                                    article = g,
                                    initiallyExpanded = false,
                                    onEdit = { onEditArticle(g) },
                                    onHistory = { onArticleHistory(g) },
                                    onImproveWithAi = { onAsk("Разбери гайд «${g.title}»: типичные ошибки и как их диагностировать.") },
                                    onDeepen = if (aiConfigured && gen?.isRunning != true) ({ onDeepenLesson(g) }) else null
                                )
                            }
                        }
                    }
                }

                item(key = "practice") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(
                            title = "2. Практика по теме",
                            caption = if (topicTaskCount > 0) "В теме $topicTaskCount задач • AUTO держит ~70% успеха"
                            else "По теме пока нет задач"
                        )
                        Button(
                            onClick = {
                                if (topicTaskCount > 0) onPractice(null)
                                else if (aiConfigured) onGenerateTasks(false, true)
                            },
                            enabled = (topicTaskCount > 0 || aiConfigured) && gen?.isRunning != true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("topic_practice_auto"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(if (topicTaskCount > 0) Icons.Rounded.PlayArrow else Icons.Rounded.AutoAwesome, null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    topicTaskCount > 0 -> "Решать задачи этой темы"
                                    aiConfigured -> "Сгенерировать задачи и начать"
                                    else -> "Нет задач — добавьте в банк или настройте ИИ"
                                }
                            )
                        }
                        if (topicTaskCount > 0) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EngineerLevel.entries.filter { it != EngineerLevel.ARCHITECT }.forEach { lv ->
                                    AssistChip(onClick = { onPractice(lv) }, label = { Text("Тема на ${lv.titleRu}") })
                                }
                            }
                        }
                        ListGroup {
                            if (aiConfigured) {
                                ListRow(
                                    "Ещё задачи по теме с ИИ", subtitle = "Сохранятся в банк этой темы и попадут в практику",
                                    icon = Icons.Rounded.AutoAwesome, tag = "topic_more_tasks",
                                    enabled = gen?.isRunning != true,
                                    onClick = { onGenerateTasks(false, false) }
                                )
                                ListDivider()
                            }
                            ListRow(
                                "Разовый квиз от ИИ", subtitle = if (aiConfigured) "Новые задачи без сохранения в план" else "Нужен API-ключ",
                                icon = Icons.Rounded.Quiz, tag = "topic_ai_quiz", onClick = onAiQuiz
                            )
                            ListDivider()
                            ListRow(
                                "Живой инцидент", subtitle = "Сеть ломается по этой теме — чините через CLI",
                                icon = Icons.Rounded.Terminal, accent = MaterialTheme.colorScheme.tertiary,
                                tag = "topic_live", onClick = onLiveIncident
                            )
                            t.linkedProtocolId?.let { proto ->
                                ListDivider()
                                ListRow(
                                    "Wire Lab", subtitle = "Разбор заголовков протокола по битам",
                                    icon = Icons.Rounded.Memory, accent = MaterialTheme.colorScheme.secondary,
                                    onClick = { onOpenPacketLab(proto) }
                                )
                            }
                        }
                    }
                }

                item(key = "mentor") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(title = "3. Разобрать с наставником")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "Объясни проще, с аналогией" to "Объясни тему «${t.titleRu}» простыми словами с аналогией, затем коротко по-инженерному.",
                                "Вопросы как на собеседовании" to "Задай мне 3 вопроса по теме «${t.titleRu}» уровня ${skill?.level?.titleRu ?: "Junior"}, по одному, и оценивай ответы.",
                                "Типичные ошибки в проде" to "Какие типичные ошибки и инциденты бывают в теме «${t.titleRu}» и как их диагностировать?",
                                "Сделай задачи сложнее" to "Создай 2 задачи по теме ${t.id} на уровень выше моего через create_question.",
                                "Что изучить рядом" to "Какие смежные темы и области стоит изучить после «${t.titleRu}», чтобы расширить кругозор?"
                            ).forEach { (label, prompt) ->
                                AssistChip(
                                    onClick = { onAsk(prompt) },
                                    label = { Text(label) },
                                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                }
                item(key = "spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun LessonCard(
    article: ManualArticle,
    initiallyExpanded: Boolean,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
    onImproveWithAi: () -> Unit,
    onDeepen: (() -> Unit)? = null
) {
    var expanded by remember(article.id) { mutableStateOf(initiallyExpanded) }
    var menu by remember { mutableStateOf(false) }
    val words = remember(article) {
        com.example.ui.components.MarkdownLite.wordCount(
            article.summary + " " + article.keyPoints.joinToString(" ") + " " + article.sections.joinToString(" ") { it.body }
        )
    }
    val minutes = (words / 180).coerceAtLeast(1)
    PlainCard(onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(article.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    buildString {
                        append(if (article.isCustom) "Своё • ${article.sourceLabel}" else if (article.isOverridden) "Изменено" else "Встроенное")
                        append(" • ~$minutes мин")
                        if (article.sections.isNotEmpty()) append(" • разделов: ${article.sections.size}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Действия с уроком") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (onDeepen != null) {
                        DropdownMenuItem(
                            text = { Text("Углубить урок с ИИ") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
                            onClick = { menu = false; onDeepen() },
                            modifier = Modifier.testTag("lesson_deepen_${article.id}")
                        )
                    }
                    DropdownMenuItem(text = { Text("Изменить вручную / с ИИ") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Обсудить с наставником") }, leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) }, onClick = { menu = false; onImproveWithAi() })
                    DropdownMenuItem(text = { Text("История и откат") }, leadingIcon = { Icon(Icons.Rounded.History, null) }, onClick = { menu = false; onHistory() })
                }
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        if (!expanded) {
            Text(article.summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(article.summary, style = MaterialTheme.typography.bodyLarge)
                if (article.sections.size >= 3) {
                    Text("Содержание", style = MaterialTheme.typography.titleSmall)
                    article.sections.forEachIndexed { i, sec ->
                        Text(
                            "${i + 1}. ${sec.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                article.sections.forEachIndexed { i, sec ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Text("${i + 1}. ${sec.title}", style = MaterialTheme.typography.titleMedium)
                        com.example.ui.components.MarkdownLiteText(sec.body)
                    }
                }
                if (article.keyPoints.isNotEmpty()) {
                    Text(if (article.sections.isEmpty()) "Главное" else "Итоги", style = MaterialTheme.typography.titleSmall)
                    article.keyPoints.forEach { kp ->
                        Row {
                            Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(16.dp))
                            Text(kp, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (article.cliSnippet.isNotBlank()) {
                    Text("Диагностика", style = MaterialTheme.typography.titleSmall)
                    CliTerminalBox(code = article.cliSnippet)
                }
                if (article.sources.isNotEmpty()) {
                    Text("Источники", style = MaterialTheme.typography.titleSmall)
                    article.sources.forEach {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (article.isCustom && article.sourceLabel.contains("AI", ignoreCase = true)) {
                        Text(
                            "Источники подобраны ИИ и прошли его самопроверку, но сверяйтесь с оригиналом.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                if (onDeepen != null && article.sections.size < 5) {
                    androidx.compose.material3.OutlinedButton(onClick = onDeepen, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Мало? Углубить урок с ИИ")
                    }
                }
            }
        }
    }
}

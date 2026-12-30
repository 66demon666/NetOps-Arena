package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.CategorySeries
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.SyllabusLesson
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar

/** Changes of a course plan. They name a lesson, not its place: two quick taps must not hit its neighbour. */
internal object CoursePlanEdits {
    fun move(plan: CategorySyllabus, lesson: SyllabusLesson, by: Int): CategorySyllabus {
        val from = plan.lessons.indexOf(lesson)
        val to = from + by
        if (from < 0 || to !in plan.lessons.indices) return plan
        return plan.copy(lessons = plan.lessons.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun remove(plan: CategorySyllabus, lesson: SyllabusLesson) = plan.copy(lessons = plan.lessons - lesson)

    fun insert(plan: CategorySyllabus, lesson: SyllabusLesson, at: Int) =
        plan.copy(lessons = plan.lessons.toMutableList().apply { add(at.coerceIn(0, size), lesson) })

    /** [old] null adds the lesson at the end, at the level the course ends with. */
    fun save(plan: CategorySyllabus, old: SyllabusLesson?, lesson: SyllabusLesson): CategorySyllabus =
        if (old == null) plan.copy(lessons = plan.lessons + lesson.copy(tier = plan.lessons.lastOrNull()?.tier ?: 1))
        else plan.copy(lessons = plan.lessons.map { if (it == old) lesson else it })

    /** One section per line; a section that keeps its title keeps the goal the model gave it. */
    fun sections(text: String, old: List<Pair<String, String>>): List<Pair<String, String>> {
        val goals = old.toMap()
        return text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().map { it to goals[it].orEmpty() }
    }
}

/** The plan of a new course before anything is written: the player decides which lessons are worth making. */
@Composable
fun CoursePlanScreen(
    plan: CategorySyllabus,
    /** Another course or topic is being generated. */
    isBusy: Boolean,
    onEdit: ((CategorySyllabus) -> CategorySyllabus) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The place of the lesson in the editor: the list size for a new one, -1 when the editor is closed.
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var removed by remember { mutableStateOf<Pair<Int, SyllabusLesson>?>(null) }
    if (editing >= 0) {
        val old = plan.lessons.getOrNull(editing)
        LessonEditor(
            old = old, otherTitles = plan.lessons.filter { it != old }.map { it.title },
            onSave = { lesson -> onEdit { CoursePlanEdits.save(it, old, lesson) }; editing = -1 },
            onBack = { editing = -1 }, modifier = modifier
        )
        return
    }
    BackHandler { onBack() }
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            ScreenTopBar(
                title = stringResource(R.string.course_plan_title), subtitle = plan.category.titleRu,
                onBack = onBack, backTag = "course_plan_back", actions = { AiModeButton(AiActivity.CURRICULUM) }
            )
            LazyColumn(
                modifier = Modifier.weight(1f).testTag("course_plan"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "hint") {
                    Text(
                        if (plan.lessons.isEmpty()) stringResource(R.string.course_plan_empty)
                        else stringResource(R.string.course_plan_hint, plan.lessons.size, plan.lessons.sumOf { it.sections.size }),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                itemsIndexed(plan.lessons) { i, lesson ->
                    LessonCard(
                        number = i + 1, lesson = lesson, isFirst = i == 0, isLast = i == plan.lessons.lastIndex,
                        onMove = { by -> onEdit { CoursePlanEdits.move(it, lesson, by) } },
                        onEdit = { editing = i },
                        onRemove = {
                            removed = i to lesson
                            onEdit { CoursePlanEdits.remove(it, lesson) }
                        }
                    )
                }
                item(key = "actions") {
                    Column {
                        removed?.let { (at, lesson) ->
                            TextButton(
                                onClick = { onEdit { CoursePlanEdits.insert(it, lesson, at) }; removed = null },
                                modifier = Modifier.testTag("course_plan_restore")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.course_plan_restore, lesson.title))
                            }
                        }
                        OutlinedButton(onClick = { editing = plan.lessons.size }, modifier = Modifier.fillMaxWidth().testTag("course_plan_add")) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.course_plan_add))
                        }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isBusy) {
                    Text(stringResource(R.string.course_plan_busy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = onStart, enabled = !isBusy && plan.lessons.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("course_plan_start"), shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.course_plan_start, plan.lessons.size))
                }
            }
        }
    }
}

@Composable
private fun LessonCard(
    number: Int, lesson: SyllabusLesson, isFirst: Boolean, isLast: Boolean,
    onMove: (Int) -> Unit, onEdit: () -> Unit, onRemove: () -> Unit
) = PlainCard(Modifier.testTag("course_plan_lesson_$number"), contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
    Text("$number. ${lesson.title}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 8.dp))
    if (lesson.focus.isNotBlank()) {
        Text(
            lesson.focus, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, end = 8.dp)
        )
    }
    Text(
        if (lesson.sections.isEmpty()) stringResource(R.string.course_plan_sections_auto) else lesson.sections.joinToString("\n") { "• ${it.first}" },
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, end = 8.dp)
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMove(-1) }, enabled = !isFirst, modifier = Modifier.testTag("course_plan_up_$number")) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.course_plan_up))
        }
        IconButton(onClick = { onMove(1) }, enabled = !isLast, modifier = Modifier.testTag("course_plan_down_$number")) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.course_plan_down))
        }
        IconButton(onClick = onEdit, modifier = Modifier.testTag("course_plan_edit_$number")) {
            Icon(Icons.Rounded.Edit, stringResource(R.string.course_plan_edit))
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("course_plan_remove_$number")) {
            Icon(Icons.Rounded.Delete, stringResource(R.string.course_plan_remove), tint = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun LessonEditor(old: SyllabusLesson?, otherTitles: List<String>, onSave: (SyllabusLesson) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    BackHandler { onBack() }
    var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }
    var focus by rememberSaveable { mutableStateOf(old?.focus.orEmpty()) }
    var sectionText by rememberSaveable { mutableStateOf(old?.sections.orEmpty().joinToString("\n") { it.first }) }
    val sections = CoursePlanEdits.sections(sectionText, old?.sections.orEmpty())
    val isTitleTaken = otherTitles.any { it.equals(title.trim(), ignoreCase = true) }
    val areSectionsFine = sections.isEmpty() || sections.size in CategorySeries.MIN_SECTIONS..CategorySeries.MAX_SECTIONS
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).imePadding()) {
            ScreenTopBar(
                title = stringResource(if (old == null) R.string.course_plan_new else R.string.course_plan_edit),
                onBack = onBack, backTag = "course_lesson_back"
            )
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.course_plan_lesson_title)) },
                    isError = isTitleTaken, supportingText = if (isTitleTaken) ({ Text(stringResource(R.string.course_plan_same_title)) }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("course_lesson_title")
                )
                OutlinedTextField(
                    value = focus, onValueChange = { focus = it }, label = { Text(stringResource(R.string.course_plan_lesson_focus)) },
                    minLines = 2, modifier = Modifier.fillMaxWidth().testTag("course_lesson_focus")
                )
                OutlinedTextField(
                    value = sectionText, onValueChange = { sectionText = it }, label = { Text(stringResource(R.string.course_plan_lesson_sections)) },
                    isError = !areSectionsFine, minLines = 5,
                    supportingText = { Text(stringResource(R.string.course_plan_sections_hint, CategorySeries.MIN_SECTIONS, CategorySeries.MAX_SECTIONS)) },
                    modifier = Modifier.fillMaxWidth().testTag("course_lesson_sections")
                )
            }
            Button(
                onClick = { onSave(SyllabusLesson(title.trim(), old?.tier ?: 1, focus.trim(), sections)) },
                enabled = title.isNotBlank() && !isTitleTaken && areSectionsFine,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp).testTag("course_lesson_save"),
                shape = RoundedCornerShape(16.dp)
            ) { Text(stringResource(R.string.course_plan_save)) }
        }
    }
}

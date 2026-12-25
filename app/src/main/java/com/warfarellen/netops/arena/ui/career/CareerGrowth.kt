package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Exam
import com.warfarellen.netops.arena.engine.career.Field
import com.warfarellen.netops.arena.engine.career.Gear
import com.warfarellen.netops.arena.engine.career.Growth
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Review
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.canBuy
import com.warfarellen.netops.arena.engine.career.canRenew
import com.warfarellen.netops.arena.engine.career.canSit
import com.warfarellen.netops.arena.engine.career.examReady
import com.warfarellen.netops.arena.engine.career.examWait
import com.warfarellen.netops.arena.engine.career.renewPrice
import com.warfarellen.netops.arena.engine.quiz.ModularQuizEngine
import com.warfarellen.netops.arena.engine.quiz.QuizEngineContract
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import kotlin.random.Random

@Composable
internal fun fieldName(f: Field): String = stringResource(
    when (f) { Field.SWITCHING -> R.string.career_field_switching; Field.ROUTING -> R.string.career_field_routing; Field.SERVICES -> R.string.career_field_services; Field.SECURITY -> R.string.career_field_security }
)

/** One question from each topic of the examination, the same ones whenever it is opened. */
internal fun questionsOf(exam: Exam): List<ChallengeQuestion> = Growth.topics(exam.grade).mapIndexed { i, topic ->
    BuiltInContent.questions.filter { it.topicId == topic && it.challengeType == ChallengeType.EXACT_INPUT }.random(Random(exam.seed + i))
}

/** What the player has learnt, what holds them back now and what moves it. */
@Composable
internal fun MePage(state: CareerState, game: CareerGame, onExam: () -> Unit) {
    var isBusy by remember { mutableStateOf(false) }
    fun run(op: suspend CareerGame.() -> Unit) { isBusy = true; game.launch { op(); isBusy = false } }
    // The page of the examination opens when its questions are saved, not before.
    var isSitting by remember { mutableStateOf(false) }
    LaunchedEffect(isSitting, state.exam) { if (isSitting && state.exam != null) { isSitting = false; onExam() } }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_me"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "skills") {
            PlainCard {
                Skill(state, "me", Stat.TECH, stringResource(R.string.career_me_tech), stringResource(R.string.career_me_tech_top, Growth.ceiling(state, "me", Stat.TECH)))
                Skill(state, "me", Stat.SOFT, stringResource(R.string.career_me_soft), stringResource(R.string.career_me_soft_top, Growth.ceiling(state, "me", Stat.SOFT), Growth.nextSoft(state) ?: 0, state.fame))
                Skill(state, "city", Stat.TRUST, stringResource(R.string.career_reputation), stringResource(R.string.career_me_city_top, Growth.ceiling(state, "city", Stat.TRUST)))
            }
        }
        item(key = "exam") { ExamCard(state, game, isBusy, onSit = { title -> isSitting = true; run { sit(title) } }, onGoOn = onExam) }
        item(key = "fields") {
            PlainCard(Modifier.testTag("career_fields")) {
                Text(stringResource(R.string.career_fields), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.career_fields_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Field.entries.forEach { f ->
                    val points = state.fields[f] ?: 0
                    val next = Growth.nextRank(state, f)
                    Bar(stringResource(R.string.career_field_line, fieldName(f), Growth.rank(state, f)), if (next == null) stringResource(R.string.career_field_top) else stringResource(R.string.career_field_next, points, next), if (next == null) 1f else points / next.toFloat())
                }
            }
        }
        item(key = "gear_title") { SectionTitle(stringResource(R.string.career_gear)) }
        item(key = "gear_note") { Text(stringResource(R.string.career_gear_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(Gear.all, key = { it.id }) { g -> GearCard(state, game, g, isBusy, ::run) }
        item(key = "reviews") {
            PlainCard(Modifier.testTag("career_reviews")) {
                Text(stringResource(R.string.career_reviews), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (state.reviews.isEmpty()) Text(stringResource(R.string.career_reviews_none), style = MaterialTheme.typography.bodyMedium)
                state.reviews.asReversed().take(10).forEach { r ->
                    Text(listOf(r.client, r.title).filter { it.isNotBlank() }.joinToString(". "), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.career_review_line, r.stars, r.day), style = MaterialTheme.typography.bodySmall,
                        color = when { r.stars >= Review.GOOD -> successColor(); r.stars <= Review.BAD -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                    )
                }
            }
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

/** A number with what stops it. The practice line is only for what grows by practice. */
@Composable
private fun Skill(state: CareerState, id: String, stat: Stat, label: String, top: String) {
    val value = state[id]?.get(stat) ?: 0
    Meter(label, value)
    val isAtTop = value >= Growth.ceiling(state, id, stat)
    if (id == "me" && !isAtTop) Text(stringResource(R.string.career_me_practice, state.practice[stat] ?: 0, Growth.cost(value)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        if (Growth.ceiling(state, id, stat) >= 100) stringResource(R.string.career_me_top) else top, style = MaterialTheme.typography.bodySmall,
        color = if (isAtTop) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun Bar(label: String, note: String, share: Float) {
    Text(label, style = MaterialTheme.typography.bodyLarge)
    LinearProgressIndicator(progress = { share.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ExamCard(state: CareerState, game: CareerGame, isBusy: Boolean, onSit: (String) -> Unit, onGoOn: () -> Unit) = PlainCard(Modifier.testTag("career_exam_card")) {
    val engine = game.engine
    if (state.grade >= Growth.LAST_GRADE) { Text(stringResource(R.string.career_exam_all), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); return@PlainCard }
    val grade = state.grade + 1
    val price = Growth.examPrice(grade)
    Text(stringResource(R.string.career_exam_title, grade, Growth.LAST_GRADE), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.career_exam_gives), style = MaterialTheme.typography.bodyMedium)
    if (state.exam != null) { Button(onClick = onGoOn, enabled = state.isRunning, modifier = Modifier.testTag("career_exam_go_on")) { Text(stringResource(R.string.career_exam_go_on)) }; return@PlainCard }
    Growth.needs(grade).forEach { n ->
        val now = Field.entries.count { Growth.rank(state, it) >= n.rank }.coerceAtMost(n.count)
        Text(stringResource(R.string.career_exam_need, n.rank, now, n.count), style = MaterialTheme.typography.bodyMedium, color = if (now >= n.count) successColor() else MaterialTheme.colorScheme.onSurface)
    }
    val wait = engine.examWait(state)
    if (wait > 0) Text(stringResource(R.string.career_exam_wait, wait), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
    else if (engine.examReady(state) && !engine.canSit(state)) Text(stringResource(R.string.career_exam_price, price, Growth.EXAM_HOURS), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
    val title = stringResource(R.string.career_exam_paid, grade)
    Button(onClick = { onSit(title) }, enabled = !isBusy && engine.canSit(state), modifier = Modifier.testTag("career_exam_sit")) { Text(stringResource(R.string.career_exam_sit, price, Growth.EXAM_HOURS)) }
}

@Composable
private fun GearCard(state: CareerState, game: CareerGame, g: Gear, isBusy: Boolean, run: (suspend CareerGame.() -> Unit) -> Unit) = PlainCard(Modifier.testTag("career_gear_${g.id}")) {
    Text(g.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(g.gives, style = MaterialTheme.typography.bodyMedium)
    val own = state[g.id]
    if (own == null) {
        val title = stringResource(R.string.career_buy_title, g.name)
        Button(onClick = { run { buy(g.id, title) } }, enabled = !isBusy && game.engine.canBuy(state, g.id), modifier = Modifier.testTag("career_buy_${g.id}")) { Text(stringResource(R.string.career_gear_buy, g.price)) }
        return@PlainCard
    }
    Meter(stringResource(R.string.career_stat_condition).replaceFirstChar { it.uppercase() }, own[Stat.CONDITION])
    if (!Growth.works(state, g.id)) Text(stringResource(R.string.career_gear_worn), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    if (own[Stat.CONDITION] < 80) {
        val title = stringResource(R.string.career_renew_title, g.name)
        OutlinedButton(onClick = { run { renew(g.id, title) } }, enabled = !isBusy && game.engine.canRenew(state, g.id), modifier = Modifier.testTag("career_renew_${g.id}")) { Text(stringResource(R.string.career_renew, game.engine.renewPrice(state, g.id))) }
        HoursNote(state, 1)
    }
}

/** The result is in the journal with the last answer, but the player first reads why it was right or wrong. */
@Composable
internal fun ColumnScope.ExamPage(state: CareerState, game: CareerGame, onDone: (LogEntry) -> Unit, onGone: () -> Unit, quiz: QuizEngineContract = remember { ModularQuizEngine(ModularSubnetEngine()) }) {
    val grade = rememberSaveable { state.exam?.grade ?: 0 }
    val seed = rememberSaveable { state.exam?.seed ?: 0L }
    var result by rememberSaveable { mutableStateOf<Int?>(null) }
    if (grade == 0) { LaunchedEffect(Unit) { onGone() }; return }
    val questions = remember(seed) { questionsOf(Exam(grade, seed)) }
    val title = stringResource(R.string.career_exam_result, grade)
    QuestionsPage(
        seed, questions, state.exam?.asked ?: 0, state.exam?.right ?: 0, quiz, stringResource(R.string.career_exam_right), stringResource(R.string.career_exam_finish),
        head = { PlainCard { Text(stringResource(R.string.career_exam_title, grade, Growth.LAST_GRADE), style = MaterialTheme.typography.titleLarge); Text(stringResource(R.string.career_exam_gives), style = MaterialTheme.typography.bodyMedium) } }, leave = {},
        onAnswer = { right -> game.answerExam(right, title)?.let { result = it.id } },
        onFinish = { state.entry(result)?.let(onDone) ?: onGone() }, launch = { game.launch { it() } }
    )
}

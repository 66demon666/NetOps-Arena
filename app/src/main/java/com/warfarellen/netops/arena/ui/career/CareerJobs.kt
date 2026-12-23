package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Goal
import com.warfarellen.netops.arena.engine.career.Job
import com.warfarellen.netops.arena.engine.career.JobPlan
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.quiz.ModularQuizEngine
import com.warfarellen.netops.arena.engine.quiz.QuizEngineContract
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import kotlin.random.Random

/** The questions of an advice: the same ones whenever the job is opened. */
internal fun questionsOf(job: Job): List<ChallengeQuestion> = BuiltInContent.questions
    .filter { it.topicId == job.of.topic && it.challengeType == ChallengeType.EXACT_INPUT }
    // The easier half for an easy job.
    .sortedBy { it.difficulty }.let { all -> if (job.of.level == 1) all.take(maxOf(job.of.questions, all.size / 2 + 1)) else all }
    .shuffled(Random(job.seed)).take(job.of.questions)

@Composable
private fun termText(state: CareerState, game: CareerGame, job: Job, wall: Long): String =
    momentText(state, game, job.until, wall).let { if (job.isTaken) stringResource(R.string.career_job_term, it) else stringResource(R.string.career_job_offer_term, it) }

/** The board: where work is looked for and chosen. */
@Composable
internal fun JobsPage(state: CareerState, game: CareerGame, wall: Long, onOpen: (Int) -> Unit) {
    val engine = game.engine
    var isSearching by remember { mutableStateOf(false) }
    var isFound by remember { mutableStateOf<Boolean?>(null) }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_jobs"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "search") {
            PlainCard {
                Meter(stringResource(R.string.career_reputation), engine.reputation(state))
                Text(stringResource(R.string.career_reputation_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = { isSearching = true; isFound = null; game.launch { isFound = search(); isSearching = false } },
                    enabled = !isSearching && engine.canSearch(state), modifier = Modifier.fillMaxWidth().testTag("career_search")
                ) { Text(stringResource(R.string.career_search)) }
                Text(
                    when {
                        state.jobs.count { !it.isTaken } >= CareerEngine.MAX_OFFERS -> stringResource(R.string.career_board_full)
                        isFound == false -> stringResource(R.string.career_search_nothing)
                        isFound == true -> stringResource(R.string.career_search_found)
                        else -> stringResource(R.string.career_search_chance, engine.searchChance(state))
                    }, Modifier.testTag("career_search_result"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        listOf(true, false).forEach { taken ->
            val jobs = state.jobs.filter { it.isTaken == taken && it.worker == null }.sortedBy { it.until }
            if (jobs.isNotEmpty()) item(key = "title_$taken") { SectionTitle(stringResource(if (taken) R.string.career_jobs_taken else R.string.career_jobs_offered)) }
            items(jobs, key = { it.id }) { job ->
                PlainCard(onClick = { onOpen(job.id) }, modifier = Modifier.testTag("career_job_${job.id}")) {
                    Text(job.client, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(job.title, style = MaterialTheme.typography.titleMedium)
                    Text(jobFacts(job), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Text(termText(state, game, job, wall), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val given = state.jobs.filter { it.worker != null }.sortedBy { it.until }
        if (given.isNotEmpty()) item(key = "title_given") { SectionTitle(stringResource(R.string.career_jobs_given)) }
        items(given, key = { it.id }) { job ->
            PlainCard(Modifier.testTag("career_given_${job.id}")) {
                Text(job.client, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(job.title, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.career_given_to, state[job.worker]?.name.orEmpty(), momentText(state, game, job.until, wall)), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (state.jobs.isEmpty()) item(key = "empty") { InfoNote(stringResource(R.string.career_jobs_empty)) }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun jobFacts(job: Job): String = listOf(
    stringResource(R.string.career_job_pay, job.payNow), stringResource(R.string.career_job_hours, job.of.hours),
    if (job.of.kind == JobPlan.Kind.MAP) stringResource(R.string.career_job_map) else stringResource(R.string.career_job_help, job.of.questions)
).joinToString(" · ")

@Composable
internal fun ColumnScope.JobPage(state: CareerState, game: CareerGame, wall: Long, id: Int, onDone: (LogEntry) -> Unit, onGone: () -> Unit, quiz: QuizEngineContract = remember { ModularQuizEngine(ModularSubnetEngine()) }) {
    val job = state.jobs.firstOrNull { it.id == id }
    var isSending by remember(id) { mutableStateOf(false) }
    if (job == null) {
        if (!isSending) Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(stringResource(R.string.career_job_gone))
            Button(onClick = onGone) { Text(stringResource(R.string.career_continue)) }
        }
        return
    }
    val head: @Composable () -> Unit = {
        PlainCard {
            Text(job.client + " · " + termText(state, game, job, wall), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(job.title, style = MaterialTheme.typography.titleLarge)
            Text(job.text, style = MaterialTheme.typography.bodyLarge)
            Text(jobFacts(job), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    val giveUpTitle = stringResource(R.string.career_job_given_up, job.title)
    val leave: @Composable () -> Unit = {
        TextButton(onClick = { isSending = true; game.launch { giveUp(id, giveUpTitle); onGone() } }, enabled = !isSending, modifier = Modifier.testTag("career_job_leave")) { Text(stringResource(R.string.career_job_leave)) }
    }
    when {
        !job.isTaken -> {
            LazyColumn(Modifier.weight(1f).gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { head() }
                if (job.of.kind == JobPlan.Kind.MAP) item { PlainCard { Text(stringResource(R.string.career_goals), style = MaterialTheme.typography.titleSmall); job.of.goals.forEach { Text("• " + it.text, style = MaterialTheme.typography.bodyMedium) } } }
                item { DelegateCard(state, game, job, onGone) }
                if (!game.engine.canTake(state, job)) item { InfoNote(stringResource(R.string.career_job_too_many)) }
            }
            StickyActionBar(applyNavigationBarInsets = false) {
                Button(
                    onClick = { isSending = true; game.launch { take(id); isSending = false } }, enabled = !isSending && game.engine.canTake(state, job), modifier = Modifier.weight(1f).testTag("career_take")
                ) { Text(stringResource(R.string.career_take)) }
            }
        }
        job.of.kind == JobPlan.Kind.MAP -> SitePage(state, game, job, head, leave, { isSending = it }, onDone, onGone)
        else -> AdvicePage(game, job, quiz, head, leave, { isSending = it }, onDone)
    }
}

@Composable
private fun ColumnScope.SitePage(
    state: CareerState, game: CareerGame, job: Job, head: @Composable () -> Unit, leave: @Composable () -> Unit, onSending: (Boolean) -> Unit, onDone: (LogEntry) -> Unit, onGone: () -> Unit
) {
    val world = remember(job.plan) { state.at(job) }
    var net by rememberSaveable(job.id, stateSaver = netSaver) { mutableStateOf(world.net) }
    var tried by remember(job.id) { mutableStateOf<List<Pair<Goal, Boolean>>?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_site"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { head() }
        if (tried != null) item { InfoNote(stringResource(R.string.career_job_not_yet), accent = MaterialTheme.colorScheme.error) }
        item { GoalsCard(tried ?: job.of.goals.map { it to false }, isTried = tried != null) }
        if (job.tries > 0) item { InfoNote(stringResource(R.string.career_hint, job.of.hint), icon = Icons.Rounded.Lightbulb) }
        item(key = "editor") { NetEditor(world, net) { net = it; tried = null } }
        if (job.tries == 0) item { DelegateCard(state, game, job, onGone) }
        item { leave() }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        OutlinedButton(onClick = { net = world.net; tried = null }, enabled = net != world.net) { Text(stringResource(R.string.career_reset)) }
        Button(
            onClick = {
                isBusy = true; onSending(true)
                val result = game.engine.checkJob(state, job, net)
                game.launch { val entry = finish(job.id, net); if (entry != null) onDone(entry) else tried = result; isBusy = false; onSending(false) }
            }, enabled = !isBusy, modifier = Modifier.weight(1f).testTag("career_hand_over")
        ) { Text(stringResource(R.string.career_hand_over)) }
    }
}

/** Real tasks of the topic, one after another. An answer is saved at once: a client hears it only once. */
@Composable
private fun ColumnScope.AdvicePage(game: CareerGame, job: Job, quiz: QuizEngineContract, head: @Composable () -> Unit, leave: @Composable () -> Unit, onSending: (Boolean) -> Unit, onDone: (LogEntry) -> Unit) {
    val questions = remember(job.seed) { questionsOf(job) }
    // The question on the screen stays until the player has read why it was right or wrong.
    var shown by rememberSaveable(job.id) { mutableStateOf(job.asked) }
    var text by rememberSaveable(job.id, shown) { mutableStateOf("") }
    var isRight by rememberSaveable(job.id, shown) { mutableStateOf<Boolean?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    val q = questions.getOrNull(shown)
    val isLast = shown >= questions.lastIndex
    val check = {
        if (q != null && text.isNotBlank() && isRight == null) {
            val right = quiz.evaluateExactInput(text, q.expectedAnswers)
            isRight = right; isBusy = true
            game.launch { answer(job.id, right); isBusy = false }
        }
    }
    val settle = { isBusy = true; onSending(true); game.launch { settle(job.id)?.let(onDone); isBusy = false; onSending(false) } }
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_advice"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { head() }
        if (q == null) item { InfoNote(stringResource(R.string.career_answer_all, job.right, questions.size)) }
        if (q != null) item(key = "question") {
            PlainCard {
                Text(stringResource(R.string.career_question, shown + 1, questions.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(q.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(q.scenario, style = MaterialTheme.typography.bodyLarge)
                q.cliOutput?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                OutlinedTextField(
                    text, { text = it }, Modifier.fillMaxWidth().testTag("career_answer"), readOnly = isRight != null, singleLine = true,
                    label = { Text(q.inputHint.ifBlank { stringResource(R.string.career_answer) }) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { check() })
                )
            }
        }
        if (q != null) isRight?.let { right ->
            item(key = "why") {
                PlainCard(accent = if (right) successColor() else MaterialTheme.colorScheme.error, modifier = Modifier.testTag("career_answer_why")) {
                    Text(if (right) stringResource(R.string.career_answer_right) else stringResource(R.string.career_answer_wrong, q.expectedAnswers.first()), style = MaterialTheme.typography.titleSmall)
                    Text(q.postMortem, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item { leave() }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        val right = isRight
        Button(
            onClick = { if (q == null || right != null && isLast) settle() else if (right == null) check() else shown++ },
            enabled = !isBusy && (q == null || right != null || text.isNotBlank()), modifier = Modifier.weight(1f).testTag("career_answer_send")
        ) { Text(stringResource(if (q == null || right != null && isLast) R.string.career_answer_finish else if (right == null) R.string.career_answer_check else R.string.career_answer_next)) }
    }
}

/** What has to happen before the first permanent client: shown as it is now, not when it comes. */
@Composable
internal fun GrowthCard(state: CareerState, game: CareerGame) {
    PlainCard(Modifier.testTag("career_growth")) {
        Text(stringResource(R.string.career_growth), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.career_growth_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(
            Triple(R.string.career_growth_jobs, state.jobsDone, CareerEngine.CONTRACT_JOBS), Triple(R.string.career_growth_trust, game.engine.reputation(state), CareerEngine.CONTRACT_TRUST)
        ).forEach { (label, now, need) ->
            Text(stringResource(label, now, need), style = MaterialTheme.typography.bodyMedium, color = if (now >= need) successColor() else MaterialTheme.colorScheme.onSurface)
        }
    }
}

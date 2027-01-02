package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.GameAi
import com.warfarellen.netops.arena.data.ai.TalkFinding
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.engine.quiz.ModularQuizEngine
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.conductor.Advance
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Window
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.events.Life
import com.warfarellen.netops.arena.game.events.Order
import com.warfarellen.netops.arena.game.events.Promise
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.Talk
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.ui.duel.DialogTalk
import kotlin.random.Random

private val quiz by lazy { ModularQuizEngine(ModularSubnetEngine()) }
private fun written(topic: String) = BuiltInContent.questions.filter { it.topicId == topic && it.challengeType == ChallengeType.EXACT_INPUT }

/** The questions of a consultation: the same ones whenever the order is opened. */
internal fun questionsOf(topic: String, count: Int, level: Int, seed: Long): List<ChallengeQuestion> =
    written(topic).sortedBy { it.difficulty }.let { all -> if (level == 1) all.take(maxOf(count, all.size / 2 + 1)) else all }.shuffled(Random(seed)).take(count)

/** One question of each topic of the examination. They stay the same for a day: leaving the page is not another try. */
internal fun examQuestions(grade: Int, seed: Long): List<ChallengeQuestion> = Exam.topics(grade).mapIndexedNotNull { i, t -> written(t).randomOrNull(Random(seed + i)) }

// ---------- orders ----------

@Composable
internal fun OrdersPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    var isEmpty by rememberSaveable { mutableStateOf(false) }
    Pages(modifier, "game_orders") {
        item { Small(stringResource(R.string.game_orders_text), tone = Tone.PLAIN) }
        item { Push(stringResource(R.string.game_search, Life(firm.bank).searchChance(g.events)), Modifier.fillMaxWidth().testTag("game_search")) { firm.async { play { search(it) }?.let { t -> if (t.isDone) isEmpty = t.id == null } } } }
        if (isEmpty) item { Body(stringResource(R.string.game_search_empty), Modifier.testTag("game_search_empty"), Tone.SUB) }
        if (g.events.orders.isEmpty()) item { Body(stringResource(R.string.game_orders_none), tone = Tone.SUB) }
        items(g.events.orders.sortedByDescending { it.isTaken }, key = { it.id }) { o ->
            LinkRow(o.title, stringResource(R.string.game_order_left, o.client, Words.left(o.until - g.time)) + if (o.isTaken) ". " + stringResource(R.string.game_order_taken) else "", Words.money(o.pay), Tone.GOOD, Modifier.testTag("game_order_${o.id}")) { desk.go(Page.Kind.ORDER, o.id) }
        }
    }
}

@Composable
internal fun OrderPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    var done by rememberSaveable(desk.page.id) { mutableStateOf<Int?>(null) }
    val entry = g.events.log.firstOrNull { it.id == done }
    val o = g.events.orders.firstOrNull { it.id == desk.page.id }
    val plan = o?.let { firm.bank.plan(it.plan) }
    if (entry != null) return Pages(modifier, "game_order_done") {
        item { Title(Words.fill(g, entry.title)) }
        item { Panel(tone = Tone.GOOD) { Words.fill(g, entry.result).takeIf { it.isNotBlank() }?.let { Body(it) }; entry.traces.mapNotNull { t -> Words.of(g, t) }.forEach { Small(it, tone = Tone.GOOD) } } }
        item { Push(stringResource(R.string.game_back), Modifier.fillMaxWidth().testTag("game_order_back")) { desk.go(Page.Kind.ORDERS) } }
    }
    if (o == null || plan == null) return Pages(modifier, "game_order_gone") { item { Body(stringResource(R.string.game_order_gone)) } }
    val head: @Composable () -> Unit = {
        Panel {
            Title(o.title); Small(o.client); Body(o.text); Fact(stringResource(R.string.game_order_pay), Words.money(o.pay), Tone.GOOD); Fact(stringResource(R.string.game_order_hours), Words.hours(plan.hours.toDouble())); Small(stringResource(R.string.game_left, Words.left(o.until - g.time)))
        }
    }
    val exercise = Exercise.ofOrder(plan.exercise)
    fun pay() = firm.async { play { paid(it, o.id) }?.let { t -> if (t.isDone) done = t.id } }
    when {
        !o.isTaken -> Pages(modifier, "game_order_offer") {
            item { head() }
            item { Small(if (exercise != null) stringResource(R.string.game_order_fix_text) else stringResource(R.string.game_order_quiz_text, plan.questions), tone = Tone.PLAIN) }
            item { Buttons { Push(stringResource(R.string.game_order_take), Modifier.weight(1f).testTag("game_order_take")) { firm.launch { take(it, o.id) } }; Push(stringResource(R.string.game_order_refuse), Modifier.weight(1f), PushKind.QUIET) { firm.launch { drop(it, o.id) }; desk.go(Page.Kind.ORDERS) } } }
        }
        exercise != null -> Pages(modifier, "game_order_fix") {
            item { head() }
            if (o.tries > 0) item { Small(stringResource(R.string.game_order_tries, Words.money(Life(firm.bank).worth(o))), tone = Tone.WARN) }
            item { Push(stringResource(R.string.game_order_open), Modifier.fillMaxWidth().testTag("game_order_open")) { firm.async { practise(exercise, o.id) } } }
            item { DropOrder(firm, o) { desk.go(Page.Kind.ORDERS) } }
        }
        else -> {
            val questions = remember(o.id) { questionsOf(plan.topic, plan.questions, plan.level, if (o.seed != 0L) o.seed else o.id.toLong()) }
            Questions(
                modifier, questions, o.asked, showsAnswers = true, head = { head(); Fact(stringResource(R.string.game_answers_right), stringResource(R.string.game_of, o.right, plan.questions)) },
                onAnswer = { isRight -> firm.launch { answer(it, o.id, isRight) } }
            ) {
                item { Body(stringResource(R.string.game_answers_all, o.right, questions.size, Words.money(Life(firm.bank).worth(o)))) }
                item { Push(stringResource(R.string.game_order_hand_over), Modifier.fillMaxWidth().testTag("game_order_pay")) { pay() } }
            }
        }
    }
}

@Composable
private fun DropOrder(firm: Firm, o: Order, onLeave: () -> Unit) {
    var isSure by remember(o.id) { mutableStateOf(false) }
    Push(stringResource(if (isSure) R.string.game_order_drop_sure else R.string.game_order_refuse), Modifier.fillMaxWidth(), if (isSure) PushKind.BAD else PushKind.QUIET) { if (isSure) { firm.launch { drop(it, o.id) }; onLeave() } else isSure = true }
}

/** Questions one after another, each answered once. [asked] were answered before the page was opened; [finish] comes after the last. */
@Composable
private fun Questions(modifier: Modifier, questions: List<ChallengeQuestion>, asked: Int, showsAnswers: Boolean, head: @Composable () -> Unit, onAnswer: (Boolean) -> Unit, finish: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    // The question stays until the player has read why it was right or wrong.
    var shown by rememberSaveable(questions.firstOrNull()?.id) { mutableStateOf(asked) }
    var text by rememberSaveable(shown) { mutableStateOf("") }
    var isRight by rememberSaveable(shown) { mutableStateOf<Boolean?>(null) }
    val q = questions.getOrNull(shown)
    val check = {
        if (q != null && text.isNotBlank() && isRight == null) { val isGood = quiz.evaluateExactInput(text, q.expectedAnswers); if (showsAnswers) isRight = isGood else shown++; onAnswer(isGood) }
    }
    Pages(modifier.imePadding(), "game_questions") {
        item { head() }
        if (q == null) finish() else {
            item(key = "q") { Panel {
                Small(stringResource(R.string.game_question, shown + 1, questions.size)); Title(q.title); Body(q.scenario); q.cliOutput?.let { Text(it, style = skin.text(12).copy(fontFamily = FontFamily.Monospace)) }
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().testTag("game_answer"), readOnly = isRight != null, singleLine = true, label = { Text(q.inputHint.ifBlank { stringResource(R.string.game_answer) }) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { check() }))
            } }
            isRight?.let { ok -> item(key = "why") { Panel(Modifier.testTag("game_answer_why"), if (ok) Tone.GOOD else Tone.BAD) { Text(if (ok) stringResource(R.string.game_answer_right) else stringResource(R.string.game_answer_wrong, q.expectedAnswers.first()), style = skin.text(14, FontWeight.Bold)); Body(q.postMortem) } } }
            item(key = "send") { Push(stringResource(if (isRight == null) R.string.game_answer_check else R.string.game_answer_next), Modifier.fillMaxWidth().testTag("game_answer_send"), isEnabled = isRight != null || text.isNotBlank()) { if (isRight == null) check() else shown++ } }
        }
    }
}

// ---------- the examination ----------

@Composable
internal fun ExamPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    val grade = rememberSaveable { g.people.grade + 1 }
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf<Int?>(null) }
    var right by rememberSaveable { mutableStateOf(0) }
    val seed = rememberSaveable { g.city.seed + g.day * 31L + grade }
    if (grade > Exam.LAST) return Pages(modifier, "game_exam") { item { Body(stringResource(R.string.game_exam_last)) } }
    val questions = remember(seed) { examQuestions(grade, seed) }
    val r = result
    when {
        r != null -> Pages(modifier, "game_exam_result") {
            item { Panel(tone = if (r >= Exam.TO_PASS) Tone.GOOD else Tone.BAD) { Title(stringResource(if (r >= Exam.TO_PASS) R.string.game_exam_passed else R.string.game_exam_failed)); Body(stringResource(R.string.game_answers_right) + ": " + stringResource(R.string.game_of, r, questions.size)); if (r >= Exam.TO_PASS) Body(Words.grades[grade]) } }
            // Why it is so is told only here, or the page could be closed and opened again with the answers known.
            items(questions, key = { it.id }) { q -> Panel { Text(q.title, style = skin.text(14, FontWeight.Bold)); Body(q.expectedAnswers.first(), tone = Tone.ACCENT); Small(q.postMortem) } }
            item { Push(stringResource(R.string.game_back), Modifier.fillMaxWidth()) { desk.go(Page.Kind.LAB) } }
        }
        !isOpen -> Pages(modifier, "game_exam") {
            item { Panel { Title(Words.grades[grade]); Body(stringResource(R.string.game_exam_text, questions.size, Exam.TO_PASS)); Fact(stringResource(R.string.game_exam_price), Words.price(Exam.price(grade).toDouble())); Fact(stringResource(R.string.game_exam_time), Words.hours(2.0)) } }
            item { Push(stringResource(R.string.game_exam_begin), Modifier.fillMaxWidth().testTag("game_exam_begin"), isEnabled = Play.canSit(g)) { isOpen = true } }
            if (!Play.canSit(g)) item { Small(stringResource(R.string.game_exam_cannot), tone = Tone.WARN) }
        }
        else -> Questions(modifier, questions, 0, showsAnswers = false, head = { Title(Words.grades[grade]) }, onAnswer = { if (it) right++ }) {
            item { Body(stringResource(R.string.game_exam_all)) }
            item { Push(stringResource(R.string.game_exam_finish), Modifier.fillMaxWidth().testTag("game_exam_finish")) { firm.async { val n = right; if (play { Play.sat(it, n) }?.isDone == true) result = n } } }
        }
    }
}

// ---------- a talk ----------

/** A talk with an employee. The talk is held by the common [DialogController], what it changes is decided by the game. */
@Composable
internal fun TalkPage(firm: Firm, live: Live, desk: Desk, talk: DialogController, modifier: Modifier) {
    val g = live.game
    val who = desk.page.id
    val u by talk.ui.collectAsStateWithLifecycle()
    var isSending by remember { mutableStateOf(false) }
    val rules = remember { Advance(firm.bank) }
    val plan = remember(who, g.day) {
        val about = g.events.open.filter { it.worker == who }.mapNotNull { o -> Life(firm.bank).story(g.events, o.story)?.let { textOf(firm, g, o, "${it.title}. ${it.text}") } }.joinToString("\n")
        GameAi.talk(g, firm.bank, who, about)
    }
    if (plan == null || !isSending && !rules.canTalk(g, who)) return Pages(modifier, "game_talk_closed") { item { Body(stringResource(R.string.game_talk_tomorrow)) } }
    LaunchedEffect(who) { talk.join(plan) }
    // Until the talk is opened the controller may still hold one with somebody else.
    val run = u.run?.takeIf { it.plan.id == plan.id }
    val review = u.review
    if (run == null) return Pages(modifier, "game_talk_wait") { u.error?.let { item { Body(it, tone = Tone.BAD) } } }
    if (review == null) return Box(modifier.fillMaxSize()) { Column(Modifier.fillMaxSize()) { DialogTalk(run, u, talk, Modifier.weight(1f)) { Small(stringResource(R.string.game_talk_intro), Modifier.padding(8.dp), Tone.PLAIN) } } }
    Pages(modifier.imePadding(), "game_talk_result") {
        item { Title(stringResource(R.string.game_talk_marks)) }
        if (review.findings.isEmpty()) item { Body(stringResource(R.string.game_talk_no_marks), tone = Tone.SUB) }
        items(review.findings, key = { it.mark }) { f -> FindingCard(f, u.disputing, review.promise?.second) { talk.dispute(f, it) } }
        u.error?.let { e -> item { Small(e, tone = Tone.BAD) } }
        item { Push(stringResource(R.string.game_talk_accept), Modifier.fillMaxWidth().testTag("game_talk_accept"), isEnabled = !isSending && u.disputing == null) {
            isSending = true
            val t = review.toTalk(run)
            firm.async { play { now -> talked(now, who, t.mood, t.promise?.let { (kind, text) -> Promise(who, text, kind.name, now.time + 3 * Clock.DAY) }, t.isSecretTold) }; talk.close(); desk.go(Page.Kind.WORKER, who) }
        } }
    }
}

@Composable
private fun FindingCard(f: TalkFinding, disputing: Talk.Mark?, promise: String?, onDispute: (String) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    Panel(Modifier.testTag("game_mark_${f.mark.name}"), if (f.mark.trust > 0) Tone.GOOD else Tone.BAD) {
        Text(Words.marks[f.mark.ordinal], style = skin.text(14, FontWeight.Bold)); Body("«${f.quote}»"); if (f.mark == Talk.Mark.PROMISED) promise?.let { Small(stringResource(R.string.game_talk_promise, it)) }
        val verdict = f.verdict
        when {
            verdict != null -> Small(stringResource(if (verdict.stands) R.string.game_talk_stands else R.string.game_talk_removed, verdict.comment))
            disputing == f.mark -> Small(stringResource(R.string.game_talk_disputing))
            isOpen -> { OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().testTag("game_dispute_input"), placeholder = { Text(stringResource(R.string.game_talk_dispute_hint)) }); Push(stringResource(R.string.game_talk_dispute_send), Modifier.testTag("game_dispute_send"), PushKind.QUIET, words.isNotBlank() && disputing == null) { onDispute(words) } }
            else -> Push(stringResource(R.string.game_talk_dispute), kind = PushKind.QUIET) { isOpen = true }
        }
    }
}

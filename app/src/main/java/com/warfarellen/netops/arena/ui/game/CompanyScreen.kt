package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.conductor.Advance
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Turn
import com.warfarellen.netops.arena.game.conductor.Run
import com.warfarellen.netops.arena.game.conductor.What
import com.warfarellen.netops.arena.game.conductor.Window
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.economy.Entry
import com.warfarellen.netops.arena.game.economy.Ledger
import com.warfarellen.netops.arena.game.events.Life
import com.warfarellen.netops.arena.game.events.Open
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.people.Exam
import com.warfarellen.netops.arena.game.people.Recipe
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.people.Worker
import com.warfarellen.netops.arena.ui.duel.DialogController

/** What the pages of the company need from outside the game. */
internal class CompanyLinks(val talk: DialogController, val hasAi: Boolean, val onOpenMode: (String) -> Unit, val style: GameStyle, val onStyle: (GameStyle) -> Unit, val onOpenAiSettings: () -> Unit)

/** The tab "Company": today's money, what waits for the player, people, and the ways to everything else. */
@Composable
internal fun CompanyTab(firm: Firm, live: Live, desk: Desk, links: CompanyLinks, modifier: Modifier = Modifier) {
    when (desk.page.kind) {
        Page.Kind.HOME -> HomePage(firm, live, desk, modifier)
        Page.Kind.EVENT -> EventPage(firm, live, desk, modifier)
        Page.Kind.ORDERS -> OrdersPage(firm, live, desk, modifier)
        Page.Kind.ORDER -> OrderPage(firm, live, desk, modifier)
        Page.Kind.PEOPLE -> PeoplePage(firm, live, desk, modifier)
        Page.Kind.WORKER -> WorkerPage(firm, live, desk, links, modifier)
        Page.Kind.TALK -> TalkPage(firm, live, desk, links.talk, modifier)
        Page.Kind.LAB -> LabPage(firm, live, desk, modifier)
        Page.Kind.EXAM -> ExamPage(firm, live, desk, modifier)
        Page.Kind.MONEY -> MoneyPage(firm, live, modifier)
        Page.Kind.CLIENTS -> ClientsPage(firm, live, desk, modifier)
        Page.Kind.LOG -> LogPage(live, modifier)
        Page.Kind.BENCH -> BenchPage(firm, live, desk, modifier)
        Page.Kind.DAY -> DayPage(firm, live, desk, modifier)
        Page.Kind.SETTINGS -> SettingsPage(firm, live, links, modifier)
    }
}

internal fun titleOf(p: Page): Int = when (p.kind) {
    Page.Kind.HOME -> R.string.game_tab_company; Page.Kind.EVENT -> R.string.game_page_event; Page.Kind.ORDERS, Page.Kind.ORDER -> R.string.game_page_orders; Page.Kind.PEOPLE, Page.Kind.WORKER -> R.string.game_page_people; Page.Kind.TALK -> R.string.game_page_talk
    Page.Kind.LAB -> R.string.game_page_lab; Page.Kind.EXAM -> R.string.game_page_exam; Page.Kind.MONEY -> R.string.game_page_money; Page.Kind.CLIENTS -> R.string.game_page_clients; Page.Kind.LOG -> R.string.game_page_log; Page.Kind.BENCH -> R.string.game_page_bench; Page.Kind.DAY -> R.string.game_page_day; Page.Kind.SETTINGS -> R.string.game_page_settings
}

@Composable
internal fun Pages(modifier: Modifier = Modifier, tag: String, content: LazyListScope.() -> Unit) = LazyColumn(modifier.fillMaxSize().testTag(tag), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** The words of an event with its people and places in them. */
internal fun textOf(firm: Firm, g: Game, o: Open, raw: String): String = Words.fill(g, Life(firm.bank).text(raw, o, Window(g, firm.bank)))

// ---------- the first page ----------

@Composable
private fun HomePage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    val life = Life(firm.bank)
    val loads = Look.loads(g)
    Pages(modifier, "game_company") {
        item { Panel(Modifier.testTag("game_today"), onClick = { desk.go(Page.Kind.MONEY) }) {
            val rate = live.left
            Fact(stringResource(R.string.game_today_now), Words.signed(rate), if (rate >= 0) Tone.GOOD else Tone.BAD); ProfitBar(live.income, live.income - rate)
            Small(stringResource(R.string.game_fame_line, g.events.fame, g.economy.subscribers, g.economy.clients.count { it.isBusiness }))
        } }
        val waits = g.events.open.isNotEmpty() || g.events.promises.isNotEmpty() || g.events.orders.any { it.isTaken } || g.people.candidates.isNotEmpty() || Exam.isReady(g.people)
        if (waits) item { Title(stringResource(R.string.game_waits_for_you)) }
        items(g.events.open, key = { "e${it.id}" }) { o ->
            val x = life.story(g.events, o.story)
            LinkRow(textOf(firm, g, o, x?.title.orEmpty()), stringResource(R.string.game_left, Words.left(o.until - g.time)), if (x?.isUrgent == true) "!" else null, Tone.BAD, Modifier.testTag("game_event_${o.id}")) { desk.go(Page.Kind.EVENT, o.id) }
        }
        items(g.events.orders.filter { it.isTaken }, key = { "o${it.id}" }) { o -> LinkRow(o.title, stringResource(R.string.game_order_left, o.client, Words.left(o.until - g.time)), Words.money(o.pay), Tone.GOOD) { desk.go(Page.Kind.ORDER, o.id) } }
        items(g.events.promises, key = { "p${it.worker}${it.due}${it.text}" }) { p ->
            val (money, hours) = Advance.promise(p.kind)
            Panel { Body(stringResource(R.string.game_promise, g.people.worker(p.worker)?.let { Words.face(it.face) }.orEmpty(), p.text)); Small(stringResource(R.string.game_left, Words.left(p.due - g.time))); Push(stringResource(R.string.game_keep, if (money > 0) Words.price(money.toDouble()) else Words.hours(hours)), Modifier.fillMaxWidth(), PushKind.QUIET) { firm.launch { keep(it, p) } } }
        }
        if (g.people.candidates.isNotEmpty()) item { LinkRow(stringResource(R.string.game_candidates, g.people.candidates.size), g.people.candidates.joinToString(", ") { Words.face(it.face) }) { desk.go(Page.Kind.PEOPLE) } }
        if (Exam.isReady(g.people)) item { LinkRow(stringResource(R.string.game_exam_ready), Words.grades[g.people.grade + 1]) { desk.go(Page.Kind.EXAM) } }
        item { Title(stringResource(R.string.game_departments)) }
        item { Panel(Modifier.testTag("game_departments"), onClick = { desk.go(Page.Kind.PEOPLE) }) {
            Dept.entries.forEach { d -> val v = loads[d] ?: 0.0; Fact(Words.of(d), g.people.of(d).size.let { n -> if (n == 0) stringResource(R.string.game_only_you) else stringResource(R.string.game_people_n, n) } + ", " + Words.percent(v), toneOf(v)); Gauge(v) }
            Small(stringResource(R.string.game_your_hours, Words.hours(g.people.hours)))
        } }
        item { LinkRow(stringResource(R.string.game_page_orders), stringResource(R.string.game_orders_sub), if (g.events.orders.isEmpty()) null else "${g.events.orders.size}", modifier = Modifier.testTag("game_go_orders")) { desk.go(Page.Kind.ORDERS) } }
        item { LinkRow(stringResource(R.string.game_page_clients), stringResource(R.string.game_clients_sub), "${g.economy.clients.size}", modifier = Modifier.testTag("game_go_clients")) { desk.go(Page.Kind.CLIENTS) } }
        item { LinkRow(stringResource(R.string.game_page_people), stringResource(R.string.game_people_sub), "${g.people.workers.size}", modifier = Modifier.testTag("game_go_people")) { desk.go(Page.Kind.PEOPLE) } }
        item { LinkRow(stringResource(R.string.game_page_lab), g.people.lab?.let { stringResource(R.string.game_lab_now, Words.of(it.tech), Words.percent(1 - it.left / it.total)) } ?: stringResource(R.string.game_lab_sub), stringResource(R.string.game_of, g.people.techs.size, Tech.entries.size), modifier = Modifier.testTag("game_go_lab")) { desk.go(Page.Kind.LAB) } }
        item { LinkRow(stringResource(R.string.game_page_money), stringResource(R.string.game_money_sub), Words.price(g.economy.tariff), modifier = Modifier.testTag("game_go_money")) { desk.go(Page.Kind.MONEY) } }
        item { LinkRow(stringResource(R.string.game_page_log), stringResource(R.string.game_log_sub), modifier = Modifier.testTag("game_go_log")) { desk.go(Page.Kind.LOG) } }
        item { LinkRow(stringResource(R.string.game_page_settings), stringResource(R.string.game_settings_sub), modifier = Modifier.testTag("game_go_settings")) { desk.go(Page.Kind.SETTINGS) } }
    }
}

/** What comes in and what goes out, one over another. */
@Composable
private fun ProfitBar(income: Double, costs: Double) {
    val s = skin; val most = maxOf(income, costs, 1.0)
    Canvas(Modifier.fillMaxWidth().heightExact(22f)) { val h = 9 * density; gauge(Offset.Zero, Size(size.width, h), income / most, s.good, s); gauge(Offset(0f, 12 * density), Size(size.width, h), costs / most, s.bad, s) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Small(stringResource(R.string.game_income, Words.money(income)), tone = Tone.GOOD); Small(stringResource(R.string.game_costs, Words.money(costs)), tone = Tone.BAD) }
}

// ---------- events ----------

@Composable
private fun EventPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    val life = Life(firm.bank)
    var done by rememberSaveable(desk.page.id) { mutableStateOf<Int?>(null) }
    val o = g.events.open.firstOrNull { it.id == desk.page.id }
    val x = o?.let { life.story(g.events, it.story) }
    Pages(modifier, "game_event") {
        val entry = g.events.log.firstOrNull { it.id == done }
        if (entry != null) {
            item { Title(Words.fill(g, entry.title)) }
            if (entry.choice.isNotBlank()) item { Small(Words.fill(g, entry.choice)) }
            item { Panel { Body(Words.fill(g, entry.result)); entry.traces.mapNotNull { t -> Words.of(g, t)?.let { it to t.by } }.forEach { (t, by) -> Small(t, tone = if (by > 0) Tone.GOOD else if (by < 0) Tone.BAD else Tone.PLAIN) } } }
            item { Push(stringResource(R.string.game_back), Modifier.fillMaxWidth().testTag("game_event_back")) { desk.go(Page.Kind.HOME) } }
        } else if (o == null || x == null) item { Body(stringResource(R.string.game_event_gone)); }
        else {
            val scene = Window(g, firm.bank)
            item { Title(textOf(firm, g, o, x.title)) }
            item { Panel(tone = if (x.isUrgent) Tone.BAD else null) { Body(textOf(firm, g, o, x.text)); Small(stringResource(R.string.game_left, Words.left(o.until - g.time))) } }
            val cable = g.scheme.cables.firstOrNull { it.id == o.fault }; val item = g.plant.item(o.fault)
            if (cable != null || item != null) item { Push(stringResource(R.string.game_show_fault), Modifier.fillMaxWidth(), PushKind.QUIET) { if (cable != null) desk.showOnCanvas(Pick(Pick.Kind.CABLE, cable.id)) else item?.room?.let { desk.openRoom(g, it); desk.pick = Pick(Pick.Kind.ITEM, item.id) } } }
            o.worker?.let { w -> item { LinkRow(stringResource(R.string.game_talk_with, g.people.worker(w)?.let { Words.face(it.face) }.orEmpty())) { desk.go(Page.Kind.WORKER, w) } } }
            items(x.choices.size) { i ->
                val c = x.choices[i]
                val lack = life.missing(c, scene)
                Panel(Modifier.testTag("game_choice_$i"), onClick = if (lack == null) ({ firm.async { play { decide(it, o.id, i) }?.let { t -> if (t.isDone) done = t.id ?: t.game.events.log.lastOrNull()?.id } } }) else null) {
                    Text(textOf(firm, g, o, c.text), style = skin.text(15, FontWeight.Bold, if (lack == null) skin.ink else skin.sub))
                    val price = listOfNotNull(if (c.hours > 0) Words.hours(c.hours.toDouble()) else null, if (c.money > 0) Words.price(c.money.toDouble()) else null, life.chance(c, scene).takeIf { it < 100 }?.let { stringResource(R.string.game_chance, it) })
                    if (price.isNotEmpty()) Small(price.joinToString(", "))
                    if (lack != null) Small(when (lack) { "hours" -> stringResource(R.string.game_lack_hours); "money" -> stringResource(R.string.game_lack_money); else -> stringResource(R.string.game_lack_skill) }, tone = Tone.WARN)
                }
            }
        }
    }
}

// ---------- people ----------

@Composable
private fun PeoplePage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    val loads = Look.loads(g)
    Pages(modifier, "game_people") {
        item { Small(stringResource(R.string.game_your_hours, Words.hours(g.people.hours)), tone = Tone.PLAIN) }
        if (g.people.candidates.isNotEmpty()) item { Title(stringResource(R.string.game_candidates, g.people.candidates.size)) }
        items(g.people.candidates, key = { "c${it.face}" }) { c ->
            Panel(tone = Tone.ACCENT, modifier = Modifier.testTag("game_candidate_${c.face}")) {
                Fact(Words.face(c.face), stringResource(R.string.game_salary, Words.price(c.salary.toDouble())), Tone.ACCENT); Small(Words.role(c.face)); Fact(Words.of(c.dept), stringResource(R.string.game_skill, c.skill)); Small(stringResource(R.string.game_left, Words.left(c.until - g.time)))
                Buttons { Push(stringResource(R.string.game_hire), Modifier.weight(1f).testTag("game_hire_${c.face}")) { firm.launch { Play.hire(it, c.face) } }; Push(stringResource(R.string.game_refuse), Modifier.weight(1f), PushKind.QUIET) { firm.launch { Play.refuse(it, c.face) } } }
            }
        }
        if (g.people.works.isNotEmpty()) item { Title(stringResource(R.string.game_works)) }
        items(g.people.works, key = { "w${it.id}" }) { w ->
            Panel {
                Fact(Words.of(w.kind), if (w.worker == null) Words.hours(w.hours) else Words.left(w.doneAt - g.time)); Small(g.city.building(w.building)?.let(Words::of).orEmpty() + ". " + when (w.worker) { null -> stringResource(R.string.game_work_waits); 0 -> stringResource(R.string.game_you); else -> g.people.worker(w.worker)?.let { Words.face(it.face) }.orEmpty() })
                if (w.worker == null && !g.people.isOwnerBusy) Push(stringResource(R.string.game_take_over), Modifier.fillMaxWidth(), PushKind.QUIET) { firm.launch { Play.takeOver(it, w.id) } }
            }
        }
        items(Dept.entries.toList(), key = { "d${it.name}" }) { d ->
            Panel(Modifier.testTag("game_dept_${d.name}")) {
                val v = loads[d] ?: 0.0
                Fact(Words.of(d), Words.percent(v), toneOf(v)); Gauge(v); Small(Words.about(d)); if (v > 1) Small(stringResource(R.string.game_overloaded), tone = Tone.BAD)
                g.people.of(d).forEach { w -> LinkRow(Words.face(w.face), stringResource(R.string.game_worker_line, w.skill, w.mood), if (w.isHead) stringResource(R.string.game_head) else null, if (w.mood < 35) Tone.BAD else Tone.SUB) { desk.go(Page.Kind.WORKER, w.id) } }
                Push(stringResource(R.string.game_recruit, Words.price(Play.AD.toDouble())), Modifier.fillMaxWidth().testTag("game_recruit_${d.name}"), PushKind.QUIET) { firm.launch { Play.recruit(it, d) } }
            }
        }
    }
}

@Composable
private fun WorkerPage(firm: Firm, live: Live, desk: Desk, links: CompanyLinks, modifier: Modifier) {
    val g = live.game
    val w: Worker = g.people.worker(desk.page.id) ?: return Body(stringResource(R.string.game_worker_gone), modifier)
    val canTalk = Advance(firm.bank).canTalk(g, w.id)
    var isLeaving by remember(w.id) { mutableStateOf(false) }
    Pages(modifier, "game_worker") {
        item { Panel {
            Title(Words.face(w.face)); Small(Words.role(w.face)); Fact(Words.of(w.dept), if (w.isHead) stringResource(R.string.game_head) else ""); Fact(stringResource(R.string.game_skill_name), "${w.skill}"); Gauge(w.skill / 100.0, tone = Tone.ACCENT); Fact(stringResource(R.string.game_mood), "${w.mood}", if (w.mood < 35) Tone.BAD else Tone.GOOD); Gauge(w.mood / 100.0, tone = if (w.mood < 35) Tone.BAD else if (w.mood < 55) Tone.WARN else Tone.GOOD)
            Fact(stringResource(R.string.game_salary_name), stringResource(R.string.game_salary, Words.price(w.salary.toDouble()))); if (w.isOpen) Body(Window(g, firm.bank).people.firstOrNull { it.id == w.id }?.secret.orEmpty(), tone = Tone.ACCENT)
        } }
        item { Push(stringResource(if (!links.hasAi) R.string.game_talk_needs_ai else if (canTalk) R.string.game_talk else R.string.game_talk_tomorrow), Modifier.fillMaxWidth().testTag("game_talk"), isEnabled = canTalk || !links.hasAi) { if (links.hasAi) desk.go(Page.Kind.TALK, w.id) else links.onOpenAiSettings() } }
        item { Buttons {
            Push(stringResource(R.string.game_raise_salary), Modifier.weight(1f), PushKind.QUIET) { firm.launch { Play.raiseSalary(it, w.id) } }
            if (!w.isHead) Push(stringResource(R.string.game_make_head), Modifier.weight(1f), PushKind.QUIET, Staff.canLead(g.people, w.id)) { firm.launch { Play.lead(it, w.id) } }
        } }
        if (!w.isHead) item { Small(stringResource(R.string.game_head_text)) }
        item { Small(stringResource(R.string.game_transfer)); Flow { Dept.entries.forEach { d -> Pill(Words.of(d), d == w.dept) { if (d != w.dept) firm.launch { Play.transfer(it, w.id, d) } } } } }
        item {
            if (!isLeaving) Push(stringResource(R.string.game_dismiss), Modifier.fillMaxWidth(), PushKind.QUIET) { isLeaving = true }
            else Push(stringResource(R.string.game_dismiss_sure, Words.price(w.salary * 2.0)), Modifier.fillMaxWidth(), PushKind.BAD) { firm.launch { Play.dismiss(it, w.id) }; desk.go(Page.Kind.PEOPLE) }
        }
    }
}

// ---------- technologies ----------

@Composable
private fun LabPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    Pages(modifier, "game_lab") {
        g.people.lab?.let { l -> item { Panel(tone = Tone.ACCENT) { Fact(Words.of(l.tech), Words.percent(1 - l.left / l.total), Tone.ACCENT); Gauge(1 - l.left / l.total, tone = Tone.ACCENT); Small(stringResource(R.string.game_lab_who, if (l.worker == 0) stringResource(R.string.game_you) else g.people.worker(l.worker)?.let { Words.face(it.face) }.orEmpty())) } } }
        item { LinkRow(stringResource(R.string.game_page_bench), stringResource(R.string.game_bench_sub), stringResource(R.string.game_of, g.learning.passed.count { !it.isOrder }, Exercise.lessons.size), modifier = Modifier.testTag("game_go_bench")) { desk.go(Page.Kind.BENCH) } }
        item { Panel {
            Fact(stringResource(R.string.game_grade), Words.grades[g.people.grade], Tone.ACCENT); val next = g.people.grade + 1
            if (next <= Exam.LAST) { Small(stringResource(R.string.game_exam_needs, Words.grades[next], Exam.total(g.people), Exam.needs(next))); Push(stringResource(R.string.game_exam_sit, Words.price(Exam.price(next).toDouble())), Modifier.fillMaxWidth().testTag("game_exam_open"), PushKind.QUIET, Play.canSit(g)) { desk.go(Page.Kind.EXAM) } }
            Field.entries.forEach { f -> Fact(Words.of(f), "${g.people.level(f)}"); Gauge(g.people.level(f) / 40.0, tone = Tone.ACCENT) }
        } }
        items(Tech.entries.sortedBy { t -> if (t in g.people.techs) 2 else if (Staff.lacks(g.people, t, Play.shelfNames(g)).all { it == Staff.Lacks.BUSY }) 0 else 1 }, key = { it.name }) { t ->
            val r = Recipe.of(t); val isKnown = t in g.people.techs
            val lacks = Staff.lacks(g.people, t, Play.shelfNames(g))
            Panel(Modifier.testTag("game_tech_${t.name}"), if (isKnown) Tone.GOOD else null) {
                Fact(Words.of(t), if (isKnown) "✓" else Words.price(r.price.toDouble()), if (isKnown) Tone.GOOD else Tone.ACCENT); Small(Words.about(t))
                if (!isKnown && g.people.lab?.tech != t) {
                    Small(stringResource(R.string.game_days, Words.hours(r.days * 8)))
                    Small((if (g.people.level(r.field) >= r.level) "✓ " else "✗ ") + stringResource(R.string.game_tech_field, Words.of(r.field), g.people.level(r.field), r.level), tone = if (g.people.level(r.field) >= r.level) Tone.GOOD else Tone.WARN)
                    r.after?.let { a -> Small((if (a in g.people.techs) "✓ " else "✗ ") + Words.of(a), tone = if (a in g.people.techs) Tone.GOOD else Tone.WARN) }
                    r.gear?.let { n -> val ok = n in Play.shelfNames(g); Small((if (ok) "✓ " else "✗ ") + stringResource(R.string.game_tech_gear, Words.of(com.warfarellen.netops.arena.game.plant.Gear.valueOf(n))), tone = if (ok) Tone.GOOD else Tone.WARN) }
                }
                if (!isKnown) Buttons {
                    Exercise.of(t)?.let { e -> if (e !in g.learning.passed) Push(stringResource(R.string.game_try), Modifier.weight(1f).testTag("game_try_${t.name}"), PushKind.QUIET) { firm.async { practise(e) } } }
                    if (g.people.lab?.tech != t) Push(stringResource(R.string.game_study), Modifier.weight(1f).testTag("game_study_${t.name}"), isEnabled = lacks.isEmpty()) { firm.launch { Play.study(it, t) } }
                }
            }
        }
    }
}

@Composable
private fun BenchPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    Pages(modifier, "game_bench") {
        item { Small(stringResource(R.string.game_bench_text), tone = Tone.PLAIN) }
        items(Exercise.lessons, key = { it.name }) { e -> LinkRow(Words.exercises[e.ordinal], e.tech?.let { stringResource(R.string.game_bench_tech, Words.of(it)) }, if (e in g.learning.passed) "✓" else null, Tone.GOOD, Modifier.testTag("game_lesson_${e.name}")) { firm.async { practise(e) } } }
    }
}

// ---------- money ----------

@Composable
private fun MoneyPage(firm: Firm, live: Live, modifier: Modifier) {
    val g = live.game; val e = g.economy; val s = skin
    val rate = Ledger.rate(e, live.look.facts)
    Pages(modifier, "game_money") {
        item { Panel {
            var tariff by rememberSaveable(e.tariff) { mutableStateOf(e.tariff.toFloat()) }
            val v = (tariff * 2).toInt() / 2.0
            Title(stringResource(R.string.game_tariff)); Fact(stringResource(R.string.game_tariff_yours), Words.price(v), Tone.ACCENT); Slider(tariff, { tariff = it }, Modifier.testTag("game_tariff"), onValueChangeFinished = { firm.launch { Play.tariff(it, v) } }, valueRange = 3f..14f)
            Fact(stringResource(R.string.game_tariff_rival), Words.price(g.city.rival.tariff)); val n = Ledger.outlook(e, live.look.facts, v); Fact(stringResource(R.string.game_tariff_outlook), stringResource(R.string.game_tariff_result, n, Words.money(n * v)))
        } }
        item { Panel(Modifier.testTag("game_waterfall")) {
            Title(stringResource(R.string.game_money_day)); Small(stringResource(R.string.game_money_day_text))
            val lines = (rate + (Entry.OPERATORS to -g.peering.deals.sumOf { it.bill }) + (Entry.TAX to -rate.filterKeys { it == Entry.HOMES || it == Entry.BUSINESS }.values.sum() * Ledger.TAX)).filterValues { kotlin.math.abs(it) >= 0.05 }.toSortedMap()
            val wear = live.look.facts.wear
            // The way goes below zero when a company loses money, so the scale holds both sides.
            val stops = lines.values.runningFold(0.0) { a, b -> a + b }.let { it + (it.last() - wear) }
            val low = stops.min(); val high = maxOf(stops.max(), low + 1)
            var at = 0.0
            lines.forEach { (x, v) -> val from = at; at += v; Waterfall(Words.entries[x.ordinal], v, from, at, low, high) }
            if (wear >= 0.05) { Waterfall(stringResource(R.string.game_wear), -wear, at, at - wear, low, high); at -= wear }
            Fact(stringResource(R.string.game_left_over), Words.signed(at), if (at >= 0) Tone.GOOD else Tone.BAD)
        } }
        if (e.today.isNotEmpty()) item { Panel { Title(stringResource(R.string.game_money_today)); e.today.toSortedMap().forEach { (x, v) -> if (kotlin.math.abs(v) >= 0.5) Fact(Words.entries[x.ordinal], Words.signed(v), if (v > 0) Tone.GOOD else Tone.PLAIN) } } }
        item { Panel {
            val limit = Ledger.creditLimit(e)
            Title(stringResource(R.string.game_credit)); Fact(stringResource(R.string.game_loan), Words.money(e.loan)); Fact(stringResource(R.string.game_credit_more), Words.money(limit)); Small(stringResource(R.string.game_credit_text, "%.1f".format(Ledger.INTEREST * 100)))
            Buttons { listOf(100.0, 300.0, 1000.0).filter { it <= limit }.forEach { v -> Push("+" + Words.number(v), Modifier.weight(1f).testTag("game_borrow_${v.toInt()}"), PushKind.QUIET) { firm.launch { Play.borrow(it, v) } } } }
            if (e.loan > 0) Push(stringResource(R.string.game_repay, Words.price(minOf(e.loan, e.money).coerceAtLeast(0.0).let { kotlin.math.ceil(it) })), Modifier.fillMaxWidth(), PushKind.QUIET, e.money > 0) { firm.launch { Play.repay(it, minOf(it.economy.loan, it.economy.money)) } }
        } }
        if (e.history.isNotEmpty()) item { Panel {
            Title(stringResource(R.string.game_history)); val last = e.history.takeLast(14); val most = last.maxOf { kotlin.math.abs(it.profit) }.coerceAtLeast(1.0)
            Canvas(Modifier.fillMaxWidth().heightExact(90f)) { val w = size.width / 14; val mid = size.height / 2; drawLine(s.line, Offset(0f, mid), Offset(size.width, mid), density); last.forEachIndexed { i, d -> val h = (d.profit / most * (mid - 4)).toFloat(); drawRect(if (h >= 0) s.good else s.bad, Offset(i * w + 3, if (h >= 0) mid - h else mid), Size(w - 6, kotlin.math.abs(h))) } }
            last.takeLast(5).reversed().forEach { d -> Fact(stringResource(R.string.game_day, d.day), Words.signed(d.profit), if (d.profit >= 0) Tone.GOOD else Tone.BAD) }
        } }
    }
}

/** One step of the way from income to what is left. */
@Composable
private fun Waterfall(name: String, value: Double, from: Double, to: Double, low: Double, high: Double) {
    val s = skin
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Small(name, Modifier.weight(0.34f), Tone.PLAIN)
        Canvas(Modifier.weight(0.4f).heightExact(14f)) { val at = { v: Double -> ((v - low) / (high - low)).toFloat() }; val a = at(minOf(from, to)); val b = at(maxOf(from, to)); drawRect(if (s.isDraft) s.bar else s.grid, size = size); drawRect(if (value >= 0) s.good else s.bad, Offset(a * size.width, 0f), Size(((b - a) * size.width).coerceAtLeast(2f), size.height)); if (low < 0) drawLine(s.ink, Offset(at(0.0) * size.width, 0f), Offset(at(0.0) * size.width, size.height), density) }
        Text(Words.signed(value), Modifier.weight(0.26f), style = s.text(12, FontWeight.Bold), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

// ---------- clients, the log, the day ----------

@Composable
private fun ClientsPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    var leaving by remember { mutableStateOf<Int?>(null) }
    Pages(modifier, "game_clients") {
        item { Push(stringResource(R.string.game_who), Modifier.fillMaxWidth()) { desk.sheet = Sheet.Who } }
        items(g.economy.clients, key = { it.building }) { c ->
            val b = g.city.building(c.building) ?: return@items
            Panel {
                val q = live.look.quality(b.id)
                Fact(Words.of(b), if (c.isBusiness) Words.money(c.fee) else stringResource(R.string.game_of, c.people, b.seats), Tone.ACCENT); Fact(stringResource(R.string.game_quality), Words.percent(q), if (q > 0.93) Tone.GOOD else if (q > 0.7) Tone.WARN else Tone.BAD); Fact(stringResource(R.string.game_content), Words.percent(c.mood), if (c.mood > 0.7) Tone.GOOD else if (c.mood > 0.4) Tone.WARN else Tone.BAD)
                Look.terms(g, b, live.look).filter { !it.second }.forEach { (t, _) -> Small("✗ " + Words.terms[t.ordinal], tone = Tone.WARN) }
                Buttons {
                    Push(stringResource(R.string.game_open_inside), Modifier.weight(1f), PushKind.QUIET) { desk.tab = Tab.PHYSICS; desk.building = b.id; desk.room = null }
                    Push(stringResource(if (leaving == b.id) R.string.game_leave_sure else R.string.game_leave_client), Modifier.weight(1f), if (leaving == b.id) PushKind.BAD else PushKind.QUIET) { if (leaving == b.id) { leaving = null; firm.launch { Play.leave(it, b.id) } } else leaving = b.id }
                }
            }
        }
    }
}

@Composable
private fun LogPage(live: Live, modifier: Modifier) {
    val g = live.game
    Pages(modifier, "game_log") {
        if (g.events.log.isEmpty()) item { Body(stringResource(R.string.game_log_empty), tone = Tone.SUB) }
        items(g.events.log.reversed(), key = { it.id }) { x -> Panel {
            Small("${Words.entryKinds[x.kind.ordinal]}, ${Words.moment(x.at)}"); Text(Words.fill(g, x.title), style = skin.text(14, FontWeight.Bold)); if (x.choice.isNotBlank()) Small(Words.fill(g, x.choice), tone = Tone.PLAIN); if (x.result.isNotBlank()) Body(Words.fill(g, x.result))
            x.traces.mapNotNull { Words.of(g, it) }.joinToString(", ").takeIf { it.isNotEmpty() }?.let { Small(it, tone = Tone.ACCENT) }
            x.cause?.let { c -> g.events.log.firstOrNull { it.id == c } }?.let { c -> Small(stringResource(R.string.game_log_cause, Words.fill(g, c.title))) }
        } }
    }
}

/** The day so far, and what the network would do in the evening, after growth or without its weakest cable. */
@Composable
private fun DayPage(firm: Firm, live: Live, desk: Desk, modifier: Modifier) {
    val g = live.game
    var what by rememberSaveable { mutableStateOf<What?>(null) }
    val weak = remember(g.scheme, g.peering.deals.size, what) { if (what == What.BREAK) Run.weakest(g) else null }
    val look = remember(g.scheme, what, weak) { what?.let { Run.of(g, it, weak) } }
    Pages(modifier, "game_day") {
        item { Panel { Title(stringResource(R.string.game_day_clock, g.day, Words.clock(g.time + firm.clock() - g.wall))); Body(stringResource(if (Clock.isPeak(g.time)) R.string.game_day_peak else R.string.game_day_text)); Fact(stringResource(R.string.game_money_today), Words.signed(g.economy.today.filterKeys { it != Entry.PURCHASES }.values.sum())); Fact(stringResource(R.string.game_your_hours_left), Words.hours(g.people.hours)) } }
        item { Title(stringResource(R.string.game_run)); Small(stringResource(R.string.game_run_text), tone = Tone.PLAIN) }
        item { Flow { What.entries.forEach { w -> Pill(stringResource(listOf(R.string.game_run_evening, R.string.game_run_growth, R.string.game_run_break)[w.ordinal]), what == w, Modifier.testTag("game_run_${w.name}")) { what = if (what == w) null else w } } } }
        if (look != null) {
            if (what == What.BREAK) item { Body(if (weak == null) stringResource(R.string.game_run_nothing) else stringResource(R.string.game_run_without, g.scheme.cables.firstOrNull { it.id == weak }?.let { c -> "${BlockWords.via(live, c.a)} — ${BlockWords.via(live, c.b)}" } ?: BlockWords.via(live, weak))) }
            item { Panel(Modifier.testTag("game_run_result"), if (look.report.quality > 0.93) Tone.GOOD else if (look.report.quality > 0.7) Tone.WARN else Tone.BAD) {
                Fact(stringResource(R.string.game_quality), Words.percent(look.report.quality), if (look.report.quality > 0.93) Tone.GOOD else Tone.BAD); Gauge(look.report.quality, tone = if (look.report.quality > 0.93) Tone.GOOD else if (look.report.quality > 0.7) Tone.WARN else Tone.BAD)
                if (look.troubles.isEmpty()) Body(stringResource(R.string.game_run_fine), tone = Tone.GOOD)
                look.troubles.take(4).forEach { t -> val (a, b) = BlockWords.of(live, t); Column { Body(a, tone = Tone.WARN); Small(b) } }
                look.report.ports.maxByOrNull { it.value.load }?.takeIf { it.value.load > 0.7 }?.let { (key, p) -> g.scheme.cables.firstOrNull { it.id == key.second }?.let { c -> Small(stringResource(R.string.game_run_port, "${BlockWords.via(live, c.a)} — ${BlockWords.via(live, c.b)}", Words.percent(p.load))) } }
            } }
        }
    }
}

@Composable
private fun SettingsPage(firm: Firm, live: Live, links: CompanyLinks, modifier: Modifier) {
    val g = live.game
    var isNew by remember { mutableStateOf(false) }
    Pages(modifier, "game_settings") {
        item { Panel { Title(stringResource(R.string.game_style)); Flow { GameStyle.entries.forEach { x -> Pill(stringResource(listOf(R.string.game_style_auto, R.string.game_style_draft, R.string.game_style_light)[x.ordinal]), links.style == x, Modifier.testTag("game_style_${x.name}")) { links.onStyle(x) } } } } }
        item { Panel {
            var share by rememberSaveable(g.events.aiShare) { mutableStateOf(g.events.aiShare.toFloat()) }
            Title(stringResource(R.string.game_ai_share)); Fact(stringResource(R.string.game_ai_share_now), "${(share / 10).toInt() * 10}%", Tone.ACCENT); Slider(share, { share = it }, Modifier.testTag("game_ai_share"), links.hasAi, 0f..100f, onValueChangeFinished = { val v = (share / 10).toInt() * 10; firm.launch { Turn(it.copy(events = it.events.copy(aiShare = v))) } })
            Small(stringResource(if (links.hasAi) R.string.game_ai_share_text else R.string.game_ai_share_off)); if (!links.hasAi) Push(stringResource(R.string.game_ai_connect), Modifier.fillMaxWidth(), PushKind.QUIET, onClick = links.onOpenAiSettings)
        } }
        item { Panel { Toggle(stringResource(R.string.game_steps_on), !g.learning.isSilent) { on -> firm.launch { Play.silence(it, !on) } } } }
        item { Panel { Title(stringResource(R.string.game_modes)); Small(stringResource(R.string.game_modes_text)); listOf("LIE" to R.string.lie_title, "EXPLAIN" to R.string.explain_title, "INTERVIEW" to R.string.interview_title).forEach { (m, t) -> LinkRow(stringResource(t)) { links.onOpenMode(m) } } } }
        item {
            if (!isNew) Push(stringResource(R.string.game_new), Modifier.fillMaxWidth().testTag("game_new"), PushKind.QUIET) { isNew = true }
            else Panel(tone = Tone.BAD) { Body(stringResource(R.string.game_new_sure)); Buttons { Push(stringResource(R.string.game_new_yes), Modifier.weight(1f).testTag("game_new_yes"), PushKind.BAD) { firm.async { start() } }; Push(stringResource(R.string.game_new_no), Modifier.weight(1f), PushKind.QUIET) { isNew = false } } }
        }
    }
}

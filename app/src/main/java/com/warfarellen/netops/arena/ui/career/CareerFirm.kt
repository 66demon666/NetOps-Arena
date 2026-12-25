package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.engine.career.canPromote
import com.warfarellen.netops.arena.engine.career.RECRUIT_HOURS
import com.warfarellen.netops.arena.engine.career.Candidate
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.DayMoney
import com.warfarellen.netops.arena.engine.career.Dept
import com.warfarellen.netops.arena.engine.career.Entity
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.Firm
import com.warfarellen.netops.arena.engine.career.FirmNode
import com.warfarellen.netops.arena.engine.career.HEAD_SKILL
import com.warfarellen.netops.arena.engine.career.HEAD_TRUST
import com.warfarellen.netops.arena.engine.career.Job
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.canBuy
import com.warfarellen.netops.arena.engine.career.canDelegate
import com.warfarellen.netops.arena.engine.career.canDismiss
import com.warfarellen.netops.arena.engine.career.canHire
import com.warfarellen.netops.arena.engine.career.canLead
import com.warfarellen.netops.arena.engine.career.canRecruit
import com.warfarellen.netops.arena.engine.career.canRenew
import com.warfarellen.netops.arena.engine.career.freeFitters
import com.warfarellen.netops.arena.engine.career.hoursForBase
import com.warfarellen.netops.arena.engine.career.renewPrice
import com.warfarellen.netops.arena.engine.career.workerChance
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

@Composable
internal fun deptName(d: Dept?): String = stringResource(when (d) { Dept.INSTALL -> R.string.career_dept_install; Dept.SUPPORT -> R.string.career_dept_support; Dept.SALES -> R.string.career_dept_sales; null -> R.string.career_dept_none })

/** The player's own network: what works, what it gives, what can be bought. */
@Composable
internal fun BasePage(state: CareerState, game: CareerGame, onWire: () -> Unit) {
    val firm = remember(state) { Firm(state) }
    var isBusy by remember { mutableStateOf(false) }
    val owned = Firm.catalog.filter { state.has(it.node.id) }
    val rooms = firm.nodes.filter { n -> Dept.entries.any { it.room == n.node.id } }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_base"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (owned.isEmpty()) item { InfoNote(stringResource(R.string.career_base_empty)) }
        else item(key = "map") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NetMap(firm.world, state.base)
                Button(onClick = onWire, modifier = Modifier.fillMaxWidth().testTag("career_base_wire"), enabled = state.isRunning) { Text(stringResource(R.string.career_base_wire)) }
            }
        }
        if (owned.isNotEmpty()) item(key = "own") { SectionTitle(stringResource(R.string.career_base_own)) }
        items(owned + rooms, key = { it.node.id }) { n ->
            val entity = state[n.node.id]
            val works = firm.works(n.node.id)
            PlainCard(Modifier.testTag("career_own_${n.node.id}")) {
                Text(n.node.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(when { works -> R.string.career_node_works; entity?.isUp == false -> R.string.career_node_broken; else -> R.string.career_node_idle }),
                    style = MaterialTheme.typography.bodyMedium, color = if (works) successColor() else MaterialTheme.colorScheme.error
                )
                if (n.gives.isNotEmpty()) Text(n.gives, style = MaterialTheme.typography.bodyMedium)
                GoalLines(firm.check(n.node.id), isTried = true)
                if (entity != null) {
                    Meter(stringResource(R.string.career_stat_condition).replaceFirstChar { it.uppercase() }, entity[Stat.CONDITION])
                    if (!entity.isUp || entity[Stat.CONDITION] < 80) {
                        val title = stringResource(R.string.career_renew_title, n.node.name)
                        OutlinedButton(
                            onClick = { isBusy = true; game.launch { renew(n.node.id, title); isBusy = false } }, enabled = !isBusy && game.engine.canRenew(state, n.node.id), modifier = Modifier.testTag("career_renew_${n.node.id}")
                        ) { Text(stringResource(R.string.career_renew, game.engine.renewPrice(state, n.node.id))) }
                        HoursNote(state, 1)
                    }
                }
            }
        }
        val shop = Firm.shop.filter { !state.has(it.node.id) }
        if (shop.isNotEmpty()) item(key = "shop") { SectionTitle(stringResource(R.string.career_base_shop)) }
        items(shop, key = { "shop_" + it.node.id }) { n -> ShopCard(state, game, n, isBusy) { title -> isBusy = true; game.launch { buy(n.node.id, title); isBusy = false } } }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ShopCard(state: CareerState, game: CareerGame, n: FirmNode, isBusy: Boolean, onBuy: (String) -> Unit) = PlainCard(Modifier.testTag("career_shop_${n.node.id}")) {
    val title = stringResource(R.string.career_buy_title, n.node.name)
    Text(n.node.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(n.gives, style = MaterialTheme.typography.bodyMedium)
    Text(
        if (!state.has("my_router") && n.node.id != "my_router") stringResource(R.string.career_buy_router_first) else if (state.money < n.price) stringResource(R.string.career_no_money) else stringResource(R.string.career_buy_note),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Button(onClick = { onBuy(title) }, enabled = !isBusy && game.engine.canBuy(state, n.node.id), modifier = Modifier.testTag("career_buy_${n.node.id}")) { Text(stringResource(R.string.career_buy, n.price)) }
    HoursNote(state, 1)
}

/** The own network can be tried before it is wired: every need shows at once whether it would hold. */
@Composable
internal fun ColumnScope.BaseWirePage(state: CareerState, game: CareerGame, onDone: () -> Unit) {
    var net by rememberSaveable(stateSaver = netSaver) { mutableStateOf(state.base) }
    var isSending by remember { mutableStateOf(false) }
    val world = remember(state, net) { Firm.world(state, net) }
    val firm = remember(state) { Firm(state) }
    val full = Firm.overfull(state, net)
    val hours = game.engine.hoursForBase(state, net)
    val title = stringResource(R.string.career_base_wired)
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_base_editor"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.career_base_wire_note)) }
        item(key = "editor") { NetEditor(world, net) { net = it } }
        items(full, key = { "full_" + it.node.id }) { n -> InfoNote(stringResource(R.string.career_base_full, n.node.name, n.ports.coerceAtLeast(1)), accent = MaterialTheme.colorScheme.error) }
        items(firm.nodes.filter { it.needs.isNotEmpty() }, key = { it.node.id }) { n ->
            PlainCard { Text(n.node.name, style = MaterialTheme.typography.titleSmall); GoalLines(firm.check(n.node.id, net), isTried = true) }
        }
        item { HoursNote(state, hours) }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        OutlinedButton(onClick = { net = state.base }, enabled = net != state.base) { Text(stringResource(R.string.career_reset)) }
        Button(
            onClick = { isSending = true; game.launch { rebuildBase(net, title); onDone() } },
            enabled = hours > 0 && full.isEmpty() && !isSending && state.isRunning && game.engine.hasHours(state, hours), modifier = Modifier.weight(1f).testTag("career_apply")
        ) { Text(if (hours == 0) stringResource(R.string.career_no_edits) else stringResource(R.string.career_rebuild_apply, hours)) }
    }
}

/** Departments, the people in them and those who would like to come. */
@Composable
internal fun TeamPage(state: CareerState, game: CareerGame, onBase: () -> Unit) {
    val firm = remember(state) { Firm(state) }
    var isBusy by remember { mutableStateOf(false) }
    fun run(op: suspend CareerGame.() -> Unit) { isBusy = true; game.launch { op(); isBusy = false } }
    val people = state.of(EntityKind.STAFF)
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_team"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "free") {
            PlainCard(Modifier.testTag("career_free_days")) {
                Text(stringResource(R.string.career_free_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.career_free_text, CareerEngine.FREE_DAYS), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Dept.entries.forEach { d ->
                    val ok = firm.head(d) != null && firm.isEquipped(d)
                    Text(
                        stringResource(if (ok) R.string.career_free_dept_ok else if (firm.head(d) == null) R.string.career_free_dept_head else R.string.career_free_dept_tools, deptName(d)),
                        style = MaterialTheme.typography.bodyMedium, color = if (ok) successColor() else MaterialTheme.colorScheme.onSurface
                    )
                }
                Meter(stringResource(R.string.career_free_days, state.freeDays, CareerEngine.FREE_DAYS), state.freeDays * 100 / CareerEngine.FREE_DAYS)
            }
        }
        item(key = "candidates") {
            val title = stringResource(R.string.career_recruit_title)
            PlainCard {
                Text(stringResource(R.string.career_candidates), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (state.candidates.isEmpty()) Text(stringResource(R.string.career_candidates_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { run { recruit(title) } }, enabled = !isBusy && game.engine.canRecruit(state), modifier = Modifier.testTag("career_recruit")) { Text(stringResource(R.string.career_recruit)) }
                HoursNote(state, RECRUIT_HOURS)
            }
        }
        items(state.candidates, key = { it.id }) { c -> CandidateCard(state, game, c, isBusy, ::run) }
        Dept.entries.forEach { d ->
            item(key = d.key) { DeptCard(firm, d, onBase) }
            items(firm.staff(d), key = { it.id }) { p -> StaffCard(state, game, p, isBusy, ::run) }
        }
        val others = people.filter { it.id !in state.roles }
        if (others.isNotEmpty()) item(key = "others") { SectionTitle(stringResource(R.string.career_dept_none)) }
        items(others, key = { it.id }) { p -> StaffCard(state, game, p, isBusy, ::run) }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CandidateCard(state: CareerState, game: CareerGame, c: Candidate, isBusy: Boolean, run: (suspend CareerGame.() -> Unit) -> Unit) = PlainCard(Modifier.testTag("career_candidate_${c.id}")) {
    Text(c.of.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(c.of.role, style = MaterialTheme.typography.bodyMedium)
    Meter(stringResource(R.string.career_stat_skill).replaceFirstChar { it.uppercase() }, c.skill)
    Text(stringResource(R.string.career_salary, c.salary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    val hired = stringResource(R.string.career_hired, c.of.name)
    val names = Dept.entries.map { deptName(it) }
    FilterDropdown(
        stringResource(R.string.career_hire), names, -1, { i -> if (!isBusy && game.engine.canHire(state, c)) run { hire(c.id, Dept.entries[i], hired) } },
        tag = "career_hire_${c.id}", tags = Dept.entries.map { "career_hire_${it.key}" }
    )
    HoursNote(state, 1)
    if (state.money < c.salary * 2) Text(stringResource(R.string.career_hire_poor, c.salary * 2), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    TextButton(onClick = { run { refuse(c.id) } }, enabled = !isBusy) { Text(stringResource(R.string.career_refuse)) }
}

@Composable
private fun DeptCard(firm: Firm, d: Dept, onBase: () -> Unit) = PlainCard(Modifier.testTag("career_dept_${d.key}")) {
    val staff = firm.staff(d)
    Text(deptName(d), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(when (d) { Dept.INSTALL -> R.string.career_dept_install_does; Dept.SUPPORT -> R.string.career_dept_support_does; Dept.SALES -> R.string.career_dept_sales_does }),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (staff.isEmpty()) { Text(stringResource(R.string.career_dept_empty), style = MaterialTheme.typography.bodyMedium); return@PlainCard }
    Meter(stringResource(R.string.career_dept_power), (firm.power(d) * 50).toInt().coerceAtMost(100))
    if (firm.isEquipped(d)) Text(stringResource(R.string.career_dept_equipped), style = MaterialTheme.typography.bodyMedium, color = successColor())
    else {
        val tool = Firm.of(d.tool)!!.node.name
        Text(stringResource(R.string.career_dept_half, tool), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = onBase, modifier = Modifier.testTag("career_dept_base_${d.key}")) { Text(stringResource(R.string.career_base)) }
    }
    val head = firm.head(d)
    Text(
        if (head == null) stringResource(R.string.career_head_none, HEAD_SKILL, HEAD_TRUST)
        else stringResource(when (d) { Dept.INSTALL -> R.string.career_head_install; Dept.SUPPORT -> R.string.career_head_support; Dept.SALES -> R.string.career_head_sales }, head.name),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StaffCard(state: CareerState, game: CareerGame, p: Entity, isBusy: Boolean, run: (suspend CareerGame.() -> Unit) -> Unit) = PlainCard(Modifier.testTag("career_staff_${p.id}")) {
    val role = state.roles[p.id]
    val isHead = role != null && state.heads[role] == p.id
    Text(p.name + if (isHead) " · " + stringResource(R.string.career_head) else "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(p.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf(Stat.SKILL, Stat.TRUST, Stat.STRESS).forEach { Meter(statName(it).replaceFirstChar { c -> c.uppercase() }, p[it], it == Stat.STRESS) }
    Text(if (p[Stat.SALARY] > 0) stringResource(R.string.career_salary, p[Stat.SALARY]) else stringResource(R.string.career_salary_client), style = MaterialTheme.typography.bodyMedium)
    state.jobs.firstOrNull { it.worker == p.id }?.let { Text(stringResource(R.string.career_staff_busy, it.title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
    val choices = Dept.entries + null
    val moved = stringResource(R.string.career_moved, p.name)
    FilterDropdown(
        stringResource(R.string.career_dept), choices.map { deptName(it) }, choices.indexOf(role), { i -> if (!isBusy) run { assign(p.id, choices[i], moved) } },
        tag = "career_dept_of_${p.id}", tags = choices.map { "career_dept_to_${it?.key}" }
    )
    val leads = stringResource(R.string.career_leads, p.name)
    if (game.engine.canLead(state, p.id)) Button(onClick = { run { promote(p.id, leads) } }, enabled = !isBusy && game.engine.canPromote(state, p.id), modifier = Modifier.testTag("career_lead_${p.id}")) { Text(stringResource(R.string.career_lead)) }
    if (p[Stat.SALARY] > 0) {
        var asks by remember { mutableStateOf(false) }
        val title = stringResource(R.string.career_dismissed, p.name)
        if (!asks) TextButton(onClick = { asks = true }, enabled = !isBusy) { Text(stringResource(R.string.career_dismiss)) }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { run { dismiss(p.id, title) } }, enabled = !isBusy && game.engine.canDismiss(state, p.id)) { Text(stringResource(R.string.career_dismiss_yes, p[Stat.SALARY] * 3)) }
            TextButton(onClick = { asks = false }) { Text(stringResource(R.string.career_cancel)) }
        }
        if (asks || game.engine.canLead(state, p.id)) HoursNote(state, 1)
    }
}

/** Who can do the job instead of the player and how likely it goes well. */
@Composable
internal fun DelegateCard(state: CareerState, game: CareerGame, job: Job, onGiven: () -> Unit) {
    if (!game.engine.canDelegate(state, job)) return
    var isBusy by remember(job.id) { mutableStateOf(false) }
    PlainCard(Modifier.testTag("career_delegate")) {
        Text(stringResource(R.string.career_delegate), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.career_delegate_note, CareerEngine.WORKER_SHARE), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        game.engine.freeFitters(state).forEach { p ->
            OutlinedButton(onClick = { isBusy = true; game.launch { delegate(job.id, p.id); onGiven() } }, enabled = !isBusy, modifier = Modifier.fillMaxWidth().testTag("career_delegate_${p.id}")) {
                Text(stringResource(R.string.career_delegate_to, p.name, game.engine.workerChance(state, p, job.of)))
            }
        }
    }
}

/** Where the money of a day comes from and goes to. */
@Composable
internal fun DayMoneyLines(state: CareerState) {
    val day = remember(state) { Firm(state).day }
    if (day.size < 2) return
    day.forEach { (what, sum) ->
        Row(Modifier.fillMaxWidth()) {
            Text(
                stringResource(when (what) {
                    DayMoney.CLIENTS -> if (sum < 0) R.string.career_day_living else R.string.career_day_clients
                    DayMoney.BOSS -> R.string.career_day_boss; DayMoney.INSTALL -> R.string.career_day_install; DayMoney.HOSTING -> R.string.career_day_hosting; DayMoney.SALARIES -> R.string.career_day_salaries
                }), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(if (sum > 0) "+$sum" else "$sum", style = MaterialTheme.typography.bodySmall, color = if (sum < 0) MaterialTheme.colorScheme.error else successColor())
        }
    }
}

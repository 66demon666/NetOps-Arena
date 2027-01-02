package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Peers
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Session
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

/** A row that leads somewhere: a title, a line below it and a figure on the right. */
@Composable
private fun Item(title: String, caption: String, right: String, tag: String, isBad: Boolean = false, isMarked: Boolean = false, onClick: () -> Unit) = Surface(
    onClick = onClick, shape = RoundedCornerShape(12.dp), color = if (isMarked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = if (isBad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(right, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// -------------------------------------------------------------------- what can be put on the map and into a point

@Composable
internal fun CityBuildPanel(live: Live, step: Step?, act: PanelActions, onOpen: (PlaceKind) -> Unit) {
    val w = live.world
    Head(stringResource(R.string.provider_build), stringResource(R.string.provider_city), act.close)
    // The first network is being built on another scheme: this way to it.
    if (step != null && step.peer == null) {
        Body(stringResource(step.text))
        Button(onClick = { act.open(step.view) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_go)) }
        return
    }
    if (step == null) Label(stringResource(R.string.provider_places))
    if (step == null) PlaceKind.entries.filter { it != PlaceKind.CLIENT }.forEach { kind ->
        val price = Provider.priceOfPlace(w, kind)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(placeTitle(kind)), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(placeAbout(kind)) + " " + stringResource(R.string.provider_rent, perSecond(kind.rent * w.city.rent)) + ".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { onOpen(kind) }, enabled = w.money >= price, modifier = Modifier.testTag("provider_open_${kind.name}")) { Text(credits(price)) }
        }
    }
    Strangers(live, step, act)
}

@Composable
private fun Strangers(live: Live, step: Step?, act: PanelActions) {
    val w = live.world
    Label(stringResource(R.string.provider_strangers))
    Peer.entries.filter { step == null || it == step.peer }.forEach { p ->
        Item(stringResource(peerTitle(p)), stringResource(peerKind(p.kind)) + if (w.has(p.research)) "" else ". " + stringResource(R.string.provider_needs_research, stringResource(researchTitle(p.research!!))), credits(p.price), "provider_peer_${p.name}", isMarked = p == step?.peer) { act.panel(Panel.OfPeer(p)) }
    }
}

@Composable
internal fun PointBuildPanel(live: Live, p: Place, step: Step?, unit: Int, act: PanelActions) {
    val w = live.world
    val isSite = p.kind == PlaceKind.CLIENT
    Head(stringResource(R.string.provider_build), "${p.name}: " + stringResource(R.string.provider_rack, w.used(p.id), p.units), act.close)
    if (act.only != null) return Body(stringResource(R.string.provider_stand_no_cases))
    if (unit > 0) Body(stringResource(R.string.provider_unit_n, unit))
    Label(stringResource(R.string.provider_cases))
    Body(stringResource(R.string.provider_cases_about))
    Chassis.entries.forEach { size ->
        val price = Provider.priceOfDevice(w, p.id, size)
        Item(stringResource(chassisTitle(size)), stringResource(R.string.provider_case_info, size.slots, size.units), if (price == 0.0) stringResource(R.string.provider_free) else credits(price), "provider_case_${size.name}", isMarked = step?.isCase == true && size == Chassis.SMALL) { act.addCase(size, unit) }
    }
    if (step != null) return
    Catalogue(live, act) { Provider.priceOf(w, it, p.id) }
    if (isSite) return
    Label(stringResource(R.string.provider_cross))
    Body(stringResource(R.string.provider_cross_about))
    w.places.filter { it.id != p.id && it.kind != PlaceKind.CLIENT }.forEach { o -> Item(stringResource(R.string.provider_channel_to, o.name), stringResource(placeTitle(o.kind)), "", "provider_channel_${o.id}") { act.channel(p.id, o.id) } }
    Peer.entries.filter { w.has(it.research) }.forEach { x -> Item(stringResource(peerTitle(x)), stringResource(peerKind(x.kind)), credits(x.price), "provider_peer_${x.name}") { act.panel(Panel.OfPeer(x, p.id)) } }
}

// -------------------------------------------------------------------- another network

/** Who this is, on what conditions they agree, and in which points the cable can come. */
@Composable
internal fun PeerPanel(live: Live, peer: Peer, place: Int?, act: PanelActions) {
    val w = live.world
    Head(stringResource(peerTitle(peer)), stringResource(peerKind(peer.kind)) + " · AS" + peer.asn, act.close)
    Body(stringResource(peerAbout(peer)))
    if (peer.speed > 0) Pair2(stringResource(R.string.provider_speed), speed(peer.speed))
    if (peer.delay > 0) Pair2(stringResource(R.string.provider_way_delay), stringResource(R.string.provider_ms, (peer.delay * 2).roundToInt()))
    Pair2(stringResource(R.string.provider_opens), peer.carries.joinToString { AppText.get(destTitle(it)) }.takeIf { peer.kind != Peer.Kind.TRANSIT && peer.kind != Peer.Kind.CUSTOMER } ?: stringResource(R.string.provider_opens_all))
    if (peer.load > 0) Pair2(stringResource(R.string.provider_traffic_with), stringResource(R.string.provider_load_value, short(Peers.traffic(live.report, peer)), speed(peer.load)))
    w.blocks.filter { it.peer == peer && !w.isSite(it.place) }.forEach { b -> Item(w.place(b.place)?.name.orEmpty(), stringResource(R.string.provider_contract_is), perSecond(Peers.rent(w, b)), "provider_contract_${b.id}") { act.showBlock(b.id) } }
    if (!w.has(peer.research)) {
        Button(onClick = { act.panel(Panel.ResearchTree) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_needs_research, stringResource(researchTitle(peer.research!!)))) }
        return
    }
    Label(stringResource(R.string.provider_sign_where))
    w.places.filter { it.kind != PlaceKind.CLIENT && (place == null || it.id == place) }.forEach { p ->
        val why = Peers.refuses(w, live.report, peer, p.id)
        val rent = Peers.rent(w, Block(0, BlockType.UPLINK, p.id, 0f, 0f, peer = peer))
        Button(onClick = {
            act.panel(null)
            act.edit { Provider.sign(it, live.report, peer, p.id) }
        }, enabled = why == null, modifier = Modifier.fillMaxWidth().testTag("provider_sign_${p.id}")) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${p.name}: ${credits(peer.price)}")
                Text(if (why == Problem.ONE_LINK && w.blocks.any { it.peer == peer && it.place == p.id }) stringResource(R.string.provider_contract_is) else if (why != null) stringResource(problemText(why)) else if (peer.kind == Peer.Kind.CUSTOMER) stringResource(R.string.provider_pays_you) else stringResource(R.string.provider_rent, perSecond(rent)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Body(stringResource(R.string.provider_sign_about))
}

/** The contract of a cable on the cross panel: what is paid for and why nothing comes, if it does not. */
@Composable
internal fun Contract(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val peer = b.peer ?: return Body(stringResource(R.string.provider_client_operator_about))
    val exit = Net(w).exit(b.id)
    exit?.fault?.let { Body(stringResource(reasonTitle(it)) + ". " + stringResource(reasonFix(it)), MaterialTheme.colorScheme.error) }
    Body(stringResource(peerKind(peer.kind)) + " · AS" + peer.asn + ". " + stringResource(if (exit?.session != null) R.string.provider_session_open else if (peer.kind == Peer.Kind.TRANSIT) R.string.provider_session_none else R.string.provider_session_needed))
    if (w.isSite(b.place)) return
    Pair2(stringResource(R.string.provider_rent_now), perSecond(Peers.rent(w, b)))
    OutlinedButton(onClick = { act.panel(Panel.OfPeer(peer)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_about_network)) }
    if (peer.kind != Peer.Kind.TRANSIT) return
    val billed = w.meters[b.id]?.billed ?: 0.0
    Pair2(stringResource(R.string.provider_billed), speed(billed))
    val top = b.speed.toFloat()
    Amount(Peers.commit(b).toFloat(), 10f, top, { stringResource(R.string.provider_commit, speed(it.toDouble())) }) { v -> act.edit { Provider.set(it, b.id, b.setup.copy(commit = if (v >= top * 0.995f) 0 else v.roundToInt())) } }
    Body(stringResource(R.string.provider_commit_about))
    // The advice appears once there is enough to judge by.
    val good = (Math.ceil(billed * 1.15 / 5) * 5).coerceIn(10.0, b.speed)
    val saved = Peers.rent(w, b) - Peers.rent(w, b.copy(setup = b.setup.copy(commit = good.toInt())))
    if ((w.meters[b.id]?.samples?.size ?: 0) >= 12 && saved > 0.02) OutlinedButton(onClick = { act.edit { Provider.set(it, b.id, b.setup.copy(commit = good.toInt())) } }, modifier = Modifier.fillMaxWidth().testTag("provider_commit_advice")) {
        Text(stringResource(R.string.provider_commit_advice, speed(good), perSecond(saved)))
    }
}

// -------------------------------------------------------------------- all interconnections

@Composable
internal fun JointsPanel(live: Live, act: PanelActions) {
    val w = live.world
    val exits = Net(w).exits.filter { !w.isSite(it.block.place) }
    Head(stringResource(R.string.provider_joints), if (exits.isEmpty()) null else stringResource(R.string.provider_rent, perSecond(live.money.exits)), act.close)
    Body(stringResource(R.string.provider_joints_about))
    exits.forEach { e ->
        val b = e.block
        val peer = b.peer ?: return@forEach
        val state = e.fault?.let { stringResource(reasonTitle(it)) } ?: if (peer.kind == Peer.Kind.CUSTOMER) stringResource(R.string.provider_pays, perSecond(live.services[b.id]?.income ?: 0.0))
            else stringResource(R.string.provider_load_value, short(live.report.load[b.id] ?: 0.0), speed(b.speed)) + ", " + if (peer.kind == Peer.Kind.TRANSIT) stringResource(R.string.provider_opens_all) else peer.carries.joinToString { AppText.get(destTitle(it)) }
        Item(stringResource(peerTitle(peer)) + " · " + w.place(b.place)?.name.orEmpty(), stringResource(peerKind(peer.kind)) + ". " + state, if (peer.kind == Peer.Kind.CUSTOMER) "" else perSecond(Peers.rent(w, b)), "provider_joint_${b.id}", isBad = e.fault != null) { act.showBlock(b.id) }
    }
    Strangers(live, null, act)
}

/** Agreements with every neighbour whose cable comes to this router. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Sessions(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val net = Net(w)
    val own = net.exits.filter { it.device == b.device }
    Label(stringResource(R.string.provider_settings))
    if (own.isEmpty()) return Body(stringResource(R.string.provider_no_sessions_fix))
    val leaks = net.leaks.map { it.block.id }.toSet()
    own.forEach { e ->
        val s = e.session ?: return@forEach
        fun set(x: Session) = act.edit { world -> Provider.set(world, b.id, (world.block(b.id)?.setup ?: Setup()).let { it.copy(sessions = it.sessions + (e.block.id to x)) }) }
        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(e.block.peer?.let { stringResource(peerTitle(it)) + " · AS" + it.asn } ?: stringResource(R.string.provider_client_operator), Modifier.clickable { act.showBlock(e.block.id) }, style = MaterialTheme.typography.titleSmall)
            e.fault?.let { Body(stringResource(reasonTitle(it)), MaterialTheme.colorScheme.error) }
            Text(stringResource(R.string.provider_preference), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Session.PREFERENCES.forEach { v -> FilterChip(selected = s.preference == v, onClick = { set(s.copy(preference = v)) }, label = { Text("$v") }, modifier = Modifier.testTag("provider_pref_${e.block.id}_$v")) }
            }
            Text(stringResource(R.string.provider_announce), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Session.Announce.entries.forEach { v -> FilterChip(selected = s.announce == v, onClick = { set(s.copy(announce = v)) }, label = { Text(stringResource(announceTitle(v))) }, modifier = Modifier.testTag("provider_announce_${e.block.id}_${v.name}")) }
            }
            if (e.block.id in leaks) Body(stringResource(R.string.provider_warn_route_leak), MaterialTheme.colorScheme.error)
            if (!e.isKnown) Body(stringResource(R.string.provider_warn_silent))
            if (e.kind == Peer.Kind.CUSTOMER && s.announce != Session.Announce.ALL) Body(stringResource(R.string.provider_warn_customer), MaterialTheme.colorScheme.error)
            if (e.isHijacked) Body(stringResource(reasonTitle(com.warfarellen.netops.arena.engine.provider.Reason.HIJACKED)), MaterialTheme.colorScheme.error)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(stringResource(R.string.provider_filter), style = MaterialTheme.typography.bodyMedium); Text(stringResource(R.string.provider_filter_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(checked = s.isFiltered, onCheckedChange = { set(s.copy(isFiltered = it)) }, modifier = Modifier.testTag("provider_filter_${e.block.id}"))
            }
        }
    }
    Body(stringResource(R.string.provider_sessions_about))
}

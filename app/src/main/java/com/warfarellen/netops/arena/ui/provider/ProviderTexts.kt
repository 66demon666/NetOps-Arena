package com.warfarellen.netops.arena.ui.provider

import androidx.annotation.StringRes
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Branch
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.City
import com.warfarellen.netops.arena.engine.provider.Dest
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.EventKind
import com.warfarellen.netops.arena.engine.provider.Figure
import com.warfarellen.netops.arena.engine.provider.Flow
import com.warfarellen.netops.arena.engine.provider.Goal
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.DecisionKind
import com.warfarellen.netops.arena.engine.provider.Floor
import com.warfarellen.netops.arena.engine.provider.GearKind
import com.warfarellen.netops.arena.engine.provider.Hall
import com.warfarellen.netops.arena.engine.provider.Job
import com.warfarellen.netops.arena.engine.provider.JobKind
import com.warfarellen.netops.arena.engine.provider.Level
import com.warfarellen.netops.arena.engine.provider.Module
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.Role
import com.warfarellen.netops.arena.engine.provider.RoomKind
import com.warfarellen.netops.arena.engine.provider.RunKind
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Rule
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Session
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Name of a socket: "port 3" for a jack, a word for the others. */
internal fun socketTitle(type: BlockType, id: String): String =
    if (type.isBoard && type.socket(id)?.way == com.warfarellen.netops.arena.engine.provider.Way.LINE) portTitle(id) else AppText.get(socketRes(id))

/** "port 5" or "fast port 2". */
internal fun portTitle(id: String): String = AppText.get(if (id.startsWith("u")) R.string.provider_port_fast else R.string.provider_socket_jack, id.drop(1))

/** Big numbers are cut to three digits: there is little room in a block. */
internal fun short(v: Double): String = when {
    abs(v) >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", v / 1_000_000)
    abs(v) >= 10_000 -> String.format(Locale.getDefault(), "%.0fk", v / 1000)
    abs(v) >= 100 || v == v.roundToInt().toDouble() -> v.roundToInt().toString()
    abs(v) >= 10 -> String.format(Locale.getDefault(), "%.0f", v)
    else -> String.format(Locale.getDefault(), "%.1f", v)
}

internal fun credits(v: Double): String = AppText.get(R.string.provider_credits, short(v))
internal fun perSecond(v: Double): String = AppText.get(R.string.provider_per_second, credits(v))

internal fun speed(mbps: Double): String = if (mbps >= 1000) AppText.get(R.string.provider_gbps, String.format(Locale.getDefault(), "%.1f", mbps / 1000)) else AppText.get(R.string.provider_mbps, short(mbps))

internal fun orderTitle(o: Order): String = when {
    o.title.isNotBlank() -> o.title
    o.hall != null -> AppText.get(hallTitle(o.hall!!))
    o.site != null -> AppText.get(siteTitle(o.need.toInt()))
    else -> AppText.get(goalTitle(o.goal!!))
}

internal fun orderText(o: Order): String = when {
    o.text.isNotBlank() -> o.text
    o.hall != null -> AppText.get(hallText(o.hall!!))
    o.site != null -> AppText.get(siteText(o.need.toInt()))
    else -> AppText.get(goalText(o.goal!!), short(o.need))
}

/** A goal of a client's site with its number. */
internal fun siteGoal(goal: Goal, need: Int): String = AppText.get(goalTitle(goal), need)

/** Name of a block as the player sees it: people and cables are called after who is at the other end. */
internal fun blockName(w: World, b: Block): String = when {
    b.peer != null -> AppText.get(peerTitle(b.peer!!))
    b.type == BlockType.SUBSCRIBERS -> AppText.get(segmentTitle(b.segment ?: Segment.FLATS))
    b.type == BlockType.UPLINK -> AppText.get(R.string.provider_client_operator)
    b.type == BlockType.TRUNK -> w.wireAt(b.id, "far")?.other(b.id, "far")?.let { w.block(it.block) }?.let { w.place(it.place)?.name }?.let { AppText.get(R.string.provider_channel_to, it) } ?: AppText.get(blockTitle(b.type))
    else -> AppText.get(blockTitle(b.type))
}

/** Own name of a device, or what it turned out to be, with a number when the point has several like it. */
internal fun deviceName(w: World, d: Device): String {
    if (d.name.isNotBlank()) return d.name
    val kind = Kind.of(w, d.id).first
    val same = w.devices.filter { it.place == d.place && it.name.isBlank() && Kind.of(w, it.id).first == kind }
    return AppText.get(kindTitle(kind)) + if (same.size > 1) " ${same.indexOfFirst { it.id == d.id } + 1}" else ""
}

internal fun viewTitle(w: World, v: View): String = when (v) {
    View.City -> AppText.get(R.string.provider_city)
    is View.Object -> w.place(v.id)?.name.orEmpty()
    is View.Point -> w.place(v.id)?.let { nodeName(w, it) }.orEmpty()
    is View.Inside -> w.device(v.id)?.let { deviceName(w, it) }.orEmpty()
    is View.Queue -> AppText.get(R.string.provider_queue_to, portName(w, v.ref))
}

/** What a flow is, with the network it goes to where that matters. */
internal fun flowTitle(f: Flow): String = AppText.get(trafficTitle(f.traffic)) + if (f.traffic == Traffic.WEB && f.to == null) ", " + AppText.get(destTitle(f.dest)) else ""

@StringRes
internal fun peerTitle(v: Peer): Int = when (v) {
    Peer.METRO -> R.string.provider_peer_metro
    Peer.LONGHAUL -> R.string.provider_peer_longhaul
    Peer.EXCHANGE -> R.string.provider_peer_exchange
    Peer.VIDEO -> R.string.provider_peer_video
    Peer.CLOUD -> R.string.provider_peer_cloud
    Peer.YARD -> R.string.provider_peer_yard
}

@StringRes
internal fun peerAbout(v: Peer): Int = when (v) {
    Peer.METRO -> R.string.provider_peer_about_metro
    Peer.LONGHAUL -> R.string.provider_peer_about_longhaul
    Peer.EXCHANGE -> R.string.provider_peer_about_exchange
    Peer.VIDEO -> R.string.provider_peer_about_video
    Peer.CLOUD -> R.string.provider_peer_about_cloud
    Peer.YARD -> R.string.provider_peer_about_yard
}

@StringRes
internal fun peerKind(v: Peer.Kind): Int = when (v) {
    Peer.Kind.TRANSIT -> R.string.provider_joint_transit
    Peer.Kind.EXCHANGE -> R.string.provider_joint_exchange
    Peer.Kind.PRIVATE -> R.string.provider_joint_private
    Peer.Kind.CUSTOMER -> R.string.provider_joint_customer
}

@StringRes
internal fun destTitle(v: Dest): Int = when (v) {
    Dest.VIDEO -> R.string.provider_dest_video
    Dest.CLOUD -> R.string.provider_dest_cloud
    Dest.NEIGHBOUR -> R.string.provider_dest_neighbour
    Dest.REST -> R.string.provider_dest_rest
}

@StringRes
internal fun announceTitle(v: Session.Announce): Int = when (v) {
    Session.Announce.NOTHING -> R.string.provider_announce_nothing
    Session.Announce.OWN -> R.string.provider_announce_own
    Session.Announce.ALL -> R.string.provider_announce_all
}

@StringRes
internal fun chassisTitle(v: Chassis): Int = when (v) {
    Chassis.SMALL -> R.string.provider_case_small
    Chassis.MEDIUM -> R.string.provider_case_medium
    Chassis.LARGE -> R.string.provider_case_large
}

@StringRes
internal fun kindTitle(v: Kind): Int = when (v) {
    Kind.EMPTY -> R.string.provider_kind_empty
    Kind.PARTS -> R.string.provider_kind_parts
    Kind.HUB -> R.string.provider_kind_hub
    Kind.SWITCH -> R.string.provider_kind_switch
    Kind.MANAGED -> R.string.provider_kind_managed
    Kind.ROUTER -> R.string.provider_kind_router
    Kind.FIREWALL -> R.string.provider_kind_firewall
    Kind.BORDER -> R.string.provider_kind_border
}

@StringRes
internal fun kindAbout(v: Kind): Int = when (v) {
    Kind.EMPTY -> R.string.provider_kind_about_empty
    Kind.PARTS -> R.string.provider_kind_about_parts
    Kind.HUB -> R.string.provider_kind_about_hub
    Kind.SWITCH -> R.string.provider_kind_about_switch
    Kind.MANAGED -> R.string.provider_kind_about_managed
    Kind.ROUTER -> R.string.provider_kind_about_router
    Kind.FIREWALL -> R.string.provider_kind_about_firewall
    Kind.BORDER -> R.string.provider_kind_about_border
}

@StringRes
private fun siteTitle(n: Int): Int = listOf(R.string.provider_site1, R.string.provider_site2, R.string.provider_site3, R.string.provider_site4, R.string.provider_site5, R.string.provider_site6, R.string.provider_site7,
    R.string.provider_site8, R.string.provider_site9, R.string.provider_site10).let { it[n.coerceIn(it.indices)] }

@StringRes
private fun siteText(n: Int): Int = listOf(
    R.string.provider_site1_text, R.string.provider_site2_text, R.string.provider_site3_text, R.string.provider_site4_text, R.string.provider_site5_text, R.string.provider_site6_text, R.string.provider_site7_text,
    R.string.provider_site8_text, R.string.provider_site9_text, R.string.provider_site10_text
).let { it[n.coerceIn(it.indices)] }

@StringRes
internal fun blockTitle(v: BlockType): Int = when (v) {
    BlockType.SUBSCRIBERS -> R.string.provider_block_subscribers
    BlockType.UPLINK -> R.string.provider_block_uplink
    BlockType.TRUNK -> R.string.provider_block_trunk
    BlockType.BGP -> R.string.provider_block_bgp
    BlockType.PORTS -> R.string.provider_block_ports
    BlockType.PORTS48 -> R.string.provider_block_ports48
    BlockType.AGGREGATION -> R.string.provider_block_aggregation
    BlockType.PON -> R.string.provider_block_pon
    BlockType.MMU -> R.string.provider_block_mmu
    BlockType.WRED -> R.string.provider_block_wred
    BlockType.LACP -> R.string.provider_block_lacp
    BlockType.COPP -> R.string.provider_block_copp
    BlockType.COPY -> R.string.provider_block_copy
    BlockType.MAC -> R.string.provider_block_mac
    BlockType.VLAN -> R.string.provider_block_vlan
    BlockType.ROUTES -> R.string.provider_block_routes
    BlockType.ARP -> R.string.provider_block_arp
    BlockType.REWRITE -> R.string.provider_block_rewrite
    BlockType.NAT -> R.string.provider_block_nat
    BlockType.ACL -> R.string.provider_block_acl
    BlockType.CPU -> R.string.provider_block_cpu
    BlockType.CLASSIFIER -> R.string.provider_block_classifier
    BlockType.SCHEDULER -> R.string.provider_block_scheduler
    BlockType.LIMITER -> R.string.provider_block_limiter
    BlockType.ANALYZER -> R.string.provider_block_analyzer
    BlockType.CACHE -> R.string.provider_block_cache
    BlockType.CRYPTO -> R.string.provider_block_crypto
    BlockType.BALANCER -> R.string.provider_block_balancer
}

@StringRes
internal fun blockAbout(v: BlockType): Int = when (v) {
    BlockType.SUBSCRIBERS -> R.string.provider_about_subscribers
    BlockType.UPLINK -> R.string.provider_about_uplink
    BlockType.TRUNK -> R.string.provider_about_trunk
    BlockType.BGP -> R.string.provider_about_bgp
    BlockType.PORTS -> R.string.provider_about_ports
    BlockType.PORTS48 -> R.string.provider_about_ports48
    BlockType.AGGREGATION -> R.string.provider_about_aggregation
    BlockType.PON -> R.string.provider_about_pon
    BlockType.MMU -> R.string.provider_about_mmu
    BlockType.WRED -> R.string.provider_about_wred
    BlockType.LACP -> R.string.provider_about_lacp
    BlockType.COPP -> R.string.provider_about_copp
    BlockType.COPY -> R.string.provider_about_copy
    BlockType.MAC -> R.string.provider_about_mac
    BlockType.VLAN -> R.string.provider_about_vlan
    BlockType.ROUTES -> R.string.provider_about_routes
    BlockType.ARP -> R.string.provider_about_arp
    BlockType.REWRITE -> R.string.provider_about_rewrite
    BlockType.NAT -> R.string.provider_about_nat
    BlockType.ACL -> R.string.provider_about_acl
    BlockType.CPU -> R.string.provider_about_cpu
    BlockType.CLASSIFIER -> R.string.provider_about_classifier
    BlockType.SCHEDULER -> R.string.provider_about_scheduler
    BlockType.LIMITER -> R.string.provider_about_limiter
    BlockType.ANALYZER -> R.string.provider_about_analyzer
    BlockType.CACHE -> R.string.provider_about_cache
    BlockType.CRYPTO -> R.string.provider_about_crypto
    BlockType.BALANCER -> R.string.provider_about_balancer
}

@StringRes
internal fun reasonTitle(v: Reason): Int = when (v) {
    Reason.NO_WIRE -> R.string.provider_reason_no_wire
    Reason.NO_POWER -> R.string.provider_reason_no_power
    Reason.LINE_DOWN -> R.string.provider_reason_line_down
    Reason.OVERLOAD -> R.string.provider_reason_overload
    Reason.LINE_BUSY -> R.string.provider_reason_line_busy
    Reason.NO_PORT -> R.string.provider_reason_no_port
    Reason.PORT_BUSY -> R.string.provider_reason_port_busy
    Reason.QUEUE_LIMIT -> R.string.provider_reason_queue_limit
    Reason.EARLY_DROP -> R.string.provider_reason_early_drop
    Reason.NO_FREE_PORT -> R.string.provider_reason_no_free_port
    Reason.DUG -> R.string.provider_reason_dug
    Reason.NO_CABLE -> R.string.provider_reason_no_cable
    Reason.WRONG_VLAN -> R.string.provider_reason_wrong_vlan
    Reason.TAGGED -> R.string.provider_reason_tagged
    Reason.WRONG_MAC -> R.string.provider_reason_wrong_mac
    Reason.UNKNOWN_MAC -> R.string.provider_reason_unknown_mac
    Reason.NO_ARP -> R.string.provider_reason_no_arp
    Reason.PRIVATE_SOURCE -> R.string.provider_reason_private_source
    Reason.TTL -> R.string.provider_reason_ttl
    Reason.NO_ENTRY -> R.string.provider_reason_no_entry
    Reason.TABLE_FULL -> R.string.provider_reason_table_full
    Reason.NOT_ROUTED -> R.string.provider_reason_not_routed
    Reason.NO_ROUTE -> R.string.provider_reason_no_route
    Reason.DENIED -> R.string.provider_reason_denied
    Reason.FOREIGN_VLAN -> R.string.provider_reason_foreign_vlan
    Reason.OVER_LIMIT -> R.string.provider_reason_over_limit
    Reason.OVERFLOW -> R.string.provider_reason_overflow
    Reason.ENCRYPTED -> R.string.provider_reason_encrypted
    Reason.LOOP -> R.string.provider_reason_loop
    Reason.TO_DEVICE -> R.string.provider_reason_to_device
    Reason.NOBODY -> R.string.provider_reason_nobody
    Reason.NO_EXIT -> R.string.provider_reason_no_exit
    Reason.NO_SESSION -> R.string.provider_reason_no_session
    Reason.SESSION_CLOSED -> R.string.provider_reason_session_closed
    Reason.OUTAGE -> R.string.provider_reason_outage
    Reason.HIJACKED -> R.string.provider_reason_hijacked
    Reason.NO_RETURN -> R.string.provider_reason_no_return
}

@StringRes
internal fun reasonFix(v: Reason): Int = when (v) {
    Reason.NO_POWER -> R.string.provider_fix_no_power
    Reason.LINE_DOWN -> R.string.provider_fix_line_down
    Reason.NO_WIRE -> R.string.provider_fix_no_wire
    Reason.OVERLOAD -> R.string.provider_fix_overload
    Reason.LINE_BUSY -> R.string.provider_fix_line_busy
    Reason.NO_PORT -> R.string.provider_fix_no_port
    Reason.PORT_BUSY -> R.string.provider_fix_port_busy
    Reason.QUEUE_LIMIT -> R.string.provider_fix_queue_limit
    Reason.EARLY_DROP -> R.string.provider_fix_early_drop
    Reason.NO_FREE_PORT -> R.string.provider_fix_no_free_port
    Reason.DUG -> R.string.provider_fix_dug
    Reason.NO_CABLE -> R.string.provider_fix_no_cable
    Reason.WRONG_VLAN -> R.string.provider_fix_wrong_vlan
    Reason.TAGGED -> R.string.provider_fix_tagged
    Reason.WRONG_MAC -> R.string.provider_fix_wrong_mac
    Reason.UNKNOWN_MAC -> R.string.provider_fix_unknown_mac
    Reason.NO_ARP -> R.string.provider_fix_no_arp
    Reason.PRIVATE_SOURCE -> R.string.provider_fix_private_source
    Reason.TTL -> R.string.provider_fix_ttl
    Reason.NO_ENTRY -> R.string.provider_fix_no_entry
    Reason.TABLE_FULL -> R.string.provider_fix_table_full
    Reason.NOT_ROUTED -> R.string.provider_fix_not_routed
    Reason.NO_ROUTE -> R.string.provider_fix_no_route
    Reason.DENIED -> R.string.provider_fix_denied
    Reason.FOREIGN_VLAN -> R.string.provider_fix_foreign_vlan
    Reason.OVER_LIMIT -> R.string.provider_fix_over_limit
    Reason.OVERFLOW -> R.string.provider_fix_overflow
    Reason.ENCRYPTED -> R.string.provider_fix_encrypted
    Reason.LOOP -> R.string.provider_fix_loop
    Reason.TO_DEVICE -> R.string.provider_fix_to_device
    Reason.NOBODY -> R.string.provider_fix_nobody
    Reason.NO_EXIT -> R.string.provider_fix_no_exit
    Reason.NO_SESSION -> R.string.provider_fix_no_session
    Reason.SESSION_CLOSED -> R.string.provider_fix_session_closed
    Reason.OUTAGE -> R.string.provider_fix_outage
    Reason.HIJACKED -> R.string.provider_fix_hijacked
    Reason.NO_RETURN -> R.string.provider_fix_no_return
}

@StringRes
internal fun researchTitle(v: Research): Int = when (v) {
    Research.SWITCHING -> R.string.provider_research_switching
    Research.VLAN -> R.string.provider_research_vlan
    Research.LOOP_GUARD -> R.string.provider_research_loop_guard
    Research.FIBRE -> R.string.provider_research_fibre
    Research.LACP -> R.string.provider_research_lacp
    Research.PON -> R.string.provider_research_pon
    Research.COPP -> R.string.provider_research_copp
    Research.ROUTING -> R.string.provider_research_routing
    Research.NAT -> R.string.provider_research_nat
    Research.DYNAMIC -> R.string.provider_research_dynamic
    Research.BALANCER -> R.string.provider_research_balancer
    Research.QUEUES -> R.string.provider_research_queues
    Research.PRIORITY -> R.string.provider_research_priority
    Research.LIMITER -> R.string.provider_research_limiter
    Research.CACHE -> R.string.provider_research_cache
    Research.ACL -> R.string.provider_research_acl
    Research.CRYPTO -> R.string.provider_research_crypto
    Research.OWN_AS -> R.string.provider_research_own_as
    Research.EXCHANGE -> R.string.provider_research_exchange
    Research.PRIVATE_PEERING -> R.string.provider_research_private_peering
    Research.RESALE -> R.string.provider_research_resale
}

@StringRes
internal fun researchAbout(v: Research): Int = when (v) {
    Research.SWITCHING -> R.string.provider_what_switching
    Research.VLAN -> R.string.provider_what_vlan
    Research.LOOP_GUARD -> R.string.provider_what_loop_guard
    Research.FIBRE -> R.string.provider_what_fibre
    Research.LACP -> R.string.provider_what_lacp
    Research.PON -> R.string.provider_what_pon
    Research.COPP -> R.string.provider_what_copp
    Research.ROUTING -> R.string.provider_what_routing
    Research.NAT -> R.string.provider_what_nat
    Research.DYNAMIC -> R.string.provider_what_dynamic
    Research.BALANCER -> R.string.provider_what_balancer
    Research.QUEUES -> R.string.provider_what_queues
    Research.PRIORITY -> R.string.provider_what_priority
    Research.LIMITER -> R.string.provider_what_limiter
    Research.CACHE -> R.string.provider_what_cache
    Research.ACL -> R.string.provider_what_acl
    Research.CRYPTO -> R.string.provider_what_crypto
    Research.OWN_AS -> R.string.provider_what_own_as
    Research.EXCHANGE -> R.string.provider_what_exchange
    Research.PRIVATE_PEERING -> R.string.provider_what_private_peering
    Research.RESALE -> R.string.provider_what_resale
}

@StringRes
internal fun branchTitle(v: Branch): Int = when (v) {
    Branch.SWITCHING -> R.string.provider_branch_switching
    Branch.ROUTING -> R.string.provider_branch_routing
    Branch.EXTERNAL -> R.string.provider_branch_external
    Branch.QUALITY -> R.string.provider_branch_quality
    Branch.PROTECTION -> R.string.provider_branch_protection
}

@StringRes
internal fun goalTitle(v: Goal): Int = when (v) {
    Goal.CONNECT -> R.string.provider_goal_connect
    Goal.HOSTS -> R.string.provider_goal_hosts
    Goal.TRAFFIC -> R.string.provider_goal_traffic
    Goal.NO_COPIES -> R.string.provider_goal_no_copies
    Goal.TWO_PLACES -> R.string.provider_goal_two_places
    Goal.OFFICE -> R.string.provider_goal_office
    Goal.FEW_ADDRESSES -> R.string.provider_goal_few_addresses
    Goal.CLEAN_VOICE -> R.string.provider_goal_clean_voice
    Goal.NO_JUNK -> R.string.provider_goal_no_junk
    Goal.SECRET -> R.string.provider_goal_secret
    Goal.RESERVE -> R.string.provider_goal_reserve
    Goal.CACHED -> R.string.provider_goal_cached
    Goal.SECOND_OPERATOR -> R.string.provider_goal_second_operator
    Goal.OFF_TRANSIT -> R.string.provider_goal_off_transit
    Goal.RESELL -> R.string.provider_goal_resell
    Goal.SESSIONS -> R.string.provider_goal_sessions
    Goal.PEERED -> R.string.provider_goal_peered
    Goal.NO_LEAK -> R.string.provider_goal_no_leak
    Goal.SERVED -> R.string.provider_goal_served
    Goal.VOICE_DELAY -> R.string.provider_goal_voice_delay
    Goal.JUNK_BLOCKED -> R.string.provider_goal_junk_blocked
    Goal.ATTACK_BLOCKED -> R.string.provider_goal_attack_blocked
    Goal.ONE_ADDRESS -> R.string.provider_goal_one_address
    Goal.PRIVATE -> R.string.provider_goal_private
}

@StringRes
internal fun eventTitle(v: EventKind): Int = when (v) {
    EventKind.VIRAL -> R.string.provider_event_viral
    EventKind.ATTACK -> R.string.provider_event_attack
    EventKind.ATTACK_DEVICE -> R.string.provider_event_attack_device
    EventKind.CUT -> R.string.provider_event_cut
    EventKind.OUTAGE -> R.string.provider_event_outage
    EventKind.HIJACK -> R.string.provider_event_hijack
    EventKind.DIG -> R.string.provider_event_dig
    EventKind.BURN -> R.string.provider_event_burn
    EventKind.POWER -> R.string.provider_event_power
    EventKind.WIND -> R.string.provider_event_wind
    EventKind.PULLED -> R.string.provider_event_pulled
}

@StringRes
internal fun problemText(v: Problem): Int = when (v) {
    Problem.NO_MONEY -> R.string.provider_problem_no_money
    Problem.NO_POINTS -> R.string.provider_problem_no_points
    Problem.NO_SPACE -> R.string.provider_problem_no_space
    Problem.ALREADY -> R.string.provider_problem_already
    Problem.NEEDS_OTHER -> R.string.provider_problem_needs_other
    Problem.NOT_STUDIED -> R.string.provider_problem_not_studied
    Problem.OUTSIDE -> R.string.provider_problem_outside
    Problem.SAME_WAY -> R.string.provider_problem_same_way
    Problem.NEEDS_PORTS -> R.string.provider_problem_needs_ports
    Problem.INSIDE_ONLY -> R.string.provider_problem_inside_only
    Problem.ONE_LINK -> R.string.provider_problem_one_link
    Problem.FULL -> R.string.provider_problem_full
    Problem.LITTLE_TRAFFIC -> R.string.provider_problem_little_traffic
    Problem.MAX_LEVEL -> R.string.provider_problem_max_level
    Problem.OVERLAP -> R.string.provider_problem_overlap
    Problem.LAST_PLACE -> R.string.provider_problem_last_place
    Problem.TOO_FEW -> R.string.provider_problem_too_few
    Problem.CLIENT_LIMIT -> R.string.provider_problem_client_limit
    Problem.GONE -> R.string.provider_problem_gone
    Problem.NO_FRONT -> R.string.provider_problem_no_front
    Problem.NO_PORTS -> R.string.provider_problem_no_ports
    Problem.FAST_PORT -> R.string.provider_problem_fast_port
    Problem.NEEDS_SPLITTER -> R.string.provider_problem_needs_splitter
    Problem.NEEDS_PON -> R.string.provider_problem_needs_pon
    Problem.TOO_FAR -> R.string.provider_problem_too_far
    Problem.NOT_REACHED -> R.string.provider_problem_not_reached
    Problem.NO_CABLES -> R.string.provider_problem_no_cables
    Problem.THROUGH_MEMORY -> R.string.provider_problem_through_memory
    Problem.CIRCLE -> R.string.provider_problem_circle
    Problem.WRONG_ENDS -> R.string.provider_problem_wrong_ends
    Problem.SHORT_REACH -> R.string.provider_problem_short_reach
    Problem.WRONG_FIBRE -> R.string.provider_problem_wrong_fibre
    Problem.NO_TRAY -> R.string.provider_problem_no_tray
    Problem.TRAY_FULL -> R.string.provider_problem_tray_full
    Problem.NO_WAY -> R.string.provider_problem_no_way
    Problem.NO_DUCT -> R.string.provider_problem_no_duct
    Problem.DARK -> R.string.provider_problem_dark
    Problem.NEEDS_DATACENTRE -> R.string.provider_problem_needs_datacentre
    Problem.HAS_CABLES -> R.string.provider_problem_has_cables
    Problem.NO_INPUT -> R.string.provider_problem_no_input
}

@StringRes
internal fun placeTitle(v: PlaceKind): Int = when (v) {
    PlaceKind.CABINET -> R.string.provider_place_cabinet
    PlaceKind.DISTRICT -> R.string.provider_place_district
    PlaceKind.DATACENTER -> R.string.provider_place_datacenter
    PlaceKind.CLIENT -> R.string.provider_place_client
    PlaceKind.PLANT -> R.string.provider_place_plant
    PlaceKind.CLOSET -> R.string.provider_place_closet
}

@StringRes
internal fun placeAbout(v: PlaceKind): Int = when (v) {
    PlaceKind.CABINET -> R.string.provider_place_about_cabinet
    PlaceKind.DISTRICT -> R.string.provider_place_about_district
    PlaceKind.DATACENTER -> R.string.provider_place_about_datacenter
    PlaceKind.CLIENT -> R.string.provider_place_about_client
    PlaceKind.PLANT -> R.string.provider_place_about_plant
    PlaceKind.CLOSET -> R.string.provider_place_about_closet
}

@StringRes
internal fun segmentTitle(v: Segment): Int = when (v) {
    Segment.FLATS -> R.string.provider_segment_flats
    Segment.OFFICE -> R.string.provider_segment_office
    Segment.SERVERS -> R.string.provider_segment_servers
    Segment.ISP -> R.string.provider_segment_isp
}

@StringRes
internal fun trafficTitle(v: Traffic): Int = when (v) {
    Traffic.WEB -> R.string.provider_traffic_web
    Traffic.VIDEO -> R.string.provider_traffic_video
    Traffic.VOICE -> R.string.provider_traffic_voice
    Traffic.BRANCH -> R.string.provider_traffic_branch
    Traffic.SERVE -> R.string.provider_traffic_serve
    Traffic.NOISE -> R.string.provider_traffic_noise
    Traffic.JUNK -> R.string.provider_traffic_junk
    Traffic.ATTACK -> R.string.provider_traffic_attack
    Traffic.FOREIGN -> R.string.provider_traffic_foreign
}

@StringRes
internal fun ruleTitle(v: Rule.Match): Int = when (v) {
    Rule.Match.ANY -> R.string.provider_rule_any
    Rule.Match.PORT_445 -> R.string.provider_rule_port_445
    Rule.Match.PORT_23 -> R.string.provider_rule_port_23
    Rule.Match.ATTACKER_NET -> R.string.provider_rule_attacker_net
    Rule.Match.PRIVATE_SOURCE -> R.string.provider_rule_private_source
    Rule.Match.VOICE -> R.string.provider_rule_voice
}

@StringRes
internal fun cityTitle(v: City): Int = when (v) {
    City.HOME -> R.string.provider_city_home
    City.CAPITAL -> R.string.provider_city_capital
    City.SUBURB -> R.string.provider_city_suburb
    City.NORTH -> R.string.provider_city_north
}

@StringRes
internal fun cityAbout(v: City): Int = when (v) {
    City.HOME -> R.string.provider_city_about_home
    City.CAPITAL -> R.string.provider_city_about_capital
    City.SUBURB -> R.string.provider_city_about_suburb
    City.NORTH -> R.string.provider_city_about_north
}

@StringRes
internal fun markTitle(v: Mark): Int = when (v) {
    Mark.URGENT -> R.string.provider_socket_urgent
    Mark.IMPORTANT -> R.string.provider_socket_important
    Mark.NORMAL -> R.string.provider_socket_normal
}

@StringRes
internal fun goalText(v: Goal): Int = when (v) {
    Goal.CONNECT -> R.string.provider_goal_text_connect
    Goal.HOSTS -> R.string.provider_goal_text_hosts
    Goal.TRAFFIC -> R.string.provider_goal_text_traffic
    Goal.NO_COPIES -> R.string.provider_goal_text_no_copies
    Goal.TWO_PLACES -> R.string.provider_goal_text_two_places
    Goal.OFFICE -> R.string.provider_goal_text_office
    Goal.FEW_ADDRESSES -> R.string.provider_goal_text_few_addresses
    Goal.CLEAN_VOICE -> R.string.provider_goal_text_clean_voice
    Goal.NO_JUNK -> R.string.provider_goal_text_no_junk
    Goal.SECRET -> R.string.provider_goal_text_secret
    Goal.RESERVE -> R.string.provider_goal_text_reserve
    Goal.CACHED -> R.string.provider_goal_text_cached
    Goal.SECOND_OPERATOR -> R.string.provider_goal_text_second_operator
    Goal.OFF_TRANSIT -> R.string.provider_goal_text_off_transit
    Goal.RESELL -> R.string.provider_goal_text_resell
    else -> goalTitle(v)
}

@StringRes
private fun socketRes(id: String): Int = when (id) {
    "a" -> R.string.provider_socket_a
    "all" -> R.string.provider_socket_all
    "b" -> R.string.provider_socket_b
    "bridge" -> R.string.provider_socket_bridge
    "far" -> R.string.provider_socket_far
    "early" -> R.string.provider_socket_early
    "sessions" -> R.string.provider_socket_sessions
    "deny" -> R.string.provider_socket_deny
    "expired" -> R.string.provider_socket_expired
    "foreign" -> R.string.provider_socket_foreign
    "found" -> R.string.provider_socket_found
    "hit" -> R.string.provider_socket_hit
    "important" -> R.string.provider_socket_important
    "in" -> R.string.provider_socket_in
    "inside" -> R.string.provider_socket_inside
    "known" -> R.string.provider_socket_known
    "mirror" -> R.string.provider_socket_mirror
    "miss" -> R.string.provider_socket_miss
    "none" -> R.string.provider_socket_none
    "normal" -> R.string.provider_socket_normal
    "ok" -> R.string.provider_socket_ok
    "out" -> R.string.provider_socket_out
    "outside" -> R.string.provider_socket_outside
    "over" -> R.string.provider_socket_over
    "own" -> R.string.provider_socket_own
    "permit" -> R.string.provider_socket_permit
    "ready" -> R.string.provider_socket_ready
    "route" -> R.string.provider_socket_route
    "rx" -> R.string.provider_socket_rx
    "self" -> R.string.provider_socket_self
    "toInside" -> R.string.provider_socket_to_inside
    "toOutside" -> R.string.provider_socket_to_outside
    "tx" -> R.string.provider_socket_tx
    "unknown" -> R.string.provider_socket_unknown
    "urgent" -> R.string.provider_socket_urgent
    else -> R.string.provider_socket_line
}

/** Name of a task of the stand, what is wrong in it, two hints (the third is the solution itself) and why the solution helps. */
internal fun lessonTitle(n: Int): Int = listOf(
    R.string.provider_lesson1, R.string.provider_lesson2, R.string.provider_lesson3, R.string.provider_lesson4,
    R.string.provider_lesson5, R.string.provider_lesson6, R.string.provider_lesson7, R.string.provider_lesson8,
    R.string.provider_lesson9, R.string.provider_lesson10, R.string.provider_lesson11, R.string.provider_lesson12,
    R.string.provider_lesson13, R.string.provider_lesson14, R.string.provider_lesson15, R.string.provider_lesson16,
    R.string.provider_lesson17, R.string.provider_lesson18, R.string.provider_lesson19, R.string.provider_lesson20,
    R.string.provider_lesson21, R.string.provider_lesson22, R.string.provider_lesson23, R.string.provider_lesson24,
    R.string.provider_lesson25, R.string.provider_lesson26
)[n]

internal fun lessonTask(n: Int): Int = listOf(
    R.string.provider_lesson1_task, R.string.provider_lesson2_task, R.string.provider_lesson3_task, R.string.provider_lesson4_task,
    R.string.provider_lesson5_task, R.string.provider_lesson6_task, R.string.provider_lesson7_task, R.string.provider_lesson8_task,
    R.string.provider_lesson9_task, R.string.provider_lesson10_task, R.string.provider_lesson11_task, R.string.provider_lesson12_task,
    R.string.provider_lesson13_task, R.string.provider_lesson14_task, R.string.provider_lesson15_task, R.string.provider_lesson16_task,
    R.string.provider_lesson17_task, R.string.provider_lesson18_task, R.string.provider_lesson19_task, R.string.provider_lesson20_task,
    R.string.provider_lesson21_task, R.string.provider_lesson22_task, R.string.provider_lesson23_task, R.string.provider_lesson24_task,
    R.string.provider_lesson25_task, R.string.provider_lesson26_task
)[n]

internal fun lessonHint1(n: Int): Int = listOf(
    R.string.provider_lesson1_hint1, R.string.provider_lesson2_hint1, R.string.provider_lesson3_hint1, R.string.provider_lesson4_hint1,
    R.string.provider_lesson5_hint1, R.string.provider_lesson6_hint1, R.string.provider_lesson7_hint1, R.string.provider_lesson8_hint1,
    R.string.provider_lesson9_hint1, R.string.provider_lesson10_hint1, R.string.provider_lesson11_hint1, R.string.provider_lesson12_hint1,
    R.string.provider_lesson13_hint1, R.string.provider_lesson14_hint1, R.string.provider_lesson15_hint1, R.string.provider_lesson16_hint1,
    R.string.provider_lesson17_hint1, R.string.provider_lesson18_hint1, R.string.provider_lesson19_hint1, R.string.provider_lesson20_hint1,
    R.string.provider_lesson21_hint1, R.string.provider_lesson22_hint1, R.string.provider_lesson23_hint1, R.string.provider_lesson24_hint1,
    R.string.provider_lesson25_hint1, R.string.provider_lesson26_hint1
)[n]

internal fun lessonHint2(n: Int): Int = listOf(
    R.string.provider_lesson1_hint2, R.string.provider_lesson2_hint2, R.string.provider_lesson3_hint2, R.string.provider_lesson4_hint2,
    R.string.provider_lesson5_hint2, R.string.provider_lesson6_hint2, R.string.provider_lesson7_hint2, R.string.provider_lesson8_hint2,
    R.string.provider_lesson9_hint2, R.string.provider_lesson10_hint2, R.string.provider_lesson11_hint2, R.string.provider_lesson12_hint2,
    R.string.provider_lesson13_hint2, R.string.provider_lesson14_hint2, R.string.provider_lesson15_hint2, R.string.provider_lesson16_hint2,
    R.string.provider_lesson17_hint2, R.string.provider_lesson18_hint2, R.string.provider_lesson19_hint2, R.string.provider_lesson20_hint2,
    R.string.provider_lesson21_hint2, R.string.provider_lesson22_hint2, R.string.provider_lesson23_hint2, R.string.provider_lesson24_hint2,
    R.string.provider_lesson25_hint2, R.string.provider_lesson26_hint2
)[n]

internal fun lessonDone(n: Int): Int = listOf(
    R.string.provider_lesson1_done, R.string.provider_lesson2_done, R.string.provider_lesson3_done, R.string.provider_lesson4_done,
    R.string.provider_lesson5_done, R.string.provider_lesson6_done, R.string.provider_lesson7_done, R.string.provider_lesson8_done,
    R.string.provider_lesson9_done, R.string.provider_lesson10_done, R.string.provider_lesson11_done, R.string.provider_lesson12_done,
    R.string.provider_lesson13_done, R.string.provider_lesson14_done, R.string.provider_lesson15_done, R.string.provider_lesson16_done,
    R.string.provider_lesson17_done, R.string.provider_lesson18_done, R.string.provider_lesson19_done, R.string.provider_lesson20_done,
    R.string.provider_lesson21_done, R.string.provider_lesson22_done, R.string.provider_lesson23_done, R.string.provider_lesson24_done,
    R.string.provider_lesson25_done, R.string.provider_lesson26_done
)[n]

@StringRes
internal fun figureTitle(f: Figure): Int = when (f) {
    Figure.DELIVERED -> R.string.provider_figure_delivered
    Figure.VOICE -> R.string.provider_figure_voice
    Figure.LEAK -> R.string.provider_figure_leak
    Figure.ATTACK -> R.string.provider_figure_attack
    Figure.VOICE_WAIT -> R.string.provider_figure_voice_wait
    Figure.PROCESSOR -> R.string.provider_figure_processor
    Figure.ADDRESSES -> R.string.provider_figure_addresses
    Figure.PEERED -> R.string.provider_figure_peered
    Figure.ONLINE -> R.string.provider_figure_online
    Figure.SESSIONS -> R.string.provider_figure_sessions
    Figure.TANGLE -> R.string.provider_figure_tangle
    Figure.DEGREES -> R.string.provider_figure_degrees
    Figure.DARK -> R.string.provider_figure_dark
    Figure.TORN -> R.string.provider_figure_torn
    Figure.SPOILED -> R.string.provider_figure_spoiled
    Figure.CUTS -> R.string.provider_figure_cuts
}

internal fun figureValue(f: Figure, v: Double): String = when (f) {
    // 94.6 is not 95 yet, and the player must see why the task is not done.
    Figure.DELIVERED, Figure.VOICE, Figure.PEERED, Figure.DARK, Figure.TORN -> "${kotlin.math.floor(v + 1e-6).toInt()}%"
    Figure.PROCESSOR, Figure.TANGLE, Figure.SPOILED -> "${v.roundToInt()}%"
    Figure.DEGREES -> AppText.get(R.string.provider_degrees, kotlin.math.ceil(v - 1e-6).toInt())
    Figure.VOICE_WAIT -> AppText.get(R.string.provider_figure_ms, v.roundToInt())
    Figure.LEAK, Figure.ATTACK -> speed(v)
    else -> v.roundToInt().toString()
}

@StringRes
internal fun hallTitle(v: Hall): Int = when (v) {
    Hall.FACTORY -> R.string.provider_hall_factory
    Hall.HOSPITAL -> R.string.provider_hall_hospital
    Hall.UNIVERSITY -> R.string.provider_hall_university
    Hall.WAREHOUSE -> R.string.provider_hall_warehouse
}

@StringRes
internal fun hallText(v: Hall): Int = when (v) {
    Hall.FACTORY -> R.string.provider_hall_text_factory
    Hall.HOSPITAL -> R.string.provider_hall_text_hospital
    Hall.UNIVERSITY -> R.string.provider_hall_text_university
    Hall.WAREHOUSE -> R.string.provider_hall_text_warehouse
}

@StringRes
internal fun moduleTitle(v: Module): Int = when (v) {
    Module.COPPER -> R.string.provider_module_copper
    Module.MULTIMODE -> R.string.provider_module_multimode
    Module.SINGLEMODE -> R.string.provider_module_singlemode
}

@StringRes
internal fun gearTitle(v: GearKind): Int = when (v) {
    GearKind.ORGANIZER -> R.string.provider_gear_organizer
    GearKind.COMB -> R.string.provider_gear_comb
    GearKind.UPS -> R.string.provider_gear_ups
    GearKind.FAN -> R.string.provider_gear_fan
}

@StringRes
internal fun gearAbout(v: GearKind): Int = when (v) {
    GearKind.ORGANIZER -> R.string.provider_gear_about_organizer
    GearKind.COMB -> R.string.provider_gear_about_comb
    GearKind.UPS -> R.string.provider_gear_about_ups
    GearKind.FAN -> R.string.provider_gear_about_fan
}

@StringRes
internal fun roomName(v: RoomKind): Int = when (v) {
    RoomKind.OFFICE -> R.string.provider_room_kind_office
    RoomKind.STORE -> R.string.provider_room_kind_store
    RoomKind.ASSEMBLY -> R.string.provider_room_kind_assembly
    RoomKind.FOUNDRY -> R.string.provider_room_kind_foundry
    RoomKind.CORRIDOR -> R.string.provider_room_kind_corridor
    RoomKind.WARD -> R.string.provider_room_kind_ward
    RoomKind.RECEPTION -> R.string.provider_room_kind_reception
    RoomKind.XRAY -> R.string.provider_room_kind_xray
    RoomKind.SURGERY -> R.string.provider_room_kind_surgery
    RoomKind.LECTURE -> R.string.provider_room_kind_lecture
    RoomKind.LIBRARY -> R.string.provider_room_kind_library
    RoomKind.LAB -> R.string.provider_room_kind_lab
    RoomKind.DEAN -> R.string.provider_room_kind_dean
    RoomKind.SORTING -> R.string.provider_room_kind_sorting
    RoomKind.DOCK -> R.string.provider_room_kind_dock
    RoomKind.COLD -> R.string.provider_room_kind_cold
}

@StringRes
internal fun runTitle(v: RunKind): Int = when (v) {
    RunKind.COPPER -> R.string.provider_run_copper
    RunKind.SHIELDED -> R.string.provider_run_shielded
    RunKind.FIBRE -> R.string.provider_run_fibre
}

@StringRes
internal fun runAbout(v: RunKind): Int = when (v) {
    RunKind.COPPER -> R.string.provider_run_about_copper
    RunKind.SHIELDED -> R.string.provider_run_about_shielded
    RunKind.FIBRE -> R.string.provider_run_about_fibre
}

@StringRes
internal fun roleTitle(v: Role): Int = when (v) {
    Role.FOUNDER -> R.string.provider_role_founder
    Role.FITTER -> R.string.provider_role_fitter
    Role.ENGINEER -> R.string.provider_role_engineer
    Role.SALES -> R.string.provider_role_sales
}

@StringRes
internal fun roleAbout(v: Role): Int = when (v) {
    Role.FOUNDER -> R.string.provider_role_about_founder
    Role.FITTER -> R.string.provider_role_about_fitter
    Role.ENGINEER -> R.string.provider_role_about_engineer
    Role.SALES -> R.string.provider_role_about_sales
}

@StringRes
internal fun levelTitle(v: Level): Int = when (v) {
    Level.DEVICE -> R.string.provider_level_device
    Level.RACK -> R.string.provider_level_rack
    Level.BUILDING -> R.string.provider_level_building
    Level.CITY -> R.string.provider_level_city
    Level.COMPANY -> R.string.provider_level_company
}

/** The question, its story and the answers. The name of a person or a point goes into the first two. */
internal fun decisionTexts(v: DecisionKind): List<Int> = when (v) {
    DecisionKind.RAISE -> listOf(R.string.provider_decision_raise, R.string.provider_decision_raise_text, R.string.provider_decision_raise_0, R.string.provider_decision_raise_1, R.string.provider_decision_raise_2)
    DecisionKind.TIRED -> listOf(R.string.provider_decision_tired, R.string.provider_decision_tired_text, R.string.provider_decision_tired_0, R.string.provider_decision_tired_1, R.string.provider_decision_tired_2)
    DecisionKind.DIGGERS -> listOf(R.string.provider_decision_diggers, R.string.provider_decision_diggers_text, R.string.provider_decision_diggers_0, R.string.provider_decision_diggers_1)
    DecisionKind.SHARED -> listOf(R.string.provider_decision_shared, R.string.provider_decision_shared_text, R.string.provider_decision_shared_0, R.string.provider_decision_shared_1, R.string.provider_decision_shared_2)
    DecisionKind.RIVAL -> listOf(R.string.provider_decision_rival, R.string.provider_decision_rival_text, R.string.provider_decision_rival_0, R.string.provider_decision_rival_1, R.string.provider_decision_rival_2)
    DecisionKind.GUARANTEE -> listOf(R.string.provider_decision_guarantee, R.string.provider_decision_guarantee_text, R.string.provider_decision_guarantee_0, R.string.provider_decision_guarantee_1)
    DecisionKind.POACH -> listOf(R.string.provider_decision_poach, R.string.provider_decision_poach_text, R.string.provider_decision_poach_0, R.string.provider_decision_poach_1, R.string.provider_decision_poach_2)
    DecisionKind.COURSE -> listOf(R.string.provider_decision_course, R.string.provider_decision_course_text, R.string.provider_decision_course_0, R.string.provider_decision_course_1)
    DecisionKind.HOT -> listOf(R.string.provider_decision_hot, R.string.provider_decision_hot_text, R.string.provider_decision_hot_0, R.string.provider_decision_hot_1)
    DecisionKind.JOINT -> listOf(R.string.provider_decision_joint, R.string.provider_decision_joint_text, R.string.provider_decision_joint_0, R.string.provider_decision_joint_1)
    DecisionKind.CONFERENCE -> listOf(R.string.provider_decision_conference, R.string.provider_decision_conference_text, R.string.provider_decision_conference_0, R.string.provider_decision_conference_1)
    DecisionKind.POLES -> listOf(R.string.provider_decision_poles, R.string.provider_decision_poles_text, R.string.provider_decision_poles_0, R.string.provider_decision_poles_1, R.string.provider_decision_poles_2)
    DecisionKind.NIGHT -> listOf(R.string.provider_decision_night, R.string.provider_decision_night_text, R.string.provider_decision_night_0, R.string.provider_decision_night_1, R.string.provider_decision_night_2)
    DecisionKind.INSPECTOR -> listOf(R.string.provider_decision_inspector, R.string.provider_decision_inspector_text, R.string.provider_decision_inspector_0, R.string.provider_decision_inspector_1, R.string.provider_decision_inspector_2)
    DecisionKind.DEADLINE -> listOf(R.string.provider_decision_deadline, R.string.provider_decision_deadline_text, R.string.provider_decision_deadline_0, R.string.provider_decision_deadline_1)
    DecisionKind.SPARE -> listOf(R.string.provider_decision_spare, R.string.provider_decision_spare_text, R.string.provider_decision_spare_0, R.string.provider_decision_spare_1)
}

private val NAMES = listOf(R.string.provider_role_founder, R.string.provider_worker1, R.string.provider_worker2, R.string.provider_worker3, R.string.provider_worker4, R.string.provider_worker5, R.string.provider_worker6, R.string.provider_worker7, R.string.provider_worker8, R.string.provider_worker9, R.string.provider_worker10, R.string.provider_worker11, R.string.provider_worker12, R.string.provider_worker13, R.string.provider_worker14, R.string.provider_worker15, R.string.provider_worker16, R.string.provider_worker17, R.string.provider_worker18, R.string.provider_worker19, R.string.provider_worker20, R.string.provider_worker21, R.string.provider_worker22, R.string.provider_worker23)
internal fun workerName(name: Int): String = AppText.get(NAMES[name.coerceIn(NAMES.indices)])

/** A node of a big object carries its number: the plan shows the same one. */
internal fun nodeName(w: World, p: Place): String = when {
    p.kind == PlaceKind.CLOSET -> AppText.get(R.string.provider_node_n, p.name) + ", " + w.place(p.parent ?: 0)?.name.orEmpty()
    p.kind == PlaceKind.PLANT -> AppText.get(R.string.provider_node_main) + ", " + p.name
    else -> p.name
}

internal fun metres(m: Int): String = if (m >= 1000 && m % 1000 == 0) AppText.get(R.string.provider_kilometres, m / 1000) else AppText.get(R.string.provider_metres, m)

/** What a job is about: a channel, a room, a rack. */
internal fun jobTitle(w: World, j: Job): String {
    val place = w.place(j.place)?.let { nodeName(w, it) }.orEmpty()
    fun way() = w.wires.firstOrNull { it.id == j.target }?.let { x -> listOf(x.a, x.b).mapNotNull { e -> w.block(e.block)?.let { w.place(it.place)?.name } }.joinToString(" → ") } ?: place
    return when (j.kind) {
        JobKind.CHANNEL -> AppText.get(R.string.provider_job_channel, way())
        JobKind.RUN -> AppText.get(R.string.provider_job_run, Floor.root(w, j.place)?.hall?.let { h -> h.outlets.getOrNull(j.target)?.let { Floor.room(h, it.cell) } }?.let { AppText.get(roomName(it.kind)) } ?: place)
        JobKind.TIDY -> AppText.get(R.string.provider_job_tidy, place)
        JobKind.CUT -> AppText.get(R.string.provider_job_cut)
        JobKind.CORD -> AppText.get(R.string.provider_job_cord, place)
        JobKind.SPLICE -> AppText.get(R.string.provider_job_splice, way())
    }
}

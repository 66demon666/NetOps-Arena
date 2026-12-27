package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.model.AppText

/**
 * A hidden breakdown inside the network. Nobody tells the player what it is: people only complain, and the instruments
 * of [Lab] show what such a breakdown would show. [symptom] is shared by several kinds on purpose. [fix] is the action
 * that removes it.
 */
enum class FaultKind(val where: Where, val symptom: Symptom, val fix: String) {
    BAD_CABLE(Where.CABLE, Symptom.SLOW, AppText.get(R.string.fault_replace_the_cable)),
    DUPLEX(Where.CABLE, Symptom.SLOW, AppText.get(R.string.fault_match_port_speed_and_duplex)),
    PORT_OFF(Where.CABLE, Symptom.DEAD, AppText.get(R.string.fault_turn_on_the_disabled_port)),
    WRONG_VLAN(Where.PLACE, Symptom.DEAD, AppText.get(R.string.fault_give_the_port_its_vlan_back)),
    ROGUE_DHCP(Where.PLACE, Symptom.DEAD, AppText.get(R.string.fault_find_and_disconnect_the_rogue_router)),
    NO_LEASES(Where.GATEWAY, Symptom.DEAD, AppText.get(R.string.fault_extend_the_dhcp_address_pool)),
    DNS(Where.GATEWAY, Symptom.NO_SITES, AppText.get(R.string.fault_fix_dns_forwarding)),
    IP_CONFLICT(Where.SERVER, Symptom.NO_FILES, AppText.get(R.string.fault_separate_the_duplicate_addresses)),
    MTU(Where.TUNNEL, Symptom.BRANCH, AppText.get(R.string.fault_lower_the_tunnel_mtu)),
    NO_ROUTE(Where.GATEWAY, Symptom.BRANCH, AppText.get(R.string.fault_restore_the_route_to_the_branch_network));

    enum class Where { CABLE, PLACE, GATEWAY, SERVER, TUNNEL }

    /** What people say; [title] and [text] take the name of the place instead of {place}. */
    enum class Symptom(val title: String, val text: String) {
        SLOW(AppText.get(R.string.fault_place_everything_works_in_jerks), AppText.get(R.string.fault_place_calls_break_up_pages_and_folders)),
        DEAD(AppText.get(R.string.fault_place_the_network_is_gone), AppText.get(R.string.fault_place_the_computers_have_no_network)),
        NO_SITES(AppText.get(R.string.fault_place_the_internet_does_not_open), AppText.get(R.string.fault_place_not_a_single_website_opens_though)),
        NO_FILES(AppText.get(R.string.fault_place_the_file_server_comes_and_goes), AppText.get(R.string.fault_place_shared_folders_disappear_and_come)),
        BRANCH(AppText.get(R.string.fault_place_the_server_application_hangs), AppText.get(R.string.fault_place_we_do_have_internet_but_the_program))
    }
}

/** [at] is a node, a link of a provider or a cable "a-b"; [who] is the place that complains. */
data class Fault(
    val kind: FaultKind, val at: String, val who: String, val since: Long,
    /** Uid of the open event about it. */
    val ticket: Int? = null,
    /** How many times it was left as it is. */
    val returns: Int = 0,
    /** What the instruments have shown so far: the player's notebook. */
    val readings: List<Reading> = emptyList(),
    val checks: Int = 0
)

data class Reading(val title: String, val lines: List<String>)

enum class Tool { ADDRESS, PING, PING_BIG, TRACE, NAMES, ARP, PORTS, SERVICES }

/** Traffic of the busiest hour, megabits per second. */
data class Flow(val used: Int, val capacity: Int) {
    val percent: Int get() = if (capacity <= 0) 0 else used * 100 / capacity
    val isFull: Boolean get() = percent > 100
}

/** The network as it really is, with its breakdowns: the source of traffic and of everything the instruments show. */
class Lab(private val s: CareerState) {
    private val gateway = Net.gateway(s)
    private val off = s.faults.filter { it.kind == FaultKind.PORT_OFF }.map { it.at }.toSet()
    private val plan = NetView.of(s, s.net)
    /** Cables without the ports that are off. */
    private val real = plan.without(off)

    private fun fault(kind: FaultKind, at: String? = null) = s.faults.firstOrNull { it.kind == kind && (at == null || it.at == at) }

    // ---------- traffic ----------

    /** Load of every cable and link in the busiest hour. */
    val flows: Map<String, Flow> by lazy {
        val used = mutableMapOf<String, Double>()
        fun carry(from: String, to: String, amount: Double) {
            val way = plan.way(from, to) ?: return
            way.forEach { l ->
                val both = if (l.isProvider && l.b == "internet") plan.links.filter { it.isProvider && it.isUp && it.b == "internet" } else listOf(l)
                if (s.net.isSplit && both.size > 1) both.sumOf { capacity(it) }.let { all -> both.forEach { used[it.id] = (used[it.id] ?: 0.0) + amount * capacity(it) / all } }
                else used[l.id] = (used[l.id] ?: 0.0) + amount
            }
        }
        demands.forEach { (from, to, amount) ->
            val wanted = amount * growth(s)
            carry(from, to, if (from in s.net.limited && to == "internet") minOf(wanted, LIMIT.toDouble()) else wanted)
        }
        plan.links.associate { it.id to Flow((used[it.id] ?: 0.0).toInt(), capacity(it)) }
    }

    private fun capacity(l: NetLink): Int {
        val width = if (l.id in s.net.wide) 2 else 1
        val base = if (l.isProvider) (tariffs[l.id] ?: 100) else minOf(ports[l.a] ?: 1000, ports[l.b] ?: 1000)
        return base * width
    }

    private fun jam(l: NetLink): Int = (flows[l.id]?.percent ?: 0) - 100

    // ---------- instruments ----------

    private fun net(place: String) = "10.${if (place == "branch_office") 50 else s.net.vlan(place)}.0"
    private fun ip(node: String): String = when (node) {
        "internet" -> "8.8.8.8"
        "dc" -> "172.16.5.10"
        gateway -> "10.1.0.1"
        "branch_router" -> "10.50.0.1"
        "server1" -> "${net(node)}.10"
        "backup_srv" -> "${net(node)}.11"
        else -> "${net(node)}.${20 + plan.nodes.indexOfFirst { it.id == node }}"
    }
    private fun mac(node: String): String = "3c:5a:b4:10:0${plan.nodes.indexOfFirst { it.id == node } / 10}:${10 + plan.nodes.indexOfFirst { it.id == node }}"
    private fun name(id: String) = plan.name(id)

    private enum class Lease { FINE, NO_CABLE, NONE, FOREIGN }

    private fun lease(place: String): Lease = when {
        plan.nodes.firstOrNull { it.id == place }?.kind != NodeKind.PLACE -> if (real.links.none { it.a == place || it.b == place }) Lease.NO_CABLE else Lease.FINE
        real.links.none { it.isUp && (it.a == place || it.b == place) } -> Lease.NO_CABLE
        fault(FaultKind.ROGUE_DHCP, place) != null -> Lease.FOREIGN
        fault(FaultKind.WRONG_VLAN, place) != null -> Lease.NONE
        place != "branch_office" && (fault(FaultKind.NO_LEASES) != null || real.way(place, gateway) == null) -> Lease.NONE
        else -> Lease.FINE
    }

    /** Percent of lost packets and milliseconds of the answer; null when there is no way at all. */
    private fun answer(from: String, to: String, isBig: Boolean): Pair<Int, Int>? {
        if (lease(from) != Lease.FINE) return null
        val way = real.way(from, to) ?: return null
        if (fault(FaultKind.WRONG_VLAN, to) != null) return null
        val ends = setOf(from, to)
        if ("branch_office" in ends && "internet" !in ends && gateway !in ends && "branch_router" !in ends && fault(FaultKind.NO_ROUTE) != null) return null
        if (isBig && fault(FaultKind.MTU) != null && way.any { it.id == "branch_vpn" }) return null
        var passed = 1.0
        var ms = way.size
        way.forEach { l ->
            if (fault(FaultKind.BAD_CABLE, l.id) != null) { passed *= 0.7; ms += 30 }
            if (fault(FaultKind.DUPLEX, l.id) != null) { passed *= if (isBig) 0.45 else 0.97; ms += if (isBig) 160 else 4 }
            if (jam(l) > 0) { passed *= 0.9; ms += 180 }
            if (l.isProvider) ms += if (l.id == "branch_vpn") 24 else 9
        }
        if (to == "server1" && fault(FaultKind.IP_CONFLICT) != null) passed *= 0.5
        return (100 - passed * 100).toInt() to ms
    }

    /** From where a tool can be used. */
    fun sources(tool: Tool): List<String> = plan.nodes.filter {
        when (tool) {
            Tool.ADDRESS, Tool.PING, Tool.PING_BIG, Tool.TRACE, Tool.NAMES -> it.kind == NodeKind.PLACE
            Tool.ARP -> it.kind == NodeKind.PLACE && it.id != "branch_office" || it.id == gateway
            Tool.PORTS -> it.kind == NodeKind.SWITCH || it.kind == NodeKind.ROUTER
            Tool.SERVICES -> it.id == gateway
        } && plan.isUp(it.id)
    }.map { it.id }

    /** What a tool can be pointed at; empty when it needs no target. */
    fun targets(tool: Tool): List<String> = if (tool != Tool.PING && tool != Tool.PING_BIG && tool != Tool.TRACE) emptyList()
        else listOf(gateway, "internet", "server1", "branch_office", "dc").filter { it in plan }

    fun read(tool: Tool, from: String, to: String?): Reading {
        val target = to ?: gateway
        val towards = "${name(from)} → ${name(target)}"
        return when (tool) {
            Tool.ADDRESS -> Reading("ipconfig: ${name(from)}", address(from))
            Tool.PING -> Reading("ping: $towards", ping(from, target, false))
            Tool.PING_BIG -> Reading(AppText.get(R.string.fault_ping_1472_bytes, towards), ping(from, target, true))
            Tool.TRACE -> Reading("tracert: $towards", trace(from, target))
            Tool.NAMES -> Reading("nslookup: ${name(from)}", names(from))
            Tool.ARP -> Reading("arp -a: ${name(from)}", arp(from))
            Tool.PORTS -> Reading(AppText.get(R.string.fault_ports, name(from)), ports(from))
            Tool.SERVICES -> Reading(AppText.get(R.string.fault_services, name(from)), services())
        }
    }

    private fun address(place: String): List<String> = when (lease(place)) {
        Lease.NO_CABLE -> listOf(AppText.get(R.string.fault_state_media_disconnected))
        Lease.NONE -> listOf("IPv4: 169.254.${30 + plan.nodes.indexOfFirst { it.id == place }}.17", AppText.get(R.string.fault_mask_255_255_0_0), AppText.get(R.string.fault_gateway_none), AppText.get(R.string.fault_dhcp_server_no_reply))
        Lease.FOREIGN -> listOf("IPv4: 192.168.1.104", AppText.get(R.string.fault_mask_255_255_255_0), AppText.get(R.string.fault_gateway_192_168_1_1), "DNS: 192.168.1.1", AppText.get(R.string.fault_dhcp_server_192_168_1_1))
        Lease.FINE -> (if (place == "branch_office") "10.50.0.1" else "${net(place)}.1").let { gw -> listOf("IPv4: ${ip(place)}", AppText.get(R.string.fault_mask_255_255_255_0), AppText.get(R.string.fault_gateway, gw), "DNS: $gw", AppText.get(R.string.fault_dhcp_server, gw)) }
    }

    private fun ping(from: String, to: String, isBig: Boolean): List<String> {
        val size = if (isBig) 1472 else 32
        val head = AppText.get(R.string.fault_pinging_bytes_100_packets, ip(to), size)
        if (lease(from) == Lease.NO_CABLE || lease(from) == Lease.NONE) return listOf(head, AppText.get(R.string.fault_transmit_failed_general_failure))
        if (lease(from) == Lease.FOREIGN) return listOf(head, if (to == "internet") AppText.get(R.string.fault_request_timed_out) else AppText.get(R.string.fault_reply_from_192_168_1_1_destination_host))
        val (lost, ms) = answer(from, to, isBig) ?: return listOf(head, AppText.get(R.string.fault_request_timed_out), AppText.get(R.string.fault_lost_100))
        return listOf(head, AppText.get(R.string.fault_lost, lost), AppText.get(R.string.fault_reply_time_ms, ms))
    }

    /** Only routers show themselves on the way; switches are not seen. */
    private fun trace(from: String, to: String): List<String> {
        if (lease(from) == Lease.NO_CABLE || lease(from) == Lease.NONE) return listOf(AppText.get(R.string.fault_transmit_failed_general_failure))
        if (lease(from) == Lease.FOREIGN) return listOf("1  192.168.1.1", "2  * * *")
        val routers = real.nodesOn(from, to).ifEmpty { real.nodesOn(from, gateway) }.filter { id -> plan.nodes.first { it.id == id }.kind == NodeKind.ROUTER }
        val hops = (routers + to).distinct()
        val lines = hops.mapIndexed { i, hop -> answer(from, hop, false)?.let { (lost, ms) -> AppText.get(R.string.fault_ms, i + 1, ip(hop), ms) + if (lost > 0) AppText.get(R.string.fault_loss, lost) else "" } ?: "${i + 1}  * * *" }
        return if (answer(from, to, false) == null && fault(FaultKind.NO_ROUTE) != null && routers.isNotEmpty()) lines.dropLast(1) + AppText.get(R.string.fault_destination_net_unreachable, lines.size, ip(gateway)) else lines
    }

    private fun names(from: String): List<String> {
        val server = if (lease(from) == Lease.FOREIGN) "192.168.1.1" else if (from == "branch_office") "10.50.0.1" else "${net(from)}.1"
        val works = answer(from, "internet", false) != null && fault(FaultKind.DNS) == null
        return listOf(AppText.get(R.string.fault_server, server), if (works) "example.com → 93.184.215.14" else AppText.get(R.string.fault_example_com_request_timed_out))
    }

    private fun arp(from: String): List<String> {
        if (from != gateway && lease(from) == Lease.FOREIGN) return listOf("192.168.1.1  c8:3a:35:7e:02:11")
        if (from != gateway && lease(from) != Lease.FINE) return listOf(AppText.get(R.string.fault_no_entries))
        val seen = plan.nodes.filter { it.kind == NodeKind.SERVER && (from == gateway || s.net.vlan(it.id) == s.net.vlan(from)) && real.way(from, it.id) != null && fault(FaultKind.WRONG_VLAN, it.id) == null }
        return listOf("${net(from.takeIf { it != gateway } ?: "accounting")}.1  ${mac(gateway)}") + seen.flatMap { n ->
            val own = "${ip(n.id)}  ${mac(n.id)}"
            if (n.id == "server1" && fault(FaultKind.IP_CONFLICT) != null) listOf(own, AppText.get(R.string.fault_90_4e_91_c2_7f_03_a_minute_ago, ip(n.id))) else listOf(own)
        }
    }

    private fun ports(device: String): List<String> {
        if (plan.nodes.first { it.id == device }.kind == NodeKind.SWITCH && !Net.isManaged(s, device)) return listOf(AppText.get(R.string.fault_an_unmanaged_device_no_counters_and_no))
        return plan.links.filter { it.a == device || it.b == device }.flatMap { l ->
            val other = if (l.a == device) l.b else l.a
            val vlan = if (plan.nodes.first { it.id == other }.hasVlan && other != "branch_office") ", VLAN ${if (fault(FaultKind.WRONG_VLAN, other) != null) 99 else s.net.vlan(other)}" else ""
            val speed = (flows[l.id]?.capacity ?: 0).let { if (l.id in s.net.wide && !l.isProvider) "2×${it / 2}" else "$it" }
            listOf(
                "→ ${name(other)}: " + when {
                    l.id in off -> "err-disabled"
                    !l.isUp || !plan.isUp(other) -> AppText.get(R.string.fault_no_link)
                    fault(FaultKind.DUPLEX, l.id) != null -> AppText.get(R.string.fault_100_mbit_s_half, vlan)
                    else -> AppText.get(R.string.fault_mbit_s_full, speed, vlan)
                },
                AppText.get(R.string.fault_crc_late_collisions_load, if (fault(FaultKind.BAD_CABLE, l.id) != null) AppText.get(R.string.fault_18_432) else "0", if (fault(FaultKind.DUPLEX, l.id) != null) "912" else "0", if (l.id in off) 0 else flows[l.id]?.percent ?: 0)
            )
        }
    }

    private fun services(): List<String> = buildList {
        add(AppText.get(R.string.fault_dhcp_leased_of_230_addresses, if (fault(FaultKind.NO_LEASES) != null) 230 else 40 + 8 * plan.nodes.count { it.kind == NodeKind.PLACE }))
        add(AppText.get(R.string.fault_dns_queries_without_an_answer, if (fault(FaultKind.DNS) != null) "100%" else "0%"))
        add(AppText.get(R.string.fault_routes))
        add("   0.0.0.0/0 → " + plan.links.filter { it.isProvider && it.isUp && it.b == "internet" }.let { l -> if (s.net.isSplit) l else l.take(1) }.joinToString { name(it.id) }.ifEmpty { AppText.get(R.string.fault_none) })
        plan.nodes.filter { it.hasVlan && it.id != "branch_office" }.map { s.net.vlan(it.id) }.distinct().sorted().forEach { add(AppText.get(R.string.fault_10_0_0_24_own_port, it)) }
        if ("branch_office" in plan) {
            if (fault(FaultKind.NO_ROUTE) == null) add(AppText.get(R.string.fault_10_50_0_0_24_tunnel_to_the_branch))
            add(AppText.get(R.string.fault_tunnel_to_the_branch_mtu_the_link_below_it, if (fault(FaultKind.MTU) != null) 1500 else 1400))
        }
    }

    // ---------- breakdowns ----------

    /** Places that feel a breakdown of this kind at this point. */
    fun affected(kind: FaultKind, at: String): List<String> {
        val places = plan.nodes.filter { it.kind == NodeKind.PLACE }.map { it.id }
        fun uses(place: String, to: String, link: String) = plan.way(place, to)?.any { it.id == link } == true
        return when (kind) {
            FaultKind.BAD_CABLE, FaultKind.DUPLEX -> places.filter { uses(it, "internet", at) || uses(it, "server1", at) }
            FaultKind.PORT_OFF -> plan.without(setOf(at)).let { v -> places.filter { p -> listOf("internet", "server1").any { plan.reach(p, it) && !v.reach(p, it) } } }
            FaultKind.WRONG_VLAN, FaultKind.ROGUE_DHCP -> places.filter { it == at && plan.reach(it, "internet") }
            FaultKind.NO_LEASES -> places.filter { it != "branch_office" && plan.reach(it, "internet") }
            FaultKind.DNS -> places.filter { plan.reach(it, "internet") }
            FaultKind.IP_CONFLICT -> places.filter { plan.reach(it, "server1") }
            FaultKind.MTU, FaultKind.NO_ROUTE -> places.filter { it == "branch_office" && plan.reach(it, "server1") }
        }
    }

    /** Points where a fix or a breakdown of this kind makes sense. */
    fun points(kind: FaultKind): List<String> = when (kind.where) {
        FaultKind.Where.CABLE -> plan.links.filter { !it.isProvider }.filter { l ->
            // A switch without management has no settings that could go wrong.
            kind == FaultKind.BAD_CABLE || listOf(l.a, l.b).any { id -> plan.nodes.any { it.id == id && (it.kind == NodeKind.SWITCH && Net.isManaged(s, id) || it.kind == NodeKind.ROUTER) } }
        }.map { it.id }
        FaultKind.Where.PLACE -> plan.nodes.filter { n ->
            n.kind == NodeKind.PLACE && n.id != "branch_office" && (kind != FaultKind.WRONG_VLAN || plan.links.any { l -> (l.a == n.id || l.b == n.id) && Net.isManaged(s, if (l.a == n.id) l.b else l.a) })
        }.map { it.id }
        FaultKind.Where.GATEWAY -> listOf(gateway).filter { kind != FaultKind.NO_ROUTE || "branch_office" in plan }
        FaultKind.Where.SERVER -> listOf("server1").filter { it in plan }
        FaultKind.Where.TUNNEL -> listOf("branch_vpn").filter { id -> plan.links.any { it.id == id } }
    }

    fun nameOf(point: String): String = plan.links.firstOrNull { it.id == point }?.let { l -> if (l.isProvider) name(l.id) else "${name(l.a)} – ${name(l.b)}" } ?: name(point)

    /** Everything that can break now so that somebody notices. */
    fun candidates(): List<Pair<FaultKind, String>> = FaultKind.entries.flatMap { k ->
        points(k).filter { at -> s.faults.none { it.at == at || it.kind == k } && affected(k, at).isNotEmpty() && !(k == FaultKind.BAD_CABLE && hasTwin(at)) }.map { k to it }
    }

    /** Two cables in a row between devices without counters look the same through every instrument, so neither breaks. */
    private fun hasTwin(cable: String): Boolean {
        fun isBlind(l: NetLink) = listOf(l.a, l.b).none { id -> plan.nodes.first { it.id == id }.kind.let { it == NodeKind.ROUTER || it == NodeKind.SWITCH && Net.isManaged(s, id) } }
        val blind = plan.links.filter { !it.isProvider && isBlind(it) }.map { it.id }
        return cable in blind && affected(FaultKind.BAD_CABLE, cable).let { mine -> blind.any { it != cable && affected(FaultKind.BAD_CABLE, it) == mine } }
    }

    companion object {
        const val LIMIT = 10
        /** Speed of the fastest port, when it is not a gigabit. */
        private val ports = mapOf("router1" to 100, "mini1" to 100, "wifi1" to 300)
        private val tariffs = mapOf("isp1" to 100, "isp2" to 200, "branch_vpn" to 50, "dc_link" to 1000)
        private val demands = listOf(
            Triple("accounting", "internet", 9.0), Triple("sales", "internet", 16.0), Triple("guests", "internet", 24.0), Triple("meeting", "internet", 10.0),
            Triple("floor2", "internet", 22.0), Triple("pharmacy", "internet", 4.0), Triple("branch_office", "internet", 8.0),
            Triple("accounting", "server1", 25.0), Triple("sales", "server1", 30.0), Triple("floor2", "server1", 35.0), Triple("branch_office", "server1", 12.0),
            Triple("server1", "backup_srv", 220.0), Triple("sales", "dc", 90.0), Triple("floor2", "dc", 110.0)
        )

        /** The company uses the network more with every day. */
        fun growth(s: CareerState): Double = (1 + (s.time / DAY) * 0.07).coerceAtMost(2.8)
    }
}

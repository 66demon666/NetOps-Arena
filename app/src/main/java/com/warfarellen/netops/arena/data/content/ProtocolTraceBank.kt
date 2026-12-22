package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.data.content.trace.bgpTrace
import com.warfarellen.netops.arena.data.content.trace.dhcpTrace
import com.warfarellen.netops.arena.data.content.trace.ospfTrace
import com.warfarellen.netops.arena.data.content.trace.tcpTrace
import com.warfarellen.netops.arena.model.ProtocolTrace

/** Built-in message-by-message protocol runs for the step debugger (states follow the RFC state machines). */
object ProtocolTraceBank {
    val traces: List<ProtocolTrace> = listOf(tcpTrace(), dhcpTrace(), ospfTrace(), bgpTrace())

    fun byId(id: String): ProtocolTrace? = traces.firstOrNull { it.id == id }
}

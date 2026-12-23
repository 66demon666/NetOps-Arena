package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/**
 * One cell of a drawn header. [bits] is 0 when the size is unknown.
 * [id] is empty for cells that only show the structure (reserved bits, variable parts): they can't be edited.
 * [field] is set when the task asks for a certain value here.
 */
@Immutable
data class HeaderCell(
    val name: String,
    val bits: Int,
    val field: BuilderField? = null,
    val id: String = "",
    val kind: FieldKind = FieldKind.NUMBER,
    /** What the cell holds until the learner changes it. Empty: the cell starts without a value. */
    val default: String = "",
    /** Names of the bits for [FieldKind.FLAGS]. */
    val flags: List<String> = emptyList()
) {
    val editable: Boolean get() = id.isNotEmpty()
}

/**
 * Real layouts of well-known headers, so the packet builder can draw a header the way RFCs do, put the fields
 * of a task in their true places and let the learner edit every other cell too. A field the layout doesn't know
 * is drawn in a row of its own.
 */
object PacketHeaders {

    /** Written by the network stack itself; the learner may still override it. */
    const val AUTO = "авто"

    private class Cell(
        val name: String, val bits: Int, vararg val ids: String,
        val kind: FieldKind = FieldKind.NUMBER, val default: String = "", val flags: List<String> = emptyList()
    )

    private val tcpFlags = listOf("CWR", "ECE", "URG", "ACK", "PSH", "RST", "SYN", "FIN")
    private val ipFlags = listOf("DF", "MF")
    private val dnsFlags = listOf("AA", "TC", "RD", "RA", "AD", "CD")

    private val icmp = listOf(
        listOf(Cell("Тип", 8, "type"), Cell("Код", 8, "code"), Cell("Checksum", 16, "checksum", default = AUTO)),
        listOf(Cell("Идентификатор", 16, "id", "identifier", "echoid"), Cell("Номер", 16, "seq", "sequence", "sequencenumber"))
    )
    private val icmp6 = listOf(icmp[0], listOf(Cell("Содержимое зависит от типа", 32)))

    private val layouts: Map<String, List<List<Cell>>> = mapOf(
        "eth" to listOf(
            listOf(Cell("MAC назначения", 48, "dst", "dstmac", "destination", kind = FieldKind.MAC), Cell("MAC источника", 48, "src", "srcmac", "source", kind = FieldKind.MAC)),
            listOf(Cell("EtherType", 16, "ethertype", "type", kind = FieldKind.HEX))
        ),
        "vlan" to listOf(
            listOf(Cell("PCP", 3, "pcp", "priority", default = "0"), Cell("DEI", 1, "dei", default = "0"), Cell("VLAN ID", 12, "vid", "vlanid", "vlan"), Cell("EtherType", 16, "ethertype", "type", kind = FieldKind.HEX))
        ),
        "mpls" to listOf(
            listOf(Cell("Метка", 20, "label"), Cell("TC", 3, "tc", "exp", default = "0"), Cell("S", 1, "s", "bos"), Cell("TTL", 8, "ttl", default = "64"))
        ),
        "arp" to listOf(
            listOf(Cell("Тип сети", 16, "htype", "hardwaretype", default = "1"), Cell("Тип протокола", 16, "ptype", "protocoltype", kind = FieldKind.HEX, default = "0x0800")),
            listOf(Cell("Длина MAC", 8, "hlen", default = "6"), Cell("Длина IP", 8, "plen", default = "4"), Cell("Код операции", 16, "opcode", "oper", "op", "operation")),
            listOf(Cell("MAC отправителя", 48, "sha", "sendermac", kind = FieldKind.MAC), Cell("IP отправителя", 32, "spa", "senderip", kind = FieldKind.IP4)),
            listOf(Cell("MAC цели", 48, "tha", "targetmac", kind = FieldKind.MAC), Cell("IP цели", 32, "tpa", "targetip", kind = FieldKind.IP4))
        ),
        "ip4" to listOf(
            listOf(Cell("Вер.", 4, "version", default = "4"), Cell("IHL", 4, "ihl", default = "5"), Cell("DSCP", 6, "dscp", "tos", default = "0"), Cell("ECN", 2, "ecn", default = "0"), Cell("Длина пакета", 16, "length", "totallength", default = AUTO)),
            listOf(Cell("Идентификатор", 16, "identification", "id", default = AUTO), Cell("Флаги", 3, "flags", kind = FieldKind.FLAGS, default = "0", flags = ipFlags), Cell("Смещение", 13, "fragmentoffset", "offset", default = "0")),
            listOf(Cell("TTL", 8, "ttl", default = "64"), Cell("Protocol", 8, "protocol", "proto"), Cell("Checksum", 16, "checksum", default = AUTO)),
            listOf(Cell("IP источника", 32, "src", "srcip", "source", kind = FieldKind.IP4)),
            listOf(Cell("IP назначения", 32, "dst", "dstip", "destination", kind = FieldKind.IP4))
        ),
        "ip6" to listOf(
            listOf(Cell("Вер.", 4, "version", default = "6"), Cell("DSCP", 6, "dscp", "trafficclass", default = "0"), Cell("ECN", 2, "ecn", default = "0"), Cell("Метка потока", 20, "flowlabel", default = "0")),
            listOf(Cell("Длина данных", 16, "length", "payloadlength", default = AUTO), Cell("Next Header", 8, "nexthdr", "nextheader", "protocol"), Cell("Hop Limit", 8, "hoplimit", "ttl", default = "64")),
            listOf(Cell("IP источника", 128, "src", "srcip", "source", kind = FieldKind.IP6)),
            listOf(Cell("IP назначения", 128, "dst", "dstip", "destination", kind = FieldKind.IP6))
        ),
        "icmp" to icmp,
        "icmp6" to icmp6,
        "tcp" to listOf(
            listOf(Cell("Порт источника", 16, "sport", "srcport", "sourceport"), Cell("Порт назначения", 16, "dport", "dstport", "destinationport", "port")),
            listOf(Cell("Номер последовательности", 32, "seq", "sequence", "sequencenumber")),
            listOf(Cell("Номер подтверждения", 32, "ack", "acknowledgment", "acknum")),
            listOf(Cell("Длина", 4, "dataoffset", "offset", default = AUTO), Cell("Резерв", 4), Cell("Флаги", 8, "flags", kind = FieldKind.FLAGS, flags = tcpFlags), Cell("Окно", 16, "window", default = "64240")),
            listOf(Cell("Checksum", 16, "checksum", default = AUTO), Cell("Urgent Pointer", 16, "urgent", "urgentpointer", default = "0"))
        ),
        "udp" to listOf(
            listOf(Cell("Порт источника", 16, "sport", "srcport", "sourceport"), Cell("Порт назначения", 16, "dport", "dstport", "destinationport", "port")),
            listOf(Cell("Длина", 16, "length", default = AUTO), Cell("Checksum", 16, "checksum", default = AUTO))
        ),
        "rtp" to listOf(
            listOf(Cell("Вер.", 2, "version", default = "2"), Cell("CC", 4, "cc", default = "0"), Cell("M", 1, "marker", "m", default = "0"), Cell("Тип данных", 7, "pt", "payloadtype"), Cell("Номер", 16, "seq", "sequence", "sequencenumber")),
            listOf(Cell("Метка времени", 32, "timestamp")),
            listOf(Cell("SSRC, источник потока", 32, "ssrc", kind = FieldKind.HEX))
        ),
        "vxlan" to listOf(
            listOf(Cell("Флаги", 8, "flags", kind = FieldKind.HEX, default = "0x08"), Cell("Резерв", 24)),
            listOf(Cell("VNI", 24, "vni"), Cell("Резерв", 8))
        ),
        "dns" to listOf(
            listOf(Cell("ID", 16, "id", "transactionid", default = AUTO), Cell("QR", 1, "qr"), Cell("Opcode", 4, "opcode", default = "0"), Cell("Флаги", 7, "flags", kind = FieldKind.FLAGS, flags = dnsFlags), Cell("RCODE", 4, "rcode", default = "0")),
            listOf(Cell("Счётчики записей", 64)),
            listOf(Cell("Имя (QNAME)", 0, "qname", "name", kind = FieldKind.TEXT)),
            listOf(Cell("QTYPE", 16, "qtype", "type"), Cell("QCLASS", 16, "qclass", "class", default = "1"))
        ),
        "dhcp" to listOf(
            listOf(Cell("op", 8, "op", "opcode"), Cell("htype", 8, "htype", default = "1"), Cell("hlen", 8, "hlen", default = "6"), Cell("hops", 8, "hops", default = "0")),
            listOf(Cell("Номер обмена (xid)", 32, "xid", kind = FieldKind.HEX)),
            listOf(Cell("Адреса и имена клиента и сервера", 0)),
            listOf(Cell("Опции", 0, "options", kind = FieldKind.TEXT))
        ),
        "tls" to listOf(
            listOf(Cell("Тип записи", 8, "rectype", "recordtype", "contenttype", "type"), Cell("Версия", 16, "version", kind = FieldKind.HEX, default = "0x0303"), Cell("Длина", 16, "length", default = AUTO))
        ),
        "ntp" to listOf(
            listOf(Cell("LI", 2, "li", default = "0"), Cell("VN", 3, "vn", "version", default = "4"), Cell("Mode", 3, "mode"), Cell("Stratum", 8, "stratum"), Cell("Poll", 8, "poll"), Cell("Precision", 8, "precision")),
            listOf(Cell("Метки времени", 0))
        )
    )

    private val layerAliases = mapOf(
        "ethernet" to "eth", "ipv4" to "ip4", "ipv6" to "ip6", "icmpv6" to "icmp6", "dot1q" to "vlan", "8021q" to "vlan"
    )

    private fun norm(id: String) = id.lowercase().filter { it.isLetterOrDigit() }

    /** The protocol of a layer: the inner header of a tunnel repeats an outer one and is called "eth_2", "ip4_2". */
    fun protocol(layerId: String): String = layerId.replace(Regex("_\\d$"), "")

    /** Rows of the header, outer to inner, with the task's fields bound to their cells. Empty when there is nothing to draw. */
    fun rows(layer: BuilderLayer): List<List<HeaderCell>> {
        val id = norm(protocol(layer.id))
        val layout = layouts[layerAliases[id] ?: id].orEmpty()
        val left = layer.fields.toMutableList()
        val drawn = layout.map { row ->
            row.map { cell ->
                val field = left.firstOrNull { norm(it.id) in cell.ids }?.also { left.remove(it) }
                HeaderCell(
                    // The usual name, not the one from the task: it would tell which cells the task is about.
                    cell.name, cell.bits, field, id = field?.id ?: cell.ids.firstOrNull().orEmpty(),
                    kind = cell.kind, default = cell.default, flags = cell.flags
                )
            }
        }
        return drawn + left.map { listOf(HeaderCell(it.nameRu, 0, it, id = it.id, kind = FieldFormat.kindOf(it.correct))) }
    }
}

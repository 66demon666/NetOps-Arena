package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/** One cell of a drawn header. [field] is set when the learner has to fill this cell. [bits] is 0 when the size is unknown. */
@Immutable
data class HeaderCell(val name: String, val bits: Int, val field: BuilderField? = null)

/**
 * Real layouts of well-known headers, so the packet builder can draw a header the way RFCs do and put the fields
 * of a task in their true places. A field the layout doesn't know is drawn in a row of its own.
 */
object PacketHeaders {

    private class Cell(val name: String, val bits: Int, vararg val ids: String)

    private val icmp = listOf(
        listOf(Cell("Тип", 8, "type"), Cell("Код", 8, "code"), Cell("Checksum", 16, "checksum")),
        listOf(Cell("Содержимое зависит от типа", 32))
    )

    private val layouts: Map<String, List<List<Cell>>> = mapOf(
        "eth" to listOf(
            listOf(Cell("MAC назначения", 48, "dst", "dstmac", "destination"), Cell("MAC источника", 48, "src", "srcmac", "source")),
            listOf(Cell("EtherType", 16, "ethertype", "type"))
        ),
        "vlan" to listOf(
            listOf(Cell("PCP", 3, "pcp", "priority"), Cell("DEI", 1, "dei"), Cell("VLAN ID", 12, "vid", "vlanid", "vlan"), Cell("EtherType", 16, "ethertype", "type"))
        ),
        "mpls" to listOf(
            listOf(Cell("Метка", 20, "label"), Cell("TC", 3, "tc", "exp"), Cell("S", 1, "s", "bos"), Cell("TTL", 8, "ttl"))
        ),
        "arp" to listOf(
            listOf(Cell("Тип сети", 16, "htype", "hardwaretype"), Cell("Тип протокола", 16, "ptype", "protocoltype")),
            listOf(Cell("Длина MAC", 8, "hlen"), Cell("Длина IP", 8, "plen"), Cell("Код операции", 16, "opcode", "oper", "op", "operation")),
            listOf(Cell("MAC отправителя", 48, "sha", "sendermac"), Cell("IP отправителя", 32, "spa", "senderip")),
            listOf(Cell("MAC цели", 48, "tha", "targetmac"), Cell("IP цели", 32, "tpa", "targetip"))
        ),
        "ip4" to listOf(
            listOf(Cell("Вер.", 4, "version"), Cell("IHL", 4, "ihl"), Cell("DSCP/ECN", 8, "dscp", "tos"), Cell("Длина пакета", 16, "length", "totallength")),
            listOf(Cell("Идентификатор", 16, "identification", "id"), Cell("Флаги", 3, "flags"), Cell("Смещение", 13, "fragmentoffset", "offset")),
            listOf(Cell("TTL", 8, "ttl"), Cell("Protocol", 8, "protocol", "proto"), Cell("Checksum", 16, "checksum")),
            listOf(Cell("IP источника", 32, "src", "srcip", "source")),
            listOf(Cell("IP назначения", 32, "dst", "dstip", "destination"))
        ),
        "ip6" to listOf(
            listOf(Cell("Вер.", 4, "version"), Cell("Класс", 8, "trafficclass", "dscp"), Cell("Метка потока", 20, "flowlabel")),
            listOf(Cell("Длина данных", 16, "length", "payloadlength"), Cell("Next Header", 8, "nexthdr", "nextheader", "protocol"), Cell("Hop Limit", 8, "hoplimit", "ttl")),
            listOf(Cell("IP источника", 128, "src", "srcip", "source")),
            listOf(Cell("IP назначения", 128, "dst", "dstip", "destination"))
        ),
        "icmp" to icmp,
        "icmp6" to icmp,
        "tcp" to listOf(
            listOf(Cell("Порт источника", 16, "sport", "srcport", "sourceport"), Cell("Порт назначения", 16, "dport", "dstport", "destinationport", "port")),
            listOf(Cell("Номер последовательности", 32, "seq", "sequence", "sequencenumber")),
            listOf(Cell("Номер подтверждения", 32, "ack", "acknowledgment", "acknum")),
            listOf(Cell("Длина", 4, "dataoffset", "offset"), Cell("Резерв", 4), Cell("Флаги", 8, "flags"), Cell("Окно", 16, "window")),
            listOf(Cell("Checksum", 16, "checksum"), Cell("Urgent Pointer", 16, "urgent", "urgentpointer"))
        ),
        "udp" to listOf(
            listOf(Cell("Порт источника", 16, "sport", "srcport", "sourceport"), Cell("Порт назначения", 16, "dport", "dstport", "destinationport", "port")),
            listOf(Cell("Длина", 16, "length"), Cell("Checksum", 16, "checksum"))
        ),
        "vxlan" to listOf(
            listOf(Cell("Флаги", 8, "flags"), Cell("Резерв", 24)),
            listOf(Cell("VNI", 24, "vni"), Cell("Резерв", 8))
        ),
        "dns" to listOf(
            listOf(Cell("ID", 16, "id", "transactionid"), Cell("QR", 1, "qr"), Cell("Opcode", 4, "opcode"), Cell("Флаги", 7, "flags"), Cell("RCODE", 4, "rcode")),
            listOf(Cell("Счётчики записей", 64)),
            listOf(Cell("Имя (QNAME)", 0, "qname", "name")),
            listOf(Cell("QTYPE", 16, "qtype", "type"), Cell("QCLASS", 16, "qclass", "class"))
        ),
        "dhcp" to listOf(
            listOf(Cell("op", 8, "op", "opcode"), Cell("htype", 8, "htype"), Cell("hlen", 8, "hlen"), Cell("hops", 8, "hops")),
            listOf(Cell("Номер обмена (xid)", 32, "xid")),
            listOf(Cell("Адреса и имена клиента и сервера", 0)),
            listOf(Cell("Опции", 0, "options"))
        ),
        "tls" to listOf(
            listOf(Cell("Тип записи", 8, "rectype", "recordtype", "contenttype", "type"), Cell("Версия", 16, "version"), Cell("Длина", 16, "length"))
        ),
        "ntp" to listOf(
            listOf(Cell("LI", 2, "li"), Cell("VN", 3, "vn", "version"), Cell("Mode", 3, "mode"), Cell("Stratum", 8, "stratum"), Cell("Poll", 8, "poll"), Cell("Precision", 8, "precision")),
            listOf(Cell("Метки времени", 0))
        )
    )

    private val layerAliases = mapOf(
        "ethernet" to "eth", "ipv4" to "ip4", "ipv6" to "ip6", "icmpv6" to "icmp6", "dot1q" to "vlan", "8021q" to "vlan"
    )

    private fun norm(id: String) = id.lowercase().filter { it.isLetterOrDigit() }

    /** Rows of the header, outer to inner, with the task's fields bound to their cells. Empty when there is nothing to draw. */
    fun rows(layer: BuilderLayer): List<List<HeaderCell>> {
        val id = norm(layer.id)
        val layout = layouts[layerAliases[id] ?: id].orEmpty()
        val left = layer.fields.toMutableList()
        val drawn = layout.map { row ->
            row.map { cell ->
                val field = left.firstOrNull { norm(it.id) in cell.ids }?.also { left.remove(it) }
                HeaderCell(field?.nameRu ?: cell.name, cell.bits, field)
            }
        }
        return drawn + left.map { listOf(HeaderCell(it.nameRu, 0, it)) }
    }
}

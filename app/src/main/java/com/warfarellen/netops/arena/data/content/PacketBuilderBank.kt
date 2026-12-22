package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketScenario

/** Built-in packet-building tasks: assemble the headers in order, then set the key field of each layer. */
object PacketBuilderBank {

    val scenarios: List<PacketScenario> by lazy { listOf(httpGet(), dnsQuery(), ping(), arpRequest(), tlsHello()) }

    fun byId(id: String): PacketScenario? = scenarios.firstOrNull { it.id == id }

    private val ethernet4 = BuilderLayer(
        "eth", "Ethernet II", "Кадр канального уровня: MAC-адреса и тип вложенного протокола.",
        listOf(BuilderField("ethertype", "EtherType", listOf("0x0800", "0x0806", "0x86DD"), "0x0800",
            "0x0800 означает, что внутри кадра пакет IPv4. ARP — 0x0806, IPv6 — 0x86DD."))
    )
    private val ethernet6 = BuilderLayer(
        "eth", "Ethernet II", "Кадр канального уровня: MAC-адреса и тип вложенного протокола.",
        listOf(BuilderField("ethertype", "EtherType", listOf("0x0800", "0x0806", "0x86DD"), "0x86DD",
            "0x86DD означает, что внутри кадра пакет IPv6. IPv4 — 0x0800, ARP — 0x0806."))
    )

    private fun ipv4(proto: String, why: String) = BuilderLayer(
        "ip4", "IPv4", "Сетевой уровень: адреса отправителя и получателя, TTL, номер протокола.",
        listOf(BuilderField("protocol", "Protocol", listOf("1", "6", "17"), proto, why))
    )

    private val tcpDistractor = BuilderLayer("tcp", "TCP", "", whyNotRu = "TCP не нужен: этот обмен идёт без установления соединения.")
    private val udpDistractor = BuilderLayer("udp", "UDP", "", whyNotRu = "UDP не нужен: этому обмену нужна надёжная доставка по соединению.")
    private val arpDistractor = BuilderLayer("arp", "ARP", "", whyNotRu = "ARP работает без IP и не переносит прикладные данные; здесь он не участвует.")
    private val icmpDistractor = BuilderLayer("icmp", "ICMP", "", whyNotRu = "ICMP служит для диагностики и ошибок, а не для переноса этих данных.")
    private val ip4Distractor = BuilderLayer("ip4", "IPv4", "", whyNotRu = "В этом пакете нет IPv4: сетевой уровень здесь другой или отсутствует.")

    private fun httpGet() = PacketScenario(
        "build_http_get", "HTTP GET по IPv4",
        "Соберите кадр, который несёт запрос GET / к веб-серверу по обычному HTTP (без шифрования) в сети IPv4.",
        layers = listOf(
            ethernet4,
            ipv4("6", "HTTP работает поверх TCP, а у TCP номер протокола 6. UDP — 17, ICMP — 1."),
            BuilderLayer("tcp", "TCP", "Транспортный уровень: порты, номера последовательности, флаги.", listOf(
                BuilderField("dport", "Порт назначения", listOf("53", "80", "443"), "80", "Обычный HTTP слушает порт 80. 443 — HTTPS, 53 — DNS."),
                BuilderField("flags", "Флаги", listOf("SYN", "PSH, ACK", "FIN, ACK"), "PSH, ACK",
                    "Соединение уже открыто, запрос с данными уходит с флагами PSH и ACK. SYN нужен только при открытии, FIN — при закрытии.")
            )),
            BuilderLayer("http", "HTTP", "Прикладной уровень: текст запроса «GET / HTTP/1.1».")
        ),
        distractors = listOf(udpDistractor, arpDistractor)
    )

    private fun dnsQuery() = PacketScenario(
        "build_dns_query", "DNS-запрос адреса",
        "Соберите кадр с запросом «какой IPv4-адрес у имени example.com» в сети IPv4.",
        layers = listOf(
            ethernet4,
            ipv4("17", "Обычный DNS-запрос идёт по UDP, номер протокола 17. TCP — 6, ICMP — 1."),
            BuilderLayer("udp", "UDP", "Транспортный уровень без соединения: порты и длина.", listOf(
                BuilderField("dport", "Порт назначения", listOf("53", "67", "123"), "53", "DNS-серверы слушают порт 53. 67 — DHCP-сервер, 123 — NTP.")
            )),
            BuilderLayer("dns", "DNS", "Прикладной уровень: заголовок с флагами и секция вопроса.", listOf(
                BuilderField("qr", "Бит QR", listOf("0", "1"), "0", "QR = 0 у запроса, QR = 1 у ответа."),
                BuilderField("qtype", "Тип записи (QTYPE)", listOf("1", "15", "28"), "1", "Адрес IPv4 хранится в записи A, её код 1. 28 — AAAA (IPv6), 15 — MX.")
            ))
        ),
        distractors = listOf(tcpDistractor, icmpDistractor)
    )

    private fun ping() = PacketScenario(
        "build_ping", "Ping (ICMP Echo)",
        "Соберите кадр, который отправляет команда ping: эхо-запрос к узлу в сети IPv4.",
        layers = listOf(
            ethernet4,
            ipv4("1", "ICMP имеет номер протокола 1. TCP — 6, UDP — 17."),
            BuilderLayer("icmp", "ICMP", "Служебные сообщения сети: тип, код, контрольная сумма.", listOf(
                BuilderField("type", "Тип сообщения", listOf("0", "3", "8"), "8", "Echo Request имеет тип 8. Echo Reply — 0, Destination Unreachable — 3.")
            ))
        ),
        distractors = listOf(tcpDistractor, udpDistractor)
    )

    private fun arpRequest() = PacketScenario(
        "build_arp_request", "ARP-запрос",
        "Соберите кадр, которым узел спрашивает «у кого IP 192.168.1.1, сообщите свой MAC». IP-пакета здесь нет.",
        layers = listOf(
            BuilderLayer("eth", "Ethernet II", "Кадр канального уровня: MAC-адреса и тип вложенного протокола.", listOf(
                BuilderField("dst", "MAC назначения", listOf("FF:FF:FF:FF:FF:FF", "00:00:00:00:00:00", "01:00:5E:00:00:01"), "FF:FF:FF:FF:FF:FF",
                    "Запрос получает вся сеть, поэтому кадр широковещательный: FF:FF:FF:FF:FF:FF. 01:00:5E… — multicast IPv4."),
                BuilderField("ethertype", "EtherType", listOf("0x0800", "0x0806", "0x86DD"), "0x0806", "ARP имеет EtherType 0x0806.")
            )),
            BuilderLayer("arp", "ARP", "Сопоставление IP-адреса и MAC-адреса.", listOf(
                BuilderField("opcode", "Код операции", listOf("1", "2", "3"), "1", "Запрос (request) — 1, ответ (reply) — 2.")
            ))
        ),
        distractors = listOf(ip4Distractor, icmpDistractor)
    )

    private fun tlsHello() = PacketScenario(
        "build_tls_ipv6", "TLS-рукопожатие по IPv6",
        "Соберите кадр с сообщением ClientHello, которое открывает HTTPS-сессию в сети IPv6 (TCP-соединение уже установлено).",
        layers = listOf(
            ethernet6,
            BuilderLayer("ip6", "IPv6", "Сетевой уровень: 128-битные адреса, поле Next Header вместо Protocol.", listOf(
                BuilderField("nexthdr", "Next Header", listOf("6", "17", "58"), "6", "TCP имеет номер 6, как и в IPv4. 17 — UDP, 58 — ICMPv6.")
            )),
            BuilderLayer("tcp", "TCP", "Транспортный уровень: порты, номера последовательности, флаги.", listOf(
                BuilderField("dport", "Порт назначения", listOf("22", "80", "443"), "443", "HTTPS слушает порт 443. 80 — HTTP без шифрования, 22 — SSH.")
            )),
            BuilderLayer("tls", "TLS", "Запись TLS: тип, версия, длина, затем сообщение рукопожатия.", listOf(
                BuilderField("rectype", "Тип записи", listOf("21", "22", "23"), "22", "ClientHello передаётся в записи типа Handshake — 22. 23 — прикладные данные, 21 — Alert.")
            ))
        ),
        distractors = listOf(ip4Distractor, udpDistractor)
    )
}

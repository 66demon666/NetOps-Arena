package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketScenario

/**
 * Built-in packet-building tasks: assemble the headers in order, then fill them in according to the brief.
 * Fields with options ask for knowledge (a protocol number, a type); fields without options are typed from the brief.
 */
object PacketBuilderBank {

    /** From simple to hard. */
    val scenarios: List<PacketScenario> by lazy {
        listOf(
            arpRequest(), ping(), dnsQuery(), httpGet(), synAck(), tlsHello(), dhcpDiscover(), tracerouteProbe(), voiceInVlan(), secondFragment()
        )
    }

    fun byId(id: String): PacketScenario? = scenarios.firstOrNull { it.id == id }

    private const val PC_MAC = "3C:52:82:4A:10:0A"
    private const val GW_MAC = "00:1B:17:00:01:01"
    private const val PC = "ПК: IP 192.168.1.10/24, MAC $PC_MAC"
    private const val GATEWAY = "Шлюз: IP 192.168.1.1, MAC $GW_MAC"
    private const val VIA_GATEWAY = "Получатель в другой сети, поэтому кадр идёт на MAC шлюза. IP назначения при этом остаётся адресом самого получателя."

    /** A value the learner types, taken or worked out from the brief. */
    private fun typed(id: String, name: String, correct: String, why: String) = BuilderField(id, name, emptyList(), correct, why)

    private fun choice(id: String, name: String, correct: String, why: String, vararg options: String) =
        BuilderField(id, name, options.toList(), correct, why)

    private fun eth(dst: String, whyDst: String, src: String, whySrc: String, type: String, whyType: String) = BuilderLayer(
        "eth", "Ethernet II", "Кадр канального уровня: MAC-адреса и тип вложенного протокола.",
        listOf(
            typed("dst", "MAC назначения", dst, whyDst),
            typed("src", "MAC источника", src, whySrc),
            choice("ethertype", "EtherType", type, whyType, "0x0800", "0x0806", if (type == "0x8100") "0x8100" else "0x86DD")
        )
    )

    private fun ethIpv4(dst: String, whyDst: String, src: String = PC_MAC, whySrc: String = "Кадр отправляет ПК, значит источник: MAC его карты.") =
        eth(dst, whyDst, src, whySrc, "0x0800", "0x0800 означает, что внутри кадра пакет IPv4. ARP имеет код 0x0806, IPv6 — 0x86DD.")

    private fun ipv4(src: String, dst: String, proto: String, whyProto: String, whyDst: String, vararg extra: BuilderField, whySrc: String = "Источник: адрес узла, который отправляет пакет.") = BuilderLayer(
        "ip4", "IPv4", "Сетевой уровень: адреса отправителя и получателя, TTL, номер протокола.",
        extra.toList() + listOf(
            choice("protocol", "Protocol", proto, whyProto, "1", "6", "17"),
            typed("src", "IP источника", src, whySrc),
            typed("dst", "IP назначения", dst, whyDst)
        )
    )

    private const val TCP_ROLE = "Транспортный уровень: порты, номера последовательности, флаги."
    private const val UDP_ROLE = "Транспортный уровень без соединения: порты и длина."

    private val tcpDistractor = BuilderLayer("tcp", "TCP", "", whyNotRu = "TCP не нужен: этот обмен идёт без установления соединения.")
    private val udpDistractor = BuilderLayer("udp", "UDP", "", whyNotRu = "UDP не нужен: этому обмену нужна надёжная доставка по соединению.")
    private val arpDistractor = BuilderLayer("arp", "ARP", "", whyNotRu = "ARP работает без IP и не переносит прикладные данные; здесь он не участвует.")
    private val icmpDistractor = BuilderLayer("icmp", "ICMP", "", whyNotRu = "ICMP служит для диагностики и ошибок, а не для переноса этих данных.")
    private val ip4Distractor = BuilderLayer("ip4", "IPv4", "", whyNotRu = "В этом пакете нет IPv4: сетевой уровень здесь другой или отсутствует.")

    private fun arpRequest() = PacketScenario(
        "build_arp_request", "ARP-запрос",
        "ПК хочет отправить пакет через шлюз, но не знает его MAC. Соберите кадр, которым ПК спрашивает «у кого этот IP, сообщите свой MAC».",
        layers = listOf(
            eth(
                "FF:FF:FF:FF:FF:FF", "MAC шлюза ещё неизвестен, поэтому запрос получает вся сеть: широковещательный адрес FF:FF:FF:FF:FF:FF.",
                PC_MAC, "Кадр отправляет ПК, на этот адрес придёт ответ.",
                "0x0806", "ARP имеет EtherType 0x0806. 0x0800 — IPv4, 0x86DD — IPv6."
            ),
            BuilderLayer("arp", "ARP", "Сопоставление IP-адреса и MAC-адреса.", listOf(
                choice("opcode", "Код операции", "1", "Запрос (request) — 1, ответ (reply) — 2. Код 3 относится к RARP.", "1", "2", "3"),
                typed("sha", "MAC отправителя", PC_MAC, "Отправитель называет себя, чтобы ему могли ответить."),
                typed("spa", "IP отправителя", "192.168.1.10", "Отправитель запроса: ПК с адресом 192.168.1.10."),
                typed("tha", "MAC цели", "00:00:00:00:00:00", "Именно этот адрес и спрашивают, поэтому в запросе поле заполнено нулями. Широковещательный адрес стоит только в заголовке Ethernet."),
                typed("tpa", "IP цели", "192.168.1.1", "Ищут MAC шлюза, его IP 192.168.1.1.")
            ))
        ),
        distractors = listOf(ip4Distractor, icmpDistractor),
        spec = listOf(PC, "Шлюз: IP 192.168.1.1, MAC неизвестен")
    )

    private fun ping() = PacketScenario(
        "build_ping", "Ping с заданным TTL",
        "Администратор запустил ping к принтеру и вручную задал TTL. Соберите кадр с третьим эхо-запросом.",
        layers = listOf(
            ethIpv4("9C:93:4E:00:00:20", "Принтер в той же сети 192.168.1.0/24, поэтому кадр идёт прямо на его MAC, без шлюза."),
            ipv4(
                "192.168.1.10", "192.168.1.20", "1", "ICMP имеет номер протокола 1. TCP — 6, UDP — 17.", "Пингуют принтер, его IP 192.168.1.20.",
                typed("ttl", "TTL", "5", "По заданию TTL равен 5, а не обычным 64.")
            ),
            BuilderLayer("icmp", "ICMP", "Служебные сообщения сети: тип, код, контрольная сумма.", listOf(
                choice("type", "Тип сообщения", "8", "Echo Request имеет тип 8. Echo Reply — 0, Destination Unreachable — 3.", "0", "3", "8"),
                choice("code", "Код", "0", "У эхо-запроса и эхо-ответа код всегда 0. Коды 1 и 3 уточняют причину в сообщении Destination Unreachable.", "0", "1", "3"),
                typed("id", "Идентификатор", "4097", "Идентификатор один на весь запуск ping, по нему отличают ответы разных запусков."),
                typed("seq", "Номер", "3", "Нумерация начинается с 1, третий запрос несёт номер 3.")
            ))
        ),
        distractors = listOf(tcpDistractor, udpDistractor),
        spec = listOf(
            PC, GATEWAY, "Принтер: IP 192.168.1.20/24, MAC 9C:93:4E:00:00:20", "TTL 5",
            "Идентификатор запуска 4097, запросы нумеруются с 1"
        )
    )

    private fun dnsQuery() = PacketScenario(
        "build_dns_query", "DNS-запрос адреса",
        "ПК открывает сайт и сначала спрашивает у DNS-сервера IPv4-адрес имени. Соберите кадр с этим запросом.",
        layers = listOf(
            ethIpv4("00:0C:29:5D:00:35", "DNS-сервер в той же сети, поэтому кадр идёт прямо на его MAC, а не на MAC шлюза."),
            ipv4("192.168.1.10", "192.168.1.53", "17", "Обычный DNS-запрос идёт по UDP, номер протокола 17. TCP — 6, ICMP — 1.", "Запрос адресован DNS-серверу, а не сайту: адреса сайта ПК ещё не знает."),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", "Порт источника", "53124", "Временный порт клиента из задания. На него придёт ответ."),
                choice("dport", "Порт назначения", "53", "DNS-серверы слушают порт 53. 67 — DHCP-сервер, 123 — NTP.", "53", "67", "123")
            )),
            BuilderLayer("dns", "DNS", "Прикладной уровень: заголовок с флагами и секция вопроса.", listOf(
                choice("qr", "Бит QR", "0", "QR = 0 у запроса, QR = 1 у ответа.", "0", "1"),
                typed("flags", "Флаги", "RD", "RD (recursion desired) просит сервер самому пройти всю цепочку и вернуть готовый ответ. RA и AA ставит сервер в ответе."),
                typed("qname", "Имя (QNAME)", "www.example.com", "Имя, адрес которого нужен ПК."),
                choice("qtype", "Тип записи (QTYPE)", "1", "Адрес IPv4 хранится в записи A, её код 1. 28 — AAAA (IPv6), 15 — MX.", "1", "15", "28")
            ))
        ),
        distractors = listOf(tcpDistractor, icmpDistractor),
        spec = listOf(
            PC, GATEWAY, "DNS-сервер: IP 192.168.1.53/24, MAC 00:0C:29:5D:00:35", "Порт клиента 53124",
            "Нужен IPv4-адрес имени www.example.com, всю цепочку серверов пусть пройдёт DNS-сервер"
        )
    )

    private fun httpGet() = PacketScenario(
        "build_http_get", "HTTP GET через шлюз",
        "ПК запрашивает страницу у веб-сервера в интернете по обычному HTTP, без шифрования. TCP-соединение уже открыто. Соберите кадр с запросом GET /, каким он выходит из ПК.",
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4("192.168.1.10", "203.0.113.80", "6", "HTTP работает поверх TCP, а у TCP номер протокола 6. UDP — 17, ICMP — 1.", "Пакет адресован самому веб-серверу. Шлюз виден только в MAC-адресе кадра."),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", "Порт источника", "51514", "Временный порт клиента из задания."),
                choice("dport", "Порт назначения", "80", "Обычный HTTP слушает порт 80. 443 — HTTPS, 53 — DNS.", "53", "80", "443"),
                typed("flags", "Флаги", "PSH, ACK", "Соединение открыто, значит ACK стоит в каждом сегменте. PSH просит сразу отдать данные приложению. SYN нужен только при открытии, FIN — при закрытии.")
            )),
            BuilderLayer("http", "HTTP", "Прикладной уровень: текст запроса «GET / HTTP/1.1».")
        ),
        distractors = listOf(udpDistractor, arpDistractor),
        spec = listOf(
            PC, GATEWAY, "Веб-сервер: IP 203.0.113.80, порт стандартный", "Порт клиента 51514",
            "Запрос уместился в один сегмент, сервер должен сразу передать его приложению"
        )
    )

    private fun synAck() = PacketScenario(
        "build_syn_ack", "Второй шаг TCP-рукопожатия",
        "Клиент прислал серверу SYN. Соберите кадр с ответом сервера, который подтверждает SYN и открывает соединение со своей стороны.",
        layers = listOf(
            ethIpv4(
                PC_MAC, "Отвечает сервер, поэтому получатель теперь клиент. Он в той же сети, шлюз не нужен.",
                src = "00:50:56:AA:00:05", whySrc = "Кадр отправляет сервер."
            ),
            ipv4("192.168.1.5", "192.168.1.10", "6", "Рукопожатие идёт по TCP, номер протокола 6. UDP — 17, ICMP — 1.", "Ответ идёт клиенту, поэтому адреса поменялись местами.", whySrc = "Ответ отправляет сервер, его IP 192.168.1.5."),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", "Порт источника", "8443", "Сервер отвечает с того порта, на который пришёл SYN."),
                typed("dport", "Порт назначения", "50600", "Ответ идёт на временный порт клиента."),
                typed("seq", "Номер последовательности", "7000", "Сервер начинает свою нумерацию со своего числа, от номера клиента она не зависит."),
                typed("ack", "Номер подтверждения", "1001", "SYN занимает один номер, поэтому сервер ждёт следующий: 1000 + 1 = 1001."),
                typed("flags", "Флаги", "SYN, ACK", "ACK подтверждает SYN клиента, SYN открывает обратное направление."),
                typed("window", "Окно", "8192", "Размер окна сервера задан в задании.")
            ))
        ),
        distractors = listOf(
            udpDistractor,
            BuilderLayer("tls", "TLS", "", whyNotRu = "TLS начнётся только после рукопожатия TCP. В этом сегменте данных ещё нет.")
        ),
        spec = listOf(
            "Клиент: IP 192.168.1.10/24, MAC $PC_MAC, порт 50600", "Сервер: IP 192.168.1.5/24, MAC 00:50:56:AA:00:05, порт 8443",
            "SYN клиента пришёл с номером последовательности 1000", "Сервер начинает со своего номера 7000, его окно 8192"
        )
    )

    private fun tlsHello() = PacketScenario(
        "build_tls_ipv6", "TLS-рукопожатие по IPv6",
        "ПК открывает HTTPS-сайт в сети IPv6, TCP-соединение уже установлено. Соберите кадр с первым сообщением клиента, ClientHello.",
        layers = listOf(
            eth(
                GW_MAC, VIA_GATEWAY, PC_MAC, "Кадр отправляет ПК, значит источник: MAC его карты.",
                "0x86DD", "0x86DD означает, что внутри кадра пакет IPv6. IPv4 — 0x0800, ARP — 0x0806."
            ),
            BuilderLayer("ip6", "IPv6", "Сетевой уровень: 128-битные адреса, поле Next Header вместо Protocol.", listOf(
                choice("nexthdr", "Next Header", "6", "TCP имеет номер 6, как и в IPv4. 17 — UDP, 58 — ICMPv6.", "6", "17", "58"),
                typed("src", "IP источника", "2001:db8:1::10", "Для выхода в интернет берут глобальный адрес. Адрес fe80:: действует только внутри своего канала."),
                typed("dst", "IP назначения", "2001:db8:80::443", "Пакет адресован самому серверу.")
            )),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", "Порт источника", "52044", "Временный порт клиента из задания."),
                choice("dport", "Порт назначения", "443", "HTTPS слушает порт 443. 80 — HTTP без шифрования, 22 — SSH.", "22", "80", "443"),
                typed("flags", "Флаги", "PSH, ACK", "Соединение открыто, поэтому стоит ACK. Данные нужно сразу отдать приложению, поэтому стоит PSH.")
            )),
            BuilderLayer("tls", "TLS", "Запись TLS: тип, версия, длина, затем сообщение рукопожатия.", listOf(
                choice("rectype", "Тип записи", "22", "ClientHello передаётся в записи типа Handshake — 22. 23 — прикладные данные, 21 — Alert.", "21", "22", "23"),
                typed("version", "Версия", "0x0301", "Код из задания. Клиенты до сих пор пишут в первой записи 0x0301 (TLS 1.0) ради старых устройств, а настоящую версию согласуют внутри сообщения.")
            ))
        ),
        distractors = listOf(ip4Distractor, udpDistractor),
        spec = listOf(
            "ПК: IP 2001:db8:1::10/64 и fe80::10, MAC $PC_MAC", "Шлюз: IP fe80::1, MAC $GW_MAC",
            "Сервер: IP 2001:db8:80::443, порт стандартный", "Порт клиента 52044, данные сразу передать приложению",
            "Версия в записи TLS: 0x0301, для совместимости"
        )
    )

    private fun dhcpDiscover() = PacketScenario(
        "build_dhcp_discover", "Поиск DHCP-сервера",
        "Ноутбук только что включили в сеть. Своего адреса у него нет, адреса серверов он не знает. Соберите кадр с первым сообщением DHCP Discover.",
        layers = listOf(
            ethIpv4(
                "FF:FF:FF:FF:FF:FF", "Где сервер, неизвестно, поэтому кадр получают все: широковещательный MAC.",
                src = "A4:5E:60:C1:22:33", whySrc = "MAC у ноутбука есть всегда, даже без IP-адреса."
            ),
            ipv4(
                "0.0.0.0", "255.255.255.255", "17", "DHCP работает поверх UDP, номер протокола 17. TCP — 6, ICMP — 1.",
                "Адрес сервера неизвестен, поэтому пакет идёт всем узлам своей сети: 255.255.255.255.", whySrc = "Своего адреса ещё нет, это обозначают нулями: 0.0.0.0."
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                choice("sport", "Порт источника", "68", "Клиент DHCP работает с порта 68, на него и придёт ответ.", "53", "67", "68"),
                choice("dport", "Порт назначения", "67", "Сервер DHCP слушает порт 67. 68 — порт клиента, 53 — DNS.", "53", "67", "68")
            )),
            BuilderLayer("dhcp", "DHCP", "Прикладной уровень: номер обмена, адреса и опции.", listOf(
                choice("op", "op", "1", "op = 1 у сообщений клиента (BOOTREQUEST), op = 2 у ответов сервера (BOOTREPLY).", "1", "2"),
                typed("xid", "Номер обмена (xid)", "0x3903F326", "По этому номеру клиент узнаёт ответы на свой запрос.")
            ))
        ),
        distractors = listOf(arpDistractor, tcpDistractor),
        spec = listOf("Ноутбук: MAC A4:5E:60:C1:22:33, IP-адреса нет", "Номер обмена 0x3903F326")
    )

    private fun tracerouteProbe() = PacketScenario(
        "build_traceroute", "Проба traceroute",
        "Команда traceroute в Linux ищет узлы на пути к серверу. Соберите кадр с первой пробой, которая должна «умереть» на третьем узле.",
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4(
                "192.168.1.10", "198.51.100.7", "17", "Пробы traceroute в Linux идут по UDP, номер протокола 17. ICMP (1) приходит только в ответах узлов.",
                "Адрес назначения у всех проб одинаковый: конечный сервер. Узлы по пути отвечают из-за TTL.",
                typed("ttl", "TTL", "3", "Каждый узел уменьшает TTL на 1. При TTL 3 счётчик дойдёт до нуля на третьем узле, и он пришлёт сообщение Time Exceeded.")
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", "Порт источника", "47001", "Порт источника из задания."),
                typed("dport", "Порт назначения", "33440", "До этой пробы ушло 2 узла по 3 пробы, то есть 6. Порт растёт с каждой: 33434 + 6 = 33440.")
            ))
        ),
        distractors = listOf(
            BuilderLayer("icmp", "ICMP", "", whyNotRu = "В ICMP приходят ответы узлов. Сама проба в Linux идёт по UDP."),
            BuilderLayer("tcp", "TCP", "", whyNotRu = "Обычная проба traceroute в Linux не использует TCP.")
        ),
        spec = listOf(
            PC, GATEWAY, "Сервер: IP 198.51.100.7", "На каждый узел уходит 3 пробы",
            "Порт первой пробы 33434, с каждой следующей пробой он растёт на 1", "Порт источника 47001"
        )
    )

    private fun voiceInVlan() = PacketScenario(
        "build_voice_vlan", "Голос в тегированном кадре",
        "IP-телефон говорит с телефоном в другом филиале. Телефон сам ставит метку VLAN и приоритеты. Соберите кадр с голосом, каким он выходит из телефона.",
        layers = listOf(
            eth(
                "00:1B:17:00:14:01", VIA_GATEWAY, "80:5E:C0:12:34:56", "Кадр отправляет телефон.",
                "0x8100", "0x8100 означает, что дальше идёт метка 802.1Q. Тип самого пакета записан уже внутри метки."
            ),
            BuilderLayer("vlan", "802.1Q", "Метка VLAN: приоритет, номер VLAN и тип вложенного протокола.", listOf(
                typed("pcp", "PCP", "5", "Приоритет кадра на канальном уровне. Для голоса обычно берут 5."),
                typed("vid", "VLAN ID", "20", "Голосовой VLAN из задания."),
                choice("ethertype", "EtherType", "0x0800", "Внутри метки лежит пакет IPv4: 0x0800. 0x8100 здесь означало бы вторую метку.", "0x0800", "0x0806", "0x8100")
            )),
            ipv4(
                "10.20.0.15", "10.30.0.15", "17", "Голос идёт по UDP, номер протокола 17: повторная отправка только задержала бы речь.", "Пакет адресован второму телефону.",
                typed("dscp", "DSCP", "46", "Класс EF (Expedited Forwarding) имеет код 46. По нему маршрутизаторы ставят голос в быструю очередь.")
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", "Порт источника", "16384", "Порт первого телефона."),
                typed("dport", "Порт назначения", "16390", "Порт второго телефона, о нём договорились при установке звонка.")
            )),
            BuilderLayer("rtp", "RTP", "Голос: тип кодека, номер пакета и метка времени.", listOf(
                choice("pt", "Тип данных", "8", "8 — G.711 A-law (PCMA). 0 — G.711 µ-law (PCMU), 18 — G.729.", "0", "8", "18"),
                typed("seq", "Номер", "501", "Номер растёт на 1 с каждым пакетом: после 500 идёт 501."),
                typed("timestamp", "Метка времени", "80160", "Метка растёт на число отсчётов в пакете: 8000 отсчётов в секунду × 0,02 с = 160, 80000 + 160 = 80160.")
            ))
        ),
        distractors = listOf(tcpDistractor, arpDistractor),
        spec = listOf(
            "Телефон: IP 10.20.0.15/24, MAC 80:5E:C0:12:34:56, порт 16384", "Шлюз: IP 10.20.0.1, MAC 00:1B:17:00:14:01",
            "Второй телефон: IP 10.30.0.15, порт 16390", "Голосовой VLAN 20, приоритет PCP 5, класс DSCP EF (46)",
            "Кодек G.711 A-law, 8000 отсчётов в секунду, 20 мс речи в пакете", "Предыдущий пакет: номер 500, метка времени 80000"
        )
    )

    private fun secondFragment() = PacketScenario(
        "build_fragment", "Второй фрагмент IP",
        "ПК отправил по UDP блок, который не помещается в один кадр, и IP разрезал его на три фрагмента. Соберите кадр со вторым фрагментом.",
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4(
                "192.168.1.10", "198.51.100.7", "17", "Поле Protocol одинаковое во всех фрагментах: 17, UDP. По нему получатель поймёт, кому отдать собранный пакет.", "Адреса во всех фрагментах те же, что в исходном пакете.",
                typed("length", "Длина пакета", "1500", "Длина этого фрагмента вместе с заголовком: 1480 + 20 = 1500, ровно MTU."),
                typed("identification", "Идентификатор", "7777", "Идентификатор общий для всех фрагментов, по нему их собирают вместе."),
                typed("flags", "Флаги", "MF", "За этим фрагментом идёт ещё один, поэтому стоит MF (more fragments). DF запретил бы резать пакет."),
                typed("fragmentoffset", "Смещение", "185", "Перед этим фрагментом 1480 байт данных. Смещение считают блоками по 8 байт: 1480 / 8 = 185.")
            ),
            BuilderLayer("data", "Данные", "Продолжение блока, байты 1480–2959.")
        ),
        distractors = listOf(
            BuilderLayer("udp", "UDP", "", whyNotRu = "Заголовок UDP остался в первом фрагменте. Во втором лежит только продолжение данных."),
            icmpDistractor
        ),
        spec = listOf(
            PC, GATEWAY, "Сервер: IP 198.51.100.7", "MTU 1500, заголовок IP занимает 20 байт, опций нет",
            "IP режет 4000 байт (заголовок UDP и данные)", "Идентификатор исходного пакета 7777"
        )
    )
}

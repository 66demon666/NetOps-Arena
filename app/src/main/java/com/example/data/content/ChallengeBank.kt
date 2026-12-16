package com.example.data.content

import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.GameMode
import com.example.model.HopStatus
import com.example.model.NetworkDomain
import com.example.model.TopologyHop

object ChallengeBank {

    val allQuestions: List<ChallengeQuestion> = listOf(
        // ==================== SWITCHING_L2 ====================
        ChallengeQuestion(
            id = "l2_native_vlan_mismatch",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_vlan_stp",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Несоответствие Native VLAN на транке",
            scenario = "После замены коммутатора доступа пользователи в VLAN 10 потеряли связность со шлюзом, а в syslog идут предупреждения CDP/LLDP о несогласованном транке. Сверьте конфигурацию портов ядра и доступа, затем тапните по узлу с некорректной настройкой:",
            cliOutput = """
                SW-CORE# show interfaces Gi0/1 switchport
                Administrative Mode: trunk
                Trunking Native Mode VLAN: 1 (default)
                --
                SW-ACCESS# show interfaces Gi0/24 switchport
                Administrative Mode: trunk
                Trunking Native Mode VLAN: 99
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Host", "VLAN 10", HopStatus.OK),
                TopologyHop("SW-ACCESS", "Gi0/24 Trunk", HopStatus.OK),
                TopologyHop("SW-CORE", "Gi0/1 Trunk", HopStatus.OK),
                TopologyHop("GW", "SVI 10", HopStatus.OK)
            ),
            faultHopIndex = 1,
            postMortem = "На новом `SW-ACCESS` выставлен Native VLAN 99, тогда как на ядре `SW-CORE` остался Native VLAN 1. Несогласованный Native VLAN приводит к перетеканию нетегированного трафика (VLAN hopping) и блокировке порта STP PVID Inconsistency.",
            standardRef = "IEEE 802.1Q"
        ),
        ChallengeQuestion(
            id = "l2_lacp_suspended",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Порт в LACP перешёл в состояние Suspended",
            scenario = "Вы собрали Port-Channel из трёх линков 10G между коммутатором и сервером Linux (bonding mode 4), но один из участников исключён из агрегации. Проанализируйте состояние портов и введите имя проблемного интерфейса коммутатора:",
            cliOutput = """
                SW1# show etherchannel summary
                Group  Port-channel  Protocol    Ports
                1      Po1(SU)       LACP        Eth1/1(P)  Eth1/2(s)  Eth1/3(P)
            """.trimIndent(),
            expectedAnswers = listOf("eth1/2", "ethernet1/2"),
            inputHint = "Имя интерфейса коммутатора",
            postMortem = "Флаг `(s)` на `Eth1/2` означает suspended: коммутатор отправляет LACPDU, но не получает ответных LACPDU по Eth1/2 (например, порт сервера не добавлен в bond0, включён static mode on или обрыв RX-волокна).",
            standardRef = "IEEE 802.3ad / 802.1AX"
        ),
        ChallengeQuestion(
            id = "l2_bpdu_guard_errdisable",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_vlan_stp",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Порт доступа ушёл в err-disabled",
            scenario = "Сотрудник подключил к офисной розетке домашний коммутатор, после чего порт мгновенно отключился по BPDU Guard. Тапните по устройству-источнику, спровоцировавшему err-disable:",
            cliOutput = """
                %PM-4-ERR_DISABLE: bpduguard error detected on Gi1/0/14, putting Gi1/0/14 in err-disable state
                Gi1/0/14   connected -> err-disabled   a-full  a-1000  10/100/1000BaseTX
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Mini-Switch", "Edge Port", HopStatus.OK),
                TopologyHop("Access Gi1/0/14", "PortFast+BPDUguard", HopStatus.OK),
                TopologyHop("Dist-SW", "Core Link", HopStatus.OK)
            ),
            faultHopIndex = 0,
            postMortem = "`Mini-Switch` начал рассылать кадры BPDU на access-порт с PortFast. Функция BPDU Guard перевела Gi1/0/14 в err-disabled, предотвратив L2-петлю или перехват Root Bridge.",
            standardRef = "RSTP 802.1w • BPDU Guard"
        ),
        ChallengeQuestion(
            id = "l2_arp_proxy_mac_flap",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "MAC Flapping на ядре коммутации",
            scenario = "В логах L2-ядра каждую секунду всплывает один и тот же MAC-адрес на разных аплинках, пинги до половины ВМ рвутся. Введите номер VLAN (целое число), в котором возникла L2-петля / конфликт MAC:",
            cliOutput = """
                SW-CORE# show logging | tail -n 3
                %LINK-5-CHANGED: Interface Gi1/0/8 (vlan 10), changed state to up
                %SW_MATM-4-MACFLAP_NOTIF: Host 5254.00ab.19c2 in vlan 120 is flapping between port Po10 and port Po11
                %CDP-4-DUPLEX_MISMATCH: minor event observed on Gi2/0/4 (vlan 50)
            """.trimIndent(),
            expectedAnswers = listOf("120", "vlan 120", "vlan120"),
            inputHint = "Номер VLAN (целое число)",
            postMortem = "В `vlan 120` MAC-адрес `5254.00ab.19c2` прыгает между Po10 и Po11. Классические причины: L2-петля без STP, дубликат MAC у ВМ или неправильно настроенный bond на гипервизоре (например, balance-rr без LACP).",
            standardRef = "Ethernet CAM Table • L2 Loop"
        ),
        ChallengeQuestion(
            id = "l2_storm_control_multicast",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Поведение CAM-таблицы и защита портов L2",
            scenario = "Сопоставьте L2-механизм или ситуацию на коммутаторе с результатом работы Data Plane:",
            matchPairs = listOf(
                "CAM Aging < ARP Aging" to "Unknown Unicast Flooding во все порты VLAN при асимметрии",
                "IGMP Snooping" to "Отправка IPv4-мультикаста строго подписанным портам",
                "BPDU Guard" to "Отключение PortFast-порта (err-disabled) при приёме BPDU",
                "Storm Control" to "Ограничение доли Broadcast/Multicast на порту в % или pps"
            ),
            postMortem = "Если MAC-запись в CAM истекает раньше ARP-кэша (5 мин против 4 ч), а трафик асимметричен, коммутатор флудит Unicast во все порты VLAN. IGMP Snooping ограничивает мультикаст, а Storm Control защищает порт от лавины.",
            standardRef = "IEEE 802.1D / 802.1Q • L2 Switching"
        ),
        ChallengeQuestion(
            id = "l2_mtu_jumbo_drop",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Потери крупных кадров при iSCSI / Ceph",
            scenario = "Обычный ping работает идеально, но при записи данных на СХД скорость падает до нуля. Тапните по узлу маршрута, который режет Jumbo-кадры 9000 байт:",
            cliOutput = """
                [Storage-Host] eth0   L2 MTU 9000 | ping -M do -s 8972 -> timeout
                [Leaf-SW]      Et1/1  L2 MTU 9216 | Rx jumbo ok
                [Transit-SW]   Gi0/2  L2 MTU 1500 | Rx jumbo drop
                [Ceph-OSD]     eth0   L2 MTU 9000 | Rx 0 jumbo frames
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Storage-Host", "iSCSI Client", HopStatus.OK),
                TopologyHop("Leaf-SW", "ToR Access", HopStatus.OK),
                TopologyHop("Transit-SW", "Aggregation", HopStatus.OK),
                TopologyHop("Ceph-OSD", "Storage Node", HopStatus.OK)
            ),
            faultHopIndex = 2,
            postMortem = "На транзитном коммутаторе `Transit-SW` остался стандартный MTU 1500 вместо 9000/9216. Для Jumbo Frames сквозной MTU должен быть согласован на каждом коммутаторе и L3-интерфейсе вдоль пути.",
            standardRef = "Jumbo Frames • RFC 1191"
        ),
        ChallengeQuestion(
            id = "l2_igmp_snooping_multicast",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_vlan_stp",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Защита портов от лавины IPTV / Multicast",
            scenario = "После запуска видеопотока multicast 239.10.10.5 на одном сервере нагрузка выросла на портах всех рабочих станций в том же VLAN. Введите название функции L2-коммутатора, отслеживающей сообщения IGMP Join/Leave для точечной доставки мультикаста:",
            expectedAnswers = listOf("igmp snooping", "igmp-snooping"),
            inputHint = "Название функции L2 (2 слова на английском)",
            postMortem = "Без IGMP Snooping коммутатор трактует L2-мультикаст (01:00:5e:...) как broadcast и рассылает во все порты VLAN. `IGMP Snooping` (в связке с IGMP Querier) ограничивает рассылку строго подписанными портами.",
            standardRef = "RFC 4541 • IGMP Snooping"
        ),

        // ==================== ROUTING_L3 ====================
        ChallengeQuestion(
            id = "l3_bgp_best_path_local_pref",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Приоритет атрибутов выбора пути BGP (Best Path)",
            scenario = "Выстройте 4 ключевых атрибута алгоритма BGP Best Path (N-WLLA-OMNI) в точном порядке их проверки от высшего приоритета к низшему:",
            options = listOf(
                "MED (Multi-Exit Discriminator — чем меньше, тем лучше внутри одной соседней AS)",
                "Weight (локальный вес Cisco/FRR на одном роутере — чем выше, тем лучше)",
                "AS_PATH Length (число AS в пути — чем короче, тем лучше)",
                "LOCAL_PREF (распространяется по всей своей AS через iBGP — чем выше, тем лучше)"
            ),
            correctOrderIndices = listOf(1, 3, 2, 0),
            postMortem = "Строгая последовательность: Weight (локально на роутере) -> LOCAL_PREF (для всей AS) -> Local Originate -> AS_PATH Length -> Origin -> MED. Чтобы направить исходящий трафик всей AS через ISP-A, поднимают LOCAL_PREF.",
            standardRef = "RFC 4271 • BGP-4"
        ),
        ChallengeQuestion(
            id = "l3_ospf_stuck_exstart",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "OSPF соседство зависло в состоянии EXSTART",
            scenario = "Подняли новый L2-канал между двумя роутерами в Area 0, но OSPF не переходит в FULL. Изучите отладку и введите параметр интерфейса (аббревиатура), несовпадение которого блокирует обмен пакетами DBD:",
            cliOutput = """
                R1# show ip ospf neighbor
                Neighbor ID     Pri   State           Dead Time   Address         Interface
                10.255.0.2        0   EXSTART/  -     00:00:34    172.16.1.2      Gi0/0
                R1# debug ip ospf adj
                OSPF-4-ADJ: Rcv DBD from 10.255.0.2 on Gi0/0 seq 0x1A3C opt 0x52 flag 0x7 — max payload mismatch, retransmitting
            """.trimIndent(),
            expectedAnswers = listOf("mtu", "ip mtu"),
            inputHint = "Параметр размера пакета на интерфейсе",
            postMortem = "В фазе EXSTART/EXCHANGE роутеры обмениваются пакетами Database Description (DBD), содержащими поле Interface `MTU`. Если MTU не совпадает (1500 против 9000), сосед отбрасывает DBD и соседство застревает в EXSTART.",
            standardRef = "RFC 2328 • OSPFv2"
        ),
        ChallengeQuestion(
            id = "l3_ospf_area0_hello",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Параметры OSPF Hello и соседства",
            scenario = "Сопоставьте каждый параметр OSPF с правилом его согласования между двумя соседними маршрутизаторами:",
            matchPairs = listOf(
                "Router-ID" to "Должен быть уникальным у каждого роутера в домене",
                "Area ID и Stub-флаг" to "Должны строго совпадать, иначе Hello отбрасывается",
                "Hello / Dead интервалы" to "Обязаны быть одинаковыми на обоих концах линка",
                "OSPF Interface Cost" to "Может различаться с двух сторон (асимметрия допустима)"
            ),
            postMortem = "Router-ID обязан быть уникальным, а вот Area ID, маска подсети (в broadcast), тип зоны (Stub/NSSA), аутентификация и таймеры Hello/Dead должны строго совпадать.",
            standardRef = "RFC 2328 • OSPF Hello"
        ),
        ChallengeQuestion(
            id = "l3_bgp_ibgp_split_horizon",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Маршруты от iBGP не доходят до третьего роутера",
            scenario = "Три роутера в одной AS65010 соединены цепочкой R1 — R2 — R3 (iBGP). R2 видит префиксы от R1, но R3 их не получает из-за iBGP Split Horizon. Тапните по узлу, который необходимо настроить как Route Reflector:",
            cliOutput = """
                R2# show bgp ipv4 unicast neighbors 10.0.0.3 advertised-routes
                Total number of prefixes 0
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("R1 (eBGP)", "198.51.100.0/24", HopStatus.OK),
                TopologyHop("R2 (iBGP)", "Core Transit", HopStatus.OK),
                TopologyHop("R3 (iBGP)", "0 prefixes", HopStatus.OK)
            ),
            faultHopIndex = 1,
            postMortem = "По стандарту BGP маршруты от одного iBGP-соседа НЕ анонсируются другому iBGP-соседу (правило Split Horizon). Нужно настроить центральный узел `R2` как Route Reflector (или построить Full Mesh между всеми iBGP-роутерами).",
            standardRef = "RFC 4456 • BGP Route Reflection"
        ),
        ChallengeQuestion(
            id = "l3_bfd_fast_failover",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Субсекундная сходимость BGP/OSPF через L2-коммутатор",
            scenario = "Два роутера соединены через промежуточный L2-коммутатор. При обрыве одного из оптических патч-кордов физический линк на роутере остаётся UP, и переключение BGP занимает 90 секунд. Введите аббревиатуру легковесного протокола быстрой детекции отказа (UDP 3784), который связывают с BGP/OSPF для сходимости за миллисекунды:",
            expectedAnswers = listOf("bfd", "bidirectional forwarding detection"),
            inputHint = "Аббревиатура из 3 букв",
            postMortem = "Когда между L3-роутерами есть L2-среда, Carrier-Delay не срабатывает. `BFD` (Bidirectional Forwarding Detection, RFC 5880) проверяет прохождение пакетов каждые 50 мс и мгновенно уведомляет BGP/OSPF об отказе пути.",
            standardRef = "RFC 5880 • BFD"
        ),
        ChallengeQuestion(
            id = "l3_bgp_active_idle_firewall",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "BGP пиринг застрял в состоянии Active",
            scenario = "Новый eBGP-стык с партнёром бесконечно скачет между Connect и Active. Состояние Active означает, что роутер пытается открыть транспортное соединение, но пакеты режет Firewall. Введите номер целевого TCP-порта BGP, который нужно разрешить в ACL:",
            cliOutput = """
                show ip bgp summary
                Neighbor        V    AS MsgRcvd MsgSent   TblVer  InQ OutQ Up/Down  State/PfxRcd
                203.0.113.2     4 65200       0       0        1    0    0 00:04:12 Active
            """.trimIndent(),
            expectedAnswers = listOf("179", "tcp/179", "tcp 179"),
            inputHint = "Номер TCP-порта (целое число)",
            postMortem = "Состояние `Active` в BGP FSM означает активные попытки установить TCP-сессию на порт `179`. Если TCP/179 заблокирован ACL или нет обратного маршрута, сессия не переходит в OpenSent и Established.",
            standardRef = "RFC 4271 • BGP FSM"
        ),
        ChallengeQuestion(
            id = "l3_ecmp_polarization",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Балансировка трафика ECMP в Clos-фабрике",
            scenario = "Сопоставьте метод балансировки / параметр ECMP с его последствием для трафика в фабрике Spine-Leaf:",
            matchPairs = listOf(
                "Per-packet ECMP" to "Нарушает порядок TCP-пакетов (out-of-order) и снижает скорость",
                "5-Tuple Hashing" to "Сохраняет порядок пакетов в рамках одного TCP/UDP-потока",
                "Одинаковый Hash-Seed на Leaf и Spine" to "Вызывает ECMP Polarization (перекос нагрузки на один Spine)",
                "Уникальный Hash-Seed на каждом уровне" to "Равномерно распределяет потоки без поляризации"
            ),
            postMortem = "Per-packet ломает TCP, а одинаковый hash-seed на нескольких уровнях Clos даёт ECMP polarization. Используется L4 5-tuple hashing с разными seed на Leaf и Spine.",
            standardRef = "Clos Fabric • RFC 2991"
        ),
        ChallengeQuestion(
            id = "l3_ttl_loop_icmp_11",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Маршрутная петля в mtr / traceroute",
            scenario = "Команда mtr показывает бесконечное чередование адресов 10.10.1.2 и 10.10.1.1 с истечением TTL (ICMP Type 11). Изучите таблицы маршрутизации и тапните по узлу, чей некорректный статический маршрут замыкает петлю в сторону цели:",
            cliOutput = """
                mtr: 3. 10.10.1.2 -> 4. 10.10.1.1 -> 5. 10.10.1.2 -> !TTL exceeded
                Core-R1# ip route 10.20.0.0/24 via 10.10.1.1 (ошибочный next-hop обратно в ядро!)
                Core-R2# ip route 10.20.0.0/22 via 10.10.1.2 (агрегат без Null0)
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Host", "TTL=64", HopStatus.OK),
                TopologyHop("Core-R1", "10.10.1.2", HopStatus.OK),
                TopologyHop("Core-R2", "10.10.1.1", HopStatus.OK),
                TopologyHop("Target", "10.20.0.10", HopStatus.OK)
            ),
            faultHopIndex = 1,
            postMortem = "Между Core-R1 и Core-R2 образовалась маршрутная петля (например, summary route без discard-маршрута в `Null0`). Пакет крутится до обнуления TTL и отбрасывается с ICMP Type 11 Time Exceeded.",
            standardRef = "ICMP Type 11 • Routing Loop"
        ),

        // ==================== SUBNETTING_IP ====================
        ChallengeQuestion(
            id = "ip_rfc3021_p2p",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Экономия IPv4 на стыках точка-точка",
            scenario = "На линках P2P между роутерами часто выделяют /30 (4 адреса, 2 полезных). Введите минимальный CIDR-префикс (в формате /XX), который позволяет RFC 3021 для P2P-линков, чтобы использовать всего 2 адреса без потерь на network и broadcast:",
            expectedAnswers = listOf("/31", "31", "255.255.255.254"),
            inputHint = "Формат: /XX",
            postMortem = "RFC 3021 разрешает `/31` (маска 255.255.255.254) на point-to-point интерфейсах: широковещательный адрес не нужен, оба IP назначаются интерфейсам роутеров.",
            standardRef = "RFC 3021"
        ),
        ChallengeQuestion(
            id = "ip_cgnat_range",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Адресное пространство Carrier-Grade NAT",
            scenario = "Введите точный CIDR-блок IPv4 (RFC 6598), зарезервированный IANA для Shared Address Space (CGNAT) у провайдеров, чтобы не пересекаться с RFC 1918 у абонентов:",
            expectedAnswers = listOf("100.64.0.0/10"),
            inputHint = "Формат CIDR, напр. 192.168.0.0/16",
            postMortem = "`100.64.0.0/10` (от 100.64.0.0 до 100.127.255.255) выделен в RFC 6598 специально для CGNAT и overlay-сетей.",
            standardRef = "RFC 6598"
        ),
        ChallengeQuestion(
            id = "ip_ipv6_ndp_slaac",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "IPv6 хост не получает адрес по SLAAC",
            scenario = "На интерфейсе роутера настроен IPv6, но клиенты не формируют глобальный адрес (GUA), хотя IPv6 link-local fe80:: есть. Введите аббревиатуру (2 буквы) обязательного ICMPv6-сообщения от роутера, которого не хватает в tcpdump для работы SLAAC:",
            cliOutput = """
                tcpdump -ni eth0 icmp6
                > Neighbor Solicitation / Advertisement seen
                > Periodic gateway prefix/autocfg multicast: 0 packets received
            """.trimIndent(),
            expectedAnswers = listOf("ra", "router advertisement", "134"),
            inputHint = "Аббревиатура из 2 букв",
            postMortem = "Для автонастройки SLAAC необходим протокол NDP и сообщения Router Advertisement (`RA`, ICMPv6 Type 134) с префиксом длиной строго `/64`.",
            standardRef = "RFC 4861 / RFC 4862"
        ),
        ChallengeQuestion(
            id = "ip_pmtud_icmp_blackhole",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "PMTUD Blackhole за IPSec/PPPoE туннелем",
            scenario = "После включения туннеля с MTU 1420 SSH-подключение проходит, но при выводе длинного `ls -la` сессия намертво зависает. Проанализируйте путь и тапните по узлу, создающему PMTUD Blackhole:",
            cliOutput = """
                [Client]    eth0 MTU 1500 (DF=1) | ICMP Frag-Needed Rx: 0
                [Edge-FW]   rule 20: deny ip proto 1 any any (counters: +412 hits)
                [Tunnel-GW] tun0 MTU 1420        | ICMP Type 3 Code 4 Tx: +412
                [Server]    eth0 MTU 1500        | TCP retransmitting 1460B segments
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Client", "DF=1, 1500B", HopStatus.OK),
                TopologyHop("Edge-FW", "Perimeter ACL", HopStatus.OK),
                TopologyHop("Tunnel-GW", "MTU 1420", HopStatus.OK),
                TopologyHop("Server", "SSH Host", HopStatus.OK)
            ),
            faultHopIndex = 1,
            postMortem = "Узел `Edge-FW` слепо отбрасывает ICMP Type 3 Code 4 (Fragmentation Needed), не давая клиенту узнать о меньшем MTU 1420B. Решение: разрешить ICMP Fragmentation Needed / Packet Too Big + включить TCP MSS Clamping (1380).",
            standardRef = "RFC 1191 / RFC 8201"
        ),
        ChallengeQuestion(
            id = "ip_nat_conntrack_exhaustion",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Обрывы соединений на Linux NAT-шлюзе под нагрузкой",
            scenario = "При пике HTTP-запросов новые соединения сбрасываются, хотя CPU и полоса канала загружены всего на 25%. Введите имя sysctl-параметра ядра Linux, который необходимо увеличить для расширения переполненной таблицы состояний NAT:",
            cliOutput = """
                dmesg | tail -n 2
                [419203.112] nf_conntrack: table full, dropping packet
            """.trimIndent(),
            expectedAnswers = listOf("nf_conntrack_max", "net.netfilter.nf_conntrack_max"),
            inputHint = "Имя sysctl-параметра ядра Linux",
            postMortem = "Таблица `nf_conntrack` хранит состояние каждой NAT/stateful-сессии. При достижении `nf_conntrack_max` (по умолчанию 65536) ядро дропает новые пакеты; решение — увеличить `net.netfilter.nf_conntrack_max` и перевести чистый транзит в NOTRACK.",
            standardRef = "Linux Netfilter Conntrack"
        ),
        ChallengeQuestion(
            id = "ip_ipv6_ula_vs_gua",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Диапазоны адресов IPv6 и их назначение",
            scenario = "Сопоставьте каждый зарезервированный IPv6-префикс с его инженерной ролью:",
            matchPairs = listOf(
                "fc00::/7 (fd00::/8)" to "ULA — локальная корпоративная маршрутизация без интернета",
                "fe80::/10" to "Link-Local — работает только в пределах одного L2-сегмента",
                "2000::/3" to "GUA — глобально маршрутизируемые публичные адреса",
                "ff00::/8" to "Multicast — групповая рассылка (замена broadcast в IPv6)"
            ),
            postMortem = "ULA (RFC 4193) — аналог RFC 1918 (на практике используют `fd00::/8` со случайным 40-битным Global ID), `fe80::/10` не маршрутизируется за пределы линка, а `ff00::/8` обслуживает мультикаст и NDP.",
            standardRef = "RFC 4193 / RFC 4291 • IPv6"
        ),

        // ==================== OVERLAY_CLOUD ====================
        ChallengeQuestion(
            id = "ovl_vxlan_mtu_overhead",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Накладные расходы VXLAN на физическом MTU",
            scenario = "Вы разворачиваете VXLAN-фабрику поверх IPv4 без VLAN-тега, где гостевые ВМ отправляют пакеты 1500 байт. Сколько байт overhead суммарно добавляют внешние заголовки инкапсуляции VXLAN (Ethernet + Outer IPv4 + Outer UDP + VXLAN)? Введите точное число:",
            expectedAnswers = listOf("50", "50b", "50 bytes"),
            inputHint = "Целое число байт (или минимальный суммарный overhead)",
            postMortem = "VXLAN поверх IPv4 добавляет 14 + 20 + 8 + 8 = `50` байт (и 54B с 802.1Q, 70B поверх IPv6). Поэтому Underlay MTU выставляют >= 1550 (обычно 1600–9216 байт).",
            standardRef = "RFC 7348 • VXLAN"
        ),
        ChallengeQuestion(
            id = "ovl_bgp_evpn_type2_type5",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Тип маршрута BGP EVPN для внешних подсетей",
            scenario = "В фабрике Spine-Leaf на базе BGP EVPN + VXLAN нужно анонсировать внешнюю IP-подсеть целиком из VRF (IP Prefix Route, аналог L3VPN), а не конкретный MAC/IP хоста. Введите номер типа маршрута EVPN (одна цифра):",
            expectedAnswers = listOf("5", "type 5", "type-5", "evpn type-5", "evpn type 5"),
            inputHint = "Цифра от 1 до 5",
            postMortem = "EVPN Type-5 (IP Prefix Route, RFC 9136) переносит агрегированные IP-подсети между VRF и внешними маршрутизаторами, тогда как Type-2 анонсирует конкретные MAC/IP хостов, а Type-3 — BUM-деревья.",
            standardRef = "RFC 7432 / RFC 9136"
        ),
        ChallengeQuestion(
            id = "ovl_k8s_cilium_ebpf",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Диагностика дропов в Kubernetes CNI (Cilium / eBPF)",
            scenario = "Pod-А не может достучаться до сервиса Pod-Б в другом namespace на порт TCP/8080, хотя kube-dns резолвит имя корректно. Изучите лог Hubble и укажите стандартный ресурс Kubernetes/Cilium, правило которого заблокировало пакет:",
            cliOutput = """
                hubble observe --pod payments/checkout-7f9b --verdict DROPPED
                Apr 12 10:14:22 DROPPED 10.244.2.15:48122 -> 10.244.5.8:8080 tcp SYN (Ingress rule check failed, src_identity=4120 -> dst_identity=8891)
            """.trimIndent(),
            expectedAnswers = listOf("networkpolicy", "ciliumnetworkpolicy", "policy denied"),
            inputHint = "Название ресурса K8s / Cilium",
            postMortem = "Вердикт `Policy denied` означает блокировку пакетов правилами Kubernetes `NetworkPolicy` или `CiliumNetworkPolicy` на уровне eBPF tc/XDP. Необходимо проверить Ingress/Egress правила обоих namespace.",
            standardRef = "Kubernetes NetworkPolicy • eBPF"
        ),
        ChallengeQuestion(
            id = "ovl_asym_routing_stateful",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Асимметричная маршрутизация через два Stateful Firewall",
            scenario = "В облачном гибриде исходящий SYN идёт через FW-1, а ответный SYN-ACK возвращается через другой независимый FW-2, и сессия рвётся. Тапните по узлу, отбрасывающему ответный пакет как out-of-state:",
            topologyHops = listOf(
                TopologyHop("App-Server", "SYN ->", HopStatus.OK),
                TopologyHop("FW-1", "Ingress FW", HopStatus.OK),
                TopologyHop("FW-2", "Egress FW", HopStatus.OK),
                TopologyHop("Client", "No Response", HopStatus.OK)
            ),
            faultHopIndex = 2,
            postMortem = "`FW-2` не видел исходного SYN в таблице состояний и дропает ответный SYN-ACK. Решение — симметричный роутинг (AS-path prepending/MED/SNAT) или активная кластерная синхронизация таблиц сессий между FW-1 и FW-2.",
            standardRef = "Stateful Inspection • Asymmetric Flow"
        ),
        ChallengeQuestion(
            id = "ovl_vtep_vni_mismatch",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Нет L2-связности между серверами в одном VXLAN-сегменте",
            scenario = "На Leaf-1 и Leaf-2 подняты BGP EVPN сессии, но хосты в VLAN 100 не пингуют друг друга через фабрику. Эталонная схема сегментации задана на Leaf-1. Сверьте таблицу маппинга и введите верный номер VNI (число), который необходимо настроить для VLAN 100 на Leaf-2:",
            cliOutput = """
                Leaf-1: vlan 100 -> vn-segment 10100 | vlan 200 -> vn-segment 10200
                Leaf-2: vlan 100 -> vn-segment 10200 | vlan 200 -> vn-segment 10200
                Leaf-1# show nve peers -> 10.255.0.2 (UP)
            """.trimIndent(),
            expectedAnswers = listOf("10100"),
            inputHint = "Номер VNI (целое число)",
            postMortem = "Чтобы VTEP обменивались кадрами одного L2-сегмента, VXLAN Network Identifier (VNI) должен совпадать на обоих Leaf — `10100` (наряду с согласованными EVPN Route-Target).",
            standardRef = "VXLAN EVPN • UDP 4789"
        ),

        // ==================== SECURITY_VPN ====================
        ChallengeQuestion(
            id = "sec_wireguard_allowedips",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "WireGuard туннель поднят, но трафик к подсети не уходит",
            scenario = "Между офисом и ЦОД (маска /24, целевой сервер 10.99.0.10) настроен WireGuard. Рукопожатие (latest handshake) проходит, но пакеты к 10.99.0.10 не уходят в wg0. Какой целевой CIDR нужно добавить в `AllowedIPs` пира ЦОД на стороне офиса?",
            cliOutput = """
                wg show wg0
                peer: x8K2...9Lp=
                  endpoint: 198.51.100.44:51820
                  allowed ips: 10.8.0.2/32
                  latest handshake: 14 seconds ago
            """.trimIndent(),
            expectedAnswers = listOf("10.99.0.0/24"),
            inputHint = "Формат CIDR удалённой подсети ЦОД",
            postMortem = "По принципу Cryptokey Routing в WireGuard поле `AllowedIPs` служит и таблицей маршрутизации, и входным ACL. Без добавления `10.99.0.0/24` ядро не направит и не примет пакеты для подсети ЦОД через этот пир.",
            standardRef = "WireGuard Cryptokey Routing"
        ),
        ChallengeQuestion(
            id = "sec_rpki_rov_invalid",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_rpki_urpf",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Префикс клиента отклонён при фильтрации BGP RPKI",
            scenario = "После включения BGP Route Origin Validation (ROV) с дропом Invalid маршрутов префикс клиента отклонён. Введите название криптографического объекта RPKI (аббревиатура из 3 букв), запись которого клиент забыл обновить под новый Origin AS или MaxLength:",
            cliOutput = """
                show bgp ipv4 unicast 192.0.2.0/24
                Origin AS: 65400, RPKI validation state: invalid (MaxLength exceeded or wrong origin AS)
            """.trimIndent(),
            expectedAnswers = listOf("roa", "route origin authorization"),
            inputHint = "Аббревиатура из 3 букв",
            postMortem = "Запись `ROA` (Route Origin Authorization) связывает префикс, MaxLength и разрешённый Origin AS. Несовпадение при проверке ROV переводит маршрут в статус Invalid и отбрасывает его.",
            standardRef = "RFC 6811 • RPKI ROV"
        ),
        ChallengeQuestion(
            id = "sec_ipsec_nat_t_4500",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "IPsec IKEv2 за NAT-устройством",
            scenario = "Один из VPN-шлюзов стоит за NAT. Первый обмен IKE_SA_INIT идёт на UDP/500, но обычный ESP (IP protocol 50) через PAT/NAT не проходит. На какой UDP-порт переключается IKEv2 с инкапсуляцией ESP при обнаружении NAT (NAT-T)?",
            expectedAnswers = listOf("4500", "udp/4500", "udp 4500"),
            inputHint = "Номер UDP-порта (целое число)",
            postMortem = "При обнаружении NAT в IKE_SA_INIT шлюзы переключаются на порт `UDP/4500` (NAT Traversal, RFC 3947), оборачивая ESP в UDP-датаграммы с портами.",
            standardRef = "RFC 3947 / RFC 7296 • IKEv2"
        ),
        ChallengeQuestion(
            id = "sec_urpf_loose_vs_strict",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_rpki_urpf",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Защита от спуфинга: uRPF Strict vs Loose и RPKI",
            scenario = "Сопоставьте механизм безопасности периметра с условием его корректного применения:",
            matchPairs = listOf(
                "uRPF Strict Mode" to "Только симметричные клиентские стыки (обратный маршрут строго на тот же порт)",
                "uRPF Loose Mode" to "Мультихоминг/асимметрия (достаточно любого маршрута в FIB без учёта порта)",
                "BCP 38 Ingress Filter" to "ACL на границе доступа, разрешающий только легитимные Source IP клиента",
                "RPKI ROV" to "Криптографическая валидация Origin AS и MaxLength BGP-префиксов"
            ),
            postMortem = "При мультихоминге Strict uRPF отбрасывает легитимный асимметричный трафик — вместо него применяют Loose uRPF или явные ingress ACL (BCP 38).",
            standardRef = "RFC 3704 • BCP 84 uRPF"
        ),
        ChallengeQuestion(
            id = "sec_8021x_mab_fallback",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Аутентификация сетевых принтеров в кампусной сети",
            scenario = "В офисе внедрён NAC по стандарту IEEE 802.1X, но старые принтеры и IP-камеры не имеют supplicant-клиента 802.1X. Введите аббревиатуру механизма (3 буквы), который авторизует такие устройства на RADIUS по их MAC-адресу:",
            expectedAnswers = listOf("mab", "mac authentication bypass"),
            inputHint = "Аббревиатура из 3 букв",
            postMortem = "При отсутствии 802.1X supplicant коммутатор переходит к `MAB` (MAC Authentication Bypass): отправляет MAC-адрес на RADIUS/ISE, помещая принтер в изолированный IoT/Printer VLAN с жёстким dACL.",
            standardRef = "IEEE 802.1X / MAB"
        ),
        ChallengeQuestion(
            id = "sec_dns_amplification",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Локализация DNS Amplification DDoS-атаки",
            scenario = "Открытый DNS-резолвер вашей сети используют для атак усиления на UDP/53. Упорядочите шаги защиты DNS-инфраструктуры от выявления до системного предотвращения:",
            options = listOf(
                "Внедрить RRL (Response Rate Limiting) и фильтрацию крупных ANY/TXT-ответов",
                "Запретить рекурсию (allow-recursion) всем внешним IP, оставив только доверенные подсети",
                "Внедрить BCP 38 на пограничных роутерах для блокировки спуфинга Source IP",
                "Проверить сервер через `dig @server google.com` извне и зафиксировать открытый резолвер"
            ),
            correctOrderIndices = listOf(3, 1, 0, 2),
            postMortem = "Сначала подтверждаем Open Resolver, затем немедленно закрываем рекурсию для интернета, ограничиваем темп ответов (RRL) и обеспечиваем BCP 38 (anti-spoofing) на сети.",
            standardRef = "BCP 140 / BCP 38 • DNS Security"
        ),

        // ==================== MODERN_PROTOCOLS ====================
        ChallengeQuestion(
            id = "mod_http3_quic_udp443",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_quic_tls",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Деградация современного веб-трафика (HTTP/3)",
            scenario = "В корпоративной сети браузеры долго «думают» перед открытием облачных сервисов, а затем переключаются на HTTP/2, хотя TCP/443 открыт. Введите транспорт и порт (в формате `proto/port`), которые нужно разрешить на Firewall для работы HTTP/3 QUIC:",
            cliOutput = """
                curl -I --http3 https://edge.example.net
                curl: (7) QUIC connection timeout (blocked by corporate firewall)
            """.trimIndent(),
            expectedAnswers = listOf("udp/443", "udp 443", "443 udp", "443"),
            inputHint = "Транспорт и порт (proto/port)",
            postMortem = "HTTP/3 (RFC 9114) работает поверх QUIC по `UDP/443` со встроенным TLS 1.3. Если Firewall блокирует UDP/443, браузер теряет время на таймауте до fallback на TCP/443 (Happy Eyeballs).",
            standardRef = "RFC 9000 / RFC 9114 • HTTP/3"
        ),
        ChallengeQuestion(
            id = "mod_dnssec_servfail_time",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Все резолверы отдают SERVFAIL для подписанных доменов",
            scenario = "На локальном валидирующем DNS-резолвере перестали открываться сайты с DNSSEC. Посмотрите на вывод консоли и введите аббревиатуру (3 буквы) службы/протокола синхронизации времени, из-за сбоя которой проваливается проверка криптоподписей RRSIG:",
            cliOutput = """
                $ date
                Thu Jan  1 00:12:41 UTC 1970
                $ dig +dnssec example.org
                ;; ->>HEADER<<- status: SERVFAIL
            """.trimIndent(),
            expectedAnswers = listOf("ntp", "chrony", "systemd-timesyncd"),
            inputHint = "Сетевой протокол точного времени (3 буквы)",
            postMortem = "Подписи DNSSEC (RRSIG) проверяются по строгому окну времени (Inception/Expiration). Когда системные часы без `NTP` сбрасываются в 1970 год, DNSSEC-валидация отдаёт SERVFAIL (и сам NTP не может разрезолвить домены по DNS — круговая зависимость!).",
            standardRef = "RFC 4035 • DNSSEC & NTP"
        ),
        ChallengeQuestion(
            id = "mod_gnmi_vs_snmp",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Потоковая телеметрия (Streaming Telemetry) vs SNMP",
            scenario = "Для отслеживания микро-всплесков (microbursts) на портах 100G/400G опрос SNMP раз в 60 секунд слеп. Введите название современного протокола OpenConfig (4 буквы), передающего потоковую телеметрию по gRPC / HTTP/2 + Protobuf:",
            expectedAnswers = listOf("gnmi", "grpc network management interface"),
            inputHint = "Аббревиатура протокола OpenConfig (4 буквы)",
            postMortem = "`gNMI` (gRPC Network Management Interface) реализует push-модель подписки (on-change / sub-second sample) на схемы OpenConfig YANG поверх HTTP/2 и Protobuf.",
            standardRef = "OpenConfig • gNMI / gRPC"
        ),
        ChallengeQuestion(
            id = "mod_tls13_0rtt_handshake",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_quic_tls",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Фазы установления HTTPS поверх QUIC + TLS 1.3",
            scenario = "Упорядочите этапы первого подключения клиента к серверу HTTP/3 (QUIC + TLS 1.3) с получением ответа без отдельного TCP 3-way handshake:",
            options = listOf(
                "Клиент шлёт HTTP/3 GET-запрос и подтверждает завершение TLS-рукопожатия (Finished)",
                "Клиент отправляет QUIC Initial пакет, внутри которого сразу упакован TLS ClientHello с KeyShare",
                "Сервер отвечает потоком данных ответа HTTP/3 в мультиплексированных QUIC-стримах",
                "Сервер отвечает за один RTT: QUIC Initial+Handshake (ServerHello, сертификат, EncryptedExtensions)"
            ),
            correctOrderIndices = listOf(1, 3, 0, 2),
            postMortem = "QUIC объединяет транспортный и криптографический handshake TLS 1.3 в 1-RTT для нового соединения (и 0-RTT при PSK-возобновлении), исключая накладные расходы отдельного TCP SYN/SYN-ACK.",
            standardRef = "RFC 8446 / RFC 9000 • TLS 1.3 & QUIC"
        ),
        ChallengeQuestion(
            id = "mod_tcp_timewait_vs_syn",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_dns_tcp",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Диагностика сокетов в Linux через ss",
            scenario = "На балансировщике десятки тысяч полуоткрытых сокетов в состоянии SYN-RECV, новые клиенты не могут подключиться. Введите имя sysctl-параметра ядра Linux, включающего защиту от переполнения SYN-очереди:",
            cliOutput = """
                $ ss -ant | awk '{print $1}' | sort | uniq -c
                  48210 SYN-RECV
                    412 ESTAB
            """.trimIndent(),
            expectedAnswers = listOf("tcp_syncookies", "net.ipv4.tcp_syncookies", "syncookies"),
            inputHint = "Имя sysctl-параметра ядра Linux",
            postMortem = "Массовые сокеты в `SYN-RECV` — признак SYN-flood (или асимметрии SYN-ACK). Механизм `tcp_syncookies` кодирует состояние полуоткрытого соединения в начальный Sequence Number (ISN) SYN-ACK без выделения памяти до прихода ACK.",
            standardRef = "RFC 4987 • TCP SYN Flood"
        ),
        ChallengeQuestion(
            id = "mod_doh_dot_ports",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_dns_tcp",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Транспорт и порты современных сервисов",
            scenario = "Сопоставьте каждый протокол с его стандартным транспортным портом и протоколом:",
            matchPairs = listOf(
                "DoT (DNS over TLS)" to "TCP/853 (выделенный шифрованный порт)",
                "DoH (DNS over HTTPS)" to "TCP/UDP 443 (маскируется в HTTPS)",
                "BFD (Быстрый failover)" to "UDP/3784 (control packets)",
                "WireGuard VPN" to "UDP/51820 (по умолчанию)"
            ),
            postMortem = "DoT (RFC 7858) легко контролировать на корпоративном Firewall по порту TCP/853, тогда как DoH (RFC 8484) использует стандартный порт 443.",
            standardRef = "RFC 7858 / RFC 8484"
        ),
        ChallengeQuestion(
            id = "mod_srv6_segment_routing",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Сравнение MPLS RSVP-TE и Segment Routing (SRv6)",
            scenario = "Сопоставьте ключевую архитектурную концепцию с её ролью в современных операторских сетях:",
            matchPairs = listOf(
                "SRv6 SID List (SRH)" to "Кодирует путь источника прямо в IPv6-заголовке без состояния на транзите",
                "RSVP-TE / LDP" to "Требует хранения состояния каждого туннеля на всех транзитных роутерах",
                "TI-LFA" to "Мгновенный локальный ремонт маршрута (<50 мс) с гарантией без петель",
                "OpenConfig YANG" to "Вендоро-независимая модель данных для gNMI/NETCONF"
            ),
            postMortem = "В Segment Routing путь задаётся источником в виде списка инструкций (SID), поэтому транзитным роутерам не нужно поддерживать тысячи состояний LDP/RSVP-TE.",
            standardRef = "RFC 8402 / RFC 8986 • SRv6"
        )
    ) + SeniorHardcoreBank.hardcoreQuestions + TopologyChallengeBank.topologyQuestions

    fun questionsByDomain(domain: NetworkDomain): List<ChallengeQuestion> =
        allQuestions.filter { it.domain == domain }

    fun questionsByTopic(topicId: String): List<ChallengeQuestion> =
        allQuestions.filter { it.topicId == topicId }

    fun questionsForMode(mode: GameMode): List<ChallengeQuestion> {
        return when (mode) {
            GameMode.HARDCORE_LAB -> allQuestions.filter {
                it.difficulty == 3 || it.challengeType == ChallengeType.EXACT_INPUT ||
                    it.challengeType == ChallengeType.ORDERED_SEQUENCE || it.challengeType == ChallengeType.MATCH_PAIRS
            }
            GameMode.INCIDENT_LAB -> allQuestions.filter {
                it.modeTag == GameMode.INCIDENT_LAB || it.cliOutput != null
            }
            GameMode.PACKET_PATH -> allQuestions.filter {
                it.modeTag == GameMode.PACKET_PATH || it.topologyHops.isNotEmpty()
            }
            GameMode.TOPOLOGY_LAB -> allQuestions.filter {
                it.challengeType == ChallengeType.TOPOLOGY_BUILD
            }
            GameMode.PROTOCOL_BLITZ -> allQuestions.filter { it.modeTag == GameMode.PROTOCOL_BLITZ }
            else -> allQuestions
        }
    }
}

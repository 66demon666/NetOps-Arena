package com.example.data.content

import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.GameMode
import com.example.model.HopStatus
import com.example.model.NetworkDomain
import com.example.model.TopologyHop

object SeniorHardcoreBank {

    val hardcoreQuestions: List<ChallengeQuestion> = listOf(
        // 1. EXACT_INPUT: BGP Best Path Tie-Breaker
        ChallengeQuestion(
            id = "hc_bgp_bestpath_tiebreaker",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "BGP Best Path: реальный разбор RIB",
            scenario = "На роутере FRR (bgp always-compare-med НЕ включён) в таблице BGP для префикса 185.12.40.0/24 присутствуют 4 валидных пути. Пройдите алгоритм N-WLLA-OMNI и введите IP Next-Hop лучшего маршрута.",
            cliOutput = """
                BGP routing table entry for 185.12.40.0/24
                Paths: (4 available, best #?)
                  65200 64512
                    10.10.1.1 from 10.10.1.1 (10.255.0.11)
                      Origin IGP, metric 150, localpref 100, valid, external
                  65300 64512
                    10.10.2.2 from 10.10.2.2 (10.255.0.22)
                      Origin incomplete, localpref 100, valid, external
                  65100 64512
                    10.10.3.3 from 10.10.3.3 (10.255.0.33)
                      Origin IGP, metric 20, localpref 100, valid, internal (IGP metric 5)
                  65400 64512
                    10.10.4.4 from 10.10.4.4 (10.255.0.44)
                      Origin IGP, metric 10, localpref 100, valid, external
            """.trimIndent(),
            expectedAnswers = listOf("10.10.1.1"),
            inputHint = "Введите IPv4-адрес Next-Hop",
            postMortem = "Разбор по шагам:\n1) Weight = 0, LocalPref = 100, AS_PATH длина = 2 у всех четырёх.\n2) Origin: у 10.10.2.2 стоит 'incomplete (?)' — он проигрывает трем другим с 'IGP (i)'.\n3) MED: 10.10.1.1 (AS 65200), 10.10.3.3 (AS 65100) и 10.10.4.4 (AS 65400) пришли из РАЗНЫХ соседних AS! Так как `always-compare-med` выключен, MED НЕ сравнивается!\n4) eBGP > iBGP: отпадает internal 10.10.3.3.\n5) Остаются external 10.10.1.1 (Router-ID 10.255.0.11) и 10.10.4.4 (10.255.0.44). IGP metric до Next-Hop одинаков (connected), побеждает наименьший Router-ID -> 10.10.1.1!",
            standardRef = "RFC 4271 • BGP Best Path"
        ),

        // 2. EXACT_INPUT: OSPF NSSA Type-7 -> Type-5 Translator
        ChallengeQuestion(
            id = "hc_ospf_nssa_translator",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "OSPF NSSA: выборы транслятора Type-7 в Type-5",
            scenario = "В OSPF Area 10 (NSSA) есть два ABR: R-A (Router-ID 10.255.0.10) и R-B (Router-ID 10.255.0.25). На обоих включён режим `nssa translate type7 suppress-fa` по умолчанию (candidate). Какой Router-ID будет выполнять трансляцию LSA Type-7 в Type-5 для Area 0?",
            cliOutput = """
                Area 10: NSSA
                ABR-1: Router-ID 10.255.0.10 | OSPF Loopback cost 10
                ABR-2: Router-ID 10.255.0.25 | OSPF Loopback cost 50
            """.trimIndent(),
            expectedAnswers = listOf("10.255.0.25"),
            inputHint = "Введите IPv4 Router-ID победителя",
            postMortem = "Согласно RFC 3101, среди ABR-кандидатов в одной NSSA-зоне транслятором LSA Type-7 -> Type-5 выбирается ABR с НАИВЫСШИМ Router-ID (10.255.0.25), чтобы избежать дублирования Type-5 LSA в Backbone Area 0.",
            standardRef = "RFC 3101 • OSPF NSSA"
        ),

        // 3. EXACT_INPUT: GRE over IPsec TCP MSS Math
        ChallengeQuestion(
            id = "hc_gre_ipsec_mss_math",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Расчёт точного TCP MSS внутри GRE + IPsec NAT-T",
            scenario = "Внешний канал имеет MTU 1500. Поверх него поднят туннель GRE внутри IPsec ESP Tunnel Mode (AES-256-GCM) с NAT-T. Используя стек инкапсуляции в консоли, рассчитайте и введите максимальное значение `ip tcp adjust-mss` (число в байтах) для внутреннего IPv4-трафика без фрагментации:",
            cliOutput = """
                WAN MTU = 1500 bytes
                Stack: Outer IP(20B) + NAT-T UDP(8B) + ESP Hdr(8B) + IV(8B) + GRE-IP(20B) + GRE(4B) + ICV/Pad(18B)
                Inner flow: Standard IPv4 + TCP (without TCP options)
            """.trimIndent(),
            expectedAnswers = listOf("1374"),
            inputHint = "Введите целое число байт",
            postMortem = "Внутренний IP MTU = 1500 - 86 = 1414 байт. Вычитаем стандартные заголовки внутреннего IPv4 (20B) + TCP (20B) = 40 байт: 1414 - 40 = 1374 байта. (На практике с учётом TCP timestamps 12B часто берут 1360, но точный базовый MSS = 1374).",
            standardRef = "IPsec NAT-T + GRE MSS"
        ),

        // 4. MATCH_PAIRS: BGP Route Reflector & Cluster-List / Next-Hop-Self
        ChallengeQuestion(
            id = "hc_bgp_rr_drop_pairs",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "BGP Route Reflector: атрибуты и механизмы петлепредотвращения",
            scenario = "Сопоставьте каждый механизм/атрибут BGP Route Reflector (RFC 4456) с его реальным поведением в сети:",
            cliOutput = """
                RR1# show bgp ipv4 unicast 198.51.100.0/24
                  Next hop 203.0.113.1 (inaccessible on RR-Client!)
                  Originator ID: 10.255.0.1, Cluster list: 10.0.0.100
            """.trimIndent(),
            matchPairs = listOf(
                "ORIGINATOR_ID" to "Router-ID исходного iBGP-инициатора; отбрасывается при совпадении со своим",
                "CLUSTER_LIST" to "Список Cluster-ID; защищает пару RR от циклических отражений",
                "NEXT_HOP на RR" to "По умолчанию НЕ перезаписывается при отражении iBGP-маршрутов",
                "eBGP border ASBR" to "Требует next-hop-self, иначе клиенты не видят внешний Next-Hop"
            ),
            postMortem = "В архитектуре Route Reflection:\n• RR по стандарту RFC 4456 сохраняет NEXT_HOP неизменным (клиенту нужен маршрут в IGP либо `next-hop-self` на ASBR).\n• ORIGINATOR_ID и CLUSTER_LIST обеспечивают защиту от петель без AS_PATH модификации.",
            standardRef = "RFC 4456 • Route Reflection"
        ),

        // 5. MATCH_PAIRS: EVPN VXLAN Route Types & Mobility
        ChallengeQuestion(
            id = "hc_evpn_silent_host_pairs",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "BGP EVPN VXLAN: маршруты Type 1–5 и vMotion",
            scenario = "В фабрике Symmetric IRB сопоставьте ключевые механизмы BGP EVPN с их назначением в Control Plane:",
            matchPairs = listOf(
                "EVPN Type-2" to "Анонс MAC и MAC/IP конкретного конечного хоста (L2/Host routing)",
                "EVPN Type-3" to "Построение BUM/Ingress Replication дерева между VTEP",
                "EVPN Type-5" to "Анонс внешней IP-подсети (IP Prefix Route) в L3 VNI",
                "MAC Mobility Seq" to "Приоритет новой локации ВМ после vMotion / миграции"
            ),
            postMortem = "В Symmetric IRB оба Leaf используют единый L3 VNI и Anycast Gateway. EVPN Type-2 с увеличенным Sequence Number решает миграцию ВМ (MAC Mobility), Type-3 рассылает BUM, а Type-5 анонсирует L3-префиксы.",
            standardRef = "RFC 7432 / RFC 9135 • EVPN IRB"
        ),

        // 6. EXACT_INPUT: TCP ss -ti Bottleneck Metric
        ChallengeQuestion(
            id = "hc_tcp_ss_ti_bufferbloat",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_dns_tcp",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Анализ узкого места TCP по выводу `ss -ti`",
            scenario = "На сервере хранилища скорость отдачи упала до ~14 Мбит/с при свободной сети 1G. Изучите вывод `ss -ti` и введите точное имя счётчика-метрики, доказывающее, что передача упирается именно в буфер приёмного окна клиента:",
            cliOutput = """
                ESTAB 0 1842900 10.20.0.10:443 198.51.100.77:51902
                  cubic wscale:7,7 rto:612 rtt:285.4/42.1 ato:40 mss:1448 pmtu:1500
                  cwnd:340 ssthresh:180 bytes_acked:9821440 segs_out:8210
                  retrans:2/412 pacing_rate 14.2Mbps delivery_rate 13.8Mbps busy:4200ms rwnd_limited:3800ms
            """.trimIndent(),
            expectedAnswers = listOf("rwnd_limited", "rwnd_limited:3800ms"),
            inputHint = "Точное имя метрики из вывода ss -ti",
            postMortem = "Метрика `rwnd_limited:3800ms` (из `busy:4200ms`) означает, что 90% времени сокет не мог отправлять данные, потому что приёмное окно клиента (RWIN) было заполнено. При этом `pmtu:1500` и `mss:1448` в норме, а `Send-Q: 1842900` + `rtt:285ms` показывают сопутствующий bufferbloat.",
            standardRef = "Linux iproute2 `ss -ti` • BBR/Cubic"
        ),

        // 7. ORDERED_SEQUENCE: Linux Netfilter Packet Flow
        ChallengeQuestion(
            id = "hc_netfilter_packet_flow",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Цепочка прохождения транзитного пакета в Linux Netfilter",
            scenario = "Вы пишете правила nftables/iptables и `ip rule` для транзитного шлюза с NAT и маркировкой пакетов. Расставьте этапы прохождения транзитного пакета в строгом порядке от входа до выхода:",
            options = listOf(
                "Routing Decision (поиск маршрута в RIB/FIB)",
                "PREROUTING (raw -> conntrack -> mangle -> dst NAT / DNAT)",
                "POSTROUTING (mangle -> src NAT / SNAT / MASQUERADE)",
                "FORWARD (mangle -> filter)"
            ),
            correctOrderIndices = listOf(1, 0, 3, 2),
            postMortem = "Точный порядок в ядре Linux:\n1. PREROUTING (сначала raw/NOTRACK, затем conntrack, mangle, и DNAT — именно ДО роутинга, чтобы маршрутизация видела уже новый Destination IP!).\n2. Routing Decision.\n3. FORWARD (фильтрация транзита).\n4. POSTROUTING (mangle и SNAT/Masquerade прямо перед отправкой в NIC).",
            standardRef = "Linux Kernel Netfilter Hooks"
        ),

        // 8. ORDERED_SEQUENCE: BGP Graceful Shutdown (RFC 8326)
        ChallengeQuestion(
            id = "hc_bgp_graceful_shutdown_order",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Бесшовный вывод бордер-роутера (BGP Graceful Shutdown)",
            scenario = "Необходимо вывести один из пограничных BGP-роутеров на обслуживание без сброса активных TCP-сессий и потери транзитных пакетов. Выстройте правильную последовательность операций:",
            options = listOf(
                "Дождаться перетекания входящего и исходящего трафика на резервный бордер (проверить счётчики интерфейсов)",
                "Анонсировать префиксы с BGP well-known community GRACEFUL_SHUTDOWN (65535:0) и понизить исходящий LOCAL_PREF",
                "Положить BGP-сессии административно (`neighbor ... shutdown`) и выполнить техработы",
                "Убедиться, что резервный роутер уже получает полный feed и имеет запас по полосе"
            ),
            correctOrderIndices = listOf(3, 1, 0, 2),
            postMortem = "Согласно RFC 8326:\n1) Проверяем готовность резервного пути.\n2) Вешаем community `GRACEFUL_SHUTDOWN` (65535:0), которое просит соседей понизить LocalPref наших маршрутов (без разрыва сессии, сохраняя путь как backup пока сходится IGP/BGP).\n3) Контролируем уход трафика по графикам/счётчикам.\n4) И только затем мягко гасим BGP (`shutdown`).",
            standardRef = "RFC 8326 • BGP Graceful Shutdown"
        ),

        // 9. ORDERED_SEQUENCE: OSPF Adjacency FSM
        ChallengeQuestion(
            id = "hc_ospf_fsm_order",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 2,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = "Конечный автомат установления соседства OSPF",
            scenario = "Упорядочите последовательные состояния OSPF FSM от обнаружения соседа до полной синхронизации базы топологии (LSDB):",
            options = listOf(
                "Exchange & Loading (обмен DBD-заголовками и запрос недостающих LSA через LSR/LSU)",
                "2-Way (двусторонняя видимость в Hello и выборы DR/BDR в broadcast-сети)",
                "Init (получен Hello от соседа, но наш Router-ID ещё не указан в списке)",
                "ExStart (выбор Master/Slave для нумерации пакетов DBD и проверка MTU)"
            ),
            correctOrderIndices = listOf(2, 1, 3, 0),
            postMortem = "OSPF FSM строго проходит: Down -> Init -> 2-Way (DR/BDR election) -> ExStart (Master/Slave & MTU check) -> Exchange -> Loading -> Full.",
            standardRef = "RFC 2328 • OSPF Neighbor FSM"
        ),

        // 10. TOPOLOGY_FAULT_TAP: Tap the failing node on topology!
        ChallengeQuestion(
            id = "hc_tap_anycast_bgp_node",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Поиск скрытого сбоя в Anycast DNS-кластере",
            scenario = "Часть пользователей в регионе EU жалуется, что их TCP/DoT-соединения к Anycast DNS 198.51.100.53 периодически рвутся с `TCP RST`, а часть запросов отдаёт `SERVFAIL`. Нажмите на проблемный узел на схеме ниже, проанализировав телеметрию:",
            cliOutput = """
                [Client-EU] -> tracert 198.51.100.53: hop 3 alternates between 10.1.0.1 (POP-FRA) and 10.2.0.1 (POP-AMS)
                [POP-FRA]   BGP: 198.51.100.53/32 UP | Unbound: UP | NTP offset: +0.002s | ECMP hash stable
                [POP-AMS]   BGP: 198.51.100.53/32 flapping every 12s (BGP ExaBGP healthcheck timeout!) | NTP: OK
                [Edge-Core] ECMP enabled across POP-FRA & POP-AMS (per-flow 5-tuple)
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("Client-EU", "DoT TCP/853", HopStatus.OK),
                TopologyHop("Edge-Core", "ECMP 5-tuple", HopStatus.OK),
                TopologyHop("POP-FRA", "DNS Anycast", HopStatus.OK),
                TopologyHop("POP-AMS", "DNS Anycast", HopStatus.OK)
            ),
            faultHopIndex = 3,
            postMortem = "Проблемный узел — `POP-AMS`! Из-за флаппинга локального healthcheck (ExaBGP отзывает /32 каждые 12с и возвращает обратно) часть активных stateful TCP/DoT-сессий перекидывается через Edge-Core на POP-FRA, который не знает о TCP-состоянии и отвечает `TCP RST`.",
            standardRef = "RFC 4786 • Anycast TCP Stability"
        ),

        // 11. TOPOLOGY_FAULT_TAP: Tap the failing node in MPLS/QinQ path
        ChallengeQuestion(
            id = "hc_tap_mpls_qinq_mtu",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            modeTag = GameMode.PACKET_PATH,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
            title = "Скрытый дроп кадров 1500B в MPLS + QinQ стыке",
            scenario = "Между двумя филиалами запущен L2-канал через MPLS L3VPN/VPLS провайдера с двойным тегированием 802.1ad (QinQ). Мелкие пинги и SSH работают, но HTTP-передача падает. Определите по счётчикам и нажмите на проблемный узел:",
            cliOutput = """
                Customer frame: 1500B IPv4 + 14B Ethernet + 4B C-VLAN (dot1q 100)
                Metro encap adds: 4B S-VLAN (802.1ad) + 2x MPLS labels (8B)
                [CE-1]     eth0     L2 MTU 1522
                [PE-Metro] eth1     L2 MTU 1522
                [P-Core]   xe-0/0/0 L2 MTU 9192
                [PE-2]     eth1     L2 MTU 1536
            """.trimIndent(),
            topologyHops = listOf(
                TopologyHop("CE-1", "VLAN 100", HopStatus.OK),
                TopologyHop("PE-Metro", "QinQ + MPLS", HopStatus.OK),
                TopologyHop("P-Core", "LSR Transit", HopStatus.OK),
                TopologyHop("PE-2", "Egress PE", HopStatus.OK)
            ),
            faultHopIndex = 1,
            postMortem = "Виноват узел `PE-Metro`! Его интерфейс настроен с L2 MTU 1522 (достаточно для обычного MPLS без QinQ), но кадр клиента 1500B + Ethernet 14B + C-VLAN 4B + S-VLAN 4B + две метки MPLS 8B = 1530 байт, из-за чего `PE-Metro` отбрасывает кадры как `Giants`.",
            standardRef = "IEEE 802.1ad QinQ • MPLS MTU"
        ),

        // 12. MATCH_PAIRS: Cilium eBPF / kube-proxy DSR mechanics
        ChallengeQuestion(
            id = "hc_cilium_dsr_pairs",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            modeTag = GameMode.HARDCORE_LAB,
            difficulty = 3,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Kubernetes Cilium DSR (Direct Server Return) в продакшне",
            scenario = "Сопоставьте режимы и компоненты Cilium eBPF kube-proxy replacement с их требованиями и ограничениями:",
            matchPairs = listOf(
                "DSR (Direct Server Return)" to "Ответ уходит напрямую с бэкенд-ноды с Src IP = VIP без SNAT",
                "Strict uRPF / Stateful FW" to "Дропает обратный DSR-трафик из-за асимметрии пути",
                "SNAT Mode" to "Возвращает ответ обратно через Ingress-ноду с двойным хопом",
                "XDP / tc eBPF" to "Перехватывает пакеты до классического netfilter conntrack"
            ),
            postMortem = "DSR снижает latency и разгружает Ingress-ноду, сохраняя реальный IP клиента. Но сеть обязана разрешать асимметричный ответ (отсутствие Strict uRPF и слепых stateful-фаерволов на пути).",
            standardRef = "Cilium eBPF • DSR Mode"
        )
    )
}

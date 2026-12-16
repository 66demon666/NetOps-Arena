package com.example.data.content

import com.example.model.ManualArticle
import com.example.model.NetworkDomain

object FieldManualBank {
    val articles: List<ManualArticle> = listOf(
        ManualArticle(
            id = "man_l2_switching",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_vlan_stp",
            title = "VLAN 802.1Q, RSTP и защита уровня доступа",
            summary = "Тегирование 802.1Q (4 байта TPID 0x8100 + PCP/DEI/VID), быстрая сходимость RSTP и защита от петель и L2-спуфинга.",
            cliSnippet = """
                802.1Q Tag: [TPID=0x8100 (16b)] [PCP (3b)] [DEI (1b)] [VID 1..4094 (12b)]
                spanning-tree portfast edge          # Мгновенный переход в Forwarding для хостов
                spanning-tree bpduguard enable       # Err-disable при получении чужого BPDU
                ip dhcp snooping + ip arp inspection # Защита от Rogue DHCP и ARP spoofing
                vlan dot1q tag native                # Защита от double-tag VLAN Hopping
            """.trimIndent(),
            keyPoints = listOf(
                "В RSTP (802.1w) сходимость при обрыве происходит за счёт Proposal/Agreement handshake без 30–50с таймеров классического STP 802.1D.",
                "Несовпадение Native VLAN на концах транка приводит к утечке трафика между VLAN и срабатыванию PVID mismatch.",
                "BPDU Guard обязателен на всех пользовательских access-портах с включённым PortFast."
            ),
            sources = listOf(
                "IEEE 802.1Q-2022 — Bridges and Bridged Networks (VLAN Tagging & MSTP/RSTP)",
                "IEEE 802.1w / 802.1D-2004 — Rapid Spanning Tree Protocol (RSTP)",
                "RFC 826 — An Ethernet Address Resolution Protocol (ARP)"
            ),
            anatomyScenarioId = "sw_stp_bpdu"
        ),
        ManualArticle(
            id = "man_lacp_mtu",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            title = "LACP (802.3ad / 802.1AX), CAM-таблица и Jumbo MTU",
            summary = "Балансировка трафика в Port-Channel, диагностика MAC Flapping, IGMP Snooping и сквозная проверка L2/L3 MTU.",
            cliSnippet = """
                channel-group 10 mode active         # LACP Active (LACPDU на 01:80:c2:00:00:02)
                port-channel load-balance src-dst-ip # Хэширование потоков без переупорядочивания
                show mac address-table count         # Мониторинг переполнения CAM и MAC-флаппинга
                ping -M do -s 8972 <IP>              # Проверка сквозного Jumbo MTU 9000 (8972+28)
            """.trimIndent(),
            keyPoints = listOf(
                "LACP никогда не суммирует скорость одного TCP-потока сверх одного физического линка: балансировка идёт по хэшу заголовков (L2/L3/L4).",
                "Один несогласованный порт с MTU 1500 внутри тракта 9000 вызывает «чёрную дыру» для крупных кадров при заблокированном ICMP.",
                "Рекомендуемая пара режимов LACP — active+active или active+passive (passive+passive не поднимет агрегат)."
            ),
            sources = listOf(
                "IEEE 802.1AX-2020 (ранее 802.3ad) — Link Aggregation Control Protocol",
                "RFC 4541 — Considerations for IGMP and MLD Snooping Switches",
                "RFC 1191 / RFC 8201 — Path MTU Discovery (IPv4 / IPv6)"
            ),
            anatomyScenarioId = "sw_lacp_hash"
        ),
        ManualArticle(
            id = "man_cidr_vlsm",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            title = "CIDR, VLSM, Wildcard-маски и /31 P2P линки",
            summary = "Безклассовая маршрутизация, экономичная нарезка адресного пространства, суммаризация и точечные линки без broadcast.",
            cliSnippet = """
                CIDR Block Size = 2^(32 - prefix) | Usable Hosts (/24.. /30) = 2^(32-p) - 2
                /31 (255.255.255.254): 2 хоста на P2P-линке без Network/Broadcast (RFC 3021)
                Wildcard Mask = 255.255.255.255 XOR Subnet Mask (напр. /26 -> 0.0.0.63)
                CGNAT Space: 100.64.0.0/10 (RFC 6598) | Private: RFC 1918 (10/8, 172.16/12, 192.168/16)
            """.trimIndent(),
            keyPoints = listOf(
                "В VLSM распределяйте подсети строго от самой крупной к самой мелкой и выравнивайте базовый адрес по границе размера блока.",
                "Использование /31 вместо /30 экономит 50% адресного пространства на магистральных P2P-стыках маршрутизаторов.",
                "Маршрутизатор выбирает маршрут по Longest Prefix Match (наиболее длинной маске), независимо от метрики протокола."
            ),
            sources = listOf(
                "RFC 4632 — Classless Inter-domain Routing (CIDR)",
                "RFC 3021 — Using 31-Bit Prefixes on IPv4 Point-to-Point Links",
                "RFC 1918 & RFC 6598 — Address Allocation for Private Internets & Shared CGNAT Space"
            )
        ),
        ManualArticle(
            id = "man_ipv6_conntrack",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            title = "IPv6 SLAAC/NDP, ULA и диагностика nf_conntrack",
            summary = "Автоконфигурация адресов без DHCP, ICMPv6 Neighbour Discovery, префиксы ULA fc00::/7 и лимиты таблицы NAT/Conntrack в Linux.",
            cliSnippet = """
                fe80::/10   # Link-Local (обязателен для NDP RA/RS/NS/NA)
                fc00::/7    # Unique Local Addresses (ULA, на практике fd00::/8)
                ff02::1 / ff02::2 # All-Nodes / All-Routers multicast
                sysctl net.netfilter.nf_conntrack_count net.netfilter.nf_conntrack_max
                conntrack -S                     # Статистика дропов/вставок в таблице состояний
            """.trimIndent(),
            keyPoints = listOf(
                "В IPv6 нет Broadcast и ARP — обнаружение соседей и шлюзов работает через ICMPv6 (типы 133–136) и Multicast.",
                "Блокировка ICMPv6 Type 2 (Packet Too Big) полностью ломает PMTUD, так как промежуточные роутеры IPv6 не фрагментируют пакеты.",
                "Переполнение `nf_conntrack_max` приводит к тихому сбросу новых соединений с сообщением `nf_conntrack: table full, dropping packet`."
            ),
            sources = listOf(
                "RFC 8200 — Internet Protocol, Version 6 (IPv6) Specification",
                "RFC 4861 & RFC 4862 — Neighbor Discovery & SLAAC for IPv6",
                "RFC 4193 — Unique Local IPv6 Unicast Addresses (ULA)",
                "Linux Kernel Netfilter Conntrack Documentation (kernel.org)"
            )
        ),
        ManualArticle(
            id = "man_ospf_states",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            title = "Состояния соседства OSPF и типы LSA",
            summary = "Быстрая диагностика застревания соседства OSPF и понимание базы состояний каналов (LSDB).",
            cliSnippet = """
                States: Down -> Init -> 2-Way (DR/BDR) -> ExStart -> Exchange -> Loading -> Full
                - Застряло в INIT: односторонняя связность / ACL блокирует IP proto 89
                - Застряло в 2-WAY: норма для DROTHER-DROTHER, иначе проверить priority != 0
                - Застряло в EXSTART: почти всегда несовпадение IP MTU!
                LSA 1: Router | LSA 2: Network (DR) | LSA 3: Summary (ABR)
                LSA 4: ASBR Summary | LSA 5: External (ASBR) | LSA 7: NSSA External
            """.trimIndent(),
            keyPoints = listOf(
                "Для установления FULL должны совпадать: Area ID, Hello/Dead таймеры, маска подсети (в broadcast), тип зоны (Stub/NSSA), MTU и аутентификация.",
                "Используйте `ip ospf network point-to-point` на стыках между двумя маршрутизаторами, чтобы убрать выборы DR/BDR и ускорить сходимость.",
                "OSPF использует IP Protocol 89 и мультикаст-адреса 224.0.0.5 (AllSPFRouters) и 224.0.0.6 (AllDRouters)."
            ),
            sources = listOf(
                "RFC 2328 — OSPF Version 2",
                "RFC 5340 — OSPF for IPv6 (OSPFv3)",
                "RFC 3101 — The OSPF Not-So-Stubby Area (NSSA) Option"
            ),
            anatomyScenarioId = "rtr_cef_fast"
        ),
        ManualArticle(
            id = "man_bgp_bestpath",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            title = "Алгоритм выбора лучшего пути BGP (Best Path) и BFD",
            summary = "Порядок проверки атрибутов BGP при выборе единственного лучшего маршрута (N-WLLA-OMNI), iBGP split horizon и субсекундный BFD.",
            cliSnippet = """
                1. Next-Hop reachable (иначе маршрут невалиден)
                2. Weight (локально Cisco/FRR — больше лучше)
                3. LOCAL_PREF (внутри всей AS — больше лучше, def 100)
                4. Locally Originated (network / aggregate > redistributed)
                5. AS_PATH length (короче лучше)
                6. ORIGIN (IGP 'i' < EGP 'e' < Incomplete '?')
                7. MED (меньше лучше, сравнивается внутри одной neighbor AS)
                8. eBGP > iBGP -> Lowest IGP metric to Next-Hop -> Router ID
                BFD: UDP 3784 (Single-hop), UDP 4784 (Multihop)
            """.trimIndent(),
            keyPoints = listOf(
                "Для управления ИСХОДЯЩИМ трафиком меняйте LOCAL_PREF на входе AS.",
                "Для управления ВХОДЯЩИМ трафиком используйте AS_PATH prepending или BGP Communities провайдера.",
                "iBGP не переанонсирует iBGP-маршруты другим iBGP-пирам без Route Reflector (RFC 4456) или Confederations.",
                "Сочетание BGP + BFD снижает время обнаружения обрыва линка со 180с (Hold Timer) до 50–150мс."
            ),
            sources = listOf(
                "RFC 4271 — A Border Gateway Protocol 4 (BGP-4)",
                "RFC 4456 — BGP Route Reflection",
                "RFC 5880 & RFC 5881 — Bidirectional Forwarding Detection (BFD)"
            ),
            anatomyScenarioId = "rtr_bgp_update"
        ),
        ManualArticle(
            id = "man_ecmp_clos",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            title = "Clos-фабрики, ECMP 5-Tuple Hashing и Anti-Polarization",
            summary = "Проектирование неблокирующих Spine-Leaf топологий, симметричное хэширование потоков и избежание поляризации трафика.",
            cliSnippet = """
                ECMP Hash Key: Src IP, Dst IP, Protocol, Src Port, Dst Port (+ Flow Label IPv6)
                BGP Resilient ECMP: maximum-paths 16 + bgp bestpath as-path multipath-relax
                BGP Next-Hop-Self / eBGP-only Leaf-Spine (уникальная ASN на Leaf, общая на Spine)
                Anti-Polarization: разные hash-seed на разных уровнях Spine/Leaf
            """.trimIndent(),
            keyPoints = listOf(
                "В Clos-фабрике без разных hash-seed на соседних уровнях возможна ECMP-поляризация — все потоки попадают в один uplink.",
                "`bgp bestpath as-path multipath-relax` позволяет балансировать по разным AS_PATH одинаковой длины.",
                "Для слоновьих потоков (elephant flows, RDMA/AI-кластеры) 5-tuple ECMP дополняют DLB / Packet Spraying или RoCEv2 ECN."
            ),
            sources = listOf(
                "RFC 7938 — Use of BGP for Routing in Large-Scale Data Centers",
                "RFC 6438 — Using the IPv6 Flow Label for Equal Cost Multipath (ECMP) Hashing",
                "RFC 2991 — Multipath Issues in Unicast and Multicast Next-Hop Selection"
            ),
            anatomyScenarioId = "mls_ecmp_hash"
        ),
        ManualArticle(
            id = "man_nac_ddos",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            title = "802.1X, MAB, BCP 38 и защита открытых сервисов",
            summary = "Контроль сетевого доступа (NAC) на портах коммутатора, фильтрация подмены исходного IP и защита от DNS/NTP amplification.",
            cliSnippet = """
                authentication order dot1x mab        # Сначала EAPoL 802.1X, затем MAC Auth Bypass
                authentication host-mode multi-auth   # Несколько устройств за IP-телефоном
                RADIUS: UDP 1812 (Auth) / 1813 (Acct) | CoA: UDP 3799
                BCP 38 (Ingress Filtering): запрет пакетов с чужим Src IP на границе AS
            """.trimIndent(),
            keyPoints = listOf(
                "Порядок `dot1x mab` гарантирует, что умные хосты пройдут EAP-аутентификацию, а принтеры/IoT откатятся на MAB без долгого таймаута.",
                "Открытые DNS-резолверы (recursion yes для 0.0.0.0/0) становятся источником DDoS amplification с коэффициентом x50+.",
                "BCP 38 / Ingress ACL на стыках доступа блокирует IP-спуфинг ещё до выхода в магистраль."
            ),
            sources = listOf(
                "IEEE 802.1X-2020 — Port-Based Network Access Control",
                "RFC 2827 (BCP 38) — Network Ingress Filtering",
                "RFC 5358 (BCP 140) — Preventing Use of Recursive Nameservers in Reflector Attacks"
            )
        ),
        ManualArticle(
            id = "man_ports_security",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            title = "WireGuard, IPsec IKEv2 NAT-T и ключевые порты VPN",
            summary = "Сравнение современного крипто-роутинга WireGuard (Noise_IKpsk2) и классического IPsec (IKEv2/ESP) через NAT.",
            cliSnippet = """
                WireGuard: UDP 51820 | MTU обычно 1420 (IPv4) / 1280-1400 (IPv6)
                AllowedIPs = 10.8.0.2/32, 192.168.50.0/24  # И ACL входящих src IP, и маршрут!
                IPsec IKEv2: UDP 500 (IKE), NAT-T: UDP 4500 (ESP инкапсулирован в UDP)
                Native ESP без NAT: IP protocol 50 | AH: IP protocol 51
            """.trimIndent(),
            keyPoints = listOf(
                "В WireGuard `AllowedIPs` одновременно работает как Cryptokey Routing: пакет от пира с src IP вне списка отбрасывается до маршрутизации.",
                "За NAT чистый ESP (proto 50) не имеет TCP/UDP портов для PAT, поэтому IKEv2 переключается на NAT-T (UDP 4500).",
                "Не блокируйте ICMP Fragmentation Needed / Packet Too Big перед туннельными интерфейсами — иначе разовьётся Blackhole PMTUD."
            ),
            sources = listOf(
                "WireGuard Whitepaper — Next Generation Kernel Network Tunnel (wireguard.com)",
                "RFC 7296 — Internet Key Exchange Protocol Version 2 (IKEv2)",
                "RFC 3948 — UDP Encapsulation of IPsec ESP Packets (NAT-T)"
            )
        ),
        ManualArticle(
            id = "man_rpki_urpf",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_rpki_urpf",
            title = "BGP RPKI (ROV) и Unicast Reverse Path Forwarding (uRPF)",
            summary = "Криптографическая защита таблицы маршрутизации от BGP Hijacking с помощью ROA и борьба с IP-спуфингом при асимметрии.",
            cliSnippet = """
                RPKI States: Valid (ROA найден, ASN и MaxLength совпали)
                             Invalid (другая ASN или префикс длиннее MaxLength -> DROP!)
                             NotFound (ROA не опубликован)
                RTR Protocol (Cache -> Router): TCP 323 (Routinator / StayRTR)
                uRPF Strict: Src IP должен быть в FIB через ЭТОТ ЖЕ интерфейс
                uRPF Loose:  Src IP достаточно иметь любой маршрут в FIB (кроме default при strict)
            """.trimIndent(),
            keyPoints = listOf(
                "НИКОГДА не включайте Strict uRPF на multihomed стыках с асимметричным трафиком — легитимные пакеты будут отброшены.",
                "При проверке RPKI `Invalid` маршруты отбрасываются первыми; ошибка в `MaxLength` у деагрегированных префиксов может уронить вашу же сеть.",
                "Для полного анализа угроз BGP используют связку RPKI ROV + IRR фильтрации (bgpq4) + ASPA."
            ),
            sources = listOf(
                "RFC 6811 — BGP Prefix Origin Validation (RPKI ROV)",
                "RFC 8210 — The Resource Public Key Infrastructure (RPKI) to Router Protocol",
                "RFC 3704 (BCP 84) — Ingress Filtering for Multihomed Networks (uRPF Strict/Loose/Feasible)"
            ),
            anatomyScenarioId = "rtr_ttl_expired"
        ),
        ManualArticle(
            id = "man_vxlan_base",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            title = "VXLAN Underlay, заголовок VNI и расчёт MTU",
            summary = "Инкапсуляция L2 Ethernet кадров в UDP 4789 поверх L3 IP-фабрики (Spine-Leaf), расчёт +50B оверхеда и настройка VTEP.",
            cliSnippet = """
                Outer Eth(14B) + Outer IP(20B) + Outer UDP(8B, dst 4789) + VXLAN(8B) = +50 bytes (IPv4)
                VXLAN Header (8 bytes): [Flags (8b, I=1 -> 0x08)] [Reserved 24b] [VNI 24b] [Reserved 8b]
                Underlay IPv4 MTU >= 1550 (в ЦОД стандартно ставят Jumbo MTU 9000..9216)
                Outer UDP Src Port = хэш внутреннего потока (для балансировки ECMP по Spine!)
            """.trimIndent(),
            keyPoints = listOf(
                "Бит `I` (0x08 в первом байте VXLAN) обязан быть равен 1 — иначе VNI (24-битный идентификатор до 16 млн сегментов) считается невалидным.",
                "Если Underlay MTU равен 1500 и выставлен DF-бит, VXLAN-пакет с внутренним кадром 1500B будет отброшен.",
                "Внешний UDP Source Port вычисляется из хэша внутреннего L2/L3/L4 заголовка, чтобы L3-фабрика могла распределить VXLAN по ECMP."
            ),
            sources = listOf(
                "RFC 7348 — Virtual eXtensible Local Area Network (VXLAN)",
                "RFC 8926 — Generic Network Virtualization Encapsulation (Geneve)",
                "Linux Kernel VXLAN & Bridge Documentation (kernel.org)"
            ),
            anatomyScenarioId = "mls_vxlan_encap"
        ),
        ManualArticle(
            id = "man_evpn_vxlan",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_bgp_evpn",
            title = "BGP EVPN и eBPF/Cilium в Cloud-Native инфраструктуре",
            summary = "Контрольная плоскость EVPN для VXLAN без flood-and-learn, типы маршрутов Type-1..5 и диагностика Cilium eBPF.",
            cliSnippet = """
                EVPN Route Types (AFI=25 L2VPN / SAFI=70 EVPN):
                  Type-1: Ethernet Auto-Discovery (ESI Active-Active multihoming)
                  Type-2: MAC / MAC+IP Advertisement (убирает ARP-шторм через ARP suppression)
                  Type-3: Inclusive Multicast Ethernet Tag (список VTEP для BUM-трафика)
                  Type-5: IP Prefix Route (меж-VRF / L3 маршрутизация подсетей)
                Cilium CLI: hubble observe --verdict DROPPED | cilium monitor --type drop
            """.trimIndent(),
            keyPoints = listOf(
                "Anycast Gateway на всех Leaf-коммутаторах (одинаковый MAC и IP SVI) избавляет от тромбонинга при live-миграции ВМ.",
                "EVPN Type-2 с IP+MAC позволяет Leaf-коммутатору отвечать на ARP локально (ARP Suppression), снижая broadcast в фабрике.",
                "В Kubernetes с Cilium eBPF iptables обходятся на уровне tc/XDP, а сетевые политики видны через `hubble observe`."
            ),
            sources = listOf(
                "RFC 7432 — BGP MPLS-Based Ethernet VPN (EVPN)",
                "RFC 8365 — A Network Virtualization Overlay Solution Using EVPN",
                "RFC 9136 — IP Prefix Advertisement in EVPN (Type-5)",
                "Cilium eBPF Datapath & Hubble Reference (docs.cilium.io)"
            ),
            anatomyScenarioId = "mls_intervlan"
        ),
        ManualArticle(
            id = "man_linux_netops",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_dns_tcp",
            title = "Linux iproute2, ss, tcpdump и шифрованный DNS (DoT/DoH)",
            summary = "Анализ сокетов и очередей TCP в Linux, проверка маршрутизации через ip rule/VRF и порты шифрованного DNS.",
            cliSnippet = """
                ip -br -c addr                     # Краткий обзор интерфейсов и адресов
                ip route get 8.8.8.8               # Реальный выбор src, oif и gw с учётом PBR/VRF
                ss -tulnp                          # Слушающие сокеты и PID процессов
                ss -ant state syn-recv | wc -l     # Диагностика SYN backlog / SYN flood
                tcpdump -ni any 'port 179 or port 853 or icmp'
                DoT: TCP 853 (TLS) | DoH: TCP/UDP 443 (HTTPS) | DNS: UDP/TCP 53
            """.trimIndent(),
            keyPoints = listOf(
                "`ip route get <IP>` показывает точное решение ядра, учитывая `ip rule` (PBR) и таблицы VRF.",
                "DoT использует выделенный порт TCP 853 (легко фильтруется политиками корпорации), тогда как DoH маскируется внутри обычного HTTPS 443.",
                "Забитая очередь `SYN-RECV` при нормальном CPU часто указывает на потерю ACK или неверную асимметричную маршрутизацию."
            ),
            sources = listOf(
                "RFC 9293 — Transmission Control Protocol (TCP)",
                "RFC 7858 — Specification for DNS over Transport Layer Security (DoT)",
                "RFC 8484 — DNS Queries over HTTPS (DoH)",
                "Linux iproute2 & ss(8) Manual Pages (man7.org / kernel.org)"
            )
        ),
        ManualArticle(
            id = "man_quic_tls",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_quic_tls",
            title = "HTTP/3, транспорт QUIC и ускоренное рукопожатие TLS 1.3",
            summary = "Почему HTTP/3 перешёл на UDP/443, устранение Head-of-Line Blocking на уровне потоков, Connection ID и 0-RTT/1-RTT.",
            cliSnippet = """
                QUIC Transport: UDP 443 | Long Header (Initial/Handshake) vs Short Header (1-RTT)
                Connection ID (DCID/SCID): позволяет миграцию клиента (Wi-Fi -> LTE) без разрыва!
                QUIC Frame Overhead + TLS 1.3 встроен в Handshake (1-RTT новый, 0-RTT повторный)
                Anti-Amplification: сервер до валидации адреса шлёт не более x3 байт от полученного
            """.trimIndent(),
            keyPoints = listOf(
                "В отличие от HTTP/2 поверх TCP, потеря 1 UDP-пакета в QUIC тормозит только один независимый stream, а не все запросы соединения.",
                "Многие корпоративные firewall блокируют UDP/443 — клиенты по Happy Eyeballs (RFC 8305) откатываются на HTTP/2 over TCP/443.",
                "QUIC шифрует почти весь транспортный заголовок (включая номера пакетов и ACK), оставляя открытыми лишь флаги и Connection ID."
            ),
            sources = listOf(
                "RFC 9000 — QUIC: A UDP-Based Multiplexed and Secure Transport",
                "RFC 9001 — Using TLS to Secure QUIC",
                "RFC 9114 — HTTP/3",
                "RFC 8446 — The Transport Layer Security (TLS) Protocol Version 1.3"
            )
        ),
        ManualArticle(
            id = "man_telemetry_srv6",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            title = "DNSSEC, потоковая телеметрия gNMI и SRv6",
            summary = "Криптографическая цепочка доверия DNSSEC (зависимость от NTP), модель OpenConfig gNMI поверх gRPC и маршрутизация по сегментам IPv6 (SRv6).",
            cliSnippet = """
                DNSSEC: RRSIG (подпись) + DNSKEY + DS (хэш ключа в родительской зоне)
                  -> Ошибка времени (NTP drift) делает подписи просроченными -> SERVFAIL!
                gNMI (gRPC/HTTP2 TCP 57400/9339): Capabilities, Get, Set, Subscribe (ON_CHANGE / SAMPLE)
                SRv6: IPv6 Routing Header (SRH, Next Header=43, Routing Type=4) + список 128-bit SID
            """.trimIndent(),
            keyPoints = listOf(
                "При сбое синхронизации NTP на резолвере DNSSEC-валидация массово отвечает `SERVFAIL` для подписанных доменов.",
                "gNMI заменяет медленный polling SNMPv2/v3 потоковыми подписками `ON_CHANGE` и строго типизированными YANG-схемами OpenConfig.",
                "В SRv6 транспортный стек не требует MPLS LDP/RSVP-TE — путь пакета кодируется как последовательность IPv6-адресов (SID) в заголовке SRH."
            ),
            sources = listOf(
                "RFC 4033 / 4034 / 4035 — DNS Security Extensions (DNSSEC)",
                "OpenConfig gNMI Specification — gRPC Network Management Interface (github.com/openconfig/gnmi)",
                "RFC 8754 — IPv6 Segment Routing Header (SRH)",
                "RFC 8986 — Segment Routing over IPv6 (SRv6) Network Programming"
            )
        )
    )
}

package com.example.data.content

import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain

/**
 * Built-in foundational theory library split into:
 * - [ManualSection.THEORY_NETWORK]: L1–L7 protocol mechanics, encapsulation, TCP/QUIC, routing.
 * - [ManualSection.THEORY_DEVICE]: Internal switch/router/MLS/NGFW/LB hardware and packet pipelines.
 */
object TheoryBank {

    val articles: List<ManualArticle> = listOf(
        // =========================================================================
        // THEORY_NETWORK: Теория компьютерных сетей (L1–L7)
        // =========================================================================
        ManualArticle(
            id = "th_net_osi_encap",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_dns_tcp",
            section = ManualSection.THEORY_NETWORK,
            title = "Модель OSI, TCP/IP и путь инкапсуляции PDU",
            summary = "Каждый уровень стека добавляет свой служебный заголовок (PDU: Bits → Frame → Packet → Segment → Data) при отправке и снимает его (декапсуляция) на приёме. На практике L2-коммутатор работает с Ethernet-кадром (MAC/802.1Q) и НЕ модифицирует IP/TCP, тогда как L3-маршрутизатор сбрасывает старый канальный заголовок, уменьшает TTL в IP, проверяет таблицу маршрутизации и формирует новый L2-кадр для следующего узла.",
            cliSnippet = """
[Прикладные данные HTTP/gRPC]                  <- L7 (Data)
[TCP Port Src:51422 Dst:443 | Seq/Ack/Flags]   <- L4 (Segment)
[IPv4 Src:10.1.1.5 Dst:93.184.216.34 | TTL=64] <- L3 (Packet)
[Eth Src:aa:11 Dst:rtr-gw | 802.1Q VID=10]     <- L2 (Frame + FCS)
[01011010... Оптика SFP+ / Витая пара]         <- L1 (Symbols)

# Проверка MTU и заголовков на пути (Linux):
tracepath -n 93.184.216.34
tcpdump -i eth0 -nn -e -vv 'port 443'
            """.trimIndent(),
            keyPoints = listOf(
                "MTU (по умолчанию 1500 B для Ethernet) ограничивает именно размер L3-пакета (IP + L4 + Payload) без учёта L2 Ethernet-заголовка (14/18 B) и FCS (4 B).",
                "TCP MSS = MTU - 20 (IPv4) - 20 (TCP) = 1460 байт — согласуется в опциях SYN/SYN-ACK.",
                "Инкапсуляция на роутере меняет L2 MAC-адреса на каждом хопе, но исходный/конечный IP (без NAT) остаются сквозными от отправителя к получателю."
            ),
            sources = listOf(
                "RFC 1122 — Requirements for Internet Hosts (Communication Layers)",
                "ISO/IEC 7498-1 — Open Systems Interconnection (OSI) Basic Reference Model"
            ),
            anatomyScenarioId = "rtr_cef_fast"
        ),
        ManualArticle(
            id = "th_net_l2_arp_domains",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_vlan_stp",
            section = ManualSection.THEORY_NETWORK,
            title = "Ethernet L2, CAM Learning, ARP и широковещательные домены",
            summary = "Ethernet доставляет кадры внутри одного широковещательного домена (VLAN) по 48-битным MAC-адресам. Коммутатор обучается, записывая (VLAN, Src MAC → Входной порт) в CAM-таблицу, а для неизвестного или Broadcast MAC (ff:ff:ff:ff:ff:ff) выполняет репликацию во все Forwarding-порты VLAN. Протокол ARP (0x0806) связывает L3 IPv4-адрес с L2 MAC-адресом перед первым обращением к соседу или шлюзу.",
            cliSnippet = """
# Формат Ethernet II + 802.1Q (18 bytes без FCS):
| Dst MAC (6B) | Src MAC (6B) | 0x8100 + PRI/DEI/VID (4B) | EtherType (2B) | Payload | FCS (4B) |

# Диагностика ARP и MAC-таблицы:
ip neigh show dev eth0
arping -I eth0 -c 3 10.10.1.1
show mac address-table vlan 10
show spanning-tree vlan 10
            """.trimIndent(),
            keyPoints = listOf(
                "Unknown Unicast Flood возникает, когда Src MAC устарел в CAM (обычно 300 с) при активном трафике или при асимметричном маршруте.",
                "Без STP (IEEE 802.1w) или MLAG любой замкнутый контур L2 вызовет бесконечный Broadcast Storm (в Ethernet нет поля TTL).",
                "VLAN (802.1Q) логически делит один физический коммутатор на изолированные Broadcast-домены; трафик между VLAN требует L3-шлюз (SVI или Router-on-a-Stick)."
            ),
            sources = listOf(
                "IEEE 802.3 / 802.1Q — Ethernet Frames & Virtual Bridged LANs",
                "RFC 826 — An Ethernet Address Resolution Protocol (ARP)"
            ),
            anatomyScenarioId = "sw_unknown_flood"
        ),
        ManualArticle(
            id = "th_net_ip_lpm_pmtud",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            section = ManualSection.THEORY_NETWORK,
            title = "IPv4/IPv6, Longest Prefix Match (LPM) и Path MTU Discovery",
            summary = "В L3-сетях выбор следующего шага всегда определяется правилом Longest Prefix Match: побеждает маршрут с максимально длинной маской (/28 важнее /24 и /0), независимо от порядка записи или метрики разных протоколов (метрика сравнивается только внутри одной длины префикса по Administrative Distance). Для избежания фрагментации по пути используется PMTUD (DF=1 + ICMP Type 3 Code 4 / ICMPv6 Type 2 Packet Too Big).",
            cliSnippet = """
# Пример LPM для адреса 172.16.40.73:
0.0.0.0/0       via 192.0.2.1   (совпал, длина 0)
172.16.40.0/24  via 10.0.0.1    (совпал, длина 24)
172.16.40.64/26 via 10.0.0.2    (совпал, длина 26)
172.16.40.64/28 via 10.0.0.3    <- ПОБЕДИТЕЛЬ (длина 28)

# Проверка маршрута и PMTUD:
ip route get 172.16.40.73
ping -M do -s 1472 10.255.0.12   # 1472 + 20 IP + 8 ICMP = 1500 B
            """.trimIndent(),
            keyPoints = listOf(
                "IPv6 полностью запрещает фрагментацию на транзитных маршрутизаторах (RFC 8200) — блокировка ICMPv6 Packet Too Big ломает HTTPS и туннели (PMTUD Blackhole).",
                "Для P2P-линков эффективны маски /31 (RFC 3021, 2 адреса без broadcast) и /127 в IPv6 (RFC 6164).",
                "Если MTU линка 1450 B (например, поверх WireGuard/GRE/VXLAN), применяют TCP MSS Clamping (iptables/nftables/router ip tcp adjust-mss 1380)."
            ),
            sources = listOf(
                "RFC 4632 — Classless Inter-domain Routing (CIDR)",
                "RFC 8200 / RFC 1191 — IPv6 Specification & Path MTU Discovery"
            ),
            anatomyScenarioId = "rtr_ttl_expired"
        ),
        ManualArticle(
            id = "th_net_tcp_quic",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_quic_tls",
            section = ManualSection.THEORY_NETWORK,
            title = "TCP State Machine, контроль перегрузок (CUBIC/BBR) и QUIC",
            summary = "TCP гарантирует упорядоченную доставку байтового потока за счёт 3-way handshake (SYN → SYN-ACK → ACK), скользящего окна (rwnd × Window Scale) и алгоритмов контроля перегрузок (cwnd: Slow Start, CUBIC на потерях или BBR по пропускной способности и RTT). Однако при потере одного сегмента весь поток TCP страдает от Head-of-Line Blocking. HTTP/3 на базе QUIC (UDP/443) переносит мультиплексирование потоков и TLS 1.3 поверх UDP, устраняя HoL между независимыми стримами и поддерживая Connection Migration при смене Wi-Fi/LTE.",
            cliSnippet = """
# Сокеты и диагностика буферов TCP/UDP:
ss -tin state established '( dport = :443 or sport = :443 )'
ss -s                             # Сводка SYN-RECV, TIME-WAIT, orphan
sysctl net.ipv4.tcp_congestion_control
tcpdump -nn 'tcp[tcpflags] & (tcp-syn|tcp-rst) != 0'
            """.trimIndent(),
            keyPoints = listOf(
                "TIME_WAIT (обычно 60 с = 2*MSL) защищает сеть от запоздавших дублей пакетов старого соединения — нельзя бездумно отключать, на балансировщиках используют переиспользование портов и разные src IP.",
                "Полоса одного TCP-потока ограничена BDP = Bandwidth × RTT и размером окна приёма (TCP Window Scaling RFC 7323).",
                "ECN (Explicit Congestion Notification) позволяет маршрутизаторам предупреждать о переполнении буфера без сброса пакетов (CE bit вместо Tail Drop)."
            ),
            sources = listOf(
                "RFC 9293 — Transmission Control Protocol (TCP)",
                "RFC 9000 — QUIC: A UDP-Based Multiplexed and Secure Transport"
            ),
            anatomyScenarioId = "mls_ecmp_hash"
        ),
        ManualArticle(
            id = "th_net_routing_planes",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            section = ManualSection.THEORY_NETWORK,
            title = "Control Plane vs Data Plane: IGP (OSPF/IS-IS) и eBGP/iBGP",
            summary = "Внутри одной автономной системы (IGP) протоколы состояния каналов (OSPF, IS-IS) строят полную карту топологии (LSDB) и вычисляют кратчайшее дерево алгоритмом Дейкстры (SPF), обеспечивая быструю сходимость. Между автономными системами и в крупных фабриках ЦОД используется Path-Vector протокол BGP-4 (TCP/179), который выбирает путь не по минимальному хопу/задержке, а по политикам (Weight → LocalPref → AS_PATH → Origin → MED) и валидации RPKI.",
            cliSnippet = """
# Диагностика соседств OSPF и BGP (FRR / Cisco / Linux):
show ip ospf neighbor
show ip bgp summary
show ip bgp 198.51.100.0/24 bestpath
ip -s link show && nstat -az TcpExt*
            """.trimIndent(),
            keyPoints = listOf(
                "Control Plane CPU обрабатывает протоколы маршрутизации и формирует RIB; Data Plane ASIC пересылает транзитный трафик по скомпилированному FIB/CEF.",
                "iBGP требует полносвязности (Full Mesh) или Route Reflectors / Confederations из-за правила Split Horizon (не пересылать префиксы от одного iBGP-пира другому).",
                "BFD (RFC 5880) разгружает детекцию обрыва линка на 10–150 мс вместо секундных hello/hold таймеров OSPF и BGP."
            ),
            sources = listOf(
                "RFC 4271 — A Border Gateway Protocol 4 (BGP-4)",
                "RFC 2328 — OSPF Version 2"
            ),
            anatomyScenarioId = "rtr_bgp_update"
        ),

        // =========================================================================
        // THEORY_DEVICE: Устройство сетевого оборудования (ASIC, CPU, NGFW, LB)
        // =========================================================================
        ManualArticle(
            id = "th_dev_switch_asic",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_lacp_mtu",
            section = ManualSection.THEORY_DEVICE,
            title = "Внутреннее устройство L2-коммутатора: PHY, Parser, CAM и MMU",
            summary = "Современный коммутатор разделён на аппаратный Data Plane (Packet ASIC) и управляющий Control Plane (CPU). Входящий кадр через трансивер SFP+/QSFP и SerDes попадает в Ingress Parser (разбор 802.1Q и PACL), затем за один такт ищется в ассоциативной памяти CAM (Dst MAC + VLAN → выходной порт). После матрицы Crossbar и общего буфера памяти MMU (где строятся 8 очередей CoS VOQ) кадр уходит в выходной порт на линейной скорости (Wire-Speed). CPU получает только служебные кадры (BPDU, LACP, ARP, SSH) через ограничитель скорости CoPP.",
            cliSnippet = """
[Rx PHY/SerDes] -> [Ingress Parser/PACL] -> [CAM 128K + STP] -> [Crossbar + MMU VOQ] -> [Tx PHY]
                          |
                    (Trap: BPDU/LACP)
                          v
                   [CoPP Rate-Limiter] -> [Control Plane CPU]

# Проверка загрузки CPU и аппаратных дропов буфера MMU:
show processes cpu sorted
show platform hardware fed switch active qos queue stats
show storm-control interface Gi1/0/1
            """.trimIndent(),
            keyPoints = listOf(
                "Cut-Through начинает отправку в выходной порт сразу после чтения первых 64 байт заголовка (~500 нс), а Store-and-Forward ждёт весь кадр и проверяет FCS (отсеивая битые Runts/CRC).",
                "CAM хранит точные бинарные совпадения (MAC+VLAN), а TCAM поддерживает маски с «безразличными» битами (ACL, QoS, PBR).",
                "Переполнение общего буфера MMU (microburst от 40G→10G fan-in) лечится настройкой ECN и буферного профиля, а не добавлением CPU."
            ),
            sources = listOf(
                "Cisco / Arista Campus & DC Switch Architecture Whitepapers",
                "IEEE 802.1Qbb / 802.1AX — Priority Flow Control & Link Aggregation"
            ),
            anatomyScenarioId = "sw_unicast_fast"
        ),
        ManualArticle(
            id = "th_dev_router_cef",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            section = ManualSection.THEORY_DEVICE,
            title = "Архитектура маршрутизатора: RIB/FIB, Adjacency Table и Slow Path",
            summary = "Маршрутизатор отделяет расчёт маршрутов от их пересылки. Процессор (Route Processor) строит программную таблицу RIB (BGP/OSPF/Static) и скачивает лучшие маршруты (RIB → FIB Sync) вместе с ARP-данными в аппаратные линейные карты (TCAM FIB + SRAM Adjacency Table). При обычном транзите (Fast Path / CEF) роутер снимает L2-заголовок, проверяет ACL/uRPF, находит LPM-префикс в TCAM, уменьшает TTL на 1, пересчитывает IPv4 checksum и прикрепляет готовый Next-Hop MAC из Adjacency. В CPU (Slow Path через CoPP) попадают только исключения: TTL=1, IP Options, ARP Glean, For-Us пакеты BGP/OSPF.",
            cliSnippet = """
[Rx NIC] -> [ACL/uRPF/NAT] -> [TCAM FIB + Adjacency] -> [TTL-1 & L2 Rewrite] -> [HQoS Deep Buffer]
                 |                      |
           (For-Us BGP)          (TTL=1 / ARP Glean)
                 +----------+-----------+
                            v
                     [CoPP Limiter] -> [Route Processor CPU (RIB)] ==(DMA Sync)==> [TCAM FIB]

# Проверка синхронизации RIB vs FIB и счетчиков Punt/CoPP:
show ip cef 172.16.40.73 internal
show policy-map interface control-plane
            """.trimIndent(),
            keyPoints = listOf(
                "Если traceroute показывает высокий RTT или `* * *` на промежуточном роутере, но не на конечном хосте — это ограничение генерации ICMP Time Exceeded в CoPP CPU, а не проблема транзита!",
                "Adjacency Incomplete (Glean) заставляет первый пакет к новому локальному хосту идти через CPU ARP-резолв, последующие летят аппаратно.",
                "Граничные WAN-роутеры используют глубокие буферы (Deep Buffer) и HQoS-шейперы для сглаживания переходов скорости 100G → 1G/10G."
            ),
            sources = listOf(
                "Cisco Express Forwarding (CEF) Architecture & Punt/Inject Pipeline",
                "RFC 6192 — Protecting the Router Control Plane (CoPP)"
            ),
            anatomyScenarioId = "rtr_arp_punt"
        ),
        ManualArticle(
            id = "th_dev_mls_fabric",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            section = ManualSection.THEORY_DEVICE,
            title = "L3 Свитч (MLS) и Clos Fabric ASIC: SVI, ECMP и VXLAN VTEP",
            summary = "Многоуровневый коммутатор (MLS / Leaf-Spine ASIC) объединяет L2 и L3 конвейеры в едином кристалле. Если Dst MAC кадра совпадает с локальным Router-MAC интерфейса SVI, конвейер переключается с L2 CAM на L3 Unified TCAM, выполняет Inter-VLAN маршрутизацию (смену VLAN-тега, TTL−1, MAC rewrite) на линейной скорости 100G/400G. В фабриках Clos этот же ASIC вычисляет 5-Tuple хеш для балансировки ECMP между Spine-аплинками и аппаратно инкапсулирует/декапсулирует пакеты VXLAN (+50B UDP/4789).",
            cliSnippet = """
[QSFP28 100G] -> [My-MAC SVI + 5-Tuple Hash] -> [Unified L2/L3 TCAM + ECMP] -> [VLAN Swap / VXLAN Encap] -> [Shared MMU ECN]

# Проверка SVI, ECMP-хеша и туннеля VXLAN NVE:
show interface vlan 10
show ip route 10.0.9.0/24 detail
show nve peers
            """.trimIndent(),
            keyPoints = listOf(
                "Для ECMP (и LACP) критичен разный Hash Seed на уровнях Leaf и Spine — иначе возникает Polarization (весь трафик падает в один линк).",
                "VXLAN-инкапсуляция добавляет ровно 50 байт (14B Outer Eth + 20B IP + 8B UDP + 8B VXLAN) — без Jumbo MTU 9000+ на Underlay происходит тихая потеря крупных пакетов.",
                "Anycast Gateway в BGP EVPN позволяет всем Leaf-коммутаторам иметь один и тот же виртуальный IP и Router-MAC для бесшовной миграции VM."
            ),
            sources = listOf(
                "RFC 7348 — Virtual eXtensible Local Area Network (VXLAN)",
                "RFC 7432 / RFC 8365 — BGP MPLS/NVO EVPN Architecture"
            ),
            anatomyScenarioId = "mls_vxlan_encap"
        ),
        ManualArticle(
            id = "th_dev_ngfw_lb",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_bgp_evpn",
            section = ManualSection.THEORY_DEVICE,
            title = "Архитектура Stateful NGFW и L4/L7 балансировщиков нагрузки",
            summary = "В отличие от stateless-роутера, межсетевой экран (NGFW) и балансировщик хранят таблицу активных сессий (Conntrack / State Table). Первый пакет (SYN) проходит медленный путь: проверку зон безопасности, NAT/PAT, L7 App-ID/TLS-инспекцию и создание записи сессии; последующие пакеты сгружаются на Fast Path / NIC Offload (eBPF XDP или FPGA/ASIC). Ключевое правило эксплуатации: асимметричная маршрутизация (когда прямой пакет идёт через FW-1, а обратный через FW-2 без синхронизации стейтов) вызывает мгновенный дроп как out-of-state.",
            cliSnippet = """
# Проверка таблицы соединений и потерь conntrack в Linux/Netfilter:
conntrack -C
sysctl net.netfilter.nf_conntrack_max
dmesg -T | grep -i "nf_conntrack: table full"
ipvsadm -Ln --stats               # L4 IPVS / Maglev ECMP stats
            """.trimIndent(),
            keyPoints = listOf(
                "В L4 DSR (Direct Server Return) балансировщик меняет только Dst MAC на бэкенд, оставляя VIP в IP-заголовке — ответ уходит клиенту напрямую в обход LB (снимая нагрузку с исходящего канала).",
                "Переполнение `nf_conntrack_max` приводит к тихому сбросу всех новых TCP/UDP сессий при свободном CPU и канале.",
                "Stateful HA-пара (Active/Standby или State-Sync) требует выделенного высокоскоростного линка синхронизации сессий и одинаковых таймеров TCP state."
            ),
            sources = listOf(
                "Linux Netfilter / nftables Conntrack & eBPF XDP Documentation",
                "Google Maglev — A Fast and Reliable Software Network Load Balancer (NSDI)"
            ),
            anatomyScenarioId = "sw_acl_drop"
        )
    )
}

package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain

/**
 * Reference articles about what is inside network devices: switch, router, multilayer switch, firewall and load
 * balancer. Protocol theory lives in the lessons ([BuiltInContent]).
 */
object TheoryBank {

    val articles: List<ManualArticle> = listOf(
        // =========================================================================
        // THEORY_DEVICE: Устройство сетевого оборудования (ASIC, CPU, NGFW, LB)
        // =========================================================================
        ManualArticle(
            id = "th_dev_switch_asic",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_ethernet_arp",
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
                "Cut-Through начинает отправку, как только прочитал заголовок и узнал выходной порт (задержка порядка сотен наносекунд), Fragment-Free ждёт первые 64 байта, а Store-and-Forward принимает весь кадр и проверяет FCS, отсеивая битые кадры.",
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
            topicId = "top_ip_forwarding",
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
            topicId = "top_acl_firewall",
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

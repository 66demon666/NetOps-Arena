package com.example.data.content

import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain

/**
 * Theory lessons for curriculum topics that previously had only field guides, so every built-in
 * topic now opens with a "why/how it works" lesson before the practice tasks.
 */
object TheoryBankExtra {

    val articles: List<ManualArticle> = listOf(
        ManualArticle(
            id = "th_net_8021x_nac",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            section = ManualSection.THEORY_NETWORK,
            title = "802.1X, MAB и защита порта доступа",
            summary = "802.1X — это контроль доступа на порту коммутатора до выдачи сети. Участвуют три роли: supplicant (клиент), authenticator (коммутатор/точка доступа) и authentication server (RADIUS). До успешной аутентификации порт пропускает только EAPoL-кадры (EtherType 0x888E). Коммутатор не проверяет учётные данные сам: он упаковывает EAP в RADIUS Access-Request и по ответу Access-Accept открывает порт, часто назначая VLAN и dACL атрибутами RADIUS. Устройства без supplicant (принтеры, камеры) проходят MAB — RADIUS-проверку по MAC-адресу, что слабее, т.к. MAC легко подделать. Защитные механизмы порта (port-security, DHCP snooping, Dynamic ARP Inspection, BPDU Guard, storm-control) дополняют NAC и закрывают типовые L2-атаки.",
            cliSnippet = """
! Cisco IOS-XE: 802.1X с откатом на MAB
aaa new-model
aaa authentication dot1x default group radius
dot1x system-auth-control
interface Gi1/0/10
 switchport mode access
 authentication order dot1x mab
 authentication port-control auto
 mab
 dot1x pae authenticator
 spanning-tree portfast
 spanning-tree bpduguard enable

show access-session interface Gi1/0/10 details
show radius statistics
            """.trimIndent(),
            keyPoints = listOf(
                "EAP-TLS (сертификат клиента) — самый стойкий метод; PEAP-MSCHAPv2 уязвим без строгой проверки сертификата сервера на клиенте.",
                "Порядок `dot1x mab` даёт таймаут ожидания EAPoL; `authentication priority` позволяет 802.1X перехватить сессию, начатую через MAB.",
                "Динамический VLAN приходит атрибутами Tunnel-Type=13, Tunnel-Medium-Type=6, Tunnel-Private-Group-ID=<VLAN>.",
                "DHCP snooping строит таблицу IP↔MAC↔порт, на которую опираются DAI и IP Source Guard.",
                "Storm-control ограничивает broadcast/multicast/unknown-unicast в процентах полосы и защищает от петли, пока STP не сошёлся."
            ),
            sources = listOf(
                "IEEE 802.1X-2020 — Port-Based Network Access Control",
                "RFC 3580 — IEEE 802.1X RADIUS Usage Guidelines",
                "RFC 5216 — EAP-TLS Authentication Protocol"
            )
        ),
        ManualArticle(
            id = "th_net_ipv6_slaac_nat",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_ipv6_nat",
            section = ManualSection.THEORY_NETWORK,
            title = "IPv6: SLAAC, NDP, ULA и состояние conntrack",
            summary = "В IPv6 нет ARP и широковещания: соседи находятся через NDP (ICMPv6 Neighbor Solicitation/Advertisement) на multicast-адреса solicited-node ff02::1:ffXX:XXXX. Маршрутизатор рассылает Router Advertisement с префиксом /64 и флагами M/O; хост сам собирает адрес (SLAAC) из префикса и идентификатора интерфейса (обычно случайного, RFC 7217/8981), а DHCPv6 используется для дополнительных параметров или управляемой адресации. Link-local fe80::/10 есть на каждом интерфейсе и служит next-hop для протоколов маршрутизации. ULA fd00::/8 — аналог частных адресов, но NAT в IPv6 обычно не нужен. В IPv4 NAT/PAT держит состояние в таблице conntrack: каждая трансляция — запись с таймаутом, и её переполнение молча ломает новые сессии.",
            cliSnippet = """
# Linux: соседи и RA
ip -6 neigh show
ip -6 addr show dev eth0
rdisc6 eth0                        # запросить Router Advertisement
sysctl net.ipv6.conf.eth0.accept_ra

# Состояние NAT/conntrack (IPv4)
conntrack -S
conntrack -L -p udp --dport 53 | head
sysctl net.netfilter.nf_conntrack_max net.netfilter.nf_conntrack_count
            """.trimIndent(),
            keyPoints = listOf(
                "Подсеть для хостов в IPv6 — всегда /64: на меньших префиксах SLAAC не работает.",
                "Блокировать ICMPv6 целиком нельзя: без NS/NA/RA и Packet Too Big ломаются соседство и PMTUD.",
                "RA Guard на коммутаторе защищает от ложных маршрутизаторов (аналог DHCP snooping).",
                "Таймаут UDP в conntrack короткий (≈30 c без ответа), TCP established — часы; NAT keepalive в VPN/VoIP поддерживает запись живой.",
                "Двойной стек: приложение выбирает IPv6 или IPv4 по RFC 6724 и Happy Eyeballs (RFC 8305)."
            ),
            sources = listOf(
                "RFC 4861 — Neighbor Discovery for IPv6",
                "RFC 4862 — IPv6 Stateless Address Autoconfiguration",
                "RFC 4193 — Unique Local IPv6 Unicast Addresses",
                "RFC 6724 — Default Address Selection for IPv6"
            )
        ),
        ManualArticle(
            id = "th_net_vpn_wg_ipsec",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            section = ManualSection.THEORY_NETWORK,
            title = "WireGuard и IPsec: как устроены туннели и NAT-T",
            summary = "IPsec — набор протоколов: IKEv2 (UDP/500) договаривается о ключах и создаёт пару SA, а данные шифрует ESP (IP-протокол 50). ESP не имеет портов, поэтому NAT его ломает; при обнаружении NAT стороны переходят на NAT-Traversal — ESP внутри UDP/4500. Политики (traffic selectors) задают, какой трафик идёт в туннель; в route-based VPN вместо них используется виртуальный интерфейс (VTI) и обычная маршрутизация. WireGuard проще: один UDP-порт, фиксированный набор криптопримитивов (Curve25519, ChaCha20-Poly1305, BLAKE2s), пир определяется публичным ключом, а AllowedIPs одновременно служит таблицей маршрутизации и фильтром источника (cryptokey routing). Состояния соединения нет: туннель «молчит», пока нет трафика, поэтому за NAT нужен PersistentKeepalive.",
            cliSnippet = """
# WireGuard
wg show
wg show wg0 latest-handshakes
ip route get 10.20.0.5

# strongSwan / IPsec
swanctl --list-sas
ip xfrm state
ip xfrm policy
tcpdump -ni eth0 'udp port 500 or udp port 4500 or esp'
            """.trimIndent(),
            keyPoints = listOf(
                "Накладные расходы туннеля уменьшают MTU: WireGuard ≈60 B (IPv4) / 80 B (IPv6), ESP в UDP — 50–73 B; без MSS clamping крупные TCP-сессии зависают.",
                "Пересекающиеся AllowedIPs у разных пиров — частая причина «пакеты уходят не тому пиру».",
                "IKEv2 rekey и DPD (dead peer detection) — источник периодических обрывов при несовпадающих lifetime.",
                "Route-based VPN удобен для динамической маршрутизации (BGP/OSPF поверх VTI) и резервирования.",
                "PFS (новый DH на каждый rekey) защищает прошлый трафик при компрометации долгосрочного ключа."
            ),
            sources = listOf(
                "RFC 7296 — Internet Key Exchange Protocol Version 2 (IKEv2)",
                "RFC 4303 — IP Encapsulating Security Payload (ESP)",
                "RFC 3948 — UDP Encapsulation of IPsec ESP Packets",
                "WireGuard: Next Generation Kernel Network Tunnel (J. Donenfeld, NDSS 2017)"
            )
        ),
        ManualArticle(
            id = "th_net_clos_ecmp",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            section = ManualSection.THEORY_NETWORK,
            title = "Фабрика Clos (spine-leaf), ECMP и поляризация хеша",
            summary = "Clos-фабрика строится из двух ярусов: каждый leaf соединён с каждым spine, между leaf нет прямых линков. Любые два сервера разделены одинаковым числом хопов, а нагрузка распределяется по равноценным путям через ECMP. Маршрутизатор выбирает путь хешем от 5-tuple (src/dst IP, протокол, порты), поэтому пакеты одного потока идут одним путём и не переупорядочиваются. Поляризация возникает, когда несколько ярусов используют одинаковую хеш-функцию и seed: после первого выбора потоки на следующем уровне попадают в одну и ту же ветку и часть линков простаивает. Лечится разным seed/hash-offset на ярусах, учётом дополнительных полей (inner-заголовки для VXLAN) и resilient hashing, чтобы при отказе пути перераспределялась только доля потоков.",
            cliSnippet = """
! Arista EOS / FRR — проверка ECMP
show ip route 10.50.0.0/24
show ip bgp 10.50.0.0/24 detail
show load-balance profile
! FRR
vtysh -c "show ip route 10.50.0.0/24"
ip route show 10.50.0.0/24       # nexthop via ... weight 1 (несколько строк)
            """.trimIndent(),
            keyPoints = listOf(
                "Ёмкость фабрики растёт добавлением spine; переподписка leaf = downlink / uplink (например 48×25G / 8×100G = 1.5:1).",
                "eBGP с уникальным ASN на каждом leaf (RFC 7938) и `maximum-paths` дают ECMP без IGP.",
                "Слоны (elephant flows) хешируются на один линк — ECMP балансирует потоки, а не байты.",
                "Для BGP multipath на разных ASN нужен `bestpath as-path multipath-relax`.",
                "BFD на линках leaf–spine ускоряет вывод сломанного пути из ECMP-группы до сотен миллисекунд."
            ),
            sources = listOf(
                "RFC 7938 — Use of BGP for Routing in Large-Scale Data Centers",
                "RFC 2992 — Analysis of an Equal-Cost Multi-Path Algorithm",
                "C. Clos, A Study of Non-Blocking Switching Networks (1953)"
            )
        ),
        ManualArticle(
            id = "th_net_rpki_urpf",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_rpki_urpf",
            section = ManualSection.THEORY_NETWORK,
            title = "RPKI ROV и uRPF: защита маршрутизации от подмены",
            summary = "BGP по умолчанию верит любому анонсу, поэтому возможны утечки и угоны префиксов. RPKI позволяет владельцу адресов подписать ROA: «префикс P с максимальной длиной N может анонсировать AS X». Валидатор (Routinator, rpki-client, FORT) скачивает и проверяет ROA и по протоколу RTR передаёт маршрутизатору список разрешённых пар. Каждый маршрут получает статус Valid, Invalid или NotFound; хорошая практика — отбрасывать Invalid. ROV защищает от ошибочного происхождения, но не от подделки AS_PATH (это задача BGPsec/ASPA). uRPF решает другую задачу — подделку адресов источника: strict-режим принимает пакет, только если обратный маршрут к источнику ведёт в тот же интерфейс, loose — если маршрут к источнику просто существует.",
            cliSnippet = """
! Cisco IOS-XR
router bgp 65001
 rpki server 192.0.2.10
  transport tcp port 3323
show bgp rpki table
show bgp ipv4 unicast 203.0.113.0/24 | include origin-validity

! Junos
show validation database
show route 203.0.113.0/24 validation-state invalid

! uRPF
interface Te0/0/0/1
 ipv4 verify unicast source reachable-via rx
            """.trimIndent(),
            keyPoints = listOf(
                "Слишком маленький maxLength в ROA делает невалидными собственные более специфичные анонсы (например /24 для DDoS-защиты).",
                "Strict uRPF ломает асимметричную маршрутизацию — на multihomed-стыках используют loose или feasible-path.",
                "Отказ всех RTR-валидаторов переводит маршруты в NotFound, а не Invalid, поэтому сеть продолжает работать.",
                "BCP 38 / BCP 84 — фильтрация источников на границе клиента; uRPF — один из способов её реализовать.",
                "ASPA проверяет отношения провайдер–клиент в AS_PATH и закрывает класс утечек, который ROV не видит."
            ),
            sources = listOf(
                "RFC 6811 — BGP Prefix Origin Validation",
                "RFC 8210 — The RPKI to Router Protocol, Version 1",
                "RFC 3704 — Ingress Filtering for Multihomed Networks (BCP 84)",
                "RFC 2827 — Network Ingress Filtering (BCP 38)"
            )
        ),
        ManualArticle(
            id = "th_net_dnssec_gnmi_srv6",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            topicId = "top_telemetry_srv6",
            section = ManualSection.THEORY_NETWORK,
            title = "DNSSEC, потоковая телеметрия gNMI и сегментная маршрутизация SRv6",
            summary = "DNSSEC добавляет к DNS цепочку подписей: зона подписывает записи (RRSIG) ключом ZSK, набор ключей подписан KSK, а хеш KSK (DS) публикуется в родительской зоне — так резолвер проверяет ответ от корня до домена. Ошибка в DS или просроченная подпись превращает зону в SERVFAIL для валидирующих резолверов. gNMI заменяет опрос SNMP подпиской: устройство само передаёт изменения по gRPC в моделях OpenConfig/YANG с интервалом от секунд, что даёт точную картину счётчиков и состояния. SRv6 переносит сегментную маршрутизацию в IPv6: список инструкций (SID — это IPv6-адреса) кладётся в Segment Routing Header, и каждый узел выполняет функцию своего SID (End, End.X, End.DT4…), позволяя строить traffic engineering и VPN без MPLS и LDP.",
            cliSnippet = """
# DNSSEC
dig +dnssec example.com A
dig DS example.com @a.gtld-servers.net
delv example.com                  # проверка цепочки доверия

# gNMI (gnmic)
gnmic -a 10.0.0.1:57400 -u admin -p *** --insecure \
  subscribe --path /interfaces/interface/state/counters --mode stream --stream-mode sample --sample-interval 10s

# SRv6 (Linux)
ip -6 route add 2001:db8:100::/64 encap seg6 mode encap segs fc00:1::1,fc00:2::d4 dev eth0
            """.trimIndent(),
            keyPoints = listOf(
                "Смена KSK требует обновить DS у регистратора; при TTL записей это занимает часы — откат быстрым не будет.",
                "NSEC3 с opt-out и солью затрудняет перечисление зоны, но не скрывает её полностью.",
                "Подписка gNMI в режиме ON_CHANGE экономит трафик для состояний, SAMPLE подходит для счётчиков.",
                "Микро-SID (uSID) сжимает несколько инструкций SRv6 в один 128-битный адрес и уменьшает накладные расходы SRH.",
                "SRv6 увеличивает размер заголовка — нужен запас MTU в транспортной сети."
            ),
            sources = listOf(
                "RFC 4033–4035 — DNS Security Introduction, Records and Protocol",
                "gNMI Specification (OpenConfig)",
                "RFC 8986 — SRv6 Network Programming",
                "RFC 8754 — IPv6 Segment Routing Header (SRH)"
            )
        )
    )
}

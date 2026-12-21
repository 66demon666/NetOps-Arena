package com.example.data.content.course

import com.example.model.NetworkDomain

/** Overlay / cloud: VXLAN underlay and BGP EVPN, eBPF/Cilium, stateful firewalls. */
object CourseContentOverlay {
    val courses = listOf(
        course("top_vxlan_base", NetworkDomain.OVERLAY_CLOUD, "VXLAN: underlay, VNI и VTEP — курс") {
            intro = """
                VXLAN растягивает L2-сегменты поверх IP-фабрики: виртуальные машины и контейнеры видят общий
                сегмент, а транспорт остаётся маршрутизируемым. Курс: инкапсуляция и VNI, роль VTEP,
                требования к underlay (MTU, ECMP) и способы обучения MAC-адресов.
            """
            section("Инкапсуляция VXLAN", level = 1) {
                body = """
                    VXLAN упаковывает исходный Ethernet-кадр в **UDP**: внешний Ethernet + внешний IP + UDP
                    (порт назначения **4789**) + заголовок VXLAN (8 байт) + исходный кадр.

                    - **VNI** — 24-битный идентификатор сегмента: до **~16 млн** сегментов вместо 4094 VLAN;
                    - **VTEP** — устройство, которое упаковывает и распаковывает кадры (leaf-коммутатор или
                      гипервизор);
                    - порт **источника** UDP вычисляется хешем от внутреннего кадра — благодаря этому ECMP в
                      underlay различает потоки.

                    Накладные расходы — **50 байт** (для IPv4-underlay без тега), поэтому MTU underlay должен
                    быть не меньше 1550, а на практике ставят 9000–9216.

                    ```stack
                    Outer Ethernet (14 байт) | Outer IP (20 байт): VTEP → VTEP | UDP (8 байт), dst 4789 | VXLAN (8 байт): VNI | Inner Ethernet + исходный кадр
                    ```

                    > [!KEY] +50 байт заголовков: в underlay нужен MTU ≥ 1550 (на практике jumbo 9000).
                """
                pair("VNI", "24-битный идентификатор сегмента VXLAN")
                pair("VTEP", "Точка упаковки и распаковки VXLAN")
                pair("UDP 4789", "Порт назначения VXLAN")
                pair("Хеш порта источника", "Даёт ECMP в underlay различать потоки")
                value("Сколько бит в VNI?", "24", hint = "число")
                value("Какой UDP-порт назначения использует VXLAN?", "4789", hint = "число")
                value("Сколько байт накладных расходов добавляет VXLAN поверх IPv4?", "50", hint = "байт")
            }
            section("Underlay", level = 2) {
                body = """
                    Underlay — обычная IP-фабрика, которая должна доставлять пакеты между **loopback-адресами
                    VTEP**. Требования:
                    - достижимость loopback VTEP (OSPF, IS-IS или eBGP);
                    - **MTU с запасом** — иначе крупные кадры виртуальных машин молча теряются;
                    - **ECMP** по внешнему заголовку — работает благодаря энтропии в UDP-порту источника;
                    - для BUM-трафика — multicast в underlay или ingress replication.

                    Типичная ошибка — MTU 1500 в underlay: ping между VM проходит, а SSH или передача файлов
                    зависают.
                """
                pair("Underlay", "IP-фабрика, переносящая VXLAN-трафик между VTEP")
                pair("Overlay", "Виртуальные сегменты поверх underlay")
                pair("BUM", "Broadcast, unknown unicast, multicast")
                pair("Ingress replication", "Копирование BUM-трафика на каждый удалённый VTEP")
                value("Какой минимальный MTU underlay нужен для кадров 1500 в VXLAN поверх IPv4?", "1550", hint = "байт")
            }
            section("Обучение MAC и BUM", level = 2) {
                body = """
                    VTEP должен знать, за каким удалённым VTEP находится MAC-адрес. Варианты:
                    - **flood-and-learn** — BUM рассылается всем VTEP (через multicast-группу VNI или
                      ingress replication), адреса изучаются из пришедших кадров, как в обычном коммутаторе;
                    - **control plane (BGP EVPN)** — VTEP анонсируют MAC и IP через BGP, flooding резко
                      сокращается, появляется ARP suppression.

                    Flood-and-learn прост, но плохо масштабируется и зависит от multicast в underlay; в
                    современных фабриках используют EVPN.
                """
                pair("Flood-and-learn", "Изучение MAC из трафика с рассылкой BUM всем VTEP")
                pair("BGP EVPN", "Плоскость управления, анонсирующая MAC/IP через BGP")
                pair("ARP suppression", "VTEP отвечает на ARP локально по данным EVPN")
                sequence(
                    "Расставьте путь кадра между VM на разных leaf (VXLAN).",
                    "VM отправляет кадр на локальный leaf",
                    "Leaf находит удалённый VTEP по MAC назначения",
                    "Leaf инкапсулирует кадр в VXLAN/UDP",
                    "Underlay доставляет пакет на удалённый VTEP",
                    "Удалённый VTEP распаковывает и отдаёт кадр VM"
                )
            }
            keyPoints(
                "VXLAN — Ethernet внутри UDP 4789; VNI 24 бита (~16 млн сегментов).",
                "Накладные расходы 50 байт: underlay MTU не меньше 1550, на практике 9000+.",
                "Порт источника UDP — хеш внутреннего кадра, он даёт ECMP в underlay.",
                "MAC учатся flood-and-learn или через BGP EVPN; EVPN масштабируется лучше."
            )
            diagnostics = """
                # NX-OS
                show nve peers
                show nve vni
                show l2route evpn mac all
                # Linux
                ip -d link show vxlan100
                bridge fdb show dev vxlan100
            """
            sources(
                "RFC 7348 — Virtual eXtensible Local Area Network (VXLAN)",
                "RFC 8365 — A Network Virtualization Overlay Solution Using EVPN"
            )
        },

        course("top_bgp_evpn", NetworkDomain.OVERLAY_CLOUD, "BGP EVPN, eBPF/Cilium и межсетевые экраны: курс") {
            intro = """
                Курс о том, как современный ЦОД управляет оверлеем и безопасностью: BGP EVPN как плоскость
                управления VXLAN (типы маршрутов, RD/RT, symmetric IRB), сети Kubernetes на eBPF и роль
                stateful межсетевых экранов и балансировщиков.
            """
            section("Типы маршрутов EVPN", level = 2) {
                body = """
                    EVPN переносит в BGP (address family L2VPN EVPN) сведения об оверлее:

                    | Тип | Назначение |
                    |---|---|
                    | 1 Ethernet Auto-Discovery | multihoming, быстрая сходимость |
                    | 2 MAC/IP Advertisement | MAC и IP хоста за VTEP |
                    | 3 Inclusive Multicast | VTEP в VNI для BUM (ingress replication) |
                    | 4 Ethernet Segment | выбор DF при multihoming |
                    | 5 IP Prefix | IP-префиксы (маршрутизация между VNI и наружу) |

                    **RD** делает маршрут уникальным, **RT** управляет импортом в нужные VNI/VRF — как в MPLS L3VPN.
                """
                pair("Type 2", "MAC/IP хоста за VTEP")
                pair("Type 3", "Обнаружение VTEP для BUM-трафика")
                pair("Type 5", "IP-префиксы")
                pair("RD", "Делает маршрут уникальным")
                pair("RT", "Управляет импортом маршрута в VRF/VNI")
                value("Какой тип маршрута EVPN анонсирует MAC и IP хоста?", "2", "type 2", hint = "номер")
                value("Какой тип маршрута EVPN анонсирует IP-префиксы?", "5", "type 5", hint = "номер")
            }
            section("Symmetric IRB и anycast gateway", level = 2) {
                body = """
                    Маршрутизацию между сегментами в EVPN выполняют сами leaf (**distributed anycast gateway**):
                    на всех leaf настроен один и тот же IP и MAC шлюза VLAN, поэтому VM при переезде не меняет
                    шлюз.

                    **Symmetric IRB**: пакет маршрутизируется на входном leaf, передаётся по **L3 VNI** (VNI
                    VRF) и снова маршрутизируется на выходном. Leaf не обязан знать все L2 VNI фабрики.
                    **Asymmetric IRB** маршрутизирует только на входе и требует наличия всех VNI на всех leaf.
                """
                pair("Anycast gateway", "Одинаковый IP и MAC шлюза на всех leaf")
                pair("Symmetric IRB", "Маршрутизация на входном и выходном leaf через L3 VNI")
                pair("Asymmetric IRB", "Маршрутизация только на входном leaf")
                pair("L3 VNI", "VNI, связанный с VRF, для маршрутизированного трафика")
                sequence(
                    "Расставьте путь пакета при symmetric IRB.",
                    "VM отправляет пакет на anycast gateway своего leaf",
                    "Входной leaf маршрутизирует пакет в VRF",
                    "Пакет передаётся по L3 VNI на выходной leaf",
                    "Выходной leaf маршрутизирует и отдаёт пакет в L2 VNI получателя"
                )
            }
            section("Сети Kubernetes на eBPF", level = 3) {
                body = """
                    **eBPF** запускает проверенные программы в ядре Linux. CNI-плагин **Cilium** использует
                    eBPF вместо iptables: правила сетевых политик, балансировка Services и наблюдаемость
                    выполняются прямо в ядре, без длинных цепочек iptables.

                    - **XDP** — обработка пакета ещё в драйвере (DDoS-фильтры, балансировщики);
                    - политики Cilium работают по **идентичности** (метки подов), а не по IP;
                    - kube-proxy можно заменить eBPF-балансировкой Services.

                    Для сетевика важно: трассировка пакета внутри узла идёт через eBPF-хуки, и смотреть её
                    нужно утилитами Cilium (`cilium monitor`, Hubble), а не только tcpdump.
                """
                pair("eBPF", "Проверенные программы внутри ядра Linux")
                pair("XDP", "Обработка пакетов в драйвере сетевой карты")
                pair("Cilium", "CNI на eBPF с политиками по идентичности")
                pair("Hubble", "Наблюдаемость сетевых потоков в Cilium")
                value("Какой компонент Kubernetes Cilium может заменить eBPF-балансировкой?", "kube-proxy", hint = "имя")
            }
            section("Stateful межсетевые экраны и балансировщики", level = 3) {
                body = """
                    **Stateful** межсетевой экран хранит состояние каждой сессии: ответный трафик пропускается
                    без отдельного правила. Отсюда главное требование — **симметрия**: прямой и обратный
                    трафик сессии должны пройти через один и тот же экземпляр. ECMP, разделяющий направления
                    по разным экранам, ломает сессии (SYN ушёл через один, SYN-ACK пришёл через другой).

                    ### Балансировщики
                    - **L4** — по адресам и портам; режим **DSR** (Direct Server Return) отвечает клиенту
                      напрямую, минуя балансировщик;
                    - **L7** — по содержимому (HTTP-заголовки, пути), с терминированием TLS.

                    HA-пара экранов синхронизирует таблицу сессий по выделенному линку.
                """
                pair("Stateful firewall", "Хранит состояние сессий и пропускает ответный трафик")
                pair("Симметрия", "Прямой и обратный трафик через один экземпляр экрана")
                pair("DSR", "Ответ сервера клиенту в обход балансировщика")
                pair("L7-балансировщик", "Распределяет запросы по содержимому HTTP")
            }
            keyPoints(
                "EVPN: Type 2 — MAC/IP, Type 3 — VTEP для BUM, Type 5 — IP-префиксы.",
                "RD делает маршрут уникальным, RT управляет импортом.",
                "Anycast gateway — одинаковые IP и MAC шлюза на всех leaf.",
                "Symmetric IRB маршрутизирует на входе и выходе через L3 VNI.",
                "Cilium на eBPF применяет политики по идентичности подов.",
                "Stateful-экраны требуют симметрии трафика сессии."
            )
            diagnostics = """
                # NX-OS / Arista EOS
                show bgp l2vpn evpn summary
                show bgp l2vpn evpn route-type 2
                show bgp evpn route-type ip-prefix
                # Kubernetes / Cilium
                cilium status
                cilium monitor --type drop
                hubble observe --verdict DROPPED
            """
            sources(
                "RFC 7432 — BGP MPLS-Based Ethernet VPN",
                "RFC 8365 — A Network Virtualization Overlay Solution Using EVPN",
                "RFC 9135 — Integrated Routing and Bridging in EVPN",
                "Cilium documentation (cilium.io)"
            )
        }
    )
}

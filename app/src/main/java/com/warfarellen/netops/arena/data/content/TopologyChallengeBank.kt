package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective

object TopologyChallengeBank {

    val topologyQuestions: List<ChallengeQuestion> = listOf(
        ChallengeQuestion(
            id = "topo_l2_stp_loop",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Ликвидация L2-петли в треугольнике коммутации",
            scenario = "Коммутаторы SW-CORE, SW-LEAF1 и SW-LEAF2 соединены кольцом без активного RSTP, из-за чего сеть парализована широковещательным штормом. Разомкните L2-петлю (заблокируйте или удалите один линк), сохранив связность обоих Leaf с SW-CORE.",
            topologyGraph = TopologyGraph(
                id = "g_stp_loop",
                title = "L2 Ring Storm",
                nodes = listOf(
                    TopologyNodeSpec(
                        "sw_core", "SW-CORE", "Dist Root", TopologyNodeType.SWITCH, 0.50f, 0.20f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.1/24", vlanId = 10, stpPriority = 4096)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf1", "SW-LEAF1", "Access 10", TopologyNodeType.SWITCH, 0.20f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.11/24", vlanId = 10, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf2", "SW-LEAF2", "Access 20", TopologyNodeType.SWITCH, 0.80f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.12/24", vlanId = 20, stpPriority = 32768)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "sw_core", "sw_leaf1", "10G Po1", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "sw_core", "sw_leaf2", "10G Po2", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_leaf1", "sw_leaf2", "1G Access", 50, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "sw_leaf1",
                targetNodeId = "sw_core",
                requiredReachablePairs = listOf("sw_leaf2" to "sw_core"),
                forbidCycles = true,
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Нажмите на лишний линк между SW-LEAF1 и SW-LEAF2 и переведите его в BLOCKED."
            ),
            postMortem = "В L2-домене без маршрутизации замкнутый цикл вызывает бесконечную репликацию broadcast/unknown-unicast кадров. RSTP переводит один из избыточных портов в состояние Blocking/Discarding, сохраняя дерево связности.",
            standardRef = "IEEE 802.1w • RSTP Loop-Free Tree"
        ),

        ChallengeQuestion(
            id = "topo_cfg_stp_root_and_loop",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Выборы RSTP Root Bridge и размыкание кольца",
            scenario = "После подключения коммутатора доступа SW-LEAF2 трафик ядра перестроился через него, а в нижнем сегменте образовался широковещательный цикл. Инспектируйте STP-приоритеты устройств: назначьте SW-CORE корневым мостом (минимальный приоритет ядра из стандартных пресетов), верните SW-LEAF2 значение по умолчанию IEEE 802.1D и разомкните кольцо.",
            topologyGraph = TopologyGraph(
                id = "g_stp_root_cfg",
                title = "STP Priority Hijack",
                nodes = listOf(
                    TopologyNodeSpec(
                        "sw_core", "SW-CORE", "Core Agg", TopologyNodeType.SWITCH, 0.50f, 0.18f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/24", vlanId = 100, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf1", "SW-LEAF1", "Rack 1", TopologyNodeType.SWITCH, 0.20f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.11/24", vlanId = 100, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf2", "SW-LEAF2", "Rack 2", TopologyNodeType.SWITCH, 0.80f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.12/24", vlanId = 100, stpPriority = 4096)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "sw_core", "sw_leaf1", "10G Up1", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "sw_core", "sw_leaf2", "10G Up2", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_leaf1", "sw_leaf2", "1G Access", 40, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "sw_leaf1",
                targetNodeId = "sw_core",
                requiredReachablePairs = listOf("sw_leaf2" to "sw_core"),
                forbidCycles = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("sw_core", "stpPriority", "4096", "SW-CORE: назначить Root Bridge (наивысший приоритет STP)"),
                    NodeConfigRequirement("sw_leaf2", "stpPriority", "32768", "SW-LEAF2: вернуть стандартный приоритет STP по умолчанию")
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Выберите SW-CORE и SW-LEAF2 в инспекторе настроек ниже схемы (задайте 4096 и 32768), а линк SW-LEAF1 — SW-LEAF2 переведите в BLOCKED."
            ),
            postMortem = "В STP/RSTP побеждает коммутатор с НАИМЕНЬШИМ Bridge ID (STP Priority + MAC). Без Root Guard на портах доступа случайный коммутатор с приоритетом 0 или 4096 перехватывает роль Root Bridge и ломает оптимальную топологию.",
            standardRef = "IEEE 802.1w • STP Root Guard & Priority"
        ),

        ChallengeQuestion(
            id = "topo_clos_n1_redundancy",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Резервирование N+1 в фабрике Spine-Leaf",
            scenario = "В фабрике Clos серверные стойки Leaf-1 и Leaf-2 должны выдерживать обрыв любого одного оптического линка без потери связности. Добавьте недостающий аплинк так, чтобы путь Leaf-1 ↔ Leaf-2 имел резервирование N+1 (не более 4 активных линков).",
            topologyGraph = TopologyGraph(
                id = "g_clos_n1",
                title = "Clos Spine-Leaf",
                nodes = listOf(
                    TopologyNodeSpec(
                        "spine1", "SPINE-1", "Core ECMP", TopologyNodeType.ROUTER, 0.34f, 0.22f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", bgpAsn = 65100, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "spine2", "SPINE-2", "Core ECMP", TopologyNodeType.ROUTER, 0.66f, 0.22f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.2/32", bgpAsn = 65100, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "leaf1", "LEAF-1", "Rack A", TopologyNodeType.SWITCH, 0.18f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.1.1/32", bgpAsn = 65101, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "leaf2", "LEAF-2", "Rack B", TopologyNodeType.SWITCH, 0.82f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.1.2/32", bgpAsn = 65102, mtu = 9216)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "leaf1", "spine1", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "spine1", "leaf2", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "spine2", "leaf2", "100G", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "leaf1",
                targetNodeId = "leaf2",
                minLinkDisjointPaths = 2,
                maxActiveLinks = 4,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Включите режим «Соединить» и проложите аплинк от LEAF-1 к SPINE-2."
            ),
            postMortem = "В архитектуре Spine-Leaf каждый Leaf обязан быть подключён ко всем Spine-узлам. Это даёт равноценный ECMP и гарантию, что выход из строя любого аплинка или Spine сохранит полную связность.",
            standardRef = "RFC 7938 • BGP in Data Centers (Clos)"
        ),

        ChallengeQuestion(
            id = "topo_cfg_vxlan_mtu",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Настройка VXLAN Underlay MTU и поднятие узла",
            scenario = "Между CE-Branch и PE-2 пропала L2VPN-связность поверх VXLAN+QinQ: при передаче 1500B кадров на транзите растут счётчики Giants, интерфейс удалённого VTEP не активен, а VNI на сторонах рассогласован (эталонный VNI настроен на PE-Metro). Проверьте параметры всех PE-узлов и устраните три проблемы.",
            topologyGraph = TopologyGraph(
                id = "g_vxlan_mtu",
                title = "VXLAN Underlay Fabric",
                nodes = listOf(
                    TopologyNodeSpec(
                        "ce1", "CE-Branch", "LAN 10.10.0.0/24", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/24", vlanId = 100, mtu = 1500)
                    ),
                    TopologyNodeSpec(
                        "pe1", "PE-Metro", "VTEP 1", TopologyNodeType.ROUTER, 0.42f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(
                            managementIp = "172.16.0.1/32",
                            mtu = 1522,
                            bgpAsn = 65200,
                            customSettings = mapOf("vni" to "10500")
                        )
                    ),
                    TopologyNodeSpec(
                        "p_core", "P-Core", "MPLS Transit", TopologyNodeType.ROUTER, 0.66f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "172.16.0.254/32", mtu = 9216, bgpAsn = 65200)
                    ),
                    TopologyNodeSpec(
                        "pe2", "PE-2", "VTEP 2", TopologyNodeType.ROUTER, 0.88f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(
                            managementIp = "172.16.0.2/32",
                            mtu = 9000,
                            bgpAsn = 65200,
                            adminUp = false,
                            customSettings = mapOf("vni" to "10200")
                        )
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "ce1", "pe1", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "pe1", "p_core", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "p_core", "pe2", "100G", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "ce1",
                targetNodeId = "pe2",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("pe1", "mtu", ">=1600", "PE-Metro: увеличить Underlay MTU под VXLAN+QinQ"),
                    NodeConfigRequirement("pe2", "adminUp", "true", "PE-2: активировать порт / форвардинг"),
                    NodeConfigRequirement("pe2", "vni", "10500", "PE-2: согласовать VNI с эталонным значением на PE-Metro")
                ),
                allowAddLink = false,
                allowToggleLink = false,
                allowDeleteLink = false,
                allowEditNodeConfig = true,
                hintRu = "Тапните PE-Metro (поставьте MTU 1600 или 9000) и PE-2 (включите Admin UP и исправьте custom-параметр vni на 10500)."
            ),
            postMortem = "VXLAN добавляет 50–54 байта внешнего заголовка поверх Ethernet-кадра, поэтому Underlay обязан иметь MTU >= 1550 (на практике 1600 или Jumbo 9000). Кроме того, L2-связность между VTEP требует совпадения VNI и активного Admin UP состояния узлов.",
            standardRef = "RFC 7348 • VXLAN Underlay MTU & VNI"
        ),

        ChallengeQuestion(
            id = "topo_dmz_firewall_chokepoint",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_acl_firewall",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Ликвидация обхода DMZ Firewall (Shadow Link)",
            scenario = "Аудит безопасности выявил несанкционированный прямой маршрут от Edge-WAN к базе Prod-DB в обход межсетевого экрана, а сам DMZ-NGFW пропускает весь трафик без фильтрации. Ликвидируйте обходной путь и переведите экран на строгий DMZ-профиль.",
            topologyGraph = TopologyGraph(
                id = "g_dmz_bypass",
                title = "DMZ Security Enforcement",
                nodes = listOf(
                    TopologyNodeSpec(
                        "wan", "Edge-WAN", "Untrusted", TopologyNodeType.CLOUD, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "198.51.100.1/30", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "r_border", "Border-RTR", "AS65010", TopologyNodeType.ROUTER, 0.38f, 0.26f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.1.1/30", bgpAsn = 65010)
                    ),
                    TopologyNodeSpec(
                        "fw", "DMZ-NGFW", "Stateful FW", TopologyNodeType.FIREWALL, 0.55f, 0.72f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.2.1/24", firewallPolicy = "ALLOW_ALL")
                    ),
                    TopologyNodeSpec(
                        "db", "Prod-DB", "10.90.5.10", TopologyNodeType.SERVER, 0.86f, 0.48f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.90.5.10/24", vlanId = 90)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "wan", "r_border", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "r_border", "fw", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "fw", "db", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l4", "r_border", "db", "10G VLAN 99", 5, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "wan",
                targetNodeId = "db",
                requiredIntermediateNodeId = "fw",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("fw", "firewallPolicy", "STRICT_DMZ", "DMZ-NGFW: активировать строгий DMZ-профиль")
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Отключите прямой линк Border-RTR — Prod-DB и в настройках DMZ-NGFW укажите Firewall Policy = STRICT_DMZ."
            ),
            postMortem = "Наличие «теневых» транзитных линков в обход Firewall нарушает сегментацию и вызывает асимметричную маршрутизацию (дроп SYN-ACK на Stateful FW). Политика должна применяться централизованно в choke-point.",
            standardRef = "NIST SP 800-41 • Firewall Architecture"
        ),

        ChallengeQuestion(
            id = "topo_cfg_ospf_area_bgp_branch",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Согласование OSPF Area 0 и BGP AS при запуске филиала",
            scenario = "Новый маршрутизатор Branch-RTR (выделенная клиентская AS 65020) должен войти в единую магистральную зону OSPF с Core-RTR. Сейчас канал выключен, а в конфигурации филиала допущены ошибки OSPF Area и BGP ASN. Сверьте настройки Core-RTR и исправьте запуск филиала.",
            topologyGraph = TopologyGraph(
                id = "g_ospf_cfg_fix",
                title = "OSPF/BGP Provisioning",
                nodes = listOf(
                    TopologyNodeSpec(
                        "hq_srv", "HQ-Core-App", "10.50.0.10", TopologyNodeType.SERVER, 0.16f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.0.10/24", vlanId = 50)
                    ),
                    TopologyNodeSpec(
                        "core_rtr", "Core-RTR", "Backbone / AS65010", TopologyNodeType.ROUTER, 0.50f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", ospfArea = 0, bgpAsn = 65010, mtu = 1500)
                    ),
                    TopologyNodeSpec(
                        "branch_rtr", "Branch-RTR", "Branch WAN", TopologyNodeType.ROUTER, 0.84f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.2.1/32", ospfArea = 10, bgpAsn = 65099, mtu = 1500)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "hq_srv", "core_rtr", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "core_rtr", "branch_rtr", "1G WAN", 20, TopologyLinkStatus.DOWN)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "hq_srv",
                targetNodeId = "branch_rtr",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("branch_rtr", "ospfArea", "0", "Branch-RTR: согласовать OSPF Area с магистралью Core-RTR"),
                    NodeConfigRequirement("branch_rtr", "bgpAsn", "65020", "Branch-RTR: указать выделенную AS филиала по спецификации")
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = false,
                allowEditNodeConfig = true,
                hintRu = "Переведите линк Core-RTR — Branch-RTR в UP и в настройках Branch-RTR задайте OSPF Area = 0 и BGP ASN = 65020."
            ),
            postMortem = "Для установления OSPF-соседства Area ID обязан строго совпадать по обе стороны канала, а в eBGP удалённый peer ожидает согласованный remote-as. Ошибки параметров L3 приводят к состоянию Idle/Down даже при поднятой физике.",
            standardRef = "RFC 2328 / RFC 4271 • OSPF & eBGP Provisioning"
        ),

        ChallengeQuestion(
            id = "topo_bgp_corrupt_failover",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Аварийное переключение BGP с отказавшего узла",
            scenario = "Узел BGP-Core2 вышел из строя (FAIL), разорвав магистраль между ЦОД-А и ЦОД-Б. Введите в эксплуатацию резервную тёмную оптику через узел BGP-Reserve, чтобы восстановить сквозную связность.",
            topologyGraph = TopologyGraph(
                id = "g_bgp_failover",
                title = "BGP Core Failover",
                nodes = listOf(
                    TopologyNodeSpec(
                        "dc_a", "ЦОД-А", "10.10.0.0/16", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/16", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "r_dead", "BGP-Core2", "Down / Hardware", TopologyNodeType.ROUTER, 0.50f, 0.22f, HopStatus.FAIL,
                        config = TopologyDeviceConfig(managementIp = "172.16.10.2/32", bgpAsn = 65010, adminUp = false)
                    ),
                    TopologyNodeSpec(
                        "r_bak", "BGP-Reserve", "Standby AS", TopologyNodeType.ROUTER, 0.50f, 0.78f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "172.16.10.3/32", bgpAsn = 65011, adminUp = true)
                    ),
                    TopologyNodeSpec(
                        "dc_b", "ЦОД-Б", "10.20.0.0/16", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.20.0.1/16", bgpAsn = 65002)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "dc_a", "r_dead", "10G Main", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "r_dead", "dc_b", "10G Main", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "dc_a", "r_bak", "10G Backup", 30, TopologyLinkStatus.DOWN),
                    TopologyLinkSpec("l4", "r_bak", "dc_b", "10G Backup", 30, TopologyLinkStatus.DOWN)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "dc_a",
                targetNodeId = "dc_b",
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = false,
                hintRu = "Тапните по обоим отключённым (DOWN) резервным линкам через BGP-Reserve, чтобы перевести их в UP."
            ),
            postMortem = "При выходе из строя транзитного BGP/OSPF-роутера трафик перенаправляется через резервный путь. Для исключения blackholing в продакшне используют BFD (RFC 5880) и преднастроенные резервные сессии.",
            standardRef = "RFC 4271 / RFC 5880 • BFD Failover"
        ),

        ChallengeQuestion(
            id = "topo_compromised_host_isolation",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Карантин скомпрометированного хоста (NAC Quarantine)",
            scenario = "На сервере Core-Auth зафиксированы аномальные попытки подбора учётных данных и сканирования SMB-порта с хоста 10.30.0.45. Вычислите скомпрометированный узел в инспекторе и изолируйте его от сети, сохранив доступ доверенной станции Admin-WS.",
            topologyGraph = TopologyGraph(
                id = "g_nac_quarantine",
                title = "Incident Containment",
                nodes = listOf(
                    TopologyNodeSpec(
                        "host_bad", "Host-B", "Workstation", TopologyNodeType.CLIENT, 0.16f, 0.24f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.45/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "host_ok", "Admin-WS", "Trusted 802.1X", TopologyNodeType.CLIENT, 0.16f, 0.78f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.10/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "sw_dist", "Dist-SW", "VLAN 30", TopologyNodeType.SWITCH, 0.52f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.2/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "srv_auth", "Core-Auth", "Radius/AD", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.90.0.5/24", vlanId = 90)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "host_bad", "sw_dist", "Gi1/0/5", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "host_ok", "sw_dist", "Gi1/0/8", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_dist", "srv_auth", "10G Trunk", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                requiredReachablePairs = listOf("host_ok" to "srv_auth"),
                forbiddenReachablePairs = listOf("host_bad" to "srv_auth", "host_bad" to "host_ok"),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Отключите линк именно от Host-B к Dist-SW (или выключите Admin UP на Host-B)."
            ),
            postMortem = "Быстрая локализация инцидента (Containment) требует точечной блокировки порта (802.1X CoA Disconnect / ACL / Shutdown) скомпрометированного узла без деградации соседних доверенных сервисов.",
            standardRef = "IEEE 802.1X • Dynamic Quarantine"
        ),

        ChallengeQuestion(
            id = "topo_wireguard_branch_hub",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Подключение филиала строго через VPN-шлюз",
            scenario = "Новый филиал Branch-Siberia должен получить доступ к корпоративной системе HQ-ERP. Прямое незашифрованное соединение Branch → HQ-ERP запрещено политикой безопасности — трафик обязан проходить через WG-Hub-HQ.",
            topologyGraph = TopologyGraph(
                id = "g_wg_hub",
                title = "WireGuard Branch Integration",
                nodes = listOf(
                    TopologyNodeSpec(
                        "branch", "Branch-Siberia", "10.40.0.0/24", TopologyNodeType.CLIENT, 0.14f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.40.0.1/24", mtu = 1420)
                    ),
                    TopologyNodeSpec(
                        "wg_hub", "WG-Hub-HQ", "wg0 :51820", TopologyNodeType.FIREWALL, 0.50f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.8.0.1/24", mtu = 1420, firewallPolicy = "WG_CRYPTOKEY")
                    ),
                    TopologyNodeSpec(
                        "hq_erp", "HQ-ERP", "10.99.0.10", TopologyNodeType.SERVER, 0.86f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.99.0.10/24")
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "wg_hub", "hq_erp", "10G Corp", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "branch",
                targetNodeId = "hq_erp",
                requiredIntermediateNodeId = "wg_hub",
                forbiddenActiveLinks = listOf("branch" to "hq_erp"),
                maxActiveLinks = 2,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                hintRu = "Нажмите «Соединить», затем Branch-Siberia и WG-Hub-HQ (прямой линк в HQ-ERP запрещён)."
            ),
            postMortem = "Hub-and-Spoke с контролем трафика на VPN-концентраторе гарантирует шифрование (ChaCha20-Poly1305 в WireGuard) и единую точку фильтрации доступа к внутренним ресурсам ЦОД.",
            standardRef = "WireGuard Cryptokey Routing"
        ),

        ChallengeQuestion(
            id = "topo_srv6_ring_resilience",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_mpls_sr",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Замыкание резервного кольца ЦОД (N+1 Backbone)",
            scenario = "Межплощадочное кольцо из 4 узлов SRv6 разорвано в сегменте DC-East — DC-South (линия в DOWN). Восстановите резервный контур так, чтобы любая пара узлов (DC-West ↔ DC-South и DC-East ↔ DC-Core4) выдерживала обрыв любого одного магистрального линка.",
            topologyGraph = TopologyGraph(
                id = "g_srv6_ring",
                title = "Backbone Ring Resilience",
                nodes = listOf(
                    TopologyNodeSpec("dc1", "DC-West", "SRv6 Locator ::1", TopologyNodeType.ROUTER, 0.22f, 0.24f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:1::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc2", "DC-East", "SRv6 Locator ::2", TopologyNodeType.ROUTER, 0.78f, 0.24f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:2::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc3", "DC-South", "SRv6 Locator ::3", TopologyNodeType.ROUTER, 0.78f, 0.78f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:3::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc4", "DC-Core4", "SRv6 Locator ::4", TopologyNodeType.ROUTER, 0.22f, 0.78f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:4::1/48", mtu = 9216))
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "dc1", "dc2", "100G North", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "dc2", "dc3", "100G East", 10, TopologyLinkStatus.DOWN),
                    TopologyLinkSpec("l3", "dc3", "dc4", "100G South", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l4", "dc4", "dc1", "100G West", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "dc1",
                targetNodeId = "dc3",
                requiredReachablePairs = listOf("dc2" to "dc4"),
                minLinkDisjointPaths = 2,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = false,
                hintRu = "Активируйте (UP) магистральный линк DC-East — DC-South, чтобы замкнуть резервное кольцо N+1."
            ),
            postMortem = "Топология кольца или Partial Mesh с двумя независимыми путями — обязательная база для протоколов мгновенного локального ремонта (TI-LFA / FRR), обеспечивающая переключение трафика быстрее 50 мс.",
            standardRef = "RFC 8986 / TI-LFA • Backbone Resilience"
        ),

        ChallengeQuestion(
            id = "topo_build_dmz_from_scratch",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_acl_firewall",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Построение с нуля: периметр DMZ с фильтрацией трафика",
            scenario = "На схеме даны только внешний контур ISP-WAN и защищаемый сервер Fin-Core. Спроектируйте безопасный периметр с нуля: добавьте на холст минимум 1 пограничный маршрутизатор и 1 межсетевой экран, выстройте цепочку транзита без прямого линка ISP-WAN — Fin-Core и активируйте на экране политику STRICT_DMZ.",
            topologyGraph = TopologyGraph(
                id = "g_build_dmz_scratch",
                title = "Greenfield DMZ Perimeter",
                nodes = listOf(
                    TopologyNodeSpec(
                        "wan_in", "ISP-WAN", "Untrusted Uplink", TopologyNodeType.CLOUD, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "203.0.113.1/30", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "fin_srv", "Fin-Core", "10.80.0.10/24", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.80.0.10/24", vlanId = 80)
                    )
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "wan_in",
                targetNodeId = "fin_srv",
                minNodeCountByType = mapOf(
                    TopologyNodeType.ROUTER to 1,
                    TopologyNodeType.FIREWALL to 1
                ),
                requiredIntermediateNodeId = "TYPE:FIREWALL",
                forbiddenActiveLinks = listOf("wan_in" to "fin_srv"),
                requireAllNodesConnected = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ANY:FIREWALL",
                        fieldKey = "firewallPolicy",
                        expectedValue = "STRICT_DMZ",
                        descriptionRu = "На межсетевом экране активировать политику STRICT_DMZ"
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Добавьте на схему Маршрутизатор и Межсетевой экран через панель устройств, соедините ISP-WAN -> Роутер -> FW -> Fin-Core и задайте на FW политику STRICT_DMZ."
            ),
            postMortem = "Многоэшелонированный периметр разделяет функции граничной маршрутизации (eBGP/NAT/QoS на Border Router) и инспекции сессий L4–L7 на Stateful NGFW в точке обязательного транзита (Choke Point).",
            standardRef = "NIST SP 800-41 • Greenfield DMZ Design"
        ),

        ChallengeQuestion(
            id = "topo_build_campus_tree_scratch",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Построение с нуля: кампусное дерево L2 без петель",
            scenario = "Два отдела (Floor-1 и Floor-2) необходимо подключить к корпоративному серверу Corp-NAS. Постройте иерархическую L2-сеть коммутации: добавьте не менее 2 коммутаторов L2, объедините все узлы без замкнутых петель и назначьте корневой мост с приоритетом RSTP 4096.",
            topologyGraph = TopologyGraph(
                id = "g_build_campus_l2",
                title = "Campus L2 Hierarchy",
                nodes = listOf(
                    TopologyNodeSpec("fl1", "Floor-1", "VLAN 10", TopologyNodeType.CLIENT, 0.16f, 0.26f, HopStatus.OK),
                    TopologyNodeSpec("fl2", "Floor-2", "VLAN 10", TopologyNodeType.CLIENT, 0.16f, 0.76f, HopStatus.OK),
                    TopologyNodeSpec("nas", "Corp-NAS", "Storage", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK)
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "fl1",
                targetNodeId = "nas",
                requiredReachablePairs = listOf("fl2" to "nas"),
                forbidCycles = true,
                requireAllNodesConnected = true,
                minNodeCountByType = mapOf(TopologyNodeType.SWITCH to 2),
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ANY:SWITCH",
                        fieldKey = "stpPriority",
                        expectedValue = "4096",
                        descriptionRu = "Назначить хотя бы один коммутатор ядра Root Bridge (STP Priority = 4096)"
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Добавьте 2 коммутатора (например Core-SW и Access-SW), соедините их деревом без циклов и задайте STP Priority = 4096 на корневом коммутаторе."
            ),
            postMortem = "Древовидная иерархия Access -> Distribution/Core с явно зафиксированным Root Bridge (Priority 4096) предсказуемо формирует пути L2-трафика и исключает широковещательные штормы.",
            standardRef = "IEEE 802.1Q / 802.1w • Campus Switching Design"
        ),

        ChallengeQuestion(
            id = "topo_build_dual_core_jumbo_scratch",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "Построение с нуля: отказоустойчивое ядро N+1 с Jumbo MTU",
            scenario = "Спроектируйте отказоустойчивую транспортную фабрику между кластером App-Node и хранилищем NVMe-Target. Прямое соединение запрещено: добавьте минимум 2 маршрутизатора, обеспечьте резервирование N+1 (2 непересекающихся пути) с метрикой маршрута ≤ 30 и настройте на всех маршрутизаторах Jumbo MTU ≥ 9000.",
            topologyGraph = TopologyGraph(
                id = "g_build_dual_core",
                title = "NVMe-oF N+1 Fabric",
                nodes = listOf(
                    TopologyNodeSpec(
                        "app_n", "App-Node", "RoCEv2 Initiator", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.1.10/24", mtu = 9000)
                    ),
                    TopologyNodeSpec(
                        "nvme_t", "NVMe-Target", "Storage Array", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.2.10/24", mtu = 9000)
                    )
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "app_n",
                targetNodeId = "nvme_t",
                minLinkDisjointPaths = 2,
                maxPathCost = 30,
                forbiddenActiveLinks = listOf("app_n" to "nvme_t"),
                minNodeCountByType = mapOf(TopologyNodeType.ROUTER to 2),
                requireAllNodesConnected = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ALL:ROUTER",
                        fieldKey = "mtu",
                        expectedValue = ">=9000",
                        descriptionRu = "На всех маршрутизаторах фабрики включить Jumbo Frames (MTU ≥ 9000)"
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = "Добавьте 2 маршрутизатора (верхнее и нижнее плечо ECMP), подключите каждый к App-Node и NVMe-Target и выставьте на обоих роутерах MTU 9000 или 9216."
            ),
            postMortem = "Для трафика систем хранения (NVMe-oF / iSCSI) критичны два независимых L3 ECMP-плеча без единой точки отказа линка и сквозной Jumbo MTU ≥ 9000 байт во избежание фрагментации и падения IOPS.",
            standardRef = "RFC 7938 • High-Throughput Dual-Plane ECMP"
        )
    )
}


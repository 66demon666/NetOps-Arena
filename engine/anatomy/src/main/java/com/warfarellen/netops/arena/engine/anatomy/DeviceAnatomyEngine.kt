package com.warfarellen.netops.arena.engine.anatomy

interface DeviceAnatomyContract {
    fun getAllArchitectures(): List<DeviceArchitectureSpec>
    fun getArchitecture(type: DeviceArchitectureType): DeviceArchitectureSpec
    fun findScenarioById(scenarioId: String): Pair<DeviceArchitectureSpec, PacketTraversalScenario>?
    fun summarizeStep(
        architecture: DeviceArchitectureSpec,
        scenario: PacketTraversalScenario,
        stepIndex: Int
    ): TraversalSummary
    fun formatLatency(totalNs: Int): String
}

class ModularDeviceAnatomyEngine : DeviceAnatomyContract {

    private val architectures: List<DeviceArchitectureSpec> = listOf(
        buildSwitchL2Architecture(),
        buildRouterL3Architecture(),
        buildMultilayerSwitchArchitecture()
    )

    override fun getAllArchitectures(): List<DeviceArchitectureSpec> = architectures

    override fun getArchitecture(type: DeviceArchitectureType): DeviceArchitectureSpec =
        architectures.first { it.type == type }

    override fun findScenarioById(scenarioId: String): Pair<DeviceArchitectureSpec, PacketTraversalScenario>? {
        for (arch in architectures) {
            val found = arch.scenarios.firstOrNull { it.id == scenarioId }
            if (found != null) return arch to found
        }
        return null
    }

    override fun summarizeStep(
        architecture: DeviceArchitectureSpec,
        scenario: PacketTraversalScenario,
        stepIndex: Int
    ): TraversalSummary {
        val clamped = stepIndex.coerceIn(0, (scenario.steps.size - 1).coerceAtLeast(0))
        val slice = scenario.steps.take(clamped + 1)
        val visited = slice.map { it.componentId }.toSet()
        val busKeys = mutableSetOf<Pair<String, String>>()
        for (i in 0 until slice.lastIndex) {
            val a = slice[i].componentId
            val b = slice[i + 1].componentId
            busKeys.add(a to b)
            busKeys.add(b to a)
        }
        val cpuIds = architecture.components
            .filter { it.plane == HardwarePlane.CONTROL_PLANE }
            .map { it.id }
            .toSet()

        return TraversalSummary(
            currentStep = slice.last(),
            visitedComponentIds = visited,
            traversedBusKeys = busKeys,
            cumulativeLatencyNs = slice.sumOf { it.stepLatencyNs },
            usesControlPlaneCpu = slice.any { it.componentId in cpuIds }
        )
    }

    override fun formatLatency(totalNs: Int): String {
        return if (totalNs >= 1_000) {
            val us = totalNs / 1_000.0
            String.format(java.util.Locale.US, "%.1f мкс", us)
        } else {
            "$totalNs нс"
        }
    }

    private fun buildSwitchL2Architecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "sw_copp",
                shortTitle = "CoPP Limiter",
                fullTitle = "Control Plane Policing (CoPP) & Punt Queue",
                memoryChipLabel = "Hw Rate-Limit",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.27f,
                y = 0.22f,
                roleRu = "Защищает процессор от перегрузки (ARP/BPDU storm), ограничивая скорость пакетов из ASIC в CPU по классам.",
                telemetryMetricRu = "Punt Drop: 0 pps • Limit: 2000 pps",
                latencyNsLabel = "~1.2 мкс"
            ),
            HardwareComponentSpec(
                id = "sw_cpu",
                shortTitle = "STP / LACP CPU",
                fullTitle = "Control Plane CPU: RSTP 802.1w, LACP, IGMP, LLDP",
                memoryChipLabel = "NOS ARM/x86",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.55f,
                y = 0.22f,
                roleRu = "Исполняет протоколы управления топологией. НЕ видит обычный user-трафик; записывает состояния портов вниз в CAM/STP-регистры.",
                telemetryMetricRu = "CPU Load: 4% • RSTP Sync: OK",
                latencyNsLabel = "~380 мкс"
            ),
            HardwareComponentSpec(
                id = "sw_mgmt",
                shortTitle = "Mgmt / CLI",
                fullTitle = "Management Engine: SSH, gNMI, SNMP, Syslog",
                memoryChipLabel = "Out-of-Band",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.82f,
                y = 0.22f,
                roleRu = "Управляет конфигурацией VLAN, собирает счётчики ошибок FCS/Giants из ASIC и отправляет события в SIEM/мониторинг.",
                telemetryMetricRu = "Telemetry Push: 1s • Active",
                latencyNsLabel = "OOB"
            ),
            HardwareComponentSpec(
                id = "sw_phy_in",
                shortTitle = "Ingress PHY",
                fullTitle = "Входной трансивер SFP+ и MAC SerDes (Gi1/0/1)",
                memoryChipLabel = "10G SerDes",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = "Восстанавливает тактовую частоту из оптического сигнала, проверяет преамбулу и контрольную сумму Ethernet FCS.",
                telemetryMetricRu = "Rx Power: -2.4 dBm • FCS Err: 0",
                latencyNsLabel = "~40 нс"
            ),
            HardwareComponentSpec(
                id = "sw_parser",
                shortTitle = "Parser / PACL",
                fullTitle = "Ingress Packet Parser, VLAN Filter & Port ACL",
                memoryChipLabel = "ASIC TCAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.30f,
                y = 0.67f,
                roleRu = "Разбирает 802.1Q тег, Src/Dst MAC и EtherType. Проверяет allowed VLANs/Port ACL и перехватывает BPDU (01:80:C2:00:00:00) на CPU.",
                telemetryMetricRu = "PACL TCAM: 14% • Cut-Through",
                latencyNsLabel = "~90 нс"
            ),
            HardwareComponentSpec(
                id = "sw_cam",
                shortTitle = "CAM / STP Table",
                fullTitle = "Аппаратная таблица MAC-адресов (CAM) и STP Port State",
                memoryChipLabel = "128K CAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.51f,
                y = 0.67f,
                roleRu = "За 1 такт сопоставляет (VLAN, Dst MAC) → выходной порт. Одновременно обучает Src MAC и проверяет состояние STP Forwarding/Blocking.",
                telemetryMetricRu = "MAC Used: 4,120 / 128K • Aging: 300s",
                latencyNsLabel = "~120 нс"
            ),
            HardwareComponentSpec(
                id = "sw_crossbar",
                shortTitle = "Crossbar + MMU",
                fullTitle = "Неблокирующая матрица Crossbar & Shared Memory MMU",
                memoryChipLabel = "Shared SRAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.72f,
                y = 0.67f,
                roleRu = "Маршрутизирует кадр к целевому выходному конвейеру или выполняет аппаратную репликацию (Flood/Multicast) по вектору портов VLAN.",
                telemetryMetricRu = "Fabric BW: 1.6 Tbps • Buffer Free: 96%",
                latencyNsLabel = "~180 нс"
            ),
            HardwareComponentSpec(
                id = "sw_egress",
                shortTitle = "CoS / Tx PHY",
                fullTitle = "Выходные очереди 802.1p CoS, Tagging & Tx PHY Gi1/0/24",
                memoryChipLabel = "8x CoS VOQ",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.90f,
                y = 0.67f,
                roleRu = "Приоритизирует трафик по WRR/Strict Priority (VoIP/Control в Q7), снимает/добавляет 802.1Q VLAN тег и выдаёт кадр в линию.",
                telemetryMetricRu = "Q0..Q7 Tail Drops: 0 • Wire-Speed",
                latencyNsLabel = "~110 нс"
            )
        )

        val buses = listOf(
            HardwareBusSpec("sw_phy_in", "sw_parser", "XGMII"),
            HardwareBusSpec("sw_parser", "sw_cam", "L2 Key"),
            HardwareBusSpec("sw_cam", "sw_crossbar", "PortVec"),
            HardwareBusSpec("sw_crossbar", "sw_egress", "VOQ Tx"),
            HardwareBusSpec("sw_parser", "sw_copp", "Punt"),
            HardwareBusSpec("sw_copp", "sw_cpu", "CoPP"),
            HardwareBusSpec("sw_cpu", "sw_cam", "STP State"),
            HardwareBusSpec("sw_cpu", "sw_mgmt", "IPC")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "sw_unicast_fast",
                titleRu = "Known Unicast (Fast Path)",
                subtitleRu = "MAC назначения есть в CAM — мгновенный Cut-Through за ~540 нс без участия CPU",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        "Приём кадра на Gi1/0/1 (Cut-Through)",
                        "Трансивер SFP+ декодирует кадр 1518 байт и передаёт первые 64 байта заголовка в парсер ещё до окончания приёма всего кадра.",
                        "RX • 0x0800",
                        "Src aa:11:.. → Dst bb:22:.. (VLAN 10)",
                        "IP 10.10.1.5 → 10.10.1.20 (не разбирается в L2)",
                        PacketFlowOutcome.FAST_PATH,
                        40,
                        listOf("Gi1/0/1")
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        "Разбор 802.1Q и проверка PACL",
                        "Парсер проверяет, разрешён ли VLAN 10 на Gi1/0/1, применяет Ingress Port ACL и передаёт Src MAC aa:11 на обучение.",
                        "PARSE OK",
                        "VLAN 10 • Port Gi1/0/1 → MAC Learn",
                        "PACL: PERMIT ANY",
                        PacketFlowOutcome.FAST_PATH,
                        90,
                        listOf("aa:11")
                    ),
                    PacketStepState(
                        2, "sw_cam",
                        "Поиск в аппаратной CAM-таблице (HIT!)",
                        "Ассоциативная память CAM за один такт возвращает: (VLAN 10, bb:22:..) → порт Gi1/0/24 (STP: Forwarding).",
                        "CAM HIT",
                        "Match: bb:22:.. → Egress Gi1/0/24",
                        "TTL и IP-адреса не меняются",
                        PacketFlowOutcome.FAST_PATH,
                        120,
                        listOf("bb:22")
                    ),
                    PacketStepState(
                        3, "sw_crossbar",
                        "Передача через матрицу Crossbar",
                        "Неблокирующая матрица открывает канал от Gi1/0/1 к выходному буферу Gi1/0/24 без буферизации в CPU.",
                        "CROSSBAR",
                        "Fabric Path: Port 1 → Port 24",
                        "Детерминированная задержка 180 нс",
                        PacketFlowOutcome.FAST_PATH,
                        180,
                        listOf("bb:22")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        "CoS-планировщик и выдача в Gi1/0/24",
                        "Кадр проходит выходную очередь и уходит в линию с сохранением исходных MAC и IP.",
                        "TX 540ns",
                        "Src aa:11:.. → Dst bb:22:.. (Forwarded)",
                        "CPU Load: 0% на транзит",
                        PacketFlowOutcome.FAST_PATH,
                        110,
                        listOf("Gi1/0/24")
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Аппаратная CAM-таблица (MAC Address Table)",
                        columns = listOf("VLAN", "MAC Address", "Port", "Type/Age"),
                        rows = listOf(
                            HardwareTableRow(listOf("10", "aa:11:22:33:44:01", "Gi1/0/1", "Dynamic / 298s")),
                            HardwareTableRow(listOf("10", "bb:22:33:44:55:24", "Gi1/0/24", "Dynamic / 241s"), isHighlighted = true),
                            HardwareTableRow(listOf("20", "cc:33:44:55:66:08", "Po1 (Trunk)", "Dynamic / 180s"))
                        )
                    ),
                    HardwareTableSnapshot(
                        tableTitleRu = "STP Port State (IEEE 802.1w)",
                        columns = listOf("Port", "VLAN", "STP Role", "State"),
                        rows = listOf(
                            HardwareTableRow(listOf("Gi1/0/1", "10", "Designated", "Forwarding")),
                            HardwareTableRow(listOf("Gi1/0/24", "10", "Root/Trunk", "Forwarding"), isHighlighted = true),
                            HardwareTableRow(listOf("Gi1/0/23", "10", "Alternate", "Discarding"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок аппаратной памяти на схеме, который за один такт по паре (VLAN, Dst MAC) определяет целевой выходной порт:",
                checkTargetComponentId = "sw_cam",
                checkExplanationRu = "Именно блок CAM / STP Table (Hardware CAM) хранит привязку MAC-адресов к портам в пределах каждого VLAN и работает на скорости линии без CPU."
            ),
            PacketTraversalScenario(
                id = "sw_unknown_flood",
                titleRu = "Unknown Unicast Flood",
                subtitleRu = "Dst MAC отсутствует в CAM — репликация кадра во все Forwarding-порты VLAN",
                outcome = PacketFlowOutcome.FLOOD,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        "Приём кадра к новому хосту dd:99:..",
                        "Хост отправляет первый кадр серверу dd:99:.., запись о котором уже истекла из CAM (aging 300s).",
                        "RX NEW DST",
                        "Src aa:11:.. → Dst dd:99:.. (VLAN 10)",
                        "Триггер: Unknown Unicast",
                        PacketFlowOutcome.FLOOD,
                        40,
                        listOf("Gi1/0/1")
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        "MAC Learning + Storm Control Check",
                        "Парсер обновляет таймер Src MAC aa:11 в VLAN 10 и проверяет лимит Unknown Unicast Storm Control.",
                        "LEARN SRC",
                        "CAM Refresh: aa:11 → Gi1/0/1",
                        "Storm Control: ниже порога",
                        PacketFlowOutcome.FLOOD,
                        95,
                        listOf("aa:11")
                    ),
                    PacketStepState(
                        2, "sw_cam",
                        "CAM MISS — генерация вектора Flood",
                        "Запись dd:99 не найдена! CAM собирает битовую маску всех портов VLAN 10 в STP Forwarding, исключая входной Gi1/0/1 и заблокированные порты.",
                        "CAM MISS!",
                        "Flood Vector = VLAN 10 \\ {Gi1/0/1, BLK}",
                        "STP Discarding-порты защищают от шторма",
                        PacketFlowOutcome.FLOOD,
                        130,
                        listOf("MISS")
                    ),
                    PacketStepState(
                        3, "sw_crossbar",
                        "Репликация в матрице MMU",
                        "Матрица дублирует дескриптор кадра в буферы сразу всех активных портов VLAN 10 (Port 2..Port 24).",
                        "REPLICATE",
                        "MMU Multicast/Flood Copy Engine",
                        "При отсутствии STP здесь начинается петля!",
                        PacketFlowOutcome.FLOOD,
                        220,
                        listOf("Flood")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        "Выход в целевые порты VLAN 10",
                        "Когда dd:99 ответит, коммутатор запишет его MAC в CAM и перейдёт в точечный Unicast.",
                        "FLOOD TX",
                        "Отправлено во все Forwarding-порты VLAN 10",
                        "Дальше работает обычный Fast Path",
                        PacketFlowOutcome.FLOOD,
                        115
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Состояние поиска CAM (VLAN 10)",
                        columns = listOf("Target Key", "Lookup Result", "Action Vector"),
                        rows = listOf(
                            HardwareTableRow(listOf("(10, aa:11:22:33:44:01)", "SRC LEARN / REFRESH", "Port Gi1/0/1")),
                            HardwareTableRow(listOf("(10, dd:99:88:77:66:55)", "CAM MISS", "Flood to Forwarding Ports"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на узел внутренней коммутации, который физически тиражирует (реплицирует) неизвестный кадр в выходные буферы сразу многих портов:",
                checkTargetComponentId = "sw_crossbar",
                checkExplanationRu = "Матрица Crossbar + MMU (Shared Memory) выполняет аппаратную репликацию флуда/мультикаста сразу в несколько выходных портов."
            ),
            PacketTraversalScenario(
                id = "sw_stp_bpdu",
                titleRu = "STP BPDU → CPU Punt",
                subtitleRu = "Служебный кадр Spanning Tree перехватывается ASIC и идёт через CoPP в CPU",
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        "Приём BPDU на Gi1/0/1",
                        "Поступает кадр L2-multicast 01:80:C2:00:00:00 (STP Bridge Protocol Data Unit).",
                        "RX BPDU",
                        "Dst 01:80:C2:00:00:00 (IEEE 802.1w)",
                        "Служебный кадр Control Plane",
                        PacketFlowOutcome.CPU_PUNT,
                        40
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        "TCAM перехват BPDU → Punt",
                        "Правило Ingress TCAM распознаёт зарезервированный MAC STP: флудить его запрещено — кадр перенаправляется к интерфейсу CPU.",
                        "TRAP CPU",
                        "TCAM Hit: Bridge-Group MAC → PUNT",
                        "Обычный транзит не затрагивается",
                        PacketFlowOutcome.CPU_PUNT,
                        110
                    ),
                    PacketStepState(
                        2, "sw_copp",
                        "Фильтрация через CoPP Limiter",
                        "CoPP (Control Plane Policing) проверяет квоту pps для BPDU, защищая процессор от случайного/злонамеренного BPDU flood.",
                        "COPP OK",
                        "Class: L2-Control • Rate 12/2000 pps",
                        "CPU защищён от DoS",
                        PacketFlowOutcome.CPU_PUNT,
                        1200
                    ),
                    PacketStepState(
                        3, "sw_cpu",
                        "Пересчёт RSTP на процессоре",
                        "Демон RSTP сравнивает Root Bridge ID и Path Cost. Обнаружен резервный линк к Root!",
                        "CPU RSTP",
                        "Root Pri: 4096 • New Alternate Port",
                        "Slow-Path обработка ~380 мкс",
                        PacketFlowOutcome.CPU_PUNT,
                        380_000
                    ),
                    PacketStepState(
                        4, "sw_cam",
                        "Программирование STP Blocking в ASIC",
                        "CPU переводит порт Gi1/0/23 в состояние DISCARDING прямо в аппаратных регистрах ASIC.",
                        "PORT BLK",
                        "Gi1/0/23 → STP DISCARDING (Loop-Free)",
                        "Петля нейтрализована",
                        PacketFlowOutcome.CPU_PUNT,
                        140
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "CoPP (Control Plane Policing) Классы",
                        columns = listOf("Class", "Match Criteria", "Rate Limit", "Status"),
                        rows = listOf(
                            HardwareTableRow(listOf("copp-stp-lacp", "01:80:c2:00:00:00..02", "2000 pps", "Conforming (OK)"), isHighlighted = true),
                            HardwareTableRow(listOf("copp-arp", "EtherType 0x0806", "1500 pps", "Conforming (OK)"))
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок схемы, который защищает процессор коммутатора от перегрузки при лавине управляющих кадров (BPDU/ARP):",
                checkTargetComponentId = "sw_copp",
                checkExplanationRu = "CoPP Limiter (Control Plane Policing) стоит между ASIC и CPU и ограничивает частоту служебных пакетов."
            ),
            PacketTraversalScenario(
                id = "sw_acl_drop",
                titleRu = "VLAN / PACL Drop",
                subtitleRu = "Неразрешённый VLAN или Port ACL сбрасывает кадр ещё на входе в ASIC",
                outcome = PacketFlowOutcome.DROP,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        "Приём кадра с тегом VLAN 99",
                        "На access-порт Gi1/0/1 (разрешён только VLAN 10) приходит кадр с чужим тегом 802.1Q VLAN 99.",
                        "RX VID=99",
                        "802.1Q Tag VID=99 (Unauthorized)",
                        "Аномалия: попытка VLAN Hopping",
                        PacketFlowOutcome.DROP,
                        40
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        "Мгновенный DROP в Ingress Parser / PACL",
                        "Фильтр входного порта проверяет Allowed VLAN Membership. VLAN 99 не разрешён — кадр сбрасывается ДО CAM и Crossbar!",
                        "INGRESS DROP",
                        "Drop Reason: Port VLAN Membership",
                        "Счётчик rx_vlan_drops++ • Матрица чиста",
                        PacketFlowOutcome.DROP,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Счётчики сбросов Ingress ASIC",
                        columns = listOf("Interface", "Drop Counter", "Value", "Reason"),
                        rows = listOf(
                            HardwareTableRow(listOf("Gi1/0/1", "rx_vlan_drop", "142 pkts", "VID 99 not in port VLANs"), isAlert = true),
                            HardwareTableRow(listOf("Gi1/0/1", "pacl_deny", "0 pkts", "Clean"))
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок конвейера, который отбрасывает кадр с запрещённым тегом VLAN ещё до обращения к таблице MAC-адресов и матрице коммутации:",
                checkTargetComponentId = "sw_parser",
                checkExplanationRu = "Ingress Parser / PACL проверяет принадлежность VLAN и порт-ACL в начале конвейера ASIC, мгновенно сбрасывая нелегитимный кадр."
            ),
            PacketTraversalScenario(
                id = "sw_lacp_hash",
                titleRu = "LACP Port-Channel & Trunk Hash",
                subtitleRu = "Согласование 802.1AX LACPDU в CPU и аппаратное хэширование потоков по 2x10G в ASIC",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "sw_cpu",
                        "LACPDU 802.1AX согласовал Po1 (Active+Passive)",
                        "Демон LACP на Control Plane CPU обменялся LACPDU на 01:80:C2:00:00:02 и объединил Gi1/0/23 + Gi1/0/24 в логический транк Po1.",
                        "LACP UP",
                        "Port-Channel 1: Active Members = 2",
                        "Control Plane задаёт таблицу хэш-бакетов",
                        PacketFlowOutcome.CPU_PUNT,
                        380_000,
                        listOf("Po1")
                    ),
                    PacketStepState(
                        1, "sw_phy_in",
                        "Приём клиентского потока на Gi1/0/1",
                        "Входной интерфейс принимает TCP-кадр и передаёт первые 64B в парсер.",
                        "RX FLOW",
                        "Src aa:11 → Dst Po1-Server (VLAN 20)",
                        "10.20.1.5:50112 → 10.20.1.99:443",
                        PacketFlowOutcome.FAST_PATH,
                        40
                    ),
                    PacketStepState(
                        2, "sw_parser",
                        "Извлечение L2/L3/L4 ключей для LACP Hash",
                        "Парсер читает Src/Dst MAC и Src/Dst IP (согласно `port-channel load-balance src-dst-ip`), формируя 3-битный индекс бакета.",
                        "HASH KEY",
                        "Hash(10.20.1.5, 10.20.1.99) = Bucket #5",
                        "Один TCP-поток всегда идёт через 1 физический порт",
                        PacketFlowOutcome.FAST_PATH,
                        95
                    ),
                    PacketStepState(
                        3, "sw_cam",
                        "CAM разрешает Po1 → выбор Gi1/0/24",
                        "CAM указывает логический интерфейс Po1, а маска агрегатора по индексу #5 стабильно выбирает живой порт Gi1/0/24.",
                        "PO1 → G24",
                        "Logical Po1 → Member Gi1/0/24",
                        "При обрыве G23 ASIC исключит его за <10мс",
                        PacketFlowOutcome.FAST_PATH,
                        120,
                        listOf("Po1")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        "Передача без переупорядочивания (Out-of-Order)",
                        "Все кадры данной сессии покидают коммутатор через Gi1/0/24, сохраняя строгий порядок сегментов TCP.",
                        "TX LACP",
                        "Balanced on Gi1/0/24 (10G Member)",
                        "Пропускная способность одного потока ≤ 10G",
                        PacketFlowOutcome.FAST_PATH,
                        110
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Аппаратная таблица Port-Channel (Po1 Trunk Mask)",
                        columns = listOf("Po ID", "Active Members", "Hash Method", "Bucket #5 Target"),
                        rows = listOf(
                            HardwareTableRow(listOf("Po1", "Gi1/0/23, Gi1/0/24", "src-dst-ip", "Gi1/0/24 (Selected)"), isHighlighted = true),
                            HardwareTableRow(listOf("Po2", "Gi1/0/21 (Down)", "src-dst-mac", "Link Down / Removed"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок таблицы коммутации, который сопоставляет MAC назначения с логическим агрегатом Port-Channel и маской его физических портов:",
                checkTargetComponentId = "sw_cam",
                checkExplanationRu = "CAM хранит привязку к логическому Port-Channel (Po1) и индексной маске живых участников, распределяя кадры по хэшу без участия CPU."
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.SWITCH_L2,
            titleRu = "Архитектура L2 Коммутатора",
            chipsetNote = DeviceArchitectureType.SWITCH_L2.chipsetSummaryRu,
            throughputSpecRu = "1.6 Tbps Non-Blocking • ~540 нс Cut-Through",
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }

    private fun buildRouterL3Architecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "rtr_copp",
                shortTitle = "CoPP / Punt",
                fullTitle = "Control Plane Policing & Receive-ACL Queue",
                memoryChipLabel = "Punt Policer",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.27f,
                y = 0.22f,
                roleRu = "Фильтрует и ограничивает трафик в сторону CPU (BGP/OSPF, ARP, ICMP TTL-Exceeded), не пропуская DDoS на процессор.",
                telemetryMetricRu = "CoPP ICMP Limit: 500 pps • BGP Prio: High",
                latencyNsLabel = "~2 мкс"
            ),
            HardwareComponentSpec(
                id = "rtr_cpu",
                shortTitle = "CPU & RIB",
                fullTitle = "Routing Engine CPU: BGP / OSPF / RIB / ARP / ICMP",
                memoryChipLabel = "Control DRAM",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.56f,
                y = 0.22f,
                roleRu = "Поддерживает BGP/OSPF соседства, просчитывает Best Path в программной таблице RIB и отвечает на ARP/ICMP.",
                telemetryMetricRu = "RIB Prefixes: 940K (Full View) • BGP Estab",
                latencyNsLabel = "~450 мкс"
            ),
            HardwareComponentSpec(
                id = "rtr_rib_sync",
                shortTitle = "RIB → FIB Sync",
                fullTitle = "FIB Download Manager & Adjacency Compiler",
                memoryChipLabel = "DMA Sync",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.83f,
                y = 0.22f,
                roleRu = "Компилирует победившие маршруты из программного RIB и ARP-записи в быстрые аппаратные таблицы TCAM FIB + Adjacency.",
                telemetryMetricRu = "FIB Sync: 0 pending • Hardware Programmed",
                latencyNsLabel = "~150 мкс"
            ),
            HardwareComponentSpec(
                id = "rtr_phy_in",
                shortTitle = "Rx PHY / DMA",
                fullTitle = "Входной WAN/LAN интерфейс и Strip L2 Engine",
                memoryChipLabel = "NIC Rx Ring",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = "Проверяет Dst MAC (наш ли это роутер), проверяет FCS и снимает старый Ethernet-заголовок, оставляя чистый IP-пакет.",
                telemetryMetricRu = "Rx 40G • FCS Err: 0 • MTU: 1500",
                latencyNsLabel = "~120 нс"
            ),
            HardwareComponentSpec(
                id = "rtr_acl",
                shortTitle = "ACL / NAT / uRPF",
                fullTitle = "Ingress Policy: TCAM ACL, uRPF & Stateful NAT",
                memoryChipLabel = "TCAM Policy",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.31f,
                y = 0.67f,
                roleRu = "Проверяет входной ACL, anti-spoofing (uRPF), определяет пакеты 'For-Us' (TCP:179 BGP, OSPF) и выполняет NAT-трансляцию.",
                telemetryMetricRu = "uRPF: Loose • Conntrack: 42K flows",
                latencyNsLabel = "~220 нс"
            ),
            HardwareComponentSpec(
                id = "rtr_fib",
                shortTitle = "TCAM FIB / Adj",
                fullTitle = "CEF / FIB (Longest Prefix Match) & Adjacency Table",
                memoryChipLabel = "TCAM + SRAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.52f,
                y = 0.67f,
                roleRu = "За один цикл ищет самую длинную маску (LPM), проверяет TTL > 1 и берёт готовый Next-Hop MAC из Adjacency Table.",
                telemetryMetricRu = "LPM Lookup • Adjacency Cache Hit: 99.9%",
                latencyNsLabel = "~280 нс"
            ),
            HardwareComponentSpec(
                id = "rtr_rewrite",
                shortTitle = "TTL−1 & Rewrite",
                fullTitle = "TTL Decrement, Checksum & L2 Header Rewrite",
                memoryChipLabel = "Header ASIC",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.73f,
                y = 0.67f,
                roleRu = "Уменьшает IP TTL на 1, пересчитывает IPv4 Checksum и оборачивает IP-пакет в новый Ethernet-кадр к Next-Hop.",
                telemetryMetricRu = "IPv4 Checksum Recalc • Encap Ready",
                latencyNsLabel = "~140 нс"
            ),
            HardwareComponentSpec(
                id = "rtr_qos",
                shortTitle = "HQoS / Tx Ring",
                fullTitle = "Hierarchical QoS (Shaper/WRED) & Выходной интерфейс",
                memoryChipLabel = "Deep Buffer",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.91f,
                y = 0.67f,
                roleRu = "Управляет DSCP-очередями и глубокими буферами при переходе со 100G ядра на более узкий 10G WAN-линк.",
                telemetryMetricRu = "WRED Drop: 0 • Shaper 10Gbps",
                latencyNsLabel = "~190 нс"
            )
        )

        val buses = listOf(
            HardwareBusSpec("rtr_phy_in", "rtr_acl", "IP Pkt"),
            HardwareBusSpec("rtr_acl", "rtr_fib", "Lookup"),
            HardwareBusSpec("rtr_fib", "rtr_rewrite", "AdjPtr"),
            HardwareBusSpec("rtr_rewrite", "rtr_qos", "TxFrame"),
            HardwareBusSpec("rtr_acl", "rtr_copp", "For-Us"),
            HardwareBusSpec("rtr_fib", "rtr_copp", "Excep"),
            HardwareBusSpec("rtr_copp", "rtr_cpu", "CoPP"),
            HardwareBusSpec("rtr_cpu", "rtr_rib_sync", "BestPath"),
            HardwareBusSpec("rtr_rib_sync", "rtr_fib", "FIB Sync")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "rtr_cef_fast",
                titleRu = "CEF / FIB Fast Path",
                subtitleRu = "Аппаратная маршрутизация по Longest Prefix Match + Adjacency за ~0.95 мкс",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        "Приём кадра и снятие старого L2",
                        "Dst MAC = Router Gi0/0. Старый Ethernet-заголовок сбрасывается — в конвейер передаётся IP-пакет.",
                        "RX L3",
                        "Src Host-MAC → Dst Router-Gi0/0 (Stripped)",
                        "Src 10.1.0.10 → Dst 172.16.40.73 | TTL=64",
                        PacketFlowOutcome.FAST_PATH,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        "Проверка Ingress ACL и uRPF",
                        "ACL разрешает TCP/443, проверка обратного пути uRPF пройдена. Это транзитный пакет.",
                        "ACL PERMIT",
                        "Ожидает новый L2 кадр",
                        "172.16.40.73 (TCP:443) • uRPF OK",
                        PacketFlowOutcome.FAST_PATH,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        "Longest Prefix Match в TCAM FIB",
                        "Среди /24, /26 и /28 для 172.16.40.73 аппаратный TCAM выбирает самую длинную маску /28 → Next-Hop 10.0.0.3 (MAC de:ad:be:ef).",
                        "LPM /28",
                        "Adjacency Hit: MAC de:ad:be:ef:00:03",
                        "Match: 172.16.40.64/28 via 10.0.0.3",
                        PacketFlowOutcome.FAST_PATH,
                        280,
                        listOf("/28")
                    ),
                    PacketStepState(
                        3, "rtr_rewrite",
                        "TTL − 1, Checksum и новый L2-заголовок",
                        "ASIC уменьшает TTL 64 → 63, обновляет IPv4 Header Checksum и ставит Src MAC Gi0/1 → Dst MAC de:ad:be:ef:00:03.",
                        "TTL 64→63",
                        "New Src Gi0/1 → Dst de:ad:be:ef:00:03",
                        "10.1.0.10 → 172.16.40.73 | TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        140
                    ),
                    PacketStepState(
                        4, "rtr_qos",
                        "HQoS очередь и выдача в линию",
                        "Пакет уходит по DSCP AF41 без нагрузки на Control Plane CPU.",
                        "TX 950ns",
                        "Encapsulated Frame Sent",
                        "Fast Path Complete (~0.95 мкс)",
                        PacketFlowOutcome.FAST_PATH,
                        190
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "TCAM FIB — Longest Prefix Match (Dst: 172.16.40.73)",
                        columns = listOf("Prefix", "Next-Hop IP", "Out Intf", "Adjacency MAC"),
                        rows = listOf(
                            HardwareTableRow(listOf("0.0.0.0/0", "192.0.2.1", "Gi0/2", "aa:bb:cc:00:00:01")),
                            HardwareTableRow(listOf("172.16.40.0/24", "10.0.0.1", "Gi0/1", "11:22:33:44:55:01")),
                            HardwareTableRow(listOf("172.16.40.64/26", "10.0.0.2", "Gi0/1", "22:33:44:55:66:02")),
                            HardwareTableRow(listOf("172.16.40.64/28", "10.0.0.3", "Gi0/1", "de:ad:be:ef:00:03"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок схемы маршрутизатора, который декрементирует время жизни пакета, пересчитывает чексумму IPv4 и формирует новый канальный заголовок для следующего хопа:",
                checkTargetComponentId = "rtr_rewrite",
                checkExplanationRu = "Блок TTL−1 & Rewrite выполняет декремент TTL, пересчёт контрольной суммы IPv4 и перепись канальных MAC-адресов перед очередью Tx."
            ),
            PacketTraversalScenario(
                id = "rtr_arp_punt",
                titleRu = "ARP Incomplete → CPU Punt",
                subtitleRu = "Первый пакет к новому серверу вызывает ARP-запрос на CPU для заполнения Adjacency",
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        "Приём пакета в локальный сегмент",
                        "Поступает первый пакет к 192.168.50.88, записи о MAC которого ещё нет.",
                        "RX NEW",
                        "Dst Router-Gi0/0 (Stripped)",
                        "Dst 192.168.50.88 | TTL=64",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        "Прохождение ACL",
                        "Входная политика разрешает трафик в серверную подсеть.",
                        "ACL OK",
                        "Транзитный поток",
                        "Dst 192.168.50.88",
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        "FIB Hit, но Adjacency = Incomplete (Glean)!",
                        "Маршрут Connected 192.168.50.0/24 есть, но в Adjacency Table вместо MAC стоит статус Glean — ASIC не может собрать L2-кадр!",
                        "ADJ MISS",
                        "Next-Hop MAC = INCOMPLETE",
                        "Исключение → Punt на CPU",
                        PacketFlowOutcome.CPU_PUNT,
                        280
                    ),
                    PacketStepState(
                        3, "rtr_copp",
                        "Пропуск исключения через CoPP Punt",
                        "CoPP пропускает запрос Glean-ARP к процессору (в пределах ARP rate-limit).",
                        "PUNT ARP",
                        "Queue: arp-glean",
                        "Rate: 14 / 1500 pps",
                        PacketFlowOutcome.CPU_PUNT,
                        2000
                    ),
                    PacketStepState(
                        4, "rtr_cpu",
                        "CPU: ARP Request → Reply",
                        "Процессор отправляет Broadcast ARP Who-has 192.168.50.88 и получает MAC 44:55:66:77:88:99.",
                        "ARP CPU",
                        "Resolved: .88 = 44:55:66:77:88:99",
                        "Slow Path ~460 мкс",
                        PacketFlowOutcome.CPU_PUNT,
                        460_000
                    ),
                    PacketStepState(
                        5, "rtr_rib_sync",
                        "Компиляция Adjacency в ASIC FIB",
                        "RIB→FIB менеджер записывает готовый L2-заголовок 44:55:66:77:88:99 в аппаратную память.",
                        "ADJ SYNC",
                        "Adjacency Updated in Hardware",
                        "Дальнейшие пакеты пойдут без CPU!",
                        PacketFlowOutcome.FAST_PATH,
                        150_000
                    ),
                    PacketStepState(
                        6, "rtr_rewrite",
                        "Сборка кадра (TTL−1) и выдача",
                        "Теперь Rewrite подставляет 44:55:66:77:88:99 и отправляет пакет через HQoS.",
                        "TX OK",
                        "Src Gi0/2 → Dst 44:55:66:77:88:99",
                        "TTL=63 • Fast Path разблокирован",
                        PacketFlowOutcome.FAST_PATH,
                        140
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "ARP / Adjacency Table (Connected 192.168.50.0/24)",
                        columns = listOf("IP Address", "MAC / Status", "Interface", "Path"),
                        rows = listOf(
                            HardwareTableRow(listOf("192.168.50.10", "aa:cc:dd:11:22:33", "Gi0/2", "Fast Path (Valid)")),
                            HardwareTableRow(listOf("192.168.50.88", "INCOMPLETE → 44:55:66:77:88:99", "Gi0/2", "Glean → Resolved"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на аппаратный блок L3-поиска, в котором хранится таблица смежности (Adjacency) с целевыми MAC и фиксируется исключение Glean:",
                checkTargetComponentId = "rtr_fib",
                checkExplanationRu = "Блок TCAM FIB / Adj хранит как LPM-префиксы, так и таблицу смежности (Adjacency) с целевыми MAC-адресами."
            ),
            PacketTraversalScenario(
                id = "rtr_ttl_expired",
                titleRu = "TTL = 1 → ICMP Time Exceeded",
                subtitleRu = "Механика traceroute: исключение TTL=1 на Data Plane и генерация ответа CPU",
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        "Приём зонда traceroute с TTL = 1",
                        "Входящий UDP/ICMP пакет имеет критическое значение Time-To-Live = 1.",
                        "RX TTL=1",
                        "Src Probe → Dst Router-Gi0/0",
                        "TTL = 1",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        "Проверка ACL пройдена",
                        "Синтаксис IPv4 корректен, входной ACL пропускает пакет.",
                        "ACL OK",
                        "IPv4 Header Valid",
                        "TTL = 1 (перед декрементом)",
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        "Исключение TTL Expired in Transit!",
                        "При поиске маршрута ASIC видит TTL ≤ 1: отправлять с TTL=0 нельзя! Пакет снимается с Fast Path и идёт в Punt.",
                        "TTL EXC!",
                        "Exception: TTL Expired",
                        "В Rewrite транзитный пакет НЕ попадает",
                        PacketFlowOutcome.CPU_PUNT,
                        250
                    ),
                    PacketStepState(
                        3, "rtr_copp",
                        "CoPP Limiter на ответы ICMP",
                        "CoPP строго ограничивает скорость генерации ICMP Time Exceeded, поэтому traceroute на загруженном роутере может показывать `* * *` или высокий RTT, хотя транзит здоров!",
                        "COPP ICMP",
                        "Policer: ICMP-TTL 500 pps",
                        "При превышении CoPP ответ отбрасывается",
                        PacketFlowOutcome.CPU_PUNT,
                        2000
                    ),
                    PacketStepState(
                        4, "rtr_cpu",
                        "CPU формирует ICMP Type 11 Code 0",
                        "Процессор отправляет пакет Time Exceeded обратно источнику traceroute.",
                        "ICMP T11",
                        "Src Router-Gi0/0 → Dst Probe",
                        "ICMP Type 11 Code 0",
                        PacketFlowOutcome.CPU_PUNT,
                        420_000
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Exception & CoPP Statistics",
                        columns = listOf("Exception Type", "Trigger", "CoPP Limit", "Action"),
                        rows = listOf(
                            HardwareTableRow(listOf("TTL_EXPIRED", "IPv4 TTL <= 1", "500 pps", "Punt CPU -> ICMP T11"), isAlert = true),
                            HardwareTableRow(listOf("MTU_EXCEEDED", "DF=1 & Size > MTU", "500 pps", "Punt CPU -> ICMP T3 C4"))
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок схемы, из-за ограничения которого traceroute может показывать высокий пинг на хопе, не замедляя реальный транзитный трафик:",
                checkTargetComponentId = "rtr_copp",
                checkExplanationRu = "CoPP / Punt ограничивает именно поток исключений к CPU (включая ICMP Time Exceeded), никак не влияя на аппаратный Fast Path."
            ),
            PacketTraversalScenario(
                id = "rtr_bgp_update",
                titleRu = "BGP UPDATE → RIB → FIB",
                subtitleRu = "Маршрутное обновление от провайдера меняет аппаратные таблицы без перезагрузки",
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        "Приём BGP UPDATE (TCP/179)",
                        "Соседний провайдер AS3356 присылает TCP-сегмент на локальный IP роутера.",
                        "RX TCP:179",
                        "Src AS3356-Edge → Dst Router-WAN",
                        "Dst IP = Our Router | TCP Port 179",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        "Receive-ACL классифицирует пакет как For-Us",
                        "Пакет адресован самому маршрутизатору (TCP:179), проверяется TTL-Security (GTSM) и отправляется в Punt.",
                        "FOR-US",
                        "Matched Receive-ACL: BGP",
                        "GTSM TTL=255 Verified",
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_copp",
                        "Приоритетная очередь CoPP для BGP",
                        "Сеансовый трафик BGP/OSPF идёт с высоким приоритетом CoPP, чтобы не рвать пиринги под нагрузкой.",
                        "COPP HI",
                        "Queue: Control-Routing (Priority)",
                        "0 drops",
                        PacketFlowOutcome.CPU_PUNT,
                        1800
                    ),
                    PacketStepState(
                        3, "rtr_cpu",
                        "Обработка BGP Best Path и RPKI в RIB",
                        "Демон BGP на CPU проверяет RPKI ROA, сравнивает LocalPref/AS_PATH и обновляет программный RIB.",
                        "BGP RIB",
                        "RIB Table Updated",
                        "Best Path: 198.51.100.0/24 via AS50952",
                        PacketFlowOutcome.CPU_PUNT,
                        510_000
                    ),
                    PacketStepState(
                        4, "rtr_rib_sync",
                        "Скачивание маршрута из RIB в ASIC",
                        "Диспетчер FIB Download формирует новую запись LPM для Data Plane.",
                        "RIB→FIB",
                        "Hardware Update Prepared",
                        "Delta Push: +198.51.100.0/24",
                        PacketFlowOutcome.CPU_PUNT,
                        150_000
                    ),
                    PacketStepState(
                        5, "rtr_fib",
                        "Прошивка префикса в TCAM FIB",
                        "Новый маршрут активирован в кремнии! Дальнейший трафик на 198.51.100.0/24 летит через AS50952.",
                        "FIB LIVE",
                        "TCAM Updated in Real-Time",
                        "Data Plane не прерывался ни на миллисекунду",
                        PacketFlowOutcome.FAST_PATH,
                        280
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Синхронизация Control Plane (RIB) → Data Plane (FIB)",
                        columns = listOf("Prefix", "RIB Candidate Paths", "Winner (Best)", "FIB State"),
                        rows = listOf(
                            HardwareTableRow(listOf("198.51.100.0/24", "AS3356 (LP 100) vs AS50952 (LP 200)", "via AS50952", "Programmed in TCAM"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок схемы, который отвечает за трансляцию и загрузку победивших маршрутов из плоскости управления (CPU) вниз в таблицы ASIC:",
                checkTargetComponentId = "rtr_rib_sync",
                checkExplanationRu = "Модуль RIB → FIB Sync транслирует изменения таблиц маршрутизации и ARP из памяти CPU вниз в аппаратные таблицы TCAM/Adjacency."
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.ROUTER_L3,
            titleRu = "Архитектура L3 Маршрутизатора",
            chipsetNote = DeviceArchitectureType.ROUTER_L3.chipsetSummaryRu,
            throughputSpecRu = "Full BGP View TCAM • ~0.95 мкс Hardware CEF",
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }

    private fun buildMultilayerSwitchArchitecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "mls_copp",
                shortTitle = "CoPP / Telemetry",
                fullTitle = "CoPP Limiter & gNMI / INT Streaming Telemetry",
                memoryChipLabel = "Punt + gNMI",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.28f,
                y = 0.22f,
                roleRu = "Защищает Control Plane от перегрузок и экспортирует микро-события буферов (ECN/Drops) через gNMI.",
                telemetryMetricRu = "ECN Marks: 12/s • gNMI Active",
                latencyNsLabel = "~1.5 мкс"
            ),
            HardwareComponentSpec(
                id = "mls_cpu",
                shortTitle = "EVPN / OSPF CPU",
                fullTitle = "NOS Control Plane: BGP EVPN, OSPF, VRRP/Anycast GW",
                memoryChipLabel = "Linux / SONiC",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.56f,
                y = 0.22f,
                roleRu = "Обменивается маршрутами EVPN Type-2/5 и OSPF между Leaf и Spine; никогда не участвует в Inter-VLAN пересылке.",
                telemetryMetricRu = "EVPN Peers: 4/4 UP • Anycast GW OK",
                latencyNsLabel = "~320 мкс"
            ),
            HardwareComponentSpec(
                id = "mls_svi_mgr",
                shortTitle = "SVI & ECMP Sync",
                fullTitle = "Unified TCAM & ECMP Group Programmer",
                memoryChipLabel = "ASIC SDK",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.83f,
                y = 0.22f,
                roleRu = "Программирует Router-MAC для всех SVI и обновляет группы ECMP-бакетов при отказе аплинков Spine.",
                telemetryMetricRu = "ECMP Groups: 64 • BFD Failover <50ms",
                latencyNsLabel = "~120 мкс"
            ),
            HardwareComponentSpec(
                id = "mls_phy",
                shortTitle = "QSFP28 100G",
                fullTitle = "Входной порт 100G QSFP28 (Trunk / VXLAN / Routed)",
                memoryChipLabel = "100G SerDes",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = "Принимает кадры 802.1Q или VXLAN на скорости 100G без буферизации всего кадра (Cut-Through).",
                telemetryMetricRu = "100GbE FEC: RS-FEC • CRC Err: 0",
                latencyNsLabel = "~35 нс"
            ),
            HardwareComponentSpec(
                id = "mls_pipeline",
                shortTitle = "SVI / 5-Tuple",
                fullTitle = "Ingress Pipeline: My-MAC (SVI) Match & 5-Tuple Hash",
                memoryChipLabel = "Ingress ASIC",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.31f,
                y = 0.67f,
                roleRu = "Сравнивает Dst MAC с Router-MAC шлюза SVI: если совпало — переключает пакет в L3-маршрутизацию и вычисляет 5-tuple ECMP хеш.",
                telemetryMetricRu = "Mode: L3 SVI Route • Hash Seed: 0x7A21",
                latencyNsLabel = "~85 нс"
            ),
            HardwareComponentSpec(
                id = "mls_tcam",
                shortTitle = "Unified TCAM",
                fullTitle = "Объединённый TCAM: L2 CAM + L3 LPM FIB + ECMP Buckets",
                memoryChipLabel = "Unified TCAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.52f,
                y = 0.67f,
                roleRu = "Выполняет единый аппаратный поиск по L2/L3 и по модулю хеша выбирает конкретный Next-Hop из группы ECMP Spine.",
                telemetryMetricRu = "L3 Hit • ECMP Width: 4x100G",
                latencyNsLabel = "~140 нс"
            ),
            HardwareComponentSpec(
                id = "mls_fabric",
                shortTitle = "Fabric + Swap",
                fullTitle = "Crossbar Matrix + VLAN Swap & L2 Rewrite",
                memoryChipLabel = "Wire-Speed",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.73f,
                y = 0.67f,
                roleRu = "Декрементирует TTL, меняет тег VLAN (напр. 10 → 20) и переписывает MAC-адреса за один такт в кремнии.",
                telemetryMetricRu = "Tag Swap 10→20 • TTL−1",
                latencyNsLabel = "~160 нс"
            ),
            HardwareComponentSpec(
                id = "mls_tx",
                shortTitle = "Shared MMU/ECN",
                fullTitle = "Shared Buffer MMU (ECN / RoCE) & Egress QSFP28",
                memoryChipLabel = "Shared MMU",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.91f,
                y = 0.67f,
                roleRu = "Поглощает microbursts в общем буфере; при росте очереди проставляет ECN-бит вместо сброса пакетов.",
                telemetryMetricRu = "Shared Pool: 32MB • ECN Ready",
                latencyNsLabel = "~90 нс"
            )
        )

        val buses = listOf(
            HardwareBusSpec("mls_phy", "mls_pipeline", "100G"),
            HardwareBusSpec("mls_pipeline", "mls_tcam", "SVI+Hash"),
            HardwareBusSpec("mls_tcam", "mls_fabric", "ECMPIdx"),
            HardwareBusSpec("mls_fabric", "mls_tx", "TxBus"),
            HardwareBusSpec("mls_pipeline", "mls_copp", "Punt"),
            HardwareBusSpec("mls_copp", "mls_cpu", "CoPP"),
            HardwareBusSpec("mls_cpu", "mls_svi_mgr", "EVPN"),
            HardwareBusSpec("mls_svi_mgr", "mls_tcam", "TCAM Sync")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "mls_intervlan",
                titleRu = "Inter-VLAN Routing (SVI 10→20)",
                subtitleRu = "Маршрутизация между VLAN в кремнии за 510 нс без внешнего роутера",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        "Приём кадра из VLAN 10 на 100G порт",
                        "Хост 10.10.10.5 отправляет пакет своему шлюзу SVI Vlan10.",
                        "RX V10",
                        "Dst MAC = SVI Vlan10 | Tag 10",
                        "10.10.10.5 → 10.10.20.50 | TTL=64",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        "Совпадение Router-MAC (SVI 10 Match)",
                        "Парсер фиксирует: Dst MAC = локальный адрес шлюза SVI! Конвейер переключается с L2-бриджинга на L3-маршрутизацию.",
                        "MY-MAC!",
                        "Trigger: SVI Router-MAC Hit",
                        "Переход к L3 TCAM Lookup",
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        "Поиск 10.10.20.0/24 в Unified TCAM",
                        "TCAM находит SVI Vlan20 (Connected) и готовый Adjacency для 10.10.20.50 за один цикл.",
                        "L3 HIT",
                        "Target VLAN 20 • MAC srv20",
                        "Match: 10.10.20.0/24 (Direct SVI)",
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("VLAN 20")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        "Swap VLAN 10→20, TTL−1 и MAC Rewrite",
                        "В кремнии меняется VLAN тег 10 → 20, Src MAC меняется на MAC SVI-20, а IP TTL снижается до 63.",
                        "REWRITE",
                        "Src SVI-20 → Dst srv20 (VLAN 20)",
                        "10.10.10.5 → 10.10.20.50 | TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        "Выдача на Line-Rate 100G",
                        "Межсетевой переход завершён за ~510 нс. Control Plane CPU вообще не участвовал!",
                        "TX 510ns",
                        "Доставлен в VLAN 20",
                        "Wire-Speed Hardware Routing",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "SVI (Switched Virtual Interface) L3 Gateway Table",
                        columns = listOf("SVI", "Gateway IP", "Router-MAC", "VRF"),
                        rows = listOf(
                            HardwareTableRow(listOf("Vlan10", "10.10.10.1/24", "00:1c:73:00:00:10", "prod-vrf")),
                            HardwareTableRow(listOf("Vlan20", "10.10.20.1/24", "00:1c:73:00:00:20", "prod-vrf"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на входной блок конвейера, который при совпадении Dst MAC с адресом локального L3-шлюза переключает обработку из L2-моста в L3-маршрутизацию:",
                checkTargetComponentId = "mls_pipeline",
                checkExplanationRu = "Ingress Pipeline (SVI / 5-Tuple) детектирует Router-MAC интерфейса SVI, после чего кадр уходит в L3-ветку Unified TCAM."
            ),
            PacketTraversalScenario(
                id = "mls_ecmp_hash",
                titleRu = "5-Tuple ECMP Spine Hash",
                subtitleRu = "Равномерное распределение потоков по 4 Spine-аплинкам без перепутывания TCP",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        "Приём TCP-потока от стойки Leaf",
                        "Сервер 10.0.1.5 шлёт данные к 10.0.9.8:443 через Clos-фабрику.",
                        "RX FLOW",
                        "Src Host → Dst Leaf-SVI",
                        "10.0.1.5:51422 → 10.0.9.8:443 (TCP)",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        "Вычисление 5-Tuple Hash (Anti-Polarization)",
                        "ASIC берёт (Src IP, Dst IP, Proto=6, Src Port, Dst Port) и вычисляет CRC-хеш с уникальным seed уровня Leaf.",
                        "5-TUPLE",
                        "Hash Key = 0x9B42 (Bucket #2)",
                        "Одинаков для всех пакетов TCP-сессии",
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        "Выбор пути ECMP Bucket #2 → Spine-2",
                        "Unified TCAM возвращает группу из 4 Spine-аплинков; по хешу стабильно выбирается Spine-2 (out-of-order исключён!).",
                        "ECMP #2",
                        "Selected Uplink: Eth1/50 (Spine-2)",
                        "Все пакеты потока держатся одного Spine",
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("#2")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        "Rewrite L2 под Spine-2 и TTL−1",
                        "Перепись MAC под порт к Spine-2 и декремент TTL.",
                        "SPINE-2",
                        "Src Leaf-Eth1/50 → Dst Spine-2",
                        "TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        "Отправка 100G + контроль буфера ECN",
                        "При кратковременном microburst MMU проставит ECN-метку, сохранив поток без потерь и ретрансмитов.",
                        "TX 100G",
                        "Balanced via Spine-2",
                        "Line-Rate Fabric",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "ECMP Next-Hop Group (Prefix 10.0.9.0/24)",
                        columns = listOf("Bucket", "Next-Hop", "Egress Port", "Weight"),
                        rows = listOf(
                            HardwareTableRow(listOf("#0", "172.16.0.1", "Eth1/49 (Spine-1)", "25%")),
                            HardwareTableRow(listOf("#1", "172.16.0.3", "Eth1/51 (Spine-3)", "25%")),
                            HardwareTableRow(listOf("#2", "172.16.0.2", "Eth1/50 (Spine-2)", "25% (Active Flow)"), isHighlighted = true),
                            HardwareTableRow(listOf("#3", "172.16.0.4", "Eth1/52 (Spine-4)", "25%"))
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок схемы, который хранит ECMP-группу путей и по модулю хеша выбирает конкретный аплинк Spine:",
                checkTargetComponentId = "mls_tcam",
                checkExplanationRu = "Unified TCAM содержит маршруты LPM и таблицы ECMP-бакетов, мгновенно отдавая индекс выходного порта."
            ),
            PacketTraversalScenario(
                id = "mls_vxlan_encap",
                titleRu = "VXLAN VTEP ASIC Encapsulation",
                subtitleRu = "Аппаратная инкапсуляция L2-кадра в UDP/4789 поверх IP-фабрики (+50B overhead)",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        "Приём L2-кадра сервера из VLAN 10",
                        "Виртуальная машина шлёт обычный Ethernet-кадр 1500B (без VXLAN) на access-порт Leaf-коммутатора.",
                        "RX V10",
                        "Inner: Src VM-A → Dst VM-B (VLAN 10)",
                        "Inner IP: 10.10.10.5 → 10.10.10.99",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        "Сопоставление VLAN 10 → VNI 10010 и Inner Hash",
                        "Парсер маппит VLAN 10 в виртуальную сеть VNI 10010 и считает хэш внутреннего потока для внешнего UDP Source Port.",
                        "VNI 10010",
                        "Map VLAN 10 → VNI 10010",
                        "UDP SrcPort Hash = 51842 (для ECMP Spine)",
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        "EVPN Lookup: Dst VM-B живёт на VTEP 10.255.0.12",
                        "Unified TCAM (заполненный через BGP EVPN Type-2) возвращает адрес удалённого Leaf VTEP 10.255.0.12 и Spine-аплинк.",
                        "VTEP HIT",
                        "Remote MAC VM-B → VTEP 10.255.0.12",
                        "Underlay Next-Hop: Spine-1 (Eth1/49)",
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("10010")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        "Аппаратная инкапсуляция VXLAN (+50 байт)",
                        "Блок Rewrite за один цикл дописывает [Outer Eth + Outer IP(10.255.0.1→.12) + UDP(51842→4789) + VXLAN(I=1, VNI=10010)].",
                        "ENCAP +50B",
                        "Outer Eth/IP/UDP:4789/VXLAN + Inner Frame",
                        "Общий размер кадра вырос: 1514 → 1564 байт!",
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        "Проверка Jumbo MTU и отправка в Spine-фабрику",
                        "Выходной порт QSFP28 с MTU 9216 без фрагментации выпускает VXLAN-пакет. При MTU 1500 здесь произойдёт тихий дроп!",
                        "TX VXLAN",
                        "Wire-Speed VTEP Encap Complete",
                        "Underlay Jumbo MTU Verified (1564 <= 9216)",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "EVPN VXLAN Hardware Tunnel Table (NVE1)",
                        columns = listOf("VNI", "Inner Dst MAC", "Remote VTEP IP", "Encap / Underlay Port"),
                        rows = listOf(
                            HardwareTableRow(listOf("10010", "aa:bb:11:22:33:99", "10.255.0.12", "UDP 4789 → Eth1/49 (MTU 9216)"), isHighlighted = true),
                            HardwareTableRow(listOf("10020", "Broadcast BUM", "HER Flood List", "239.1.1.20 / Multicast"))
                        )
                    )
                ),
                checkQuestionRu = "Нажмите на блок конвейера MLS-коммутатора, который физически дописывает внешние заголовки IP + UDP:4789 + VXLAN (50 байт) поверх внутреннего Ethernet-кадра:",
                checkTargetComponentId = "mls_fabric",
                checkExplanationRu = "Модуль Fabric + Swap/Rewrite аппаратно добавляет внешний заголовок VXLAN (Encap) или снимает его на принимающем VTEP (Decap) на полной скорости линии."
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.MULTILAYER_SWITCH,
            titleRu = "Архитектура L3 Коммутатора (MLS)",
            chipsetNote = DeviceArchitectureType.MULTILAYER_SWITCH.chipsetSummaryRu,
            throughputSpecRu = "6.4 Tbps Spine/Leaf • Unified L2/L3 + ECN",
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }
}

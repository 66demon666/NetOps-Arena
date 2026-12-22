package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TracePrediction
import com.warfarellen.netops.arena.model.TraceStep

/** Built-in message-by-message protocol runs for the step debugger (states follow the RFC state machines). */
object ProtocolTraceBank {

    private fun st(vararg p: Pair<String, String>) = mapOf(*p)

    val traces: List<ProtocolTrace> = listOf(tcp(), dhcp(), ospf(), bgp())

    fun byId(id: String): ProtocolTrace? = traces.firstOrNull { it.id == id }

    private fun tcp(): ProtocolTrace {
        val c = "Client"; val s = "Server"
        return ProtocolTrace(
            id = "trace_tcp", titleRu = "TCP: рукопожатие и закрытие", rfcRef = "RFC 9293",
            summaryRu = "Три сегмента открывают соединение, четыре закрывают его. Следите за состояниями обеих сторон.",
            actors = listOf(c, s),
            initialStates = st(c to "CLOSED", s to "LISTEN"),
            steps = listOf(
                TraceStep(c, s, "SYN seq=1000", "Клиент открывает соединение: флаг SYN и начальный номер последовательности. Сервер в LISTEN принимает SYN и сразу отвечает SYN-ACK, поэтому переходит в SYN-RECEIVED.",
                    st(c to "SYN-SENT", s to "SYN-RECEIVED"), predict = TracePrediction(s, "В каком состоянии окажется сервер после получения SYN?", listOf("SYN-RECEIVED", "SYN-RCVD"))),
                TraceStep(s, c, "SYN, ACK seq=5000 ack=1001", "Сервер подтверждает SYN клиента (ack = seq+1) и присылает свой номер. Клиент получил подтверждение и сам отправит ACK.",
                    st(c to "ESTABLISHED", s to "SYN-RECEIVED"), predict = TracePrediction(c, "Какое состояние у клиента после SYN-ACK?", listOf("ESTABLISHED"))),
                TraceStep(c, s, "ACK seq=1001 ack=5001", "Последний ACK рукопожатия: сервер видит, что клиент получил его номер. Данные можно передавать в обе стороны.",
                    st(c to "ESTABLISHED", s to "ESTABLISHED"), predict = TracePrediction(s, "Что станет с состоянием сервера?", listOf("ESTABLISHED"))),
                TraceStep(c, s, "FIN, ACK", "Клиент закрывает свою сторону. Сервер получил FIN: его приложение ещё может досылать данные, поэтому состояние CLOSE-WAIT.",
                    st(c to "FIN-WAIT-1", s to "CLOSE-WAIT")),
                TraceStep(s, c, "ACK", "Сервер подтверждает FIN. Клиент ждёт, пока сервер закроет свою сторону.",
                    st(c to "FIN-WAIT-2", s to "CLOSE-WAIT"), predict = TracePrediction(c, "В каком состоянии клиент ждёт FIN от сервера?", listOf("FIN-WAIT-2"))),
                TraceStep(s, c, "FIN, ACK", "Сервер закрыл свою сторону. Клиент отвечает ACK и уходит в TIME-WAIT на 2×MSL, чтобы поздние дубликаты не попали в новое соединение.",
                    st(c to "TIME-WAIT", s to "LAST-ACK"), predict = TracePrediction(c, "Какое состояние держит клиент 2×MSL?", listOf("TIME-WAIT"))),
                TraceStep(c, s, "ACK", "Сервер получил последний ACK и закрылся. Клиент вернётся в CLOSED после таймера TIME-WAIT.",
                    st(c to "TIME-WAIT", s to "CLOSED"))
            ),
            faults = listOf(
                TraceFault(
                    "tcp_syn_drop", "SYN не доходит до сервера",
                    "Клиент шлёт SYN, ответа нет. На сервере tcpdump пуст, а клиент ретранслирует SYN через 1, 2 и 4 секунды.",
                    listOf(
                        TraceStep(c, s, "SYN seq=1000", "Первый SYN потерян по пути (например, ACL или фаервол).", st(c to "SYN-SENT"), lost = true),
                        TraceStep(c, s, "SYN seq=1000 (retransmit +1s)", "Ретрансляция с тем же seq, ответа нет.", st(c to "SYN-SENT"), lost = true),
                        TraceStep(c, s, "SYN seq=1000 (retransmit +2s)", "Интервал растёт экспоненциально, сервер по-прежнему ничего не видит.", st(c to "SYN-SENT"), lost = true)
                    ),
                    "В каком состоянии застрянет клиент?", listOf("SYN-SENT"),
                    "Клиент остаётся в SYN-SENT, пока не исчерпает ретрансляции. Раз сервер не видит SYN, ищите фильтрацию на пути (ACL, фаервол, routing), а не проблему сервера."
                ),
                TraceFault(
                    "tcp_ack_lost", "Последний ACK не доходит",
                    "Клиент уверен, что соединение открыто, а на сервере растёт число полуоткрытых соединений.",
                    listOf(
                        TraceStep(c, s, "SYN seq=1000", "SYN дошёл.", st(c to "SYN-SENT", s to "SYN-RECEIVED")),
                        TraceStep(s, c, "SYN, ACK seq=5000 ack=1001", "SYN-ACK дошёл, клиент считает соединение открытым.", st(c to "ESTABLISHED", s to "SYN-RECEIVED")),
                        TraceStep(c, s, "ACK seq=1001 ack=5001", "ACK потерян (асимметричный маршрут или фильтр).", st(c to "ESTABLISHED", s to "SYN-RECEIVED"), lost = true)
                    ),
                    "В каком состоянии застрянет сервер?", listOf("SYN-RECEIVED", "SYN-RCVD"),
                    "Сервер ждёт ACK в SYN-RECEIVED и повторяет SYN-ACK. Это же состояние накапливается при SYN-flood: проверьте путь клиент → сервер."
                )
            )
        )
    }

    private fun dhcp(): ProtocolTrace {
        val c = "Client"; val s = "Server"
        return ProtocolTrace(
            id = "trace_dhcp", titleRu = "DHCP: получение и продление адреса", rfcRef = "RFC 2131",
            summaryRu = "DORA (Discover, Offer, Request, Ack) и продление аренды на T1.",
            actors = listOf(c, s),
            initialStates = st(c to "INIT", s to "IDLE"),
            steps = listOf(
                TraceStep(c, s, "DHCPDISCOVER (broadcast 0.0.0.0 → 255.255.255.255)", "У клиента ещё нет адреса, поэтому он ищет серверы широковещанием.",
                    st(c to "SELECTING", s to "OFFERED")),
                TraceStep(s, c, "DHCPOFFER yiaddr=10.0.0.50 lease=8h", "Сервер резервирует адрес и предлагает его. Клиент собирает предложения.",
                    st(c to "SELECTING", s to "OFFERED")),
                TraceStep(c, s, "DHCPREQUEST (server-id, 10.0.0.50)", "Клиент выбирает одно предложение. Запрос идёт широковещанием, чтобы остальные серверы сняли резерв.",
                    st(c to "REQUESTING", s to "OFFERED"), predict = TracePrediction(c, "Какое состояние у клиента после выбора предложения?", listOf("REQUESTING"))),
                TraceStep(s, c, "DHCPACK 10.0.0.50 lease=8h", "Сервер подтверждает аренду. Клиент проверяет адрес (ARP probe) и настраивает интерфейс.",
                    st(c to "BOUND", s to "LEASED"), predict = TracePrediction(c, "В какое состояние переходит клиент после DHCPACK?", listOf("BOUND"))),
                TraceStep(c, s, "DHCPREQUEST (unicast) на T1 = 50% аренды", "На половине срока клиент пытается продлить аренду у того же сервера, уже без broadcast.",
                    st(c to "RENEWING", s to "LEASED"), predict = TracePrediction(c, "Как называется состояние продления на T1?", listOf("RENEWING"))),
                TraceStep(s, c, "DHCPACK lease=8h", "Аренда продлена, таймеры обнуляются.", st(c to "BOUND", s to "LEASED"))
            ),
            faults = listOf(
                TraceFault(
                    "dhcp_no_offer", "DISCOVER остаётся без ответа",
                    "Компьютер подключён, но интернета нет, в настройках адрес из странной подсети.",
                    listOf(
                        TraceStep(c, s, "DHCPDISCOVER", "Broadcast не проходит дальше VLAN (нет relay и сервера в сегменте).", st(c to "SELECTING"), lost = true),
                        TraceStep(c, s, "DHCPDISCOVER (+4s)", "Повтор, снова тишина.", st(c to "SELECTING"), lost = true),
                        TraceStep(c, s, "DHCPDISCOVER (+8s)", "Клиент сдаётся и назначит себе адрес сам.", st(c to "SELECTING"), lost = true)
                    ),
                    "Из какой сети клиент возьмёт адрес сам (APIPA)?", listOf("169.254.0.0/16", "169.254.0.0", "169.254"),
                    "Без ответа клиент назначает адрес из 169.254.0.0/16 (link-local). Причина: нет DHCP-сервера или ip helper-address на SVI, либо порт не в том VLAN."
                )
            )
        )
    }

    private fun ospf(): ProtocolTrace {
        val a = "R1"; val b = "R2"
        return ProtocolTrace(
            id = "trace_ospf", titleRu = "OSPF: формирование соседства", rfcRef = "RFC 2328, п. 10",
            summaryRu = "От первого Hello до Full: упрощённая схема для p2p-линка без DR/BDR.",
            actors = listOf(a, b),
            initialStates = st(a to "Down", b to "Down"),
            steps = listOf(
                TraceStep(a, b, "Hello (neighbors: нет)", "R1 шлёт Hello на 224.0.0.5. R2 видит нового соседа, но себя в списке соседей R1 нет.",
                    st(a to "Down", b to "Init"), predict = TracePrediction(b, "Какое состояние у R2 после первого Hello?", listOf("Init"))),
                TraceStep(b, a, "Hello (neighbors: R1)", "R2 включает R1 в список. R1 увидел свой Router ID в Hello: связь двусторонняя.",
                    st(a to "2-Way", b to "Init")),
                TraceStep(a, b, "Hello (neighbors: R2)", "Теперь и R2 видит себя в Hello от R1.",
                    st(a to "2-Way", b to "2-Way"), predict = TracePrediction(b, "В какое состояние переходит R2?", listOf("2-Way", "2Way"))),
                TraceStep(a, b, "DBD (I, M, MS) seq=100", "Выбирается master/slave для обмена описаниями баз. Обе стороны в ExStart.",
                    st(a to "ExStart", b to "ExStart"), predict = TracePrediction(a, "Как называется состояние выбора master/slave?", listOf("ExStart"))),
                TraceStep(b, a, "DBD (summary LSA headers)", "Стороны обмениваются заголовками LSA и сверяют, чего не хватает.",
                    st(a to "Exchange", b to "Exchange")),
                TraceStep(a, b, "LSR (запрос недостающих LSA)", "R1 запрашивает полные LSA, которых у него нет.",
                    st(a to "Loading", b to "Loading")),
                TraceStep(b, a, "LSU (LSA)", "R2 присылает запрошенные LSA, R1 добавляет их в LSDB.",
                    st(a to "Loading", b to "Loading")),
                TraceStep(a, b, "LSAck", "Список запросов пуст, базы синхронны: соседство полное.",
                    st(a to "Full", b to "Full"), predict = TracePrediction(a, "Итоговое состояние соседства?", listOf("Full")))
            ),
            faults = listOf(
                TraceFault(
                    "ospf_mtu", "Соседи не доходят до Full",
                    "show ip ospf neighbor показывает ExStart/Exchange, а Hello идут нормально.",
                    listOf(
                        TraceStep(a, b, "Hello", "Hello проходят в обе стороны.", st(a to "2-Way", b to "2-Way")),
                        TraceStep(a, b, "DBD (I, M, MS) MTU=1500", "R1 объявляет MTU 1500.", st(a to "ExStart", b to "ExStart")),
                        TraceStep(b, a, "DBD MTU=9000", "R2 игнорирует DBD: MTU интерфейсов не совпадают. Обмен повторяется.", st(a to "ExStart", b to "ExStart"), lost = true)
                    ),
                    "В каком состоянии зависнут соседи при разном MTU?", listOf("ExStart"),
                    "Hello маленькие и проходят, а DBD с большим MTU отбрасывается. Выровняйте MTU или включите ip ospf mtu-ignore (осознанно)."
                ),
                TraceFault(
                    "ospf_oneway", "Hello идут только в одну сторону",
                    "R2 видит R1, но R1 не видит R2.",
                    listOf(
                        TraceStep(a, b, "Hello", "R2 получает Hello от R1.", st(b to "Init")),
                        TraceStep(b, a, "Hello (neighbors: R1)", "Ответ R2 фильтруется (ACL на multicast 224.0.0.5).", st(b to "Init"), lost = true)
                    ),
                    "В каком состоянии останется R2?", listOf("Init"),
                    "Init означает: Hello от соседа получены, а свой Router ID в его Hello не увиден. Ищите фильтр или односторонний канал."
                )
            )
        )
    }

    private fun bgp(): ProtocolTrace {
        val a = "R1 (AS65001)"; val b = "R2 (AS65002)"
        return ProtocolTrace(
            id = "trace_bgp", titleRu = "BGP: установка сессии", rfcRef = "RFC 4271, п. 8",
            summaryRu = "TCP/179, обмен OPEN и KEEPALIVE, затем UPDATE.",
            actors = listOf(a, b),
            initialStates = st(a to "Idle", b to "Idle"),
            steps = listOf(
                TraceStep(a, b, "TCP SYN → :179 (3-way handshake)", "R1 запускает ConnectRetry и открывает TCP-сессию на порт 179. R2 ждёт входящее соединение.",
                    st(a to "Connect", b to "Active"), predict = TracePrediction(a, "В каком состоянии R1 открывает TCP-соединение?", listOf("Connect"))),
                TraceStep(a, b, "OPEN (AS65001, hold 90, ID 1.1.1.1)", "R1 отправил OPEN. R2 проверил параметры и ответит своим OPEN и KEEPALIVE.",
                    st(a to "OpenSent", b to "OpenConfirm"), predict = TracePrediction(b, "Какое состояние у R2 после принятия OPEN?", listOf("OpenConfirm"))),
                TraceStep(b, a, "OPEN (AS65002, hold 90, ID 2.2.2.2)", "R1 принял OPEN от R2 и отправил KEEPALIVE.",
                    st(a to "OpenConfirm", b to "OpenConfirm")),
                TraceStep(b, a, "KEEPALIVE", "Подтверждение от R2: R1 считает сессию поднятой.",
                    st(a to "Established", b to "OpenConfirm"), predict = TracePrediction(a, "Итоговое состояние R1?", listOf("Established"))),
                TraceStep(a, b, "KEEPALIVE", "R2 получил KEEPALIVE от R1 и тоже в Established.",
                    st(a to "Established", b to "Established")),
                TraceStep(a, b, "UPDATE (NLRI 10.0.0.0/24, AS_PATH 65001)", "Теперь можно обмениваться маршрутами.",
                    st(a to "Established", b to "Established"))
            ),
            faults = listOf(
                TraceFault(
                    "bgp_bad_as", "Сессия не поднимается: Bad Peer AS",
                    "Сессия то появляется, то пропадает, в логах NOTIFICATION.",
                    listOf(
                        TraceStep(a, b, "OPEN (AS65001)", "R2 ждёт от соседа AS 65010, а пришёл 65001.", st(a to "OpenSent", b to "OpenSent")),
                        TraceStep(b, a, "NOTIFICATION (OPEN Message Error / Bad Peer AS)", "R2 отклоняет OPEN и закрывает TCP.", st(a to "Idle", b to "Idle"))
                    ),
                    "В какое состояние уходит сессия после NOTIFICATION?", listOf("Idle"),
                    "После ошибки FSM возвращается в Idle и пробует снова с растущим таймером. Сверьте neighbor remote-as с реальным AS соседа."
                ),
                TraceFault(
                    "bgp_tcp179", "TCP/179 недоступен",
                    "Сессия застряла: соседа видно в ping, но Established нет.",
                    listOf(
                        TraceStep(a, b, "TCP SYN → :179", "SYN не получает ответа (ACL режет 179 или нет маршрута до update-source).", st(a to "Connect", b to "Active"), lost = true),
                        TraceStep(a, b, "TCP SYN → :179 (ConnectRetry)", "Повтор по таймеру ConnectRetry.", st(a to "Active", b to "Active"), lost = true)
                    ),
                    "Какое состояние показывает BGP, пока TCP не поднимается (между попытками)?", listOf("Active", "Connect"),
                    "Пока нет TCP, сессия чередует Connect и Active. Проверьте доступность порта 179 в обе стороны, update-source и ebgp-multihop."
                )
            )
        )
    }
}

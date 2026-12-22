package com.warfarellen.netops.arena.data.content.trace

import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceGuide
import com.warfarellen.netops.arena.model.TraceLink
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.model.TraceTimer

private const val A = "R1 (AS65001)"
private const val B = "R2 (AS65002)"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc4271"

/** eBGP between 10.0.12.1 and 10.0.12.2. R2 only listens (passive), which avoids the collision of two connections. */
internal fun bgpTrace() = ProtocolTrace(
    id = "trace_bgp", titleRu = "BGP: установка сессии", rfcRef = "RFC 4271, п. 8",
    summaryRu = "TCP на порт 179, обмен OPEN и KEEPALIVE, затем маршруты в UPDATE. R2 настроен пассивно и сам соединение не открывает.",
    actors = listOf(A, B),
    initialStates = mapOf(A to "Idle", B to "Idle"),
    steps = listOf(
        TraceStep(A, B, "TCP SYN → :179", "R1 открывает TCP-соединение, R2 ждёт входящее. Дальше идёт обычное рукопожатие TCP: BGP своей доставки не имеет и полагается на TCP.",
            mapOf(A to "Connect", B to "Active"),
            fields = listOf(
                TraceField("Dst port", "179", "Открыт только у стороны, которая принимает соединение. ACL должен разрешать 179 и как порт источника, и как порт назначения."),
                TraceField("IP", "10.0.12.1 → 10.0.12.2", "Адрес источника должен совпасть с neighbor в конфигурации соседа. Для loopback нужен update-source."),
                TraceField("TTL", "1", "Обычное значение для eBGP. Если сосед не на соседнем линке, нужен ebgp-multihop.")
            )),
        TraceStep(A, B, "OPEN (AS 65001, hold 90)", "TCP поднялся, обе стороны отправили OPEN. R2 проверил параметры R1, согласился и отправил KEEPALIVE.",
            mapOf(A to "OpenSent", B to "OpenConfirm"),
            fields = listOf(
                TraceField("My AS", "65001", "Сверяется с remote-as в конфигурации соседа. Для номеров больше 65535 здесь стоит 23456, а настоящий номер идёт в capability."),
                TraceField("Hold Time", "90 с", "Стороны возьмут меньшее из двух значений."),
                TraceField("BGP Identifier", "1.1.1.1", "Router ID. У соседей должен отличаться."),
                TraceField("Capabilities", "IPv4 unicast, route refresh, 4-byte AS", "Работает только то, что объявили обе стороны.")
            )),
        TraceStep(B, A, "OPEN (AS 65002, hold 90)", "R1 проверил OPEN соседа и отправил KEEPALIVE. Обе стороны ждут подтверждения.",
            mapOf(A to "OpenConfirm", B to "OpenConfirm"),
            fields = listOf(
                TraceField("My AS", "65002", "AS отличается от своей, значит сессия eBGP."),
                TraceField("Hold Time", "90 с", "Согласовано 90, значит KEEPALIVE каждые 30 секунд."),
                TraceField("BGP Identifier", "2.2.2.2", "При двух встречных соединениях остаётся то, которое открыл роутер с большим ID.")
            )),
        TraceStep(B, A, "KEEPALIVE", "Первый KEEPALIVE подтверждает OPEN. Для R1 сессия поднята.",
            mapOf(A to "Established", B to "OpenConfirm"),
            fields = listOf(
                TraceField("Length", "19 байт", "Один заголовок BGP: 16 байт marker, 2 байта длины, 1 байт типа."),
                TraceField("Type", "4", "1 = OPEN, 2 = UPDATE, 3 = NOTIFICATION, 4 = KEEPALIVE.")
            )),
        TraceStep(A, B, "KEEPALIVE", "R2 получил KEEPALIVE от R1. Сессия поднята с обеих сторон.",
            mapOf(A to "Established", B to "Established"),
            fields = listOf(TraceField("Type", "4", "Дальше такие сообщения не дают истечь Hold Timer."))),
        TraceStep(A, B, "UPDATE (10.0.0.0/24)", "R1 объявляет свою сеть. Сначала передаётся вся таблица, потом только изменения: периодических обновлений в BGP нет.",
            mapOf(A to "Established", B to "Established"),
            fields = listOf(
                TraceField("ORIGIN", "IGP", "Маршрут добавлен командой network."),
                TraceField("AS_PATH", "65001", "Каждая AS дописывает себя при передаче по eBGP. Свой номер в пути означает петлю, маршрут отбрасывается."),
                TraceField("NEXT_HOP", "10.0.12.1", "Если этот адрес недостижим, маршрут не станет лучшим. Частая беда iBGP."),
                TraceField("NLRI", "10.0.0.0/24", "Сеть, к которой относятся атрибуты.")
            ))
    ),
    faults = listOf(
        TraceFault(
            "bgp_tcp179", "TCP на порт 179 не проходит",
            "Сосед отвечает на ping, но сессия не поднимается.",
            listOf(
                TraceStep(A, B, "TCP SYN → :179", "ACL по пути отбрасывает SYN.", mapOf(A to "Connect"), lost = true),
                TraceStep(A, B, "TCP SYN → :179 (ConnectRetry)", "Истёк ConnectRetryTimer. R1 бросает старую попытку и начинает новую.", mapOf(A to "Connect"), lost = true)
            ),
            "До OPEN дело не доходит, поэтому AS и таймеры ни при чём. Проверяйте TCP: ACL на порт 179 в обе стороны, маршрут до соседа, update-source, ebgp-multihop, совпадение пароля TCP MD5. По RFC роутер ждёт в Connect, а Cisco IOS в это время обычно показывает Active или Idle. Active не значит «работает».",
            evidence = "R1# show ip bgp summary\nNeighbor   AS     Up/Down  State/PfxRcd\n10.0.12.2  65002  never    Active",
            initialStates = mapOf(B to "Active")
        ),
        TraceFault(
            "bgp_bad_as", "Не совпал номер AS",
            "Сессия раз за разом сбрасывается, в логах NOTIFICATION.",
            listOf(
                TraceStep(A, B, "OPEN (AS 65001)", "У R2 в конфигурации для этого соседа стоит remote-as 65010.", mapOf(A to "OpenSent", B to "OpenSent"),
                    fields = listOf(TraceField("My AS", "65001", "R2 ожидал 65010."))),
                TraceStep(B, A, "NOTIFICATION 2/2 (Bad Peer AS)", "R2 сообщает причину и закрывает TCP. Обе стороны начинают заново.", mapOf(A to "Idle", B to "Idle"),
                    fields = listOf(
                        TraceField("Error code", "2 (OPEN Message Error)", "Группа ошибки."),
                        TraceField("Error subcode", "2 (Bad Peer AS)", "Точная причина. Она же попадает в лог.")
                    ))
            ),
            "TCP работает, спор идёт о параметрах OPEN. NOTIFICATION всегда называет причину, поэтому начните с лога. Сверьте remote-as на одной стороне с router bgp на другой.",
            evidence = "%BGP-3-NOTIFICATION:\n  sent to neighbor 10.0.12.1 2/2\n  (peer in wrong AS) 2 bytes FDE9",
            initialStates = mapOf(A to "Connect", B to "Active")
        ),
        TraceFault(
            "bgp_hold", "Сессия падает через Hold Time",
            "Сессия поднимается, живёт полторы минуты и падает. И так по кругу.",
            listOf(
                TraceStep(B, A, "UPDATE (сегменты по 1460 байт)", "На пути MTU меньше 1500, а сообщения ICMP «нужна фрагментация» отфильтрованы. Полный сегмент не проходит.", mapOf(B to "Established"), lost = true),
                TraceStep(B, A, "UPDATE (повтор TCP)", "TCP повторяет тот же большой сегмент. KEEPALIVE стоят в очереди за ним: TCP отдаёт данные только по порядку.", mapOf(B to "Established"), lost = true),
                TraceStep(A, B, "NOTIFICATION 4/0 (Hold Timer Expired)", "R1 90 секунд не получал ни KEEPALIVE, ни UPDATE и закрывает сессию.", mapOf(A to "Idle", B to "Idle"),
                    fields = listOf(TraceField("Error code", "4 (Hold Timer Expired)", "Отправляет тот, кто перестал слышать соседа.")))
            ),
            "Маленькие OPEN и KEEPALIVE проходят, а первый большой UPDATE застревает. Проверьте путь: ping с размером 1472 и запретом фрагментации (df-bit). Исправьте MTU или уменьшите MSS. Та же ошибка 4/0 бывает при потерях на линке и перегруженном CPU соседа.",
            evidence = "%BGP-3-NOTIFICATION:\n  sent to neighbor 10.0.12.2 4/0\n  (hold time expired) 0 bytes\n%BGP-5-ADJCHANGE:\n  neighbor 10.0.12.2 Down\n  BGP Notification sent",
            initialStates = mapOf(A to "Established", B to "Established")
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("Idle", "Сессия не запущена или сброшена после ошибки. Входящие соединения отклоняются.", "Запуск → Connect, у пассивной стороны Active."),
            TraceState("Connect", "Роутер ждёт, пока установится его TCP-соединение.", "TCP поднялся → отправка OPEN и OpenSent."),
            TraceState("Active", "Роутер слушает порт 179 и ждёт TCP-соединение от соседа.", "TCP поднялся → OpenSent. Истёк ConnectRetry → Connect."),
            TraceState("OpenSent", "TCP есть, свой OPEN отправлен, ждём OPEN соседа.", "OPEN подошёл → KEEPALIVE и OpenConfirm. Не подошёл → NOTIFICATION и Idle."),
            TraceState("OpenConfirm", "Параметры приняты, ждём первый KEEPALIVE.", "KEEPALIVE → Established. NOTIFICATION → Idle."),
            TraceState("Established", "Сессия работает, идут UPDATE и KEEPALIVE. В show ip bgp summary вместо состояния стоит число префиксов.", "Ошибка, разрыв TCP или Hold Timer → Idle, маршруты соседа удаляются.")
        ),
        timers = listOf(
            TraceTimer("Hold Time", "90 с", "Нет ни KEEPALIVE, ни UPDATE: сессия сбрасывается. На Cisco IOS по умолчанию 180 с."),
            TraceTimer("Keepalive", "30 с", "Треть от Hold Time. На Cisco IOS по умолчанию 60 с."),
            TraceTimer("ConnectRetry", "120 с", "Сколько ждать до новой попытки TCP."),
            TraceTimer("MRAI", "30 с eBGP, 5 с iBGP", "Минимальная пауза между объявлениями одного префикса. Замедляет сходимость, но гасит всплески.")
        ),
        links = listOf(
            TraceLink("RFC 4271, 8.2.2: автомат состояний", "$RFC#section-8.2.2"),
            TraceLink("RFC 4271, 4.2: формат OPEN", "$RFC#section-4.2"),
            TraceLink("RFC 4271, 6: коды ошибок NOTIFICATION", "$RFC#section-6"),
            TraceLink("RFC 4271, 10: таймеры", "$RFC#section-10")
        ),
        topicId = "top_bgp_ops"
    )
)

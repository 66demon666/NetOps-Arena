package com.warfarellen.netops.arena.data.content.trace

import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceGuide
import com.warfarellen.netops.arena.model.TraceLink
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.model.TraceTimer

private const val C = "Client"
private const val S = "Server"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc9293"

/** Client 10.0.0.5 opens and closes a connection to 10.0.0.80:443; no data in between, to keep the numbers readable. */
internal fun tcpTrace() = ProtocolTrace(
    id = "trace_tcp", titleRu = "TCP: рукопожатие и закрытие", rfcRef = "RFC 9293",
    summaryRu = "Три сегмента открывают соединение, четыре закрывают его. Следите, как номера seq и ack связывают сегменты друг с другом.",
    actors = listOf(C, S),
    initialStates = mapOf(C to "CLOSED", S to "LISTEN"),
    steps = listOf(
        TraceStep(C, S, "SYN seq=1000", "Клиент открывает соединение и сообщает свой начальный номер (ISN). Сервер слушает порт, поэтому запоминает номер клиента, отвечает SYN-ACK и переходит в SYN-RECEIVED.",
            mapOf(C to "SYN-SENT", S to "SYN-RECEIVED"),
            fields = listOf(
                TraceField("Flags", "SYN", "Единственный сегмент соединения с SYN без ACK. По нему удобно искать попытки открытия в дампе."),
                TraceField("Seq", "1000", "В жизни ISN случайный. Wireshark по умолчанию показывает относительный номер 0."),
                TraceField("MSS", "1460", "Сколько байт данных сторона готова принять в сегменте: MTU 1500 минус 40 байт заголовков IP и TCP."),
                TraceField("Window scale", "7 (×128)", "Опция есть только в сегментах с SYN. Если её нет хотя бы у одной стороны, окно ограничено 65 535 байтами.")
            )),
        TraceStep(S, C, "SYN, ACK seq=5000 ack=1001", "Сервер подтверждает SYN клиента и присылает свой начальный номер. Клиент получил подтверждение своего SYN, поэтому для него соединение уже открыто.",
            mapOf(C to "ESTABLISHED", S to "SYN-RECEIVED"),
            fields = listOf(
                TraceField("Flags", "SYN, ACK", "Один сегмент делает два дела: подтверждает чужой SYN и передаёт свой."),
                TraceField("Seq", "5000", "Начальный номер сервера. Нумерация в каждую сторону своя."),
                TraceField("Ack", "1001", "«Жду байт 1001». SYN занимает один номер, хотя данных в нём нет."),
                TraceField("MSS", "1460", "Стороны не договариваются об общем MSS: каждая учитывает значение соседа при отправке.")
            )),
        TraceStep(C, S, "ACK seq=1001 ack=5001", "Последний сегмент рукопожатия. Теперь и сервер знает, что его номер дошёл. Этот ACK может сразу нести данные.",
            mapOf(C to "ESTABLISHED", S to "ESTABLISHED"),
            fields = listOf(
                TraceField("Flags", "ACK", "С этого момента ACK стоит в каждом сегменте."),
                TraceField("Seq", "1001", "Следующий номер после SYN. Чистый ACK номеров не расходует."),
                TraceField("Ack", "5001", "Подтверждён SYN сервера: 5000 + 1."),
                TraceField("Window", "502", "Реальное окно: 502 × 128 = 64 256 байт, если масштаб из SYN равен 7.")
            )),
        TraceStep(C, S, "FIN, ACK seq=1001 ack=5001", "Клиенту больше нечего отправлять. Сервер сразу подтвердит FIN, но его приложение ещё может досылать данные, поэтому у сервера CLOSE-WAIT.",
            mapOf(C to "FIN-WAIT-1", S to "CLOSE-WAIT"),
            fields = listOf(
                TraceField("Flags", "FIN, ACK", "FIN закрывает только одно направление: от клиента к серверу."),
                TraceField("Seq", "1001", "Данных не было, поэтому номер не изменился. FIN тоже занимает один номер."),
                TraceField("Ack", "5001", "От сервера ничего нового не пришло.")
            )),
        TraceStep(S, C, "ACK seq=5001 ack=1002", "Сервер подтвердил FIN. Соединение закрыто наполовину: клиент ждёт, пока сервер закроет свою сторону.",
            mapOf(C to "FIN-WAIT-2", S to "CLOSE-WAIT"),
            fields = listOf(
                TraceField("Flags", "ACK", "Часто этот ACK склеивается с FIN сервера, и закрытие занимает три сегмента."),
                TraceField("Ack", "1002", "Подтверждён FIN клиента: 1001 + 1.")
            )),
        TraceStep(S, C, "FIN, ACK seq=5001 ack=1002", "Приложение на сервере вызвало close(). Клиент отвечает ACK и ждёт 2×MSL в TIME-WAIT, чтобы повторить ACK при потере и не спутать поздние дубликаты с новым соединением.",
            mapOf(C to "TIME-WAIT", S to "LAST-ACK"),
            fields = listOf(
                TraceField("Flags", "FIN, ACK", "Закрывается второе направление."),
                TraceField("Seq", "5001", "Сервер тоже не передавал данных."),
                TraceField("Ack", "1002", "Повторяет последнее подтверждение.")
            )),
        TraceStep(C, S, "ACK seq=1002 ack=5002", "Сервер получил последний ACK и освободил соединение. Клиент перейдёт в CLOSED по таймеру TIME-WAIT.",
            mapOf(C to "TIME-WAIT", S to "CLOSED"),
            fields = listOf(
                TraceField("Seq", "1002", "FIN клиента занял номер 1001."),
                TraceField("Ack", "5002", "Подтверждён FIN сервера: 5001 + 1. Если этот ACK потеряется, сервер повторит FIN.")
            ))
    ),
    faults = listOf(
        TraceFault(
            "tcp_syn_drop", "SYN не доходит до сервера",
            "Клиент шлёт SYN, ответа нет. На сервере tcpdump пуст.",
            listOf(
                TraceStep(C, S, "SYN seq=1000", "Первый SYN отброшен по пути, например ACL или фаерволом.", mapOf(C to "SYN-SENT"), lost = true),
                TraceStep(C, S, "SYN seq=1000 (повтор через 1 с)", "Сработал таймер повтора. Номер тот же: это тот же сегмент.", mapOf(C to "SYN-SENT"), lost = true),
                TraceStep(C, S, "SYN seq=1000 (ещё через 2 с)", "Интервал удваивается. Сервер по-прежнему ничего не видит.", mapOf(C to "SYN-SENT"), lost = true)
            ),
            "Клиент остаётся в SYN-SENT, пока не закончатся повторы, и приложение получает timeout. Раз сервер не видит SYN, причина на пути: ACL, фаервол или маршрут. Идите дампом от клиента к серверу и ищите узел, после которого SYN исчезает.",
            evidence = "$ ss -tn state syn-sent\nLocal Address:Port  Peer Address:Port\n10.0.0.5:51514      10.0.0.80:443"
        ),
        TraceFault(
            "tcp_refused", "Порт закрыт: сервер отвечает RST",
            "Приложение сразу пишет Connection refused.",
            listOf(
                TraceStep(C, S, "SYN seq=1000", "SYN дошёл, но порт 443 никто не слушает.", mapOf(C to "SYN-SENT")),
                TraceStep(S, C, "RST, ACK seq=0 ack=1001", "Хост отвечает сбросом. Клиент проверяет ack, понимает, что RST относится к его SYN, и закрывает попытку без повторов.", mapOf(C to "CLOSED"),
                    fields = listOf(
                        TraceField("Flags", "RST, ACK", "RST означает: такого соединения или порта у меня нет."),
                        TraceField("Ack", "1001", "По этому номеру клиент отличает настоящий ответ от чужого RST.")
                    ))
            ),
            "Мгновенный отказ говорит, что сеть работает: до хоста дошёл SYN и вернулся ответ. Проверьте, запущен ли сервис и на каком адресе он слушает (ss -ltn). Частая причина: сервис слушает только 127.0.0.1. Фаервол с действием reject тоже может прислать RST.",
            evidence = "10.0.0.5.51514 > 10.0.0.80.443:\n  Flags [S], seq 1000, win 64240\n10.0.0.80.443 > 10.0.0.5.51514:\n  Flags [R.], seq 0, ack 1001, win 0",
            initialStates = mapOf(S to "CLOSED")
        ),
        TraceFault(
            "tcp_ack_lost", "Последний ACK не доходит",
            "Клиент уверен, что соединение открыто, а на сервере растёт число полуоткрытых соединений.",
            listOf(
                TraceStep(C, S, "SYN seq=1000", "SYN дошёл.", mapOf(C to "SYN-SENT", S to "SYN-RECEIVED")),
                TraceStep(S, C, "SYN, ACK seq=5000 ack=1001", "SYN-ACK дошёл, клиент считает соединение открытым.", mapOf(C to "ESTABLISHED", S to "SYN-RECEIVED")),
                TraceStep(C, S, "ACK seq=1001 ack=5001", "ACK потерян: дальше по этому пути сегменты клиента не проходят.", mapOf(C to "ESTABLISHED"), lost = true),
                TraceStep(S, C, "SYN, ACK seq=5000 ack=1001 (повтор)", "Сервер не дождался ACK и повторяет SYN-ACK. Клиент ответит ещё одним ACK, но и он потеряется.", mapOf(S to "SYN-RECEIVED"))
            ),
            "Сервер ждёт в SYN-RECEIVED и повторяет SYN-ACK. Одиночная потеря безвредна: первый же сегмент с данными тоже несёт ACK. Если сегменты клиента теряются постоянно, ищите stateful-фаервол, который видит только одно направление (асимметричный маршрут). Много таких записей с разных адресов похоже на SYN flood.",
            evidence = "$ ss -tn state syn-recv\nLocal Address:Port  Peer Address:Port\n10.0.0.80:443       10.0.0.5:51514"
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("CLOSED", "Соединения нет.", "Приложение вызывает connect() или listen()."),
            TraceState("LISTEN", "Сервер ждёт SYN от любого клиента.", "Пришёл SYN: отправка SYN-ACK и переход в SYN-RECEIVED."),
            TraceState("SYN-SENT", "Клиент отправил SYN и ждёт ответ.", "SYN-ACK ведёт в ESTABLISHED, RST или конец повторов ведёт в CLOSED."),
            TraceState("SYN-RECEIVED", "Сервер ответил SYN-ACK и ждёт последний ACK. В Linux видно как SYN-RECV.", "ACK ведёт в ESTABLISHED."),
            TraceState("ESTABLISHED", "Соединение открыто, данные идут в обе стороны.", "Свой close() ведёт в FIN-WAIT-1, чужой FIN ведёт в CLOSE-WAIT."),
            TraceState("FIN-WAIT-1", "Сторона отправила FIN и ждёт его подтверждения.", "ACK ведёт в FIN-WAIT-2. Встречный FIN раньше ACK ведёт в CLOSING."),
            TraceState("FIN-WAIT-2", "Свой FIN подтверждён, ждём FIN соседа. Данные от него ещё принимаются.", "FIN соседа ведёт в TIME-WAIT."),
            TraceState("CLOSE-WAIT", "Сосед закрыл свою сторону, а наше приложение ещё нет.", "close() ведёт в LAST-ACK. Если таких соединений всё больше, приложение забывает закрывать сокеты: таймера выхода у этого состояния нет."),
            TraceState("CLOSING", "Обе стороны закрылись одновременно: чужой FIN получен, свой ещё не подтверждён.", "ACK ведёт в TIME-WAIT."),
            TraceState("LAST-ACK", "Сторона, закрывшаяся второй, ждёт подтверждения своего FIN.", "ACK ведёт в CLOSED."),
            TraceState("TIME-WAIT", "Закрывшийся первым ждёт, пока старые сегменты исчезнут из сети. Это нормальное состояние, а не утечка.", "Через 2×MSL переход в CLOSED.")
        ),
        timers = listOf(
            TraceTimer("RTO (повтор)", "1 с в начале", "Нет подтверждения: сегмент отправляется снова, а интервал удваивается. После измерения RTT значение пересчитывается (RFC 6298)."),
            TraceTimer("Повторы SYN", "6 в Linux", "tcp_syn_retries. Приложение получает ошибку примерно через две минуты."),
            TraceTimer("TIME-WAIT", "2×MSL", "По RFC MSL равен 2 минутам. В Linux состояние длится 60 с."),
            TraceTimer("Keepalive", "2 часа", "По умолчанию выключен, включает приложение. Фаерволы часто забывают тихое соединение раньше.")
        ),
        links = listOf(
            TraceLink("RFC 9293, 3.3.2: автомат состояний", "$RFC#section-3.3.2"),
            TraceLink("RFC 9293, 3.5: установка соединения", "$RFC#section-3.5"),
            TraceLink("RFC 9293, 3.6: закрытие соединения", "$RFC#section-3.6"),
            TraceLink("RFC 6298: таймер повторной передачи", "https://www.rfc-editor.org/rfc/rfc6298")
        ),
        topicId = "top_dns_tcp"
    )
)

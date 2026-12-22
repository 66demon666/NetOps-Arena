package com.warfarellen.netops.arena.data.content.trace

import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceGuide
import com.warfarellen.netops.arena.model.TraceLink
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.model.TraceTimer

private const val A = "R1"
private const val B = "R2"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc2328"

/** Point-to-point link 10.0.12.0/30; R1 is 1.1.1.1, R2 is 2.2.2.2, so R2 becomes master. Links to RFC 2328 use page anchors: it has none for sections. */
internal fun ospfTrace() = ProtocolTrace(
    id = "trace_ospf", titleRu = "OSPF: формирование соседства", rfcRef = "RFC 2328, п. 10",
    summaryRu = "От первого Hello до Full на линке точка-точка. Router ID: R1 = 1.1.1.1, R2 = 2.2.2.2. Состояние под роутером показывает, как он видит соседа.",
    actors = listOf(A, B),
    initialStates = mapOf(A to "Down", B to "Down"),
    steps = listOf(
        TraceStep(A, B, "Hello (соседей нет)", "R1 шлёт Hello на 224.0.0.5. R2 узнал о соседе, но себя в его списке не нашёл: слышит ли R1 его, неизвестно.",
            mapOf(A to "Down", B to "Init"),
            fields = listOf(
                TraceField("Router ID", "1.1.1.1", "Одинаковый ID у двух роутеров не даёт поднять соседство."),
                TraceField("Area ID", "0.0.0.0", "Должна совпасть у обеих сторон."),
                TraceField("Hello / Dead", "10 / 40 с", "Должны совпасть, иначе Hello отбрасывается."),
                TraceField("Neighbor", "пусто", "Список Router ID, чьи Hello слышит отправитель.")
            )),
        TraceStep(B, A, "Hello (вижу 1.1.1.1)", "R1 нашёл себя в списке, значит связь двусторонняя. На линке точка-точка он сразу переходит дальше, в ExStart; здесь 2-Way показан отдельным шагом.",
            mapOf(A to "2-Way", B to "Init"),
            fields = listOf(
                TraceField("Router ID", "2.2.2.2", "Больше, чем у R1. Это решит, кто станет master."),
                TraceField("Neighbor", "1.1.1.1", "R2 слышит R1.")
            )),
        TraceStep(A, B, "Hello (вижу 2.2.2.2)", "Теперь и R2 уверен, что связь двусторонняя.",
            mapOf(A to "2-Way", B to "2-Way"),
            fields = listOf(TraceField("Neighbor", "2.2.2.2", "R1 слышит R2."))),
        TraceStep(A, B, "DBD (I, M, MS) seq=100", "Каждый сначала объявляет себя master. R2 видит, что ID соседа меньше его собственного, и не уступает.",
            mapOf(A to "ExStart", B to "ExStart"),
            fields = listOf(
                TraceField("Interface MTU", "1500", "Если MTU соседа больше своего, DBD отбрасывается."),
                TraceField("I, M, MS", "1, 1, 1", "Первый пакет, будет продолжение, считаю себя master."),
                TraceField("DD sequence", "100", "Предложение R1. Останется номер того, кто станет master."),
                TraceField("LSA headers", "нет", "Первый DBD всегда пустой.")
            )),
        TraceStep(B, A, "DBD (I, M, MS) seq=500", "R1 видит больший Router ID и соглашается быть slave: берёт номер соседа. Для него переговоры закончены.",
            mapOf(A to "Exchange", B to "ExStart"),
            fields = listOf(
                TraceField("Router ID", "2.2.2.2", "Master становится роутер с большим ID. К роли DR это не относится."),
                TraceField("DD sequence", "500", "С этого номера пойдёт обмен.")
            )),
        TraceStep(A, B, "DBD seq=500 (заголовки LSA)", "R1 отвечает номером master и описывает свою базу. Для R2 это подтверждение роли, и он тоже переходит в Exchange.",
            mapOf(A to "Exchange", B to "Exchange"),
            fields = listOf(
                TraceField("I, M, MS", "0, 0, 0", "Не первый, последний у меня, я slave."),
                TraceField("DD sequence", "500", "Slave повторяет номер master и так подтверждает его пакет."),
                TraceField("LSA headers", "1.1.1.1, seq 0x80000004", "Только заголовки: по ним сосед решит, что ему нужно.")
            )),
        TraceStep(B, A, "DBD (MS) seq=501 (заголовки LSA)", "R2 описывает свою базу. R1 подтверждает и заканчивает обмен. У соседа есть LSA, которых у R1 нет, поэтому дальше Loading.",
            mapOf(A to "Loading", B to "Exchange"),
            fields = listOf(
                TraceField("I, M, MS", "0, 0, 1", "Продолжения не будет, отправитель master."),
                TraceField("DD sequence", "501", "Номер увеличивает только master.")
            )),
        TraceStep(A, B, "DBD seq=501 (пустой)", "Подтверждение последнего DBD. У R2 тоже закончился обмен, и ему тоже нужны чужие LSA.",
            mapOf(A to "Loading", B to "Loading"),
            fields = listOf(TraceField("DD sequence", "501", "Повтор номера master работает как подтверждение."))),
        TraceStep(A, B, "LSR (нужна LSA 2.2.2.2)", "R1 просит полные версии LSA, которые увидел в заголовках. R2 отправляет такой же запрос навстречу.",
            mapOf(A to "Loading", B to "Loading"),
            fields = listOf(
                TraceField("LS type", "1 (Router-LSA)", "Описание роутера и его линков."),
                TraceField("Link State ID", "2.2.2.2", "Какую именно LSA прислать."),
                TraceField("Advertising Router", "2.2.2.2", "Кто её создал.")
            )),
        TraceStep(B, A, "LSU (LSA 2.2.2.2)", "R1 получил всё, что просил. Список запросов пуст: Full.",
            mapOf(A to "Full", B to "Loading"),
            fields = listOf(
                TraceField("LS age", "1 с", "Возраст растёт до 3600 с, после чего LSA удаляется."),
                TraceField("LS sequence", "0x80000007", "Больше номер, свежее LSA."),
                TraceField("Links", "10.0.12.0/30, cost 1", "Из этого SPF построит путь.")
            )),
        TraceStep(A, B, "LSU (LSA 1.1.1.1)", "Ответ на запрос R2. Обе базы совпали, можно считать маршруты.",
            mapOf(A to "Full", B to "Full"),
            fields = listOf(TraceField("LS sequence", "0x80000004", "Тот же номер, что был в заголовке."))),
        TraceStep(B, A, "LSAck", "Каждую LSA нужно подтвердить, иначе её пришлют снова через 5 секунд. Состояние соседства это не меняет.",
            mapOf(A to "Full", B to "Full"),
            fields = listOf(TraceField("LSA headers", "1.1.1.1, seq 0x80000004", "Подтверждается конкретная версия LSA.")))
    ),
    faults = listOf(
        TraceFault(
            "ospf_mtu", "Разный MTU: застряли в ExStart",
            "Hello идут, ping работает, но соседство не доходит до Full.",
            listOf(
                TraceStep(A, B, "DBD (I, M, MS) MTU=1500", "R2 принимает пакет: 1500 меньше его MTU. Уступать роль он не должен и ждёт ответа на свой DBD.", mapOf(A to "ExStart", B to "ExStart")),
                TraceStep(B, A, "DBD (I, M, MS) MTU=9000", "R1 отбрасывает пакет: сосед может прислать больше, чем R1 способен принять.", mapOf(B to "ExStart"), lost = true,
                    fields = listOf(TraceField("Interface MTU", "9000", "На интерфейсе R1 стоит 1500."))),
                TraceStep(A, B, "DBD (I, M, MS) MTU=1500 (повтор)", "Каждые 5 секунд обе стороны повторяют одно и то же.", mapOf(A to "ExStart", B to "ExStart"))
            ),
            "Hello маленькие и MTU не несут, поэтому проходят. Дальше DBD с большим MTU отбрасывается, и роли не распределяются. Сделайте MTU одинаковым на обеих сторонах. Команда ip ospf mtu-ignore убирает только проверку: большие LSU всё равно могут теряться. Если больший MTU стоит у роутера с меньшим ID, у него будет видно Exchange, а у соседа ExStart.",
            evidence = "R1# show ip ospf neighbor\nNeighbor ID  State       Interface\n2.2.2.2      EXSTART/ -  Gi0/0\n\nR1# debug ip ospf adj\nNbr 2.2.2.2 has larger interface MTU",
            initialStates = mapOf(A to "2-Way", B to "2-Way")
        ),
        TraceFault(
            "ospf_oneway", "Hello идут только в одну сторону",
            "R2 видит R1, но R1 не видит R2.",
            listOf(
                TraceStep(A, B, "Hello (соседей нет)", "R2 получает Hello от R1.", mapOf(B to "Init")),
                TraceStep(B, A, "Hello (вижу 1.1.1.1)", "На R1 входящий ACL не пропускает OSPF.", mapOf(B to "Init"), lost = true),
                TraceStep(A, B, "Hello (соседей нет)", "R1 так и не услышал R2, поэтому список соседей пуст, и R2 остаётся в Init.", mapOf(B to "Init"))
            ),
            "Init читается так: я слышу соседа, но он меня нет. Проблема на пути к другому роутеру, а не к этому. На R1 проверьте входящий ACL (протокол IP 89, адрес 224.0.0.5), аутентификацию и доставку multicast.",
            evidence = "R2# show ip ospf neighbor\nNeighbor ID  State    Interface\n1.1.1.1      INIT/ -  Gi0/0\n\nR1# show ip ospf neighbor\n(пусто)"
        ),
        TraceFault(
            "ospf_timers", "Не совпали таймеры Hello",
            "Линк поднят, но соседа нет в списке ни на одной стороне.",
            listOf(
                TraceStep(A, B, "Hello (Hello 30, Dead 120)", "R2 сравнил таймеры со своими и отбросил пакет.", mapOf(A to "Down"), lost = true,
                    fields = listOf(TraceField("Hello / Dead", "30 / 120 с", "У R2 настроено 10 / 40."))),
                TraceStep(B, A, "Hello (Hello 10, Dead 40)", "R1 делает то же самое.", mapOf(B to "Down"), lost = true)
            ),
            "Пустой список при рабочем линке означает, что Hello приходят, но не принимаются. Должны совпасть таймеры, область, тип области и аутентификация. На broadcast-линке должна совпасть и маска. Таймеры часто расходятся, когда на сторонах разный тип сети: по умолчанию 10/40 у broadcast и point-to-point, 30/120 у non-broadcast.",
            evidence = "R2# debug ip ospf hello\nMismatched hello parameters\n  from 10.0.12.1\nDead R 120 C 40, Hello R 30 C 10"
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("Down", "От соседа давно ничего не слышно.", "Пришёл Hello → Init."),
            TraceState("Attempt", "Только для NBMA: сосед задан вручную, роутер сам шлёт ему Hello.", "Пришёл Hello → Init."),
            TraceState("Init", "Hello соседа приходят, но нашего Router ID в них нет.", "Наш ID появился в списке → 2-Way или сразу ExStart."),
            TraceState("2-Way", "Связь двусторонняя. На broadcast-сети два роутера, которые не DR и не BDR, остаются здесь навсегда, и это нормально.", "Нужна полная смежность → ExStart."),
            TraceState("ExStart", "Стороны решают, кто master и с какого номера начнётся обмен.", "Роли согласованы → Exchange."),
            TraceState("Exchange", "Идёт обмен заголовками LSA в пакетах DBD.", "Обмен закончен → Loading, а если запрашивать нечего, сразу Full."),
            TraceState("Loading", "Роутер запрашивает недостающие LSA целиком.", "Список запросов пуст → Full."),
            TraceState("Full", "Базы совпадают, соседство участвует в расчёте маршрутов.", "Пропали Hello → Down. Ошибка в номере DBD → ExStart.")
        ),
        timers = listOf(
            TraceTimer("HelloInterval", "10 с", "На NBMA 30 с. Значение должно совпасть у соседей."),
            TraceTimer("RouterDeadInterval", "40 с", "Обычно четыре Hello. Столько OSPF ждёт, если линк не упал физически; быстрее замечает BFD."),
            TraceTimer("RxmtInterval", "5 с", "Повтор неподтверждённых DBD, LSR и LSU."),
            TraceTimer("LSRefreshTime / MaxAge", "30 / 60 мин", "Роутер обновляет свои LSA каждые 30 минут. Не обновлённая за час LSA удаляется.")
        ),
        links = listOf(
            TraceLink("RFC 2328, 10.1: состояния соседа", "$RFC#page-83"),
            TraceLink("RFC 2328, 10.3: автомат соседства", "$RFC#page-89"),
            TraceLink("RFC 2328, 10.6: приём DBD и проверка MTU", "$RFC#page-99"),
            TraceLink("RFC 2328, A.3: форматы пакетов", "$RFC#page-190")
        ),
        topicId = "top_ospf_core"
    )
)

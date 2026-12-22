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
private const val RFC = "https://www.rfc-editor.org/rfc/rfc2131"

/** The server is 10.0.0.1. RFC 2131 has no server state machine: the server's states here name the fate of the address. */
internal fun dhcpTrace() = ProtocolTrace(
    id = "trace_dhcp", titleRu = "DHCP: получение и продление адреса", rfcRef = "RFC 2131",
    summaryRu = "DORA (Discover, Offer, Request, Ack) и продление аренды на T1. Состояния клиента взяты из RFC, у сервера показана судьба адреса.",
    actors = listOf(C, S),
    initialStates = mapOf(C to "INIT", S to "IDLE"),
    steps = listOf(
        TraceStep(C, S, "DHCPDISCOVER (broadcast)", "У клиента ещё нет адреса, и он не знает серверов, поэтому спрашивает всех в сегменте. Сервер подобрал свободный адрес.",
            mapOf(C to "SELECTING", S to "OFFERED"),
            fields = listOf(
                TraceField("IP / UDP", "0.0.0.0:68 → 255.255.255.255:67", "Клиент всегда на порту 68, сервер на 67. Роутер такой пакет дальше не передаёт, нужен relay."),
                TraceField("xid", "0x3903f326", "Номер обмена. По нему клиент узнаёт ответы на свой запрос."),
                TraceField("chaddr", "52:54:00:ab:19:c2", "MAC клиента. По нему или по client-id сервер находит прежнюю аренду."),
                TraceField("Option 53", "1 (Discover)", "Тип сообщения DHCP лежит в опции, а не в заголовке."),
                TraceField("Option 55", "1, 3, 6, 15", "Что клиент хочет узнать: маска, шлюз, DNS, домен.")
            )),
        TraceStep(S, C, "DHCPOFFER 10.0.0.50", "Сервер предлагает адрес и параметры. Клиент может получить несколько предложений и выбирает одно.",
            mapOf(C to "SELECTING", S to "OFFERED"),
            fields = listOf(
                TraceField("yiaddr", "10.0.0.50", "«Your IP address»: предложенный адрес."),
                TraceField("Option 54", "10.0.0.1", "Идентификатор сервера. По нему клиент назовёт того, кого выбрал."),
                TraceField("Option 51", "28800 с", "Срок аренды: 8 часов."),
                TraceField("Option 3", "10.0.0.1", "Шлюз по умолчанию. Неверное значение здесь даёт адрес без интернета.")
            )),
        TraceStep(C, S, "DHCPREQUEST 10.0.0.50 (broadcast)", "Клиент выбрал предложение. Запрос снова широковещательный, чтобы остальные серверы увидели чужой server-id и освободили свои адреса.",
            mapOf(C to "REQUESTING", S to "OFFERED"),
            fields = listOf(
                TraceField("ciaddr", "0.0.0.0", "Адрес ещё не подтверждён, пользоваться им нельзя."),
                TraceField("Option 50", "10.0.0.50", "Запрошенный адрес: значение yiaddr из предложения."),
                TraceField("Option 54", "10.0.0.1", "Чьё предложение принято.")
            )),
        TraceStep(S, C, "DHCPACK 10.0.0.50", "Сервер записал аренду. Клиент обычно проверяет через ARP, что адрес свободен, и настраивает интерфейс.",
            mapOf(C to "BOUND", S to "LEASED"),
            fields = listOf(
                TraceField("Option 53", "5 (ACK)", "Вместо него мог прийти 6 (NAK): адрес не подходит, начинай сначала."),
                TraceField("Option 51", "28800 с", "Срок аренды считается от момента отправки DHCPREQUEST."),
                TraceField("Option 58 (T1)", "14400 с", "Когда просить продление у своего сервера. По умолчанию половина срока."),
                TraceField("Option 59 (T2)", "25200 с", "Когда просить у любого сервера. По умолчанию 87,5 % срока.")
            )),
        TraceStep(C, S, "DHCPREQUEST (unicast, T1)", "Прошла половина срока. Клиент просит продлить аренду у своего сервера напрямую. Адрес при этом продолжает работать.",
            mapOf(C to "RENEWING", S to "LEASED"),
            fields = listOf(
                TraceField("IP", "10.0.0.50 → 10.0.0.1", "Адрес уже есть, broadcast не нужен. Поэтому продление идёт мимо relay, и ACL между клиентом и сервером может сломать только его."),
                TraceField("ciaddr", "10.0.0.50", "Теперь адрес клиента стоит здесь."),
                TraceField("Option 50, 54", "отсутствуют", "RFC запрещает их при продлении. Так сервер отличает продление от выбора предложения.")
            )),
        TraceStep(S, C, "DHCPACK 10.0.0.50", "Аренда продлена. Клиент заново отсчитывает срок, T1 и T2.",
            mapOf(C to "BOUND", S to "LEASED"),
            fields = listOf(TraceField("Option 51", "28800 с", "Новый срок. Сервер может дать и другой, если политика изменилась.")))
    ),
    faults = listOf(
        TraceFault(
            "dhcp_no_offer", "DISCOVER остаётся без ответа",
            "Компьютер подключён, но сети нет, а в настройках адрес 169.254.x.x.",
            listOf(
                TraceStep(C, S, "DHCPDISCOVER", "Broadcast не выходит за пределы VLAN, а сервера или relay в нём нет.", mapOf(C to "SELECTING"), lost = true),
                TraceStep(C, S, "DHCPDISCOVER (повтор через 4 с)", "RFC советует ждать 4 секунды и удваивать интервал. Реальные клиенты повторяют по-своему.", mapOf(C to "SELECTING"), lost = true),
                TraceStep(C, S, "DHCPDISCOVER (ещё через 8 с)", "Ответа нет. Windows и macOS назначат адрес из 169.254.0.0/16 и продолжат искать сервер.", mapOf(C to "SELECTING"), lost = true)
            ),
            "Адрес из 169.254.0.0/16 клиент выбрал себе сам: это признак, что DHCP не ответил. Проверьте по порядку: порт в том VLAN, на SVI есть ip helper-address, в пуле остались адреса, DHCP snooping доверяет порту в сторону сервера.",
            evidence = "C:\\> ipconfig\nAutoconfiguration IPv4 Address:\n  169.254.37.12\nSubnet Mask . . : 255.255.0.0\nDefault Gateway :"
        ),
        TraceFault(
            "dhcp_nak", "Сервер отвечает NAK",
            "Ноутбук перенесли в другую сеть: он сначала теряет адрес, потом получает новый.",
            listOf(
                TraceStep(C, S, "DHCPREQUEST 10.0.0.50 (broadcast)", "Клиент помнит прежнюю аренду и просит тот же адрес, пропуская Discover и Offer.", mapOf(C to "REBOOTING"),
                    fields = listOf(
                        TraceField("Option 50", "10.0.0.50", "Адрес из прошлой сети."),
                        TraceField("Option 54", "отсутствует", "Сервер ещё не выбран. Так INIT-REBOOT отличается от обычного Request.")
                    )),
                TraceStep(S, C, "DHCPNAK", "Сервер новой сети 10.20.0.0/24 видит, что адрес ей не принадлежит. Клиент обязан забыть адрес и начать с Discover.", mapOf(C to "INIT"),
                    fields = listOf(TraceField("Option 53", "6 (NAK)", "Адрес недействителен.")))
            ),
            "При смене сети NAK полезен: он ускоряет получение правильного адреса. Если NAK приходят на своём месте, ищите второй, чужой DHCP-сервер в сегменте (смотрите server-id в дампе) или пул, который не совпадает с сетью интерфейса.",
            evidence = "DHCPREQUEST for 10.0.0.50 on eth0\n  to 255.255.255.255 port 67\nDHCPNAK from 10.20.0.1\nDHCPDISCOVER on eth0\n  to 255.255.255.255 port 67 interval 5",
            initialStates = mapOf(C to "INIT-REBOOT")
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("INIT", "Адреса нет, клиент начинает с нуля.", "Отправлен Discover → SELECTING."),
            TraceState("SELECTING", "Клиент собирает предложения серверов.", "Выбрано предложение и отправлен Request → REQUESTING."),
            TraceState("REQUESTING", "Клиент ждёт подтверждения выбранного адреса.", "ACK ведёт в BOUND, NAK ведёт в INIT."),
            TraceState("BOUND", "Адрес получен и работает.", "На T1 переход в RENEWING."),
            TraceState("RENEWING", "Клиент просит продление у своего сервера напрямую. Адрес работает.", "ACK возвращает в BOUND, NAK ведёт в INIT, на T2 переход в REBINDING."),
            TraceState("REBINDING", "Свой сервер молчит, клиент спрашивает всех широковещанием. Адрес ещё работает.", "ACK возвращает в BOUND. NAK или конец аренды ведёт в INIT, адрес снимается."),
            TraceState("INIT-REBOOT", "Клиент помнит прежний адрес и хочет его подтвердить.", "Отправлен Request → REBOOTING."),
            TraceState("REBOOTING", "Клиент ждёт ответа про прежний адрес.", "ACK ведёт в BOUND, NAK ведёт в INIT."),
            TraceState("IDLE", "Сервер: адрес клиенту ещё не подобран. Название условное, в RFC его нет.", "Пришёл Discover."),
            TraceState("OFFERED", "Сервер: адрес предложен и временно придержан. Название условное.", "Request с его server-id закрепляет адрес."),
            TraceState("LEASED", "Сервер: аренда записана в базу. Название условное.", "Release или конец срока освобождает адрес.")
        ),
        timers = listOf(
            TraceTimer("T1", "50 % срока", "Клиент просит продление у своего сервера, unicast."),
            TraceTimer("T2", "87,5 % срока", "Клиент просит продление у любого сервера, broadcast."),
            TraceTimer("Срок аренды", "задаёт сервер", "Аренда кончилась: клиент обязан сразу перестать пользоваться адресом."),
            TraceTimer("Повтор Discover", "4, 8, 16… 64 с", "Рекомендация RFC для Ethernet, со случайным сдвигом ±1 с.")
        ),
        links = listOf(
            TraceLink("RFC 2131, 3.1: обмен DORA", "$RFC#section-3.1"),
            TraceLink("RFC 2131, 4.4: состояния клиента", "$RFC#section-4.4"),
            TraceLink("RFC 2131, 4.4.5: продление аренды", "$RFC#section-4.4.5"),
            TraceLink("RFC 3927: адреса 169.254.0.0/16", "https://www.rfc-editor.org/rfc/rfc3927")
        ),
        topicId = "top_dhcp"
    )
)

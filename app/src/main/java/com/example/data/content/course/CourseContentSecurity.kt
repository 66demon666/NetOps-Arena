package com.example.data.content.course

import com.example.model.NetworkDomain

/** Security: NAC/802.1X, VPN (IPsec/WireGuard), RPKI/uRPF. */
object CourseContentSecurity {
    val courses = listOf(
        course("top_nac_ports", NetworkDomain.SECURITY_VPN, "802.1X, MAB и защита порта доступа: курс") {
            intro = """
                Порт доступа — первая точка, где сеть решает, кого пускать. Курс разбирает роли 802.1X и
                ход аутентификации EAP через RADIUS, откат на MAB для устройств без клиента, динамические
                VLAN и защиты L2: port-security, DHCP snooping, DAI, storm-control.
            """
            section("Роли и ход 802.1X", level = 1) {
                body = """
                    В 802.1X три роли:
                    - **supplicant** — клиент на устройстве пользователя;
                    - **authenticator** — коммутатор или точка доступа, пропускает только EAPoL до успешной проверки;
                    - **authentication server** — RADIUS-сервер, принимает решение.

                    Между клиентом и коммутатором идёт **EAPoL** (EtherType `0x888E`), между коммутатором и
                    сервером — тот же EAP, упакованный в **RADIUS** (UDP 1812 аутентификация, 1813 accounting).
                    Коммутатор не проверяет пароли сам — он ретранслирует и выполняет вердикт сервера:
                    Access-Accept открывает порт, Access-Reject — нет.

                    ```sequence
                    Клиент -> Коммутатор: EAPOL-Start
                    Коммутатор --> Клиент: EAP-Request/Identity
                    Клиент -> Коммутатор: EAP-Response/Identity
                    Коммутатор -> RADIUS: Access-Request
                    RADIUS --> Коммутатор: Access-Accept + VLAN
                    note: порт открыт, назначен VLAN
                    ```
                """
                pair("Supplicant", "Клиент 802.1X на устройстве пользователя")
                pair("Authenticator", "Коммутатор или точка доступа, контролирующие порт")
                pair("Authentication server", "RADIUS-сервер, принимающий решение")
                pair("EAPoL", "EAP поверх Ethernet между клиентом и коммутатором")
                value("Какой EtherType у кадров EAPoL (hex)?", "0x888e", "888e", hint = "hex")
                value("Какой UDP-порт используется для RADIUS-аутентификации?", "1812", hint = "число")
                sequence(
                    "Расставьте шаги 802.1X по порядку.",
                    "Клиент подключается, порт пропускает только EAPoL",
                    "Коммутатор запрашивает идентификатор (EAP-Request/Identity)",
                    "Коммутатор пересылает EAP на RADIUS в Access-Request",
                    "Сервер отвечает Access-Accept и порт открывается"
                )
            }
            section("Методы EAP, MAB и динамический VLAN", level = 2) {
                body = """
                    ### Методы EAP
                    - **EAP-TLS** — взаимная аутентификация сертификатами: самый стойкий метод;
                    - **PEAP (MSCHAPv2)** — логин и пароль внутри TLS-туннеля: уязвим, если клиент не проверяет
                      сертификат сервера (атака «злой двойник»).

                    ### MAB
                    Принтеры, камеры, телефоны без клиента проходят **MAC Authentication Bypass**: коммутатор
                    отправляет MAC-адрес как логин в RADIUS. MAC легко подделать, поэтому MAB-устройствам дают
                    минимальный доступ (отдельная VLAN, dACL).

                    ### Авторизация
                    RADIUS может вернуть VLAN атрибутами `Tunnel-Type = VLAN (13)`, `Tunnel-Medium-Type = 802 (6)`,
                    `Tunnel-Private-Group-ID = <номер VLAN>`, а также загружаемый ACL (dACL).
                """
                pair("EAP-TLS", "Взаимная аутентификация сертификатами")
                pair("PEAP-MSCHAPv2", "Пароль внутри TLS-туннеля")
                pair("MAB", "Аутентификация по MAC-адресу для устройств без клиента")
                pair("dACL", "Загружаемый с RADIUS список доступа")
                value("Какое значение Tunnel-Type означает VLAN в атрибутах RADIUS?", "13", hint = "число")
                value("Какой метод EAP самый стойкий: EAP-TLS или PEAP?", "eap-tls", "eap tls", hint = "название")
            }
            section("Защита L2 на порту", level = 2) {
                body = """
                    - **Port-security** — ограничивает число MAC на порту, защищает от MAC flooding;
                    - **DHCP snooping** — разрешает ответы DHCP только с доверенных портов и строит таблицу
                      привязок IP ↔ MAC ↔ порт ↔ VLAN;
                    - **Dynamic ARP Inspection (DAI)** — по этой таблице отбрасывает поддельные ARP (защита
                      от ARP-spoofing/MITM);
                    - **IP Source Guard** — пропускает трафик только с адреса из таблицы привязок;
                    - **Storm-control** — ограничивает broadcast/multicast/unknown unicast в процентах полосы;
                    - **BPDU Guard** — выключает edge-порт при появлении BPDU.

                    Порядок внедрения важен: DAI и IP Source Guard зависят от таблицы DHCP snooping, поэтому
                    сначала включают snooping и проверяют, что все легитимные хосты в ней есть.
                """
                pair("DHCP snooping", "Доверенные порты для DHCP и таблица привязок")
                pair("DAI", "Отбрасывает поддельные ARP по таблице привязок")
                pair("IP Source Guard", "Пропускает только адрес из таблицы привязок")
                pair("Storm-control", "Ограничение broadcast/multicast в процентах полосы")
                pair("Port-security", "Ограничение числа MAC-адресов на порту")
                sequence(
                    "Расставьте по порядку внедрение защит L2.",
                    "Включить DHCP snooping и отметить доверенные порты",
                    "Проверить таблицу привязок легитимных хостов",
                    "Включить Dynamic ARP Inspection",
                    "Включить IP Source Guard"
                )
            }
            section("DDoS-гигиена на границе", level = 3) {
                body = """
                    Атаки отказа в обслуживании бывают трёх типов:
                    - **объёмные** — забивают канал (часто отражённые через DNS, NTP, memcached с подменой источника);
                    - **протокольные** — истощают состояние (SYN flood, переполнение conntrack);
                    - **прикладные (L7)** — имитируют пользователей.

                    ### Базовая гигиена
                    - фильтрация подменённых источников на границе (BCP 38, uRPF);
                    - не держать открытыми рефлекторы: открытые DNS-резолверы, NTP monlist;
                    - **RTBH** — анонс атакуемого /32 провайдеру с community «в blackhole»;
                    - **FlowSpec** — распространение правил фильтрации через BGP;
                    - SYN cookies на серверах против SYN flood.
                """
                pair("RTBH", "Отбрасывание трафика к атакуемому адресу через BGP-анонс")
                pair("FlowSpec", "Правила фильтрации, распространяемые через BGP")
                pair("SYN cookies", "Защита от SYN flood без хранения полусостояний")
                pair("Атака отражения", "Ответы серверов на запросы с подменённым адресом жертвы")
                value("Какой документ BCP описывает фильтрацию подменённых источников на границе?", "bcp 38", "38", "bcp38", hint = "BCP номер")
            }
            keyPoints(
                "802.1X: supplicant — authenticator — RADIUS; до проверки порт пропускает только EAPoL (0x888E).",
                "EAP-TLS — самый стойкий метод; PEAP опасен без проверки сертификата сервера.",
                "MAB — для устройств без клиента, им дают минимальный доступ.",
                "DAI и IP Source Guard опираются на таблицу DHCP snooping.",
                "Против DDoS: BCP 38, закрытые рефлекторы, RTBH и FlowSpec."
            )
            diagnostics = """
                # Cisco IOS-XE
                show access-session interface Gi1/0/10 details
                show ip dhcp snooping binding
                show ip arp inspection statistics
                show storm-control
                show radius statistics
            """
            sources(
                "IEEE 802.1X-2020 — Port-Based Network Access Control",
                "RFC 3580 — IEEE 802.1X RADIUS Usage Guidelines",
                "RFC 5216 — EAP-TLS Authentication Protocol",
                "RFC 2827 — Network Ingress Filtering (BCP 38)",
                "RFC 8955 — Dissemination of Flow Specification Rules"
            )
        },

        course("top_vpn_wireguard", NetworkDomain.SECURITY_VPN, "IPsec и WireGuard: курс") {
            intro = """
                VPN соединяют площадки и пользователей через недоверенные сети. Курс разбирает IPsec
                (IKEv2, ESP, NAT-T, policy- и route-based VPN), WireGuard (ключи, AllowedIPs, keepalive)
                и общую для всех туннелей проблему — MTU.
            """
            section("IPsec: IKEv2 и ESP", level = 1) {
                body = """
                    IPsec — набор протоколов:
                    - **IKEv2** (UDP **500**) — аутентификация сторон и согласование ключей; создаёт IKE SA и
                      дочерние **Child SA** для трафика;
                    - **ESP** (IP-протокол **50**) — шифрует и защищает целостность данных;
                    - **AH** (протокол 51) — только целостность, без шифрования; почти не используется и
                      несовместим с NAT.

                    ESP не содержит портов, поэтому NAT его ломает. При обнаружении NAT стороны переходят на
                    **NAT-T** — ESP внутри UDP **4500**. **PFS** — новый обмен Диффи-Хеллмана при каждом
                    rekey: компрометация долгосрочного ключа не раскрывает прошлый трафик.

                    ```sequence
                    Инициатор -> Ответчик: IKE_SA_INIT (DH, nonce)
                    Ответчик --> Инициатор: IKE_SA_INIT
                    Инициатор -> Ответчик: IKE_AUTH (ID, AUTH, SA)
                    Ответчик --> Инициатор: IKE_AUTH → Child SA (ESP)
                    ```
                """
                pair("IKEv2", "Согласование ключей и аутентификация, UDP 500")
                pair("ESP", "Шифрование данных, IP-протокол 50")
                pair("AH", "Только целостность, IP-протокол 51")
                pair("NAT-T", "ESP внутри UDP 4500 при наличии NAT")
                pair("PFS", "Новый DH при каждом rekey")
                value("Какой номер IP-протокола у ESP?", "50", hint = "число")
                value("Какой UDP-порт использует NAT-T?", "4500", hint = "число")
                value("Какой UDP-порт использует IKE?", "500", hint = "число")
            }
            section("Policy-based и route-based VPN", level = 2) {
                body = """
                    **Policy-based** VPN шифрует трафик, совпавший с *traffic selectors* (крипто-ACL): пары
                    «локальная сеть ↔ удалённая сеть». Просто, но несовпадение селекторов на концах — частая
                    причина «туннель поднят, трафик не идёт».

                    **Route-based** VPN создаёт виртуальный интерфейс (**VTI**), а в туннель попадает всё, что
                    маршрутизировано в этот интерфейс. Удобно для динамической маршрутизации (BGP/OSPF поверх
                    туннеля), резервирования и масштабирования.

                    ### Частые проблемы
                    - разные lifetime и параметры rekey → периодические обрывы;
                    - DPD (dead peer detection) выключен → туннель «висит» после перезагрузки другой стороны;
                    - асимметричная маршрутизация возврата мимо туннеля.
                """
                pair("Traffic selectors", "Пары сетей, трафик которых шифрует policy-based VPN")
                pair("VTI", "Виртуальный туннельный интерфейс route-based VPN")
                pair("DPD", "Обнаружение недоступного пира IPsec")
                pair("Rekey", "Плановая смена ключей SA")
                sequence(
                    "Расставьте этапы установления IPsec-туннеля (IKEv2).",
                    "IKE_SA_INIT: обмен DH и nonce",
                    "IKE_AUTH: аутентификация сторон",
                    "Создание первой Child SA",
                    "Передача трафика через ESP"
                )
            }
            section("WireGuard", level = 2) {
                body = """
                    WireGuard — минималистичный VPN в ядре Linux: один UDP-порт, фиксированный набор
                    криптографии (Curve25519, ChaCha20-Poly1305, BLAKE2s), пир определяется **открытым ключом**.

                    **AllowedIPs** работает в обе стороны (*cryptokey routing*): исходящие пакеты к этим сетям
                    шифруются для этого пира, а входящие от пира принимаются, только если адрес источника в
                    его AllowedIPs. Пересекающиеся AllowedIPs у разных пиров — частая ошибка.

                    Состояния соединения нет: без трафика туннель молчит, и запись NAT на пути протухает.
                    **PersistentKeepalive = 25** поддерживает её, если пир за NAT. Признак живого туннеля —
                    свежий **latest handshake** в `wg show` (рукопожатие обновляется примерно раз в 2 минуты при трафике).
                """
                pair("AllowedIPs", "Сети пира: маршрутизация исходящих и фильтр входящих")
                pair("PersistentKeepalive", "Периодический пакет для поддержки NAT-записи")
                pair("Curve25519", "Обмен ключами в WireGuard")
                pair("ChaCha20-Poly1305", "Шифрование и аутентификация данных в WireGuard")
                value("Какое типичное значение PersistentKeepalive (секунд)?", "25", hint = "секунд")
                value("Какая команда показывает пиров и время рукопожатия WireGuard?", "wg show", "wg", hint = "команда")
            }
            section("MTU в туннелях", level = 3) {
                body = """
                    Туннель добавляет заголовки, и полезный MTU уменьшается: WireGuard — около **60 байт**
                    накладных расходов для IPv4 (80 для IPv6), ESP в UDP — 50–73 байта в зависимости от
                    шифра. Интерфейс WireGuard по умолчанию — MTU **1420**.

                    Если крупные пакеты не проходят, а ICMP «Fragmentation Needed» фильтруется, TCP-сессии
                    зависают на передаче данных. Решения: правильный MTU туннеля и **MSS clamping**
                    (`iptables ... TCPMSS --clamp-mss-to-pmtu` или `ip tcp adjust-mss 1360` на Cisco).
                """
                pair("MSS clamping", "Уменьшение TCP MSS под MTU туннеля")
                pair("1420", "MTU интерфейса WireGuard по умолчанию")
                value("Каков MTU интерфейса WireGuard по умолчанию?", "1420", hint = "байт")
                value("Сколько байт накладных расходов у WireGuard поверх IPv4 (примерно)?", "60", hint = "байт")
            }
            keyPoints(
                "IKEv2 — UDP 500, ESP — протокол 50, NAT-T — UDP 4500.",
                "Route-based VPN (VTI) удобнее для маршрутизации и резервирования.",
                "Несовпадение селекторов и lifetime — частые причины проблем IPsec.",
                "AllowedIPs в WireGuard — одновременно маршрутизация и фильтр источника.",
                "За NAT нужен PersistentKeepalive; живость туннеля видна по latest handshake.",
                "Туннели уменьшают MTU — нужен MSS clamping."
            )
            diagnostics = """
                # Linux
                wg show
                ip xfrm state
                swanctl --list-sas
                tcpdump -ni eth0 'udp port 500 or udp port 4500 or esp'
                # Cisco IOS-XE
                show crypto ikev2 sa
                show crypto ipsec sa
            """
            sources(
                "RFC 7296 — IKEv2",
                "RFC 4303 — IP Encapsulating Security Payload (ESP)",
                "RFC 3948 — UDP Encapsulation of IPsec ESP Packets",
                "WireGuard: Next Generation Kernel Network Tunnel (NDSS 2017)"
            )
        },

        course("top_rpki_urpf", NetworkDomain.SECURITY_VPN, "RPKI и uRPF: защита маршрутизации — курс") {
            intro = """
                BGP по умолчанию верит любому анонсу, а IP — любому адресу источника. Курс о двух защитах:
                RPKI проверяет, имеет ли AS право анонсировать префикс, а uRPF отбрасывает пакеты с
                поддельным адресом источника.
            """
            section("Угоны и утечки маршрутов", level = 1) {
                body = """
                    **Угон (hijack)** — AS анонсирует чужой префикс (по ошибке или намеренно). Более
                    специфичный префикс выигрывает по longest match, поэтому анонс /24 перехватит трафик
                    у легитимного /22.

                    **Утечка (route leak)** — AS передаёт маршруты, полученные от одного провайдера, другому
                    провайдеру, становясь непреднамеренным транзитом.

                    Классические защиты — фильтры префиксов по IRR (whois-базы маршрутов) и max-prefix на
                    сессиях; RPKI добавляет криптографическую проверку происхождения.
                """
                pair("Hijack", "Анонс чужого префикса")
                pair("Route leak", "Передача маршрутов одного провайдера другому")
                pair("IRR", "Базы данных маршрутных политик (whois)")
                pair("max-prefix", "Ограничение числа префиксов от соседа")
            }
            section("RPKI, ROA и ROV", level = 2) {
                body = """
                    Владелец адресов подписывает **ROA**: «префикс P с максимальной длиной N может
                    анонсировать AS X». **Валидатор** (Routinator, rpki-client, FORT) скачивает и проверяет ROA
                    и по протоколу **RTR** передаёт маршрутизатору список разрешённых пар.

                    Каждый маршрут получает статус:
                    - **Valid** — есть ROA с совпадающими AS и длиной;
                    - **Invalid** — ROA есть, но AS или длина не совпадают;
                    - **NotFound** — ROA на префикс нет.

                    Рекомендация — отбрасывать Invalid. Ловушка: слишком маленький **maxLength** делает
                    невалидными ваши же более специфичные анонсы (например /24 для защиты от DDoS).
                    ROV проверяет только происхождение; подделку AS_PATH закрывают BGPsec и ASPA.
                """
                pair("ROA", "Подписанное разрешение AS анонсировать префикс")
                pair("RTR", "Протокол передачи данных валидатора маршрутизатору")
                pair("Valid", "ROA совпадает по AS и длине")
                pair("Invalid", "ROA есть, но AS или длина не совпадают")
                pair("NotFound", "ROA для префикса нет")
                value("Какой статус ROV рекомендуют отбрасывать?", "invalid", hint = "одно слово")
                value("Какой TCP-порт часто использует RTR (без TLS)?", "3323", "323", hint = "число")
                sequence(
                    "Расставьте по порядку цепочку RPKI.",
                    "Владелец адресов создаёт ROA",
                    "Валидатор скачивает и проверяет ROA",
                    "Валидатор передаёт данные маршрутизатору по RTR",
                    "Маршрутизатор помечает маршруты Valid/Invalid/NotFound"
                )
            }
            section("uRPF", level = 2) {
                body = """
                    **Unicast Reverse Path Forwarding** проверяет адрес источника входящего пакета по таблице
                    маршрутизации:
                    - **strict** — пакет принимается, только если маршрут к источнику ведёт обратно через тот
                      же интерфейс; ломает асимметричную маршрутизацию;
                    - **loose** — достаточно, чтобы маршрут к источнику просто существовал (кроме default);
                    - **feasible path** — учитываются все возможные пути, не только лучший.

                    Strict ставят на портах к клиентам (односвязным), loose — на стыках с провайдерами,
                    где асимметрия нормальна.
                """
                pair("Strict uRPF", "Обратный путь к источнику через тот же интерфейс")
                pair("Loose uRPF", "Маршрут к источнику должен просто существовать")
                pair("Feasible path uRPF", "Учитываются все возможные пути к источнику")
                value("Какой режим uRPF ломает асимметричную маршрутизацию?", "strict", hint = "одно слово")
            }
            keyPoints(
                "ROA разрешает AS анонсировать префикс до заданной maxLength.",
                "Статусы ROV: Valid, Invalid, NotFound; Invalid отбрасывают.",
                "Слишком короткий maxLength делает невалидными собственные специфичные анонсы.",
                "ROV проверяет происхождение; путь защищают BGPsec и ASPA.",
                "Strict uRPF — к клиентам, loose — к провайдерам."
            )
            diagnostics = """
                # Cisco IOS-XR
                show bgp rpki table
                show bgp ipv4 unicast 203.0.113.0/24
                # Junos
                show validation database
                # Cisco IOS-XE
                show ip interface Te0/0/1 | include verify
            """
            sources(
                "RFC 6480 — An Infrastructure to Support Secure Internet Routing (RPKI)",
                "RFC 6811 — BGP Prefix Origin Validation",
                "RFC 8210 — The RPKI to Router Protocol, Version 1",
                "RFC 3704 — Ingress Filtering for Multihomed Networks (BCP 84)"
            )
        }
    )
}

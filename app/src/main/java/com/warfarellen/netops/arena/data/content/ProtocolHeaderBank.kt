package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.HeaderField
import com.warfarellen.netops.arena.model.HeaderRow
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.PacketChallengeKind
import com.warfarellen.netops.arena.model.PacketDissectChallenge
import com.warfarellen.netops.arena.model.ProtocolBlueprint

object ProtocolHeaderBank {

    val protocols: List<ProtocolBlueprint> = listOf(
        // 1. Ethernet II + 802.1Q
        ProtocolBlueprint(
            id = "proto_eth_8021q",
            name = "Ethernet II + 802.1Q",
            layerBadge = "L2 • Frame",
            rfcRef = "IEEE 802.3 / 802.1Q",
            domain = NetworkDomain.SWITCHING_L2,
            summaryRu = "Структура L2-кадра с VLAN-тегом (4 байта: TPID 0x8100 + TCI). Понимая смещения, легко ловить QinQ, mismatch Native VLAN и проблемы CoS.",
            sampleBytes = listOf(
                "00", "1b", "21", "bb", "4a", "10", // 0..5 Dst MAC
                "52", "54", "00", "ab", "19", "c2", // 6..11 Src MAC
                "81", "00",                         // 12..13 TPID 0x8100
                "20", "64",                         // 14..15 TCI: PCP=1, DEI=0, VID=0x064 (100)
                "08", "00"                          // 16..17 EtherType 0x0800 (IPv4)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bytes 0..5",
                    fields = listOf(
                        HeaderField(
                            id = "eth_dmac",
                            name = "Destination MAC (48 бит)",
                            shortLabel = "Dst MAC (6B)",
                            bitOffsetLabel = "Bytes 0..5 (48b)",
                            bitWidthWeight = 32f,
                            byteIndices = 0..5,
                            sampleDecodedValue = "00:1b:21:bb:4a:10 (Unicast; бит I/G = 0)",
                            descriptionRu = "Аппаратный адрес получателя. Младший бит 1-го байта (I/G bit): 0 = Unicast, 1 = Multicast/Broadcast (01:00:5e:... для IPv4 multicast, ff:ff:ff:ff:ff:ff для broadcast).",
                            failurePitfallRu = "Если CAM-таблица переполнена или устарела раньше ARP, коммутатор выполняет Unknown Unicast Flooding во все порты VLAN.",
                            wiresharkFilter = "eth.dst == 00:1b:21:bb:4a:10",
                            accentTag = "cyan"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 6..11",
                    fields = listOf(
                        HeaderField(
                            id = "eth_smac",
                            name = "Source MAC (48 бит)",
                            shortLabel = "Src MAC (6B)",
                            bitOffsetLabel = "Bytes 6..11 (48b)",
                            bitWidthWeight = 32f,
                            byteIndices = 6..11,
                            sampleDecodedValue = "52:54:00:ab:19:c2 (KVM/QEMU OUI)",
                            descriptionRu = "MAC отправителя. Именно по этому полю коммутатор изучает (MAC learning) привязку адреса к входному порту и VLAN.",
                            failurePitfallRu = "Одинаковый Source MAC с двух портов вызывает MAC Flapping и кратковременный блэкхол трафика.",
                            wiresharkFilter = "eth.src == 52:54:00:ab:19:c2",
                            accentTag = "emerald"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 12..15 (802.1Q)",
                    fields = listOf(
                        HeaderField(
                            id = "eth_tpid",
                            name = "TPID (16 бит)",
                            shortLabel = "TPID 0x8100",
                            bitOffsetLabel = "Bytes 12..13 (16b)",
                            bitWidthWeight = 16f,
                            byteIndices = 12..13,
                            sampleDecodedValue = "0x8100 (802.1Q C-Tag; 0x88A8 для QinQ S-Tag)",
                            descriptionRu = "Tag Protocol Identifier сигнализирует сетевому чипу, что следующие 2 байта — это VLAN-тег, а реальный EtherType сдвинут дальше.",
                            failurePitfallRu = "Если оборудование настроено на S-Tag 0x88A8 (802.1ad), а сосед шлёт 0x8100, кадр интерпретируется неверно.",
                            wiresharkFilter = "eth.type == 0x8100",
                            accentTag = "amber"
                        ),
                        HeaderField(
                            id = "eth_pcp",
                            name = "PCP (3 бита)",
                            shortLabel = "PCP",
                            bitOffsetLabel = "Bits 0..2 of TCI",
                            bitWidthWeight = 3f,
                            byteIndices = 14..14,
                            sampleDecodedValue = "1 (CoS / 802.1p Priority)",
                            descriptionRu = "Priority Code Point — 3 бита L2 QoS приоритета (0..7) для очередей коммутатора.",
                            failurePitfallRu = "Голосовой/управляющий трафик без доверия CoS (mls qos trust cos) сбрасывается в общую очередь.",
                            wiresharkFilter = "vlan.priority == 1",
                            accentTag = "indigo"
                        ),
                        HeaderField(
                            id = "eth_dei",
                            name = "DEI (1 бит)",
                            shortLabel = "D",
                            bitOffsetLabel = "Bit 3 of TCI",
                            bitWidthWeight = 1f,
                            byteIndices = 14..14,
                            sampleDecodedValue = "0 (Drop Eligible Indicator)",
                            descriptionRu = "Признак допустимости отбрасывания кадра при перегрузке (ранее CFI).",
                            failurePitfallRu = "Кадры с DEI=1 первыми попадают под WRED/Tail-Drop при микро-всплесках.",
                            wiresharkFilter = "vlan.dei == 0",
                            accentTag = "rose"
                        ),
                        HeaderField(
                            id = "eth_vid",
                            name = "VLAN ID (12 бит)",
                            shortLabel = "VID (12b)",
                            bitOffsetLabel = "Bits 4..15 of TCI",
                            bitWidthWeight = 12f,
                            byteIndices = 14..15,
                            sampleDecodedValue = "0x064 -> VLAN 100",
                            descriptionRu = "12-битный идентификатор VLAN (диапазон 1..4094; 0 — priority-tagged, 4095 — зарезервирован).",
                            failurePitfallRu = "Добавляет +4 байта к стандартному кадру (1518 -> 1522 байта L2); без поддержки Baby Giants возможны дропы.",
                            wiresharkFilter = "vlan.id == 100",
                            accentTag = "cyan"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 16..17+",
                    fields = listOf(
                        HeaderField(
                            id = "eth_ethertype",
                            name = "EtherType (16 бит)",
                            shortLabel = "EtherType (2B)",
                            bitOffsetLabel = "Bytes 16..17 (16b)",
                            bitWidthWeight = 16f,
                            byteIndices = 16..17,
                            sampleDecodedValue = "0x0800 (IPv4; 0x86DD=IPv6, 0x0806=ARP, 0x8847=MPLS)",
                            descriptionRu = "Определяет протокол L3-инкапсуляции внутри полезной нагрузки Ethernet.",
                            failurePitfallRu = "При анализе raw-дампов 0x8100 стоит на месте EtherType, смещая сам EtherType на +4 байта.",
                            wiresharkFilter = "eth.type == 0x0800",
                            accentTag = "emerald"
                        ),
                        HeaderField(
                            id = "eth_payload",
                            name = "Payload + FCS (CRC-32)",
                            shortLabel = "L3 Payload + 4B FCS",
                            bitOffsetLabel = "46..1500B + 4B FCS",
                            bitWidthWeight = 16f,
                            byteIndices = IntRange.EMPTY,
                            sampleDecodedValue = "IPv4 Packet + 4-byte Ethernet CRC",
                            descriptionRu = "Минимальный размер полезной нагрузки 46B (42B с 802.1Q) ради доведения кадра минимум до 64B (включая 4B FCS).",
                            failurePitfallRu = "Рост счётчика FCS/CRC errors почти всегда означает битый оптический трансивер/патч-корд или duplex mismatch.",
                            wiresharkFilter = "eth.fcs_bad == 1",
                            accentTag = "indigo"
                        )
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_eth_tap_tpid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Обнаружение QinQ-метки на транке",
                    promptRu = "Перед разбором VLAN-меток коммутатор считывает 16-битный идентификатор протокола тегирования, чтобы понять формат (802.1Q или QinQ) и смещение реального EtherType. Нажмите на это поле в схеме:",
                    targetFieldId = "eth_tpid",
                    postMortemRu = "TPID (Tag Protocol Identifier) стоит на смещении байт 12–13. Значение 0x8100 означает стандартный C-VLAN тег, 0x88A8 — сервис-провайдерский S-VLAN (QinQ 802.1ad)."
                ),
                PacketDissectChallenge(
                    id = "ch_eth_decode_vid",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Декодирование VLAN ID из дампа",
                    promptRu = "Изучите выделенные 2 байта TCI (`20 64`), где старшие 4 бита занимают PCP и DEI, а нижние 12 бит задают VLAN ID. Какой десятичный номер VLAN закодирован в этом кадре?",
                    highlightBytes = 14..15,
                    expectedAnswers = listOf("100", "vlan 100"),
                    inputHint = "Введите десятичный VLAN ID",
                    postMortemRu = "Байты 14..15 = 0x2064. Маска нижних 12 бит: 0x2064 & 0x0FFF = 0x064. В десятичной системе 6*16 + 4 = 100 (VLAN 100), а верхние 3 бита (0x2 -> 001) задают PCP = 1."
                ),
                PacketDissectChallenge(
                    id = "ch_eth_decode_ethertype",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Определите L3-протокол по EtherType",
                    promptRu = "Байты 16..17 равны `08 00`. Какой протокол (введите название, напр. ARP/IPv4/IPv6/MPLS) инкапсулирован в кадр?",
                    highlightBytes = 16..17,
                    expectedAnswers = listOf("ipv4", "ip"),
                    inputHint = "IPv4 / IPv6 / ARP / MPLS",
                    postMortemRu = "0x0800 — IPv4, 0x0806 — ARP, 0x86DD — IPv6, 0x8847 — MPLS Unicast."
                )
            )
        ),

        // 2. IPv4 Header
        ProtocolBlueprint(
            id = "proto_ipv4",
            name = "IPv4 Заголовок (RFC 791)",
            layerBadge = "L3 • IPv4",
            rfcRef = "RFC 791 / RFC 3168",
            domain = NetworkDomain.SUBNETTING_IP,
            summaryRu = "Базовый 20-байтный заголовок IPv4: 32-битные слова, биты DF/MF и 13-битный Fragment Offset (с шагом 8 байт!), TTL и Protocol ID.",
            sampleBytes = listOf(
                "45", "b8", "00", "54", // Word 0: Ver=4, IHL=5, DSCP=46(EF=101110b), ECN=0, Len=84
                "1c", "46", "40", "00", // Word 1: ID=0x1c46, Flags=010 (DF=1), FragOff=0
                "40", "06", "b1", "e6", // Word 2: TTL=64(0x40), Proto=6(TCP), Checksum
                "0a", "18", "12", "43", // Word 3: Src 10.24.18.67
                "c6", "33", "64", "0a"  // Word 4: Dst 198.51.100.10
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ip4_ver", "Version (4b)", "Ver", "Bits 0..3", 4f, 0..0, "4 (0x4)", "Версия протокола (4 для IPv4).", "Неверная версия мгновенно дропается аппаратным парсером.", "ip.version == 4", "cyan"),
                        HeaderField("ip4_ihl", "IHL (4b)", "IHL", "Bits 4..7", 4f, 0..0, "5 -> 5 * 4 = 20 байт", "Internet Header Length в 32-битных словах. Минимум 5 (20B), максимум 15 (60B с IP Options).", "При наличии IP Options IHL > 5 заставляет часть старых ASIC отправлять пакет в CPU (punt path)!", "ip.hdr_len == 20", "emerald"),
                        HeaderField("ip4_dscp", "DSCP (6b)", "DSCP", "Bits 8..13", 6f, 1..1, "46 (EF — Expedited Forwarding)", "DiffServ Code Point для QoS-маркировки классов трафика (EF=46 для VoIP, AF41=34).", "Несовпадение QoS-политик на транке сбрасывает DSCP в 0 (Best Effort).", "ip.dsfield.dscp == 46", "amber"),
                        HeaderField("ip4_ecn", "ECN (2b)", "ECN", "Bits 14..15", 2f, 1..1, "00 (Not-ECT)", "Explicit Congestion Notification: 10/01 = ECN-Capable, 11 = CE (Congestion Experienced — сигнал снизить окно без дропа пакета!).", "Сломанные middlebox-ы обнуляют или дропают пакеты с флагом ECT.", "ip.dsfield.ecn == 3", "rose"),
                        HeaderField("ip4_len", "Total Length (16b)", "Total Length", "Bits 16..31", 16f, 2..3, "0x0054 -> 84 байта (IP Hdr + Payload)", "Полный размер IPv4-пакета (заголовок + данные), максимум 65535 байт.", "Позволяет отделить реальный L3-размер от Ethernet padding в коротких кадрах.", "ip.len == 84", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("ip4_id", "Identification (16b)", "Identification", "Bits 0..15", 16f, 4..5, "0x1c46 (7238)", "Идентификатор дейтаграммы для сборки IP-фрагментов на стороне получателя.", "При скорости >10G быстрое переполнение 16-битного ID при фрагментации может ломать сборку пакетов.", "ip.id == 0x1c46", "cyan"),
                        HeaderField("ip4_flags", "Flags (3b)", "RF/DF/MF", "Bits 16..18", 4f, 6..6, "010 -> DF=1 (Don't Fragment), MF=0", "Бит 0 (Reserved=0), бит 1 = DF (Don't Fragment), бит 2 = MF (More Fragments).", "DF=1 + блокировка ICMP Type 3 Code 4 на Firewall вызывает PMTUD Blackhole.", "ip.flags.df == 1", "rose"),
                        HeaderField("ip4_frag", "Fragment Offset (13b)", "Fragment Offset", "Bits 19..31", 12f, 6..7, "0 (шаг единиц = 8 байт!)", "Смещение фрагмента в 8-байтовых блоках от начала полезной нагрузки первого пакета.", "Фаервол без фрагмент-сборки не видит TCP/UDP порты во 2-м фрагменте (Offset > 0).", "ip.frag_offset > 0", "amber")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 64..95 (Word 2)",
                    fields = listOf(
                        HeaderField("ip4_ttl", "TTL (8b)", "TTL", "Bits 0..7", 8f, 8..8, "0x40 -> 64", "Time To Live — каждый L3-маршрутизатор уменьшает на 1; при 0 отправляет ICMP Time Exceeded (Type 11).", "При eBGP GTSM (TTL Security) роутер ожидает TTL=255 и дропает пакеты с меньшим значением.", "ip.ttl == 64", "emerald"),
                        HeaderField("ip4_proto", "Protocol (8b)", "Proto", "Bits 8..15", 8f, 9..9, "0x06 -> TCP (1=ICMP, 17=UDP, 47=GRE, 50=ESP, 89=OSPF)", "Определяет инкапсулированный протокол L4 или туннель.", "В ACL для IPsec пропускают не только UDP/500 и 4500, но и Protocol 50 (ESP).", "ip.proto == 6", "cyan"),
                        HeaderField("ip4_csum", "Header Checksum (16b)", "Header Checksum", "Bits 16..31", 16f, 10..11, "0xb1e6", "Контрольная сумма ТОЛЬКО IPv4-заголовка. Пересчитывается на каждом L3-хопе после декремента TTL!", "В IPv6 это поле полностью удалили ради ускорения пересылки на роутерах.", "ip.checksum.status == 1", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 96..159 (Words 3 & 4)",
                    fields = listOf(
                        HeaderField("ip4_src", "Source IPv4 (32b)", "Src IP: 10.24.18.67", "Bytes 12..15", 16f, 12..15, "0a 18 12 43 -> 10.24.18.67", "IPv4-адрес отправителя. Подвергается SNAT/MASQUERADE и проверке Strict/Loose uRPF.", "При Strict uRPF и асимметричном роутинге пакет отбрасывается по Source IP.", "ip.src == 10.24.18.67", "cyan"),
                        HeaderField("ip4_dst", "Destination IPv4 (32b)", "Dst IP: 198.51.100.10", "Bytes 16..19", 16f, 16..19, "c6 33 64 0a -> 198.51.100.10", "IPv4-адрес назначения, по которому выполняется Longest Prefix Match (LPM) в FIB.", "Изменяется при DNAT в цепочке PREROUTING до принятия решения о маршрутизации.", "ip.dst == 198.51.100.10", "emerald")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ip4_tap_ttl",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Декремент на каждом хопе и пересчёт CRC",
                    promptRu = "Каждый L3-роутер уменьшает это 8-битное поле на 1 (при достижении 0 шлёт ICMP Type 11) и обязан пересчитать Header Checksum. Нажмите на это поле:",
                    targetFieldId = "ip4_ttl",
                    postMortemRu = "TTL (Time To Live, байт 8) уменьшается на каждом L3-хопе. В отличие от IPv6 (где чексуммы заголовка нет), IPv4-роутер пересчитывает Header Checksum на каждом скачке."
                ),
                PacketDissectChallenge(
                    id = "ch_ip4_flip_df",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите байт флагов для PMTUD (DF = 1)",
                    promptRu = "Байт 6 заголовка IPv4 содержит 3 старших бита флагов (`RF`, `DF`, `MF`) и 5 старших бит смещения фрагмента (`0`). Включите ТОЛЬКО бит запрета фрагментации (`DF=1`, используется при Path MTU Discovery):",
                    registerTitle = "Byte 6: IPv4 Flags (bits 7..5) + FragOff[12:8]",
                    bitLabels = listOf("RF(0)", "DF", "MF", "FO12", "FO11", "FO10", "FO9", "FO8"),
                    targetBitMask = 0x40,
                    postMortemRu = "Бит 6 (второй слева, вес 0x40) — это DF (Don't Fragment). Байт 6 со значением 0x40 и Offset=0 означает: фрагментация запрещена; если пакет больше MTU линка, роутер шлёт ICMP Type 3 Code 4."
                ),
                PacketDissectChallenge(
                    id = "ch_ip4_decode_proto",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Анализ 1-го байта: длина заголовка IPv4",
                    promptRu = "Если первый байт IPv4-пакета в дампе равен `0x47` (вместо обычного `0x45`), сколько БАЙТ занимает этот IPv4-заголовок (с учётом IP Options)?",
                    highlightBytes = 0..0,
                    expectedAnswers = listOf("28", "28 bytes", "28 байт"),
                    inputHint = "Введите число байт",
                    postMortemRu = "Нижний нибл `0x7` — это IHL = 7 32-битных слов. Так как 1 слово = 4 байта, длина заголовка равна 7 * 4 = 28 байт (20B база + 8B IP Options)."
                )
            )
        ),

        // 3. TCP Header
        ProtocolBlueprint(
            id = "proto_tcp",
            name = "TCP Заголовок и Флаги",
            layerBadge = "L4 • Transport",
            rfcRef = "RFC 9293 / RFC 7323",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            summaryRu = "20+ байт заголовка TCP: 32-битные Seq/Ack, Data Offset, 8 битов Control Flags, Window Size (с Window Scaling!) и ключевые TCP Options (MSS, SACK, Timestamps).",
            sampleBytes = listOf(
                "bc", "da", "01", "bb", // Src 48346 -> Dst 443 (0x01bb)
                "a1", "00", "12", "34", // Seq
                "00", "00", "00", "00", // Ack (SYN packet)
                "a0", "02", "fa", "f0", // DataOff=10(40B), Flags=0x02(SYN), Win=64240
                "4d", "21", "00", "00"  // Checksum + Urgent Ptr
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("tcp_sport", "Source Port (16b)", "Src Port: 48346", "Bytes 0..1", 16f, 0..1, "0xbcda -> 48346 (ephemeral)", "Эфемерный порт клиента (в Linux обычно 32768..60999).", "Исчерпание ephemeral ports на SNAT-шлюзе на один Dst IP+Port вызывает ошибки подключения.", "tcp.srcport == 48346", "cyan"),
                        HeaderField("tcp_dport", "Destination Port (16b)", "Dst Port: 443", "Bytes 2..3", 16f, 2..3, "0x01bb -> 443 (HTTPS)", "Целевой порт сервиса. Входит в 5-tuple для ECMP-хеширования и conntrack.", "Участвует в поиске состояния соединения в таблице nf_conntrack.", "tcp.dstport == 443", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("tcp_seq", "Sequence Number (32b)", "Sequence Number (32b)", "Bytes 4..7", 32f, 4..7, "0xa1001234", "ISN в SYN-пакете или номер первого байта данных в текущем сегменте.", "RST-атака возможна, если злоумышленник угадает или подсмотрит текущий Seq в окне.", "tcp.seq_raw", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 64..95 (Word 2)",
                    fields = listOf(
                        HeaderField("tcp_ack", "Acknowledgment Number (32b)", "Acknowledgment Number (32b)", "Bytes 8..11", 32f, 8..11, "0x00000000 (валидно при ACK=1)", "Следующий ожидаемый байт от собеседника (кумулятивное подтверждение).", "Валидно ТОЛЬКО когда флаг ACK=1. При потерях без SACK требует дублей ACK (3 DupACK -> Fast Retransmit).", "tcp.ack_raw", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 96..127 (Word 3)",
                    fields = listOf(
                        HeaderField("tcp_doff", "Data Offset (4b)", "Off", "Byte 12 hi", 4f, 12..12, "0xA = 10 слов -> 40 байт (20B + 20B Options)", "Длина TCP-заголовка в 32-битных словах. Минимум 5 (20B), в SYN с опциями обычно 10 (40B).", "От Data Offset начинается полезная нагрузка (например, TLS ClientHello).", "tcp.hdr_len == 40", "amber"),
                        HeaderField("tcp_res", "Res (4b)", "Res", "Byte 12 lo", 4f, 12..12, "0x0 (Reserved)", "Зарезервированные 4 бита (ранее NS был 9-м битом).", "Нестандартное использование ломается строгими DPI.", "tcp.flags.res == 0", "indigo"),
                        HeaderField("tcp_flags", "Control Flags (8b)", "C E U A P R S F", "Byte 13", 8f, 13..13, "0x02 -> SYN=1", "8 управляющих флагов: CWR, ECE, URG, ACK, PSH, RST, SYN, FIN.", "SYN+ACK = 0x12, PSH+ACK = 0x18, RST+ACK = 0x14, FIN+ACK = 0x11.", "tcp.flags == 0x02", "rose"),
                        HeaderField("tcp_win", "Window Size (16b)", "Window (RWIN)", "Bytes 14..15", 16f, 14..15, "0xfaf0 -> 64240 B (* 2^WScale)", "Объявляемое окно приёма (RWIN). После SYN масштабируется на 2^wscale (RFC 7323) — до 1 ГБ!", "Если `ss -ti` показывает rwnd_limited, клиент обнулил или зажал окно -> скорость падает.", "tcp.window_size_value", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 128..159+ (Word 4 & Options)",
                    fields = listOf(
                        HeaderField("tcp_csum", "Checksum (16b)", "Checksum", "Bytes 16..17", 16f, 16..17, "0x4d21 (включает IP pseudo-header!)", "Покрывает TCP-заголовок, данные И псевдо-заголовок IP (Src IP, Dst IP, Proto, Len).", "При SNAT/DNAT роутер обязан пересчитать и TCP Checksum. При включённом TSO/GRO в tcpdump сумма может выглядеть битой (offload!).", "tcp.checksum.status", "cyan"),
                        HeaderField("tcp_opts", "Options (MSS / WScale / SACK / TS)", "Options: MSS, WScale, SACK, TS", "Bytes 20..39", 16f, IntRange.EMPTY, "MSS=1460, SACK_PERM, TS, WScale=7", "Передаются в SYN/SYN-ACK: согласуют MSS (Kind=2), SACK (Kind=4), Timestamps (Kind=8) и Window Scale (Kind=3).", "Если пропустить WScale в NAT/балансировщике без перезаписи SYN, эффективное окно упрётся в 64 КБ!", "tcp.options.mss_val", "amber")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_tcp_flip_synack",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите байт флагов TCP для SYN+ACK",
                    promptRu = "Клиент прислал SYN (`0x02`). Выставьте нужные биты в байте 13 (`Flags`), чтобы сервер ответил валидным пакетом `SYN+ACK`:",
                    registerTitle = "Byte 13: TCP Control Flags (MSB -> LSB)",
                    bitLabels = listOf("CWR", "ECE", "URG", "ACK", "PSH", "RST", "SYN", "FIN"),
                    targetBitMask = 0x12,
                    postMortemRu = "SYN = бит 1 (0x02), ACK = бит 4 (0x10). Вместе `0x10 | 0x02 = 0x12` (двоичное 0001_0010)."
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_flip_pshack",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите флаги немедленной передачи данных (PSH+ACK)",
                    promptRu = "Приложение отправило HTTP-запрос, и стек просит немедленно передать буфер без ожидания накопления сегментов. Включите комбинацию `PSH + ACK`:",
                    registerTitle = "Byte 13: TCP Control Flags",
                    bitLabels = listOf("CWR", "ECE", "URG", "ACK", "PSH", "RST", "SYN", "FIN"),
                    targetBitMask = 0x18,
                    postMortemRu = "PSH = 0x08 (бит 3), ACK = 0x10 (бит 4). Сумма `0x18` (0001_1000) — самый частый флаг в рабочих TLS/HTTP-пакетах."
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_tap_win",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Поиск поля RWIN при `rwnd_limited`",
                    promptRu = "Нажмите на поле TCP-заголовка, которое ограничивает отправку со стороны получателя (и масштабируется опцией WScale из RFC 7323):",
                    targetFieldId = "tcp_win",
                    postMortemRu = "16-битное поле Window Size (байты 14..15) задаёт максимальный объём неподтверждённых данных, который готов принять получатель (до 64 КБ без WScale или до ~1 ГБ с Window Scale)."
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_decode_dport",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Декодируйте порт назначения из Hex",
                    promptRu = "Посмотрите на выделенные байты 2..3 (`01 bb`). Какой десятичный порт назначения указан в этом TCP-пакете?",
                    highlightBytes = 2..3,
                    expectedAnswers = listOf("443"),
                    inputHint = "Введите десятичный порт",
                    postMortemRu = "0x01BB = 1*256 + 11*16 + 11 = 256 + 176 + 11 = 443 (HTTPS)."
                )
            )
        ),

        // 4. IPv6 Header
        ProtocolBlueprint(
            id = "proto_ipv6",
            name = "IPv6 Заголовок (RFC 8200)",
            layerBadge = "L3 • IPv6",
            rfcRef = "RFC 8200 / RFC 6437",
            domain = NetworkDomain.SUBNETTING_IP,
            summaryRu = "Фиксированный 40-байтный заголовок IPv6 без Checksum и без фрагментации на транзитных роутерах. Содержит 20-битный Flow Label для ECMP и цепочку Next Header.",
            sampleBytes = listOf(
                "60", "0a", "3f", "12", // Ver=6, TC=0, FlowLabel=0xA3F12
                "00", "28", "3a", "40", // PayloadLen=40, NextHdr=58(0x3a ICMPv6), HopLimit=64(0x40)
                "fe", "80", "00", "00", // Src IPv6 prefix
                "20", "01", "0d", "b8"  // Dst IPv6 prefix (2001:db8::)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ip6_ver", "Version (4b)", "Ver=6", "Bits 0..3", 4f, 0..0, "6", "Версия IPv6.", "EtherType в Ethernet при этом должен быть 0x86DD.", "ip6.version == 6", "cyan"),
                        HeaderField("ip6_tc", "Traffic Class (8b)", "TC (DSCP+ECN)", "Bits 4..11", 8f, 0..1, "0x00 (6b DSCP + 2b ECN)", "Полный аналог TOS/DSCP+ECN из IPv4.", "Позволяет применять сквозной QoS без пересчёта чексуммы.", "ipv6.tclass", "amber"),
                        HeaderField("ip6_fl", "Flow Label (20b)", "Flow Label (20b)", "Bits 12..31", 20f, 1..3, "0xa3f12", "20-битная метка потока! Используется Clos-фабриками и LSR для ECMP/LAG-хеширования (включая зашифрованный IPsec ESP, где порты не видны!).", "Обнуление Flow Label средними устройствами ухудшает балансировку зашифрованных потоков.", "ipv6.flow == 0xa3f12", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("ip6_plen", "Payload Length (16b)", "Payload Length (16b)", "Bits 0..15", 16f, 4..5, "0x0028 -> 40 байт (Extension Hdrs + L4)", "Длина ВСЕГО, что идёт после фиксированных 40 байт базового заголовка IPv6 (в отличие от IPv4 Total Length!).", "Если внутри Extension Headers, они включаются в Payload Length.", "ipv6.plen == 40", "indigo"),
                        HeaderField("ip6_nh", "Next Header (8b)", "Next Hdr", "Bits 16..23", 8f, 6..6, "0x3a -> 58 (ICMPv6; 6=TCP, 17=UDP, 44=Fragment, 43=Routing/SRH)", "Указывает тип следующего заголовка (L4 или IPv6 Extension Header, например Segment Routing Header 43).", "Некоторые ACL на ASIC ломаются при длинной цепочке Extension Headers.", "ipv6.nxt == 58", "rose"),
                        HeaderField("ip6_hlim", "Hop Limit (8b)", "Hop Limit", "Bits 24..31", 8f, 7..7, "0x40 -> 64", "Аналог IPv4 TTL. При уменьшении до 0 генерирует ICMPv6 Type 3 Time Exceeded, а пересчёт CRC НЕ требуется.", "Для NDP (RA/RS/NS/NA) RFC 4861 требует Hop Limit строго 255 — защита от удалённой подделки!", "ipv6.hlim == 64", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 8..39 (128-bit Addresses)",
                    fields = listOf(
                        HeaderField("ip6_src", "Source IPv6 (128 бит)", "Source Address (16B)", "Bytes 8..23", 16f, 8..11, "fe80::... (Link-Local)", "128-битный адрес отправителя.", "Для SLAAC/NDP часто используется fe80:: link-local как Next-Hop.", "ipv6.src", "cyan"),
                        HeaderField("ip6_dst", "Destination IPv6 (128 бит)", "Destination Address (16B)", "Bytes 24..39", 16f, 12..15, "2001:db8::... (или ff02::1 для All Nodes)", "128-битный адрес назначения (включая SRv6 SID!).", "В SRv6 в Destination Address подставляются 128-битные SIDы из Segment Routing Header.", "ipv6.dst", "emerald")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ip6_tap_fl",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "ECMP-хеширование зашифрованного трафика в IPv6",
                    promptRu = "Когда L4-порты скрыты внутри IPsec ESP, транзитный Spine-коммутатор всё равно может равномерно балансировать потоки по 3-tuple. Нажмите на 20-битное поле, созданное специально для этого:",
                    targetFieldId = "ip6_fl",
                    postMortemRu = "20-битный Flow Label (RFC 6437) вместе с Src/Dst IP образует 3-tuple для ECMP/LAG хеширования даже без заглядывания в Extension Headers или зашифрованные порты."
                ),
                PacketDissectChallenge(
                    id = "ch_ip6_decode_nh",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Определите Next Header по Hex",
                    promptRu = "Байт 6 равен `0x3a` (58 в десятичной). Какой жизненно важный протокол управления IPv6 (заменяющий ARP и выполняющий SLAAC/PMTUD) имеет номер 58?",
                    highlightBytes = 6..6,
                    expectedAnswers = listOf("icmpv6", "icmp6"),
                    inputHint = "Введите название протокола",
                    postMortemRu = "Next Header = 58 (0x3a) — это ICMPv6. Блокировка ICMPv6 ломает не только ping6, но и Neighbor Discovery (замену ARP), SLAAC и Packet Too Big (PMTUD)!"
                )
            )
        ),

        // 5. VXLAN
        ProtocolBlueprint(
            id = "proto_vxlan",
            name = "VXLAN Инкапсуляция (RFC 7348)",
            layerBadge = "Overlay • L2-over-L3",
            rfcRef = "RFC 7348 / EVPN",
            domain = NetworkDomain.OVERLAY_CLOUD,
            summaryRu = "8-байтный заголовок VXLAN поверх Outer UDP/4789. Добавляет 50 байт оверхеда к внутреннему L2-кадру и использует VTEP UDP Source Port как энтропию для ECMP.",
            sampleBytes = listOf(
                "d4", "31", "12", "b5", // Outer UDP: Src Port=54321 (hash!), Dst Port=4789 (0x12b5)
                "00", "40", "00", "00", // UDP Len=64, UDP Checksum=0x0000
                "08", "00", "00", "00", // VXLAN Word 0: Flags=0x08 (I=1), Reserved
                "00", "27", "74", "00"  // VXLAN Word 1: VNI=0x002774 (10100), Reserved=0x00
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Outer UDP Header (8 Bytes)",
                    fields = listOf(
                        HeaderField("vx_usport", "Outer UDP Src Port (16b)", "UDP Src (Flow Hash)", "Bytes 0..1", 10f, 0..1, "0xd431 -> 54321 (Hash of Inner L2/L3/L4)", "VTEP вычисляет хеш от внутреннего потока и кладёт его в Outer Src Port! Благодаря этому Spine/Leaf Underlay балансирует разные сессии по ECMP.", "Если фиксировать Src Port (сломанный VTEP), весь трафик упадёт на один Spine-линк.", "udp.srcport", "emerald"),
                        HeaderField("vx_udport", "Outer UDP Dst Port (16b)", "UDP Dst: 4789", "Bytes 2..3", 8f, 2..3, "0x12b5 -> 4789 (IANA VXLAN)", "Стандартный порт VXLAN — UDP/4789 (у старых VMware NSX встречался 8472).", "Разница портов 4789 vs 8472 между Linux VTEP и коммутатором тихо ломает инкапсуляцию.", "udp.dstport == 4789", "cyan"),
                        HeaderField("vx_ucsum", "Outer UDP Checksum (16b)", "UDP Csum=0x0000", "Bytes 4..5 + 6..7", 14f, 4..7, "0x0000 (игнорируется для IPv4 VXLAN)", "По RFC 7348 для VXLAN over IPv4 рекомендуется 0x0000 (внутренний Ethernet/TCP уже имеют контрольные суммы).", "Для IPv6 по RFC 8200 UDP checksum не может быть 0 без специального исключения RFC 6935/6936.", "udp.checksum", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "VXLAN Word 0 (Bytes 8..11)",
                    fields = listOf(
                        HeaderField("vx_flags", "Flags (8b): RRRRIRRR", "Flags (I=1)", "Byte 8", 8f, 8..8, "0x08 -> бит I (bit 3, 0000_1000) = 1", "Единственный обязательный бит в стандартном VXLAN — флаг I (Instance), подтверждающий валидность VNI. В VXLAN-GPE задействуются соседние биты.", "Если бит I=0, принимающий VTEP обязан отбросить пакет.", "vxlan.flags == 0x08", "rose"),
                        HeaderField("vx_res1", "Reserved (24b)", "Reserved (24 bits = 0)", "Bytes 9..11", 24f, 9..11, "0x000000", "Три зарезервированных байта (заполняются нулями; в GBP/Cisco ACI здесь переносят Security Group Tag!).", "Неинициализированные биты в этой области приводят к дропу на строгих VTEP.", "vxlan", "amber")
                    )
                ),
                HeaderRow(
                    wordLabel = "VXLAN Word 1 (Bytes 12..15)",
                    fields = listOf(
                        HeaderField("vx_vni", "VNI — VXLAN Network Identifier (24b)", "VNI (24 bits -> 16M segments)", "Bytes 12..14", 24f, 12..14, "0x002774 -> VNI 10100", "24-битный идентификатор сегмента (до 16 777 216 изолированных сетей вместо 4094 у 802.1Q VLAN!).", "Несогласованный VNI или EVPN Route-Target на разных Leaf блокирует L2/L3-связность.", "vxlan.vni == 10100", "cyan"),
                        HeaderField("vx_res2", "Reserved (8b)", "Res (8b)", "Byte 15", 8f, 15..15, "0x00", "Последний резервный байт перед внутренним Ethernet Destination MAC.", "За ним сразу начинается заголовок внутреннего гостевого L2-кадра.", "vxlan", "indigo")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_vx_flip_ibit",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите первый байт VXLAN Flags",
                    promptRu = "В 8-битном поле Flags заголовка VXLAN (формат `R R R R I R R R`) зарезервированные биты равны 0, а флаг валидности VNI (`I`) должен быть активен. Выставьте верный байт:",
                    registerTitle = "Byte 8: VXLAN Flags (bit 7 .. bit 0)",
                    bitLabels = listOf("R7", "R6", "R5", "R4", "I", "R2", "R1", "R0"),
                    targetBitMask = 0x08,
                    postMortemRu = "Бит `I` стоит на позиции 3 (значение `0x08`, двоичное `0000_1000`). Если он сброшен, принимающий VTEP считает VNI невалидным и дропает кадр."
                ),
                PacketDissectChallenge(
                    id = "ch_vx_tap_entropy",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Как VXLAN балансируется по ECMP в Spine-Leaf?",
                    promptRu = "Внешние IP VTEP одинаковы для всех потоков между двумя стойками. Нажмите на поле внешнего заголовка, куда VTEP записывает хеш внутреннего потока для ECMP-балансировки на Spine:",
                    targetFieldId = "vx_usport",
                    postMortemRu = "Outer UDP Source Port заполняется 16-битным хешем внутреннего 5-tuple, поэтому Spine-коммутаторы видят разные UDP Src Port и раскидывают потоки по разным ECMP-линкам."
                ),
                PacketDissectChallenge(
                    id = "ch_vx_decode_vni",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Декодируйте 24-битный VNI из дампа",
                    promptRu = "Выделенные 3 байта VNI содержат `00 27 74`. Переведите это 24-битное значение в десятичную систему и введите номер VNI:",
                    highlightBytes = 12..14,
                    expectedAnswers = listOf("10100", "vni 10100"),
                    inputHint = "Введите десятичный VNI",
                    postMortemRu = "0x002774 = 2*4096 (8192) + 7*256 (1792) + 7*16 (112) + 4 = 10100."
                )
            )
        ),

        // 6. BGP-4 Message
        ProtocolBlueprint(
            id = "proto_bgp4",
            name = "BGP-4 Заголовок и UPDATE",
            layerBadge = "Control • TCP/179",
            rfcRef = "RFC 4271 • BGP-4",
            domain = NetworkDomain.ROUTING_L3,
            summaryRu = "19-байтный заголовок BGP-4 (16B Marker + Length + Type) и структура Path Attributes в UPDATE с битами Optional/Transitive/Partial/Extended.",
            sampleBytes = listOf(
                "ff", "ff", "ff", "ff", "ff", "ff", "ff", "ff", // 0..7 Marker part 1
                "ff", "ff", "ff", "ff", "ff", "ff", "ff", "ff", // 8..15 Marker part 2
                "00", "3b", "02",                               // 16..17 Length=59, 18 Type=2 (UPDATE)
                "40"                                            // 19 Attr Flags: Optional=0, Transitive=1 (0x40)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "BGP Common Header (Bytes 0..18)",
                    fields = listOf(
                        HeaderField("bgp_marker", "Marker (16 байт = 0xFF...FF)", "Marker (16 bytes 0xFF)", "Bytes 0..15", 16f, 0..15, "16 байт сплошных 0xFF (синхронизация в потоке TCP)", "Заполняется единицами для обнаружения границ BGP-сообщений в потоке TCP.", "Рассинхронизация Marker приводит к NOTIFICATION (Message Header Error).", "bgp", "indigo"),
                        HeaderField("bgp_len", "Length (16b)", "Len: 59B", "Bytes 16..17", 8f, 16..17, "0x003b -> 59 байт (макс 4096B, или 65535 с Extended Msg RFC 8654)", "Общая длина BGP-сообщения от 19 до 4096 байт.", "Keepalive всегда имеет длину ровно 19 байт (только заголовок).", "bgp.length", "cyan"),
                        HeaderField("bgp_type", "Type (8b)", "Type=2 (UPDATE)", "Byte 18", 8f, 18..18, "1=OPEN, 2=UPDATE, 3=NOTIFICATION, 4=KEEPALIVE, 5=ROUTE-REFRESH", "Тип сообщения BGP.", "NOTIFICATION (Type 3) означает немедленный сброс сессии с кодом ошибки (Error Code / Subcode).", "bgp.type == 2", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "UPDATE: Path Attribute Header",
                    fields = listOf(
                        HeaderField("bgp_aflags", "Attr Flags (8b): O T P E 0000", "Flags (O T P E)", "Byte 19", 10f, 19..19, "0x40 -> Optional=0, Transitive=1 (Well-known Mandatory, напр. AS_PATH)", "4 старших бита: O (Optional), T (Transitive — передаётся другим AS), P (Partial), E (Extended 2-byte length).", "Если Unknown Optional Non-Transitive атрибут не понят, он просто тихо отбрасывается; если Transitive — пробрасывается с битом Partial=1.", "bgp.update.path_attribute.flags", "rose"),
                        HeaderField("bgp_acode", "Attr Type Code (8b)", "Code (1..14+)", "Type Code", 11f, IntRange.EMPTY, "1=ORIGIN, 2=AS_PATH, 3=NEXT_HOP, 4=MED, 5=LOCAL_PREF, 8=COMMUNITY, 14=MP_REACH", "Код атрибута пути. LOCAL_PREF (5) допустим только в iBGP, а MED (4) по умолчанию не передаётся дальше соседней AS.", "Ошибка в синтаксисе Path Attribute с соседней AS вызывает session reset (или Treat-as-Withdraw по RFC 7606).", "bgp.update.path_attribute.type_code", "amber"),
                        HeaderField("bgp_nlri", "Withdrawn + NLRI Prefixes", "NLRI (Length+Prefix)", "Variable", 11f, IntRange.EMPTY, "Компактное кодирование: <MaskLen 1B><Prefix bytes>", "Префикс /24 занимает 1+3 = 4 байта! В MP-BGP (IPv6, EVPN, VPNv4) переносится внутри атрибутов MP_REACH_NLRI (14) и MP_UNREACH_NLRI (15).", "Если не согласован Address Family (Capability в OPEN), MP_REACH_NLRI не работает.", "bgp.nlri_prefix", "cyan")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_bgp_flip_attr",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите флаги Path Attribute для Optional Transitive",
                    promptRu = "BGP Community (Code 8) и Large Community (Code 32) являются Optional и Transitive атрибутами без флагов Partial и Extended Length. Выставьте байт Attr Flags:",
                    registerTitle = "BGP Attribute Flags (O T P E 0 0 0 0)",
                    bitLabels = listOf("Opt(O)", "Trans(T)", "Part(P)", "Ext(E)", "0", "0", "0", "0"),
                    targetBitMask = 0xC0,
                    postMortemRu = "Optional (bit 7 = 0x80) + Transitive (bit 6 = 0x40) = `0xC0`. Это позволяет сообществам (Communities) проходить через транзитные AS, даже если какой-то роутер их не обрабатывает."
                ),
                PacketDissectChallenge(
                    id = "ch_bgp_tap_type",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Как отличить анонс маршрутов от сброса сессии?",
                    promptRu = "Нажмите на поле общего заголовка BGP, значение `3` в котором сигнализирует о критической ошибке (NOTIFICATION) и разрыве соседства:",
                    targetFieldId = "bgp_type",
                    postMortemRu = "Поле Type (байт 18): 1=OPEN, 2=UPDATE, 3=NOTIFICATION (с Error Code/Subcode), 4=KEEPALIVE, 5=ROUTE-REFRESH."
                ),
                PacketDissectChallenge(
                    id = "ch_bgp_decode_keepalive_len",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Длина BGP KEEPALIVE сообщения",
                    promptRu = "Взгляните на заголовок BGP-4 (байты 0..18). Сколько ровно байт занимает пустое сообщение `KEEPALIVE` (только общий заголовок)?",
                    highlightBytes = 0..18,
                    expectedAnswers = listOf("19", "19 bytes", "19 байт"),
                    inputHint = "Введите число байт",
                    postMortemRu = "16 байт Marker + 2 байта Length + 1 байт Type = ровно 19 байт."
                )
            )
        ),

        // 7. OSPFv2 Header
        ProtocolBlueprint(
            id = "proto_ospfv2",
            name = "OSPFv2 Заголовок и Hello",
            layerBadge = "IGP • IP Proto 89",
            rfcRef = "RFC 2328 • OSPFv2",
            domain = NetworkDomain.ROUTING_L3,
            summaryRu = "24-байтный заголовок OSPFv2 (идёт напрямую поверх IP protocol 89 без TCP/UDP, часто на multicast 224.0.0.5/6) и ключевые параметры Hello-пакета.",
            sampleBytes = listOf(
                "02", "01", "00", "2c", // Ver=2, Type=1 (Hello), Len=44
                "0a", "ff", "00", "01", // Router ID: 10.255.0.1
                "00", "00", "00", "00", // Area ID: 0.0.0.0 (Backbone)
                "a2", "1b", "00", "00", // Checksum, AuType=0 (Null)
                "00", "0a", "02", "01"  // Sample Hello snippet: HelloInt=10s, Opt=0x02(E-bit), Pri=1
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ospf_ver", "Version (8b)", "Ver=2", "Byte 0", 8f, 0..0, "2 (OSPFv2 для IPv4; 3 для OSPFv3)", "Версия OSPF.", "IP protocol number при этом = 89.", "ospf.version == 2", "cyan"),
                        HeaderField("ospf_type", "Type (8b)", "Type=1 (Hello)", "Byte 1", 8f, 1..1, "1=Hello, 2=DBD, 3=LSR, 4=LSU, 5=LSAck", "Тип пакета OSPF.", "Именно в Type 2 (DBD) проверяется Interface MTU на этапе ExStart/Exchange.", "ospf.msg == 1", "emerald"),
                        HeaderField("ospf_len", "Packet Length (16b)", "Length: 44B", "Bytes 2..3", 16f, 2..3, "0x002c -> 44 байта", "Длина OSPF-пакета без IP-заголовка.", "Должна укладываться в IP MTU интерфейса (или быть согласована в DBD).", "ospf.packet_length", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..95 (Words 1 & 2)",
                    fields = listOf(
                        HeaderField("ospf_rid", "Router ID (32b)", "Router ID: 10.255.0.1", "Bytes 4..7", 16f, 4..7, "10.255.0.1", "Уникальный 32-битный идентификатор роутера в домене OSPF. Победитель выборов DR/BDR и NSSA translator при равенстве приоритета.", "Дубликат Router-ID внутри одной области или в одной топологии ломает SPF и вызывает шторм перегенерации LSA.", "ospf.srcrouter == 10.255.0.1", "amber"),
                        HeaderField("ospf_area", "Area ID (32b)", "Area ID: 0.0.0.0", "Bytes 8..11", 16f, 8..11, "0.0.0.0 (Area 0)", "Идентификатор зоны OSPF. Должен строго совпадать на обоих концах линка.", "Несовпадение Area ID молча отбрасывает Hello-пакеты.", "ospf.area_id == 0.0.0.0", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Auth & Hello Options",
                    fields = listOf(
                        HeaderField("ospf_auth", "Checksum + AuType + Auth (12B)", "Csum + Auth", "Bytes 12..15+", 16f, 12..15, "AuType: 0=Null, 1=Plain, 2=MD5/SHA", "Контрольная сумма и параметры криптоаутентификации OSPF.", "Ошибка MD5-ключа блокирует соседство ещё до появления в `show ip ospf neighbor`.", "ospf.auth.type", "indigo"),
                        HeaderField("ospf_opts", "Options (8b): DC|EA|N/P|MC|E|...", "Hello Options (E / N-bit)", "Byte 18", 16f, 16..19, "0x02 -> E-bit = 1 (Normal Area; 0=Stub, N-bit=NSSA)", "Флаги возможностей зоны: бит `E` (ExternalRoutingCapability=1 для обычной зоны, 0 для Stub), бит `N` (NSSA).", "Если с одной стороны зона Stub (E=0), а с другой обычная (E=1), соседство никогда не поднимется!", "ospf.v2.options.e == 1", "rose")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ospf_flip_ebit",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите байт Options для обычной (не Stub) зоны OSPF",
                    promptRu = "В байте Options OSPFv2 (`DN O DC EA N/P MC E MT`) флаг `E` (External Routing Capability) активен в обычной зоне и сброшен в Stub/NSSA. Выставьте байт Options для обычной зоны:",
                    registerTitle = "OSPF Options Byte (bit 7 .. bit 0)",
                    bitLabels = listOf("DN", "O", "DC", "EA", "N/P", "MC", "E", "MT"),
                    targetBitMask = 0x02,
                    postMortemRu = "Бит `E` (0x02) означает способность принимать AS-External Type-5 LSA. Если у соседа зона настроена как Stub (E=0), Hello-пакеты отклоняются."
                ),
                PacketDissectChallenge(
                    id = "ch_ospf_tap_rid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Выборы DR/BDR и NSSA-транслятора",
                    promptRu = "Нажмите на поле заголовка OSPFv2, которое определяет победителя при равенстве Priority на выборах DR/BDR и единственного транслятора Type-7->Type-5 в NSSA:",
                    targetFieldId = "ospf_rid",
                    postMortemRu = "Router ID (32 бита, байты 4..7) должен быть уникальным для каждого OSPF-роутера; наивысший Router ID выигрывает tie-breaker при выборах DR/BDR и NSSA ABR Translator."
                ),
                PacketDissectChallenge(
                    id = "ch_ospf_decode_area",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Какой IP Protocol использует OSPFv2?",
                    promptRu = "OSPFv2 не использует ни TCP, ни UDP — он инкапсулируется напрямую в IPv4. Какое десятичное значение поля `Protocol` в заголовке IPv4 соответствует OSPF?",
                    highlightBytes = 0..3,
                    expectedAnswers = listOf("89"),
                    inputHint = "Введите номер IP-протокола",
                    postMortemRu = "OSPF работает напрямую поверх IP Protocol 89 (на multicast 224.0.0.5 AllSPFRouters и 224.0.0.6 AllDRouters)."
                )
            )
        ),

        // 8. QUIC (HTTP/3)
        ProtocolBlueprint(
            id = "proto_quic",
            name = "QUIC Заголовок (RFC 9000)",
            layerBadge = "L4/L5 • UDP/443",
            rfcRef = "RFC 9000 • HTTP/3",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            summaryRu = "Современный зашифрованный транспорт поверх UDP/443. Использует Long Header (handshake) и Short Header (данные), а также Connection ID для миграции между Wi-Fi и LTE без обрыва сессии.",
            sampleBytes = listOf(
                "c3",                   // Byte 0: Form=1(Long), Fixed=1, Type=00(Initial), Res=0, PktNumLen=11(4B)
                "00", "00", "00", "01", // Bytes 1..4: QUIC Version 1
                "08",                   // Byte 5: DCID Length = 8
                "9a", "bc", "11", "22", "33", "44", "55", "66", // Bytes 6..13: DCID (8 bytes)
                "00"                    // Byte 14: SCID Length = 0
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Byte 0 (QUIC Header Flags)",
                    fields = listOf(
                        HeaderField("q_form", "Header Form (1b)", "Form=1", "Bit 7", 6f, 0..0, "1 = Long Header (Initial/Handshake), 0 = Short Header (1-RTT Data)", "Переключает формат: Long Header несёт Version и два ID во время handshake, Short Header минимален (~1 байт + DCID) для рабочих данных.", "Часть DPI-фаерволов ошибочно режет все неизвестные UDP/443 пакеты, вызывая откат HTTP/3 -> TCP.", "quic.header_form == 1", "rose"),
                        HeaderField("q_fixed", "Fixed Bit (1b)", "Fix=1", "Bit 6", 6f, 0..0, "1 (должен быть равен 1 по RFC 9000)", "Позволяет отличать QUIC от STUN/RTP/DTLS на одном UDP-порту.", "Пакеты с Fixed=0 отбрасываются (кроме Version Negotiation).", "quic.fixed_bit == 1", "amber"),
                        HeaderField("q_ltype", "Long Type (2b) + Specific (4b)", "Type (Initial/0RTT/HS) + PN Len", "Bits 5..0", 20f, 0..0, "00 = Initial, 01 = 0-RTT, 10 = Handshake, 11 = Retry", "Задаёт фазу TLS 1.3 handshake внутри QUIC (в Initial-пакетах даже ClientHello зашифрован начальным ключом от DCID!).", "Начальный Initial-пакет обязан дополняться padding минимум до 1200 байт для защиты от amplification-атак и проверки PMTU.", "quic.long.packet_type == 0", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Version & Connection IDs",
                    fields = listOf(
                        HeaderField("q_ver", "Version (32b)", "Version: 0x00000001 (QUICv1)", "Bytes 1..4", 12f, 1..4, "0x00000001 (RFC 9000)", "Версия протокола QUIC (0x00000001 = v1; 0x6b3343cf = v2 RFC 9369; 0x00000000 = Version Negotiation).", "Позволяет безопасно эволюционировать транспорт без окостенения (protocol ossification) на NAT/FW.", "quic.version == 1", "emerald"),
                        HeaderField("q_dcid", "DCID Len (8b) + Destination Connection ID", "DCID (8B): 9abc112233445566", "Bytes 5..13", 20f, 5..13, "Len=8, DCID=9abc112233445566", "Главный идентификатор соединения вместо 4-tuple (IP+Port)! Именно DCID позволяет балансировщикам и серверу сохранять TCP-аналог сессии при смене IP/порта клиента (Wi-Fi -> 5G / NAT rebinding).", "В L4 Anycast/NLB-балансировщиках маршрутизация UDP/443 должна учитывать байты DCID, иначе при смене IP клиента балансировщик отправит пакеты на другой бэкенд!", "quic.dcid", "indigo")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_quic_tap_dcid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = "Миграция соединения при смене Wi-Fi -> 5G",
                    promptRu = "В TCP сессия привязана к 4-tuple (IP+Port), поэтому при смене сети она рвётся. Нажмите на поле QUIC-заголовка, которое позволяет сохранять соединение и маршрутизировать его на нужный бэкенд даже после смены IP клиента:",
                    targetFieldId = "q_dcid",
                    postMortemRu = "Destination Connection ID (DCID) идентифицирует QUIC-сессию независимо от IP и UDP-порта источника (Connection Migration)."
                ),
                PacketDissectChallenge(
                    id = "ch_quic_decode_ver",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = "Минимальный размер QUIC Initial пакета",
                    promptRu = "Чтобы предотвратить UDP Amplification DDoS и сразу проверить путь MTU, RFC 9000 обязывает клиента дополнять (padding) UDP payload первого `QUIC Initial` пакета минимум до скольких байт?",
                    highlightBytes = 0..4,
                    expectedAnswers = listOf("1200", "1200 bytes", "1200 байт"),
                    inputHint = "Введите минимальный размер в байтах",
                    postMortemRu = "RFC 9000 Section 14.1 требует минимум 1200 байт UDP payload для пакетов Initial, что сразу гарантирует работу с базовым IPv6/QUIC MTU и исключает усиление трафика до подтверждения адреса клиента."
                ),
                PacketDissectChallenge(
                    id = "ch_quic_flip_header",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = "Соберите старший байт QUIC Long Initial Header",
                    promptRu = "Соберите старший байт флагов пакета `QUIC Initial`: Long Header (`Form=1`), `Fixed=1`, тип пакета `Initial` (код 0), `Reserved=0` и 4-байтная длина Packet Number (`PN=3` в младших 2 битах):",
                    registerTitle = "Byte 0: QUIC Long Header Flags",
                    bitLabels = listOf("Form", "Fix", "Type1", "Type0", "Res1", "Res0", "PN1", "PN0"),
                    targetBitMask = 0xC3,
                    postMortemRu = "Form(128) + Fix(64) + PN1(2) + PN0(1) = `0xC3` (двоичное `1100_0011`), что ровно соответствует первому байту `c3` в нашем hex-дампе!"
                )
            )
        )
    )

    fun findById(id: String): ProtocolBlueprint? = protocols.firstOrNull { it.id == id }
}

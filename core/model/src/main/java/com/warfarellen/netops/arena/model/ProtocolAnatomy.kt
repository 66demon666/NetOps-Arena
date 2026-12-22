package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

@Immutable
data class HeaderField(
    val id: String,
    val name: String,
    val shortLabel: String,
    val bitOffsetLabel: String,
    val bitWidthWeight: Float, // within 32-bit row
    val byteIndices: IntRange,
    val sampleDecodedValue: String,
    val descriptionRu: String,
    val failurePitfallRu: String,
    val wiresharkFilter: String,
    val accentTag: String = "cyan"
)

@Immutable
data class HeaderRow(
    val wordLabel: String,
    val fields: List<HeaderField>
)

enum class PacketChallengeKind {
    TAP_FIELD,   // Нажать на нужное поле прямо на битовой сетке заголовка
    DECODE_HEX,  // Прочитать hex-дамп и ввести декодированное значение
    FLIP_BITS    // Собрать байт флагов, переключая отдельные биты 0/1
}

@Immutable
data class PacketDissectChallenge(
    val id: String,
    val kind: PacketChallengeKind,
    val title: String,
    val promptRu: String,
    val highlightBytes: IntRange = IntRange.EMPTY,
    val targetFieldId: String? = null,
    val expectedAnswers: List<String> = emptyList(),
    val inputHint: String = "",
    val registerTitle: String = "",
    val bitLabels: List<String> = emptyList(), // 8 bits MSB (bit 7) -> LSB (bit 0)
    val targetBitMask: Int = 0,
    val postMortemRu: String
)

@Immutable
data class ProtocolBlueprint(
    val id: String,
    val name: String,
    val layerBadge: String,
    val rfcRef: String,
    val domain: NetworkDomain,
    val summaryRu: String,
    val sampleBytes: List<String>,
    val rows: List<HeaderRow>,
    val challenges: List<PacketDissectChallenge>,
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val sourceLabel: String = "Built-in"
) {
    fun findField(fieldId: String): HeaderField? =
        rows.flatMap { it.fields }.firstOrNull { it.id == fieldId }
}

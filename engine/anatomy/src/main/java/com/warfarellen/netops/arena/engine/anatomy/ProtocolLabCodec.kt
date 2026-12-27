package com.warfarellen.netops.arena.engine.anatomy

import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.HeaderField
import com.warfarellen.netops.arena.model.HeaderRow
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.PacketChallengeKind
import com.warfarellen.netops.arena.model.PacketDissectChallenge
import com.warfarellen.netops.arena.model.ProtocolBlueprint
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Serializes and parses Wire Lab [ProtocolBlueprint] items so users can add, edit,
 * override, and restore protocol headers, hex dumps, and dissect challenges.
 */
object ProtocolLabCodec {

    fun toJson(protocol: ProtocolBlueprint): String {
        val root = JSONObject()
        root.put("id", protocol.id)
        root.put("name", protocol.name)
        root.put("layerBadge", protocol.layerBadge)
        root.put("rfcRef", protocol.rfcRef)
        root.put("domain", protocol.domain.name)
        root.put("summaryRu", protocol.summaryRu)
        root.put("sampleBytes", JSONArray(protocol.sampleBytes))

        val rowsArr = JSONArray()
        protocol.rows.forEach { row ->
            val fieldsArr = JSONArray()
            row.fields.forEach { f ->
                fieldsArr.put(
                    JSONObject()
                        .put("id", f.id)
                        .put("name", f.name)
                        .put("shortLabel", f.shortLabel)
                        .put("bitOffsetLabel", f.bitOffsetLabel)
                        .put("bitWidthWeight", f.bitWidthWeight.toDouble())
                        .put("byteStart", f.byteIndices.first)
                        .put("byteEnd", f.byteIndices.last)
                        .put("sampleDecodedValue", f.sampleDecodedValue)
                        .put("descriptionRu", f.descriptionRu)
                        .put("failurePitfallRu", f.failurePitfallRu)
                        .put("wiresharkFilter", f.wiresharkFilter)
                        .put("accentTag", f.accentTag)
                )
            }
            rowsArr.put(
                JSONObject()
                    .put("wordLabel", row.wordLabel)
                    .put("fields", fieldsArr)
            )
        }
        root.put("rows", rowsArr)

        val chArr = JSONArray()
        protocol.challenges.forEach { ch ->
            val obj = JSONObject()
                .put("id", ch.id)
                .put("kind", ch.kind.name)
                .put("title", ch.title)
                .put("promptRu", ch.promptRu)
                .put("postMortemRu", ch.postMortemRu)
            if (!ch.highlightBytes.isEmpty()) {
                obj.put("highlightStart", ch.highlightBytes.first)
                obj.put("highlightEnd", ch.highlightBytes.last)
            }
            ch.targetFieldId?.let { obj.put("targetFieldId", it) }
            if (ch.expectedAnswers.isNotEmpty()) {
                obj.put("expectedAnswers", JSONArray(ch.expectedAnswers))
            }
            if (ch.inputHint.isNotBlank()) obj.put("inputHint", ch.inputHint)
            if (ch.registerTitle.isNotBlank()) obj.put("registerTitle", ch.registerTitle)
            if (ch.bitLabels.isNotEmpty()) obj.put("bitLabels", JSONArray(ch.bitLabels))
            if (ch.targetBitMask != 0 || ch.kind == PacketChallengeKind.FLIP_BITS) {
                obj.put("targetBitMask", ch.targetBitMask)
            }
            chArr.put(obj)
        }
        root.put("challenges", chArr)
        return root.toString(2)
    }

    fun parseJson(
        raw: String,
        fallbackDomain: NetworkDomain = NetworkDomain.MODERN_PROTOCOLS,
        fallbackId: String? = null,
        isCustom: Boolean = true,
        isOverridden: Boolean = false,
        sourceLabel: String = "Custom"
    ): Result<ProtocolBlueprint> {
        return try {
            val clean = extractJsonObject(raw)
            if (clean.isBlank()) {
                return Result.failure(IllegalArgumentException(AppText.get(R.string.device_empty_protocol_json)))
            }
            val root = JSONObject(clean)
            val id = root.optString("id").trim().ifBlank {
                fallbackId ?: "proto_custom_${java.util.UUID.randomUUID().toString().take(8)}"
            }
            val name = root.optString("name").trim()
            if (name.isBlank()) {
                return Result.failure(IllegalArgumentException(AppText.get(R.string.device_enter_a_protocol_name_name)))
            }
            val layerBadge = root.optString("layerBadge").trim().ifBlank { "L4 • Custom" }
            val rfcRef = root.optString("rfcRef").trim().ifBlank { "Custom RFC" }
            val domain = parseDomain(root.optString("domain"), fallbackDomain)
            val summaryRu = root.optString("summaryRu").trim().ifBlank { AppText.get(R.string.device_custom_dissection_of_the_header, name) }

            val rawBytes = jsonArrayToStrings(root.optJSONArray("sampleBytes"))
            val sampleBytes = rawBytes.map { byteStr ->
                val cleanHex = byteStr.removePrefix("0x").removePrefix("0X").trim().uppercase(Locale.US)
                val parsed = cleanHex.toIntOrNull(16)?.coerceIn(0, 255) ?: 0
                "%02X".format(Locale.US, parsed)
            }.ifEmpty { listOf("45", "00", "00", "28") }

            val maxByteIdx = (sampleBytes.size - 1).coerceAtLeast(0)
            val rowsArr = root.optJSONArray("rows") ?: JSONArray()
            val rows = buildList {
                for (rIdx in 0 until rowsArr.length()) {
                    val rowObj = rowsArr.optJSONObject(rIdx) ?: continue
                    val wordLabel = rowObj.optString("wordLabel").trim().ifBlank { "Word ${rIdx + 1}" }
                    val fieldsArr = rowObj.optJSONArray("fields") ?: JSONArray()
                    val fields = buildList {
                        for (fIdx in 0 until fieldsArr.length()) {
                            val fObj = fieldsArr.optJSONObject(fIdx) ?: continue
                            val fId = fObj.optString("id").trim().ifBlank { "f_${rIdx}_${fIdx}" }
                            val fName = fObj.optString("name").trim().ifBlank { "Field ${fIdx + 1}" }
                            val bStart = fObj.optInt("byteStart", 0).coerceIn(0, maxByteIdx)
                            val bEnd = fObj.optInt("byteEnd", bStart).coerceIn(bStart, maxByteIdx)
                            add(
                                HeaderField(
                                    id = fId,
                                    name = fName,
                                    shortLabel = fObj.optString("shortLabel").trim().ifBlank { fName.take(10) },
                                    bitOffsetLabel = fObj.optString("bitOffsetLabel").trim().ifBlank { "0..7" },
                                    bitWidthWeight = fObj.optDouble("bitWidthWeight", 8.0).toFloat().coerceAtLeast(1f),
                                    byteIndices = bStart..bEnd,
                                    sampleDecodedValue = fObj.optString("sampleDecodedValue").trim().ifBlank { "0x00" },
                                    descriptionRu = fObj.optString("descriptionRu").trim().ifBlank { fName },
                                    failurePitfallRu = fObj.optString("failurePitfallRu").trim().ifBlank { AppText.get(R.string.device_check_that_the_field_is_correct) },
                                    wiresharkFilter = fObj.optString("wiresharkFilter").trim().ifBlank { "frame" },
                                    accentTag = fObj.optString("accentTag").trim().ifBlank { "cyan" }
                                )
                            )
                        }
                    }
                    if (fields.isNotEmpty()) {
                        add(HeaderRow(wordLabel = wordLabel, fields = fields))
                    }
                }
            }.ifEmpty {
                listOf(
                    HeaderRow(
                        wordLabel = "Bytes 0–${maxByteIdx}",
                        fields = listOf(
                            HeaderField(
                                id = "hdr_main",
                                name = name,
                                shortLabel = name.take(10),
                                bitOffsetLabel = "0..31",
                                bitWidthWeight = 32f,
                                byteIndices = 0..maxByteIdx.coerceAtMost(3),
                                sampleDecodedValue = sampleBytes.take(4).joinToString(" "),
                                descriptionRu = summaryRu,
                                failurePitfallRu = AppText.get(R.string.device_check_field_lengths_and_byte_order_big),
                                wiresharkFilter = "frame",
                                accentTag = "cyan"
                            )
                        )
                    )
                )
            }

            val allFieldIds = rows.flatMap { it.fields }.map { it.id }.toSet()
            val chArr = root.optJSONArray("challenges") ?: JSONArray()
            val challenges = buildList {
                for (cIdx in 0 until chArr.length()) {
                    val cObj = chArr.optJSONObject(cIdx) ?: continue
                    val kind = PacketChallengeKind.entries.firstOrNull {
                        it.name.equals(cObj.optString("kind").trim(), ignoreCase = true)
                    } ?: PacketChallengeKind.TAP_FIELD

                    val rawTarget = cObj.optString("targetFieldId").trim().takeIf { it.isNotBlank() }
                    val resolvedTarget = if (kind == PacketChallengeKind.TAP_FIELD) {
                        rawTarget?.takeIf { it in allFieldIds } ?: allFieldIds.firstOrNull()
                    } else null

                    val hStart = if (cObj.has("highlightStart")) cObj.optInt("highlightStart", 0).coerceIn(0, maxByteIdx) else -1
                    val hEnd = if (cObj.has("highlightEnd") && hStart >= 0) cObj.optInt("highlightEnd", hStart).coerceIn(hStart, maxByteIdx) else hStart
                    val highlight = if (hStart >= 0) hStart..hEnd else IntRange.EMPTY

                    val bitLabels = jsonArrayToStrings(cObj.optJSONArray("bitLabels")).let { list ->
                        if (kind == PacketChallengeKind.FLIP_BITS && list.size != 8) {
                            listOf("B7", "B6", "B5", "B4", "B3", "B2", "B1", "B0")
                        } else list
                    }

                    val expected = jsonArrayToStrings(cObj.optJSONArray("expectedAnswers"))
                    if (kind == PacketChallengeKind.DECODE_HEX && expected.isEmpty()) continue

                    add(
                        PacketDissectChallenge(
                            id = cObj.optString("id").trim().ifBlank { "${id}_c_${cIdx + 1}" },
                            kind = kind,
                            title = cObj.optString("title").trim().ifBlank { AppText.get(R.string.device_dissection, cIdx + 1) },
                            promptRu = cObj.optString("promptRu").trim().ifBlank { AppText.get(R.string.device_study_the_bit_grid_and_give_an_exact) },
                            highlightBytes = highlight,
                            targetFieldId = resolvedTarget,
                            expectedAnswers = expected,
                            inputHint = cObj.optString("inputHint", ""),
                            registerTitle = cObj.optString("registerTitle", ""),
                            bitLabels = bitLabels,
                            targetBitMask = cObj.optInt("targetBitMask", 0).coerceIn(0, 255),
                            postMortemRu = cObj.optString("postMortemRu").trim().ifBlank { AppText.get(R.string.device_check_the_field_offset_and_the_hex_bytes) }
                        )
                    )
                }
            }

            Result.success(
                ProtocolBlueprint(
                    id = id,
                    name = name,
                    layerBadge = layerBadge,
                    rfcRef = rfcRef,
                    domain = domain,
                    summaryRu = summaryRu,
                    sampleBytes = sampleBytes,
                    rows = rows,
                    challenges = challenges,
                    isCustom = isCustom,
                    isOverridden = isOverridden,
                    sourceLabel = sourceLabel
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(AppText.get(R.string.device_could_not_parse_the_protocol_json, e.message)))
        }
    }

    private fun parseDomain(raw: String, fallback: NetworkDomain): NetworkDomain {
        return NetworkDomain.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: fallback
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    private fun extractJsonObject(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
    }
}

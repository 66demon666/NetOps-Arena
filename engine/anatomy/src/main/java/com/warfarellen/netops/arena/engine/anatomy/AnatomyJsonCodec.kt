package com.warfarellen.netops.arena.engine.anatomy

import com.warfarellen.netops.arena.model.AppText
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes and parses inline switch/router hardware process anatomy embeds
 * so both built-in reference guides and AI-generated modules can attach
 * interactive ASIC/Control-Plane diagrams directly inside the Reference Manual.
 */
object AnatomyJsonCodec {

    fun toJson(spec: AnatomyEmbedSpec): String {
        val sc = spec.scenario
        val root = JSONObject()
        root.put("architectureType", spec.architectureType.name)
        if (spec.customTitleRu.isNotBlank()) {
            root.put("customTitleRu", spec.customTitleRu)
        }
        val scObj = JSONObject()
        scObj.put("id", sc.id)
        scObj.put("titleRu", sc.titleRu)
        scObj.put("subtitleRu", sc.subtitleRu)
        scObj.put("outcome", sc.outcome.name)
        scObj.put("checkQuestionRu", sc.checkQuestionRu)
        scObj.put("checkTargetComponentId", sc.checkTargetComponentId)
        scObj.put("checkExplanationRu", sc.checkExplanationRu)

        val stepsArr = JSONArray()
        sc.steps.forEach { st ->
            stepsArr.put(
                JSONObject()
                    .put("stepIndex", st.stepIndex)
                    .put("componentId", st.componentId)
                    .put("actionTitleRu", st.actionTitleRu)
                    .put("detailRu", st.detailRu)
                    .put("packetBadge", st.packetBadge)
                    .put("l2HeaderSummary", st.l2HeaderSummary)
                    .put("l3HeaderSummary", st.l3HeaderSummary)
                    .put("pathKind", st.pathKind.name)
                    .put("stepLatencyNs", st.stepLatencyNs)
                    .put("activeTableRowsHighlight", JSONArray(st.activeTableRowsHighlight))
            )
        }
        scObj.put("steps", stepsArr)

        val tablesArr = JSONArray()
        sc.hardwareTables.forEach { tbl ->
            val rowsArr = JSONArray()
            tbl.rows.forEach { r ->
                rowsArr.put(
                    JSONObject()
                        .put("cells", JSONArray(r.cells))
                        .put("isHighlighted", r.isHighlighted)
                        .put("isAlert", r.isAlert)
                )
            }
            tablesArr.put(
                JSONObject()
                    .put("tableTitleRu", tbl.tableTitleRu)
                    .put("columns", JSONArray(tbl.columns))
                    .put("rows", rowsArr)
            )
        }
        scObj.put("hardwareTables", tablesArr)
        root.put("scenario", scObj)
        return root.toString(2)
    }

    fun parseAnatomyEmbedJson(
        raw: String,
        engine: DeviceAnatomyContract = ModularDeviceAnatomyEngine(),
        fallbackType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2
    ): Result<AnatomyEmbedSpec> {
        return try {
            val clean = extractJsonObject(raw)
            if (clean.isBlank()) {
                return Result.failure(IllegalArgumentException(AppText.get(R.string.device_empty_anatomy_diagram_json)))
            }
            val root = JSONObject(clean)
            val archType = parseArchType(root.optString("architectureType"), fallbackType)
            val archSpec = engine.getArchitecture(archType)
            val validIds = archSpec.components.map { it.id }.toSet()
            val fallbackComponentId = archSpec.components.firstOrNull { it.plane == HardwarePlane.DATA_PLANE }?.id
                ?: archSpec.components.first().id

            val scObj = root.optJSONObject("scenario") ?: root
            val scenarioId = scObj.optString("id").ifBlank { "custom_anatomy_${java.util.UUID.randomUUID().toString().take(8)}" }
            val titleRu = scObj.optString("titleRu").ifBlank { root.optString("titleRu").ifBlank { AppText.get(R.string.device_processing_in_the_asic_cpu) } }
            val subtitleRu = scObj.optString("subtitleRu").ifBlank { AppText.get(R.string.device_a_packets_way_through_the_hardware_blocks) }
            val outcome = parseOutcome(scObj.optString("outcome"), PacketFlowOutcome.FAST_PATH)

            val stepsArr = scObj.optJSONArray("steps") ?: JSONArray()
            val steps = buildList {
                for (i in 0 until stepsArr.length()) {
                    val item = stepsArr.optJSONObject(i) ?: continue
                    val rawCompId = item.optString("componentId").trim()
                    val resolvedCompId = resolveComponentId(rawCompId, archSpec, validIds, fallbackComponentId)
                    val actionTitle = item.optString("actionTitleRu").ifBlank { AppText.get(R.string.device_stage, i + 1) }
                    val detail = item.optString("detailRu").ifBlank { actionTitle }
                    add(
                        PacketStepState(
                            stepIndex = i,
                            componentId = resolvedCompId,
                            actionTitleRu = actionTitle,
                            detailRu = detail,
                            packetBadge = item.optString("packetBadge").ifBlank { "STEP ${i + 1}" }.take(14),
                            l2HeaderSummary = item.optString("l2HeaderSummary").ifBlank { "L2 Header State" },
                            l3HeaderSummary = item.optString("l3HeaderSummary").ifBlank { "L3/Control State" },
                            pathKind = parseOutcome(item.optString("pathKind"), outcome),
                            stepLatencyNs = item.optInt("stepLatencyNs", 120).coerceAtLeast(10),
                            activeTableRowsHighlight = jsonArrayToStrings(item.optJSONArray("activeTableRowsHighlight"))
                        )
                    )
                }
            }
            if (steps.isEmpty()) {
                return Result.failure(IllegalArgumentException(AppText.get(R.string.device_an_anatomy_diagram_needs_at_least_1_step)))
            }

            val tablesArr = scObj.optJSONArray("hardwareTables") ?: JSONArray()
            val tables = buildList {
                for (tIdx in 0 until tablesArr.length()) {
                    val tblObj = tablesArr.optJSONObject(tIdx) ?: continue
                    val cols = jsonArrayToStrings(tblObj.optJSONArray("columns"))
                    val rowsArr = tblObj.optJSONArray("rows") ?: JSONArray()
                    val rows = buildList {
                        for (rIdx in 0 until rowsArr.length()) {
                            val rObj = rowsArr.optJSONObject(rIdx) ?: continue
                            val cells = jsonArrayToStrings(rObj.optJSONArray("cells"))
                            if (cells.isNotEmpty()) {
                                add(
                                    HardwareTableRow(
                                        cells = cells,
                                        isHighlighted = rObj.optBoolean("isHighlighted", false),
                                        isAlert = rObj.optBoolean("isAlert", false)
                                    )
                                )
                            }
                        }
                    }
                    if (cols.isNotEmpty() && rows.isNotEmpty()) {
                        add(
                            HardwareTableSnapshot(
                                tableTitleRu = tblObj.optString("tableTitleRu").ifBlank { AppText.get(R.string.device_asic_hardware_table) },
                                columns = cols,
                                rows = rows
                            )
                        )
                    }
                }
            }

            val rawTargetId = scObj.optString("checkTargetComponentId").trim()
            val targetCompId = resolveComponentId(rawTargetId, archSpec, validIds, steps.last().componentId)

            val parsedScenario = PacketTraversalScenario(
                id = scenarioId,
                titleRu = titleRu,
                subtitleRu = subtitleRu,
                outcome = outcome,
                steps = steps,
                hardwareTables = tables,
                checkQuestionRu = scObj.optString("checkQuestionRu")
                    .ifBlank { AppText.get(R.string.device_tap_the_key_hardware_block_that_makes_the) },
                checkTargetComponentId = targetCompId,
                checkExplanationRu = scObj.optString("checkExplanationRu")
                    .ifBlank { AppText.get(R.string.device_check_the_role_of_the_chosen_block_between) }
            )

            Result.success(
                AnatomyEmbedSpec(
                    architectureType = archType,
                    customTitleRu = root.optString("customTitleRu", ""),
                    scenario = parsedScenario
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(AppText.get(R.string.device_could_not_parse_the_anatomy_diagram, e.message)))
        }
    }

    fun scenarioToJson(
        architectureType: DeviceArchitectureType,
        scenario: PacketTraversalScenario
    ): String {
        return toJson(
            AnatomyEmbedSpec(
                architectureType = architectureType,
                customTitleRu = "",
                scenario = scenario
            )
        )
    }

    fun parseScenarioJson(
        raw: String,
        fallbackType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
        engine: DeviceAnatomyContract = ModularDeviceAnatomyEngine(),
        isCustom: Boolean = true,
        isOverridden: Boolean = false,
        sourceLabel: String = "Custom"
    ): Result<Pair<DeviceArchitectureType, PacketTraversalScenario>> {
        return parseAnatomyEmbedJson(
            raw = raw,
            engine = engine,
            fallbackType = fallbackType
        ).map { spec ->
            spec.architectureType to spec.scenario.copy(
                isCustom = isCustom,
                isOverridden = isOverridden,
                sourceLabel = sourceLabel
            )
        }
    }

    fun buildPromptComponentCatalog(engine: DeviceAnatomyContract = ModularDeviceAnatomyEngine()): String {
        return engine.getAllArchitectures().joinToString("\n") { arch ->
            val ids = arch.components.joinToString(", ") { "${it.id} (${it.shortTitle}, ${it.plane.name})" }
            "- ${arch.type.name}: [$ids]"
        }
    }

    private fun resolveComponentId(
        raw: String,
        arch: DeviceArchitectureSpec,
        validIds: Set<String>,
        fallback: String
    ): String {
        if (raw in validIds) return raw
        val lower = raw.lowercase()
        val partial = arch.components.firstOrNull {
            it.id.lowercase().contains(lower) ||
                lower.contains(it.shortTitle.lowercase())
        }
        return partial?.id ?: fallback
    }

    private fun parseArchType(raw: String, fallback: DeviceArchitectureType): DeviceArchitectureType {
        return DeviceArchitectureType.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: fallback
    }

    private fun parseOutcome(raw: String, fallback: PacketFlowOutcome): PacketFlowOutcome {
        return PacketFlowOutcome.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: fallback
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotBlank()) add(v)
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

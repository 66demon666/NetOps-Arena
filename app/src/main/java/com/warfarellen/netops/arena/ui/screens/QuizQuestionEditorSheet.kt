package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.ChipFlow
import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizQuestionEditorSheet(
    uiState: NetOpsUiState,
    initialQuestion: ChallengeQuestion?,
    topologyEngine: TopologyEngineContract,
    onDismiss: () -> Unit,
    onSave: (ChallengeQuestion) -> Unit,
    onGenerateOrEditWithAi: (
        instruction: String,
        existing: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ) -> Unit,
    onConsumeAiDraft: () -> Unit,
    /** Tells which task this editor is open for (null = a new one) and when it closes. */
    onShown: (shown: Boolean, questionId: String?) -> Unit = { _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultCatId = uiState.categories.firstOrNull()?.id ?: "ROUTING_L3"
    val defaultTopicId = uiState.topicMastery.firstOrNull { it.topic.categoryId == defaultCatId }?.topic?.id
        ?: uiState.topicMastery.firstOrNull()?.topic?.id
        ?: "bgp_path"

    var questionId by remember(initialQuestion?.id) {
        mutableStateOf(initialQuestion?.id ?: "q_custom_${java.util.UUID.randomUUID().toString().take(8)}")
    }
    var categoryId by remember(initialQuestion?.id) {
        mutableStateOf(initialQuestion?.categoryId ?: defaultCatId)
    }
    var topicId by remember(initialQuestion?.id) {
        mutableStateOf(initialQuestion?.topicId ?: defaultTopicId)
    }
    var difficulty by remember(initialQuestion?.id) {
        mutableIntStateOf(initialQuestion?.difficulty ?: 2)
    }
    var challengeType by remember(initialQuestion?.id) {
        mutableStateOf(initialQuestion?.challengeType ?: ChallengeType.EXACT_INPUT)
    }
    var title by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.title.orEmpty()) }
    var scenario by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.scenario.orEmpty()) }
    var cliOutput by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.cliOutput.orEmpty()) }
    var inputHint by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.inputHint.orEmpty()) }
    var expectedAnswersRaw by remember(initialQuestion?.id) {
        mutableStateOf(initialQuestion?.expectedAnswers?.joinToString("\n").orEmpty())
    }
    var postMortem by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.postMortem.orEmpty()) }
    var standardRef by remember(initialQuestion?.id) { mutableStateOf(initialQuestion?.standardRef ?: "RFC / NetOps Best Practice") }

    val matchPairs = remember(initialQuestion?.id) {
        mutableStateListOf<Pair<String, String>>().apply {
            val existing = initialQuestion?.matchPairs.orEmpty()
            if (existing.isNotEmpty()) addAll(existing)
            else {
                add(AppText.get(R.string.quiz_question_editor_termin_port_a) to AppText.get(R.string.quiz_question_editor_znachenie_rfc_a))
                add(AppText.get(R.string.quiz_question_editor_termin_port_b) to AppText.get(R.string.quiz_question_editor_znachenie_rfc_b))
            }
        }
    }

    val sequenceSteps = remember(initialQuestion?.id) {
        mutableStateListOf<String>().apply {
            val opts = initialQuestion?.options.orEmpty()
            val order = initialQuestion?.correctOrderIndices.orEmpty()
            if (opts.size >= 3 && order.size == opts.size) {
                order.forEach { idx -> add(opts.getOrElse(idx) { "" }) }
            } else if (opts.size >= 3) {
                addAll(opts)
            } else {
                add(AppText.get(R.string.quiz_question_editor_etap_1))
                add(AppText.get(R.string.quiz_question_editor_etap_2))
                add(AppText.get(R.string.quiz_question_editor_etap_3))
            }
        }
    }

    val faultHops = remember(initialQuestion?.id) {
        mutableStateListOf<TopologyHop>().apply {
            val existing = initialQuestion?.topologyHops.orEmpty()
            if (existing.isNotEmpty()) {
                existing.forEach { add(it.copy(status = HopStatus.OK)) }
            } else {
                add(TopologyHop("Client", "10.0.1.10", HopStatus.OK))
                add(TopologyHop("Edge-FW", "Inspect", HopStatus.OK))
                add(TopologyHop("Core-RTR", "BGP/OSPF", HopStatus.OK))
            }
        }
    }
    var faultHopIdx by remember(initialQuestion?.id) {
        mutableIntStateOf((initialQuestion?.faultHopIndex ?: 1).coerceAtLeast(0))
    }

    var topoGraphJson by remember(initialQuestion?.id) {
        mutableStateOf(
            initialQuestion?.topologyGraph?.let { topologyEngine.exportJson(it) }
                ?: topologyEngine.exportJson(starterEditorTopology())
        )
    }
    var topoObjectiveJson by remember(initialQuestion?.id) {
        mutableStateOf(
            initialQuestion?.topologyObjective?.let { topologyEngine.exportObjectiveObject(it).toString(2) }
                ?: topologyEngine.exportObjectiveObject(starterEditorObjective()).toString(2)
        )
    }

    var aiInstruction by remember { mutableStateOf("") }
    var aiAppliedNotice by remember { mutableStateOf(false) }
    var validationMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(initialQuestion?.id) {
        onShown(true, initialQuestion?.id)
        onDispose { onShown(false, null) }
    }

    // Apply AI-generated draft directly into the interactive fields for user review
    LaunchedEffect(uiState.quizEditorAiDraft) {
        val draft = uiState.quizEditorAiDraft ?: return@LaunchedEffect
        challengeType = draft.challengeType
        difficulty = draft.difficulty.coerceIn(1, 3)
        title = draft.title
        scenario = draft.scenario
        cliOutput = draft.cliOutput.orEmpty()
        inputHint = draft.inputHint
        expectedAnswersRaw = draft.expectedAnswers.joinToString("\n")
        postMortem = draft.postMortem
        standardRef = draft.standardRef

        if (draft.matchPairs.isNotEmpty()) {
            matchPairs.clear()
            matchPairs.addAll(draft.matchPairs)
        }
        if (draft.options.size >= 3) {
            sequenceSteps.clear()
            if (draft.correctOrderIndices.size == draft.options.size) {
                draft.correctOrderIndices.forEach { idx -> sequenceSteps.add(draft.options.getOrElse(idx) { "" }) }
            } else {
                sequenceSteps.addAll(draft.options)
            }
        }
        if (draft.topologyHops.size >= 2) {
            faultHops.clear()
            draft.topologyHops.forEach { faultHops.add(it.copy(status = HopStatus.OK)) }
            faultHopIdx = draft.faultHopIndex.coerceIn(0, faultHops.lastIndex)
        }
        draft.topologyGraph?.let { g ->
            topoGraphJson = topologyEngine.exportJson(g)
        }
        draft.topologyObjective?.let { obj ->
            topoObjectiveJson = topologyEngine.exportObjectiveObject(obj).toString(2)
        }
        aiAppliedNotice = true
        onConsumeAiDraft()
    }

    val filteredTopics = remember(uiState.topicMastery, categoryId) {
        uiState.topicMastery.map { it.topic }.filter { it.categoryId == categoryId }.ifEmpty {
            uiState.topicMastery.map { it.topic }
        }
    }

    fun buildCurrentDraftForSave(sourceLabel: String): ChallengeQuestion? {
        val cleanTitle = title.trim()
        val cleanScenario = scenario.trim()
        if (cleanTitle.isEmpty() || cleanScenario.isEmpty()) {
            validationMessage = AppText.get(R.string.quiz_question_editor_ukazhite_nazvanie_i_tekst)
            return null
        }

        val resolvedDomain = uiState.categories.firstOrNull { it.id == categoryId }?.builtInDomain
            ?: NetworkDomain.MODERN_PROTOCOLS

        val finalExpected = expectedAnswersRaw
            .split("\n", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        when (challengeType) {
            ChallengeType.EXACT_INPUT -> {
                if (finalExpected.isEmpty()) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_dobavte_hotya_by_odin)
                    return null
                }
                val leak = finalExpected.firstOrNull { ans ->
                    val norm = ans.lowercase().trim()
                    norm.length >= 3 && (inputHint.lowercase().contains(norm) || cleanScenario.lowercase().contains("($norm)"))
                }
                if (leak != null) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_podskazka_ili_scenariy_ne, leak)
                    return null
                }
            }
            ChallengeType.MATCH_PAIRS -> {
                if (matchPairs.count { it.first.isNotBlank() && it.second.isNotBlank() } < 2) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_zapolnite_minimum_2_nepustye)
                    return null
                }
            }
            ChallengeType.ORDERED_SEQUENCE -> {
                if (sequenceSteps.count { it.isNotBlank() } < 3) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_dobavte_minimum_3_nepustyh)
                    return null
                }
            }
            ChallengeType.TOPOLOGY_FAULT_TAP -> {
                if (faultHops.size < 2 || faultHopIdx !in faultHops.indices) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_ukazhite_minimum_2_uzla)
                    return null
                }
            }
            ChallengeType.TOPOLOGY_BUILD -> {
                val parsedG = topologyEngine.fromJson(topoGraphJson, cleanTitle).getOrElse {
                    validationMessage = AppText.get(R.string.quiz_question_editor_nekorrektnyy_json_grafa, it.message)
                    return null
                }
                val parsedObj = runCatching {
                    topologyEngine.parseObjectiveObject(JSONObject(topoObjectiveJson))
                }.getOrNull()
                if (parsedObj == null) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_nekorrektnyy_json_pravil_proverki)
                    return null
                }
                val minNodesRequired = if (parsedObj.allowAddNode) 2 else 3
                if (parsedG.nodes.size < minNodesRequired) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_v_topologii_dolzhno_byt, minNodesRequired)
                    return null
                }
                val initialEval = topologyEngine.evaluateObjective(parsedG, parsedObj)
                if (initialEval.passed) {
                    validationMessage = AppText.get(R.string.quiz_question_editor_startovyy_graf_uzhe_reshen)
                    return null
                }
            }
        }

        val cleanPairs = matchPairs.filter { it.first.isNotBlank() && it.second.isNotBlank() }
        val cleanSeq = sequenceSteps.map { it.trim() }.filter { it.isNotBlank() }
        val builtGraph = if (challengeType == ChallengeType.TOPOLOGY_BUILD) {
            topologyEngine.fromJson(topoGraphJson, cleanTitle).getOrNull()
        } else null
        val builtObj = if (challengeType == ChallengeType.TOPOLOGY_BUILD) {
            runCatching { topologyEngine.parseObjectiveObject(JSONObject(topoObjectiveJson)) }.getOrNull()
        } else null

        val modeTag = initialQuestion?.modeTag ?: when (challengeType) {
            ChallengeType.TOPOLOGY_BUILD -> GameMode.TOPOLOGY_LAB
            ChallengeType.TOPOLOGY_FAULT_TAP -> GameMode.PACKET_PATH
            ChallengeType.MATCH_PAIRS -> GameMode.PROTOCOL_BLITZ
            else -> GameMode.HARDCORE_LAB
        }

        return ChallengeQuestion(
            id = questionId,
            domain = resolvedDomain,
            categoryId = categoryId,
            topicId = topicId,
            modeTag = modeTag,
            difficulty = difficulty.coerceIn(1, 3),
            challengeType = challengeType,
            title = cleanTitle,
            scenario = cleanScenario,
            cliOutput = cliOutput.trim().takeIf { it.isNotBlank() },
            topologyHops = if (challengeType == ChallengeType.TOPOLOGY_FAULT_TAP) faultHops.toList() else emptyList(),
            options = if (challengeType == ChallengeType.ORDERED_SEQUENCE) cleanSeq else emptyList(),
            expectedAnswers = if (challengeType == ChallengeType.EXACT_INPUT) finalExpected else emptyList(),
            inputHint = inputHint.trim(),
            correctOrderIndices = if (challengeType == ChallengeType.ORDERED_SEQUENCE) cleanSeq.indices.toList() else emptyList(),
            matchPairs = if (challengeType == ChallengeType.MATCH_PAIRS) cleanPairs else emptyList(),
            faultHopIndex = if (challengeType == ChallengeType.TOPOLOGY_FAULT_TAP) faultHopIdx else -1,
            topologyGraph = builtGraph,
            topologyObjective = builtObj,
            postMortem = postMortem.trim().ifBlank { AppText.get(R.string.quiz_question_editor_razberiterfc_cli_kriterii_i) },
            standardRef = standardRef.trim().ifBlank { "NetOps Engineering Standard" },
            isCustom = initialQuestion?.isCustom ?: true,
            isOverridden = initialQuestion != null && !initialQuestion.isCustom,
            sourceLabel = sourceLabel
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initialQuestion == null) stringResource(R.string.quiz_question_editor_novaya_zadacha_bez_vybora) else stringResource(R.string.quiz_question_editor_redaktirovanie_zadachi),
                style = MaterialTheme.typography.headlineSmall
            )

            // AI Assistant Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.quiz_question_editor_ai_redaktor_kviza),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = aiInstruction,
                        onValueChange = { aiInstruction = it },
                        label = { Text(stringResource(R.string.quiz_question_editor_instrukciya_dlya_neyroseti)) },
                        placeholder = {
                            Text(
                                when {
                                    challengeType == ChallengeType.TOPOLOGY_BUILD ->
                                        stringResource(R.string.quiz_question_editor_napr_postroit_s_nulya)
                                    initialQuestion == null ->
                                        stringResource(R.string.quiz_question_editor_napr_zadacha_l3_na)
                                    else ->
                                        stringResource(R.string.quiz_question_editor_napr_uslozhni_scenariy_uberi)
                                }
                            )
                        },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_editor_ai_input")
                    )
                    OutlinedButton(
                        onClick = {
                            val domain = uiState.categories.firstOrNull { it.id == categoryId }?.builtInDomain
                                ?: NetworkDomain.MODERN_PROTOCOLS
                            onGenerateOrEditWithAi(
                                aiInstruction,
                                initialQuestion,
                                domain,
                                categoryId,
                                topicId,
                                challengeType,
                                difficulty
                            )
                        },
                        enabled = uiState.aiConfig.isConfigured && !uiState.isAiEditingQuestion && aiInstruction.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_editor_ai_run_btn")
                    ) {
                        if (uiState.isAiEditingQuestion) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.quiz_question_editor_ai_gotovit_chernovik))
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (initialQuestion == null) stringResource(R.string.quiz_question_editor_sgenerirovat_cherez_ai) else stringResource(R.string.quiz_question_editor_pererabotat_cherez_ai))
                        }
                    }
                    if (!uiState.aiConfig.isConfigured) {
                        Text(
                            text = stringResource(R.string.quiz_question_editor_nastroyte_api_klyuch_vo),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    if (aiAppliedNotice) {
                        Text(
                            text = stringResource(R.string.quiz_question_editor_chernovik_ai_zagruzhen_v),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    uiState.quizEditorAiError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Type & Difficulty
            Text(stringResource(R.string.quiz_question_editor_mehanika_proverki_bez_variantov), style = MaterialTheme.typography.labelMedium)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChallengeType.entries.forEach { t ->
                    FilterChip(
                        selected = challengeType == t,
                        onClick = { challengeType = t },
                        label = { Text(challengeTypeShortLabel(t)) },
                        modifier = Modifier.testTag("quiz_editor_type_${t.name}")
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.quiz_question_editor_slozhnost), style = MaterialTheme.typography.labelMedium)
                (1..3).forEach { lvl ->
                    FilterChip(
                        selected = difficulty == lvl,
                        onClick = { difficulty = lvl },
                        label = { Text("L$lvl") }
                    )
                }
            }

            // Category & Topic
            Text(stringResource(R.string.quiz_question_editor_kategoriya), style = MaterialTheme.typography.labelMedium)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uiState.categories.forEach { cat ->
                    FilterChip(
                        selected = categoryId == cat.id,
                        onClick = {
                            categoryId = cat.id
                            val firstInCat = uiState.topicMastery.firstOrNull { it.topic.categoryId == cat.id }?.topic?.id
                            if (firstInCat != null) topicId = firstInCat
                        },
                        label = { Text(cat.shortCode) }
                    )
                }
            }

            Text(stringResource(R.string.quiz_question_editor_tema), style = MaterialTheme.typography.labelMedium)
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filteredTopics.forEach { t ->
                    FilterChip(
                        selected = topicId == t.id,
                        onClick = { topicId = t.id },
                        label = { Text(t.shortLabel) }
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.quiz_question_editor_zagolovok_zadachi)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quiz_editor_title")
            )
            OutlinedTextField(
                value = scenario,
                onValueChange = { scenario = it },
                label = { Text(stringResource(R.string.quiz_question_editor_inzhenernyy_scenariy_bez_utechki)) },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quiz_editor_scenario")
            )
            OutlinedTextField(
                value = cliOutput,
                onValueChange = { cliOutput = it },
                label = { Text(stringResource(R.string.quiz_question_editor_vyvod_cli_damp_neobyazatelno)) },
                minLines = 2,
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                modifier = Modifier.fillMaxWidth()
            )

            // Typed Answer Editors
            when (challengeType) {
                ChallengeType.EXACT_INPUT -> {
                    OutlinedTextField(
                        value = expectedAnswersRaw,
                        onValueChange = { expectedAnswersRaw = it },
                        label = { Text(stringResource(R.string.quiz_question_editor_dopustimye_tochnye_otvety_po)) },
                        placeholder = { Text("10.24.18.64/26\nshow bgp summary") },
                        minLines = 2,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_editor_expected_answers")
                    )
                    OutlinedTextField(
                        value = inputHint,
                        onValueChange = { inputHint = it },
                        label = { Text(stringResource(R.string.quiz_question_editor_podskazka_formata_bez_samogo)) },
                        placeholder = { Text(stringResource(R.string.quiz_question_editor_format_ipv4_prefiks_ili)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ChallengeType.MATCH_PAIRS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.quiz_question_editor_pary_sopostavleniya_1_k, matchPairs.size), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { matchPairs.add(AppText.get(R.string.quiz_question_editor_klyuch, matchPairs.size + 1) to AppText.get(R.string.quiz_question_editor_znachenie, matchPairs.size + 1)) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.quiz_question_editor_para))
                        }
                    }
                    matchPairs.forEachIndexed { idx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = pair.first,
                                onValueChange = { matchPairs[idx] = it to pair.second },
                                label = { Text(stringResource(R.string.quiz_question_editor_levo, idx + 1)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = pair.second,
                                onValueChange = { matchPairs[idx] = pair.first to it },
                                label = { Text(stringResource(R.string.quiz_question_editor_pravo, idx + 1)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (matchPairs.size > 2) {
                                IconButton(onClick = { matchPairs.removeAt(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.quiz_question_editor_udalit_paru), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                ChallengeType.ORDERED_SEQUENCE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.quiz_question_editor_etapy_v_pravilnom_poryadke, sequenceSteps.size), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { sequenceSteps.add(AppText.get(R.string.quiz_question_editor_etap, sequenceSteps.size + 1)) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.quiz_question_editor_shag))
                        }
                    }
                    sequenceSteps.forEachIndexed { idx, stepText ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = stepText,
                                onValueChange = { sequenceSteps[idx] = it },
                                label = { Text(stringResource(R.string.quiz_question_editor_shag_2, idx + 1)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (sequenceSteps.size > 3) {
                                IconButton(onClick = { sequenceSteps.removeAt(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.quiz_question_editor_udalit_shag), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                ChallengeType.TOPOLOGY_FAULT_TAP -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.quiz_question_editor_uzly_puti_trassirovki_vyberite), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { faultHops.add(TopologyHop("Node-${faultHops.size + 1}", "Hop", HopStatus.OK)) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.quiz_question_editor_hop))
                        }
                    }
                    faultHops.forEachIndexed { idx, hop ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = faultHopIdx == idx,
                                onClick = { faultHopIdx = idx },
                                label = { Text(if (faultHopIdx == idx) stringResource(R.string.quiz_question_editor_sboy) else "#${idx + 1}") }
                            )
                            OutlinedTextField(
                                value = hop.label,
                                onValueChange = { faultHops[idx] = hop.copy(label = it) },
                                label = { Text(stringResource(R.string.challenge_session_uzel)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = hop.role,
                                onValueChange = { faultHops[idx] = hop.copy(role = it) },
                                label = { Text(stringResource(R.string.quiz_question_editor_rol)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (faultHops.size > 2) {
                                IconButton(onClick = {
                                    faultHops.removeAt(idx)
                                    if (faultHopIdx >= faultHops.size) faultHopIdx = faultHops.lastIndex
                                }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.quiz_question_editor_udalit_uzel), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                ChallengeType.TOPOLOGY_BUILD -> {
                    val livePreviewLines = remember(topoGraphJson, topoObjectiveJson) {
                        val g = topologyEngine.fromJson(topoGraphJson, "Preview").getOrNull()
                        val obj = runCatching {
                            topologyEngine.parseObjectiveObject(JSONObject(topoObjectiveJson))
                        }.getOrNull()
                        val labels = g?.nodes?.associate { it.id to it.label }.orEmpty()
                        obj?.describeRequirementsRu(labels).orEmpty()
                    }
                    if (livePreviewLines.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.quiz_question_editor_predprosmotr_trebovaniy_tz, livePreviewLines.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                livePreviewLines.forEach { line ->
                                    Text("• $line", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = topoGraphJson,
                        onValueChange = { topoGraphJson = it },
                        label = { Text(stringResource(R.string.quiz_question_editor_json_topologii_nodes_links)) },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = topoObjectiveJson,
                        onValueChange = { topoObjectiveJson = it },
                        label = { Text(stringResource(R.string.quiz_question_editor_json_kriteriev_ocenki_topologyobjective)) },
                        minLines = 3,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            OutlinedTextField(
                value = standardRef,
                onValueChange = { standardRef = it },
                label = { Text(stringResource(R.string.quiz_question_editor_standart_rfc)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = postMortem,
                onValueChange = { postMortem = it },
                label = { Text(stringResource(R.string.quiz_question_editor_razbor_posle_otveta_post)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            validationMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.manual_anatomy_embed_section_otmena))
                }
                Button(
                    onClick = {
                        validationMessage = null
                        val built = buildCurrentDraftForSave(
                            sourceLabel = if (aiAppliedNotice) "AI Editor" else "Manual Edit"
                        )
                        if (built != null) {
                            onSave(built)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quiz_editor_save_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.quiz_question_editor_sohranit_zadachu), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

private fun starterEditorTopology(): TopologyGraph = TopologyGraph(
    id = "custom_topo_task",
    title = AppText.get(R.string.quiz_question_editor_otkazoustoychivyy_kanal_filiala),
    description = AppText.get(R.string.quiz_question_editor_vosstanovite_svyaz_r1_edge),
    nodes = listOf(
        TopologyNodeSpec("r1", "R1-Edge", "OSPF Area 0", TopologyNodeType.ROUTER, 0.18f, 0.50f, HopStatus.OK, config = TopologyDeviceConfig(ospfArea = 0)),
        TopologyNodeSpec("sw1", "Core-SW", "L2/L3", TopologyNodeType.SWITCH, 0.50f, 0.50f, HopStatus.OK, config = TopologyDeviceConfig(vlanId = 100)),
        TopologyNodeSpec("srv", "App-SRV", "Target", TopologyNodeType.SERVER, 0.82f, 0.50f, HopStatus.OK, config = TopologyDeviceConfig(vlanId = 100))
    ),
    links = listOf(
        TopologyLinkSpec("l1", "r1", "sw1", "10G", 10, TopologyLinkStatus.UP),
        TopologyLinkSpec("l2", "sw1", "srv", "10G", 10, TopologyLinkStatus.DOWN)
    )
)

private fun starterEditorObjective(): TopologyObjective = TopologyObjective(
    sourceNodeId = "r1",
    targetNodeId = "srv",
    forbidCycles = true,
    minLinkDisjointPaths = 1,
    allowAddLink = true,
    allowDeleteLink = false,
    allowToggleLink = true,
    allowEditNodeConfig = true
)

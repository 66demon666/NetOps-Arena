package com.warfarellen.netops.arena.data

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiCacheMode
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.ai.CurriculumArticleDto
import com.warfarellen.netops.arena.data.ai.CurriculumQuestionDto
import com.warfarellen.netops.arena.data.ai.CurriculumTopicDto
import com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.data.content.FieldManualBank
import com.warfarellen.netops.arena.data.content.ProtocolHeaderBank
import com.warfarellen.netops.arena.data.content.TheoryBank
import com.warfarellen.netops.arena.data.content.TopicMapBank
import com.warfarellen.netops.arena.data.local.CustomArticleEntity
import com.warfarellen.netops.arena.data.local.CustomCategoryEntity
import com.warfarellen.netops.arena.data.local.CustomLabItemEntity
import com.warfarellen.netops.arena.data.local.CustomQuestionEntity
import com.warfarellen.netops.arena.data.local.CustomTopicEntity
import com.warfarellen.netops.arena.data.local.EngineerNoteEntity
import com.warfarellen.netops.arena.data.local.EngineerProfileEntity
import com.warfarellen.netops.arena.data.local.NetOpsDao
import com.warfarellen.netops.arena.data.local.QuestionProgressEntity
import com.warfarellen.netops.arena.data.local.SavedTopologyEntity
import com.warfarellen.netops.arena.data.local.TopicSkillEntity
import com.warfarellen.netops.arena.data.local.ContentKind
import com.warfarellen.netops.arena.data.local.ContentRevisionCodec
import com.warfarellen.netops.arena.data.local.ContentRevisionEntity
import com.warfarellen.netops.arena.engine.quiz.AdaptiveSkill
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.data.local.SkillEvidenceEntity
import com.warfarellen.netops.arena.model.Specialization
import com.warfarellen.netops.arena.data.local.SessionHistoryEntity
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureSpec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.anatomy.PacketTraversalScenario
import com.warfarellen.netops.arena.engine.anatomy.ProtocolLabCodec
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.ProtocolBlueprint
import com.warfarellen.netops.arena.model.LevelPolicy
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicProgressRecord
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.model.TopologyObjective
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Whether a question came from AI and was saved by itself. Its label is in the language the app had then. */
fun isAiCached(id: String, sourceLabel: String): Boolean =
    id.startsWith("ai_cache_") || AI_CACHE_LABELS.any { sourceLabel.startsWith(it, ignoreCase = true) }

private val AI_CACHE_LABELS = listOf("AI Кеш", "AI cache")

class NetOpsRepository(
    private val dao: NetOpsDao,
    private val engines: NetOpsEngines = NetOpsEngines()
) {
    // Lazy: the app creates the repository while it starts, and these read every built-in lesson. See ContentWarmUp.
    val builtInCategoryIds: Set<String> = NetworkDomain.entries.map { it.name }.toSet()
    val builtInTopicIds: Set<String> by lazy { TopicMapBank.topics.map { it.id }.toSet() }
    val builtInQuestionIds: Set<String> get() = builtInQuestionById.keys
    private val builtInQuestionById: Map<String, ChallengeQuestion> by lazy { ChallengeBank.allQuestions.associateBy { it.id } }
    private val allBuiltInArticles: List<ManualArticle> by lazy {
        TheoryBank.articles + FieldManualBank.articles +
            com.warfarellen.netops.arena.data.content.course.CourseBank.articles
    }
    val builtInArticleIds: Set<String> get() = builtInArticleById.keys
    private val builtInArticleById: Map<String, ManualArticle> by lazy { allBuiltInArticles.associateBy { it.id } }
    val builtInProtocolIds: Set<String> get() = builtInProtocolById.keys
    private val builtInProtocolById: Map<String, ProtocolBlueprint> by lazy { ProtocolHeaderBank.protocols.associateBy { it.id } }
    val builtInAnatomyScenarioIds: Set<String> by lazy {
        engines.anatomy.getAllArchitectures().flatMap { arch -> arch.scenarios.map { it.id } }.toSet()
    }

    val profileFlow: Flow<EngineerProfileEntity> = dao.observeProfile().map {
        it ?: EngineerProfileEntity()
    }

    val progressListFlow: Flow<List<QuestionProgressEntity>> = dao.observeAllQuestionProgress()

    val recentSessionsFlow: Flow<List<SessionHistoryEntity>> = dao.observeRecentSessions()

    val notesFlow: Flow<List<EngineerNoteEntity>> = dao.observeNotes()

    val customCategoriesFlow: Flow<List<CustomCategoryEntity>> = dao.observeCustomCategories()

    val customTopicsFlow: Flow<List<CustomTopicEntity>> = dao.observeCustomTopics()

    val customQuestionsFlow: Flow<List<CustomQuestionEntity>> = dao.observeCustomQuestions()

    val customArticlesFlow: Flow<List<CustomArticleEntity>> = dao.observeCustomArticles()

    val customLabItemsFlow: Flow<List<CustomLabItemEntity>> = dao.observeCustomLabItems()

    val topicSkillsFlow: Flow<List<com.warfarellen.netops.arena.data.local.TopicSkillEntity>> = dao.observeTopicSkills()

    val revisionCountFlow: Flow<Int> = dao.observeRevisionCount()

    fun sessionsSinceFlow(fromMillis: Long): Flow<List<SessionHistoryEntity>> = dao.observeSessionsSince(fromMillis)

    val savedTopologiesFlow: Flow<List<SavedTopologyEntity>> = dao.observeSavedTopologies()

    /** The player's calendar day: streaks and the daily set roll over at local midnight, not at 00:00 UTC. */
    fun currentEpochDay(): Long = com.warfarellen.netops.arena.model.localEpochDay()

    /** One database transaction on the IO dispatcher: a read-modify-write cannot be interleaved or half-stored. */
    private suspend fun <T> atomic(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        val result = java.util.concurrent.atomic.AtomicReference<T>()
        dao.inTransaction { result.set(block()) }
        result.get()
    }

    suspend fun ensureProfileInitialized() = atomic {
        if (dao.getProfileOnce() == null) {
            dao.upsertProfile(
                EngineerProfileEntity(
                    id = 1,
                    callsign = "NetOps-01",
                    xp = 0,
                    streakDays = 1,
                    lastPlayedEpochDay = 0L
                )
            )
        }
    }

    fun mergeCategories(customCategories: List<CustomCategoryEntity>): List<CategoryInfo> {
        if (customCategories.isEmpty()) {
            return NetworkDomain.entries.map { domain ->
                CategoryInfo(
                    id = domain.name,
                    titleRu = domain.titleRu,
                    shortCode = domain.shortCode,
                    subtitleRu = domain.subtitleRu,
                    isCustom = false,
                    isOverridden = false,
                    builtInDomain = domain,
                    sourceLabel = "Built-in",
                    trackTags = Specialization.defaultTagsFor(domain)
                )
            }
        }
        val customById = customCategories.associateBy { it.id }
        val builtIn = NetworkDomain.entries.mapNotNull { domain ->
            val override = customById[domain.name]
            if (override?.isDeleted == true) {
                null
            } else {
                CategoryInfo(
                    id = domain.name,
                    titleRu = override?.titleRu ?: domain.titleRu,
                    shortCode = override?.shortCode ?: domain.shortCode,
                    subtitleRu = override?.subtitleRu ?: domain.subtitleRu,
                    isCustom = false,
                    isOverridden = override != null,
                    builtInDomain = domain,
                    sourceLabel = override?.sourceLabel ?: "Built-in",
                    trackTags = Specialization.resolveTags(Specialization.defaultTagsFor(domain), override?.trackTagsCsv.orEmpty())
                )
            }
        }
        val extra = customCategories
            .filter { it.id !in builtInCategoryIds && !it.isDeleted }
            .map { c ->
                CategoryInfo(
                    id = c.id,
                    titleRu = c.titleRu,
                    shortCode = c.shortCode,
                    subtitleRu = c.subtitleRu,
                    isCustom = true,
                    isOverridden = false,
                    builtInDomain = null,
                    sourceLabel = c.sourceLabel,
                    trackTags = Specialization.resolveTags(emptySet(), c.trackTagsCsv)
                )
            }
        return builtIn + extra
    }

    fun mergeTopics(
        customTopics: List<CustomTopicEntity>,
        categories: List<CategoryInfo>
    ): List<TopicNode> {
        val catById = categories.associateBy { it.id }
        val customById = customTopics.associateBy { it.id }

        val builtInMerged = TopicMapBank.topics.mapNotNull { base ->
            val override = customById[base.id]
            if (override?.isDeleted == true) {
                null
            } else {
                val catId = override?.categoryId ?: base.domain.name
                val catInfo = catById[catId]
                val fallbackDomain = catInfo?.builtInDomain ?: base.domain
                TopicNode(
                    id = base.id,
                    domain = fallbackDomain,
                    categoryId = catId,
                    categoryTitle = catInfo?.titleRu ?: fallbackDomain.titleRu,
                    categoryShortCode = catInfo?.shortCode ?: fallbackDomain.shortCode,
                    tier = override?.tier ?: base.tier,
                    titleRu = override?.titleRu ?: base.titleRu,
                    shortLabel = override?.shortLabel ?: base.shortLabel,
                    descriptionRu = override?.descriptionRu ?: base.descriptionRu,
                    prerequisites = if (override != null && override.prerequisitesCsv.isNotBlank()) {
                        override.prerequisitesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    } else base.prerequisites,
                    isCustom = false,
                    isOverridden = override != null,
                    sourceLabel = override?.sourceLabel ?: "Built-in",
                    linkedProtocolId = override?.linkedProtocolId ?: base.linkedProtocolId
                )
            }
        }

        val extra = customTopics
            .filter { it.id !in builtInTopicIds && !it.isDeleted }
            .map { t ->
                val catInfo = catById[t.categoryId]
                val domain = catInfo?.builtInDomain ?: NetworkDomain.MODERN_PROTOCOLS
                TopicNode(
                    id = t.id,
                    domain = domain,
                    categoryId = t.categoryId,
                    categoryTitle = catInfo?.titleRu ?: t.categoryId,
                    categoryShortCode = catInfo?.shortCode ?: t.categoryId.take(8),
                    tier = t.tier.coerceIn(1, 3),
                    titleRu = t.titleRu,
                    shortLabel = t.shortLabel,
                    descriptionRu = t.descriptionRu,
                    prerequisites = t.prerequisitesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                    isCustom = true,
                    isOverridden = false,
                    sourceLabel = t.sourceLabel,
                    linkedProtocolId = t.linkedProtocolId
                )
            }

        return builtInMerged + extra
    }

    fun mergeQuestions(
        customQuestions: List<CustomQuestionEntity>,
        categories: List<CategoryInfo>,
        /** Tasks of deleted topics stay stored for a restore, but nothing shows or asks them. */
        deletedTopics: Set<String> = emptySet()
    ): List<ChallengeQuestion> = allQuestions(customQuestions, categories).withoutTopics(deletedTopics) { it.topicId }

    private inline fun <T> List<T>.withoutTopics(deleted: Set<String>, topicOf: (T) -> String?): List<T> =
        if (deleted.isEmpty()) this else filterNot { topicOf(it) in deleted }

    fun deletedTopicIds(customTopics: List<CustomTopicEntity>): Set<String> = customTopics.filter { it.isDeleted }.mapTo(HashSet()) { it.id }

    suspend fun deletedTopicIds(): Set<String> = withContext(Dispatchers.IO) { deletedTopicIds(dao.getCustomTopicsOnce()) }

    private fun allQuestions(customQuestions: List<CustomQuestionEntity>, categories: List<CategoryInfo>): List<ChallengeQuestion> {
        if (customQuestions.isEmpty()) return ChallengeBank.allQuestions
        val catById = categories.associateBy { it.id }
        val customById = customQuestions.associateBy { it.id }

        val builtInMerged = ChallengeBank.allQuestions.mapNotNull { base ->
            val override = customById[base.id]
            when {
                override == null -> base
                override.isDeleted -> null
                else -> convertEntityToQuestion(override, catById, baseOverride = base) ?: base
            }
        }

        val extraCustom = customQuestions
            .filter { it.id !in builtInQuestionIds && !it.isDeleted }
            .mapNotNull { q -> convertEntityToQuestion(q, catById, baseOverride = null) }

        return builtInMerged + extraCustom
    }

    private fun convertEntityToQuestion(
        q: CustomQuestionEntity,
        catById: Map<String, CategoryInfo>,
        baseOverride: ChallengeQuestion?
    ): ChallengeQuestion? {
        val domain = catById[q.categoryId]?.builtInDomain ?: baseOverride?.domain ?: NetworkDomain.MODERN_PROTOCOLS
        val parsedType = runCatching { ChallengeType.valueOf(q.challengeTypeName) }.getOrNull()
            ?: return null
        val options = parseJsonStringList(q.optionsJson)
        val expected = parseJsonStringList(q.expectedAnswersJson)
        val orderIndices = q.correctOrderCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
        val topoBundle = parseCustomTopologyBundle(q.topologyJson)
        val matchPairs = if (parsedType == ChallengeType.MATCH_PAIRS &&
            options.size >= 2 && options.size == expected.size
        ) {
            options.zip(expected)
        } else {
            emptyList()
        }

        if (parsedType == ChallengeType.EXACT_INPUT && expected.isEmpty()) return null
        if (parsedType == ChallengeType.MATCH_PAIRS && matchPairs.isEmpty()) return null
        if (parsedType == ChallengeType.ORDERED_SEQUENCE &&
            (options.size < 3 || orderIndices.size != options.size)
        ) return null

        val resolvedHops = topoBundle.hops.ifEmpty { baseOverride?.topologyHops.orEmpty() }
        val resolvedFaultIdx = if (topoBundle.faultHopIndex >= 0) topoBundle.faultHopIndex else (baseOverride?.faultHopIndex ?: -1)
        val resolvedGraph = topoBundle.graph ?: baseOverride?.topologyGraph
        val resolvedObj = topoBundle.objective ?: baseOverride?.topologyObjective
        if (parsedType == ChallengeType.TOPOLOGY_BUILD && (resolvedGraph == null || resolvedObj == null)) {
            return null
        }

        return ChallengeQuestion(
            id = q.id,
            domain = domain,
            categoryId = q.categoryId,
            topicId = q.topicId,
            modeTag = baseOverride?.modeTag ?: when (parsedType) {
                ChallengeType.TOPOLOGY_BUILD -> GameMode.TOPOLOGY_LAB
                ChallengeType.TOPOLOGY_FAULT_TAP -> GameMode.PACKET_PATH
                ChallengeType.MATCH_PAIRS -> GameMode.PROTOCOL_BLITZ
                else -> GameMode.HARDCORE_LAB
            },
            difficulty = q.difficulty.coerceIn(1, 3),
            challengeType = parsedType,
            title = q.title,
            scenario = q.scenario,
            cliOutput = q.cliOutput,
            topologyHops = resolvedHops,
            options = if (parsedType == ChallengeType.MATCH_PAIRS) emptyList() else options,
            expectedAnswers = if (parsedType == ChallengeType.MATCH_PAIRS) emptyList() else expected,
            inputHint = q.inputHint,
            correctOrderIndices = orderIndices,
            matchPairs = matchPairs,
            faultHopIndex = resolvedFaultIdx,
            topologyGraph = resolvedGraph,
            topologyObjective = resolvedObj,
            postMortem = q.postMortem,
            standardRef = q.standardRef,
            isCustom = baseOverride == null,
            isOverridden = baseOverride != null,
            sourceLabel = q.sourceLabel,
            lessonStepKey = q.lessonStepKey
        )
    }

    fun questionToEntity(
        question: ChallengeQuestion,
        isDeleted: Boolean = false,
        sourceLabelOverride: String? = null
    ): CustomQuestionEntity {
        val optionsJson = if (question.challengeType == ChallengeType.MATCH_PAIRS) {
            JSONArray(question.matchPairs.map { it.first }).toString()
        } else {
            JSONArray(question.options).toString()
        }
        val expectedJson = if (question.challengeType == ChallengeType.MATCH_PAIRS) {
            JSONArray(question.matchPairs.map { it.second }).toString()
        } else {
            JSONArray(question.expectedAnswers).toString()
        }

        val topoObj = JSONObject()
        var hasTopo = false
        question.topologyGraph?.let { graph ->
            topoObj.put("topologyGraph", JSONObject(engines.topology.exportJson(graph)))
            hasTopo = true
        }
        question.topologyObjective?.let { objective ->
            topoObj.put("topologyObjective", engines.topology.exportObjectiveObject(objective))
            hasTopo = true
        }
        if (question.topologyHops.isNotEmpty()) {
            val hopsArr = JSONArray()
            question.topologyHops.forEach { hop ->
                hopsArr.put(
                    JSONObject()
                        .put("label", hop.label)
                        .put("role", hop.role)
                        .put("status", hop.status.name)
                )
            }
            topoObj.put("topologyHops", hopsArr)
            topoObj.put("faultHopIndex", question.faultHopIndex)
            hasTopo = true
        }

        return CustomQuestionEntity(
            id = question.id,
            categoryId = question.categoryId,
            topicId = question.topicId,
            difficulty = question.difficulty.coerceIn(1, 3),
            challengeTypeName = question.challengeType.name,
            title = question.title,
            scenario = question.scenario,
            cliOutput = question.cliOutput,
            optionsJson = optionsJson,
            correctIndex = 0,
            correctIndicesCsv = "",
            expectedAnswersJson = expectedJson,
            inputHint = question.inputHint,
            correctOrderCsv = question.correctOrderIndices.joinToString(","),
            topologyJson = if (hasTopo) topoObj.toString() else "",
            postMortem = question.postMortem,
            standardRef = question.standardRef,
            sourceLabel = sourceLabelOverride ?: question.sourceLabel,
            isDeleted = isDeleted,
            lessonStepKey = question.lessonStepKey
        )
    }

    fun mergeManualArticles(
        customArticles: List<CustomArticleEntity>,
        categories: List<CategoryInfo>,
        deletedTopics: Set<String> = emptySet()
    ): List<ManualArticle> = allArticles(customArticles, categories).withoutTopics(deletedTopics) { it.topicId }

    private fun allArticles(customArticles: List<CustomArticleEntity>, categories: List<CategoryInfo>): List<ManualArticle> {
        if (customArticles.isEmpty()) return allBuiltInArticles
        val catById = categories.associateBy { it.id }
        val customById = customArticles.associateBy { it.id }
        val builtInMerged = allBuiltInArticles.mapNotNull { base ->
            val override = customById[base.id]
            when {
                override == null -> base
                override.isDeleted -> null
                else -> {
                    val catInfo = catById[override.categoryId]
                    val resolvedSection = ManualSection.entries.firstOrNull {
                        it.name.equals(override.sectionName, ignoreCase = true)
                    } ?: base.section
                    ManualArticle(
                        id = base.id,
                        domain = catInfo?.builtInDomain ?: base.domain,
                        categoryId = override.categoryId,
                        topicId = override.topicId.ifBlank { base.topicId },
                        section = resolvedSection,
                        title = override.title.ifBlank { base.title },
                        summary = override.summary.ifBlank { base.summary },
                        cliSnippet = override.cliSnippet.ifBlank { base.cliSnippet },
                        keyPoints = parseJsonStringList(override.keyPointsJson).ifEmpty { base.keyPoints },
                        sources = parseJsonStringList(override.sourcesJson).ifEmpty { base.sources },
                        anatomyScenarioId = base.anatomyScenarioId,
                        anatomyEmbedJson = override.anatomyJson.ifBlank { base.anatomyEmbedJson },
                        isCustom = false,
                        isOverridden = true,
                        sourceLabel = override.sourceLabel,
                        sections = com.warfarellen.netops.arena.model.LessonSectionsCodec.decode(override.sectionsJson).ifEmpty { base.sections }
                    )
                }
            }
        }
        val extra = customArticles
            .filter { it.id !in builtInArticleIds && !it.isDeleted }
            .map { art ->
                val catInfo = catById[art.categoryId]
                val resolvedSection = ManualSection.entries.firstOrNull {
                    it.name.equals(art.sectionName, ignoreCase = true)
                } ?: ManualSection.GUIDE
                ManualArticle(
                    id = art.id,
                    domain = catInfo?.builtInDomain ?: NetworkDomain.MODERN_PROTOCOLS,
                    categoryId = art.categoryId,
                    topicId = art.topicId.takeIf { it.isNotBlank() },
                    section = resolvedSection,
                    title = art.title,
                    summary = art.summary,
                    cliSnippet = art.cliSnippet,
                    keyPoints = parseJsonStringList(art.keyPointsJson),
                    sources = parseJsonStringList(art.sourcesJson),
                    anatomyScenarioId = null,
                    anatomyEmbedJson = art.anatomyJson,
                    isCustom = true,
                    isOverridden = false,
                    sourceLabel = art.sourceLabel,
                    sections = com.warfarellen.netops.arena.model.LessonSectionsCodec.decode(art.sectionsJson)
                )
            }
        return extra + builtInMerged
    }

    fun mergeProtocols(customLabItems: List<CustomLabItemEntity>): List<ProtocolBlueprint> {
        val protocolItems = customLabItems.filter { it.kind == LAB_KIND_PROTOCOL }
        if (protocolItems.isEmpty()) return ProtocolHeaderBank.protocols
        val byId = protocolItems.associateBy { it.id }

        val builtInMerged = ProtocolHeaderBank.protocols.mapNotNull { base ->
            val override = byId[base.id]
            when {
                override == null -> base
                override.isDeleted -> null
                else -> ProtocolLabCodec.parseJson(
                    raw = override.payloadJson,
                    fallbackDomain = base.domain,
                    fallbackId = base.id,
                    isCustom = false,
                    isOverridden = true,
                    sourceLabel = override.sourceLabel
                ).getOrDefault(base)
            }
        }
        val extra = protocolItems
            .filter { it.id !in builtInProtocolIds && !it.isDeleted }
            .mapNotNull { item ->
                val fallbackDomain = NetworkDomain.entries.firstOrNull { it.name == item.parentKey }
                    ?: NetworkDomain.MODERN_PROTOCOLS
                ProtocolLabCodec.parseJson(
                    raw = item.payloadJson,
                    fallbackDomain = fallbackDomain,
                    fallbackId = item.id,
                    isCustom = true,
                    isOverridden = false,
                    sourceLabel = item.sourceLabel
                ).getOrNull()
            }
        return extra + builtInMerged
    }

    fun mergeAnatomyArchitectures(customLabItems: List<CustomLabItemEntity>): List<DeviceArchitectureSpec> {
        val baseArchitectures = engines.anatomy.getAllArchitectures()
        val scenarioItems = customLabItems.filter { it.kind == LAB_KIND_ANATOMY_SCENARIO }
        if (scenarioItems.isEmpty()) return baseArchitectures

        val byId = scenarioItems.associateBy { it.id }
        return baseArchitectures.map { arch ->
            val builtInMerged = arch.scenarios.mapNotNull { base ->
                val override = byId[base.id]
                when {
                    override == null -> base
                    override.isDeleted -> null
                    else -> AnatomyJsonCodec.parseScenarioJson(
                        raw = override.payloadJson,
                        fallbackType = arch.type,
                        engine = engines.anatomy,
                        isCustom = false,
                        isOverridden = true,
                        sourceLabel = override.sourceLabel
                    ).getOrNull()?.second?.copy(id = base.id) ?: base
                }
            }
            val extra = scenarioItems
                .filter { it.id !in builtInAnatomyScenarioIds && !it.isDeleted && it.parentKey == arch.type.name }
                .mapNotNull { item ->
                    AnatomyJsonCodec.parseScenarioJson(
                        raw = item.payloadJson,
                        fallbackType = arch.type,
                        engine = engines.anatomy,
                        isCustom = true,
                        isOverridden = false,
                        sourceLabel = item.sourceLabel
                    ).getOrNull()?.second?.copy(id = item.id)
                }
            arch.copy(scenarios = extra + builtInMerged)
        }
    }

    fun toProgressRecords(progressList: List<QuestionProgressEntity>): Map<String, TopicProgressRecord> =
        // A bookmark on a task that was never answered also creates a row; it is not an attempt.
        progressList.filter { it.attempts > 0 }.associate { entity ->
            entity.questionId to TopicProgressRecord(
                questionId = entity.questionId,
                attempts = entity.attempts,
                correctCount = entity.correctCount,
                lastResultCorrect = entity.lastResultCorrect,
                nextReviewAtMillis = entity.nextReviewAtMillis
            )
        }

    fun computeTopicMastery(
        progressList: List<QuestionProgressEntity>,
        topics: List<TopicNode> = TopicMapBank.topics,
        allQuestions: List<ChallengeQuestion> = ChallengeBank.allQuestions,
        nowMillis: Long = System.currentTimeMillis()
    ): List<TopicMasteryState> = engines.quiz.computeTopicMastery(
        topics = topics,
        allQuestions = allQuestions,
        progressById = toProgressRecords(progressList),
        nowMillis = nowMillis
    )

    suspend fun buildQuestionSet(
        mode: GameMode,
        focusDomain: NetworkDomain? = null,
        focusCategoryId: String? = null,
        focusTopicId: String? = null,
        difficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
        count: Int = 5,
        /** Only tasks of exactly this difficulty (1..3) of [focusTopicId]: no neighbouring levels or topics, even if few remain. */
        exactLevel: Int? = null,
        /** Percent of saved AI tasks, null = no preference. */
        aiShare: Int? = null
    ): List<ChallengeQuestion> = withContext(Dispatchers.Default) {
        if (mode == GameMode.SUBNET_BLITZ) {
            return@withContext engines.subnet.generateSubnetBlitzSession(count = count, difficulty = difficulty)
        }

        val snapshot = withContext(Dispatchers.IO) {
            DbSnapshotOnce(
                allProgress = dao.getAllQuestionProgressOnce(),
                profile = dao.getProfileOnce() ?: EngineerProfileEntity(),
                customCats = dao.getCustomCategoriesOnce(),
                customTopics = dao.getCustomTopicsOnce(),
                customQs = dao.getCustomQuestionsOnce(),
                skills = dao.getTopicSkillsOnce()
            )
        }

        val progressById = toProgressRecords(snapshot.allProgress)
        val categories = mergeCategories(snapshot.customCats)
        val mergedTopics = mergeTopics(snapshot.customTopics, categories)
        val allQuestions = mergeQuestions(snapshot.customQs, categories, deletedTopicIds(snapshot.customTopics))

        // Offline variety: fresh tasks generated from built-in course facts join the pool,
        // drawn only from course sections up to the level being played.
        val factLevel = if (difficulty == QuizDifficulty.ADAPTIVE) {
            val ratings = snapshot.skills.map { it.rating }
            if (ratings.isEmpty()) 1 else LevelPolicy.of(EngineerLevel.fromRating(ratings.average())).factMaxLevel
        } else LevelPolicy.forDifficulty(difficulty).factMaxLevel
        val factTasks = when {
            focusTopicId != null -> com.warfarellen.netops.arena.data.content.course.FactTaskGenerator.forTopic(focusTopicId, count = 6, maxLevel = factLevel)
            mode == GameMode.TRACK_DRILL || mode == GameMode.DAILY_INCIDENT -> mergedTopics.flatMap {
                com.warfarellen.netops.arena.data.content.course.FactTaskGenerator.forTopic(it.id, count = 1, maxLevel = factLevel)
            }
            else -> emptyList()
        }

        val candidates = (allQuestions + factTasks).let { all ->
            if (exactLevel == null) all else all.filter { it.difficulty == exactLevel && (focusTopicId == null || it.topicId == focusTopicId) }
        }
        if (candidates.isEmpty()) return@withContext emptyList()

        engines.quiz.selectPrioritizedQuestions(
            mode = mode,
            allQuestions = candidates,
            mergedTopics = mergedTopics,
            progressById = progressById,
            profileXp = snapshot.profile.xp,
            focusDomain = focusDomain,
            focusCategoryId = focusCategoryId,
            focusTopicId = focusTopicId,
            difficulty = difficulty,
            count = count,
            todayEpochDay = currentEpochDay(),
            nowMillis = System.currentTimeMillis(),
            topicRatings = snapshot.skills.associate { it.topicId to it.rating },
            preferredCategoryIds = Specialization.fromName(snapshot.profile.specialization)
                .takeIf { it != Specialization.GENERALIST }
                ?.trackCategoryIds(categories).orEmpty(),
            aiShare = aiShare
        )
    }

    private data class DbSnapshotOnce(
        val allProgress: List<QuestionProgressEntity>,
        val profile: EngineerProfileEntity,
        val customCats: List<CustomCategoryEntity>,
        val customTopics: List<CustomTopicEntity>,
        val customQs: List<CustomQuestionEntity>,
        val skills: List<TopicSkillEntity> = emptyList()
    )

    // ==================== CONFIGURABLE AI QUIZ & TOPOLOGY TASK CACHING ====================

    private fun normalizeTitleKey(title: String): String =
        title.trim().lowercase(Locale.ROOT).replace(WHITESPACE, " ")

    /** Null when the text names no topic: the rating of a topic must not move because of a task about something else. */
    private fun resolveBestTopic(
        question: ChallengeQuestion,
        focusHint: String,
        mergedTopics: List<TopicNode>,
        trackCategoryIds: Set<String> = emptySet()
    ): TopicNode? {
        val existingExact = mergedTopics.firstOrNull { it.id == question.topicId }
        if (existingExact != null) return existingExact

        val haystack = "${focusHint.lowercase(Locale.ROOT)} ${question.title.lowercase(Locale.ROOT)} ${question.scenario.lowercase(Locale.ROOT)}"
        return mergedTopics.mapNotNull { topic ->
            var score = 0
            val shortLow = topic.shortLabel.lowercase(Locale.ROOT)
            val titleLow = topic.titleRu.lowercase(Locale.ROOT)
            if (shortLow.length >= 3 && shortLow in haystack) score += 6
            titleLow.split(" ", "/", "-", "(", ")").forEach { token ->
                if (token.length >= 4 && token in haystack) score += 2
            }
            if (score == 0) return@mapNotNull null
            if (topic.domain == question.domain) score += 3
            // Ties go to the player's track so generated tasks land in the chosen specialization.
            if (topic.categoryId in trackCategoryIds) score += 2
            topic to score
        }.maxByOrNull { it.second }?.first
    }

    /**
     * Puts freshly generated AI tasks into the same classification as built-in ones: a real topic
     * (forced or best-matching, preferring the player's track), so Elo (the level is already set by the generator),
     * specializations and level filters apply even when the tasks are not cached.
     * Also drops tasks that repeat an existing title or each other.
     */
    suspend fun classifyAiQuestions(
        questions: List<ChallengeQuestion>,
        focusHint: String,
        forcedTopicId: String? = null
    ): List<ChallengeQuestion> = withContext(Dispatchers.IO) {
        if (questions.isEmpty()) return@withContext questions
        val categories = mergeCategories(dao.getCustomCategoriesOnce())
        val mergedTopics = mergeTopics(dao.getCustomTopicsOnce(), categories)
        val trackIds = Specialization.fromName(dao.getProfileOnce()?.specialization)
            .takeIf { it != Specialization.GENERALIST }?.trackCategoryIds(categories).orEmpty()
        val forced = forcedTopicId?.let { id -> mergedTopics.firstOrNull { it.id == id } }
        val known = existingTitleKeys()
        val seen = mutableSetOf<String>()
        val classified = questions.mapNotNull { q ->
            val key = normalizeTitleKey(q.title)
            if (!seen.add(key)) return@mapNotNull null
            val topic = forced ?: resolveBestTopic(q, focusHint, mergedTopics, trackIds)
            q.copy(
                topicId = topic?.id ?: q.topicId,
                categoryId = topic?.categoryId ?: q.categoryId,
                domain = topic?.domain ?: q.domain
            )
        }
        // Prefer genuinely new tasks, but never return an empty set because of repeats.
        val fresh = classified.filter { normalizeTitleKey(it.title) !in known }
        if (fresh.size >= (classified.size + 1) / 2) fresh else classified
    }

    private suspend fun existingTitleKeys(): Set<String> {
        val keys = mutableSetOf<String>()
        ChallengeBank.allQuestions.forEach { keys += normalizeTitleKey(it.title) }
        dao.getCustomQuestionsOnce().filter { !it.isDeleted }.forEach { keys += normalizeTitleKey(it.title) }
        return keys
    }

    /** Titles of tasks the player already has for a topic (or overall), passed to the model to avoid repeats. */
    suspend fun knownTaskTitles(topicId: String?, limit: Int = 30): List<String> = withContext(Dispatchers.IO) {
        val custom = dao.getCustomQuestionsOnce().filter { !it.isDeleted && (topicId == null || it.topicId == topicId) }.map { it.title }
        // Overall there are far more built-in tasks than fit, so every request names other ones.
        val builtIn = (if (topicId == null) ChallengeBank.allQuestions.shuffled() else ChallengeBank.allQuestions.filter { it.topicId == topicId })
            .map { it.title }
        (custom.reversed() + builtIn).distinct().take(limit)
    }

    suspend fun cacheAiQuestions(
        questions: List<ChallengeQuestion>,
        prefs: AiCachePrefs,
        focusHint: String = ""
    ): List<ChallengeQuestion> = withContext(Dispatchers.IO) {
        if (questions.isEmpty()) return@withContext emptyList()

        val customCats = dao.getCustomCategoriesOnce()
        val customTopics = dao.getCustomTopicsOnce()
        val existingCustomQs = dao.getCustomQuestionsOnce()

        val categories = mergeCategories(customCats)
        val mergedTopics = mergeTopics(customTopics, categories)
        val trackIds = Specialization.fromName(dao.getProfileOnce()?.specialization)
            .takeIf { it != Specialization.GENERALIST }?.trackCategoryIds(categories).orEmpty()

        val existingByNormTitle = mutableMapOf<String, String>()
        ChallengeBank.allQuestions.forEach { q ->
            existingByNormTitle[normalizeTitleKey(q.title)] = q.id
        }
        existingCustomQs.filter { !it.isDeleted }.forEach { q ->
            existingByNormTitle[normalizeTitleKey(q.title)] = q.id
        }

        val nowStamp = java.util.UUID.randomUUID().toString().take(8)
        val entitiesToUpsert = mutableListOf<CustomQuestionEntity>()

        val upgraded = questions.mapIndexed { idx, q ->
            val normTitle = normalizeTitleKey(q.title)
            val matchedExistingId = if (prefs.deduplicateByTitle) existingByNormTitle[normTitle] else null

            val resolvedId = when {
                matchedExistingId != null && matchedExistingId !in builtInQuestionIds -> matchedExistingId
                !q.id.startsWith("gen_") && q.id.isNotBlank() -> q.id
                else -> "ai_cache_${engines.ai.slugify(q.title).take(20)}_${nowStamp}_$idx"
            }
            existingByNormTitle[normTitle] = resolvedId

            val bestTopic = if (prefs.autoBindTopic) resolveBestTopic(q, focusHint, mergedTopics, trackIds) else null
            val resolvedCategoryId = bestTopic?.categoryId ?: q.categoryId.ifBlank { q.domain.name }
            val resolvedTopicId = bestTopic?.id ?: q.topicId.ifBlank { "ai_dynamic" }
            val resolvedDomain = bestTopic?.domain ?: q.domain

            val modelTag = q.sourceLabel
                .removePrefix("AI Кеш •")
                .removePrefix("AI cache •")
                .removePrefix("AI")
                .trim()
                .trim('(', ')')
                .ifBlank { "LLM" }
            val cacheSource = AppText.get(R.string.code_ai_cache, modelTag)

            val persistedQuestion = q.copy(
                id = resolvedId,
                domain = resolvedDomain,
                categoryId = resolvedCategoryId,
                topicId = resolvedTopicId,
                modeTag = if (q.challengeType == ChallengeType.TOPOLOGY_BUILD) GameMode.TOPOLOGY_LAB else GameMode.HARDCORE_LAB,
                isCustom = resolvedId !in builtInQuestionIds,
                isOverridden = resolvedId in builtInQuestionIds,
                sourceLabel = cacheSource
            )

            // Do not overwrite built-in questions during automatic AI deduplication
            if (resolvedId !in builtInQuestionIds) {
                entitiesToUpsert.add(
                    questionToEntity(
                        question = persistedQuestion,
                        isDeleted = false,
                        sourceLabelOverride = cacheSource
                    )
                )
            }
            persistedQuestion
        }

        if (entitiesToUpsert.isNotEmpty()) {
            dao.upsertCustomQuestions(entitiesToUpsert)
            entitiesToUpsert.forEach { linkAiResult(it.id) }
        }
        upgraded
    }

    suspend fun cacheSingleQuestionManually(
        question: ChallengeQuestion,
        autoBindTopic: Boolean = true,
        deduplicateByTitle: Boolean = true,
        focusHint: String = ""
    ): ChallengeQuestion {
        val list = cacheAiQuestions(
            questions = listOf(question),
            prefs = AiCachePrefs(
                cacheMode = AiCacheMode.MANUAL_ONLY,
                cacheAiQuizzes = true,
                cacheAiTopologyTasks = true,
                deduplicateByTitle = deduplicateByTitle,
                autoBindTopic = autoBindTopic
            ),
            focusHint = focusHint
        )
        return list.firstOrNull() ?: question
    }

    suspend fun clearAiCachedQuestions() = withContext(Dispatchers.IO) {
        dao.clearAiCachedQuestions()
    }

    // ==================== CUSTOM CONTENT CRUD ====================

    suspend fun saveCustomCategory(category: CustomCategoryEntity) = withContext(Dispatchers.IO) {
        snapshotBefore(ContentKind.CATEGORY, category.id, originOf(category.sourceLabel))
        val existing = dao.getCustomCategoriesOnce().firstOrNull { it.id == category.id }
        val tags = when {
            category.trackTagsCsv.isNotBlank() -> category.trackTagsCsv
            existing != null -> existing.trackTagsCsv
            else -> newCategoryTrackCsv(category.id)
        }
        dao.upsertCustomCategory(category.copy(isDeleted = false, trackTagsCsv = tags))
    }

    /** A brand-new custom category joins the player's current track (unless generalist). */
    /**
     * Track tags of a new (AI/imported) category: the specializations its own vocabulary points to,
     * plus the player's current track so freshly requested material is never lost from view.
     */
    private suspend fun newCategoryTrackCsv(categoryId: String, describingText: String = ""): String {
        if (categoryId in builtInCategoryIds) return ""
        val spec = Specialization.fromName(dao.getProfileOnce()?.specialization)
        val tags = Specialization.inferTags(describingText).toMutableSet()
        if (spec != Specialization.GENERALIST) tags += spec.name
        return tags.sorted().joinToString(",")
    }

    /** Adds or removes a category from a specialization's track (works for built-in and custom). */
    suspend fun setCategoryInTrack(categoryId: String, spec: Specialization, inTrack: Boolean) = atomic {
        if (spec == Specialization.GENERALIST) return@atomic
        val builtIn = NetworkDomain.entries.firstOrNull { it.name == categoryId }
        val existing = dao.getCustomCategoriesOnce().firstOrNull { it.id == categoryId }
        val defaultIn = builtIn != null && spec.name in Specialization.defaultTagsFor(builtIn)
        val base = existing ?: CustomCategoryEntity(
            id = categoryId,
            titleRu = builtIn?.titleRu ?: categoryId,
            shortCode = builtIn?.shortCode ?: categoryId.take(8),
            subtitleRu = builtIn?.subtitleRu ?: "",
            sourceLabel = "Built-in"
        )
        snapshotBefore(ContentKind.CATEGORY, categoryId, AppText.get(R.string.code_track))
        dao.upsertCustomCategory(
            base.copy(trackTagsCsv = Specialization.toggleToken(base.trackTagsCsv, spec, inTrack, defaultIn))
        )
    }

    suspend fun deleteCustomCategory(categoryId: String) = atomic {
        snapshotBefore(ContentKind.CATEGORY, categoryId, AppText.get(R.string.code_deletion))
        val builtIn = NetworkDomain.entries.firstOrNull { it.name == categoryId }
        if (builtIn != null) {
            dao.upsertCustomCategory(
                CustomCategoryEntity(
                    id = builtIn.name,
                    titleRu = builtIn.titleRu,
                    shortCode = builtIn.shortCode,
                    subtitleRu = builtIn.subtitleRu,
                    sourceLabel = "Built-in",
                    isDeleted = true
                )
            )
        } else {
            dao.deleteCustomCategory(categoryId)
        }
    }

    suspend fun restoreBuiltInCategory(categoryId: String) = withContext(Dispatchers.IO) {
        if (categoryId in builtInCategoryIds) {
            dao.deleteCustomCategory(categoryId)
        }
    }

    suspend fun saveCustomTopic(topic: CustomTopicEntity) = atomic {
        snapshotBefore(ContentKind.TOPIC, topic.id, originOf(topic.sourceLabel))
        dao.upsertCustomTopic(topic.copy(isDeleted = false))
    }

    /**
     * Deletes a topic, a built-in or an own one. Its row stays with a mark, and its lessons and tasks stay stored but
     * hidden, so that [restoreTopic] brings back everything, also what AI was paid for.
     */
    suspend fun deleteTopic(topicId: String) = atomic {
        snapshotBefore(ContentKind.TOPIC, topicId, AppText.get(R.string.code_deletion))
        val stored = dao.getCustomTopicsOnce().firstOrNull { it.id == topicId }
        val builtIn = TopicMapBank.findTopic(topicId)
        if (stored != null) {
            dao.upsertCustomTopic(stored.copy(isDeleted = true))
        } else if (builtIn != null) {
            dao.upsertCustomTopic(
                CustomTopicEntity(
                    id = builtIn.id,
                    categoryId = builtIn.domain.name,
                    tier = builtIn.tier,
                    titleRu = builtIn.titleRu,
                    shortLabel = builtIn.shortLabel,
                    descriptionRu = builtIn.descriptionRu,
                    prerequisitesCsv = builtIn.prerequisites.joinToString(","),
                    linkedProtocolId = builtIn.linkedProtocolId,
                    sourceLabel = PRISTINE,
                    isDeleted = true
                )
            )
        }
    }

    suspend fun restoreTopic(topicId: String) = atomic { undelete(topicId) }

    private suspend fun undelete(topicId: String) {
        val stored = dao.getCustomTopicsOnce().firstOrNull { it.id == topicId && it.isDeleted } ?: return
        // A built-in topic the player never edited needs no row; an edited one keeps the edits.
        if (topicId in builtInTopicIds && stored.sourceLabel == PRISTINE) dao.deleteCustomTopic(topicId)
        else dao.upsertCustomTopic(stored.copy(isDeleted = false))
    }

    suspend fun restoreAllCurriculumBuiltIns() = atomic {
        if (builtInCategoryIds.isNotEmpty()) {
            dao.deleteCustomCategoriesByIds(builtInCategoryIds.toList())
        }
        if (builtInTopicIds.isNotEmpty()) {
            dao.deleteCustomTopicsByIds(builtInTopicIds.toList())
        }
        deletedTopicIds(dao.getCustomTopicsOnce()).forEach { undelete(it) }
    }

    /**
     * Stores an imported or generated pack in one transaction and returns how many tasks were added.
     * Built-in categories, topics and articles are never replaced (a hidden one becomes visible again);
     * the player's own items are snapshotted first; tasks the topic already has are skipped.
     */
    /**
     * Imports a pack from outside (AI or pasted JSON). Its ids can repeat: templates suggest the same ones, and Russian
     * titles all give "CUSTOM". An id that belongs to the player's item with another title is replaced with a new one,
     * so nothing is overwritten; with the same title it is an update of that item.
     */
    suspend fun importNewPack(pack: ImportedCurriculumPackDto): Pair<ImportedCurriculumPackDto, Int> {
        val free = withFreeIds(pack)
        return free to importCurriculumPack(free)
    }

    private suspend fun withFreeIds(pack: ImportedCurriculumPackDto): ImportedCurriculumPackDto = withContext(Dispatchers.IO) {
        fun freeId(id: String, title: String, storedTitle: String?): String =
            if (storedTitle == null || normalizeTitleKey(storedTitle) == normalizeTitleKey(title)) id
            else "${id}_${java.util.UUID.randomUUID().toString().take(8)}"

        val category = pack.category?.takeIf { it.id !in builtInCategoryIds }?.let { cat ->
            cat.copy(id = freeId(cat.id, cat.titleRu, dao.getCustomCategoriesOnce().firstOrNull { it.id == cat.id }?.titleRu))
        } ?: pack.category
        val categoryId = if (pack.topic.categoryId == pack.category?.id) category!!.id else pack.topic.categoryId
        val topicId = pack.topic.id.takeIf { it in builtInTopicIds }
            ?: dao.getCustomTopicsOnce().firstOrNull { it.id == pack.topic.id }.let { stored ->
                // A deleted topic keeps its own lessons for a restore: a new one with the same title must not take them over.
                if (stored?.isDeleted == true) "${pack.topic.id}_${java.util.UUID.randomUUID().toString().take(8)}"
                else freeId(pack.topic.id, pack.topic.titleRu, stored?.titleRu)
            }
        pack.copy(
            category = category,
            topic = pack.topic.copy(id = topicId, categoryId = categoryId),
            questions = pack.questions.map { it.copy(topicId = topicId, categoryId = categoryId) },
            article = pack.article?.let {
                it.copy(id = if (it.id == "man_${pack.topic.id}") "man_$topicId" else it.id, topicId = topicId, categoryId = categoryId)
            }
        )
    }

    suspend fun importCurriculumPack(pack: ImportedCurriculumPackDto): Int = atomic {
        val origin = originOf(pack.topic.sourceLabel)
        pack.category?.takeIf { it.id in builtInCategoryIds }?.let { unhideBuiltInCategory(it.id) }
        pack.category?.takeIf { it.id !in builtInCategoryIds }?.let { cat ->
            snapshotBefore(ContentKind.CATEGORY, cat.id, origin)
            val existing = dao.getCustomCategoriesOnce().firstOrNull { it.id == cat.id }
            dao.upsertCustomCategory(
                CustomCategoryEntity(
                    id = cat.id,
                    titleRu = cat.titleRu,
                    shortCode = cat.shortCode,
                    subtitleRu = cat.subtitleRu,
                    sourceLabel = cat.sourceLabel,
                    isDeleted = false,
                    // AI/imported categories land in the player's current track.
                    trackTagsCsv = existing?.trackTagsCsv ?: newCategoryTrackCsv(
                        cat.id,
                        listOf(cat.titleRu, cat.subtitleRu, cat.shortCode, pack.topic.titleRu, pack.topic.descriptionRu).joinToString(" ")
                    )
                )
            )
        }
        if (pack.topic.id in builtInTopicIds) {
            unhideBuiltInTopic(pack.topic.id)
        } else {
            snapshotBefore(ContentKind.TOPIC, pack.topic.id, origin)
            dao.upsertCustomTopic(
                CustomTopicEntity(
                    id = pack.topic.id,
                    categoryId = pack.topic.categoryId,
                    tier = pack.topic.tier,
                    titleRu = pack.topic.titleRu,
                    shortLabel = pack.topic.shortLabel,
                    descriptionRu = pack.topic.descriptionRu,
                    prerequisitesCsv = pack.topic.prerequisitesCsv,
                    linkedProtocolId = pack.topic.linkedProtocolId,
                    sourceLabel = pack.topic.sourceLabel,
                    isDeleted = false
                )
            )
        }
        val known = knownTaskKeys(pack.topic.id)
        val newQuestions = pack.questions.filter { known.add(taskKey(it.title, it.scenario)) }
        if (newQuestions.isNotEmpty()) {
            dao.upsertCustomQuestions(
                newQuestions.map { packQuestionToEntity(it, pack.article) }
            )
            newQuestions.forEach { linkAiResult(it.id) }
        }
        pack.article?.let { art ->
            // An article for a built-in lesson is added next to it instead of replacing it.
            val articleId = if (art.id in builtInArticleIds) "${art.id}_import" else art.id
            snapshotBefore(ContentKind.ARTICLE, articleId, origin)
            dao.upsertCustomArticle(packArticleToEntity(art, articleId))
            linkAiResult(articleId)
        }
        newQuestions.size
    }

    /** Creates the category of a generated course before its first lesson, so that the player can open it at once. */
    suspend fun createCourseCategory(category: com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto, lessonTitles: List<String>) = atomic {
        dao.upsertCustomCategory(
            CustomCategoryEntity(
                id = category.id, titleRu = category.titleRu, shortCode = category.shortCode, subtitleRu = category.subtitleRu,
                sourceLabel = category.sourceLabel, isDeleted = false,
                trackTagsCsv = newCategoryTrackCsv(category.id, (listOf(category.titleRu, category.subtitleRu, category.shortCode) + lessonTitles).joinToString(" "))
            )
        )
    }

    /** Removes the category of a course that got no lesson. One with topics, also with the player's own, stays. */
    suspend fun removeEmptyCategory(categoryId: String) = atomic {
        if (categoryId !in builtInCategoryIds && dao.getCustomTopicsOnce().none { it.categoryId == categoryId && !it.isDeleted }) dao.deleteCustomCategory(categoryId)
    }

    /** Topics whose lesson the player has begun to read or has checked. */
    suspend fun begunTopicIds(): Set<String> = withContext(Dispatchers.IO) { dao.getLessonProgressOnce().mapTo(HashSet()) { it.topicId } }

    /** A lesson of a generated course as it is stored now, or null when there is no such topic. */
    suspend fun storedCurriculumPack(topicId: String): ImportedCurriculumPackDto? = withContext(Dispatchers.IO) {
        val topic = dao.getCustomTopicsOnce().firstOrNull { it.id == topicId && !it.isDeleted } ?: return@withContext null
        ImportedCurriculumPackDto(
            category = null,
            topic = CurriculumTopicDto(
                id = topic.id, categoryId = topic.categoryId, tier = topic.tier, titleRu = topic.titleRu, shortLabel = topic.shortLabel,
                descriptionRu = topic.descriptionRu, prerequisitesCsv = topic.prerequisitesCsv,
                linkedProtocolId = topic.linkedProtocolId, sourceLabel = topic.sourceLabel
            ),
            questions = dao.getCustomQuestionsOnce().filter { it.topicId == topicId && !it.isDeleted }.map { q ->
                CurriculumQuestionDto(
                    id = q.id, categoryId = q.categoryId, topicId = q.topicId, difficulty = q.difficulty,
                    challengeTypeName = q.challengeTypeName, title = q.title, scenario = q.scenario, cliOutput = q.cliOutput,
                    optionsJson = q.optionsJson, correctIndex = q.correctIndex, correctIndicesCsv = q.correctIndicesCsv,
                    expectedAnswersJson = q.expectedAnswersJson, inputHint = q.inputHint, correctOrderCsv = q.correctOrderCsv,
                    topologyJson = q.topologyJson, postMortem = q.postMortem, standardRef = q.standardRef, sourceLabel = q.sourceLabel,
                    section = q.lessonStepKey.takeIf { it.startsWith("man_$topicId#") }?.substringAfterLast('#')?.toIntOrNull()?.plus(1) ?: 0
                )
            },
            article = dao.getCustomArticlesOnce().firstOrNull { it.id == "man_$topicId" && !it.isDeleted }?.let { a ->
                CurriculumArticleDto(
                    id = a.id, categoryId = a.categoryId, topicId = a.topicId, sectionName = a.sectionName, title = a.title,
                    summary = a.summary, cliSnippet = a.cliSnippet, keyPointsJson = a.keyPointsJson, sourcesJson = a.sourcesJson,
                    anatomyEmbedJson = a.anatomyJson, sourceLabel = a.sourceLabel, sectionsJson = a.sectionsJson
                )
            }
        )
    }

    suspend fun customCategoryExists(categoryId: String): Boolean = withContext(Dispatchers.IO) {
        dao.getCustomCategoriesOnce().any { it.id == categoryId && !it.isDeleted }
    }

    /** Tasks that are not in the bank (a generated quiz, a draft) as JSON, to keep them until the player opens them. */
    fun encodeQuestions(questions: List<ChallengeQuestion>): JSONArray = JSONArray().apply {
        questions.forEach { put(JSONObject(ContentRevisionCodec.encode(questionToEntity(it))).put("modeTag", it.modeTag.name)) }
    }

    fun decodeQuestions(json: JSONArray, categories: List<CategoryInfo>): List<ChallengeQuestion> {
        val catById = categories.associateBy { it.id }
        return (0 until json.length()).mapNotNull { i ->
            val o = json.getJSONObject(i)
            val question = convertEntityToQuestion(ContentRevisionCodec.decodeQuestion(o.toString()), catById, baseOverride = null)
            question?.copy(
                modeTag = GameMode.entries.firstOrNull { it.name == o.optString("modeTag") } ?: question.modeTag,
                isCustom = question.id !in builtInQuestionIds
            )
        }
    }

    fun encodeArticle(article: ManualArticle): JSONObject =
        JSONObject(ContentRevisionCodec.encode(articleToEntity(article))).put("anatomyScenarioId", article.anatomyScenarioId.orEmpty())

    fun decodeArticle(json: JSONObject, categories: List<CategoryInfo>): ManualArticle? {
        val entity = ContentRevisionCodec.decodeArticle(json.toString())
        return mergeManualArticles(listOf(entity), categories).firstOrNull { it.id == entity.id }
            ?.copy(anatomyScenarioId = json.optString("anatomyScenarioId").ifBlank { null })
    }

    /**
     * Applies the check of a generated category: [before] is what was imported, [after] the checked version in course order.
     * Lessons, tasks and texts the player has changed or deleted in the meantime are left alone, and so are the texts of
     * the lessons [inStudy].
     */
    suspend fun applyCategoryReview(
        before: List<ImportedCurriculumPackDto>,
        after: List<ImportedCurriculumPackDto>,
        inStudy: Set<String> = emptySet()
    ) = atomic {
        val old = before.associateBy { it.topic.id }
        val topics = dao.getCustomTopicsOnce().filterNot { it.isDeleted }.associateBy { it.id }
        val articles = dao.getCustomArticlesOnce().associateBy { it.id }
        val present = after.filter { it.topic.id in topics }
        present.forEachIndexed { index, pack ->
            val was = old[pack.topic.id] ?: return@forEachIndexed
            val topic = topics.getValue(pack.topic.id)
            // The previous lesson as a prerequisite is what keeps the course order inside one tier.
            val next = topic.copy(
                tier = if (pack.topic.tier != was.topic.tier) pack.topic.tier else topic.tier,
                prerequisitesCsv = if (topic.prerequisitesCsv.isBlank() || topic.prerequisitesCsv == was.topic.prerequisitesCsv) {
                    present.getOrNull(index - 1)?.topic?.id.orEmpty()
                } else topic.prerequisitesCsv
            )
            if (next != topic) dao.upsertCustomTopic(next)

            val keptIds = pack.questions.mapTo(HashSet()) { it.id }
            was.questions.filter { it.id !in keptIds }.forEach { q ->
                snapshotBefore(ContentKind.QUESTION, q.id, AppText.get(R.string.code_course_check))
                dao.deleteCustomQuestion(q.id)
            }
            val oldIds = was.questions.mapTo(HashSet()) { it.id }
            val added = pack.questions.filter { it.id !in oldIds }
            if (added.isNotEmpty()) dao.upsertCustomQuestions(added.map { packQuestionToEntity(it, pack.article) })

            val article = pack.article
            val stored = article?.let { articles[it.id] }
            val untouched = stored != null && !stored.isDeleted && stored.summary == was.article?.summary && stored.sectionsJson == was.article?.sectionsJson
            if (article != null && article != was.article && untouched && pack.topic.id !in inStudy) {
                snapshotBefore(ContentKind.ARTICLE, article.id, AppText.get(R.string.code_course_check))
                dao.upsertCustomArticle(packArticleToEntity(article, article.id))
            }
        }
    }

    /** A task of a lesson section is bound to its step on the topic page, which then has its check at once. */
    private fun packQuestionToEntity(q: CurriculumQuestionDto, article: CurriculumArticleDto?) =
        CustomQuestionEntity(
            lessonStepKey = article?.takeIf { q.section in 1..com.warfarellen.netops.arena.model.LessonSectionsCodec.decode(it.sectionsJson).size }
                ?.let { "${if (it.id in builtInArticleIds) "${it.id}_import" else it.id}#${q.section - 1}" }.orEmpty(),
            id = q.id,
            categoryId = q.categoryId,
            topicId = q.topicId,
            difficulty = q.difficulty,
            challengeTypeName = q.challengeTypeName,
            title = q.title,
            scenario = q.scenario,
            cliOutput = q.cliOutput,
            optionsJson = q.optionsJson,
            correctIndex = q.correctIndex,
            correctIndicesCsv = q.correctIndicesCsv,
            expectedAnswersJson = q.expectedAnswersJson,
            inputHint = q.inputHint,
            correctOrderCsv = q.correctOrderCsv,
            topologyJson = q.topologyJson,
            postMortem = q.postMortem,
            standardRef = q.standardRef,
            sourceLabel = q.sourceLabel
        )

    private fun packArticleToEntity(art: CurriculumArticleDto, articleId: String) =
        CustomArticleEntity(
            id = articleId,
            categoryId = art.categoryId,
            topicId = art.topicId,
            sectionName = art.sectionName,
            title = art.title,
            summary = art.summary,
            cliSnippet = art.cliSnippet,
            keyPointsJson = art.keyPointsJson,
            sourcesJson = art.sourcesJson,
            sourceLabel = art.sourceLabel,
            anatomyJson = art.anatomyEmbedJson,
            isDeleted = false,
            sectionsJson = art.sectionsJson
        )

    private fun taskKey(title: String, scenario: String): String = normalizeTitleKey(title) + "|" + normalizeTitleKey(scenario)

    private suspend fun knownTaskKeys(topicId: String): MutableSet<String> {
        val keys = HashSet<String>()
        ChallengeBank.allQuestions.forEach { if (it.topicId == topicId) keys += taskKey(it.title, it.scenario) }
        dao.getCustomQuestionsOnce().forEach { if (!it.isDeleted && it.topicId == topicId) keys += taskKey(it.title, it.scenario) }
        return keys
    }

    private suspend fun unhideBuiltInCategory(categoryId: String) {
        if (dao.getCustomCategoriesOnce().none { it.id == categoryId && it.isDeleted }) return
        snapshotBefore(ContentKind.CATEGORY, categoryId, AppText.get(R.string.code_import))
        dao.deleteCustomCategory(categoryId)
    }

    private suspend fun unhideBuiltInTopic(topicId: String) {
        if (dao.getCustomTopicsOnce().none { it.id == topicId && it.isDeleted }) return
        snapshotBefore(ContentKind.TOPIC, topicId, AppText.get(R.string.code_import))
        undelete(topicId)
    }

    suspend fun saveCustomQuestion(question: CustomQuestionEntity) = atomic {
        snapshotBefore(ContentKind.QUESTION, question.id, originOf(question.sourceLabel))
        dao.upsertCustomQuestions(listOf(question))
    }

    suspend fun saveEditedQuestion(question: ChallengeQuestion) = atomic {
        snapshotBefore(ContentKind.QUESTION, question.id, originOf(question.sourceLabel))
        dao.upsertCustomQuestions(listOf(questionToEntity(question, isDeleted = false)))
        linkAiResult(question.id)
    }

    fun isBuiltInQuestion(questionId: String): Boolean = questionId in builtInQuestionIds

    suspend fun deleteOrHideQuestion(questionId: String) = atomic {
        snapshotBefore(ContentKind.QUESTION, questionId, AppText.get(R.string.code_deletion))
        val builtIn = builtInQuestionById[questionId]
        if (builtIn != null) {
            dao.upsertCustomQuestions(listOf(questionToEntity(builtIn, isDeleted = true)))
        } else {
            dao.deleteCustomQuestion(questionId)
        }
    }

    suspend fun restoreBuiltInQuestion(questionId: String) = withContext(Dispatchers.IO) {
        if (questionId in builtInQuestionIds) {
            dao.deleteCustomQuestion(questionId)
        }
    }

    suspend fun restoreAllBuiltInOverrides() = withContext(Dispatchers.IO) {
        if (builtInQuestionIds.isNotEmpty()) {
            dao.deleteCustomQuestionsByIds(builtInQuestionIds.toList())
        }
    }

    suspend fun saveCustomArticle(article: CustomArticleEntity) = atomic {
        snapshotBefore(ContentKind.ARTICLE, article.id, originOf(article.sourceLabel))
        dao.upsertCustomArticle(article.copy(isDeleted = false))
    }

    suspend fun saveManualArticle(article: ManualArticle) = atomic {
        snapshotBefore(ContentKind.ARTICLE, article.id, originOf(article.sourceLabel))
        dao.upsertCustomArticle(articleToEntity(article, isDeleted = false))
        linkAiResult(article.id)
    }

    suspend fun deleteOrHideArticle(articleId: String) = atomic {
        snapshotBefore(ContentKind.ARTICLE, articleId, AppText.get(R.string.code_deletion))
        val builtIn = builtInArticleById[articleId]
        if (builtIn != null) {
            dao.upsertCustomArticle(articleToEntity(builtIn, isDeleted = true))
        } else {
            dao.deleteCustomArticle(articleId)
        }
    }

    suspend fun restoreBuiltInArticle(articleId: String) = withContext(Dispatchers.IO) {
        if (articleId in builtInArticleIds) {
            dao.deleteCustomArticle(articleId)
        }
    }

    suspend fun restoreAllBuiltInArticles() = withContext(Dispatchers.IO) {
        if (builtInArticleIds.isNotEmpty()) {
            dao.deleteCustomArticlesByIds(builtInArticleIds.toList())
        }
    }

    private fun articleToEntity(article: ManualArticle, isDeleted: Boolean = false): CustomArticleEntity {
        return CustomArticleEntity(
            id = article.id,
            categoryId = article.categoryId,
            topicId = article.topicId.orEmpty(),
            sectionName = article.section.name,
            title = article.title,
            summary = article.summary,
            cliSnippet = article.cliSnippet,
            keyPointsJson = JSONArray(article.keyPoints).toString(),
            sourcesJson = JSONArray(article.sources).toString(),
            sourceLabel = article.sourceLabel,
            anatomyJson = article.anatomyEmbedJson,
            isDeleted = isDeleted,
            sectionsJson = com.warfarellen.netops.arena.model.LessonSectionsCodec.encode(article.sections)
        )
    }

    suspend fun saveArticleAnatomyOverride(
        article: ManualArticle,
        anatomyJson: String,
        sourceLabel: String = "AI Anatomy"
    ) = withContext(Dispatchers.IO) {
        snapshotBefore(ContentKind.ARTICLE, article.id, AppText.get(R.string.code_ai))
        dao.upsertCustomArticle(
            articleToEntity(
                article = article.copy(
                    anatomyEmbedJson = anatomyJson,
                    sourceLabel = if (article.isCustom) article.sourceLabel else sourceLabel
                ),
                isDeleted = false
            )
        )
    }

    // ==================== WIRE LAB & DEVICE ANATOMY EDITING ====================

    suspend fun saveProtocolBlueprint(protocol: ProtocolBlueprint) = withContext(Dispatchers.IO) {
        val cleanId = protocol.id.trim().ifBlank { "proto_custom_${java.util.UUID.randomUUID().toString().take(8)}" }
        val normalized = protocol.copy(
            id = cleanId,
            isCustom = cleanId !in builtInProtocolIds,
            isOverridden = cleanId in builtInProtocolIds,
            sourceLabel = if (protocol.sourceLabel == "Built-in") "Manual" else protocol.sourceLabel
        )
        snapshotBefore(ContentKind.LAB_ITEM, cleanId, originOf(normalized.sourceLabel))
        dao.upsertCustomLabItem(
            CustomLabItemEntity(
                id = cleanId,
                kind = LAB_KIND_PROTOCOL,
                parentKey = normalized.domain.name,
                payloadJson = ProtocolLabCodec.toJson(normalized),
                sourceLabel = normalized.sourceLabel,
                isDeleted = false
            )
        )
        linkAiResult(cleanId)
    }

    suspend fun deleteOrHideProtocol(protocolId: String) = withContext(Dispatchers.IO) {
        snapshotBefore(ContentKind.LAB_ITEM, protocolId, AppText.get(R.string.code_deletion))
        val builtIn = builtInProtocolById[protocolId]
        if (builtIn != null) {
            dao.upsertCustomLabItem(
                CustomLabItemEntity(
                    id = builtIn.id,
                    kind = LAB_KIND_PROTOCOL,
                    parentKey = builtIn.domain.name,
                    payloadJson = ProtocolLabCodec.toJson(builtIn),
                    sourceLabel = "Built-in",
                    isDeleted = true
                )
            )
        } else {
            dao.deleteCustomLabItem(protocolId)
        }
    }

    suspend fun restoreBuiltInProtocol(protocolId: String) = withContext(Dispatchers.IO) {
        if (protocolId in builtInProtocolIds) {
            dao.deleteCustomLabItem(protocolId)
        }
    }

    suspend fun restoreAllBuiltInProtocols() = withContext(Dispatchers.IO) {
        if (builtInProtocolIds.isNotEmpty()) {
            dao.deleteCustomLabItemsByIds(builtInProtocolIds.toList())
        }
    }

    suspend fun saveAnatomyScenario(
        archType: DeviceArchitectureType,
        scenario: PacketTraversalScenario
    ) = withContext(Dispatchers.IO) {
        val cleanId = scenario.id.trim().ifBlank { "sc_custom_${java.util.UUID.randomUUID().toString().take(8)}" }
        val normalized = scenario.copy(
            id = cleanId,
            isCustom = cleanId !in builtInAnatomyScenarioIds,
            isOverridden = cleanId in builtInAnatomyScenarioIds,
            sourceLabel = if (scenario.sourceLabel == "Built-in") "Manual" else scenario.sourceLabel
        )
        snapshotBefore(ContentKind.LAB_ITEM, cleanId, originOf(normalized.sourceLabel))
        dao.upsertCustomLabItem(
            CustomLabItemEntity(
                id = cleanId,
                kind = LAB_KIND_ANATOMY_SCENARIO,
                parentKey = archType.name,
                payloadJson = AnatomyJsonCodec.scenarioToJson(archType, normalized),
                sourceLabel = normalized.sourceLabel,
                isDeleted = false
            )
        )
        linkAiResult(cleanId)
    }

    suspend fun deleteOrHideAnatomyScenario(
        archType: DeviceArchitectureType,
        scenarioId: String
    ) = withContext(Dispatchers.IO) {
        snapshotBefore(ContentKind.LAB_ITEM, scenarioId, AppText.get(R.string.code_deletion))
        val found = engines.anatomy.findScenarioById(scenarioId)
        if (found != null) {
            dao.upsertCustomLabItem(
                CustomLabItemEntity(
                    id = scenarioId,
                    kind = LAB_KIND_ANATOMY_SCENARIO,
                    parentKey = found.first.type.name,
                    payloadJson = AnatomyJsonCodec.scenarioToJson(found.first.type, found.second),
                    sourceLabel = "Built-in",
                    isDeleted = true
                )
            )
        } else {
            dao.deleteCustomLabItem(scenarioId)
        }
    }

    suspend fun restoreBuiltInAnatomyScenario(scenarioId: String) = withContext(Dispatchers.IO) {
        if (scenarioId in builtInAnatomyScenarioIds) {
            dao.deleteCustomLabItem(scenarioId)
        }
    }

    suspend fun restoreAllBuiltInAnatomyScenarios() = withContext(Dispatchers.IO) {
        if (builtInAnatomyScenarioIds.isNotEmpty()) {
            dao.deleteCustomLabItemsByIds(builtInAnatomyScenarioIds.toList())
        }
    }

    suspend fun saveTopology(graph: TopologyGraph, sourceLabel: String = "Player") = withContext(Dispatchers.IO) {
        val cleanId = graph.id.trim().ifBlank { "topo_${System.currentTimeMillis()}" }
        val normalized = graph.copy(id = cleanId)
        snapshotBefore(ContentKind.TOPOLOGY, cleanId, originOf(sourceLabel))
        dao.upsertSavedTopology(
            SavedTopologyEntity(
                id = cleanId,
                title = normalized.title.ifBlank { AppText.get(R.string.code_topology) },
                description = normalized.description,
                graphJson = engines.topology.exportJson(normalized),
                sourceLabel = sourceLabel,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
        linkAiResult(cleanId)
    }

    suspend fun deleteSavedTopology(id: String) = withContext(Dispatchers.IO) {
        snapshotBefore(ContentKind.TOPOLOGY, id, AppText.get(R.string.code_deletion))
        dao.deleteSavedTopology(id)
    }

    /**
     * Stores one answer: the topic rating and the review schedule.
     * [countsForSkill] is false when this answer already moved the rating (the task was saved to the bank afterwards).
     */
    suspend fun recordAnswer(
        question: ChallengeQuestion,
        isCorrect: Boolean,
        hintUsed: Boolean = false,
        countsForSkill: Boolean = true
    ) = atomic {
        val now = System.currentTimeMillis()
        val existing = dao.getQuestionProgressOnce(question.id)
        // Repeating a task ahead of its schedule is allowed but neither raises the rating nor moves the review.
        val isDue = existing == null || existing.attempts == 0 || !existing.lastResultCorrect || now >= existing.nextReviewAtMillis
        if (countsForSkill) {
            val weight = AdaptiveSkill.gainWeight(solvedBefore = (existing?.correctCount ?: 0) > 0, isReviewDue = isDue, hintUsed = hintUsed)
            updateTopicSkill(question, isCorrect, weight)
        }
        if (question.id.startsWith("gen_")) return@atomic
        val base = existing ?: QuestionProgressEntity(questionId = question.id, domainName = question.categoryId)
        val streak = when {
            !isCorrect -> 0
            isDue -> base.correctStreak + 1
            else -> base.correctStreak
        }
        dao.upsertQuestionProgress(
            base.copy(
                domainName = question.categoryId,
                attempts = base.attempts + 1,
                correctCount = base.correctCount + if (isCorrect) 1 else 0,
                lastResultCorrect = isCorrect,
                nextReviewAtMillis = if (isCorrect && !isDue) base.nextReviewAtMillis else now + engines.quiz.nextReviewIntervalMillis(isCorrect, streak),
                correctStreak = streak
            )
        )
    }

    // ==================== ADAPTIVE SKILL, LEVELS, GOALS ====================

    private suspend fun updateTopicSkill(question: ChallengeQuestion, isCorrect: Boolean, gainWeight: Double) {
        val topicId = question.topicId.ifBlank { return }
        val current = dao.getTopicSkillOnce(topicId) ?: TopicSkillEntity(topicId = topicId)
        dao.upsertTopicSkill(
            current.copy(
                rating = AdaptiveSkill.updatedRating(current.rating, question.difficulty, isCorrect, current.answered, gainWeight),
                answered = current.answered + 1,
                correct = current.correct + if (isCorrect) 1 else 0,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    /** Records that the player passed the exam for [level] (never lowers an existing certification). */
    suspend fun certifyLevel(level: EngineerLevel) = atomic {
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        if (level.ordinal > current.certifiedLevel) {
            dao.upsertProfile(current.copy(certifiedLevel = level.ordinal))
        }
    }

    // ==================== TOPIC COURSE (step-by-step) ====================

    val lessonProgressFlow: Flow<List<com.warfarellen.netops.arena.data.local.LessonProgressEntity>> = dao.observeLessonProgress()

    suspend fun markStepRead(stepKey: String, topicId: String) = atomic {
        val cur = dao.getLessonProgress(stepKey) ?: com.warfarellen.netops.arena.data.local.LessonProgressEntity(stepKey, topicId)
        if (!cur.isRead) dao.upsertLessonProgress(cur.copy(isRead = true, updatedAtMillis = System.currentTimeMillis()))
    }

    /** Stores a step check result; a step stays passed once passed, best score is kept. */
    suspend fun recordStepCheck(stepKey: String, topicId: String, correct: Int, total: Int, passed: Boolean) =
        atomic {
            val cur = dao.getLessonProgress(stepKey) ?: com.warfarellen.netops.arena.data.local.LessonProgressEntity(stepKey, topicId)
            val better = total > 0 && correct.toDouble() / total >= (if (cur.bestTotal > 0) cur.bestCorrect.toDouble() / cur.bestTotal else -1.0)
            dao.upsertLessonProgress(
                cur.copy(
                    isRead = true,
                    isPassed = cur.isPassed || passed,
                    isSkipped = cur.isSkipped && !passed,
                    bestCorrect = if (better) correct else cur.bestCorrect,
                    bestTotal = if (better) total else cur.bestTotal,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }

    /** A check that the player skips: [tasks] is how many tasks it has. */
    data class SkippedCheck(val stepKey: String, val tasks: Int)

    /** XP for skipping a check of [tasks] tasks: a half of what solving all of them gives. */
    fun skipXp(tasks: Int): Int =
        engines.quiz.calculateSessionXp(GameMode.TRACK_DRILL, correctCount = tasks, maxCombo = tasks, difficulty = QuizDifficulty.ADAPTIVE) / 2

    /**
     * Marks checks of a topic as skipped and gives a half of their XP; returns the XP. Checks that are passed or skipped
     * already give nothing. [readKeys] are the steps without a check, which only have to be read.
     */
    suspend fun skipChecks(topicId: String, checks: List<SkippedCheck>, readKeys: List<String> = emptyList()): Int = atomic {
        val now = System.currentTimeMillis()
        suspend fun row(key: String) = dao.getLessonProgress(key) ?: com.warfarellen.netops.arena.data.local.LessonProgressEntity(key, topicId)
        readKeys.map { row(it) }.filterNot { it.isRead }.forEach { dao.upsertLessonProgress(it.copy(isRead = true, updatedAtMillis = now)) }
        val earned = checks.sumOf { check ->
            val cur = row(check.stepKey)
            if (cur.isPassed || cur.isSkipped) return@sumOf 0
            val xp = skipXp(check.tasks)
            dao.upsertLessonProgress(cur.copy(isSkipped = true, skipXp = xp, updatedAtMillis = now))
            xp
        }
        if (earned > 0) {
            val profile = dao.getProfileOnce() ?: EngineerProfileEntity()
            dao.upsertProfile(profile.copy(xp = profile.xp + earned))
        }
        earned
    }

    suspend fun hasSkipXp(stepKey: String): Boolean = withContext(Dispatchers.IO) { (dao.getLessonProgress(stepKey)?.skipXp ?: 0) > 0 }

    /** Tasks bound to one course step (built-in fallback is decided by the caller). */
    suspend fun questionsForStep(stepKey: String): List<ChallengeQuestion> = withContext(Dispatchers.IO) {
        val cats = mergeCategories(dao.getCustomCategoriesOnce())
        mergeQuestions(dao.getCustomQuestionsOnce(), cats).filter { it.lessonStepKey == stepKey }
    }

    suspend fun setSpecialization(spec: com.warfarellen.netops.arena.model.Specialization) = atomic {
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        dao.upsertProfile(current.copy(specialization = spec.name))
    }

    suspend fun setWeeklyGoal(goal: Int) = atomic {
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        dao.upsertProfile(current.copy(weeklyGoal = goal.coerceIn(5, 500)))
    }

    // ==================== CONTENT REVISIONS (history + rollback) ====================

    private fun originOf(sourceLabel: String): String =
        if (sourceLabel.contains("AI", ignoreCase = true) || sourceLabel.contains("ИИ")) AppText.get(R.string.code_ai) else AppText.get(R.string.code_by_hand)

    /** Stores the current custom row of an item (or an empty marker) before it is overwritten. */
    private suspend fun snapshotBefore(kind: ContentKind, itemId: String, origin: String) {
        val (title, json) = when (kind) {
            ContentKind.QUESTION -> dao.getCustomQuestionsOnce().firstOrNull { it.id == itemId }
                ?.let { it.title to ContentRevisionCodec.encode(it) }
            ContentKind.ARTICLE -> dao.getCustomArticlesOnce().firstOrNull { it.id == itemId }
                ?.let { it.title to ContentRevisionCodec.encode(it) }
            ContentKind.TOPIC -> dao.getCustomTopicsOnce().firstOrNull { it.id == itemId }
                ?.let { it.titleRu to ContentRevisionCodec.encode(it) }
            ContentKind.CATEGORY -> dao.getCustomCategoriesOnce().firstOrNull { it.id == itemId }
                ?.let { it.titleRu to ContentRevisionCodec.encode(it) }
            ContentKind.LAB_ITEM -> dao.getCustomLabItemsOnce().firstOrNull { it.id == itemId }
                ?.let { it.id to ContentRevisionCodec.encode(it) }
            ContentKind.TOPOLOGY -> dao.getSavedTopologiesOnce().firstOrNull { it.id == itemId }
                ?.let { it.title to ContentRevisionCodec.encode(it) }
        } ?: (AppText.get(R.string.code_original_version) to "")
        dao.insertRevision(
            ContentRevisionEntity(kind = kind.name, itemId = itemId, title = title, snapshotJson = json, origin = origin)
        )
    }

    suspend fun getRevisions(kind: ContentKind, itemId: String): List<ContentRevisionEntity> =
        withContext(Dispatchers.IO) { dao.getRevisions(kind.name, itemId) }

    /** Rolls an item back to a stored revision; the current state is snapshotted first so rollback is undoable. */
    suspend fun restoreRevision(revisionId: Long): Boolean = atomic {
        val rev = dao.getRevision(revisionId) ?: return@atomic false
        val kind = runCatching { ContentKind.valueOf(rev.kind) }.getOrNull() ?: return@atomic false
        snapshotBefore(kind, rev.itemId, AppText.get(R.string.code_rollback))
        val empty = rev.snapshotJson.isBlank()
        when (kind) {
            ContentKind.QUESTION -> if (empty) dao.deleteCustomQuestion(rev.itemId)
            else dao.upsertCustomQuestions(listOf(ContentRevisionCodec.decodeQuestion(rev.snapshotJson)))
            ContentKind.ARTICLE -> if (empty) dao.deleteCustomArticle(rev.itemId)
            else dao.upsertCustomArticle(ContentRevisionCodec.decodeArticle(rev.snapshotJson))
            ContentKind.TOPIC -> if (empty) dao.deleteCustomTopic(rev.itemId)
            else dao.upsertCustomTopic(ContentRevisionCodec.decodeTopic(rev.snapshotJson))
            ContentKind.CATEGORY -> if (empty) dao.deleteCustomCategory(rev.itemId)
            else dao.upsertCustomCategory(ContentRevisionCodec.decodeCategory(rev.snapshotJson))
            ContentKind.LAB_ITEM -> if (empty) dao.deleteCustomLabItem(rev.itemId)
            else dao.upsertCustomLabItem(ContentRevisionCodec.decodeLabItem(rev.snapshotJson))
            ContentKind.TOPOLOGY -> if (empty) dao.deleteSavedTopology(rev.itemId)
            else dao.upsertSavedTopology(ContentRevisionCodec.decodeTopology(rev.snapshotJson))
        }
        true
    }

    suspend fun toggleBookmark(question: ChallengeQuestion) = atomic {
        if (question.id.startsWith("gen_")) return@atomic
        val existing = dao.getQuestionProgressOnce(question.id)
            ?: QuestionProgressEntity(questionId = question.id, domainName = question.categoryId)
        dao.upsertQuestionProgress(existing.copy(isBookmarked = !existing.isBookmarked))
    }

    suspend fun completeSession(
        mode: GameMode,
        domainLabel: String,
        correctCount: Int,
        totalCount: Int,
        maxCombo: Int,
        durationSec: Int,
        difficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
        /** The course check this session was: XP already given for skipping it is not given twice. */
        courseStepKey: String? = null
    ): Int = atomic {
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        val today = currentEpochDay()
        val fullXp = engines.quiz.calculateSessionXp(
            mode = mode,
            correctCount = correctCount,
            maxCombo = maxCombo,
            difficulty = difficulty
        )
        val skipped = courseStepKey?.let { dao.getLessonProgress(it) }?.takeIf { it.skipXp > 0 }
        val alreadyGiven = minOf(skipped?.skipXp ?: 0, fullXp)
        if (skipped != null && alreadyGiven > 0) dao.upsertLessonProgress(skipped.copy(skipXp = skipped.skipXp - alreadyGiven))
        val xpEarned = fullXp - alreadyGiven
        val newStreak = engines.quiz.computeUpdatedStreak(
            lastPlayedEpochDay = current.lastPlayedEpochDay,
            currentStreak = current.streakDays,
            todayEpochDay = today
        )

        val dailyDoneDay = if (mode == GameMode.DAILY_INCIDENT && correctCount > 0) {
            today
        } else {
            current.dailyCompletedEpochDay
        }

        dao.upsertProfile(
            current.copy(
                xp = current.xp + xpEarned,
                streakDays = newStreak,
                lastPlayedEpochDay = today,
                totalSolved = current.totalSolved + totalCount,
                totalCorrect = current.totalCorrect + correctCount,
                bestCombo = maxOf(current.bestCombo, maxCombo),
                dailyCompletedEpochDay = dailyDoneDay
            )
        )

        val scorePercent = if (totalCount > 0) (correctCount * 100) / totalCount else 0
        dao.insertSession(
            SessionHistoryEntity(
                modeName = mode.titleRu,
                domainLabel = domainLabel,
                score = scorePercent,
                xpEarned = xpEarned,
                correctCount = correctCount,
                totalCount = totalCount,
                durationSec = durationSec
            )
        )

        xpEarned
    }

    suspend fun awardLabXp(
        modeTitle: String,
        topicLabel: String,
        xpEarned: Int,
        correctCount: Int,
        totalCount: Int,
        durationSec: Int
    ) = atomic {
        val effectiveXp = engines.quiz.calculateLabXp(correctCount, xpEarned)
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        val today = currentEpochDay()
        val newStreak = engines.quiz.computeUpdatedStreak(
            lastPlayedEpochDay = current.lastPlayedEpochDay,
            currentStreak = current.streakDays,
            todayEpochDay = today
        )
        val scorePercent = if (totalCount > 0) (correctCount * 100) / totalCount else 0
        dao.upsertProfile(
            current.copy(
                xp = current.xp + effectiveXp,
                streakDays = newStreak,
                lastPlayedEpochDay = today,
                totalSolved = current.totalSolved + totalCount,
                totalCorrect = current.totalCorrect + correctCount
            )
        )
        dao.insertSession(
            SessionHistoryEntity(
                modeName = modeTitle,
                domainLabel = topicLabel,
                score = scorePercent,
                xpEarned = effectiveXp,
                correctCount = correctCount,
                totalCount = totalCount,
                durationSec = durationSec.coerceIn(0, MAX_LAB_SECONDS)
            )
        )
    }

    val evidence: Flow<List<Evidence>> = dao.observeEvidence().map { list ->
        list.mapNotNull { e ->
            val mode = Evidence.Mode.entries.firstOrNull { it.name == e.mode } ?: return@mapNotNull null
            Evidence(e.id, mode, e.skillsCsv.split(',').mapNotNull { n -> Skill.entries.firstOrNull { it.name == n } }.toSet(), e.title, e.fact, e.points, e.atMillis)
        }
    }

    /** Keeps the best proof of each case. */
    suspend fun prove(e: Evidence) = atomic {
        if ((dao.getEvidence(e.id)?.points ?: 0) <= e.points) dao.upsertEvidence(SkillEvidenceEntity(e.id, e.mode.name, e.skills.joinToString(",") { it.name }, e.title, e.fact, e.points, e.atMillis))
    }

    suspend fun awardSimulatorXp(
        topicLabel: String,
        xpEarned: Int,
        solvedCleanly: Boolean,
        durationSec: Int
    ) {
        awardLabXp(
            modeTitle = AppText.get(R.string.code_live_network_ai),
            topicLabel = topicLabel,
            xpEarned = xpEarned,
            correctCount = if (solvedCleanly) 1 else 0,
            totalCount = 1,
            durationSec = durationSec
        )
    }

    suspend fun updateCallsign(newCallsign: String) = atomic {
        val clean = newCallsign.trim().take(24).ifEmpty { "NetOps-01" }
        val current = dao.getProfileOnce() ?: EngineerProfileEntity()
        dao.upsertProfile(current.copy(callsign = clean))
    }

    suspend fun addNote(title: String, commandOrSnippet: String, domain: NetworkDomain) = withContext(Dispatchers.IO) {
        if (title.isBlank() || commandOrSnippet.isBlank()) return@withContext
        dao.insertNote(
            EngineerNoteEntity(
                title = title.trim(),
                commandOrSnippet = commandOrSnippet.trim(),
                domainName = domain.name
            )
        )
    }

    suspend fun updateNote(noteId: Long, title: String, commandOrSnippet: String, domain: NetworkDomain) = withContext(Dispatchers.IO) {
        if (title.isBlank() || commandOrSnippet.isBlank()) return@withContext
        dao.updateNote(
            noteId = noteId,
            title = title.trim(),
            commandOrSnippet = commandOrSnippet.trim(),
            domainName = domain.name
        )
    }

    suspend fun deleteNote(noteId: Long) = withContext(Dispatchers.IO) {
        dao.deleteNoteById(noteId)
    }

    // ==================== AI SPENDING ====================
    fun aiCallsSince(fromMillis: Long): Flow<List<com.warfarellen.netops.arena.data.local.AiCallEntity>> = dao.observeAiCalls(fromMillis)

    suspend fun logAiCall(call: com.warfarellen.netops.arena.data.local.AiCallEntity) = dao.insertAiCall(call)

    suspend fun priceAiCalls(host: String, model: String, price: com.warfarellen.netops.arena.data.ai.AiPrice) =
        dao.priceAiCalls(host, model, price.input, price.cached, price.output, price.characters)

    /** The ratings and the links to the results mean nothing without the requests, so they go too. */
    suspend fun clearAiCalls() = atomic {
        dao.clearAiCalls()
        dao.clearAiRatings()
        dao.clearAiResults()
    }

    val aiRatings: Flow<List<com.warfarellen.netops.arena.data.local.AiRatingEntity>> = dao.observeAiRatings()
    val aiResults: Flow<List<com.warfarellen.netops.arena.data.local.AiResultEntity>> = dao.observeAiResults()

    suspend fun rateAiRun(runId: String, score: Int) =
        dao.rateAiRun(com.warfarellen.netops.arena.data.local.AiRatingEntity(runId, score.coerceIn(1, 10), System.currentTimeMillis()))

    val aiArchive: AiArchive = RoomAiArchive(dao)

    /** Remembers which generation made [itemId]. Outside of a generation it does nothing: the player's own edits keep the link. */
    suspend fun linkAiResult(itemId: String) {
        val run = kotlin.coroutines.coroutineContext[com.warfarellen.netops.arena.data.ai.AiRun] ?: return
        dao.linkAiResult(com.warfarellen.netops.arena.data.local.AiResultEntity(itemId, run.id))
    }

    suspend fun resetAllProgress() = atomic {
        dao.clearQuestionProgress()
        dao.clearSessionHistory()
        dao.clearTopicSkills()
        dao.clearLessonProgress()
        dao.clearCareer()
        dao.clearProvider()
        dao.clearEvidence()
        dao.upsertProfile(EngineerProfileEntity(id = 1, callsign = "NetOps-01"))
    }

    private data class CustomTopologyBundle(
        val graph: TopologyGraph? = null,
        val objective: TopologyObjective? = null,
        val hops: List<TopologyHop> = emptyList(),
        val faultHopIndex: Int = -1
    )

    private fun parseCustomTopologyBundle(raw: String): CustomTopologyBundle {
        if (raw.isBlank()) return CustomTopologyBundle()
        return try {
            val obj = JSONObject(raw)
            val graphObj = obj.optJSONObject("topologyGraph")
            val objRule = obj.optJSONObject("topologyObjective")
            val graph = graphObj?.let { engines.topology.autoLayout(engines.topology.parseGraphObject(it)) }
            val objective = engines.topology.parseObjectiveObject(objRule)
            val hopsArr = obj.optJSONArray("topologyHops")
            val hops = buildList {
                if (hopsArr != null) {
                    for (i in 0 until hopsArr.length()) {
                        val h = hopsArr.optJSONObject(i) ?: continue
                        val status = runCatching {
                            HopStatus.valueOf(h.optString("status", "OK").uppercase())
                        }.getOrDefault(HopStatus.OK)
                        add(
                            TopologyHop(
                                label = h.optString("label", "Node-${i + 1}"),
                                role = h.optString("role", ""),
                                status = status
                            )
                        )
                    }
                }
            }
            val faultIdx = obj.optInt("faultHopIndex", -1)
            CustomTopologyBundle(graph, objective, hops, faultIdx)
        } catch (_: Exception) {
            CustomTopologyBundle()
        }
    }

    private fun parseJsonStringList(raw: String): List<String> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        /** A lab left open overnight is not a day of practice. */
        private const val MAX_LAB_SECONDS = 3 * 60 * 60

        const val LAB_KIND_PROTOCOL = "PROTOCOL"
        const val LAB_KIND_ANATOMY_SCENARIO = "ANATOMY_SCENARIO"
        /** Source label of a row that only hides a built-in topic. */
        private const val PRISTINE = "Built-in"
        private val WHITESPACE = Regex("\\s+")
    }
}

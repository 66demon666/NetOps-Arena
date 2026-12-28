package com.warfarellen.netops.arena.engine.ai

import com.warfarellen.netops.arena.data.ai.LessonWriter
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.CategoryReviewResult
import com.warfarellen.netops.arena.data.ai.CategoryReviewStep
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.SyllabusProgress
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.ai.CoursePlace
import com.warfarellen.netops.arena.data.ai.CurriculumQuestionDto
import com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto
import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient
import com.warfarellen.netops.arena.data.ai.SimStepPayload
import com.warfarellen.netops.arena.data.ai.SimTurnMessage
import com.warfarellen.netops.arena.engine.anatomy.AnatomyEmbedSpec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop

/**
 * Modular contract for LLM-driven network simulation, dynamic quiz generation,
 * curriculum pack synthesis/parsing, switch process anatomy generation, and AI topology tasks.
 */
interface AiEngineContract {
    /** Low-level LLM client for generic tools (assistant agent, JSON content transforms, design review). */
    val llm: LiveNetworkSimulatorClient

    suspend fun testConnection(config: AiConfig): Result<String>

    suspend fun startIncidentSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): Result<SimStepPayload>

    suspend fun stepSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        history: List<SimTurnMessage>,
        commandOrAction: String,
        requestFinalPostMortem: Boolean = false,
        graph: TopologyGraph? = null,
        hops: List<TopologyHop> = emptyList()
    ): Result<SimStepPayload>

    /** See [LiveNetworkSimulatorClient.repeatedStep]. */
    fun repeatedStep(history: List<SimTurnMessage>, command: String): SimStepPayload?

    suspend fun generateAiQuizSession(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        count: Int = 4,
        avoidTitles: List<String> = emptyList()
    ): Result<List<ChallengeQuestion>>

    suspend fun generateTopologyChallenge(
        config: AiConfig,
        requirementsPrompt: String,
        difficulty: QuizDifficulty,
        buildFromScratch: Boolean = true,
        categoryIdHint: String = "ROUTING_L3",
        topicIdHint: String = "top_ecmp_clos"
    ): Result<ChallengeQuestion>

    suspend fun generateCurriculumPack(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        /** What the other lessons of the same course cover; null for a lesson on its own. */
        course: CoursePlace? = null,
        onProgress: (LessonWriter.Progress) -> Unit = {},
        /** The lesson text while it is being written; called on a background thread. */
        onDraft: (LiveLesson) -> Unit = {}
    ): Result<ImportedCurriculumPackDto>

    /** Writes the tasks of a finished lesson that was saved without them. */
    suspend fun generateLessonTasks(
        config: AiConfig,
        lesson: ImportedCurriculumPackDto,
        categoryTitle: String,
        course: CoursePlace?
    ): Result<List<CurriculumQuestionDto>>

    /** Checks a generated category as a whole (repeats, contradictions, order) and fixes what it finds. */
    suspend fun reviewCategory(
        config: AiConfig,
        categoryTitle: String,
        packs: List<ImportedCurriculumPackDto>,
        /** Topic ids of the lessons the player has begun; asked before every change. Their text and place stay. */
        inStudy: suspend () -> Set<String>,
        onStep: (CategoryReviewStep) -> Unit
    ): CategoryReviewResult

    /** Plans a series of lessons for a brand-new category: the category itself plus an ordered list of lessons. */
    suspend fun generateCategorySyllabus(
        config: AiConfig,
        categoryPrompt: String,
        lessonCount: Int,
        /** May be called from any thread. */
        onProgress: (SyllabusProgress) -> Unit
    ): Result<CategorySyllabus>

    suspend fun generateAnatomyEmbedForArticle(
        config: AiConfig,
        articleTitle: String,
        articleSummary: String,
        preferredType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
        customInstruction: String = ""
    ): Result<AnatomyEmbedSpec>

    suspend fun generateOrEditSingleQuestion(
        config: AiConfig,
        instructionPrompt: String,
        existingQuestion: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ): Result<ChallengeQuestion>

    suspend fun generateTopologyGraph(
        config: AiConfig,
        architecturePrompt: String
    ): Result<TopologyGraph>

    suspend fun generateOrEditManualArticle(
        config: AiConfig,
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean = true
    ): Result<ManualArticle>

    fun parseCurriculumPackJson(
        rawText: String,
        fallbackCategoryId: String = "ROUTING_L3",
        sourceLabel: String = "JSON Import",
        existingTopicIdOverride: String? = null
    ): Result<ImportedCurriculumPackDto>

    fun parseSimPayload(raw: String, fallbackTitle: String): SimStepPayload
    fun parseAiQuizQuestions(raw: String, modelLabel: String): Result<List<ChallengeQuestion>>
    fun parseAiTopologyChallenge(
        raw: String,
        modelLabel: String,
        buildFromScratch: Boolean = true,
        categoryIdHint: String = "ROUTING_L3",
        topicIdHint: String = "top_ecmp_clos"
    ): Result<ChallengeQuestion>
    fun buildCurriculumPromptTemplate(topicQuery: String, categoryIdHint: String): String
    fun slugify(input: String): String
}

class ModularAiEngine(
    topologyEngine: TopologyEngineContract = ModularTopologyEngine(),
    private val client: LiveNetworkSimulatorClient = LiveNetworkSimulatorClient(topologyEngine)
) : AiEngineContract {

    override val llm: LiveNetworkSimulatorClient get() = client

    override suspend fun testConnection(config: AiConfig): Result<String> =
        client.testConnection(config)

    override suspend fun startIncidentSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): Result<SimStepPayload> =
        client.startIncidentSimulation(config, difficulty, focusLabel, playerContextSummary)

    override suspend fun stepSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        history: List<SimTurnMessage>,
        commandOrAction: String,
        requestFinalPostMortem: Boolean,
        graph: TopologyGraph?,
        hops: List<TopologyHop>
    ): Result<SimStepPayload> = client.stepSimulation(
        config = config,
        difficulty = difficulty,
        focusLabel = focusLabel,
        playerContextSummary = playerContextSummary,
        history = history,
        commandOrAction = commandOrAction,
        requestFinalPostMortem = requestFinalPostMortem,
        graph = graph,
        hops = hops
    )

    override fun repeatedStep(history: List<SimTurnMessage>, command: String): SimStepPayload? = client.repeatedStep(history, command)

    override suspend fun generateAiQuizSession(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        count: Int,
        avoidTitles: List<String>
    ): Result<List<ChallengeQuestion>> = client.generateAiQuizSession(
        config = config,
        difficulty = difficulty,
        focusLabel = focusLabel,
        playerContextSummary = playerContextSummary,
        count = count,
        avoidTitles = avoidTitles
    )

    override suspend fun generateTopologyChallenge(
        config: AiConfig,
        requirementsPrompt: String,
        difficulty: QuizDifficulty,
        buildFromScratch: Boolean,
        categoryIdHint: String,
        topicIdHint: String
    ): Result<ChallengeQuestion> = client.generateTopologyChallenge(
        config = config,
        requirementsPrompt = requirementsPrompt,
        difficulty = difficulty,
        buildFromScratch = buildFromScratch,
        categoryIdHint = categoryIdHint,
        topicIdHint = topicIdHint
    )

    override suspend fun generateCurriculumPack(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        course: CoursePlace?,
        onProgress: (LessonWriter.Progress) -> Unit,
        onDraft: (LiveLesson) -> Unit
    ): Result<ImportedCurriculumPackDto> = client.generateCurriculumPack(
        config = config,
        topicPrompt = topicPrompt,
        targetCategoryId = targetCategoryId,
        targetCategoryTitle = targetCategoryTitle,
        createNewCategory = createNewCategory,
        tier = tier,
        course = course,
        onProgress = onProgress,
        onDraft = onDraft
    )

    override suspend fun reviewCategory(
        config: AiConfig,
        categoryTitle: String,
        packs: List<ImportedCurriculumPackDto>,
        inStudy: suspend () -> Set<String>,
        onStep: (CategoryReviewStep) -> Unit
    ): CategoryReviewResult = client.reviewCategory(config, categoryTitle, packs, inStudy, onStep)

    override suspend fun generateLessonTasks(
        config: AiConfig,
        lesson: ImportedCurriculumPackDto,
        categoryTitle: String,
        course: CoursePlace?
    ): Result<List<CurriculumQuestionDto>> = client.generateLessonTasks(config, lesson, categoryTitle, course)

    override suspend fun generateCategorySyllabus(
        config: AiConfig,
        categoryPrompt: String,
        lessonCount: Int,
        onProgress: (SyllabusProgress) -> Unit
    ): Result<CategorySyllabus> = client.generateCategorySyllabus(config, categoryPrompt, lessonCount, onProgress)

    override suspend fun generateAnatomyEmbedForArticle(
        config: AiConfig,
        articleTitle: String,
        articleSummary: String,
        preferredType: DeviceArchitectureType,
        customInstruction: String
    ): Result<AnatomyEmbedSpec> = client.generateAnatomyEmbedForArticle(
        config = config,
        articleTitle = articleTitle,
        articleSummary = articleSummary,
        preferredType = preferredType,
        customInstruction = customInstruction
    )

    override suspend fun generateOrEditSingleQuestion(
        config: AiConfig,
        instructionPrompt: String,
        existingQuestion: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ): Result<ChallengeQuestion> = client.generateOrEditSingleQuestion(
        config = config,
        instructionPrompt = instructionPrompt,
        existingQuestion = existingQuestion,
        domain = domain,
        categoryId = categoryId,
        topicId = topicId,
        preferredType = preferredType,
        difficulty = difficulty
    )

    override suspend fun generateTopologyGraph(
        config: AiConfig,
        architecturePrompt: String
    ): Result<TopologyGraph> = client.generateTopologyGraph(config, architecturePrompt)

    override suspend fun generateOrEditManualArticle(
        config: AiConfig,
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean
    ): Result<ManualArticle> = client.generateOrEditManualArticle(
        config = config,
        instructionPrompt = instructionPrompt,
        existingArticle = existingArticle,
        targetSection = targetSection,
        domain = domain,
        categoryId = categoryId,
        includeAnatomyEmbed = includeAnatomyEmbed
    )

    override fun parseCurriculumPackJson(
        rawText: String,
        fallbackCategoryId: String,
        sourceLabel: String,
        existingTopicIdOverride: String?
    ): Result<ImportedCurriculumPackDto> = CurriculumTransfer.parseCurriculumPackJson(
        rawText = rawText,
        fallbackCategoryId = fallbackCategoryId,
        sourceLabel = sourceLabel,
        existingTopicIdOverride = existingTopicIdOverride
    )

    override fun parseSimPayload(raw: String, fallbackTitle: String): SimStepPayload =
        client.parseSimPayload(raw, fallbackTitle)

    override fun parseAiQuizQuestions(raw: String, modelLabel: String): Result<List<ChallengeQuestion>> =
        client.parseAiQuizQuestions(raw, modelLabel)

    override fun parseAiTopologyChallenge(
        raw: String,
        modelLabel: String,
        buildFromScratch: Boolean,
        categoryIdHint: String,
        topicIdHint: String
    ): Result<ChallengeQuestion> = client.parseAiTopologyChallenge(
        raw = raw,
        modelLabel = modelLabel,
        buildFromScratch = buildFromScratch,
        categoryIdHint = categoryIdHint,
        topicIdHint = topicIdHint
    )

    override fun buildCurriculumPromptTemplate(topicQuery: String, categoryIdHint: String): String =
        CurriculumTransfer.buildExternalAiPromptTemplate(topicQuery, categoryIdHint)

    override fun slugify(input: String): String = CurriculumTransfer.slugify(input)
}

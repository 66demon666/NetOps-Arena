package com.warfarellen.netops.arena.engine.quiz

import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import com.warfarellen.netops.arena.model.AnswerNormalizer
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.DomainMastery
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.LevelPolicy
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicProgressRecord
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class ModularQuizEngine(
    private val subnetEngine: SubnetEngineContract = ModularSubnetEngine()
) : QuizEngineContract {

    override fun normalizeAnswer(raw: String): String {
        return AnswerNormalizer.normalize(raw)
    }

    override fun evaluateExactInput(input: String, expectedAnswers: List<String>): Boolean {
        val norm = normalizeAnswer(input)
        if (norm.isBlank()) return false
        return expectedAnswers.any { normalizeAnswer(it) == norm }
    }

    override fun evaluateSequence(
        selectedIndices: List<Int>,
        expectedIndices: List<Int>
    ): Boolean {
        return expectedIndices.isNotEmpty() && selectedIndices == expectedIndices
    }

    override fun evaluateMatchPairs(selection: Map<Int, Int>, pairCount: Int): Boolean {
        if (pairCount <= 0 || selection.size != pairCount) return false
        return (0 until pairCount).all { leftIdx -> selection[leftIdx] == leftIdx }
    }

    override fun shuffledRightIndices(questionId: String, pairCount: Int): List<Int> {
        if (pairCount <= 0) return emptyList()
        val shuffled = (0 until pairCount).shuffled(Random(questionId.hashCode()))
        // An unshuffled column would show every pair already matched.
        val alreadySolved = pairCount > 1 && shuffled.indices.all { shuffled[it] == it }
        return if (alreadySolved) shuffled.drop(1) + shuffled.first() else shuffled
    }

    override fun evaluateFaultHop(selectedIndex: Int?, faultHopIndex: Int): Boolean {
        return selectedIndex != null && selectedIndex == faultHopIndex
    }

    override fun nextReviewIntervalMillis(isCorrect: Boolean, correctStreak: Int): Long {
        if (!isCorrect) return 5 * 60 * 1000L
        val days = when {
            correctStreak <= 1 -> 1L
            correctStreak == 2 -> 3L
            correctStreak == 3 -> 7L
            correctStreak == 4 -> 16L
            else -> 35L
        }
        return days * 24 * 60 * 60 * 1000L
    }

    /**
     * Strict Zero-Points Rule: 0 correct answers strictly awards 0 XP.
     */
    override fun calculateSessionXp(
        mode: GameMode,
        correctCount: Int,
        maxCombo: Int,
        difficulty: QuizDifficulty
    ): Int {
        if (correctCount <= 0) return 0
        val diffBonus = if (difficulty == QuizDifficulty.ADAPTIVE) 1.1f
        else LevelPolicy.forDifficulty(difficulty).xpMultiplier
        val baseXp = correctCount * 30 + maxCombo * 10
        // Mode multipliers are flat (1.0): the reward must not steer players toward the "richest" mode.
        // The daily shift gets a fixed bonus instead of doubling every task.
        val dailyBonus = if (mode == GameMode.DAILY_INCIDENT) DAILY_BONUS_XP else 0
        return ((baseXp * mode.xpMultiplier * diffBonus).toInt() + dailyBonus).coerceAtLeast(20)
    }

    override fun calculateLabXp(correctCount: Int, requestedXp: Int): Int {
        return if (correctCount <= 0) 0 else requestedXp.coerceAtLeast(0)
    }

    override fun computeUpdatedStreak(
        lastPlayedEpochDay: Long,
        currentStreak: Int,
        todayEpochDay: Long
    ): Int {
        return when {
            lastPlayedEpochDay == 0L -> 1
            // "Later than today" happens after flying west or a clock change: the streak is not lost.
            lastPlayedEpochDay >= todayEpochDay -> currentStreak.coerceAtLeast(1)
            lastPlayedEpochDay == todayEpochDay - 1L -> currentStreak + 1
            else -> 1
        }
    }

    override fun selectPrioritizedQuestions(
        mode: GameMode,
        allQuestions: List<ChallengeQuestion>,
        mergedTopics: List<TopicNode>,
        progressById: Map<String, TopicProgressRecord>,
        profileXp: Int,
        focusDomain: NetworkDomain?,
        focusCategoryId: String?,
        focusTopicId: String?,
        difficulty: QuizDifficulty,
        count: Int,
        todayEpochDay: Long,
        nowMillis: Long,
        topicRatings: Map<String, Double>,
        preferredCategoryIds: Set<String>,
        aiShare: Int?
    ): List<ChallengeQuestion> {
        if (mode == GameMode.SUBNET_BLITZ) {
            return subnetEngine.generateSubnetBlitzSession(
                count = count,
                difficulty = difficulty,
                seed = nowMillis
            )
        }

        if (mode == GameMode.DAILY_INCIDENT) {
            val rng = Random(todayEpochDay)
            val want = (count - 1).coerceAtLeast(1)
            // Personal daily mix: up to 2 weak/due items, 1 unseen, the rest random (still seeded by the day).
            val due = allQuestions.filter { q ->
                val p = progressById[q.id]
                p != null && (!p.lastResultCorrect || p.nextReviewAtMillis <= nowMillis)
            }.shuffled(rng).take(2.coerceAtMost(want))
            val unseen = allQuestions.filter { progressById[it.id] == null }
                .shuffled(rng).take(1.coerceAtMost((want - due.size).coerceAtLeast(0)))
            val chosen = due + unseen
            val chosenIds = chosen.mapTo(HashSet()) { it.id }
            val curated = chosen + allQuestions.filter { it.id !in chosenIds }.shuffled(rng).take((want - chosen.size).coerceAtLeast(0))
            val subnet = subnetEngine.generateSubnetBlitzSession(
                count = 1,
                difficulty = difficulty,
                seed = todayEpochDay
            )
            return curated + subnet
        }

        val rawPool = when {
            // Topic practice stays strictly on the topic; neighbours are used only if it has no tasks at all.
            focusTopicId != null -> {
                val direct = allQuestions.filter { it.topicId == focusTopicId }
                val topic = mergedTopics.firstOrNull { it.id == focusTopicId }
                if (direct.isNotEmpty() || topic == null) direct
                else allQuestions.filter { it.categoryId == topic.categoryId }
            }
            focusCategoryId != null -> allQuestions.filter { it.categoryId == focusCategoryId }
            focusDomain != null -> allQuestions.filter { it.domain == focusDomain }
            mode == GameMode.TRACK_DRILL -> allQuestions
            mode == GameMode.HARDCORE_LAB -> allQuestions.filter { it.difficulty == 3 }
            mode == GameMode.INCIDENT_LAB -> allQuestions.filter {
                it.modeTag == GameMode.INCIDENT_LAB || it.cliOutput != null
            }
            mode == GameMode.PACKET_PATH -> allQuestions.filter {
                it.modeTag == GameMode.PACKET_PATH || it.topologyHops.isNotEmpty()
            }
            mode == GameMode.TOPOLOGY_LAB -> allQuestions.filter {
                it.challengeType == ChallengeType.TOPOLOGY_BUILD
            }
            mode == GameMode.PROTOCOL_BLITZ -> allQuestions.filter { it.modeTag == GameMode.PROTOCOL_BLITZ }
            else -> allQuestions
        }.ifEmpty { allQuestions }

        // A fixed level is a hard window, not just an ordering: Junior never gets Senior tasks and
        // Senior never gets warm-ups, unless the pool is too small to fill the session.
        val pool = if (difficulty == QuizDifficulty.ADAPTIVE) rawPool else {
            val policy = LevelPolicy.forDifficulty(difficulty)
            rawPool.filter { it.difficulty in policy.difficulties }.takeIf { it.size >= count }
                ?: rawPool.filter { it.difficulty in policy.fallbackDifficulties }.ifEmpty { rawPool }
        }

        val targetDiff = when (difficulty) {
            QuizDifficulty.L1_NOC -> 1
            QuizDifficulty.L2_MIDDLE -> 2
            QuizDifficulty.L3_SENIOR -> 3
            QuizDifficulty.ADAPTIVE -> if (topicRatings.isNotEmpty()) {
                AdaptiveSkill.targetDifficulty(topicRatings.values.average())
            } else when {
                profileXp < 250 -> 1
                profileXp < 900 -> 2
                else -> 3
            }
        }
        val globalRating = if (topicRatings.isEmpty()) AdaptiveSkill.START_RATING else topicRatings.values.average()
        // Adaptive mode: per-topic target difficulty (≈70% expected success) from the skill model.
        fun adaptiveTarget(q: ChallengeQuestion): Int =
            AdaptiveSkill.targetDifficulty(topicRatings[q.topicId] ?: globalRating)

        // Shuffle first, then rely on the stable sort: a random key inside the comparator
        // violates the Comparator contract and can crash TimSort.
        val prioritized = pool.shuffled().sortedWith(
            compareBy<ChallengeQuestion> { q ->
                val p = progressById[q.id]
                val healthBucket = when {
                    p == null -> 1
                    !p.lastResultCorrect -> 0
                    p.nextReviewAtMillis <= nowMillis -> 2
                    else -> 3
                }
                // Specialisation: outside-of-track questions get a small penalty in unfocused drills.
                val specPenalty = if (
                    preferredCategoryIds.isNotEmpty() && focusTopicId == null && focusCategoryId == null &&
                    focusDomain == null && q.categoryId !in preferredCategoryIds
                ) 2 else 0
                if (difficulty == QuizDifficulty.ADAPTIVE && topicRatings.isNotEmpty()) {
                    abs(q.difficulty - adaptiveTarget(q)) * 2 + healthBucket + specPenalty
                } else if (difficulty == QuizDifficulty.ADAPTIVE || mode == GameMode.TRACK_DRILL) {
                    healthBucket + specPenalty
                } else {
                    abs(q.difficulty - targetDiff) * 4 + healthBucket
                }
            }.thenBy { q ->
                abs(q.difficulty - targetDiff)
            }
        )

        return if (aiShare == null) prioritized.take(count) else takeWithAiShare(prioritized, count, aiShare)
    }

    private fun takeWithAiShare(prioritized: List<ChallengeQuestion>, count: Int, aiShare: Int): List<ChallengeQuestion> {
        val (ai, base) = prioritized.partition { it.isAiMade }
        // A session is short, so the fraction is played by chance: 10% of 4 tasks is an AI task in 4 sessions of 10.
        val exact = count * aiShare.coerceIn(0, 100) / 100.0
        val wanted = exact.toInt() + if (Random.nextDouble() < exact - exact.toInt()) 1 else 0
        val aiCount = wanted.coerceAtLeast(count - base.size).coerceAtMost(ai.size)
        val chosen = (ai.take(aiCount) + base.take(count - aiCount)).mapTo(HashSet()) { it.id }
        return prioritized.filter { it.id in chosen }
    }

    override fun computeDomainMastery(
        categories: List<CategoryInfo>,
        allQuestions: List<ChallengeQuestion>,
        progressById: Map<String, TopicProgressRecord>,
        nowMillis: Long
    ): List<DomainMastery> {
        val questionsByCategory = allQuestions.groupBy { it.categoryId }
        return categories.map { cat ->
            val catQuestions = questionsByCategory[cat.id].orEmpty()
            var totalWeight = 0f
            var earnedWeight = 0f
            var masteredCount = 0
            var needsReviewCount = 0
            var totalAttempts = 0
            var weightedAccuracyNum = 0f
            var weightedAccuracyDen = 0f
            var retentionSum = 0f
            var retentionCount = 0
            var l3SolvedCount = 0

            catQuestions.forEach { q ->
                val w = questionWeight(q)
                totalWeight += w
                val p = progressById[q.id]
                if (p != null && p.attempts > 0) {
                    totalAttempts += p.attempts
                    val qAcc = (p.correctCount.toFloat() / p.attempts.coerceAtLeast(1)).coerceIn(0f, 1f)
                    weightedAccuracyNum += qAcc * w
                    weightedAccuracyDen += w

                    val retention = retentionFactor(p, nowMillis)
                    if (p.lastResultCorrect && p.correctCount > 0) {
                        retentionSum += retention
                        retentionCount++
                        masteredCount++
                        earnedWeight += w * retention * (0.65f + 0.35f * qAcc)
                        if (q.difficulty >= 3) l3SolvedCount++
                    } else {
                        needsReviewCount++
                        earnedWeight += w * 0.15f * qAcc
                    }
                    if (p.lastResultCorrect && p.nextReviewAtMillis <= nowMillis) {
                        needsReviewCount++
                    }
                }
            }

            val weightedAccuracy = if (weightedAccuracyDen > 0f) {
                ((weightedAccuracyNum / weightedAccuracyDen) * 100f).roundToInt().coerceIn(0, 100)
            } else 0
            val weightedRatio = if (totalWeight > 0f) {
                (earnedWeight / totalWeight).coerceIn(0f, 1f)
            } else 0f
            val avgRetention = if (retentionCount > 0) {
                ((retentionSum / retentionCount) * 100f).roundToInt().coerceIn(0, 100)
            } else 100

            DomainMastery(
                domain = cat.builtInDomain ?: NetworkDomain.MODERN_PROTOCOLS,
                category = cat,
                totalQuestions = catQuestions.size,
                masteredCount = masteredCount,
                needsReviewCount = needsReviewCount,
                accuracyPercent = weightedAccuracy,
                weightedMasteryRatio = weightedRatio,
                retentionPercent = avgRetention,
                l3SolvedCount = l3SolvedCount,
                totalAttempts = totalAttempts
            )
        }
    }

    override fun computeTopicMastery(
        topics: List<TopicNode>,
        allQuestions: List<ChallengeQuestion>,
        progressById: Map<String, TopicProgressRecord>,
        nowMillis: Long
    ): List<TopicMasteryState> {
        val statusByTopicId = mutableMapOf<String, TopicMasteryState>()
        val questionsByTopic = allQuestions.groupBy { it.topicId }

        val raw = topics.map { topic ->
            val questions = questionsByTopic[topic.id].orEmpty()
            val progresses = questions.mapNotNull { progressById[it.id] }
            val attempts = progresses.sumOf { it.attempts }
            val correct = progresses.sumOf { it.correctCount }
            val mastered = progresses.count { it.correctCount > 0 && it.lastResultCorrect }
            val answered = progresses.count { it.attempts > 0 }
            val openMistakes = progresses.count { !it.lastResultCorrect && it.attempts > 0 }
            // By the last answers, so that solving the failed tasks clears it. One mistake is only a reason to review.
            val isWeak = openMistakes >= 2 && (answered - openMistakes) * 100 < answered * WEAK_BELOW_PERCENT
            val hasDueReview = progresses.any { it.lastResultCorrect && it.nextReviewAtMillis <= nowMillis }
            val accuracy = if (attempts > 0) (correct * 100) / attempts else 0

            val health = when {
                attempts == 0 -> TopicHealth.UNEXPLORED
                isWeak -> TopicHealth.WEAK
                openMistakes > 0 || hasDueReview -> TopicHealth.REVIEW_DUE
                else -> TopicHealth.STRONG
            }

            topic to TopicMasteryState(
                topic = topic,
                totalQuestions = questions.size,
                attempts = attempts,
                correctCount = correct,
                masteredQuestions = mastered,
                accuracyPercent = accuracy,
                health = health,
                isUnlocked = true,
                openMistakes = openMistakes
            )
        }

        raw.forEach { (topic, state) -> statusByTopicId[topic.id] = state }

        return raw.map { (topic, state) ->
            val prereqsMet = topic.prerequisites.isEmpty() || topic.prerequisites.any { preId ->
                val pre = statusByTopicId[preId]
                pre != null && pre.health != TopicHealth.UNEXPLORED
            }
            state.copy(isUnlocked = prereqsMet || state.attempts > 0)
        }
    }

    private fun questionWeight(q: ChallengeQuestion): Float {
        val diffWeight = when (q.difficulty) {
            3 -> 2.0f
            2 -> 1.45f
            else -> 1.0f
        }
        val rigorWeight = when (q.challengeType) {
            ChallengeType.TOPOLOGY_BUILD -> 1.5f
            ChallengeType.EXACT_INPUT -> 1.35f
            ChallengeType.TOPOLOGY_FAULT_TAP -> 1.25f
            ChallengeType.ORDERED_SEQUENCE -> 1.15f
            ChallengeType.MATCH_PAIRS -> 1.0f
        }
        return diffWeight * rigorWeight
    }

    private fun retentionFactor(progress: TopicProgressRecord, nowMillis: Long): Float {
        if (!progress.lastResultCorrect || progress.correctCount <= 0) return 0.25f
        if (progress.nextReviewAtMillis <= 0L || progress.nextReviewAtMillis >= nowMillis) return 1.0f
        val overdueDays = ((nowMillis - progress.nextReviewAtMillis).toFloat() / 86_400_000f).coerceAtLeast(0f)
        return (1.0f - (overdueDays * 0.08f)).coerceIn(0.55f, 1.0f)
    }

    companion object {
        /** A topic is weak when a smaller share of its answered tasks is solved now. */
        private const val WEAK_BELOW_PERCENT = 65

        private const val DAILY_BONUS_XP = 50
    }
}

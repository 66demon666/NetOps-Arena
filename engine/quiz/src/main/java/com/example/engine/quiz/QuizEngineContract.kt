package com.example.engine.quiz

import com.example.model.CategoryInfo
import com.example.model.ChallengeQuestion
import com.example.model.CompetencyProfile
import com.example.model.DomainMastery
import com.example.model.GameMode
import com.example.model.NetworkDomain
import com.example.model.QuizDifficulty
import com.example.model.TopicMasteryState
import com.example.model.TopicNode
import com.example.model.TopicProgressRecord

/**
 * Modular contract for interactive quiz evaluation, SM-2 spaced repetition,
 * prioritized question scheduling, XP scoring, and deepened competency analytics.
 */
interface QuizEngineContract {
    fun normalizeAnswer(raw: String): String
    fun evaluateExactInput(input: String, expectedAnswers: List<String>): Boolean
    fun evaluateSequence(selectedIndices: List<Int>, expectedIndices: List<Int>): Boolean
    fun evaluateMatchPairs(selection: Map<Int, Int>, pairCount: Int): Boolean
    fun shuffledRightIndices(questionId: String, pairCount: Int): List<Int>
    fun evaluateFaultHop(selectedIndex: Int?, faultHopIndex: Int): Boolean

    /** Delay before the next review after [correctStreak] successful reviews in a row (this answer included). */
    fun nextReviewIntervalMillis(isCorrect: Boolean, correctStreak: Int): Long
    fun calculateSessionXp(
        mode: GameMode,
        correctCount: Int,
        maxCombo: Int,
        difficulty: QuizDifficulty
    ): Int
    fun calculateLabXp(correctCount: Int, requestedXp: Int): Int
    fun computeUpdatedStreak(lastPlayedEpochDay: Long, currentStreak: Int, todayEpochDay: Long): Int

    fun selectPrioritizedQuestions(
        mode: GameMode,
        allQuestions: List<ChallengeQuestion>,
        mergedTopics: List<TopicNode>,
        progressById: Map<String, TopicProgressRecord>,
        profileXp: Int,
        focusDomain: NetworkDomain? = null,
        focusCategoryId: String? = null,
        focusTopicId: String? = null,
        difficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
        count: Int = 5,
        todayEpochDay: Long = System.currentTimeMillis() / 86_400_000L,
        nowMillis: Long = System.currentTimeMillis(),
        topicRatings: Map<String, Double> = emptyMap(),
        preferredCategoryIds: Set<String> = emptySet()
    ): List<ChallengeQuestion>

    fun computeDomainMastery(
        categories: List<CategoryInfo>,
        allQuestions: List<ChallengeQuestion>,
        progressById: Map<String, TopicProgressRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DomainMastery>

    fun computeTopicMastery(
        topics: List<TopicNode>,
        allQuestions: List<ChallengeQuestion>,
        progressById: Map<String, TopicProgressRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<TopicMasteryState>

    fun computeCompetencyProfile(
        categories: List<CategoryInfo>,
        topics: List<TopicNode>,
        allQuestions: List<ChallengeQuestion>,
        progressById: Map<String, TopicProgressRecord>,
        profileXp: Int,
        nowMillis: Long = System.currentTimeMillis(),
        precomputedDomains: List<DomainMastery>? = null,
        precomputedTopics: List<TopicMasteryState>? = null
    ): CompetencyProfile
}

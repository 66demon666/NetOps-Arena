package com.warfarellen.netops.arena.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface NetOpsDao {
    /** Runs [block] as one transaction: either all of its writes are stored or none. */
    @Transaction
    suspend fun inTransaction(block: suspend () -> Unit) = block()

    @Query("SELECT * FROM engineer_profile WHERE id = 1")
    fun observeProfile(): Flow<EngineerProfileEntity?>

    @Query("SELECT * FROM engineer_profile WHERE id = 1")
    suspend fun getProfileOnce(): EngineerProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: EngineerProfileEntity)

    @Query("SELECT * FROM question_progress")
    fun observeAllQuestionProgress(): Flow<List<QuestionProgressEntity>>

    @Query("SELECT * FROM question_progress")
    suspend fun getAllQuestionProgressOnce(): List<QuestionProgressEntity>

    @Query("SELECT * FROM question_progress WHERE questionId = :questionId")
    suspend fun getQuestionProgressOnce(questionId: String): QuestionProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestionProgress(progress: QuestionProgressEntity)

    @Query("SELECT * FROM session_history ORDER BY playedAtMillis DESC LIMIT 20")
    fun observeRecentSessions(): Flow<List<SessionHistoryEntity>>

    @Insert
    suspend fun insertSession(session: SessionHistoryEntity)

    @Query("SELECT * FROM engineer_notes ORDER BY createdAtMillis DESC")
    fun observeNotes(): Flow<List<EngineerNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: EngineerNoteEntity)

    @Query("UPDATE engineer_notes SET title = :title, commandOrSnippet = :commandOrSnippet, domainName = :domainName WHERE id = :noteId")
    suspend fun updateNote(noteId: Long, title: String, commandOrSnippet: String, domainName: String)

    @Query("DELETE FROM engineer_notes WHERE id = :noteId")
    suspend fun deleteNoteById(noteId: Long)

    @Query("DELETE FROM question_progress")
    suspend fun clearQuestionProgress()

    @Query("DELETE FROM session_history")
    suspend fun clearSessionHistory()

    // Custom Categories, Topics, Questions
    @Query("SELECT * FROM custom_categories ORDER BY titleRu ASC")
    fun observeCustomCategories(): Flow<List<CustomCategoryEntity>>

    @Query("SELECT * FROM custom_categories")
    suspend fun getCustomCategoriesOnce(): List<CustomCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomCategory(category: CustomCategoryEntity)

    @Query("DELETE FROM custom_categories WHERE id = :id")
    suspend fun deleteCustomCategory(id: String)

    @Query("DELETE FROM custom_categories WHERE id IN (:ids)")
    suspend fun deleteCustomCategoriesByIds(ids: List<String>)

    @Query("SELECT * FROM custom_topics ORDER BY tier ASC, titleRu ASC")
    fun observeCustomTopics(): Flow<List<CustomTopicEntity>>

    @Query("SELECT * FROM custom_topics")
    suspend fun getCustomTopicsOnce(): List<CustomTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomTopic(topic: CustomTopicEntity)

    @Query("DELETE FROM custom_topics WHERE id = :id")
    suspend fun deleteCustomTopic(id: String)

    @Query("DELETE FROM custom_topics WHERE id IN (:ids)")
    suspend fun deleteCustomTopicsByIds(ids: List<String>)

    @Query("SELECT * FROM custom_questions")
    fun observeCustomQuestions(): Flow<List<CustomQuestionEntity>>

    @Query("SELECT * FROM custom_questions")
    suspend fun getCustomQuestionsOnce(): List<CustomQuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomQuestions(questions: List<CustomQuestionEntity>)

    @Query("DELETE FROM custom_questions WHERE id = :id")
    suspend fun deleteCustomQuestion(id: String)

    @Query("DELETE FROM custom_questions WHERE id IN (:ids)")
    suspend fun deleteCustomQuestionsByIds(ids: List<String>)

    @Query("DELETE FROM custom_questions WHERE sourceLabel LIKE 'AI Кеш%' OR sourceLabel LIKE 'AI cache%' OR id LIKE 'ai_cache_%'")
    suspend fun clearAiCachedQuestions()

    // Custom Field Manual Articles
    @Query("SELECT * FROM custom_articles ORDER BY title ASC")
    fun observeCustomArticles(): Flow<List<CustomArticleEntity>>

    @Query("SELECT * FROM custom_articles")
    suspend fun getCustomArticlesOnce(): List<CustomArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomArticle(article: CustomArticleEntity)

    @Query("DELETE FROM custom_articles WHERE id = :id")
    suspend fun deleteCustomArticle(id: String)

    @Query("DELETE FROM custom_articles WHERE id IN (:ids)")
    suspend fun deleteCustomArticlesByIds(ids: List<String>)

    // Custom Wire Lab Protocols & Device Anatomy Scenarios
    @Query("SELECT * FROM custom_lab_items")
    fun observeCustomLabItems(): Flow<List<CustomLabItemEntity>>

    @Query("SELECT * FROM custom_lab_items")
    suspend fun getCustomLabItemsOnce(): List<CustomLabItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomLabItem(item: CustomLabItemEntity)

    @Query("DELETE FROM custom_lab_items WHERE id = :id")
    suspend fun deleteCustomLabItem(id: String)

    @Query("DELETE FROM custom_lab_items WHERE id IN (:ids)")
    suspend fun deleteCustomLabItemsByIds(ids: List<String>)

    // Saved Topologies (Player & External AI)
    @Query("SELECT * FROM saved_topologies ORDER BY updatedAtMillis DESC")
    fun observeSavedTopologies(): Flow<List<SavedTopologyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedTopology(topology: SavedTopologyEntity)

    @Query("DELETE FROM saved_topologies WHERE id = :id")
    suspend fun deleteSavedTopology(id: String)

    // ==================== ADAPTIVE SKILL ====================
    @Query("SELECT * FROM topic_skill")
    fun observeTopicSkills(): Flow<List<TopicSkillEntity>>

    @Query("SELECT * FROM topic_skill WHERE topicId = :topicId")
    suspend fun getTopicSkillOnce(topicId: String): TopicSkillEntity?

    @Query("SELECT * FROM topic_skill")
    suspend fun getTopicSkillsOnce(): List<TopicSkillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicSkill(skill: TopicSkillEntity)

    @Query("DELETE FROM topic_skill")
    suspend fun clearTopicSkills()

    // ==================== CONTENT REVISIONS ====================
    @Insert
    suspend fun insertRevision(revision: ContentRevisionEntity)

    @Query("SELECT * FROM content_revisions WHERE kind = :kind AND itemId = :itemId ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getRevisions(kind: String, itemId: String): List<ContentRevisionEntity>

    @Query("SELECT * FROM content_revisions WHERE id = :id")
    suspend fun getRevision(id: Long): ContentRevisionEntity?

    @Query("SELECT COUNT(*) FROM content_revisions")
    fun observeRevisionCount(): Flow<Int>

    @Query("SELECT * FROM session_history WHERE playedAtMillis >= :fromMillis")
    suspend fun getSessionsSince(fromMillis: Long): List<SessionHistoryEntity>

    @Query("SELECT * FROM session_history WHERE playedAtMillis >= :fromMillis")
    fun observeSessionsSince(fromMillis: Long): Flow<List<SessionHistoryEntity>>

    @Query("SELECT * FROM saved_topologies")
    suspend fun getSavedTopologiesOnce(): List<SavedTopologyEntity>

    // ==================== COURSE PROGRESS ====================
    @Query("SELECT * FROM lesson_progress")
    fun observeLessonProgress(): Flow<List<LessonProgressEntity>>

    @Query("SELECT * FROM lesson_progress")
    suspend fun getLessonProgressOnce(): List<LessonProgressEntity>

    @Query("SELECT * FROM lesson_progress WHERE stepKey = :key")
    suspend fun getLessonProgress(key: String): LessonProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLessonProgress(progress: LessonProgressEntity)

    @Query("DELETE FROM lesson_progress")
    suspend fun clearLessonProgress()

    // ==================== SKILLS ====================
    @Query("SELECT * FROM skill_evidence ORDER BY atMillis DESC")
    fun observeEvidence(): Flow<List<SkillEvidenceEntity>>

    @Query("SELECT * FROM skill_evidence WHERE id = :id")
    suspend fun getEvidence(id: String): SkillEvidenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvidence(evidence: SkillEvidenceEntity)

    @Query("DELETE FROM skill_evidence")
    suspend fun clearEvidence()

    // ==================== PROVIDER ====================
    @Query("SELECT * FROM provider_games WHERE id = 1")
    suspend fun getProvider(): ProviderGameEntity?

    @androidx.room.Upsert
    suspend fun saveProvider(game: ProviderGameEntity)

    @Query("DELETE FROM provider_games")
    suspend fun clearProvider()

    // ==================== CAREER ====================
    @Query("SELECT * FROM career_games WHERE id = 1")
    fun observeCareer(): Flow<CareerGameEntity?>

    @Query("SELECT * FROM career_games WHERE id = 1")
    suspend fun getCareer(): CareerGameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCareer(game: CareerGameEntity)

    @Query("DELETE FROM career_games")
    suspend fun clearCareer()

    // ==================== AI SPENDING ====================
    @Query("SELECT * FROM ai_calls WHERE startedAtMillis >= :fromMillis")
    fun observeAiCalls(fromMillis: Long): Flow<List<AiCallEntity>>

    @Insert
    suspend fun insertAiCall(call: AiCallEntity)

    /** Fills in the cost where it was unknown; the prices are in dollars per million tokens. */
    @Query(
        "UPDATE ai_calls SET costUsd = ((inputTokens - cachedTokens) * :input + cachedTokens * :cached + outputTokens * :output + characters * :characters) / 1000000.0 " +
            "WHERE host = :host AND model = :model AND isCounted = 1 AND costUsd IS NULL"
    )
    suspend fun priceAiCalls(host: String, model: String, input: Double, cached: Double, output: Double, characters: Double)

    @Query("DELETE FROM ai_calls")
    suspend fun clearAiCalls()

    @Query("SELECT * FROM ai_ratings")
    fun observeAiRatings(): Flow<List<AiRatingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rateAiRun(rating: AiRatingEntity)

    @Query("DELETE FROM ai_ratings")
    suspend fun clearAiRatings()

    @Query("SELECT * FROM ai_results")
    fun observeAiResults(): Flow<List<AiResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun linkAiResult(result: AiResultEntity)

    @Query("DELETE FROM ai_results")
    suspend fun clearAiResults()

    @Query("SELECT id, title, isDone, updatedAtMillis FROM ai_archive WHERE kind = :kind ORDER BY updatedAtMillis DESC")
    fun observeAiArchive(kind: String): Flow<List<com.warfarellen.netops.arena.data.ArchivedItem>>

    @Query("SELECT payload FROM ai_archive WHERE kind = :kind ORDER BY updatedAtMillis DESC")
    fun observeAiArchiveTexts(kind: String): Flow<List<String>>

    @Query("SELECT payload FROM ai_archive WHERE kind = :kind AND id = :id")
    suspend fun getAiArchive(kind: String, id: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAiArchive(item: AiArchiveEntity)

    @Query("DELETE FROM ai_archive WHERE kind = :kind AND id = :id")
    suspend fun deleteAiArchive(kind: String, id: String)

    @Query("DELETE FROM ai_archive WHERE kind = :kind AND id NOT IN (SELECT id FROM ai_archive WHERE kind = :kind ORDER BY updatedAtMillis DESC LIMIT :keep)")
    suspend fun trimAiArchive(kind: String, keep: Int)
}

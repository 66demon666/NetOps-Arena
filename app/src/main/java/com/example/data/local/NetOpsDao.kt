package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NetOpsDao {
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

    @Query("DELETE FROM custom_questions WHERE topicId = :topicId")
    suspend fun deleteCustomQuestionsByTopic(topicId: String)

    @Query("DELETE FROM custom_questions WHERE id IN (:ids)")
    suspend fun deleteCustomQuestionsByIds(ids: List<String>)

    @Query("DELETE FROM custom_questions WHERE sourceLabel LIKE 'AI Кеш%' OR id LIKE 'ai_cache_%'")
    suspend fun clearAiCachedQuestions()

    // Custom Field Manual Articles
    @Query("SELECT * FROM custom_articles ORDER BY title ASC")
    fun observeCustomArticles(): Flow<List<CustomArticleEntity>>

    @Query("SELECT * FROM custom_articles")
    suspend fun getCustomArticlesOnce(): List<CustomArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomArticle(article: CustomArticleEntity)

    @Query("DELETE FROM custom_articles WHERE topicId = :topicId")
    suspend fun deleteCustomArticlesByTopic(topicId: String)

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
}


package com.warfarellen.netops.arena.data.local

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import org.json.JSONObject

/** Kinds of editable content tracked in [ContentRevisionEntity]. */
enum class ContentKind(val titleRu: String) {
    QUESTION(AppText.get(R.string.code_task)),
    ARTICLE(AppText.get(R.string.code_lesson_article)),
    TOPIC(AppText.get(R.string.code_topic)),
    CATEGORY(AppText.get(R.string.code_category)),
    LAB_ITEM(AppText.get(R.string.code_protocol_scenario)),
    TOPOLOGY(AppText.get(R.string.code_topology))
}

/**
 * Flat JSON snapshots of the custom-content rows. An empty snapshot means "the item had no custom row":
 * restoring it removes the override (built-in original comes back) or the newly created item.
 */
object ContentRevisionCodec {

    fun encode(e: CustomQuestionEntity): String = JSONObject()
        .put("id", e.id).put("categoryId", e.categoryId).put("topicId", e.topicId)
        .put("difficulty", e.difficulty).put("challengeTypeName", e.challengeTypeName)
        .put("title", e.title).put("scenario", e.scenario).put("cliOutput", e.cliOutput ?: JSONObject.NULL)
        .put("optionsJson", e.optionsJson).put("correctIndex", e.correctIndex)
        .put("correctIndicesCsv", e.correctIndicesCsv).put("expectedAnswersJson", e.expectedAnswersJson)
        .put("inputHint", e.inputHint).put("correctOrderCsv", e.correctOrderCsv)
        .put("topologyJson", e.topologyJson).put("postMortem", e.postMortem)
        .put("standardRef", e.standardRef).put("sourceLabel", e.sourceLabel).put("isDeleted", e.isDeleted)
        .put("lessonStepKey", e.lessonStepKey)
        .toString()

    fun decodeQuestion(s: String): CustomQuestionEntity = JSONObject(s).run {
        CustomQuestionEntity(
            id = getString("id"), categoryId = getString("categoryId"), topicId = getString("topicId"),
            difficulty = getInt("difficulty"), challengeTypeName = getString("challengeTypeName"),
            title = getString("title"), scenario = getString("scenario"),
            cliOutput = if (isNull("cliOutput")) null else optString("cliOutput"),
            optionsJson = optString("optionsJson", "[]"), correctIndex = optInt("correctIndex"),
            correctIndicesCsv = optString("correctIndicesCsv"), expectedAnswersJson = optString("expectedAnswersJson", "[]"),
            inputHint = optString("inputHint"), correctOrderCsv = optString("correctOrderCsv"),
            topologyJson = optString("topologyJson"), postMortem = getString("postMortem"),
            standardRef = getString("standardRef"), sourceLabel = optString("sourceLabel", "AI"),
            isDeleted = optBoolean("isDeleted"), lessonStepKey = optString("lessonStepKey")
        )
    }

    fun encode(e: CustomArticleEntity): String = JSONObject()
        .put("id", e.id).put("categoryId", e.categoryId).put("topicId", e.topicId)
        .put("sectionName", e.sectionName).put("title", e.title).put("summary", e.summary)
        .put("cliSnippet", e.cliSnippet).put("keyPointsJson", e.keyPointsJson).put("sourcesJson", e.sourcesJson)
        .put("sourceLabel", e.sourceLabel).put("anatomyJson", e.anatomyJson).put("isDeleted", e.isDeleted)
        .put("sectionsJson", e.sectionsJson)
        .toString()

    fun decodeArticle(s: String): CustomArticleEntity = JSONObject(s).run {
        CustomArticleEntity(
            id = getString("id"), categoryId = getString("categoryId"), topicId = optString("topicId"),
            sectionName = optString("sectionName", "GUIDE"), title = getString("title"),
            summary = getString("summary"), cliSnippet = optString("cliSnippet"),
            keyPointsJson = optString("keyPointsJson", "[]"), sourcesJson = optString("sourcesJson", "[]"),
            sourceLabel = optString("sourceLabel", "AI"), anatomyJson = optString("anatomyJson"),
            isDeleted = optBoolean("isDeleted"), sectionsJson = optString("sectionsJson")
        )
    }

    fun encode(e: CustomTopicEntity): String = JSONObject()
        .put("id", e.id).put("categoryId", e.categoryId).put("tier", e.tier).put("titleRu", e.titleRu)
        .put("shortLabel", e.shortLabel).put("descriptionRu", e.descriptionRu)
        .put("prerequisitesCsv", e.prerequisitesCsv).put("linkedProtocolId", e.linkedProtocolId ?: JSONObject.NULL)
        .put("sourceLabel", e.sourceLabel).put("isDeleted", e.isDeleted)
        .toString()

    fun decodeTopic(s: String): CustomTopicEntity = JSONObject(s).run {
        CustomTopicEntity(
            id = getString("id"), categoryId = getString("categoryId"), tier = getInt("tier"),
            titleRu = getString("titleRu"), shortLabel = getString("shortLabel"),
            descriptionRu = getString("descriptionRu"), prerequisitesCsv = optString("prerequisitesCsv"),
            linkedProtocolId = if (isNull("linkedProtocolId")) null else optString("linkedProtocolId"),
            sourceLabel = optString("sourceLabel", "Manual"), isDeleted = optBoolean("isDeleted")
        )
    }

    fun encode(e: CustomCategoryEntity): String = JSONObject()
        .put("id", e.id).put("titleRu", e.titleRu).put("shortCode", e.shortCode)
        .put("subtitleRu", e.subtitleRu).put("sourceLabel", e.sourceLabel).put("isDeleted", e.isDeleted)
        .put("trackTagsCsv", e.trackTagsCsv)
        .toString()

    fun decodeCategory(s: String): CustomCategoryEntity = JSONObject(s).run {
        CustomCategoryEntity(
            id = getString("id"), titleRu = getString("titleRu"), shortCode = getString("shortCode"),
            subtitleRu = getString("subtitleRu"), sourceLabel = optString("sourceLabel", "Manual"),
            isDeleted = optBoolean("isDeleted"), trackTagsCsv = optString("trackTagsCsv")
        )
    }

    fun encode(e: CustomLabItemEntity): String = JSONObject()
        .put("id", e.id).put("kind", e.kind).put("parentKey", e.parentKey).put("payloadJson", e.payloadJson)
        .put("sourceLabel", e.sourceLabel).put("isDeleted", e.isDeleted)
        .toString()

    fun decodeLabItem(s: String): CustomLabItemEntity = JSONObject(s).run {
        CustomLabItemEntity(
            id = getString("id"), kind = getString("kind"), parentKey = getString("parentKey"),
            payloadJson = getString("payloadJson"), sourceLabel = optString("sourceLabel", "Custom"),
            isDeleted = optBoolean("isDeleted")
        )
    }

    fun encode(e: SavedTopologyEntity): String = JSONObject()
        .put("id", e.id).put("title", e.title).put("description", e.description)
        .put("graphJson", e.graphJson).put("sourceLabel", e.sourceLabel).put("updatedAtMillis", e.updatedAtMillis)
        .toString()

    fun decodeTopology(s: String): SavedTopologyEntity = JSONObject(s).run {
        SavedTopologyEntity(
            id = getString("id"), title = getString("title"), description = optString("description"),
            graphJson = getString("graphJson"), sourceLabel = optString("sourceLabel", "Player"),
            updatedAtMillis = optLong("updatedAtMillis", System.currentTimeMillis())
        )
    }
}

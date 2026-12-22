package com.warfarellen.netops.arena.data.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * A planned course that can be continued after a stop. Every lesson has its topic id from the start, so the lessons
 * found in the database are the finished ones and nothing is written twice.
 */
data class SeriesPlan(val syllabus: CategorySyllabus, val key: String) {
    fun topicId(lessonIndex: Int): String = "top_ai_${key}_${lessonIndex + 1}"

    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put(
            "category",
            syllabus.category.let {
                JSONObject().put("id", it.id).put("titleRu", it.titleRu).put("shortCode", it.shortCode)
                    .put("subtitleRu", it.subtitleRu).put("sourceLabel", it.sourceLabel)
            }
        )
        .put(
            "lessons",
            JSONArray().apply {
                syllabus.lessons.forEach { put(JSONObject().put("title", it.title).put("tier", it.tier).put("focus", it.focus)) }
            }
        )

    companion object {
        fun fromJson(json: JSONObject): SeriesPlan {
            val category = json.getJSONObject("category")
            val lessons = json.getJSONArray("lessons")
            return SeriesPlan(
                CategorySyllabus(
                    CurriculumCategoryDto(
                        id = category.getString("id"), titleRu = category.getString("titleRu"), shortCode = category.getString("shortCode"),
                        subtitleRu = category.getString("subtitleRu"), sourceLabel = category.getString("sourceLabel")
                    ),
                    (0 until lessons.length()).map { i ->
                        lessons.getJSONObject(i).let { SyllabusLesson(it.getString("title"), it.getInt("tier"), it.getString("focus")) }
                    }
                ),
                json.getString("key")
            )
        }
    }
}

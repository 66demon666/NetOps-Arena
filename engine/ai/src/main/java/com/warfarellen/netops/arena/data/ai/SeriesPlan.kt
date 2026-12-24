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
                syllabus.lessons.forEach { put(JSONObject().put("title", it.title).put("tier", it.tier).put("focus", it.focus).put("sections", sectionsJson(it.sections))) }
            }
        )

    companion object {
        private fun sectionsJson(sections: List<Pair<String, String>>) = JSONArray().apply {
            sections.forEach { (title, goal) -> put(JSONObject().put("title", title).put("goal", goal)) }
        }

        /** Courses planned by older versions have no sections. */
        private fun sections(json: JSONArray?): List<Pair<String, String>> =
            if (json == null) emptyList() else (0 until json.length()).map { i -> json.getJSONObject(i).let { it.getString("title") to it.getString("goal") } }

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
                        lessons.getJSONObject(i).let { SyllabusLesson(it.getString("title"), it.getInt("tier"), it.getString("focus"), sections(it.optJSONArray("sections"))) }
                    }
                ),
                json.getString("key")
            )
        }
    }
}

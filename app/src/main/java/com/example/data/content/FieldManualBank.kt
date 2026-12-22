package com.example.data.content

import com.example.model.ManualArticle

/** Quick-reference cheat sheets (symptom, command, meaning), one per built-in topic. */
object FieldManualBank {
    val articles: List<ManualArticle> by lazy { BuiltInContent.topics.map { it.guide } }
}

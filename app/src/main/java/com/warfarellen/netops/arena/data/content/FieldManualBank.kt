package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ManualArticle

/** Quick-reference cheat sheets (symptom, command, meaning), one per built-in topic. */
object FieldManualBank {
    val articles: List<ManualArticle> by lazy { BuiltInContent.topics.map { it.guide } }
}

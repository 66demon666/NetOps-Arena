package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.TopicNode

/** Built-in topics in map order; inside a category the app shows them by tier, then in this order. */
object TopicMapBank {
    val topics: List<TopicNode> by lazy { BuiltInContent.topics.map { it.topic } }

    fun findTopic(topicId: String): TopicNode? = topics.firstOrNull { it.id == topicId }
}

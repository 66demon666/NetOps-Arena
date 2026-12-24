package com.warfarellen.netops.arena.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One tool call the model proposes; the app shows it as a button and runs it only on the user's tap. */
data class AssistantAction(
    val tool: String,
    val label: String,
    val args: JSONObject
) {
    /** Actions that create or change stored content (shown with a "will be saved" warning). */
    val changesContent: Boolean get() = tool in AssistantTools.CONTENT_TOOLS
}

data class AssistantReply(
    val text: String,
    val actions: List<AssistantAction>,
    val rawJson: String
)

/**
 * Tool catalogue the assistant can use to act inside NetOps Arena. Provider-agnostic: the model replies
 * in JSON mode with {reply, actions[]}, so the same protocol works with Gemini and OpenAI-compatible APIs.
 */
object AssistantTools {

    val CONTENT_TOOLS = setOf(
        "create_lesson", "create_question", "create_topic", "set_weekly_goal",
        "generate_topic_tasks", "set_specialization", "deepen_lesson", "generate_curriculum",
        "set_about_me", "set_track_category", "set_auto_specialization",
        "set_auto_tasks_with_lessons", "generate_studio_topology", "create_packet_task",
        "create_protocol_trace", "edit_lesson_section", "delete_question", "bookmark_question", "set_ai_settings"
    )

    fun systemPrompt(playerContext: String, screenContext: String, withLookups: Boolean = false): String = AiPrompt.ASSISTANT_SYSTEM.text(
        "tools" to AiPrompt.ASSISTANT_TOOLS.text("visual_rules" to AiPrompt.LESSON_VISUALS.text()),
        "lookups" to if (withLookups) AiPrompt.ASSISTANT_LOOKUPS.text() else "",
        "player" to playerContext,
        "screen" to screenContext
    )
}

class AssistantAgent(private val client: LiveNetworkSimulatorClient) {

    /** Answers a read-only lookup from app data; returns the text the model gets back. */
    fun interface LookupProvider { suspend fun lookup(tool: String, args: JSONObject): String }

    suspend fun reply(
        config: AiConfig,
        history: List<SimTurnMessage>,
        playerContext: String,
        screenContext: String,
        lookups: LookupProvider? = null
    ): Result<AssistantReply> = withContext(Dispatchers.Default) { ask(config, history, playerContext, screenContext, lookups) }

    private suspend fun ask(
        config: AiConfig,
        history: List<SimTurnMessage>,
        playerContext: String,
        screenContext: String,
        lookups: LookupProvider?
    ): Result<AssistantReply> {
        val deep = lookups != null && config.depthFor(AiActivity.ASSISTANT) == AiDepth.DEEP
        val system = AssistantTools.systemPrompt(playerContext, screenContext, withLookups = deep)
        var messages = trimChat(history)
        var knowsSettings = false
        // The settings are too long to send with every message, so they can be asked for at any depth.
        repeat(if (deep) MAX_LOOKUP_ROUNDS else if (lookups != null) 1 else 0) {
            val raw = client.completeJson(config, system, messages).getOrElse { return Result.failure(it) }
            val requested = parseLookups(raw).filter { deep || it.first == SETTINGS_LOOKUP }.ifEmpty {
                // Small models propose settings without looking at the saved models, so the facts come unasked.
                val isBlind = !knowsSettings && runCatching { parse(raw) }.getOrNull()?.actions.orEmpty().any { it.tool in SETTINGS_TOOLS }
                if (isBlind) listOf(SETTINGS_LOOKUP to JSONObject()) else return runCatching { parse(raw) }
            }
            knowsSettings = knowsSettings || requested.any { it.first == SETTINGS_LOOKUP }
            val answers = StringBuilder()
            for ((tool, args) in requested) {
                val text = runCatching { lookups!!.lookup(tool, args) }.getOrElse { "error: ${it.message}" }
                answers.appendLine("$tool -> $text")
            }
            messages = messages + SimTurnMessage("model", raw) + SimTurnMessage("user", AiPrompt.ASSISTANT_LOOKUP_RESULTS.text("results" to answers.trimEnd()))
        }
        // Rounds used up (or lookups off): the model must answer now.
        return client.completeJson(config, system, messages).mapCatching { parse(it) }
    }

    companion object {
        private const val MAX_CHAT_MESSAGES = 16
        private const val MAX_LOOKUP_ROUNDS = 2
        private const val SETTINGS_LOOKUP = "get_settings"
        private val SETTINGS_TOOLS = setOf("set_ai_settings", "open_ai_settings", SETTINGS_LOOKUP)
        private val LOOKUP_TOOLS = setOf(
            "get_current_task", "get_topic_stats", "list_recent_mistakes",
            "get_lesson", "search_reference", "search_questions", "cidr_calc", "get_studio_diagram", "get_settings",
            "get_live_incident", "next_hint"
        )

        /** Lookups requested by a reply that has no final text; empty for a normal reply. */
        fun parseLookups(raw: String): List<Pair<String, JSONObject>> {
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
            if (root.optString("reply").isNotBlank()) return emptyList()
            val arr = root.optJSONArray("lookups") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .filter { it.optString("tool") in LOOKUP_TOOLS }
                .map { it.optString("tool") to (it.optJSONObject("args") ?: JSONObject()) }
                .take(3)
        }

        /** The latest messages, starting with a question: providers expect the user to open the dialogue. */
        internal fun trimChat(history: List<SimTurnMessage>): List<SimTurnMessage> =
            history.takeLast(MAX_CHAT_MESSAGES).dropWhile { it.role == "model" }

        fun parse(raw: String): AssistantReply {
            val root = runCatching { JSONObject(raw) }.getOrElse {
                return AssistantReply(raw.trim(), emptyList(), raw)
            }
            val actionsArr = root.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until actionsArr.length()).mapNotNull { i ->
                val a = actionsArr.optJSONObject(i) ?: return@mapNotNull null
                val tool = a.optString("tool").trim()
                if (tool.isBlank()) return@mapNotNull null
                AssistantAction(
                    tool = tool,
                    label = a.optString("label").trim().ifBlank { tool },
                    args = a.optJSONObject("args") ?: JSONObject()
                )
            }.let { list ->
                // "Create" opens the screen by itself; a bare "open" next to it would only lead to the old list.
                val tools = list.map { it.tool }
                list.filterNot { (it.tool == "open_packet_builder" && "create_packet_task" in tools) || (it.tool == "open_protocol_stepper" && "create_protocol_trace" in tools) }
            }.take(3)
            return AssistantReply(
                text = root.optString("reply").ifBlank { root.optString("text") }.trim(),
                actions = actions,
                rawJson = raw
            )
        }
    }
}

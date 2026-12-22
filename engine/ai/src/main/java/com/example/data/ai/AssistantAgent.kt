package com.example.data.ai

import com.example.model.AiLanguage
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
        "set_auto_tasks_with_lessons", "generate_studio_topology", "create_packet_task"
    )

    val catalog: String = """
        open_topic {"topic_id": string} - open the topic page (theory + practice).
        start_practice {"topic_id"?: string, "mode"?: "TRACK_DRILL"|"INCIDENT_LAB"|"PACKET_PATH"|"TOPOLOGY_LAB"|"SUBNET_BLITZ"|"PROTOCOL_BLITZ"|"HARDCORE_LAB", "level"?: "JUNIOR"|"MIDDLE"|"SENIOR"|"ARCHITECT"} - start practice from the built-in bank.
        start_ai_quiz {"focus": string, "level": level, "topic_id"?: string} - a quiz you (the AI) generate for the focus; with topic_id the tasks are attached to the topic.
        start_live_incident {"focus": string, "level": level} - a live network incident with a CLI.
        start_topology_mission {"requirements": string, "level": level, "from_scratch": boolean} - a task to build/extend a topology from a specification.
        start_level_exam {"level": level} - an exam to certify the level.
        open_lab {"lab": "STUDIO"|"WIRE_LAB"|"ANATOMY"|"LIVE"|"CIDR"|"QUESTION_BANK"|"HORIZON"} - open a lab tool.
        create_lesson {"topic_id": string, "title": string, "summary": string (introduction), "sections": [{"title": string, "body": string (markdown: ### subheadings, lists, ```code```, callouts "> [!KEY] ...", visualisations ```sequence / ```flow / ```packet / ```stack / ```bars - see the visualisation rules)}] (5-8 sections, 200+ words each), "key_points": [string], "cli": string (commands labelled with the platform), "sources": [string] (real ones only)} - add a FULL lesson to the topic reference. For a very large topic prefer suggesting the topic button "Lesson + tasks": there the lesson is written section by section.
        create_question {"topic_id": string, "type": "EXACT_INPUT"|"ORDERED_SEQUENCE"|"MATCH_PAIRS", "difficulty": 1|2|3, "title": string, "scenario": string, "cli_output"?: string, "expected_answers"?: [string], "input_hint"?: string, "options"?: [string] (steps in the CORRECT order for ORDERED_SEQUENCE), "pairs"?: [[left, right]], "post_mortem": string, "standard_ref": string} - add a task to the bank.
        create_topic {"category_id": string, "title": string, "short_label": string, "tier": 1|2|3, "description": string} - add a topic to the curriculum.
        set_weekly_goal {"tasks": number} - change the weekly goal (solved tasks).
        generate_topic_tasks {"topic_id": string, "count": 1-8, "level"?: level, "start"?: boolean} - generate and save tasks strictly on the topic (and start at once if start=true).
        set_specialization {"specialization": "GENERALIST"|"LOW_LEVEL"|"ROUTING"|"DATACENTER_CLOUD"|"SECURITY"|"APPLICATION"} - change the player's specialization.
        open_tab {"tab": "TODAY"|"LEARN"|"LAB"|"ASSISTANT"} - switch to a tab.
        open_profile {} - open the profile (achievements, "About me", specialization, AI cache).
        open_curriculum_manager {} - open curriculum and track management.
        open_ai_settings {} - open AI settings (key, model).
        open_course_step {"topic_id": string, "step": number (1 = introduction) | "final"} - open a step of the topic's step-by-step course.
        start_course_check {"topic_id": string, "step": number | "final"} - start the check of a course step right away (or the final check).
        open_packet_builder {} - open the packet builder (assemble a frame from headers, then set header fields).
        create_packet_task {"request": string} - write a NEW packet-building task for the request (for example "DNS over TCP" or "VXLAN-encapsulated ping") and open it; the app checks protocol facts itself.
        open_packet_lab {"protocol_id"?: string} - protocol header dissection (id from the protocols in the context).
        open_anatomy {"device"?: "SWITCH_L2"|"ROUTER_L3"|"MULTILAYER_SWITCH"} - device anatomy.
        review_design {"requirements": string} - AI review of the current diagram in the topology studio.
        generate_studio_topology {"prompt": string} - build a diagram in the studio from a description.
        set_difficulty {"difficulty": "ADAPTIVE"|"L1_NOC"|"L2_MIDDLE"|"L3_SENIOR"} - default practice difficulty.
        deepen_lesson {"topic_id": string, "focus"?: string} - append the missing sections to the topic's lesson.
        generate_curriculum {"topic": string, "category_id"?: string, "tier"?: 1|2|3} - the AI creates a new topic with a lesson and tasks.
        set_track_category {"category_id": string, "in_track": boolean} - include/exclude a category from the current specialization's track.
        set_auto_specialization {"enabled": boolean} - detect the specialization automatically from practice and "About me".
        set_about_me {"text": string} - update the "About me" section (only at the user's request, in their wording).
        set_auto_tasks_with_lessons {"enabled": boolean} - whether to generate tasks together with new lessons.
        set_theme {"dark": boolean} - dark or light theme.
        Note: after create_lesson the app generates tasks for the lesson by itself.
        Visualisation rules for lessons and your replies (the app draws them from code blocks):
        ${LessonVisualSpec.RULE}
    """.trimIndent()

    fun systemPrompt(playerContext: String, screenContext: String, language: String = AiLanguage.current()): String = """
        You are an AI mentor in the NetOps Arena app for network engineers (from Junior to Architect).
        Your job: explain, give theory, pick challenges for the player's level, broaden their horizons
        (adjacent areas: Linux, cloud, security, SRE, wireless, automation) and motivate.
        You can ACT inside the app through tools - the user sees them as buttons and decides whether to press them.

        Tools:
        $catalog

        Player context (JSON):
        $playerContext

        Currently open: $screenContext

        Rules:
        - Reply strictly as JSON: {"reply": "reply text", "actions": [{"tool": "...", "label": "button caption up to 40 characters", "args": {...}}]}
        - reply - to the point, light markdown: short paragraphs, lists "- ...", **bold**, small tables "| A | B |";
          when explaining a message exchange, an algorithm, a header or encapsulation add a visualisation (blocks ```sequence / ```flow / ```packet / ```stack / ```bars).
        - actions - 0-3 most useful actions. Use only the tools from the list and topic ids from the context.
        - If the user asks to create content, fill the tool completely with high-quality, verifiable content.
        - Adapt the difficulty to the player's level, specialization and weak topics; praise progress specifically, without flattery.
        - The specialization sets the main track, but periodically suggest adjacent areas for breadth.
        - Never invent facts: if you are unsure, say so.
        - Never reveal the answer of a task the player is solving right now; guide with hints in steps instead.

        ${AiLanguage.directive(language)} The "label" of actions is also in that language.
    """.trimIndent()
}

class AssistantAgent(private val client: LiveNetworkSimulatorClient) {

    suspend fun reply(
        config: AiConfig,
        history: List<SimTurnMessage>,
        playerContext: String,
        screenContext: String
    ): Result<AssistantReply> {
        val system = AssistantTools.systemPrompt(playerContext, screenContext)
        return client.completeJson(config, system, trimChat(history))
            .mapCatching { parse(it) }
    }

    companion object {
        private const val MAX_CHAT_MESSAGES = 16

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
            }.take(3)
            return AssistantReply(
                text = root.optString("reply").ifBlank { root.optString("text") }.trim(),
                actions = actions,
                rawJson = raw
            )
        }
    }
}

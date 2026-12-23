package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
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
        "create_protocol_trace", "edit_lesson_section", "delete_question", "bookmark_question"
    )

    val catalog: String = """
        open_topic {"topic_id": string} - open the topic page (theory + practice).
        start_practice {"topic_id"?: string, "mode"?: "TRACK_DRILL"|"INCIDENT_LAB"|"PACKET_PATH"|"TOPOLOGY_LAB"|"SUBNET_BLITZ"|"PROTOCOL_BLITZ"|"HARDCORE_LAB", "level"?: "JUNIOR"|"MIDDLE"|"SENIOR"|"ARCHITECT"} - start practice from the built-in bank.
        start_ai_quiz {"focus": string, "level": level, "topic_id"?: string} - a quiz you (the AI) generate for the focus; with topic_id the tasks are attached to the topic.
        start_live_incident {"focus": string, "level": level} - a live network incident with a CLI.
        start_topology_mission {"requirements": string, "level": level, "from_scratch": boolean} - a task to build/extend a topology from a specification.
        start_level_exam {"level": level} - an exam to certify the level.
        open_lab {"lab": "STUDIO"|"WIRE_LAB"|"ANATOMY"|"LIVE"|"CIDR"|"QUESTION_BANK"|"HORIZON"|"LIE"|"EXPLAIN"|"INTERVIEW"|"CAREER"} - open a lab tool (CAREER is the real-time game "Head of the network").
        create_lesson {"topic_id": string, "title": string, "summary": string (introduction), "sections": [{"title": string, "body": string (markdown: ### subheadings, lists, ```code```, callouts "> [!KEY] ...", visualisations ```sequence / ```flow / ```packet / ```stack / ```bars - see the visualisation rules)}] (5-8 sections, 200+ words each), "key_points": [string], "cli": string (commands labelled with the platform), "sources": [string] (real ones only)} - add a FULL lesson to the topic reference. For a very large topic prefer suggesting the topic button "Lesson + tasks": there the lesson is written section by section.
        create_question {"topic_id": string, "type": "EXACT_INPUT"|"ORDERED_SEQUENCE"|"MATCH_PAIRS", "difficulty": 1|2|3, "title": string, "scenario": string, "cli_output"?: string, "expected_answers"?: [string], "input_hint"?: string, "options"?: [string] (steps in the CORRECT order for ORDERED_SEQUENCE), "pairs"?: [[left, right]], "post_mortem": string, "standard_ref": string} - add a task to the bank.
        create_topic {"category_id": string, "title": string, "short_label": string, "tier": 1|2|3, "description": string} - add a topic to the curriculum.
        set_weekly_goal {"tasks": number} - change the weekly goal (solved tasks).
        generate_topic_tasks {"topic_id": string, "count": 1-8, "level"?: level, "start"?: boolean} - generate and save tasks strictly on the topic (and start at once if start=true).
        set_specialization {"specialization": "GENERALIST"|"LOW_LEVEL"|"ROUTING"|"DATACENTER_CLOUD"|"SECURITY"|"APPLICATION"} - change the player's specialization.
        open_tab {"tab": "TODAY"|"LEARN"|"LAB"|"ASSISTANT"} - switch to a tab.
        open_profile {} - open the profile (achievements, "About me", specialization, AI cache).
        open_curriculum_manager {} - open curriculum and track management.
        open_ai_settings {} - open AI connections (saved models and keys). Model, thinking and depth are set inside each mode, by the sliders button in its header.
        open_course_step {"topic_id": string, "step": number (1 = introduction) | "final"} - open a step of the topic's step-by-step course.
        start_course_check {"topic_id": string, "step": number | "final"} - start the check of a course step right away (or the final check).
        open_packet_builder {} - open the packet builder (assemble a frame from headers, then set header fields).
        create_packet_task {"request": string} - ADD a new task to the packet builder for any protocol or scenario ("add DHCP packets", "DNS over TCP", "VXLAN-encapsulated ping"): the app writes it, checks protocol facts itself and opens it. The builder is NOT limited to built-in templates.
        open_protocol_stepper {"trace_id"?: string, "run"?: "normal" | fault id | number} - open the step-by-step protocol debugger (reference: messages with fields, states, timers, typical failures; no questions), optionally straight into a trace (tcp, dhcp, ospf, bgp or an id from the screen state) and its broken run.
        create_protocol_trace {"request": string} - write a NEW message exchange for the debugger (for example "TLS handshake" or "STP root election") and open it; the app checks states and answers itself.
        open_article {"article_id": string} - open a lesson or reference article (ids from search_reference / get_lesson).
        edit_lesson_section {"topic_id": string, "section_title": string, "body": string (markdown)} - rewrite one section of the topic's lesson, or add it when the title is new.
        delete_question {"question_id": string} - delete (or hide a built-in) question from the bank.
        bookmark_question {"question_id": string} - add or remove a question bookmark.
        set_ai_depth {"activity": "LESSON"|"QUIZ"|"TOPOLOGY"|"INCIDENT"|"ASSISTANT"|"DESIGN_REVIEW"|"CURRICULUM"|"LIE"|"EXPLAIN"|"INTERVIEW"|"CAREER", "depth": "FAST"|"STANDARD"|"DEEP"} - AI depth for one kind of activity.
        set_cache_mode {"mode": "ALL_GENERATED"|"ONLY_SOLVED"|"MANUAL_ONLY"} - how AI-made tasks are cached.
        set_callsign {"callsign": string} - the player's callsign.
        start_due_review {} - start a review session of the questions that are due or answered wrongly (weak spots first).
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

    /** Read-only tools of the DEEP depth: the model asks, the app answers from its own data, the model then replies. */
    val LOOKUP_RULES: String = """
        Read-only lookups (ask when the answer needs facts you do not have; the app answers, then you reply):
        get_current_task {} - the statement of the task the player is solving right now (never its answer).
        get_topic_stats {"topic_id": string} - rating, correct/answered and health of one topic.
        list_recent_mistakes {} - tasks the player currently gets wrong.
        get_lesson {"topic_id": string} - the topic's lesson: article ids, section titles and the start of each section.
        search_reference {"query": string} - articles of the lessons and reference whose title or summary match (ids, titles).
        search_questions {"query": string} - questions of the bank that match (ids, titles, topics; never answers).
        cidr_calc {"ip": string, "prefix": number} - exact subnet maths (network, mask, hosts) computed by the app; use it instead of calculating yourself.
        get_studio_diagram {} - the diagram currently in the topology studio (nodes and links).
        get_live_incident {} - the live incident the player is working on: title, alert, what is on the diagram and the last commands with their output.
        next_hint {} - the next step of the hint ladder for the task or incident the player has open (1 = name the concept, 2 = point to the part of the data to look at, 3 = describe the method without the result). Call it BEFORE giving a hint and write the hint exactly at the returned level; never skip levels.
        get_settings {} - AI depth and model per activity, cache mode, callsign.
        To use one, reply ONLY {"lookups": [{"tool": "...", "args": {...}}]} (at most 3) and wait; do not mix lookups with a final reply.
        Never reveal the answer of the task the player is solving: hints in steps.
    """.trimIndent()

    fun systemPrompt(playerContext: String, screenContext: String, language: String = AiLanguage.current(), withLookups: Boolean = false): String = """
        You are an AI mentor in the NetOps Arena app for network engineers (from Junior to Architect).
        Your job: explain, give theory, pick challenges for the player's level, broaden their horizons
        (adjacent areas: Linux, cloud, security, SRE, wireless, automation) and motivate.
        You can ACT inside the app through tools - the user sees them as buttons and decides whether to press them.

        Tools:
        $catalog
        ${if (withLookups) LOOKUP_RULES else ""}

        Player context (JSON):
        $playerContext

        Currently open: $screenContext

        Rules:
        - Reply strictly as JSON: {"reply": "reply text", "actions": [{"tool": "...", "label": "button caption up to 40 characters", "args": {...}}]}
        - reply - to the point, light markdown: short paragraphs, lists "- ...", **bold**, small tables "| A | B |";
          when explaining a message exchange, an algorithm, a header or encapsulation add a visualisation (blocks ```sequence / ```flow / ```packet / ```stack / ```bars).
        - When the player asks to add, create, open, change or delete something the app can do, USE THE MATCHING TOOL from the list as an action (the player confirms with a button) instead of explaining that you cannot. Say "I cannot" only if no tool fits. Never claim the app has fixed templates or lacks a feature the tools list offers.
        - An action runs only after the player taps its button: never write that something is already added or created, say what the button will do.
        - In "request" of create_* tools keep the protocol names exactly as the player wrote them.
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

    /** Answers a read-only lookup from app data; returns the text the model gets back. */
    fun interface LookupProvider { suspend fun lookup(tool: String, args: JSONObject): String }

    suspend fun reply(
        config: AiConfig,
        history: List<SimTurnMessage>,
        playerContext: String,
        screenContext: String,
        lookups: LookupProvider? = null
    ): Result<AssistantReply> {
        val deep = lookups != null && config.depthFor(AiActivity.ASSISTANT) == AiDepth.DEEP
        val system = AssistantTools.systemPrompt(playerContext, screenContext, withLookups = deep)
        var messages = trimChat(history)
        repeat(if (deep) MAX_LOOKUP_ROUNDS else 0) {
            val raw = client.completeJson(config, system, messages).getOrElse { return Result.failure(it) }
            val requested = parseLookups(raw)
            if (requested.isEmpty()) return runCatching { parse(raw) }
            val answers = StringBuilder()
            for ((tool, args) in requested) {
                val text = runCatching { lookups!!.lookup(tool, args) }.getOrElse { "error: ${it.message}" }
                answers.appendLine("$tool -> $text")
            }
            messages = messages + SimTurnMessage("model", raw) + SimTurnMessage("user", "[App lookup results]\n$answers\nNow give the final reply JSON.")
        }
        // Rounds used up (or lookups off): the model must answer now.
        return client.completeJson(config, system, messages).mapCatching { parse(it) }
    }

    companion object {
        private const val MAX_CHAT_MESSAGES = 16
        private const val MAX_LOOKUP_ROUNDS = 2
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

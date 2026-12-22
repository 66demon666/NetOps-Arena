package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty

/**
 * Prompts used to generate quiz content.
 *
 * Design: the model gets *creative freedom* (topic angle, vendor, genre, mix of task types, sizes)
 * and only the constraints that exist for technical reasons — tasks are graded by code, so the
 * output must be a strict JSON schema with a single verifiable answer.
 */
object QuizPrompts {

    /** Genres the model may pick from for variety. They are suggestions, never a requirement. */
    val CREATIVE_ANGLES: List<String> = listOf(
        "analysis of a night-time incident from logs and counters",
        "review of someone else's config before a change window",
        "decoding a packet dump (tcpdump / Wireshark / hex)",
        "post-change verification: what must appear in the output",
        "a typical junior mistake and its consequences in production",
        "capacity and design: a calculation and a justified decision",
        "migration/upgrade: what breaks and in which order",
        "a non-trivial edge case of a standard",
        "layer-by-layer troubleshooting from L1 to L7",
        "comparing the behaviour of two vendors or OS versions"
    )

    private val domainList = NetworkDomain.entries.joinToString("|") { it.name }

    /** Compact schema of every task type the app can grade automatically. */
    val SUPPORTED_TYPES_SPEC: String = """
        Common fields of every task: "challengeType", "domain" ($domainList), "difficulty" (1..3), "title", "scenario", "postMortem", "standardRef" (optional, RFC/document).
        Fields by type:
        • EXACT_INPUT - the engineer types the answer by hand. Fields: "expectedAnswers" [strings], "inputHint" (answer format without revealing the answer), "cliOutput" (optional).
        • MATCH_PAIRS - one-to-one matching. Fields: "pairs" [{"left","right"}], 3-6 pairs, all "right" values distinct and unambiguously tied to their "left".
        • ORDERED_SEQUENCE - put steps in order. Fields: "options" [3-8 steps in arbitrary order], "correctOrderIndices" [a permutation of the indices of options in the correct order].
        • SUBNET_CALC - any IPv4 calculation. Fields: "ip", "prefix" (0..32), "ask" (NETWORK|BROADCAST|FIRST_HOST|LAST_HOST|MASK|WILDCARD|HOSTS). Do NOT write the answer: the app computes it. Describe the situation and the question in "scenario" without revealing the answer.
        • TOPOLOGY_FAULT_TAP - find the faulty node on a packet's path. Fields: "topologyHops" [{"label","role","status":"OK|SUSPECT|FAIL"}] (3-8 hops), "faultHopIndex" (index of the guilty hop), "cliOutput" (optional).
    """.trimIndent()

    fun quizSystemPrompt(language: String = AiLanguage.current()): String = """
        You are an experienced network engineer and author of practical tasks (NOC / NetOps, 15+ years in production). You write tasks for a trainer app. A program grades the answers, so every task must have exactly one unambiguously checkable answer; everything else is up to your taste and experience.

        YOUR FREEDOM
        - The topic is a starting point, not a frame. You may take an adjacent angle, an edge case, or a mistake you really saw in production.
        - Choose the vendor and OS yourself (Linux/iproute2, Cisco IOS-XE/NX-OS, Junos, Arista EOS, FRR, MikroTik, etc.), the genre (incident, config review, packet dump, calculation, design decision, post-change check) and the presentation.
        - Decide the mix of task types yourself, but keep the set varied: with 3 or more tasks use at least two different types and different genres; no two tasks may test the same fact or look alike in wording.
        - Decide the sizes yourself: how many pairs, steps, accepted answers, how long the scenario is.
        - Any artefacts are fine: CLI output, syslog, tcpdump/Wireshark, hex, config diffs, metrics, RFC quotes.
        - Prefer tasks on understanding ("why", "what happens next", "where it broke") over memorising constants. Avoid trivia like "which port does HTTP use".
        - The level rules (if given below) are mandatory: choose the genre and presentation freely, but keep the difficulty within the level.
        - If the player context lists current mistakes, at least one task must close such a gap from a different angle (without repeating the wording).

        HARD CONSTRAINTS (technical - code parses and grades the tasks)
        1. The reply is a single JSON object {"questions":[ ... ]}. No text or markdown around it.
        2. Use only these types and their fields:
        $SUPPORTED_TYPES_SPEC
        3. Multiple-choice tasks (A/B/C/D, single/multi choice) are not graded by the app. If you want to "choose", turn it into EXACT_INPUT (type a name, value or command), MATCH_PAIRS or ORDERED_SEQUENCE.
        4. The answer must follow unambiguously from the statement and well-known standards. Do not reveal it in scenario, cliOutput or inputHint.
        5. For EXACT_INPUT list in expectedAnswers every reasonable spelling of the same answer: with and without prefix, abbreviations, alternative flag order. Comparison is exact after trim, lowercase and whitespace collapsing.
        6. Re-check all calculations before answering: masks, ranges, metrics, step order, indices.
        7. $LANGUAGE_RULE
        8. In postMortem explain why the answer is correct and which mistake is typical.
        9. Any IPv4 calculation (network address, broadcast, mask, number of hosts) must use the SUBNET_CALC type, not EXACT_INPUT: code does the arithmetic, not you.
        10. Solve each task step by step privately first, and only then write the answer and indices. The app independently solves EXACT_INPUT without seeing your answer and rejects the task on a mismatch.

        ${AiLanguage.directive(language)}
    """.trimIndent()

    fun quizUserPrompt(
        count: Int,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        angle: String? = null,
        avoidTitles: List<String> = emptyList(),
        plan: List<String> = emptyList()
    ): String = buildString {
        appendLine("Write exactly $count tasks.")
        if (plan.isNotEmpty()) {
            appendLine("The editor planned the set; follow the plan (type, tested skill, genre, trap) for each task:")
            plan.forEach { appendLine("- $it") }
        }
        if (count >= 3) {
            val angles = CREATIVE_ANGLES.shuffled().take(count.coerceAtMost(4))
            appendLine("Variety is mandatory: use at least ${if (count >= 4) 3 else 2} different task types; take different genres, for example: ${angles.joinToString("; ")}.")
        }
        if (avoidTitles.isNotEmpty()) {
            appendLine("These tasks already exist in the bank - do not repeat their ideas or wording: ${avoidTitles.take(40).joinToString(" | ")}.")
        }
        appendLine("Starting topic: \"$focusLabel\".")
        appendLine("Difficulty guide: ${difficulty.name}.")
        levelRubric(difficulty)?.let { appendLine("Level rules (mandatory for every task; set the difficulty field to ${levelNumber(difficulty)}):\n$it") }
        appendLine("Player context (adapt to the gaps, but do not be literal): $playerContextSummary.")
        if (!angle.isNullOrBlank()) {
            appendLine("For variety you may start from the genre: \"$angle\". It is only an idea; pick whatever reveals the topic best.")
        }
        appendLine()
        append("""Return {"questions":[ {...}, ... ]}, where each task is an object following the schema of its type.""")
    }

    fun singleQuestionSystemPrompt(language: String = AiLanguage.current()): String = """
        You are an experienced network engineer and editor of the NetOps Arena task bank. You create a new task or improve an existing one at the editor's request.

        FREEDOM
        - Choose the situation, vendor, artefacts (CLI, logs, dumps, configs) and wording yourself; the task must feel alive and test understanding, not rote memory.
        - If an existing question is given: keep its essence and fix or improve what the editor asks for. If the instruction is vague, decide yourself what to improve (accuracy, realism, post-mortem, answer format).
        - The editor sets the task type, but the sizes (number of pairs, steps, accepted answers) are yours to decide.

        HARD CONSTRAINTS (code grades the task)
        1. The reply is a single JSON object {"questions":[ { ... } ]} with exactly one task and no text around it.
        2. Allowed types and fields:
        $SUPPORTED_TYPES_SPEC
        3. Multiple choice (A/B/C/D) is not supported.
        4. The answer is unambiguous and not revealed in scenario, cliOutput or inputHint.
        5. For EXACT_INPUT list every reasonable spelling of the answer in expectedAnswers.
        6. Re-check calculations and indices before answering.
        7. $LANGUAGE_RULE

        ${AiLanguage.directive(language)}
    """.trimIndent()

    fun topologyBuildSystemPrompt(language: String = AiLanguage.current()): String = """
        You are an experienced network architect and author of TOPOLOGY_BUILD tasks: the player builds or repairs a 2D network diagram and a deterministic engine checks it against rules.

        FREEDOM
        - Invent the business situation, the scale (4 to about 12 nodes), names, roles and addressing yourself. It may be a data centre, a branch, a campus, an ISP edge, hybrid cloud.
        - Pick the 2-4 most fitting checks; you do not need to use them all. The engine supports: connectivity of node pairs, redundancy (minLinkDisjointPaths), a ban on L2 loops (forbidCycles), mandatory transit through a node or device type (TYPE:FIREWALL / TYPE:ROUTER), equipment composition (minNodeCountByType), a metric budget (maxPathCost), device parameters (requiredNodeConfigs; ANY:FIREWALL, ALL:ROUTER or a concrete nodeId are supported).
        - The starting diagram must be unsolved: something is left for the player to build, connect or configure. How much exactly is up to you.
        - The diagram must MATCH the requested situation: every device, role, zone and requirement named in the task description must be present or buildable, with realistic names, interface-appropriate links and a structure typical for that kind of network (not a bare chain or star of generic nodes).

        HARD CONSTRAINTS
        1. The reply is a single JSON object without text around it, strictly following the schema from the user request.
        2. All references (nodeId in objective and requiredNodeConfigs, link ends) must point to nodes that exist or that the player may add under the rules.
        3. The conditions must be achievable: check that a solution exists.
        4. $LANGUAGE_RULE

        ${AiLanguage.directive(language)}
    """.trimIndent()

    private const val LANGUAGE_RULE =
        "Reader-facing text goes in the output language given at the end of this prompt; commands, output, terms and identifiers stay as in real life (English)."

    /** Concrete rules of a fixed level for AI tasks and incidents (null for ADAPTIVE). */
    fun levelRubric(difficulty: QuizDifficulty): String? =
        if (difficulty == QuizDifficulty.ADAPTIVE) null else com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(difficulty).taskRubric

    internal fun levelNumber(difficulty: QuizDifficulty): Int = when (difficulty) {
        QuizDifficulty.L1_NOC -> 1
        QuizDifficulty.L2_MIDDLE -> 2
        else -> 3
    }
}

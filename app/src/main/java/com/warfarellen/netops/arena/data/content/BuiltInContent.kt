package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.content.course.CourseFactPair
import com.warfarellen.netops.arena.data.content.course.CourseFactSequence
import com.warfarellen.netops.arena.data.content.course.CourseFactValue
import com.warfarellen.netops.arena.data.content.course.CourseSectionContent
import com.warfarellen.netops.arena.data.content.course.TopicCourseContent
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopologyHop
import kotlin.random.Random

/** Everything one built-in topic brings: its place on the map, its lesson, its cheat sheet and its tasks. */
data class BuiltInTopic(
    val topic: TopicNode,
    val course: TopicCourseContent,
    val guide: ManualArticle,
    val questions: List<ChallengeQuestion>
)

/**
 * Built-in lessons and tasks, one text file per topic in `resources/builtin` (Russian) and `resources/builtin-en` (order in `index.txt`).
 * The format is described in `docs/builtin-content.md`. Content is read from the app itself, not
 * copied into the database, so an update reaches existing installs while progress stays keyed by id.
 */
object BuiltInContent {
    private const val DIR = "builtin"

    val topics: List<BuiltInTopic> by lazy {
        read("index.txt").lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { BuiltInContentParser.parse(it, read("$it.txt")) }
    }

    val questions: List<ChallengeQuestion> by lazy { topics.flatMap { it.questions } }

    private fun read(name: String): String {
        val stream = checkNotNull(BuiltInContent::class.java.classLoader?.getResourceAsStream("${AppLanguage.current.dir(DIR)}/$name")) {
            "Missing built-in content file $name"
        }
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}

/** Parser of the topic files. Mistakes in a file fail loudly: a unit test parses every shipped file. */
object BuiltInContentParser {
    private class Block(val header: String, val lines: List<String>) {
        val text: String get() = lines.joinToString("\n").trim('\n').trimEnd()
        val items: List<String> get() = lines.map { it.trim().removePrefix("- ") }.filter { it.isNotEmpty() }
    }

    private val field = Regex("^([a-z]+):(?: (.*))?$")
    private val taskFields = setOf("title", "text", "cli", "hint", "answer", "order", "pairs", "hops", "why", "ref")
    private val topicFields = setOf("domain", "tier", "title", "short", "about", "needs", "protocol")

    fun parse(topicId: String, raw: String): BuiltInTopic {
        val blocks = split(raw.replace("\r", ""))
        fun one(name: String) = blocks.singleOrNull { it.header == name } ?: error("$topicId: needs one '=== $name'")

        val meta = fields(one("topic").lines, topicFields)
        fun meta(key: String) = meta[key]?.takeIf { it.isNotBlank() } ?: error("$topicId: topic has no '$key'")
        val domain = NetworkDomain.valueOf(meta("domain"))
        val topic = TopicNode(
            id = topicId,
            domain = domain,
            tier = meta("tier").toInt(),
            titleRu = meta("title"),
            shortLabel = meta("short"),
            descriptionRu = meta("about"),
            prerequisites = meta["needs"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            linkedProtocolId = meta["protocol"]?.takeIf { it.isNotBlank() }
        )
        val course = TopicCourseContent(
            topicId = topicId,
            domain = domain,
            title = topic.titleRu,
            intro = one("intro").text,
            sections = blocks.filter { it.header.startsWith("step ") }.map { section(topicId, it) },
            keyPoints = one("points").items,
            diagnostics = one("cli").text,
            sources = one("sources").items
        )
        val questions = blocks.filter { it.header.startsWith("task ") }.map { task(topic, course, it) }
        return BuiltInTopic(topic, course, guide(topic, course, blocks.single { it.header.startsWith("guide ") }), questions)
    }

    private fun split(raw: String): List<Block> {
        val out = mutableListOf<Block>()
        var header: String? = null
        var lines = mutableListOf<String>()
        raw.lines().forEach { line ->
            if (line.startsWith("=== ")) {
                header?.let { out += Block(it, lines) }
                header = line.removePrefix("=== ").trim()
                lines = mutableListOf()
            } else lines += line
        }
        header?.let { out += Block(it, lines) }
        return out
    }

    private fun fields(lines: List<String>, known: Set<String>): Map<String, String> {
        val out = linkedMapOf<String, StringBuilder>()
        var current: StringBuilder? = null
        lines.forEach { line ->
            val m = field.find(line)?.takeIf { it.groupValues[1] in known }
            if (m != null) {
                current = StringBuilder(m.groupValues[2])
                check(out.put(m.groupValues[1], current) == null) { "field '${m.groupValues[1]}' is repeated" }
            } else current?.append('\n')?.append(line)
        }
        return out.mapValues { (_, v) -> v.toString().trim('\n').trimEnd() }
    }

    /** "step 2 Title" + markdown body + fact lines (@q, @pair, @order). */
    private fun section(topicId: String, block: Block): CourseSectionContent {
        val (_, level, title) = block.header.split(' ', limit = 3)
        val (facts, body) = block.lines.partition { it.startsWith("@") }
        val pairs = mutableListOf<CourseFactPair>()
        val values = mutableListOf<CourseFactValue>()
        val sequences = mutableListOf<CourseFactSequence>()
        facts.forEach { line ->
            val kind = line.substringBefore(' ')
            val main = line.substringAfter(' ').substringBefore(" ## ").trim()
            val note = line.substringAfter(" ## ", "").trim()
            when (kind) {
                "@pair" -> main.split(" == ").let { (l, r) -> pairs += CourseFactPair(l.trim(), r.trim()) }
                "@q" -> main.split(" => ").let { (q, a) ->
                    values += CourseFactValue(q.trim(), a.split(" | ").map { it.trim() }, explanation = note)
                }
                "@order" -> main.split(" :: ").let { (q, steps) ->
                    sequences += CourseFactSequence(q.trim(), steps.split(" ;; ").map { it.trim() }, note)
                }
                else -> error("$topicId / $title: unknown fact line '$line'")
            }
        }
        return CourseSectionContent(
            title.trim(), body.joinToString("\n").trim('\n').trimEnd(), level.toInt(), pairs, values, sequences
        )
    }

    /** "guide article_id [anatomy_scenario]" + summary + "@fault symptom => command => meaning" and "@num fact" lines. */
    private fun guide(topic: TopicNode, course: TopicCourseContent, block: Block): ManualArticle {
        val head = block.header.split(' ').filter { it.isNotEmpty() }
        val (marked, summary) = block.lines.partition { it.startsWith("@") }
        val faults = marked.filter { it.startsWith("@fault ") }.map { line ->
            val parts = line.removePrefix("@fault ").split(" => ")
            check(parts.size == 3) { "${topic.id}: a guide line needs symptom => command => meaning: '$line'" }
            LessonSection(parts[0].trim(), "```\n${parts[1].trim()}\n```\n${parts[2].trim()}")
        }
        return ManualArticle(
            id = head[1],
            domain = topic.domain,
            topicId = topic.id,
            section = ManualSection.GUIDE,
            title = AppText.get(R.string.code_cheat_sheet, topic.titleRu),
            summary = summary.joinToString("\n").trim(),
            cliSnippet = course.diagnostics,
            keyPoints = marked.filter { it.startsWith("@num ") }.map { it.removePrefix("@num ").trim() },
            sources = course.sources,
            anatomyScenarioId = head.getOrNull(2),
            sections = faults
        )
    }

    /** "task id difficulty [step]": [step] is the 1-based lesson step whose check may use the task. */
    private fun task(topic: TopicNode, course: TopicCourseContent, block: Block): ChallengeQuestion {
        val head = block.header.split(' ').filter { it.isNotEmpty() }
        val id = head[1]
        val difficulty = head[2].toInt()
        val step = head.getOrNull(3)?.toInt()
        check(step == null || step in 1..course.sections.size) { "$id: no lesson step $step" }
        val f = fields(block.lines, taskFields)
        fun need(key: String) = f[key]?.takeIf { it.isNotBlank() } ?: error("$id: no '$key'")
        fun rows(key: String) = f[key].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }

        val cli = f["cli"]?.takeIf { it.isNotBlank() }
        val steps = rows("order")
        val pairs = rows("pairs").map { row -> row.split(" == ").let { (l, r) -> l.trim() to r.trim() } }
        val hops = rows("hops")
        val type = when {
            steps.isNotEmpty() -> ChallengeType.ORDERED_SEQUENCE
            pairs.isNotEmpty() -> ChallengeType.MATCH_PAIRS
            hops.isNotEmpty() -> ChallengeType.TOPOLOGY_FAULT_TAP
            else -> ChallengeType.EXACT_INPUT
        }
        val shown = shuffledOrder(id, steps.size)
        val fault = hops.indexOfFirst { it.startsWith("!") }
        check(type != ChallengeType.TOPOLOGY_FAULT_TAP || hops.count { it.startsWith("!") } == 1) { "$id: mark one faulty hop with '!'" }
        return ChallengeQuestion(
            id = id,
            domain = topic.domain,
            topicId = topic.id,
            modeTag = when {
                type == ChallengeType.TOPOLOGY_FAULT_TAP -> GameMode.PACKET_PATH
                cli != null -> GameMode.INCIDENT_LAB
                difficulty == 3 -> GameMode.HARDCORE_LAB
                else -> GameMode.PROTOCOL_BLITZ
            },
            difficulty = difficulty,
            challengeType = type,
            title = need("title"),
            scenario = need("text"),
            cliOutput = cli,
            topologyHops = hops.map { h ->
                val (label, role) = h.removePrefix("!").split(" / ", limit = 2)
                TopologyHop(label.trim(), role.trim())
            },
            options = shown.map { steps[it] },
            correctOrderIndices = steps.indices.map { shown.indexOf(it) },
            expectedAnswers = if (type == ChallengeType.EXACT_INPUT) need("answer").split(" | ").map { it.trim() } else emptyList(),
            inputHint = f["hint"].orEmpty(),
            matchPairs = pairs,
            faultHopIndex = fault,
            postMortem = need("why"),
            standardRef = need("ref"),
            lessonStepKey = step?.let { "${course.articleId}#${it - 1}" }.orEmpty()
        )
    }

    /** Order in which the steps are shown: the same on every start, never the answer itself. */
    private fun shuffledOrder(id: String, size: Int): List<Int> {
        val order = (0 until size).shuffled(Random(id.hashCode()))
        return if (size > 1 && order == order.sorted()) order.reversed() else order
    }
}

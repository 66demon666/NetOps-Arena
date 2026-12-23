package com.warfarellen.netops.arena.model

/**
 * Who the player talks to. The course of the talk is the same for all of them; a role adds its prompts and its ending:
 * the novice solves problems with what the player has explained, the interviewer assesses the answers, and the talk with
 * a person of the player's company changes their relations.
 *
 * A free talk has no prepared topics: the character speaks first and the player ends it.
 */
enum class DialogRole(val maxFollowUps: Int, val patience: Int, val isFree: Boolean = false) {
    NOVICE(maxFollowUps = 2, patience = 1),
    INTERVIEWER(maxFollowUps = 2, patience = Int.MAX_VALUE),
    COLLEAGUE(maxFollowUps = Int.MAX_VALUE, patience = 0, isFree = true);

    companion object {
        /** Roles whose talks are prepared in advance and kept in a list. */
        val prepared = entries.filter { !it.isFree }
    }
}

/** Direction of the vacancy; [prompt] goes to the model. */
enum class InterviewTrack(val prompt: String) {
    GENERAL("general network engineer of a mid-size company: switching, routing, Wi-Fi, users"),
    ENTERPRISE("enterprise campus and branch networks: VLAN, STP, OSPF, HSRP/VRRP, VPN, 802.1X"),
    PROVIDER("service provider: BGP, MPLS, IS-IS/OSPF, peering, subscriber access, large outages"),
    DATACENTER("data centre: leaf-spine, VXLAN EVPN, BGP, load balancing, storage traffic"),
    SECURITY("network security: firewalls, NAT, IPsec, segmentation, DDoS, incident response"),
    CLOUD("cloud networking and automation: VPC, routing between clouds, Terraform, Ansible, Python, monitoring")
}

/** One line of a talk. */
data class TalkLine(val isPlayer: Boolean, val text: String)

/** A new situation the novice solves after the talk; it stays hidden until then. */
data class ExamProblem(val question: String, val options: List<String>, val answer: Int, val why: String)

/** The novice's answer: [choice] is null when the explanation did not cover the problem. */
data class ExamAnswer(val choice: Int?, val thinking: String)

/**
 * A ready line of the player for a talk without a model. With [next] the character asks once more and offers those lines;
 * [reaction] is what the character says to it. [exam] is what the novice will do because of it.
 */
data class ReadyAnswer(
    val text: String, val score: Int, val comment: String = "", val reaction: String = "", val next: List<ReadyAnswer> = emptyList(), val exam: ExamAnswer? = null
)

/** One subject of a talk: the prepared question and the [points] a good answer contains, hidden until the end. */
data class DialogTopic(val title: String, val question: String, val points: List<String>, val answers: List<ReadyAnswer> = emptyList(), val problem: ExamProblem? = null)

/**
 * Everything is prepared before the talk. [about] is the subject the novice asks about or the company of the interviewer.
 * [scene] is what a character of a free talk knows and wants, as values of the prompt; [maxLines] limits the player's lines.
 */
data class DialogPlan(
    val role: DialogRole, val character: String, val title: String, val about: String, val opening: String, val topics: List<DialogTopic>,
    val id: String = "", val level: Int = 1, val lessonId: String? = null, val track: InterviewTrack = InterviewTrack.GENERAL,
    val scene: Map<String, String> = emptyMap(), val maxLines: Int = Int.MAX_VALUE
) {
    /** Can be held without a model, by choosing answers. */
    val hasAnswers: Boolean get() = topics.isNotEmpty() && topics.all { it.answers.isNotEmpty() }

    companion object {
        const val PROBLEMS = 3
        val INTERVIEW_SIZE = 5..6
    }
}

/** A line together with its topic; [question] is what a line of the character asks, without the remark before it. */
data class DialogLine(val isPlayer: Boolean, val text: String, val topic: Int, val question: String = "")

/** The player has said point number [point] of a topic, in these words. */
data class NotedPoint(val topic: Int, val point: Int, val quote: String)

data class Exchange(val question: String, val answer: String)

/**
 * Course of a talk. The code leads it, not the model: the main questions come from the plan, a topic takes at most
 * [DialogRole.maxFollowUps] more questions, what the player has already said is never asked about, and a question that
 * was asked before is not asked again. In a free talk only the last rule applies.
 */
data class DialogRun(
    val plan: DialogPlan, val lines: List<DialogLine>, val topic: Int = 0, val followUps: Int = 0, val noted: List<NotedPoint> = emptyList(),
    val isByChoice: Boolean = false, val picked: Map<Int, List<ReadyAnswer>> = emptyMap(), val isOver: Boolean = false,
    /** The character has told what they keep to themselves. */
    val isSecretTold: Boolean = false
) {
    val canFollowUp: Boolean get() = followUps < plan.role.maxFollowUps
    val talk: List<TalkLine> get() = lines.map { TalkLine(it.isPlayer, it.text) }
    val said: List<String> get() = lines.filter { it.isPlayer }.map { it.text }
    val hasAnswers: Boolean get() = lines.any { it.isPlayer }
    val canSay: Boolean get() = !isOver && !isByChoice && said.size < plan.maxLines
    val asked: List<String> get() = lines.filter { !it.isPlayer && it.question.isNotBlank() }.map { it.question }

    fun isSaid(topic: Int, point: Int): Boolean = noted.any { it.topic == topic && it.point == point }
    fun isCovered(topic: Int): Boolean = plan.topics[topic].points.indices.all { isSaid(topic, it) }
    val covered: List<Int> get() = plan.topics.indices.filter(::isCovered)

    /** All the player's answers within a topic, each with the question it was given to. */
    fun exchanges(topic: Int): List<Exchange> = lines.filter { it.topic == topic }.let { all ->
        all.mapIndexedNotNull { i, line -> if (!line.isPlayer) null else Exchange(all.take(i).lastOrNull { it.question.isNotBlank() }?.question.orEmpty(), line.text) }
    }

    fun say(text: String): DialogRun = if (isOver) this else copy(lines = lines + DialogLine(true, text, topic))

    /** The character's turn: [remark] on what was said and a [question] that the code may refuse. */
    fun reply(remark: String, question: String, new: List<NotedPoint> = emptyList()): DialogRun {
        if (isOver) return this
        if (plan.role.isFree) return join(remark, question).let { all -> Repeats.withoutRepeats(all, asked).ifBlank { all } }.let { copy(lines = lines + DialogLine(false, it, topic, Repeats.questions(it))) }
        val heard = copy(noted = (noted + new).distinctBy { it.topic to it.point })
        val isWorthAsking = question.isNotBlank() && heard.canFollowUp && !heard.isCovered(topic) && !Repeats.isRepeat(question, asked + plan.topics.drop(topic + 1).map { it.question })
        if (!isWorthAsking) return heard.next(Repeats.withoutQuestions(remark))
        return heard.copy(lines = lines + DialogLine(false, join(Repeats.withoutQuestions(remark), question), topic, question), followUps = followUps + 1)
    }

    /** Goes to the next topic that is still open; [remark] comes before its question. */
    fun next(remark: String = ""): DialogRun {
        if (isOver) return this
        val following = (topic + 1 until plan.topics.size).firstOrNull { !isCovered(it) }
            ?: return copy(isOver = true, lines = if (remark.isBlank()) lines else lines + DialogLine(false, remark, topic))
        val question = plan.topics[following].question
        return copy(lines = lines + DialogLine(false, join(remark, question), following, question), topic = following, followUps = 0)
    }

    /** Ready lines to choose from now. */
    val options: List<ReadyAnswer> get() = if (isOver || !isByChoice) emptyList() else picked[topic]?.lastOrNull()?.next ?: plan.topics[topic].answers

    /** How often the character may still ask again in a talk by choice. */
    val patience: Int get() = plan.role.patience - picked.values.flatten().count { it.next.isNotEmpty() }

    /** [gaveUp] is said by a character who runs out of patience and goes on without an answer. */
    fun pick(answer: ReadyAnswer, gaveUp: String = ""): DialogRun {
        if (answer !in options) return this
        val after = say(answer.text).copy(picked = picked + (topic to picked[topic].orEmpty() + answer))
        return when {
            answer.next.isEmpty() -> after.next(answer.reaction)
            patience > 0 -> after.copy(lines = after.lines + DialogLine(false, answer.reaction, topic, answer.reaction), followUps = followUps + 1)
            else -> after.next(join(answer.reaction, gaveUp))
        }
    }

    /** The result of a talk by choice needs no model: every ready line knows what it is worth. */
    fun choiceResult(): DialogResult = when (plan.role) {
        DialogRole.NOVICE -> DialogResult.ofExam(plan, listOf(plan.topics.indices.map { i -> picked[i]?.lastOrNull()?.exam ?: ExamAnswer(null, "") }))
        DialogRole.INTERVIEWER -> DialogResult(picked.toSortedMap().map { (i, all) ->
            val last = all.last()
            val best = plan.topics[i].answers.maxBy { it.score }
            DialogMark(
                i, last.score, good = if (last.score >= DialogMark.GOOD) last.comment else "", missing = if (last.score < DialogMark.GOOD) last.comment else "",
                better = if (last.score == DialogMark.MAX) "" else best.text
            )
        }).let { r -> r.copy(advice = r.marks.filter { it.score < DialogMark.GOOD }.map { plan.topics[it.topic].title }) }
        DialogRole.COLLEAGUE -> DialogResult(emptyList())
    }

    companion object {
        fun start(plan: DialogPlan, isByChoice: Boolean = false): DialogRun {
            if (plan.role.isFree) return DialogRun(plan, emptyList())
            val question = plan.topics.first().question
            return DialogRun(plan, listOf(DialogLine(false, plan.opening, 0), DialogLine(false, question, 0, question)), isByChoice = isByChoice)
        }

        private fun join(a: String, b: String) = listOf(a, b).filter { it.isNotBlank() }.joinToString(" ")
    }
}

/** How well a point was said; [quote] are the player's own words or empty. */
data class PointMark(val state: State, val quote: String = "") {
    enum class State { SAID, PARTLY, NOT }
}

/** Result of one topic: 0 no answer, 1 wrong, 2 basics, 3 good, 4 strong. For the novice a solved problem is 4 and any other 0. */
data class DialogMark(
    val topic: Int, val score: Int, val points: List<PointMark> = emptyList(), val good: String = "", val missing: String = "", val better: String = "", val exam: ExamAnswer? = null
) {
    companion object {
        const val MAX = 4
        const val GOOD = 3
    }
}

data class DialogResult(val marks: List<DialogMark>, val summary: String = "", val advice: List<String> = emptyList()) {
    /** Topics without an answer count as zero, so that skipping is never better than trying. */
    fun percent(plan: DialogPlan): Int = if (plan.topics.isEmpty()) 0 else marks.sumOf { it.score } * 100 / (plan.topics.size * DialogMark.MAX)
    val good: List<Int> get() = marks.filter { it.score >= DialogMark.GOOD }.map { it.topic }

    companion object {
        /** The key decides, not the model. Several independent exams must all solve a problem for it to count. */
        fun ofExam(plan: DialogPlan, exams: List<List<ExamAnswer>>): DialogResult = DialogResult(plan.topics.mapIndexed { i, t ->
            val answers = exams.map { it.getOrNull(i) ?: ExamAnswer(null, "") }
            // A failed problem shows the exam where it failed.
            val failed = answers.firstOrNull { it.choice == null || it.choice != t.problem?.answer }
            DialogMark(i, if (failed == null && answers.isNotEmpty()) DialogMark.MAX else 0, exam = failed ?: answers.firstOrNull())
        })
    }
}

/** Finds questions that were asked already, whatever the words around them. */
object Repeats {
    private val sentence = Regex("(?<=[.!?…])\\s+")
    private fun stems(s: String) = Regex("[\\p{L}\\d]+").findAll(s.lowercase()).map { it.value }.filter { it.length >= 4 || it.any(Char::isDigit) }.map { it.take(5) }.toSet()

    fun isRepeat(question: String, asked: List<String>): Boolean {
        val q = stems(question)
        return q.isNotEmpty() && asked.any { a ->
            val other = stems(a)
            val smaller = minOf(q.size, other.size)
            if (smaller < 3) q == other else q.count { it in other } >= smaller * 0.5
        }
    }

    /** A remark must not ask: its question would be left without an answer when the next one follows. */
    fun withoutQuestions(remark: String): String = remark.trim().split(sentence).filterNot(::isQuestion).joinToString(" ").trim()

    fun questions(text: String): String = text.trim().split(sentence).filter(::isQuestion).joinToString(" ")

    fun withoutRepeats(text: String, asked: List<String>): String = text.trim().split(sentence).filterNot { isQuestion(it) && isRepeat(it, asked) }.joinToString(" ").trim()

    private fun isQuestion(s: String) = s.trimEnd('"', '»', ')', ' ').endsWith("?")
}

object DialogGuard {
    fun problems(plan: DialogPlan): List<String> = buildList {
        if (plan.opening.isBlank()) add("opening is empty")
        plan.topics.forEachIndexed { i, t -> if (t.question.length < 15) add("topic ${i + 1} has no full question") }
        when (plan.role) {
            DialogRole.NOVICE -> novice(plan)
            DialogRole.INTERVIEWER -> interview(plan)
            DialogRole.COLLEAGUE -> Unit
        }
    }

    private fun MutableList<String>.novice(plan: DialogPlan) {
        if (plan.topics.size != DialogPlan.PROBLEMS) add("needs exactly ${DialogPlan.PROBLEMS} problems")
        plan.topics.forEachIndexed { i, t ->
            val n = i + 1
            val p = t.problem
            if (p == null) { add("problem $n is missing"); return@forEachIndexed }
            if (p.question.length < 20) add("problem $n has no full question")
            if (p.options.size !in 3..4) add("problem $n needs 4 options")
            if (p.options.map { it.trim().lowercase() }.distinct().size != p.options.size) add("problem $n has equal options")
            if (p.answer !in p.options.indices) add("problem $n has no right option")
            if (p.why.isBlank() || t.points.isEmpty() || t.points.any { it.isBlank() }) add("problem $n has no idea or why")
            if (p.question.length > 30 && plan.opening.contains(p.question, ignoreCase = true)) add("opening gives away problem $n")
        }
        if (plan.topics.map { it.points.joinToString().trim().lowercase() }.distinct().size != plan.topics.size) add("problems must need different ideas")
        if (plan.topics.map { it.question.trim().lowercase() }.distinct().size != plan.topics.size) add("the novice asks the same question twice")
    }

    private fun MutableList<String>.interview(plan: DialogPlan) {
        val size = DialogPlan.INTERVIEW_SIZE
        if (plan.topics.size !in size) add("needs ${size.first}-${size.last} topics")
        plan.topics.forEachIndexed { i, t ->
            if (t.title.isBlank()) add("topic ${i + 1} has no title")
            if (t.points.size < 2) add("topic ${i + 1} needs at least 2 expected points")
        }
        if (plan.topics.map { it.title.trim().lowercase() }.distinct().size != plan.topics.size) add("topics repeat")
    }

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A quote stays only if the player really said it. */
    fun quote(quote: String, said: List<String>): String {
        val q = squash(quote)
        return if (q.length >= 3 && said.any { q in squash(it) }) quote.trim().trim('"', '«', '»', '“', '”') else ""
    }
}

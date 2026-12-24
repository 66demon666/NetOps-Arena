package com.warfarellen.netops.arena.model

import kotlin.random.Random

/**
 * Who the player talks to. The course of the talk is the same for all of them; a role adds its prompts and its ending:
 * the client of the support has a problem to fix first and later solves new ones with what the player has explained, the
 * interviewer assesses the answers, and the talk with a person of the player's company changes their relations.
 *
 * A free talk has no prepared topics: the character speaks first. Any talk can be ended by the player and by the character.
 */
enum class DialogRole(val maxFollowUps: Int, val isFree: Boolean = false) {
    CLIENT(maxFollowUps = 1),
    INTERVIEWER(maxFollowUps = 2),
    COLLEAGUE(maxFollowUps = Int.MAX_VALUE, isFree = true);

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

/** One line of a talk; [notes] say what it has changed in a ticket. */
data class TalkLine(val isPlayer: Boolean, val text: String, val notes: List<TicketNote> = emptyList())

/** A new situation the client meets after the talk; it stays hidden until then. */
data class ExamProblem(val question: String, val options: List<String>, val answer: Int, val why: String)

/** The client's answer: [choice] is null when the explanation did not cover the problem. */
data class ExamAnswer(val choice: Int?, val thinking: String)

/**
 * A ready line of the player for a talk without a model. With [next] the character asks once more and offers those lines;
 * [reaction] is what the character says to it. [exam] is what the client will do because of it.
 */
data class ReadyAnswer(
    val text: String, val score: Int, val comment: String = "", val reaction: String = "", val next: List<ReadyAnswer> = emptyList(), val exam: ExamAnswer? = null
)

/** One subject of a talk: the prepared question and the [points] a good answer contains, hidden until the end. */
data class DialogTopic(val title: String, val question: String, val points: List<String>, val answers: List<ReadyAnswer> = emptyList(), val problem: ExamProblem? = null)

/**
 * Everything is prepared before the talk. [about] is the subject of the ticket or the company of the interviewer.
 * With a [ticket] the talk starts with the problem; the topics are what the client wants to understand once it is fixed.
 * [scene] is what a character of a free talk knows and wants, as values of the prompt; [maxLines] limits the player's lines.
 */
data class DialogPlan(
    val role: DialogRole, val character: String, val title: String, val about: String, val opening: String, val topics: List<DialogTopic>,
    val id: String = "", val level: Int = 1, val lessonId: String? = null, val track: InterviewTrack = InterviewTrack.GENERAL,
    val scene: Map<String, String> = emptyMap(), val maxLines: Int = Int.MAX_VALUE, val ticket: Ticket? = null
) {
    /** Can be held without a model, by choosing answers. */
    val hasAnswers: Boolean get() = topics.isNotEmpty() && topics.all { it.answers.isNotEmpty() }

    companion object {
        val IDEAS = 1..2
        val INTERVIEW_SIZE = 5..6
    }
}

/**
 * A line together with its topic, or [TICKET] while the problem is being fixed; [question] is what a line of the character
 * asks, without the remark before it.
 */
data class DialogLine(val isPlayer: Boolean, val text: String, val topic: Int, val question: String = "", val notes: List<TicketNote> = emptyList()) {
    companion object { const val TICKET = -1 }
}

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
    val isSecretTold: Boolean = false,
    /** How far the client's problem is; null for the other roles. */
    val ticket: TicketState? = null,
    /** Set when the character has ended the talk. */
    val ended: End? = null
) {
    /** Why a character ends a talk. After [ENOUGH], their own decision, the topics they never came to are not held against the player. */
    enum class End { ENOUGH, STOPPED }

    /** A talk can always be stopped by what the player says; the character's own decision needs something to rest on. */
    fun canEnd(why: End): Boolean = !isOver && hasAnswers && when {
        why == End.STOPPED -> true
        plan.role == DialogRole.INTERVIEWER -> plan.topics.indices.count { i -> lines.any { it.isPlayer && it.topic == i } } >= MIN_DISCUSSED
        else -> said.size > 1
    }

    /** The character says [remark] as the last words. */
    fun end(remark: String, why: End, new: List<NotedPoint> = emptyList()): DialogRun =
        if (isOver) this else copy(lines = lines + DialogLine(false, remark, topic), noted = (noted + new).distinctBy { it.topic to it.point }, isOver = true, ended = why)

    /** Topics the character decided not to come to. */
    val unasked: Set<Int> get() = if (ended != End.ENOUGH) emptySet() else plan.topics.indices.filter { i -> lines.none { it.topic == i } }.toSet()

    val canFollowUp: Boolean get() = followUps < plan.role.maxFollowUps
    /** The client's problem is still there, so the talk is about it and not about a topic. */
    val isFixing: Boolean get() = topic == DialogLine.TICKET
    val talk: List<TalkLine> get() = lines.map { TalkLine(it.isPlayer, it.text, it.notes) }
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

    /**
     * The client's turn while the problem is there. A line that fixes it leads to what the client wants to understand;
     * without patience the client leaves.
     */
    fun serve(remark: String, turn: TicketTurn, new: List<NotedPoint> = emptyList()): DialogRun {
        val t = plan.ticket ?: return this
        val before = ticket ?: return this
        if (isOver || !isFixing) return this
        val heard = new.filterNot { isSaid(it.topic, it.point) }.distinctBy { it.topic to it.point }
        val (state, notes) = before.after(t, turn, heard.map { plan.topics[it.topic].points[it.point] })
        val text = Repeats.withoutRepeats(remark, asked).ifBlank { remark }
        val run = copy(ticket = state, noted = noted + heard)
        fun line(question: String = "") = DialogLine(false, join(text, question), DialogLine.TICKET, question.ifBlank { Repeats.questions(text) }, notes)
        if (!state.isFixed(t)) return run.copy(lines = lines + line(), isOver = state.patience == 0)
        val first = plan.topics.indices.firstOrNull { !run.isCovered(it) } ?: return run.copy(lines = lines + line(), isOver = true)
        val question = plan.topics[first].question
        // The question belongs to its topic, the news about the fix to the ticket.
        return run.copy(lines = lines + line() + DialogLine(false, question, first, question), topic = first, followUps = 0)
    }

    /** Ready lines while the problem is there: what to have the client look at and what to have them do. */
    fun ticketOptions(isAsking: Boolean): List<TicketOption> {
        val t = plan.ticket ?: return emptyList()
        val s = ticket ?: return emptyList()
        if (!isByChoice || !isFixing || isOver) return emptyList()
        if (isAsking) return t.checks.indices.filter { it !in s.seen }.map { TicketOption(t.checks[it].say, t.checks[it].sees, TicketTurn(checks = listOf(it))) }.shuffled(Random(plan.id.hashCode()))
        val steps = t.steps.indices.filter { it >= s.done }.flatMap { i ->
            val step = t.steps[i]
            listOfNotNull(
                TicketOption(step.say, step.result, TicketTurn(acts = listOf(TicketAct(TicketAct.Kind.STEP, i))), i > s.done),
                step.unclear?.takeIf { i !in s.tried }?.let { TicketOption(it.say, it.reaction, TicketTurn(unclear = it.say), wording = i) }
            )
        }
        val traps = t.traps.indices.filter { it !in s.broken }.map { TicketOption(t.traps[it].say, t.traps[it].result, TicketTurn(acts = listOf(TicketAct(TicketAct.Kind.TRAP, it)))) }
        val undo = s.toUndo().map { i -> t.traps[i].undo.let { TicketOption(it.say, it.result, TicketTurn(acts = listOf(TicketAct(TicketAct.Kind.UNDO, i)))) } }
        // The same order all the time: only what is no longer needed disappears.
        return (steps + traps + undo).sortedBy { (plan.id + it.say).hashCode() }
    }

    /** [tooEarly] is said when an instruction is right but something before it is missing. */
    fun pick(option: TicketOption, tooEarly: String = ""): DialogRun {
        val next = say(option.say).serve(if (option.isEarly) tooEarly else option.reply, option.turn)
        return if (option.wording == null) next else next.copy(ticket = next.ticket?.let { it.copy(tried = it.tried + option.wording) })
    }

    /** Goes to the next topic that is still open; [remark] comes before its question. */
    fun next(remark: String = ""): DialogRun {
        if (isOver) return this
        if (isFixing) return copy(isOver = true)
        val following = (topic + 1 until plan.topics.size).firstOrNull { !isCovered(it) }
            ?: return copy(isOver = true, lines = if (remark.isBlank()) lines else lines + DialogLine(false, remark, topic))
        val question = plan.topics[following].question
        return copy(lines = lines + DialogLine(false, join(remark, question), following, question), topic = following, followUps = 0)
    }

    /** Ready lines to choose from now. */
    val options: List<ReadyAnswer> get() = if (isOver || !isByChoice || isFixing) emptyList() else picked[topic]?.lastOrNull()?.next ?: plan.topics[topic].answers

    /** [gaveUp] is said by a character who runs out of patience and goes on without an answer. */
    fun pick(answer: ReadyAnswer, gaveUp: String = ""): DialogRun {
        if (answer !in options) return this
        val isUnclear = answer.next.isNotEmpty()
        val after = say(answer.text).copy(
            picked = picked + (topic to picked[topic].orEmpty() + answer), ticket = if (isUnclear) ticket?.let { it.copy(patience = maxOf(0, it.patience - 1)) } else ticket
        )
        return when {
            !isUnclear -> after.next(answer.reaction)
            after.ticket?.patience != 0 -> after.copy(lines = after.lines + DialogLine(false, answer.reaction, topic, answer.reaction), followUps = followUps + 1)
            else -> after.next(join(answer.reaction, gaveUp))
        }
    }

    /** The result of a talk by choice needs no model: every ready line knows what it is worth. */
    fun choiceResult(): DialogResult = when (plan.role) {
        DialogRole.CLIENT -> DialogResult.ofExam(this, listOf(plan.topics.indices.map { i -> picked[i]?.lastOrNull()?.exam ?: ExamAnswer(null, "") }))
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
        const val MIN_DISCUSSED = 3

        fun start(plan: DialogPlan, isByChoice: Boolean = false): DialogRun {
            if (plan.role.isFree) return DialogRun(plan, emptyList())
            plan.ticket?.let { return DialogRun(plan, listOf(DialogLine(false, plan.opening, DialogLine.TICKET, Repeats.questions(plan.opening))), DialogLine.TICKET, isByChoice = isByChoice, ticket = TicketState(it.kind.patience)) }
            val question = plan.topics.first().question
            return DialogRun(plan, listOf(DialogLine(false, plan.opening, 0), DialogLine(false, question, 0, question)), isByChoice = isByChoice)
        }

        private fun join(a: String, b: String) = listOf(a, b).filter { it.isNotBlank() }.joinToString(" ")
    }
}

/** A ready line about the ticket and the client's [reply]. [wording] is the step an unclear line is about. */
data class TicketOption(val say: String, val reply: String, val turn: TicketTurn, val isEarly: Boolean = false, val wording: Int? = null)

/** How well a point was said; [quote] are the player's own words or empty. */
data class PointMark(val state: State, val quote: String = "") {
    enum class State { SAID, PARTLY, NOT }
}

/** Result of one topic: 0 no answer, 1 wrong, 2 basics, 3 good, 4 strong. For the client a solved problem is 4 and any other 0. */
data class DialogMark(
    val topic: Int, val score: Int, val points: List<PointMark> = emptyList(), val good: String = "", val missing: String = "", val better: String = "", val exam: ExamAnswer? = null
) {
    companion object {
        const val MAX = 4
        const val GOOD = 3
    }
}

/** [ticket] is how the client's problem ended; it weighs more than the explanation. [unasked] topics do not count, see [DialogRun.unasked]. */
data class DialogResult(val marks: List<DialogMark>, val summary: String = "", val advice: List<String> = emptyList(), val ticket: TicketState? = null, val unasked: Set<Int> = emptySet()) {
    /** Topics without an answer count as zero, so that skipping is never better than trying. */
    fun percent(plan: DialogPlan): Int {
        val size = counted(plan)
        val told = if (size == 0) 0 else marks.filter { it.topic !in unasked }.sumOf { it.score } * 100 / (size * DialogMark.MAX)
        if (plan.ticket == null || ticket == null) return told
        return ticket.percent(plan.ticket) + if (ticket.isFixed(plan.ticket)) told * TicketState.EXPLAINED / 100 else 0
    }
    fun counted(plan: DialogPlan): Int = plan.topics.indices.count { it !in unasked }
    val good: List<Int> get() = marks.filter { it.score >= DialogMark.GOOD && it.topic !in unasked }.map { it.topic }

    companion object {
        /** The key decides, not the model. Several independent exams must all solve a problem for it to count. */
        fun ofExam(run: DialogRun, exams: List<List<ExamAnswer>>): DialogResult = DialogResult(run.plan.topics.mapIndexed { i, t ->
            val answers = exams.map { it.getOrNull(i) ?: ExamAnswer(null, "") }
            // A failed problem shows the exam where it failed.
            val failed = answers.firstOrNull { it.choice == null || it.choice != t.problem?.answer }
            DialogMark(i, if (failed == null && answers.isNotEmpty()) DialogMark.MAX else 0, exam = failed ?: answers.firstOrNull())
        }, ticket = run.ticket)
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
            DialogRole.CLIENT -> client(plan)
            DialogRole.INTERVIEWER -> interview(plan)
            DialogRole.COLLEAGUE -> Unit
        }
    }

    private fun MutableList<String>.client(plan: DialogPlan) {
        val t = plan.ticket ?: run { add("the ticket is missing"); return }
        if (t.cause.isBlank()) add("cause is empty")
        if (t.checks.size !in 3..7) add("needs 4-6 checks")
        if (t.checks.count { it.isKey } !in 1..4) add("needs 2-3 key checks")
        if (t.checks.any { it.fact.isBlank() || it.sees.isBlank() }) add("a check has no fact or sees")
        if (t.steps.size !in 1..4) add("needs 1-3 steps")
        if (t.steps.any { it.act.isBlank() || it.result.isBlank() }) add("a step has no act or result")
        if (t.traps.size > 3) add("needs 1-2 traps")
        if (t.traps.any { it.act.isBlank() || it.result.isBlank() || it.undo.act.isBlank() || it.undo.result.isBlank() }) add("a trap has no act, result, undo or undo_result")
        val acts = (t.steps.map { it.act } + t.traps.map { it.act }).map(::squash)
        if (acts.distinct().size != acts.size) add("steps and traps repeat each other")
        if (squash(t.cause).length > 12 && squash(t.cause) in squash(plan.opening)) add("opening gives away the cause")
        if (plan.topics.size !in DialogPlan.IDEAS) add("needs ${DialogPlan.IDEAS.first}-${DialogPlan.IDEAS.last} problems")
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
        if (plan.topics.map { it.question.trim().lowercase() }.distinct().size != plan.topics.size) add("the client asks the same question twice")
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

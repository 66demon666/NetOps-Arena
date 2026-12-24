package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.ExamAnswer
import com.warfarellen.netops.arena.model.ExamProblem
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.ReadyAnswer
import com.warfarellen.netops.arena.model.Ticket
import com.warfarellen.netops.arena.model.TicketCheck
import com.warfarellen.netops.arena.model.TicketStep
import com.warfarellen.netops.arena.model.TicketTrap
import com.warfarellen.netops.arena.model.Unclear
import kotlin.random.Random

/** Built-in talks, playable without a model. Every role has its own file and format. */
object DialogBank {
    val clients: List<DialogPlan> by lazy { parseClients(DuelText.read("support.txt")) }
    val interviews: List<DialogPlan> by lazy { parseInterviews(DuelText.read("interview.txt")) }

    fun of(role: DialogRole): List<DialogPlan> = when (role) { DialogRole.CLIENT -> clients; DialogRole.INTERVIEWER -> interviews; DialogRole.COLLEAGUE -> emptyList() }

    /**
     * `=== id | level | title | client | kind | subject | lesson topic or -`, the first message of the client, then the ticket:
     * `c` the cause; `k` a check that leads to it and `u` one that does not, `fact | player's line >> what the client sees`;
     * `s` a step of the repair in order, `act | line >> result`, and after it `~ line >> reaction` in words this client does
     * not follow; `x` an instruction that makes things worse and after it `r` the one that repairs the damage.
     *
     * Then what the client wants to understand: `?` a question; `+` a clear explanation, `~` an unclear one, `-` a wrong one,
     * each with `>> reaction`, and after a wrong one `>> number` of the option the client will choose because of it; `q` a
     * problem a week later, `a` its options with the right one first, `i` the idea, `w` why, `t` and `f` the thoughts of the
     * client after a clear and a wrong explanation.
     */
    fun parseClients(text: String): List<DialogPlan> = DuelText.blocks(text).map { (head, lines) ->
        val id = head[0]
        val (level, title, client, kind, subject) = head.drop(1)
        val first = lines.indexOfFirst { it.startsWith("c ") }
        val starts = lines.indices.filter { lines[it].startsWith("? ") }
        DialogPlan(
            DialogRole.CLIENT, client, title, subject, lines.take(first).joinToString(" "),
            starts.mapIndexed { i, from -> idea(lines.subList(from, starts.getOrElse(i + 1) { lines.size }), Random(id.hashCode() + i)) },
            id = "sup_$id", level = level.toInt(), lessonId = head[6].takeIf { it != "-" }, ticket = ticket(ClientKind.valueOf(kind), lines.subList(first, starts.first()))
        )
    }

    private fun ticket(kind: ClientKind, lines: List<String>): Ticket {
        fun parts(line: String) = line.drop(2).split(" | ", " >> ").map { it.trim() }
        fun step(line: String, unclear: String? = null) = parts(line).let { (act, say, result) ->
            TicketStep(act, say, result, unclear?.let { u -> parts(u).let { (words, reaction) -> Unclear(words, reaction) } })
        }
        fun after(i: Int, mark: String) = lines.getOrNull(i + 1)?.takeIf { it.startsWith("$mark ") }
        fun all(mark: String) = lines.indices.filter { lines[it].startsWith("$mark ") }
        return Ticket(
            kind, lines.first().drop(2).trim(),
            lines.filter { it.startsWith("k ") || it.startsWith("u ") }.map { l -> parts(l).let { (fact, say, sees) -> TicketCheck(fact, say, sees, l.startsWith("k")) } },
            all("s").map { step(lines[it], after(it, "~")) },
            all("x").map { i -> step(lines[i]).let { TicketTrap(it.act, it.say, it.result, step(after(i, "r")!!)) } }
        )
    }

    /** The file keeps the right option first, the player sees a fixed random order. */
    private fun idea(lines: List<String>, random: Random): DialogTopic {
        fun line(mark: String) = lines.first { it.startsWith("$mark ") }.drop(2).trim()
        val options = line("a").split(" | ").map { it.trim() }
        val order = options.indices.shuffled(random)
        val answers = lines.filter { it.take(2) in listOf("+ ", "~ ", "- ") }.map { l ->
            val parts = l.drop(2).split(">>").map { it.trim() }
            when (l.first()) {
                '+' -> ReadyAnswer(parts[0], DialogMark.MAX, reaction = parts[1], exam = ExamAnswer(order.indexOf(0), line("t")))
                '-' -> ReadyAnswer(parts[0], 1, reaction = parts[1], exam = ExamAnswer(order.indexOf(parts[2].toInt() - 1), line("f")))
                else -> ReadyAnswer(parts[0], 2, reaction = parts[1])
            }
        }.shuffled(random)
        // After an unclear explanation the client asks again, and the player chooses from the others.
        val asking = answers.map { a -> if (a.exam == null) a.copy(next = answers - a) else a }
        return DialogTopic("", line("?"), listOf(line("i")), asking, ExamProblem(line("q"), order.map { options[it] }, order.indexOf(0), line("w")))
    }

    /**
     * `=== id | track | level | interviewer | company | position`, the greeting, then topics: `T` title, `Q` question,
     * `E` what a good answer contains, and answers `score text | comment`. An answer with `>> question` before the comment
     * leads to one more question; its answers follow as `> score text | comment`.
     */
    fun parseInterviews(text: String): List<DialogPlan> = DuelText.blocks(text).map { (head, lines) ->
        val starts = lines.indices.filter { lines[it].startsWith("T ") }
        DialogPlan(
            DialogRole.INTERVIEWER, head[3], head[5], head[4], lines.take(starts.first()).joinToString(" "),
            starts.mapIndexed { i, from -> topic(lines.subList(from, starts.getOrElse(i + 1) { lines.size }), Random(head[0].hashCode() + i)) },
            id = "int_${head[0]}", level = head[2].toInt(), track = InterviewTrack.valueOf(head[1])
        )
    }

    private fun topic(lines: List<String>, random: Random): DialogTopic {
        fun line(mark: String) = lines.first { it.startsWith("$mark ") }.drop(2).trim()
        val answers = lines.indices.filter { lines[it].first().isDigit() }.map { i ->
            val next = lines.drop(i + 1).takeWhile { it.startsWith("> ") }.map { answer(it.drop(2)) }
            answer(lines[i]).copy(next = next.shuffled(random))
        }
        return DialogTopic(line("T"), line("Q"), line("E").split(" | "), answers.shuffled(random))
    }

    private fun answer(line: String): ReadyAnswer {
        val (said, comment) = line.drop(2).split(" | ")
        val parts = said.split(" >> ")
        return ReadyAnswer(parts[0].trim(), line.first().digitToInt(), comment.trim(), parts.getOrElse(1) { "" }.trim())
    }
}

package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.ExamAnswer
import com.warfarellen.netops.arena.model.ExamProblem
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.ReadyAnswer
import kotlin.random.Random

/** Built-in talks, playable without a model. Every role has its own file and format. */
object DialogBank {
    val novice: List<DialogPlan> by lazy { parseNovice(DuelText.read("explain.txt")) }
    val interviews: List<DialogPlan> by lazy { parseInterviews(DuelText.read("interview.txt")) }

    fun of(role: DialogRole): List<DialogPlan> = when (role) { DialogRole.NOVICE -> novice; DialogRole.INTERVIEWER -> interviews; DialogRole.COLLEAGUE -> emptyList() }

    /**
     * `=== id | level | title | novice | lesson topic`, the first line of the novice, then three steps:
     * `?` a question of the novice; `+` a clear explanation, `~` an unclear one, `-` a wrong one, each with `>> reaction`,
     * and after a wrong one `>> number` of the option the novice will choose because of it; `q` the problem of the exam,
     * `a` its options with the right one first, `i` the idea, `w` why, `t` and `f` the thoughts of the novice after a clear
     * and a wrong explanation.
     */
    fun parseNovice(text: String): List<DialogPlan> = DuelText.blocks(text).map { (head, lines) ->
        val (id, level, title, novice, lesson) = head
        val starts = lines.indices.filter { lines[it].startsWith("? ") }
        DialogPlan(
            DialogRole.NOVICE, novice, title, title, lines.take(starts.first()).joinToString(" "),
            starts.mapIndexed { i, from -> step(lines.subList(from, starts.getOrElse(i + 1) { lines.size }), Random(id.hashCode() + i)) },
            id = "exp_$id", level = level.toInt(), lessonId = lesson
        )
    }

    /** The file keeps the right option first, the player sees a fixed random order. */
    private fun step(lines: List<String>, random: Random): DialogTopic {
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
        // After an unclear explanation the novice asks again, and the player chooses from the others.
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

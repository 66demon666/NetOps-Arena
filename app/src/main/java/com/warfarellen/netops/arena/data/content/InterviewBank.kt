package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.InterviewAnswer
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewTopic
import com.warfarellen.netops.arena.model.InterviewTrack
import kotlin.random.Random

/**
 * Built-in interviews, which can be held without a model.
 *
 * `=== id | track | level | interviewer | company | position`, the greeting, then topics: `T` title, `Q` question,
 * `E` what a good answer contains, and answers `score text | comment`. An answer with `>> question` before the comment
 * leads to one more question; its answers follow as `> score text | comment`.
 */
object InterviewBank {
    val plans: List<InterviewPlan> by lazy { parse(DuelText.read("interview.txt")) }

    fun parse(text: String): List<InterviewPlan> = DuelText.blocks(text).map { (head, lines) ->
        val starts = lines.indices.filter { lines[it].startsWith("T ") }
        InterviewPlan(
            head[3], head[4], head[5], lines.take(starts.first()).joinToString(" "),
            starts.mapIndexed { i, from -> topic(lines.subList(from, starts.getOrElse(i + 1) { lines.size }), Random(head[0].hashCode() + i)) },
            "int_${head[0]}", InterviewTrack.valueOf(head[1]), head[2].toInt()
        )
    }

    private fun topic(lines: List<String>, random: Random): InterviewTopic {
        fun line(mark: String) = lines.first { it.startsWith("$mark ") }.drop(2).trim()
        val main = lines.indices.filter { lines[it].first().isDigit() }
        val answers = main.map { i ->
            val next = lines.drop(i + 1).takeWhile { it.startsWith("> ") }.map { answer(it.drop(2)) }
            answer(lines[i]).copy(next = next.shuffled(random))
        }
        return InterviewTopic(line("T"), line("Q"), line("E").split(" | "), answers.shuffled(random))
    }

    private fun answer(line: String): InterviewAnswer {
        val (said, comment) = line.drop(2).split(" | ")
        val parts = said.split(" >> ")
        return InterviewAnswer(line.first().digitToInt(), parts[0].trim(), comment.trim(), parts.getOrElse(1) { "" }.trim())
    }
}

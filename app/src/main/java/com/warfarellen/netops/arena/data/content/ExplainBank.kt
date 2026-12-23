package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ExplainMove
import com.warfarellen.netops.arena.model.ExplainPlan
import com.warfarellen.netops.arena.model.ExplainProblem
import com.warfarellen.netops.arena.model.ExplainStep
import kotlin.random.Random

/**
 * Built-in cases of "explain it to me", playable without a model.
 *
 * `=== id | level | title | novice | lesson topic`, the first line of the novice, then three steps:
 * `?` a question of the novice; `+` a clear explanation, `~` an unclear one, `-` a wrong one, each with `>> reaction`,
 * and after a wrong one `>> number` of the option the novice will choose because of it; `q` the problem of the exam,
 * `a` its options with the right one first, `i` the idea, `w` why, `t` and `f` the thoughts of the novice after a clear
 * and a wrong explanation.
 */
object ExplainBank {
    val cases: List<ExplainPlan> by lazy { parse(DuelText.read("explain.txt")) }

    fun parse(text: String): List<ExplainPlan> = DuelText.blocks(text).map { (head, lines) ->
        val (id, level, title, novice, lesson) = head
        val starts = lines.indices.filter { lines[it].startsWith("? ") }
        val parts = starts.mapIndexed { i, from -> step(lines.subList(from, starts.getOrElse(i + 1) { lines.size }), Random(id.hashCode() + i)) }
        ExplainPlan(
            title, novice, lines.take(starts.first()).joinToString(" "), parts.map { it.second },
            id = "exp_$id", level = level.toInt(), lessonId = lesson, steps = parts.map { it.first }
        )
    }

    /** The file keeps the right option first, the player sees a fixed random order. */
    private fun step(lines: List<String>, random: Random): Pair<ExplainStep, ExplainProblem> {
        fun line(mark: String) = lines.first { it.startsWith("$mark ") }.drop(2).trim()
        val options = line("a").split(" | ").map { it.trim() }
        val order = options.indices.shuffled(random)
        val moves = lines.filter { it.take(2) in KINDS }.map { l ->
            val parts = l.drop(2).split(">>").map { it.trim() }
            when (val kind = KINDS.getValue(l.take(2))) {
                ExplainMove.Kind.CLEAR -> ExplainMove(kind, parts[0], parts[1], order.indexOf(0), line("t"))
                ExplainMove.Kind.UNCLEAR -> ExplainMove(kind, parts[0], parts[1])
                ExplainMove.Kind.WRONG -> ExplainMove(kind, parts[0], parts[1], order.indexOf(parts[2].toInt() - 1), line("f"))
            }
        }.shuffled(random)
        return ExplainStep(line("?"), moves) to ExplainProblem(line("q"), order.map { options[it] }, order.indexOf(0), line("i"), line("w"))
    }

    private val KINDS = mapOf("+ " to ExplainMove.Kind.CLEAR, "~ " to ExplainMove.Kind.UNCLEAR, "- " to ExplainMove.Kind.WRONG)
}

/** Text files of the duel modes: blocks that start with `=== a | b | c`, comments with `#`. */
internal object DuelText {
    fun read(name: String): String = requireNotNull(DuelText::class.java.classLoader?.getResourceAsStream("duel/$name")) { name }.bufferedReader().use { it.readText() }

    fun blocks(text: String): List<Pair<List<String>, List<String>>> =
        text.lines().filterNot { it.startsWith("#") }.joinToString("\n").split(Regex("(?m)^=== ")).drop(1).map { block ->
            val lines = block.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.first().split(" | ").map { it.trim() } to lines.drop(1)
        }
}

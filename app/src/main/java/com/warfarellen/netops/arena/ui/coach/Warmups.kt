package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.content.course.CourseBank
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import com.warfarellen.netops.arena.model.AppText
import kotlin.random.Random

/** One quick interactive exercise on the home screen, answered inside its card. */
sealed interface Warmup {
    val topicId: String?

    /** Recall a value from a course section (accepted answers compared loosely). */
    data class Recall(
        override val topicId: String,
        val topicTitle: String,
        val prompt: String,
        val answers: List<String>,
        val explanation: String
    ) : Warmup

    /** Put steps in the right order by tapping them. */
    data class Order(
        override val topicId: String,
        val topicTitle: String,
        val prompt: String,
        val steps: List<String>,
        val shuffled: List<Int>,
        val explanation: String
    ) : Warmup

    /** Subnet arithmetic on a random address. */
    data class Cidr(
        val ip: String,
        val prefix: Int,
        val field: CidrField,
        val answer: String,
        val explanation: String
    ) : Warmup {
        override val topicId: String? get() = "top_cidr_vlsm"
    }
}

enum class CidrField { NETWORK, BROADCAST, HOSTS, MASK }

object Warmups {
    private val whitespace = Regex("\\s+")

    /** Loose comparison: case, spaces and a trailing dot do not matter. */
    fun matches(input: String, answers: List<String>): Boolean {
        fun norm(s: String) = s.trim().lowercase().replace(whitespace, " ").trimEnd('.')
        val n = norm(input)
        return n.isNotEmpty() && answers.any { norm(it) == n }
    }

    /** Next warm-up of [kind] (0 recall, 1 order, 2 cidr), preferring [preferTopicIds]. */
    fun next(kind: Int, subnet: SubnetEngineContract, preferTopicIds: List<String>, random: Random = Random.Default): Warmup {
        val courses = CourseBank.courses
        val preferred = courses.filter { it.topicId in preferTopicIds }.ifEmpty { courses }
        return when (kind % 3) {
            0 -> {
                val c = preferred.filter { co -> co.sections.any { it.values.isNotEmpty() } }.random(random)
                val v = c.sections.flatMap { it.values }.random(random)
                Warmup.Recall(c.topicId, c.title, v.prompt, v.answers, v.explanation.ifBlank { v.hint })
            }
            1 -> {
                val withSeq = preferred.filter { co -> co.sections.any { it.sequences.isNotEmpty() } }
                    .ifEmpty { courses.filter { co -> co.sections.any { it.sequences.isNotEmpty() } } }
                val c = withSeq.random(random)
                val sq = c.sections.flatMap { it.sequences }.random(random)
                var order = sq.steps.indices.shuffled(random)
                if (order == sq.steps.indices.toList() && sq.steps.size > 1) order = order.reversed()
                Warmup.Order(c.topicId, c.title, sq.prompt, sq.steps, order, sq.explanation)
            }
            else -> {
                val prefix = listOf(22, 23, 24, 25, 26, 27, 28, 29, 30).random(random)
                val ip = "10.${random.nextInt(0, 256)}.${random.nextInt(0, 256)}.${random.nextInt(1, 255)}"
                val calc = subnet.calculate(ip, prefix)
                val field = CidrField.entries.random(random)
                val answer = when (field) {
                    CidrField.NETWORK -> calc.networkAddress
                    CidrField.BROADCAST -> calc.broadcastAddress
                    CidrField.HOSTS -> calc.usableHosts.toString()
                    CidrField.MASK -> calc.subnetMask
                }
                Warmup.Cidr(
                    ip, prefix, field, answer,
                    AppText.get(R.string.code_network_broadcast, ip, prefix, calc.networkAddress, calc.broadcastAddress) +
                        AppText.get(R.string.code_mask_hosts, calc.subnetMask, calc.usableHosts)
                )
            }
        }
    }
}

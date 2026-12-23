package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import kotlin.random.Random

/** Chooses the prompts of a role and prepares their values. The texts are in `resources/ai-prompts`. */
object DialogPrompts {
    internal const val LETTERS = "ABCD"

    private val AREAS = listOf(
        "DHCP and address leases", "DNS and its caches", "ARP and the local segment", "VLAN and trunks", "STP and loops", "MTU and fragmentation", "TCP behaviour on a bad link",
        "UDP, voice and video", "TLS and certificates", "Routing and the choice of a path", "Default gateway and masks", "Wi-Fi channels and roaming", "VPN and tunnels", "Firewall and connection state",
        "NAT and ports", "QoS and queues", "IPv6 in everyday use", "Load balancing and health checks", "BGP and the wider internet", "Monitoring and finding a fault", "Link aggregation and redundancy", "Proxy, CDN and web caches"
    )

    /** Left to itself a model writes about NAT again and again, so the direction is drawn here. */
    internal fun area(known: List<String>, random: Random): String =
        AREAS.filter { a -> known.take(AREAS.size / 2).none { it.contains(a.substringBefore(' '), ignoreCase = true) } }.ifEmpty { AREAS }.random(random)

    fun authorSystem(role: DialogRole): String = when (role) {
        DialogRole.NOVICE -> AiPrompt.EXPLAIN_AUTHOR_SYSTEM.text()
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_SYSTEM.text()
        DialogRole.COLLEAGUE -> unprepared()
    }

    private fun unprepared(): Nothing = error("A free talk is not prepared by a model")

    fun plan(r: DialogRequest, area: String): String = when (r.role) {
        DialogRole.NOVICE -> AiPrompt.EXPLAIN_PLAN.text("level" to r.levelTitle, "topic" to r.subject, "area" to area, "known" to r.known.joinToString("; "), "lesson" to r.lesson.take(6000))
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_PLAN.text("level" to r.levelTitle, "track" to r.track.prompt, "vacancy" to r.subject.take(4000), "known" to r.known.joinToString(" / "))
        DialogRole.COLLEAGUE -> unprepared()
    }

    fun solver(plan: DialogPlan): String = AiPrompt.EXPLAIN_SOLVER.text("problems" to problems(plan))

    fun characterSystem(plan: DialogPlan): String = when (plan.role) {
        DialogRole.NOVICE -> AiPrompt.EXPLAIN_NOVICE_SYSTEM.text("novice" to plan.character, "topic" to plan.about)
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_SYSTEM.text()
        DialogRole.COLLEAGUE -> AiPrompt.CAREER_PERSON_SYSTEM.text()
    }

    /** The novice picks up explanations given ahead of time; an interviewer judges only the topic being discussed. */
    internal fun openTopics(run: DialogRun): List<Int> =
        if (run.plan.role.isFree) emptyList()
        else if (run.plan.role == DialogRole.NOVICE) run.plan.topics.indices.filterNot(run::isCovered) else listOf(run.topic).filterNot(run::isCovered)

    fun reply(run: DialogRun, levelTitle: String): String {
        if (run.plan.role == DialogRole.COLLEAGUE) return AiPrompt.CAREER_REPLY.text(
            *run.plan.scene.toList().toTypedArray(), "talk" to transcript(run).ifEmpty { "(the player has just come up to you)" }, "asked" to run.asked.joinToString("\n") { "- $it" }
        )
        val topic = run.plan.topics[run.topic]
        val open = openTopics(run).flatMap { t -> run.plan.topics[t].points.mapIndexedNotNull { p, text -> if (run.isSaid(t, p)) null else "${t + 1}.${p + 1} $text" } }.joinToString("\n")
        val asked = (run.asked + run.plan.topics.drop(run.topic + 1).map { it.question }).joinToString("\n") { "   - $it" }
        return when (run.plan.role) {
            DialogRole.NOVICE -> AiPrompt.EXPLAIN_REPLY.text(
                "talk" to transcript(run), "open_points" to open, "topic_question" to topic.question, "is_first" to (run.followUps == 0), "can_ask" to run.canFollowUp, "asked" to asked
            )
            DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_REPLY.text(
                "level" to levelTitle, "topic" to topic.title, "talk" to transcript(run, run.topic), "open_points" to open, "is_first" to (run.followUps == 0), "can_ask" to run.canFollowUp, "asked" to asked
            )
            DialogRole.COLLEAGUE -> error("Has its own prompt")
        }
    }

    fun exam(run: DialogRun): String = AiPrompt.EXPLAIN_EXAM.text("topic" to run.plan.about, "talk" to transcript(run), "problems" to problems(run.plan))

    fun assessorSystem(role: DialogRole): String = when (role) {
        DialogRole.NOVICE -> AiPrompt.EXPLAIN_MENTOR_SYSTEM.text()
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_ASSESSOR_SYSTEM.text()
        DialogRole.COLLEAGUE -> AiPrompt.CAREER_OBSERVER_SYSTEM.text()
    }

    fun assess(run: DialogRun, levelTitle: String): String {
        val topics = run.plan.topics.mapIndexed { i, t ->
            "TOPIC ${i + 1}: ${t.title.ifBlank { t.question }}\n" + t.points.mapIndexed { p, text -> "  ${p + 1}. $text" }.joinToString("\n")
        }.joinToString("\n")
        return when (run.plan.role) {
            DialogRole.NOVICE -> AiPrompt.EXPLAIN_REVIEW.text("level" to levelTitle, "topic" to run.plan.about, "talk" to transcript(run), "topics" to topics)
            DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_ASSESS.text("level" to levelTitle, "position" to run.plan.title, "talk" to transcript(run), "topics" to topics)
            DialogRole.COLLEAGUE -> observe(run)
        }
    }

    /** The marks of a talk with a person of the company. */
    fun observe(run: DialogRun): String = AiPrompt.CAREER_TALK_REVIEW.text(
        "name" to run.plan.character, "role" to run.plan.title, "talk" to transcript(run), "marks" to Talk.Mark.entries.joinToString("\n") { "- ${it.name}: ${it.meaning}" },
        "promise_kinds" to Talk.PromiseKind.entries.joinToString { "${it.name} (${it.meaning})" }
    )

    fun dispute(run: DialogRun, finding: TalkFinding, objection: String): String = AiPrompt.CAREER_DISPUTE.text(
        "name" to run.plan.character, "talk" to transcript(run), "mark" to "${finding.mark.name} (${finding.mark.meaning})", "quote" to finding.quote, "objection" to objection.take(600)
    )

    private fun transcript(run: DialogRun, topic: Int? = null): String {
        val (player, other) = when (run.plan.role) {
            DialogRole.NOVICE -> "TEACHER" to "NOVICE"
            DialogRole.INTERVIEWER -> "CANDIDATE" to "INTERVIEWER"
            DialogRole.COLLEAGUE -> "PLAYER" to run.plan.character
        }
        return run.lines.filter { topic == null || it.topic == topic }.joinToString("\n") { (if (it.isPlayer) player else other) + ": " + it.text.take(2500) }
    }

    private fun problems(plan: DialogPlan) = plan.topics.mapNotNull { it.problem }.mapIndexed { i, p ->
        "${i + 1}. ${p.question}\n" + p.options.mapIndexed { j, o -> "   ${LETTERS[j]}) $o" }.joinToString("\n")
    }.joinToString("\n")
}

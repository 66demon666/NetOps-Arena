package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.TicketNote
import com.warfarellen.netops.arena.model.TicketTurn
import kotlin.random.Random

/** Chooses the prompts of a role and prepares their values. The texts are in `resources/ai-prompts`. */
object DialogPrompts {
    internal const val LETTERS = "ABCD"

    private val AREAS = listOf(
        "DHCP and address leases", "DNS and its caches", "ARP and the local segment", "VLAN and trunks", "STP and loops", "MTU and fragmentation", "TCP behaviour on a bad link",
        "UDP, voice and video", "TLS and certificates", "Routing and the choice of a path", "Default gateway and masks", "Wi-Fi channels and roaming", "VPN and tunnels", "Firewall and connection state",
        "NAT and ports", "QoS and queues", "IPv6 in everyday use", "Load balancing and health checks", "BGP and the wider internet", "Monitoring and finding a fault", "Link aggregation and redundancy", "Proxy, CDN and web caches"
    )

    /** What people without knowledge of networks really call about. */
    private val HOME = listOf(
        "Cable or power of the home router", "Airplane mode or Wi-Fi switched off on a phone or tablet", "Weak signal: distance, walls, a metal cabinet", "Interference from household devices", "Password of the Wi-Fi changed or mistyped",
        "Date and time wrong, sites are called unsafe", "Television or printer joined to a neighbour's or guest network", "Mobile data used instead of Wi-Fi", "VPN application left on", "Second router brought home and plugged in",
        "Parental control or a pause set for one device", "Router frozen or overheated in a closed place", "Video call without sound: wrong device or permission", "Smart lamp or camera that knows only 2.4 GHz"
    )
    private val OFFICE = listOf(
        "DHCP and an address that did not fit", "DNS server set by hand", "Printer whose address has changed", "Cable plugged into the wrong socket", "Loop from a spare cable", "Shared folder not visible from a guest network", "IP address used twice", "Captive portal of a hotel"
    )

    /** Left to itself a model writes about NAT again and again, so the direction is drawn here. */
    internal fun area(known: List<String>, random: Random, client: ClientKind? = null): String {
        val all = when (client) { ClientKind.GRANNY -> HOME; ClientKind.ORDINARY -> HOME + OFFICE; else -> AREAS }
        return all.filter { a -> known.take(all.size / 2).none { it.contains(a.substringBefore(' '), ignoreCase = true) } }.ifEmpty { all }.random(random)
    }

    fun authorSystem(role: DialogRole): String = when (role) {
        DialogRole.CLIENT -> AiPrompt.SUPPORT_AUTHOR_SYSTEM.text()
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_SYSTEM.text()
        DialogRole.COLLEAGUE -> unprepared()
    }

    private fun unprepared(): Nothing = error("A free talk is not prepared by a model")

    fun plan(r: DialogRequest, area: String): String = when (r.role) {
        DialogRole.CLIENT -> AiPrompt.SUPPORT_PLAN.text("level" to r.levelTitle, "client" to (r.client ?: ClientKind.ORDINARY).prompt, "topic" to r.subject, "area" to area, "known" to r.known.joinToString("; "), "lesson" to r.lesson.take(6000))
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_PLAN.text("level" to r.levelTitle, "track" to r.track.prompt, "vacancy" to r.subject.take(4000), "known" to r.known.joinToString(" / "))
        DialogRole.COLLEAGUE -> unprepared()
    }

    fun solver(plan: DialogPlan): String = AiPrompt.SUPPORT_SOLVER.text("case" to plan.ticket?.let { t ->
        "Complaint: ${plan.opening}\nCause: ${t.cause}\nAnswers of the client:\n" + t.checks.joinToString("\n") { "- ${it.fact}: ${it.sees}" } +
            "\nSteps that fix it:\n" + t.steps.mapIndexed { i, s -> "${i + 1}. ${s.act}: ${s.result}" }.joinToString("\n") + "\nTraps:\n" + t.traps.joinToString("\n") { "- ${it.act}: ${it.result} Repaired by: ${it.undo.act}" }
    }, "problems" to problems(plan))

    fun characterSystem(plan: DialogPlan): String = when (plan.role) {
        DialogRole.CLIENT -> AiPrompt.SUPPORT_CLIENT_SYSTEM.text("name" to plan.character, "client" to plan.ticket?.kind?.prompt)
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_SYSTEM.text()
        DialogRole.COLLEAGUE -> AiPrompt.CAREER_PERSON_SYSTEM.text()
    }

    /** The client picks up explanations given ahead of time; an interviewer judges only the topic being discussed. */
    internal fun openTopics(run: DialogRun): List<Int> =
        if (run.plan.role.isFree) emptyList()
        else if (run.plan.role == DialogRole.CLIENT) run.plan.topics.indices.filterNot(run::isCovered) else listOf(run.topic).filterNot(run::isCovered)

    fun reply(run: DialogRun, levelTitle: String): String {
        if (run.plan.role == DialogRole.COLLEAGUE) return AiPrompt.CAREER_REPLY.text(
            *run.plan.scene.toList().toTypedArray(), "talk" to transcript(run).ifEmpty { "(the player has just come up to you)" }, "asked" to run.asked.joinToString("\n") { "- $it" }
        )
        val topic = run.plan.topics[run.topic]
        val open = openPoints(run)
        val asked = (run.asked + run.plan.topics.drop(run.topic + 1).map { it.question }).joinToString("\n") { "   - $it" }
        return when (run.plan.role) {
            DialogRole.CLIENT -> AiPrompt.SUPPORT_ASK.text(
                "talk" to transcript(run), "open_points" to open, "topic_question" to topic.question, "can_ask" to run.canFollowUp, "asked" to asked
            )
            DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_REPLY.text(
                "level" to levelTitle, "topic" to topic.title, "talk" to transcript(run, run.topic), "open_points" to open, "is_first" to (run.followUps == 0), "can_ask" to run.canFollowUp, "asked" to asked,
                "course" to course(run), "can_end" to run.canEnd(DialogRun.End.ENOUGH)
            )
            DialogRole.COLLEAGUE -> error("Has its own prompt")
        }
    }

    /** How the earlier topics went: the prompt itself shows only the talk on the current one. */
    private fun course(run: DialogRun) = run.plan.topics.take(run.topic).withIndex().filter { (i, _) -> run.lines.any { it.topic == i } }.joinToString("\n") { (i, t) ->
        "- ${t.title}: " + if (run.lines.none { it.isPlayer && it.topic == i }) "no answer" else "${t.points.indices.count { run.isSaid(i, it) }} of ${t.points.size} points covered"
    }

    private fun openPoints(run: DialogRun) =
        openTopics(run).flatMap { t -> run.plan.topics[t].points.mapIndexedNotNull { p, text -> if (run.isSaid(t, p)) null else "${t + 1}.${p + 1} $text" } }.joinToString("\n")

    /**
     * The first half of the client's turn while the problem is there: what the player's message asks for. The client who
     * answers never sees these secrets, otherwise the model tells them by itself.
     */
    fun judge(run: DialogRun): String {
        val t = run.plan.ticket!!
        val s = run.ticket!!
        val steps = t.steps.mapIndexed { i, step -> "S${i + 1} ${step.act}" + if (i < s.done) " (already done)" else "" }
        val traps = t.traps.mapIndexed { i, x -> "X${i + 1} ${x.act}" + if (i in s.toUndo()) " (already done)" else "" }
        val undo = s.toUndo().map { "U${it + 1} ${t.traps[it].undo.act}" }
        return AiPrompt.SUPPORT_JUDGE.text(
            "client" to t.kind.prompt, "talk" to transcript(run), "last" to run.said.lastOrNull(), "cause" to t.cause,
            "checks" to t.checks.mapIndexed { i, c -> "C${i + 1} ${c.fact} (answer: ${c.sees})" + if (i in s.seen) " (already told)" else "" }.joinToString("\n"),
            "acts" to (steps + traps + undo).joinToString("\n"), "points" to openPoints(run)
        )
    }

    /** The second half: the client tells what has come of it and knows nothing else. [other] is an answer outside the ticket. */
    fun serve(run: DialogRun, turn: TicketTurn, other: String): String {
        val t = run.plan.ticket!!
        val before = run.ticket!!
        val (after, notes) = before.after(t, turn)
        fun has(kind: TicketNote.Kind) = notes.any { it.kind == kind }
        val now = buildList {
            (after.seen - before.seen).forEach { add("You look or remember and answer: ${t.checks[it].sees}") }
            (before.done until after.done).forEach { add("You do it (${t.steps[it].act}): ${t.steps[it].result}") }
            (after.toUndo() - before.toUndo()).forEach { add("You do it (${t.traps[it].act}): ${t.traps[it].result}") }
            (before.toUndo() - after.toUndo()).forEach { add("You do it (${t.traps[it].undo.act}): ${t.traps[it].undo.result}") }
            notes.filter { it.kind == TicketNote.Kind.EARLY }.forEach { add("You do it (${it.text}), but nothing has changed.") }
            if (other.isNotBlank()) add(other)
            if (has(TicketNote.Kind.UNCLEAR)) add("You did not understand \"${turn.unclear}\", so you did nothing about it and say so.")
            if (has(TicketNote.Kind.TOO_MUCH)) add("There were too many instructions at once: you managed only what is written here and lost the thread.")
            if (has(TicketNote.Kind.OBVIOUS)) add("You had checked this long before you wrote, and being asked about it annoys you.")
            if (has(TicketNote.Kind.RUDE)) add("The support was rude to you, you are hurt.")
            if (has(TicketNote.Kind.FIXED)) add("Everything works now, you are relieved.")
            else if (after.done == t.steps.size) after.toUndo().forEach { add("But this is still broken: ${t.traps[it].result}") }
            if (has(TicketNote.Kind.LEFT)) add("Your patience is over: you say goodbye and leave.")
            if (isEmpty()) add(if (turn.isHarmless) "The support is kind to you. Nothing new has happened, you wait for what to do." else "The message has brought nothing new. If it told you to do something ordinary, such as a restart, you did it to the end: all is on again and the problem is the same.")
        }
        return AiPrompt.SUPPORT_REPLY.text("talk" to transcript(run), "last" to run.said.lastOrNull(), "now" to now.joinToString("\n") { "- $it" }, "patience" to "${after.patience} of ${t.kind.patience}")
    }

    fun exam(run: DialogRun): String = AiPrompt.SUPPORT_EXAM.text("topic" to run.plan.about, "talk" to transcript(run), "problems" to problems(run.plan))

    fun assessorSystem(role: DialogRole): String = when (role) {
        DialogRole.CLIENT -> AiPrompt.SUPPORT_MENTOR_SYSTEM.text()
        DialogRole.INTERVIEWER -> AiPrompt.INTERVIEW_ASSESSOR_SYSTEM.text()
        DialogRole.COLLEAGUE -> AiPrompt.CAREER_OBSERVER_SYSTEM.text()
    }

    fun assess(run: DialogRun, levelTitle: String): String {
        val topics = run.plan.topics.mapIndexed { i, t ->
            "TOPIC ${i + 1}: ${t.title.ifBlank { t.question }}" + (if (i in run.unasked) " (never asked: the talk was ended earlier, so do not blame the learner for it and do not mention it)" else "") + "\n" + t.points.mapIndexed { p, text -> "  ${p + 1}. $text" }.joinToString("\n")
        }.joinToString("\n")
        return when (run.plan.role) {
            DialogRole.CLIENT -> AiPrompt.SUPPORT_REVIEW.text(
                "level" to levelTitle, "client" to run.plan.ticket?.kind?.prompt, "cause" to run.plan.ticket?.cause, "outcome" to outcome(run), "topic" to run.plan.about, "talk" to transcript(run), "topics" to topics)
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

    private fun outcome(run: DialogRun): String {
        val t = run.plan.ticket ?: return ""
        val s = run.ticket ?: return ""
        val lost = run.lines.flatMap { it.notes }.filter { it.kind.cost > 0 }.joinToString("; ") { it.kind.name.lowercase().replace('_', ' ') + if (it.text.isBlank()) "" else " (${it.text})" }
        return (if (s.isFixed(t)) "the problem is fixed" else if (run.ended != null) "the client ended the talk, the problem is not fixed" else if (s.patience == 0) "the client ran out of patience and left, the problem is not fixed" else "the learner ended the talk, the problem is not fixed") +
            "; the client was asked about ${s.seen.count { t.checks[it].isKey }} of ${t.checks.count { it.isKey }} decisive signs" + if (lost.isBlank()) "." else "; patience was lost on: $lost."
    }

    private fun transcript(run: DialogRun, topic: Int? = null): String {
        val (player, other) = when (run.plan.role) {
            DialogRole.CLIENT -> "SUPPORT" to "CLIENT"
            DialogRole.INTERVIEWER -> "CANDIDATE" to "INTERVIEWER"
            DialogRole.COLLEAGUE -> "PLAYER" to run.plan.character
        }
        return run.lines.filter { topic == null || it.topic == topic }.joinToString("\n") { (if (it.isPlayer) player else other) + ": " + it.text.take(2500) }
    }

    private fun problems(plan: DialogPlan) = plan.topics.mapNotNull { it.problem }.mapIndexed { i, p ->
        "${i + 1}. ${p.question}\n" + p.options.mapIndexed { j, o -> "   ${LETTERS[j]}) $o" }.joinToString("\n")
    }.joinToString("\n")
}

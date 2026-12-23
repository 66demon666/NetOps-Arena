package com.warfarellen.netops.arena.model

/** One subject of the interview: the main question and what a good answer contains (hidden until the end). */
data class InterviewTopic(val title: String, val question: String, val expects: List<String>)

data class InterviewPlan(val interviewer: String, val company: String, val position: String, val opening: String, val topics: List<InterviewTopic>) {
    companion object {
        val SIZE = 5..6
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

/** A line of the talk together with the topic it belongs to. */
data class InterviewLine(val isPlayer: Boolean, val text: String, val topic: Int)

/**
 * Course of the interview. The code decides when a topic ends: the model may ask at most [MAX_FOLLOW_UPS] extra
 * questions, and the next main question always comes from the plan.
 */
data class InterviewRun(val plan: InterviewPlan, val lines: List<InterviewLine>, val topic: Int = 0, val followUps: Int = 0, val isOver: Boolean = false) {
    val canFollowUp: Boolean get() = followUps < MAX_FOLLOW_UPS
    val talk: List<TalkLine> get() = lines.map { TalkLine(it.isPlayer, it.text) }

    /** Topics the candidate said anything about: only these are assessed. */
    val answered: List<Int> get() = lines.filter { it.isPlayer }.map { it.topic }.distinct().sorted()

    fun say(text: String): InterviewRun = if (isOver) this else copy(lines = lines + InterviewLine(true, text, topic))

    fun reply(text: String, wantsFollowUp: Boolean): InterviewRun = when {
        isOver -> this
        wantsFollowUp && canFollowUp -> copy(lines = lines + InterviewLine(false, text, topic), followUps = followUps + 1)
        else -> next(text)
    }

    /** Goes to the next topic; [bridge] is a short remark before the question. */
    fun next(bridge: String = ""): InterviewRun {
        if (isOver) return this
        val following = plan.topics.getOrNull(topic + 1)
            ?: return copy(isOver = true, lines = if (bridge.isBlank()) lines else lines + InterviewLine(false, bridge, topic))
        val text = listOf(bridge, following.question).filter { it.isNotBlank() }.joinToString(" ")
        return copy(lines = lines + InterviewLine(false, text, topic + 1), topic = topic + 1, followUps = 0)
    }

    companion object {
        const val MAX_FOLLOW_UPS = 2
        fun start(plan: InterviewPlan) =
            InterviewRun(plan, listOf(InterviewLine(false, plan.opening + "\n\n" + plan.topics.first().question, 0)))
    }
}

/** Assessment of one topic: 0 no answer, 1 wrong, 2 basics, 3 good, 4 strong. [quote] are the candidate's own words or empty. */
data class InterviewMark(val topic: Int, val score: Int, val quote: String, val good: String, val missing: String, val better: String)

data class InterviewFeedback(val marks: List<InterviewMark>, val summary: String, val advice: List<String>) {
    /** Skipped topics count as zero, so that skipping is never better than trying. */
    fun percent(topics: Int): Int = if (topics == 0) 0 else marks.sumOf { it.score } * 100 / (topics * MAX_SCORE)

    fun xp(level: Int): Int = marks.sumOf { it.score } * 5 * (1 + level.coerceIn(1, 3)) / 2

    companion object {
        const val MAX_SCORE = 4
    }
}

object InterviewGuard {
    fun problems(plan: InterviewPlan): List<String> = buildList {
        if (plan.opening.isBlank()) add("opening is empty")
        if (plan.topics.size !in InterviewPlan.SIZE) add("needs ${InterviewPlan.SIZE.first}-${InterviewPlan.SIZE.last} topics")
        plan.topics.forEachIndexed { i, t ->
            if (t.title.isBlank()) add("topic ${i + 1} has no title")
            if (t.question.length < 15) add("topic ${i + 1} has no full question")
            if (t.expects.size < 2) add("topic ${i + 1} needs at least 2 expected points")
        }
        if (plan.topics.map { it.title.trim().lowercase() }.distinct().size != plan.topics.size) add("topics repeat")
    }

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A quote stays only if the candidate really said it. */
    fun quote(quote: String, said: List<String>): String {
        val q = squash(quote)
        return if (q.length >= 3 && said.any { q in squash(it) }) quote.trim().trim('"', '«', '»', '“', '”') else ""
    }
}

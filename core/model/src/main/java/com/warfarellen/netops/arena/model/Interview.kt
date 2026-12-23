package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/** A ready answer: its score and why. A middling one is followed by one more question with its own answers. */
data class InterviewAnswer(val score: Int, val text: String, val comment: String, val followUp: String = "", val next: List<InterviewAnswer> = emptyList())

/** One subject of the interview: the main question and what a good answer contains (hidden until the end). */
data class InterviewTopic(val title: String, val question: String, val expects: List<String>, val answers: List<InterviewAnswer> = emptyList())

data class InterviewPlan(val interviewer: String, val company: String, val position: String, val opening: String, val topics: List<InterviewTopic>,
    val id: String = "", val track: InterviewTrack = InterviewTrack.GENERAL, val level: Int = 1
) {
    /** Can be held without a model, by choosing answers. */
    val hasAnswers: Boolean get() = topics.isNotEmpty() && topics.all { it.answers.isNotEmpty() }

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

/** Answers chosen by the player: the last one of every topic decides its score. */
data class InterviewChoices(val picked: Map<Int, List<InterviewAnswer>> = emptyMap()) {
    /** Answers to choose from now. */
    fun options(run: InterviewRun): List<InterviewAnswer> = picked[run.topic]?.lastOrNull()?.next ?: run.plan.topics[run.topic].answers

    fun pick(run: InterviewRun, answer: InterviewAnswer): Pair<InterviewChoices, InterviewRun> {
        if (run.isOver || answer !in options(run)) return this to run
        val said = run.say(answer.text)
        return InterviewChoices(picked + (run.topic to picked[run.topic].orEmpty() + answer)) to said.reply(answer.followUp, answer.followUp.isNotBlank())
    }

    fun marks(plan: InterviewPlan): List<InterviewMark> = picked.toSortedMap().map { (i, said) ->
        val last = said.last()
        val best = plan.topics[i].answers.maxBy { it.score }
        InterviewMark(
            i, last.score, said.joinToString(" … ") { it.text }, if (last.score >= 3) last.comment else "", if (last.score < 3) last.comment else "",
            if (last.score == InterviewFeedback.MAX_SCORE) "" else best.text
        )
    }
}

/** Interviews written by a model are kept in the player's list. */
object InterviewCodec {
    fun encodeAll(plans: List<InterviewPlan>): String = JSONArray(plans.map { p ->
        JSONObject().put("id", p.id).put("track", p.track.name).put("level", p.level).put("interviewer", p.interviewer).put("company", p.company).put("position", p.position).put("opening", p.opening)
            .put("topics", JSONArray(p.topics.map { JSONObject().put("title", it.title).put("question", it.question).put("expects", JSONArray(it.expects)) }))
    }).toString()

    /** Entries that cannot be held are skipped. */
    fun decodeAll(raw: String): List<InterviewPlan> {
        val all = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until all.length()).mapNotNull { i ->
            runCatching {
                val o = all.getJSONObject(i)
                val topics = o.getJSONArray("topics")
                InterviewPlan(
                    o.getString("interviewer"), o.getString("company"), o.getString("position"), o.getString("opening"),
                    (0 until topics.length()).map { topics.getJSONObject(it) }.map { t ->
                        val expects = t.getJSONArray("expects")
                        InterviewTopic(t.getString("title"), t.getString("question"), (0 until expects.length()).map(expects::getString))
                    },
                    o.getString("id"), InterviewTrack.valueOf(o.getString("track")), o.getInt("level")
                )
            }.getOrNull()?.takeIf { it.id.isNotBlank() && InterviewGuard.problems(it).isEmpty() }
        }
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

package com.warfarellen.netops.arena.engine.quiz

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicProgressRecord
import com.warfarellen.netops.arena.model.TopicSkill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SkillMapTest {
    private fun topic(id: String, health: TopicHealth = TopicHealth.STRONG, title: String = id, custom: Boolean = false, category: String = "ROUTING_L3") = TopicMasteryState(
        TopicNode(id, NetworkDomain.ROUTING_L3, category, categoryTitle = "Раздел", tier = 1, titleRu = title, shortLabel = id, descriptionRu = "", isCustom = custom),
        8, 0, 0, 0, 0, health, true
    )

    private fun line(skill: Skill, topics: List<TopicMasteryState>, vararg ratings: Pair<String, Double>, answered: Int = 10, evidence: List<Evidence> = emptyList()) =
        SkillMap.build(topics, ratings.associate { (id, r) -> id to TopicSkill(id, r, answered, answered) }, emptyList(), emptyMap(), evidence).first { it.skill == skill }

    private fun task(id: String, difficulty: Int = 2, cli: String? = "output") = ChallengeQuestion(
        id = id, domain = NetworkDomain.ROUTING_L3, topicId = "t1", modeTag = GameMode.INCIDENT_LAB, difficulty = difficulty,
        challengeType = ChallengeType.EXACT_INPUT, title = id, scenario = "s", cliOutput = cli, expectedAnswers = listOf("a"), postMortem = "", standardRef = ""
    )

    private fun diagnostics(questions: List<ChallengeQuestion>, progress: List<TopicProgressRecord>) =
        SkillMap.build(listOf(topic("t1")), emptyMap(), questions, progress.associateBy { it.questionId }, emptyList()).first { it.skill == Skill.DIAGNOSTICS }

    @Test
    fun `an untouched built-in topic lowers the level and new material does not`() {
        val known = topic("t1")
        assertEquals(EngineerLevel.SENIOR, line(Skill.ROUTING, listOf(known), "t1" to 1320.0).level)
        val withGap = line(Skill.ROUTING, listOf(known, topic("t2", TopicHealth.UNEXPLORED)), "t1" to 1320.0)
        assertEquals(1160.0, withGap.rating, 0.01)
        assertEquals(listOf(SkillGap.Reason.UNTOUCHED), withGap.gaps.map { it.reason })
        val withAiTopic = line(Skill.ROUTING, listOf(known, topic("ai", TopicHealth.UNEXPLORED, "Основы BGP", custom = true)), "t1" to 1320.0)
        assertEquals(1320.0, withAiTopic.rating, 0.01)
        assertEquals(1, withAiTopic.topics)
    }

    @Test
    fun `a few answers give no level`() {
        val line = line(Skill.ROUTING, listOf(topic("t1")), "t1" to 1320.0, answered = SkillMap.MIN_ANSWERS - 1)
        assertFalse(line.isMeasured)
        assertTrue(line.segments.all { it == 0f })
    }

    @Test
    fun `mistakes come first among the gaps`() {
        val topics = listOf(topic("new", TopicHealth.UNEXPLORED), topic("due", TopicHealth.REVIEW_DUE), topic("low"), topic("bad", TopicHealth.WEAK))
        val gaps = line(Skill.ROUTING, topics, "due" to 1400.0, "low" to 1050.0, "bad" to 1300.0).gaps
        assertEquals(listOf("bad", "low", "due", "new"), gaps.map { it.topicId })
    }

    @Test
    fun `proofs of the modes do not change the measured level`() {
        val proof = Evidence("e", Evidence.Mode.LIE, setOf(Skill.ROUTING), "t", "f", 4, 1)
        val line = line(Skill.ROUTING, listOf(topic("t1")), "t1" to 1100.0, evidence = listOf(proof))
        assertEquals(1100.0, line.rating, 0.01)
        assertEquals(1, line.state.proofs.size)
    }

    @Test
    fun `segments fill one after another`() {
        val line = line(Skill.ROUTING, listOf(topic("t1")), "t1" to 1225.0)
        assertEquals(listOf(1f, 0.5f, 0f, 0f), line.segments)
    }

    @Test
    fun `an added topic is recognised by its words`() {
        assertEquals(setOf(Skill.SERVICES), SkillMap.skillsOf(topic("a", title = "Как работает DNS", custom = true, category = "cat_1")))
        assertEquals(emptySet<Skill>(), SkillMap.skillsOf(topic("a", title = "Кулинария", custom = true, category = "cat_1")))
    }

    @Test
    fun `diagnostics are measured by tasks with an output`() {
        val tasks = (1..10).map { task("q$it") }
        val clean = diagnostics(tasks + task("plain", cli = null), (tasks.map { it.id } + "plain").map { TopicProgressRecord(it, 1, 1, true, 0) })
        val corrected = diagnostics(tasks, tasks.map { TopicProgressRecord(it.id, 2, 1, true, 0) })
        val failed = diagnostics(tasks, tasks.map { TopicProgressRecord(it.id, 1, 0, false, 0) })
        assertEquals(10, clean.answered)
        assertTrue(clean.rating > corrected.rating && corrected.rating > failed.rating)
        assertEquals(listOf("t1"), failed.gaps.map { it.topicId })
    }
}

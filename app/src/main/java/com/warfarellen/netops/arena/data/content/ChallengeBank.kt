package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain

object ChallengeBank {

    val allQuestions: List<ChallengeQuestion> by lazy {
        BuiltInContent.questions + TopologyChallengeBank.topologyQuestions
    }

    fun questionsByDomain(domain: NetworkDomain): List<ChallengeQuestion> =
        allQuestions.filter { it.domain == domain }

    fun questionsByTopic(topicId: String): List<ChallengeQuestion> =
        allQuestions.filter { it.topicId == topicId }

    fun questionsForMode(mode: GameMode): List<ChallengeQuestion> {
        return when (mode) {
            GameMode.HARDCORE_LAB -> allQuestions.filter { it.difficulty == 3 }
            GameMode.INCIDENT_LAB -> allQuestions.filter {
                it.modeTag == GameMode.INCIDENT_LAB || it.cliOutput != null
            }
            GameMode.PACKET_PATH -> allQuestions.filter {
                it.modeTag == GameMode.PACKET_PATH || it.topologyHops.isNotEmpty()
            }
            GameMode.TOPOLOGY_LAB -> allQuestions.filter {
                it.challengeType == ChallengeType.TOPOLOGY_BUILD
            }
            GameMode.PROTOCOL_BLITZ -> allQuestions.filter { it.modeTag == GameMode.PROTOCOL_BLITZ }
            else -> allQuestions
        }
    }
}

package com.warfarellen.netops.arena.engine.anatomy

import com.warfarellen.netops.arena.model.PacketDissectChallenge

/**
 * Modular contract for packet header dissection checks and lab XP calculation.
 */
interface PacketDissectEngineContract {
    fun evaluateTapField(challenge: PacketDissectChallenge, selectedFieldId: String?): Boolean
    fun evaluateDecodeHex(challenge: PacketDissectChallenge, rawInput: String): Boolean
    fun evaluateFlipBits(challenge: PacketDissectChallenge, bitMaskState: Int): Boolean
    fun toggleBitMask(currentMask: Int, bitPositionFromLsb: Int): Int
    fun formatBitMaskHex(bitMask: Int): String
    fun calculateRoundXp(correctCount: Int): Int
}

class ModularPacketDissectEngine : PacketDissectEngineContract {

    private val whitespace = Regex("\\s+")

    override fun evaluateTapField(
        challenge: PacketDissectChallenge,
        selectedFieldId: String?
    ): Boolean {
        val target = challenge.targetFieldId ?: return false
        return selectedFieldId == target
    }

    override fun evaluateDecodeHex(
        challenge: PacketDissectChallenge,
        rawInput: String
    ): Boolean {
        val normalized = rawInput.trim().lowercase().replace(whitespace, " ")
        if (normalized.isBlank()) return false
        return challenge.expectedAnswers.any {
            it.trim().lowercase().replace(whitespace, " ") == normalized
        }
    }

    override fun evaluateFlipBits(
        challenge: PacketDissectChallenge,
        bitMaskState: Int
    ): Boolean = bitMaskState == challenge.targetBitMask

    override fun toggleBitMask(currentMask: Int, bitPositionFromLsb: Int): Int {
        if (bitPositionFromLsb !in 0..7) return currentMask
        return currentMask xor (1 shl bitPositionFromLsb)
    }

    override fun formatBitMaskHex(bitMask: Int): String =
        "0x" + (bitMask and 0xFF).toString(16).uppercase().padStart(2, '0')

    /**
     * Strict Zero-Points Rule: 0 solved tasks -> 0 XP.
     */
    override fun calculateRoundXp(correctCount: Int): Int =
        if (correctCount <= 0) 0 else (correctCount * 35 + 20).coerceAtLeast(20)
}

package com.warfarellen.netops.arena.model

/** A finished talk as marks from a closed list. The marks come from a model, their weight does not. */
data class Talk(val marks: List<Mark>, val promise: Pair<PromiseKind, String>? = null, val isSecretTold: Boolean = false) {
    enum class Mark(val trust: Int, val stress: Int, val meaning: String) {
        LISTENED(4, -4, "reacted to what the person said: repeated it, took it into account"),
        ASKED(3, -3, "asked an open question about the person's own situation or opinion"),
        FACT(2, 0, "named a concrete fact, number or example instead of a general judgement"),
        CREDITED(4, -3, "recognised a concrete merit of the person"),
        DEADLINE(3, 0, "agreed who does what and by when"),
        PROMISED(2, -2, "promised the person something concrete"),
        ADMITTED(4, -2, "admitted an own mistake or an own part in the problem"),
        BLAMED(-7, 8, "blamed the person instead of discussing what happened"),
        THREATENED(-10, 12, "threatened or put pressure"),
        DISMISSED(-6, 6, "brushed aside a worry or a question of the person")
    }

    /** What can be promised; the rules of the game know what it costs. */
    enum class PromiseKind(val meaning: String) {
        TRAINING("a course, teaching"),
        MONEY("a raise, a bonus, a payment"),
        EQUIPMENT("a device, software, a spare part"),
        REST("time off, fewer duties, no night calls"),
        HELP("the player will do or fix something personally"),
        ANSWER("the player will find out and come back with an answer")
    }

    /** What the talk does to the mood of the person. */
    val mood: Int get() = marks.sumOf { it.trust - it.stress / 2 }.coerceIn(-MAX_TRUST, MAX_TRUST)

    companion object {
        const val MAX_TRUST = 14
        const val MAX_LINES = 6
    }
}

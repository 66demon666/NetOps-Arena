package com.warfarellen.netops.arena.engine.career

/** Something the player has promised in a talk; [eventId] is the event that asks for it. */
data class Promise(val who: String, val text: String, val eventId: String, val due: Long)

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

    /** What keeping a promise costs. */
    enum class PromiseKind(val hours: Int, val money: Int, val meaning: String) {
        TRAINING(1, 12, "a course, teaching"),
        MONEY(0, 20, "a raise, a bonus, a payment"),
        EQUIPMENT(0, 25, "a device, software, a spare part"),
        REST(3, 0, "time off, fewer duties, no night calls"),
        HELP(3, 0, "the player will do or fix something personally"),
        ANSWER(1, 0, "the player will find out and come back with an answer")
    }

    companion object {
        val KINDS = setOf(EntityKind.STAFF, EntityKind.BOSS, EntityKind.CLIENT, EntityKind.SUPPLIER)
        const val MAX_TRUST = 14
        const val MAX_LINES = 6
    }
}

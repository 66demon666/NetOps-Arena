package com.warfarellen.netops.arena.model

import kotlin.math.max

/** Who calls the support. [patience] is how many useless turns they stand, [atOnce] how many instructions they can follow in one message. */
enum class ClientKind(val patience: Int, val atOnce: Int, val prompt: String) {
    GRANNY(
        6, 1, "an elderly person who is afraid to break something. Knows no computer words at all, not even router, cable modem, browser, settings or restart unless they were explained: calls things by their look (\"the little box with lights\"). " +
            "Does something only when told in everyday words where to look and what to press. Wanders off into small stories, is grateful for patience"
    ),
    ORDINARY(
        5, 2, "an ordinary user. Knows router, Wi-Fi, browser, settings and restart, but no networking terms such as DHCP, gateway or DNS. In a hurry, often blames the provider"
    ),
    ADVANCED(
        4, 4, "a confident power user or an engineer from another field. Knows the terms, has already tried the obvious and says so, insists on their own wrong diagnosis, is annoyed by scripted questions and by being talked down to, respects precise arguments"
    )
}

/** Something the player can have the client look at: [say] is the player's ready line, [sees] the client's answer, [fact] what it means for the ticket. */
data class TicketCheck(val fact: String, val say: String, val sees: String, val isKey: Boolean)

/** A wording this client does not follow, and what they say to it. */
data class Unclear(val say: String, val reaction: String)

/** Something the client can do. [act] is its short name, [result] what the client reports afterwards. */
data class TicketStep(val act: String, val say: String, val result: String, val unclear: Unclear? = null)

/** A tempting instruction that makes things worse until [undo] is done. */
data class TicketTrap(val act: String, val say: String, val result: String, val undo: TicketStep)

/** The problem of a client. The code keeps what is broken and what has been done; [steps] work only in their order. */
data class Ticket(val kind: ClientKind, val cause: String, val checks: List<TicketCheck>, val steps: List<TicketStep>, val traps: List<TicketTrap>)

/** An instruction of the player, by the number of a step or a trap. */
data class TicketAct(val kind: Kind, val index: Int) {
    enum class Kind { STEP, TRAP, UNDO }
}

/** What one message of the player was, as the model or the ready line says. [unclear] are the player's words the client did not understand. */
data class TicketTurn(
    val checks: List<Int> = emptyList(), val acts: List<TicketAct> = emptyList(), val unclear: String = "", val isRude: Boolean = false,
    /** Kind words, or a sensible question the ticket does not know: no progress, but no loss either. */
    val isHarmless: Boolean = false
)

/** What a message has changed; shown under the client's answer. */
data class TicketNote(val kind: Kind, val text: String = "") {
    enum class Kind(val cost: Int) { FOUND(0), DONE(0), UNDERSTOOD(0), FIXED(0), BROKE(2), EARLY(1), UNCLEAR(1), TOO_MUCH(1), OBVIOUS(1), NOTHING(1), RUDE(2), LEFT(0) }
}

data class TicketState(
    val patience: Int, val seen: Set<Int> = emptySet(), val done: Int = 0, val broken: Set<Int> = emptySet(), val undone: Set<Int> = emptySet(),
    /** Unclear wordings already tried in a talk by choice. */
    val tried: Set<Int> = emptySet(), val harmless: Int = 0
) {
    fun isFixed(t: Ticket) = done == t.steps.size && undone.containsAll(broken)
    fun toUndo(): Set<Int> = broken - undone

    /** The state after a message, what has changed, and whether the client understood new [ideas] of the explanation from it. */
    fun after(t: Ticket, turn: TicketTurn, ideas: List<String> = emptyList()): Pair<TicketState, List<TicketNote>> {
        val notes = mutableListOf<TicketNote>()
        var s = this
        val new = turn.checks.distinct().filter { it in t.checks.indices && it !in seen }
        new.forEach { notes += TicketNote(TicketNote.Kind.FOUND, t.checks[it].fact) }
        s = s.copy(seen = seen + new)
        ideas.forEach { notes += TicketNote(TicketNote.Kind.UNDERSTOOD, it) }
        val acts = turn.acts.distinct()
        for (a in acts.take(t.kind.atOnce)) when (a.kind) {
            TicketAct.Kind.STEP -> if (a.index == s.done && a.index in t.steps.indices) {
                s = s.copy(done = s.done + 1)
                notes += TicketNote(TicketNote.Kind.DONE, t.steps[a.index].act)
            } else if (a.index > s.done && a.index in t.steps.indices) notes += TicketNote(TicketNote.Kind.EARLY, t.steps[a.index].act)
            TicketAct.Kind.TRAP -> if (a.index in t.traps.indices && a.index !in s.toUndo()) {
                s = s.copy(broken = s.broken + a.index, undone = s.undone - a.index)
                notes += TicketNote(TicketNote.Kind.BROKE, t.traps[a.index].act)
            }
            TicketAct.Kind.UNDO -> if (a.index in s.toUndo()) {
                s = s.copy(undone = s.undone + a.index)
                notes += TicketNote(TicketNote.Kind.DONE, t.traps[a.index].undo.act)
            }
        }
        if (acts.size > t.kind.atOnce) notes += TicketNote(TicketNote.Kind.TOO_MUCH)
        if (turn.unclear.isNotBlank()) notes += TicketNote(TicketNote.Kind.UNCLEAR, turn.unclear)
        if (turn.isRude) notes += TicketNote(TicketNote.Kind.RUDE)
        // Somebody who knows the subject has checked the obvious before calling.
        if (t.kind == ClientKind.ADVANCED && new.isNotEmpty() && new.none { t.checks[it].isKey } && notes.all { it.kind == TicketNote.Kind.FOUND }) notes += TicketNote(TicketNote.Kind.OBVIOUS)
        if (notes.isEmpty()) if (turn.isHarmless && harmless < MAX_HARMLESS) s = s.copy(harmless = harmless + 1) else notes += TicketNote(TicketNote.Kind.NOTHING)
        s = s.copy(patience = max(0, patience - notes.sumOf { it.kind.cost }.coerceAtMost(MAX_LOSS)))
        if (s.isFixed(t)) notes += TicketNote(TicketNote.Kind.FIXED)
        else if (s.patience == 0) notes += TicketNote(TicketNote.Kind.LEFT)
        return s to notes
    }

    /** Share of the work on the ticket itself in percent: fixing 50, finding out why 15, the client's calm 15. The rest of 100 is the explanation. */
    fun percent(t: Ticket): Int {
        val keys = t.checks.indices.filter { t.checks[it].isKey }
        val found = if (keys.isEmpty()) FOUND else FOUND * keys.count { it in seen } / keys.size
        return found + if (isFixed(t)) FIXED + CALM * patience / t.kind.patience else 0
    }

    companion object {
        const val FIXED = 50
        const val FOUND = 15
        const val CALM = 15
        const val EXPLAINED = 100 - FIXED - FOUND - CALM
        private const val MAX_LOSS = 2
        private const val MAX_HARMLESS = 3
    }
}

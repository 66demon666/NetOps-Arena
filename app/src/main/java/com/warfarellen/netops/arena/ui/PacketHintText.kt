package com.warfarellen.netops.arena.ui

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.PacketHint
import com.warfarellen.netops.arena.ui.text.AppText

/** Words for the hints of the packet builder. */
object PacketHintText {
    fun of(hint: PacketHint): String = when (hint) {
        is PacketHint.Foreign -> AppText.get(R.string.packet_hint_foreign, hint.layer)
        is PacketHint.Misplaced -> withRole(AppText.get(R.string.packet_hint_misplaced, hint.layer), hint.role)
        is PacketHint.Missing -> withRole(AppText.get(AppText.pluralId(hint.count, R.string.packet_hint_missing_one, R.string.packet_hint_missing_few, R.string.packet_hint_missing_many), hint.count), hint.role)
        is PacketHint.NotSet -> withSource(AppText.get(R.string.packet_hint_not_set, hint.field), hint.isInBrief)
        is PacketHint.LeftUsual -> withSource(AppText.get(R.string.packet_hint_usual, hint.field, hint.value), hint.isInBrief)
        is PacketHint.Wrong -> withSource(AppText.get(R.string.packet_hint_wrong, hint.field, hint.value), hint.isInBrief)
        is PacketHint.Needless -> AppText.get(R.string.packet_hint_needless, hint.field, hint.value)
        PacketHint.NoMistakes -> AppText.get(R.string.packet_hint_no_mistakes)
    }

    private fun withRole(text: String, role: String) = if (role.isBlank()) text else text + " " + AppText.get(R.string.packet_hint_role, role)

    private fun withSource(text: String, isInBrief: Boolean) =
        text + " " + AppText.get(if (isInBrief) R.string.packet_hint_in_brief else R.string.packet_hint_by_meaning)
}

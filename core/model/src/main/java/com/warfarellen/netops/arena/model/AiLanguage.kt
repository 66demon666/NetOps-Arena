package com.warfarellen.netops.arena.model

import java.util.Locale

/**
 * Prompts are written once, in English. The language the player READS is a separate parameter: every prompt
 * ends with [directive], built from the current app locale, so the same prompts serve any UI language.
 */
object AiLanguage {

    /** English name of the language of [locale] ("Russian", "German", "Japanese"…). */
    fun nameOf(locale: Locale): String =
        locale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }

    fun current(): String = nameOf(Locale.getDefault())

    /**
     * Instruction appended to every prompt that produces text for the player.
     * Machine-readable parts (JSON keys, enum values, ids) and technical artefacts stay in English.
     */
    fun directive(language: String = current()): String =
        "Output language: write every human-readable text (titles, scenarios, explanations, post-mortems, hints, chat replies) in $language. " +
            "Keep JSON keys, enum values, ids, CLI commands, command output, protocol and vendor terms exactly as used in real life (English)."
}

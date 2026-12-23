package com.warfarellen.netops.arena.model

import java.util.Locale

/**
 * Prompts are written once, in English. The language the player READS is a separate parameter, taken from the current
 * app locale, so the same prompts serve any UI language. The rule itself is the prompt OUTPUT_LANGUAGE.
 */
object AiLanguage {

    /** English name of the language of [locale] ("Russian", "German", "Japanese"…). */
    fun nameOf(locale: Locale): String =
        locale.getDisplayLanguage(Locale.ENGLISH).ifBlank { "English" }

    fun current(): String = nameOf(Locale.getDefault())
}

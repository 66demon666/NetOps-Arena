package com.warfarellen.netops.arena.model

import java.util.Locale

/**
 * The language of the app's own texts: screens, built-in lessons and tasks, game modes. Built-in content is read once
 * and kept in memory, so the language is set before anything else and stays the same until the process ends.
 */
enum class AppLanguage(val tag: String, val locale: Locale) {
    RU("ru", Locale("ru", "RU")),
    EN("en", Locale.ENGLISH);

    /** The folder of resources with texts in this language: Russian ones keep the plain name. */
    fun dir(name: String): String = if (this == RU) name else "$name-$tag"

    companion object {
        @Volatile
        var current: AppLanguage = ofTag(Locale.getDefault().language)
            private set

        /** Called by the application at its start with the tag of the string resources the system has picked. */
        fun start(tag: String) {
            current = ofTag(tag)
        }

        fun ofTag(tag: String): AppLanguage = entries.firstOrNull { it.tag == tag } ?: EN
    }
}

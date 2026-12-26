package com.warfarellen.netops.arena.model

import android.content.Context
import android.content.res.Resources
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import com.warfarellen.netops.arena.core.model.R

/**
 * Access to string resources outside composition: ViewModels, engines, built-in content. Composables use
 * stringResource(); everything else uses AppText. No text for people is written in the code itself: it goes to
 * `values` (English) and `values-ru` of the module. Initialised by [TextApplication] before anything else runs.
 */
object AppText {
    @Volatile
    private var resources: Resources? = null

    fun init(context: Context) {
        if (resources != null) return
        // The language comes from the resources too, so that files with lessons are always in the language of the screens.
        AppLanguage.start(context.getString(R.string.language_tag))
        resources = context.resources
    }

    fun get(@StringRes id: Int, vararg args: Any?): String {
        val res = resources ?: error("AppText.init(context) was not called")
        return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
    }

    fun array(@ArrayRes id: Int): List<String> = checkNotNull(resources) { "AppText.init(context) was not called" }.getStringArray(id).toList()

    /**
     * Picks the form for [n]: 1 задача, 2 задачи, 5 задач; in English only "one" and the rest differ.
     */
    @StringRes
    fun pluralId(n: Int, @StringRes one: Int, @StringRes few: Int, @StringRes many: Int): Int = when {
        AppLanguage.current == AppLanguage.EN -> if (n == 1) one else many
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
}

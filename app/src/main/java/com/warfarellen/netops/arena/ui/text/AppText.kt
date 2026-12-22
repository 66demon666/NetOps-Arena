package com.warfarellen.netops.arena.ui.text

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * Access to string resources outside composition (ViewModel messages, click handlers, planners).
 * Composables use stringResource(); everything else uses AppText. Initialised from the Activity /
 * app root (and in tests) with the application context.
 */
object AppText {
    @Volatile
    private var resources: Resources? = null

    fun init(context: Context) {
        if (resources == null) resources = context.applicationContext.resources
    }

    fun get(@StringRes id: Int, vararg args: Any?): String {
        val res = resources ?: error("AppText.init(context) was not called")
        return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
    }

    /**
     * Picks the Russian form for [n]: 1 задача, 2 задачи, 5 задач. Not an Android plural, because those follow
     * the phone's language while the texts are always Russian.
     */
    @StringRes
    fun pluralId(n: Int, @StringRes one: Int, @StringRes few: Int, @StringRes many: Int): Int = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
}

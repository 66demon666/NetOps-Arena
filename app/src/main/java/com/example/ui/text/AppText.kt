package com.example.ui.text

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
}

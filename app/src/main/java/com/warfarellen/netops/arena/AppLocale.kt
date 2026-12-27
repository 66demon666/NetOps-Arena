package com.warfarellen.netops.arena

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.warfarellen.netops.arena.model.AppLanguage
import java.util.Locale

/**
 * The language chosen in the app, null when it follows the phone. Since Android 13 the system keeps the choice (it is
 * also in the phone's settings of the app); before that the app keeps it and puts it on every context itself.
 */
object AppLocale {
    private const val PREFS = "app_language"
    private const val TAG = "tag"
    private val isKeptBySystem = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun chosen(context: Context): AppLanguage? {
        val tag = if (isKeptBySystem) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language
        } else prefs(context).getString(TAG, null)
        return tag?.let(AppLanguage::ofTag)
    }

    /** The new language works from the next start of the process: see [AppLanguage]. */
    fun choose(context: Context, language: AppLanguage?) {
        if (isKeptBySystem) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                language?.let { LocaleList.forLanguageTags(it.tag) } ?: LocaleList.getEmptyLocaleList()
        } else {
            // commit, because the process ends right after it.
            prefs(context).edit().putString(TAG, language?.tag).commit()
        }
        restartApp(context)
    }

    /** [base] with the chosen language; for attachBaseContext of everything that shows text. */
    fun wrap(base: Context): Context {
        if (isKeptBySystem) return base
        val locale = prefs(base).getString(TAG, null)?.let { AppLanguage.ofTag(it).locale } ?: return base
        Locale.setDefault(locale)
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
    }

    /** Whether the phone's language has changed while the process lives. */
    fun isOutdated(context: Context): Boolean = AppLanguage.ofTag(context.getString(com.warfarellen.netops.arena.core.model.R.string.language_tag)) != AppLanguage.current

    // Not the application context: this runs while the application is being attached.
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** A fresh process is the simplest way to drop everything the app remembers from the old data or the old language. */
fun restartApp(context: Context) {
    val component = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)?.component)
    context.startActivity(Intent.makeRestartActivityTask(component))
    Runtime.getRuntime().exit(0)
}

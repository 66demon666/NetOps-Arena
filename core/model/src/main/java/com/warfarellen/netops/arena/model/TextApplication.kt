package com.warfarellen.netops.arena.model

import android.app.Application
import android.content.Context

/** An application whose texts are ready before anything else runs. Tests of the engines use it as it is. */
open class TextApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(localized(base))
        AppText.init(this)
    }

    /** [base] with the language chosen in the app, if it differs from the language of the phone. */
    protected open fun localized(base: Context): Context = base
}

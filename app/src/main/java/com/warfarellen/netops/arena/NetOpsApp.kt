package com.warfarellen.netops.arena

import android.content.Context
import com.warfarellen.netops.arena.model.TextApplication

class NetOpsApp : TextApplication() {
    override fun localized(base: Context): Context = AppLocale.wrap(base)
}

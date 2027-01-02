package com.warfarellen.netops.arena.ui.provider

import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.World

/** Does what the guide asks for. */
internal fun doStep(w: World, s: Step): Turn = when {
    s.peer != null -> Provider.sign(w, null, s.peer, w.places.first().id)
    s.isCase -> Provider.addDevice(w, w.places.first().id, Chassis.SMALL)
    else -> Provider.join(w, s.from!!, s.to!!)
}

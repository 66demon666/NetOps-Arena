package com.warfarellen.netops.arena.ui.game

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.core.Part

internal enum class Tab { LOGIC, PHYSICS, COMPANY }

/** One thing the player has chosen. It stays chosen on every tab. */
internal data class Pick(val kind: Kind, val id: Int) { enum class Kind { DEVICE, BLOCK, LINE, CABLE, BUILDING, ROOM, ITEM, ZONE } }

/** A page of the tab "Company"; [id] is the event, the order or the person it is about. */
internal data class Page(val kind: Kind, val id: Int = 0) { enum class Kind { HOME, EVENT, ORDERS, ORDER, PEOPLE, WORKER, TALK, LAB, EXAM, MONEY, CLIENTS, LOG, BENCH, DAY, SETTINGS } }

/** What lies over the lower part of the screen. */
internal sealed interface Sheet {
    /** What can be put into a device, and operators. */ data class Blocks(val device: Int?) : Sheet
    data object Shop : Sheet
    /** A cable that has been pulled: what it costs and where it goes. */ data class Cable(val a: Int, val b: Int) : Sheet
    /** Where a cable from this block can go: the same by touches. */ data class Plug(val from: Int) : Sheet
    data object Solve : Sheet
    data object Who : Sheet
    data class Step(val isOpen: Boolean = true) : Sheet
}

/** Where the player is in the game and what they hold. */
@Stable
internal class Desk(tab: Tab = Tab.LOGIC, pick: Pick? = null, building: Int? = null, room: Int? = null, page: Page = Page(Page.Kind.HOME)) {
    var tab by mutableStateOf(tab)
    var pick by mutableStateOf(pick)
    /** The building and the room the tab "Physics" shows; null is the city. */
    var building by mutableStateOf(building)
    var room by mutableStateOf(room)
    var page by mutableStateOf(page)
    var sheet by mutableStateOf<Sheet?>(null)
    /** The canvas has to show this as soon as it can. */
    var toShow by mutableStateOf<Pick?>(null)

    fun openRoom(g: Game, room: Int) { this.room = room; building = g.plant.room(room)?.building; tab = Tab.PHYSICS }
    fun go(kind: Page.Kind, id: Int = 0) { page = Page(kind, id); tab = Tab.COMPANY; sheet = null }
    fun showOnCanvas(p: Pick) { tab = Tab.LOGIC; pick = p; toShow = p; sheet = null }

    /** The chosen thing stays chosen, but every tab knows it under its own name. */
    fun turnTo(t: Tab, g: Game) {
        if (t == tab) { if (t == Tab.COMPANY) page = Page(Page.Kind.HOME); if (t == Tab.PHYSICS) { room = null; building = null }; return }
        val p = pick
        when (t) {
            Tab.PHYSICS -> {
                val block = if (p?.kind == Pick.Kind.BLOCK) g.scheme.block(p.id) else null
                val item = when { p?.kind == Pick.Kind.DEVICE -> g.plant.ofDevice(p.id); block?.device != null -> g.plant.ofDevice(block.device!!); block != null && (block.part == Part.CACHE || block.part == Part.ANALYZER) -> g.plant.ofDevice(block.id); else -> null }
                val home = block?.takeIf { it.part == Part.HOME }?.ref ?: block?.let { g.peering.deal(it.id)?.building }
                if (item?.room != null) { openRoom(g, item.room!!); pick = Pick(Pick.Kind.ITEM, item.id) } else if (home != null) { building = home; room = null; pick = Pick(Pick.Kind.BUILDING, home) }
            }
            Tab.LOGIC -> {
                val item = if (p?.kind == Pick.Kind.ITEM) g.plant.item(p.id) else null
                val device = item?.device
                if (device != null) pick = if (g.scheme.device(device) != null) Pick(Pick.Kind.DEVICE, device) else Pick(Pick.Kind.BLOCK, device)
                else if (p?.kind == Pick.Kind.BUILDING) pick = g.scheme.blocks.firstOrNull { it.part == Part.HOME && it.ref == p.id }?.let { Pick(Pick.Kind.BLOCK, it.id) }
                else if (p?.kind in listOf(Pick.Kind.ROOM, Pick.Kind.ITEM, Pick.Kind.ZONE)) pick = null
                toShow = pick
            }
            Tab.COMPANY -> Unit
        }
        sheet = null
        tab = t
    }

    /** One step back; false when there is nowhere to go inside the game. */
    fun back(g: Game?): Boolean {
        when {
            sheet != null -> sheet = null
            tab == Tab.COMPANY && page.kind != Page.Kind.HOME -> page = Page(when (page.kind) { Page.Kind.WORKER -> Page.Kind.PEOPLE; Page.Kind.TALK -> Page.Kind.WORKER; Page.Kind.ORDER -> Page.Kind.ORDERS; Page.Kind.BENCH, Page.Kind.EXAM -> Page.Kind.LAB; else -> Page.Kind.HOME }, if (page.kind == Page.Kind.TALK) page.id else 0)
            tab == Tab.PHYSICS && room != null -> { val b = building; room = null; if (g == null || b == null || g.plant.roomsOf(b).size < 2 && g.city.building(b)?.seats == 0) building = null }
            tab == Tab.PHYSICS && building != null -> building = null
            pick != null -> pick = null
            else -> return false
        }
        return true
    }

    /** What has gone from the game is not chosen any more. */
    fun tidy(g: Game) {
        val s = g.scheme
        val isThere = when (pick?.kind) {
            null -> true; Pick.Kind.DEVICE -> s.device(pick!!.id) != null; Pick.Kind.BLOCK -> s.block(pick!!.id) != null; Pick.Kind.LINE -> s.lines.any { it.id == pick!!.id }; Pick.Kind.CABLE -> s.cables.any { it.id == pick!!.id }
            Pick.Kind.ITEM -> g.plant.item(pick!!.id) != null; else -> true
        }
        if (!isThere) pick = null
        if (room != null && g.plant.room(room) == null) room = null
        if (building != null && g.city.building(building) == null) building = null
    }

    companion object {
        val Saver = listSaver<Desk, Int>(
            { listOf(it.tab.ordinal, it.pick?.kind?.ordinal ?: -1, it.pick?.id ?: 0, it.building ?: -1, it.room ?: -1, it.page.kind.ordinal, it.page.id) },
            { l -> Desk(Tab.entries[l[0]], if (l[1] < 0) null else Pick(Pick.Kind.entries[l[1]], l[2]), l[3].takeIf { it >= 0 }, l[4].takeIf { it >= 0 }, Page(Page.Kind.entries[l[5]], l[6])) }
        )
        /** What a shelf device turns into on the canvas. */
        fun isDevice(g: Game, item: Int) = g.plant.item(item)?.let { Play.model(it.gear) != null } == true
    }
}

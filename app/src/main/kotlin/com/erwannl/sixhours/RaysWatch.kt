package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sixhours.Hint
import sixhours.Thieves
import sixhours.Thing
import sixhours.robbedMost

/** How long the rays stay when nobody touches anything, in seconds. */
private const val STAY = 16f

/** How long the rays of a bed have to be on show before a tap on it means something else, in seconds. */
private const val SEEN = 0.5f

/** Which bed the player is asking about, and for how long. */
class RayWatch(private val game: Game) {
    /** The bed that was asked about, if any. */
    private var asked by mutableStateOf<String?>(null)

    /** The other thing that was tapped, if any: a shed or a fence. Never together with [asked]. */
    private var thing by mutableStateOf<String?>(null)

    /** Whether a tap or a hint asked, and not only a hand that took the bed: its hours are for whoever wants to know them. */
    private var tapped by mutableStateOf(false)

    /** The garden it is in: the next one may have a bed with the same name, that nobody asked about. So may the tour. */
    private var page = 0

    val chosen: Thing? by derivedStateOf {
        thing?.takeIf { game.page == page }?.let { id -> game.garden.things.firstOrNull { it.id == id } }
    }

    /** The bed whose light is on show, if any: of a chosen thing it is the one that loses the most to it. */
    val bed: String? by derivedStateOf {
        asked ?: chosen?.let { one -> game.days[game.season]?.let { robbedMost(one.id, it) }?.first?.id }
    }

    /** The bed whose hours are told in figures, if any. Of all others the plants themselves say how they fare, and one word. */
    val figures: String? by derivedStateOf { asked?.takeIf { tapped && game.page == page } }

    /** Its day as it is now: it changes with every move and every date. Null as soon as the bed is gone. */
    val thieves: Thieves? by derivedStateOf {
        bed?.takeIf { game.page == page && !game.uncounted }?.let { id -> game.days[game.season]?.firstOrNull { it.first.id == id }?.second?.thieves }
    }

    private var idle = 0f
    private var shown = 0f
    private var hour = 0.0

    fun show(id: String) = ask(id, tapped = true)

    /** The player took this bed: its rays are worth watching, and what was asked about it before stays told. */
    fun held(id: String) = ask(id, tapped = figures == id)

    private fun ask(id: String, tapped: Boolean) {
        if (id != bed || page != game.page) shown = 0f
        this.tapped = tapped
        page = game.page
        thing = null
        asked = id
        idle = 0f
    }

    /** For a sign, which is pressed to ask and pressed again to be done. */
    fun toggle(id: String) = if (figures == id) dismiss() else show(id)

    /**
     * A tap on a bed. The first one only asks for its light: whoever wants to know something must not find the
     * garden changed, and pay a move for it. True if this one turns the bed, because its light is on show
     * already or a hint asks for it.
     */
    fun tapTurns(id: String, hint: Hint? = game.hint.takeIf { game.placeShown }): Boolean {
        val again = asked == id && page == game.page && shown >= SEEN
        show(id)
        // Where nothing may be shown yet, there is nothing to ask for first.
        return again || game.uncounted || hint != null && hint.thingId == id && hint.turned != game.garden[id].turned
    }

    /**
     * The same for a shed or a fence: the first tap chooses it and shows what it takes, and one on the chosen thing
     * turns it. What has no other side to turn is put back to rest by the second tap.
     */
    fun tapTurnsThing(id: String, hint: Hint? = game.hint.takeIf { game.placeShown }): Boolean {
        val again = thing == id && page == game.page && shown >= SEEN
        val turns = game.garden[id].turns
        if (again && !turns) dismiss() else choose(id)
        return turns && (again || hint != null && hint.thingId == id && hint.turned != game.garden[id].turned)
    }

    /** Points out a thing that is no bed. */
    fun choose(id: String) {
        if (id != thing || page != game.page) shown = 0f
        page = game.page
        asked = null
        thing = id
        idle = 0f
    }

    fun dismiss() {
        asked = null
        thing = null
    }

    /** The player took [id], which is no bed. What was said about another thing is over; the rays of a bed stay. */
    fun taken(id: String?) = if (id != null && thing != null && thing != id) dismiss() else touch()

    /** The player is busy with the garden: that the shed is moved out of the light is worth watching. */
    fun touch() {
        idle = 0f
    }

    fun tick(seconds: Float) {
        if (asked == null && thing == null) return
        // Taken out of the garden: another one with its name was not asked about.
        if (thieves == null && chosen == null && !game.uncounted) return dismiss()
        shown += seconds
        if (game.placing || game.hour != hour) idle = 0f else idle += seconds
        hour = game.hour
        if (idle > STAY) dismiss()
    }
}

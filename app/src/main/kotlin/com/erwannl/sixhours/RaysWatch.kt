package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sixhours.Hint
import sixhours.Thieves

/** How long the rays stay when nobody touches anything, in seconds. */
private const val STAY = 16f

/** How long the rays of a bed have to be on show before a tap on it means something else, in seconds. */
private const val SEEN = 0.5f

/** Which bed the player is asking about, and for how long. */
class RayWatch(private val game: Game) {
    /** The bed whose light is on show, if any. */
    var bed by mutableStateOf<String?>(null)
        private set

    /** The garden it is in: the next one may have a bed with the same name, that nobody asked about. So may the tour. */
    private var page = 0

    /** Its day as it is now: it changes with every move and every date. Null as soon as the bed is gone. */
    val thieves: Thieves? by derivedStateOf {
        bed?.takeIf { game.page == page }?.let { id -> game.days[game.season]?.firstOrNull { it.first.id == id }?.second?.thieves }
    }

    private var idle = 0f
    private var shown = 0f
    private var hour = 0.0

    fun show(id: String) {
        if (id != bed || page != game.page) shown = 0f
        page = game.page
        bed = id
        idle = 0f
    }

    /** For a sign, which is pressed to ask and pressed again to be done. */
    fun toggle(id: String) = if (bed == id) dismiss() else show(id)

    /**
     * A tap on a bed. The first one only asks for its light: whoever wants to know something must not find the
     * garden changed, and pay a move for it. True if this one turns the bed, because its light is on show
     * already or a hint asks for it.
     */
    fun tapTurns(id: String, hint: Hint? = game.hint): Boolean {
        val again = bed == id && page == game.page && shown >= SEEN
        show(id)
        return again || hint != null && hint.thingId == id && hint.turned != game.garden[id].turned
    }

    fun dismiss() {
        bed = null
    }

    /** The player is busy with the garden: that the shed is moved out of the light is worth watching. */
    fun touch() {
        idle = 0f
    }

    fun tick(seconds: Float) {
        if (bed == null) return
        // Taken out of the garden: another one with its name was not asked about.
        if (thieves == null) return dismiss()
        shown += seconds
        if (game.placing || game.hour != hour) idle = 0f else idle += seconds
        hour = game.hour
        if (idle > STAY) dismiss()
    }
}

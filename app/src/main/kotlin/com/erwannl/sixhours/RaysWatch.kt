package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sixhours.Thieves

/** How long the rays stay when nobody touches anything, in seconds. */
private const val STAY = 16f

/** Which bed the player is asking about, and for how long. */
class RayWatch(private val game: Game) {
    /** The bed whose light is on show, if any. */
    var bed by mutableStateOf<String?>(null)
        private set

    /** The garden it is in: the next one may have a bed with the same name, that nobody asked about. */
    private var level = 0

    /** Its day as it is now: it changes with every move and every date. Null as soon as the bed is gone. */
    val thieves: Thieves? by derivedStateOf {
        bed?.takeIf { game.levelIndex == level }?.let { id -> game.days[game.season]?.firstOrNull { it.first.id == id }?.second?.thieves }
    }

    private var idle = 0f
    private var hour = 0.0

    fun show(id: String) {
        level = game.levelIndex
        bed = id
        idle = 0f
    }

    /** For a sign, which is pressed to ask and pressed again to be done. */
    fun toggle(id: String) = if (bed == id) dismiss() else show(id)

    fun dismiss() {
        bed = null
    }

    /** The player is busy with the garden: that the shed is moved out of the light is worth watching. */
    fun touch() {
        idle = 0f
    }

    fun tick(seconds: Float) {
        if (bed == null) return
        if (game.placing || game.hour != hour) idle = 0f else idle += seconds
        hour = game.hour
        if (idle > STAY) dismiss()
    }
}

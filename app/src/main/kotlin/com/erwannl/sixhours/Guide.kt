package com.erwannl.sixhours

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What leads through some gardens while the player's own game waits in [Game]: [TourGuide], which plays by itself, and [ShortVisit]. */
abstract class Guide(protected val game: Game) {
    /** Whether it goes on. The game is only the player's again after [tidyUp]. */
    var on by mutableStateOf(false)
        protected set

    /** Whether it is this, not the player's own game, that asked for the full-size garden. */
    var entering = false
        protected set

    /** Ends it. The garden on the table is the player's again as soon as there is a table to show it. */
    open fun stop() {
        on = false
    }

    /** Gives the game back to the player, as it was. */
    fun tidyUp() {
        stop()
        game.endTour()
    }

    /** To be told whenever the full-size garden is asked for. */
    fun steppingInside() {
        entering = on
    }

    /** To be told when the way in has come to an end: from now on nothing waits for a guide that is over. */
    open fun steppedBack() {
        if (!on) entering = false
    }

    /** Whether the full-size garden was asked for by something that is over. */
    val calledOff
        get() = entering && !on
}

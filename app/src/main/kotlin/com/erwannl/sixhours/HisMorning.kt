package com.erwannl.sixhours

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sixhours.EYE_HEIGHT
import sixhours.FOUR
import sixhours.FOUR_TOMATOES
import sixhours.FROM_AFAR
import sixhours.Vec
import sixhours.WATERS
import sixhours.fatherAt
import sixhours.hisHour
import sixhours.standing

/**
 * The end of the tour: the first garden early on a summer's day, from further off, and on the wall the shadow of somebody
 * who waters four tomatoes. All of it is made by [WindowScene], as in the last scene, but the window is dark and nothing is
 * said: what it means is told by the letters. The garden must be the first one, with its bed where it was at first.
 */
class HisMorning(private val context: Context, private val scene: InsideScene, private val sounds: Sounds, private val scope: CoroutineScope) {
    /** That day has a game of its own: the player's, or the tour's, knows nothing of it. */
    private val day by lazy(LazyThreadSafetyMode.NONE) { herSummer() }
    private var window: WindowScene? = null
    private var pouring = false
    private var asked = false
    private var changing by mutableStateOf(false)

    /** Whether the player is there, or on the way there behind the closed sky. */
    var on by mutableStateOf(false)
        private set

    /** Whether the sky is open, and stays open. */
    val still
        get() = !changing

    /** Where the sun stands on that day, for as long as it is on show. */
    val sun: Vec?
        get() = if (on) day.sun.direction(day.hour) else null

    /** Loads what takes long, while there is something else to see. */
    suspend fun fetch() = Visit.models.fetch(listOf(FOUR_PLANTS))

    /** Once the sky closes, this does not end half way, whatever becomes of the tour: whoever leaves waits until it is open again. */
    fun come() {
        if (asked) return
        asked = true
        scope.launch {
            // Nobody waits for them behind a closed sky, and nobody who has stopped the tour waits for them at all.
            fetch()
            if (!Visit.tour.on) return@launch
            changing = true
            try {
                day.showHour(hisHour(0.0))
                scene.behindLeaves(Visit.game.sun.direction(Visit.game.hour), day.sun.direction(day.hour)) {
                    val made = WindowScene(context, scene, day, Visit.models).also { window = it }
                    try {
                        made.prepareHim()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("SixHours", "the morning is not complete", e)
                    }
                    for (i in 0 until FOUR) made.redden(i, 1.0)
                    scene.sitIndoors(FROM_AFAR, FROM_AFAR.standing())
                    sounds.hearFrom(Vec(FROM_AFAR.x, EYE_HEIGHT, FROM_AFAR.z))
                    on = true
                    show(0.0)
                }
            } finally {
                changing = false
            }
        }
    }

    /** What is seen after so many [seconds] of it. */
    fun show(seconds: Double) {
        if (!on || scene.closed) return
        day.showHour(hisHour(seconds))
        // The birds of that morning, not of the hour that the player left.
        sounds.follow(day.level.place.land, day.sun, day.hour, 1f)
        val father = fatherAt(0, day.hour, day.sun)
        window?.showHim(father, day.sun.direction(day.hour))
        val pours = father.shape in WATERS until WATERS + 2
        if (pours && !pouring) sounds.rustle(FOUR_TOMATOES[0].metres())
        pouring = pours
    }

    /** After the scene, which takes all of it along. */
    fun close() {
        window?.close()
    }
}

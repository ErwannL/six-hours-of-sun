package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.pico.spatial.ui.input.pointer.interactionKindExtra
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.pico.spatial.ui.platform.SpatialHandControllerHaptic
import com.pico.spatial.ui.platform.toHandController
import sixhours.FullHours
import sixhours.Pace

/** Between two ticks, in milliseconds: a sun that is pulled across the day must not rattle. */
private const val TICK_GAP = 250L

/** How long after the hand has let go a bed can still say that it is happy, in milliseconds. */
private const val STILL_HELD = 700L

/** A little stronger and rounder than the tick of the hours: level, frequency in hertz, and length in milliseconds. */
private val HAPPY = HandControllerHapticType(80, 120, 25)

/**
 * What a controller lets the hand feel. The SDK knows from each press whether a controller made it, and which one. A
 * bare hand, a glance and the mouse of the emulator are none, and then nothing at all happens here.
 */
class Haptics(private val motor: SpatialHandControllerHaptic) {
    private var pressed = HandController.Unknown

    /** The one that has something in the garden now, or had it last. */
    private var holding = HandController.Unknown
    private var letGoAt: Long? = null
    private val pace = Pace(TICK_GAP)
    private val hours = FullHours()

    /** Remembers which controller was pressed last. */
    fun follow(event: PointerEvent) {
        val press = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: return
        pressed = press.interactionKindExtra.toHandController()
    }

    /** What was just pressed has taken something. Another one that is pressed meanwhile feels nothing. */
    fun take() {
        holding = pressed
        letGoAt = null
    }

    fun letGo() {
        letGoAt = SystemClock.uptimeMillis()
    }

    fun tap() {
        take()
        letGo()
    }

    /** A hand has taken the sun from one hour to another. */
    fun sunWent(before: Double, now: Double) {
        if (hours.passed(before, now)) tick(HandControllerHapticType.Step, "a full hour")
    }

    /** Beds become happy because of what the hand does, or else it has nothing to feel. */
    suspend fun feelHappy(game: Game) {
        var last = game.happy
        var garden = game.page
        snapshotFlow { game.page to game.happy }
            .collect { (page, happy) ->
                val better = page == garden && (happy - last).isNotEmpty()
                garden = page
                last = happy
                val recently = letGoAt?.let { SystemClock.uptimeMillis() - it < STILL_HELD } ?: true
                if (better && recently) tick(HAPPY, "a happy bed")
            }
    }

    private fun tick(type: HandControllerHapticType, why: String) {
        if (holding == HandController.Unknown || !pace.ready(SystemClock.uptimeMillis())) return
        Log.i("SixHours", "a tick in the $holding controller: $why")
        motor.feedback(type, holding)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val motor = LocalHandControllerHaptic.current
    return remember { Haptics(motor) }
}

/** Only looks on. The press goes its way as before. */
fun Modifier.feltBy(haptics: Haptics) =
    pointerInput(haptics) {
        awaitPointerEventScope { while (true) haptics.follow(awaitPointerEvent(PointerEventPass.Initial)) }
    }

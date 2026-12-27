package com.erwannl.sixhours

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import sixhours.Sun
import sixhours.Vec
import sixhours.between

/** How long the sun takes from one date to the other, in seconds. */
private const val GLIDES = 0.9

/** The same in milliseconds, and a moment more. */
const val SUN_GLIDES = 1000L

/**
 * Hands every direction of the sun on to [move]. When only the date is turned, and the [scene] is the same, the sun
 * goes over to its new path instead of jumping there, and all shadows with it.
 */
suspend fun followSun(scene: () -> Pair<Any, Sun>, direction: () -> Vec, move: (Vec) -> Unit) {
    var last = scene()
    var shown = direction()
    var left = 0.0
    snapshotFlow { scene() to direction() }
        .collectLatest { (now, aim) ->
            left = if (now.first != last.first) 0.0 else if (now.second !== last.second) 1.0 else left
            last = now
            // Whoever pulls the sun meanwhile has it under the hand at once.
            val from = shown
            val whole = left
            var before = if (left > 0) withFrameNanos { it } else 0L
            while (left > 0) {
                val time = withFrameNanos { it }
                left = (left - ((time - before) / 1e9).coerceAtMost(0.1) / GLIDES).coerceAtLeast(0.0)
                before = time
                shown = from.between(aim, 1 - left / whole)
                move(shown)
            }
            shown = aim
            move(aim)
        }
}

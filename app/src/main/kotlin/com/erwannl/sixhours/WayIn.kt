package com.erwannl.sixhours

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos

/** The light is golden and the petals are there after so many seconds. The first of it comes with the press itself. */
private const val BLOOMS = 0.3f
private const val AT_ONCE = 0.4f

/** How long the rising notes of the sun are apart, in seconds. */
private const val NOTE = 0.17f

/** How much of it there is: less than for a garden that is solved. */
internal const val WAY_IN = 0.8f

/**
 * How golden the table is [seconds] after the press. Never nothing: what makes the full-size garden begins right after
 * the first frame of this, and may hold up the next ones.
 */
internal fun bloom(seconds: Float) = WAY_IN * (AT_ONCE + (1 - AT_ONCE) * (seconds / BLOOMS).coerceIn(0f, 1f))

/**
 * From the press until the garden rises around the player, the one on the table looks forward to it: golden light, petals
 * and butterflies over it, and the notes of the sun one after the other. If the way in does not open, all is as before.
 */
@Composable
fun GardenLooksForward(scene: Scene, sounds: Sounds, opening: Boolean) =
    LaunchedEffect(opening) {
        if (!opening) return@LaunchedEffect
        var seconds = 0f
        var note = 0
        var last = 0L
        try {
            while (true) {
                scene.celebrate(seconds, bloom(seconds))
                if (note < SUN_NOTES && seconds >= note * NOTE) sounds.playSun(note++, scene.sunPosition)
                val now = withFrameNanos { it }
                if (last > 0) seconds += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
            }
        } finally {
            scene.celebrate(0f, 0f)
        }
    }

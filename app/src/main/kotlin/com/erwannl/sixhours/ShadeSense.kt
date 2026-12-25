package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import sixhours.EYE_HEIGHT
import sixhours.Felt
import sixhours.LightWatch
import sixhours.Spot
import sixhours.Vec
import sixhours.shadesBed
import sixhours.shadesPlayer
import sixhours.sideOf

/** How far from the place the cool air and the warm note come, in garden metres: near enough to be felt there. */
private const val ASIDE = 1.5

/** A place whose light matters now, by its [name], and whether it is in the shade. */
private data class Light(val name: Any, val at: Vec, val shaded: Boolean)

/**
 * The bed the player is asking about, or else the player who stands at [spot]. None at night, nor on a table where
 * nobody asked.
 */
private fun lightOn(game: Game, watch: RayWatch, spot: Spot?): Light? {
    val sun = game.sun.direction(game.hour)
    if (sun.y <= 0) return null
    val garden = game.garden
    val bed = watch.bed?.takeIf { watch.thieves != null }?.let { id -> garden.beds.firstOrNull { it.id == id } }
    // Another garden, or another day, is not a shadow that has come. A bed that was moved is.
    return when {
        bed != null -> Light(Triple(game.page, game.season, bed.id), Vec(bed.x, 0.6, bed.z), garden.shadesBed(bed, sun))
        spot != null -> Light(Triple(game.page, game.season, spot), Vec(spot.x, EYE_HEIGHT, spot.z), garden.shadesPlayer(spot, sun))
        else -> null
    }
}

/**
 * A shadow is more than a dark place: when it comes, the birds and the bees sink and a cool breath of air comes from
 * its side. When the light is back, they are too, with a warm note.
 */
suspend fun Sounds.feelShade(game: Game, watch: RayWatch, metre: Float, spot: Spot? = null) {
    val light = LightWatch()
    snapshotFlow { lightOn(game, watch, spot) }
        .collect { now ->
            shaded = now?.shaded == true
            val felt = light.see(now?.name, shaded, SystemClock.uptimeMillis()) ?: return@collect
            Log.i(TAG, "the light: ${if (felt == Felt.COOL) "a shadow comes" else "the sun is back"} at ${game.hour} h")
            feel(felt, (now!!.at + sideOf(game.sun.direction(game.hour)) * ASIDE).metres() * metre)
        }
}

private const val TAG = "SixHours"

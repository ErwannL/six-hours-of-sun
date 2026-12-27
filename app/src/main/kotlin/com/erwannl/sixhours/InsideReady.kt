package com.erwannl.sixhours

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import sixhours.BEHIND_THE_HOUSE
import sixhours.Kind
import sixhours.Prop
import sixhours.eveningWalk
import sixhours.propsAround
import sixhours.standingSpot

private const val TAG = "SixHours"

/** What stands around the full-size garden and lives in it: all that may come a moment later. */
val GUESTS = listOf("robin", "bee", "cat", "hedgehog") + Prop.entries.map { it.model }

/** The field around the plot, up to its wall. What lies beyond is another one in each place: see [country]. */
const val MEADOW = "meadow"

/**
 * The full-size garden, complete before its stage opens, while the player still has the table before them.
 * Starts again if the garden changes in the meantime, and gives up once it is no longer [wanted].
 */
suspend fun prepareInside(context: Context, game: Game, models: Models, wanted: () -> Boolean): InsideScene? {
    while (wanted()) {
        models.leaveOthers(game.level.place)
        val spot = if (game === Visit.atWindow) BEHIND_THE_HOUSE else withContext(Dispatchers.Default) { game.garden.standingSpot(game.sun, game.hour) }
        val scene = InsideScene(game.garden, game.level.place, spot, models)
        try {
            scene.furnish(context, game, models)
        } catch (e: CancellationException) {
            scene.close()
            throw e
        }
        if (scene.shows(game)) return scene
        scene.close()
    }
    return null
}

/** Whether this is still the garden of [game]. */
fun InsideScene.shows(game: Game) = garden == game.garden && place == game.level.place && ready === game.sun

/** The lawn blade by blade, in place of the quick picture that is there before. Too late if the garden has changed. */
suspend fun InsideScene.refine(context: Context, game: Game) {
    val painted = garden
    val lawn = Visit.lawn.paint(context, painted, game.sun)
    if (garden == painted && !game.placing) showLawn(lawn)
}

/** Fills the scene. Better a garden with something missing than a player left at the door. */
suspend fun InsideScene.furnish(context: Context, game: Game, models: Models) {
    val steps = Steps("garden ${game.levelIndex + 1}")
    val sun = game.sun
    val direction = sun.direction(game.hour)
    try {
        coroutineScope {
            // All that needs no render thread, side by side.
            val loaded = async { models.fetch(garden.things.flatMap { modelsOf(it, place) } + MEADOW + place.country) }
            val lawn = async(Dispatchers.Default) { lawnModels(garden, spot) }
            val air = async(Dispatchers.Default) { SkyDome.paintAir(direction) }
            val soil =
                async {
                    painter = Visit.lawn.keeper(context)
                    // After a trip to the table the fine one is still there.
                    if (Visit.lawn.ready(garden, sun) != null) null
                    else withContext(Dispatchers.Default) { painter!!.quickly(Visit.light.of(garden, sun)) }
                }
            val around =
                async(Dispatchers.Default) { garden.propsAround(spot, sun).let { it to garden.eveningWalk(spot, it) } }
            SkyDome.fetchPictures(context)
            steps.done("pictures of the sky")
            sky.showClouds()
            sky.showAir(air.await())
            steps.done("air")
            moveSun(direction)
            val coarse = soil.await()
            val fine = Visit.lawn.ready(garden, sun)
            if (fine != null) showLawn(fine)
            else showGround(coarse ?: withContext(Dispatchers.Default) { painter!!.quickly(Visit.light.of(garden, sun)) })
            steps.done("sky and ground")
            loaded.await()
            steps.done("models")
            build(lawn.await(), steps)
            showHappy(game.happyNow)
            guests = around.await()
            // The robin sits in the grass from the start, if it is here already.
            if (models.has(GUESTS)) decorate()
            steps.done("guests")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "the full-size garden is not complete", e)
    }
    ready = sun
}

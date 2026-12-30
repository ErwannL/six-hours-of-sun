package com.erwannl.sixhours

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import sixhours.BEFORE_HIS_WALL
import sixhours.BEHIND_THE_HOUSE
import sixhours.CHAIR_GARDEN
import sixhours.Garden
import sixhours.Prop
import sixhours.PropAt
import sixhours.Spot
import sixhours.Sun
import sixhours.Wind
import sixhours.eveningWalk
import sixhours.propsAround
import sixhours.arrival

/** What stands around the full-size garden and lives in it: all that may come a moment later. */
val GUESTS = listOf("robin", "bee", "cat", "hedgehog") + Prop.entries.map { it.model }

/** The field around the plot, up to its wall. What lies beyond is another one in each place: see [country]. */
const val MEADOW = "meadow"

/**
 * The full-size garden as it is seen while it is small, made before its stage opens. The player still has the table
 * before them, and all that stands there is here at once: see [Models.onTable]. The rest comes behind it: [bringLand].
 * Starts again if the garden changes in the meantime, and gives up once it is no longer [wanted].
 */
suspend fun prepareInside(context: Context, game: Game, models: Models, wanted: () -> Boolean): InsideScene? {
    while (wanted()) {
        models.leaveOthers(game.level.place)
        // Whoever comes before it is here has the land and its sky on their way while all the rest is worked out.
        if (mayComeEarly(game, models)) {
            models.start(listOf(MEADOW, game.level.place.country, game.level.place.border))
            Visit.later { SkyDome.fetchPictures(context) }
        }
        val spot = if (game === Visit.atWindow) game.ownSpot else withContext(Dispatchers.Default) { game.level.arrival(game.garden, game.sun, game.hour) }
        val scene = InsideScene(game.garden, game.level.place, spot, models)
        try {
            scene.furnish(context, game, models)
        } catch (e: Throwable) {
            // Nobody wants it any more, or there was no memory for it: nothing of it may stay.
            scene.close()
            throw e
        }
        if (scene.shows(game)) {
            Visit.later {
                scene.bringLand(context, models)
                // Every blade of it takes seconds of work, and somebody who is on the way in needs them all.
                while (scene.awaited && !scene.closed) delay(200)
                // Nor right after that, when all the rest comes. The quick picture has the same colours.
                if (scene.entered) delay(LAWN_WAITS)
                if (!scene.closed) scene.refine(context, game)
            }
            return scene
        }
        scene.close()
    }
    return null
}

/**
 * Whether the land may be on its way before the small garden is made. Its things must stand on the table already, or they would
 * wait behind it. While memory is short everything comes one by one, and in the order in which it is seen.
 */
private fun mayComeEarly(game: Game, models: Models) =
    models.has(game.garden.things.flatMap { modelsOf(it, game.level.place) }.map(models::onTable)) && !Memory.short && !Memory.justStarted

/** Whether this is still the garden of [game]. */
fun InsideScene.shows(game: Game) = garden == game.garden && place == game.level.place && ready === game.sun

/** How long the finer lawn waits once the player has arrived, in milliseconds. */
private const val LAWN_WAITS = 5000L

/** Nothing, unless the player is on the way into the garden: then until some time after that. */
private suspend fun untilArrived() {
    currentCoroutineContext().ensureActive()
    if (!Visit.onTheWay) return
    while (Visit.onTheWay) delay(200)
    delay(LAWN_WAITS)
}

/** The lawn blade by blade, in place of the quick picture that is there before. False if that came too late: the garden or its date has changed. */
suspend fun InsideScene.refine(context: Context, game: Game): Boolean {
    val painted = game.garden
    val day = game.sun
    val lawn = Visit.lawn.paint(context, painted, day, wide = { if (entered) FINE else FINEST }, rest = ::untilArrived)
    if (closed || game.garden.casting != painted.casting || game.sun !== day) return false
    showLawn(lawn)
    return true
}

/**
 * All that nobody sees before the garden is large: the light of the sky, the country, and the lawn blade by blade. As a
 * rule it is there before the stage is open. If not, the garden waits a moment, small: see core Smooth.kt.
 */
suspend fun InsideScene.bringLand(context: Context, models: Models) {
    val steps = Steps("the land of ${place.label}")
    try {
        coroutineScope {
            val blades = async(Dispatchers.Default) { lawnModels(garden, spot, Wind.of(place.land)) }
            launch {
                SkyDome.fetchPictures(context)
                showSky()
                steps.done("sky")
            }
            // The meadow first: the garden can spread it while the rest is on its way.
            models.start(listOf(MEADOW))
            val field = launch {
                models.fetch(listOf(MEADOW))
                addMeadow()
            }
            models.fetch(listOf(place.country, MEADOW, place.border))
            field.join()
            addCountry()
            steps.done("country")
            addLawn(blades.await())
            steps.done("lawn")
        }
        // The robin sits in the grass from the start, and the bench stands there before the garden grows, if they are here already.
        if (!closed && models.has(GUESTS)) decorate()
    } finally {
        landed = true
    }
    if (!awaited) invite()
}

/** Where the player stands in a scene that is not a garden of the game. */
val Game.ownSpot
    get() = if (own) BEFORE_HIS_WALL else BEHIND_THE_HOUSE

/** Before his wall nothing else may throw a shadow. In the garden with his chair no bench stands about: he would have two seats, and two hats. */
internal fun propsFor(game: Game, garden: Garden, spot: Spot, dates: List<Sun>): List<PropAt> =
    if (spot == BEFORE_HIS_WALL) emptyList() else garden.propsAround(spot, *dates.toTypedArray()).filter { game.letter?.garden != CHAIR_GARDEN || it.prop != Prop.BENCH }

/** Every date of the garden, and the one on show, which may be another. */
internal val Game.allDates
    get() = level.seasons.map { Sun(level.place.latitude, it.dayOfYear) } + sun

/**
 * Fills the scene. Better a garden with something missing than a player left at the door: each step fails by itself, and
 * takes nothing along that comes after it. Only without memory it gives up.
 */
suspend fun InsideScene.furnish(context: Context, game: Game, models: Models) {
    val steps = Steps("garden ${game.levelIndex + 1}")
    val sun = game.sun
    val direction = sun.direction(game.hour)
    dates = game.allDates
    // One that fails must not call off the others, as it would in a coroutineScope.
    supervisorScope {
        // All that needs no render thread, side by side.
        val loaded = async { models.fetch(garden.things.flatMap { modelsOf(it, place) }.map(models::onTable)) }
        val air = async(Dispatchers.Default) { SkyDome.paintAir(direction) }
        val soil =
            async {
                painter = Visit.lawn.keeper(context)
                // After a trip to the table the fine one is still there.
                if (Visit.lawn.ready(garden, sun) != null) null
                else withContext(Dispatchers.Default) { painter!!.quickly(garden, Visit.light.of(garden, sun)) }
            }
        val around =
            async(Dispatchers.Default) { propsFor(game, garden, spot, dates).let { it to garden.eveningWalk(spot, it) } }
        orElseMissing("$INCOMPLETE: its sky") { sky.showAir(air.await(), direction) }
        orElseMissing("$INCOMPLETE: its sun") { moveSun(direction) }
        orElseMissing("$INCOMPLETE: its lawn") {
            val coarse = soil.await()
            val fine = Visit.lawn.ready(garden, sun)
            if (fine != null) showLawn(fine)
            else showGround(coarse ?: withContext(Dispatchers.Default) { painter!!.quickly(garden, Visit.light.of(garden, sun)) })
        }
        steps.done("sky and ground")
        // What the way in waits for longest. The pictures that were needed first are done, so it holds up none of them.
        orElseMissing("$INCOMPLETE: the land is late") { if (mayComeEarly(game, models)) models.start(listOf(MEADOW, place.country, place.border)) }
        orElseMissing("$INCOMPLETE: some models") { loaded.await() }
        steps.done("models")
        orElseMissing("$INCOMPLETE: its things") { build() }
        orElseMissing("$INCOMPLETE: the chair") { chairBehindPlayer(game, this@furnish) }
        orElseMissing("$INCOMPLETE: how its beds fare") { showFares(game.faresNow) }
        orElseMissing("$INCOMPLETE: who is happy") { showHappy(game.happyNow) }
        // Without a bench there are still the cat, the robin and the bees: see [InsideScene.decorate].
        guests = emptyList<PropAt>() to null
        orElseMissing("$INCOMPLETE: what stands around it") { guests = around.await() }
        steps.done("garden")
    }
    ready = sun
}

private const val INCOMPLETE = "the full-size garden is not complete"

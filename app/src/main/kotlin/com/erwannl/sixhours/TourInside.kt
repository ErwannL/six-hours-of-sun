package com.erwannl.sixhours

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import sixhours.EYE_HEIGHT
import sixhours.Ghost
import sixhours.HEAD_AHEAD
import sixhours.SEE_IT_AS
import sixhours.STAND_UP
import sixhours.TourAct
import sixhours.Vec
import sixhours.fingersOnSky

/** The tour in the full-size garden: it presses what the player would press, with the hand of light. */
private class TourHandInside(
    private val game: Game,
    private val scene: InsideScene,
    private val seat: BedView,
    private val dawn: HisMorning,
    private val playing: () -> Boolean,
    private val onLeave: () -> Unit,
) : TourGarden {
    val light = GhostHand(scene.root)
    private val eyes = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)

    override val seated
        get() = seat.still && seat.bed != null

    override val standing
        get() = scene.atRest && seat.still && dawn.still && seat.bed == null && !dawn.on

    override val dayGoes
        get() = playing()

    override val atDawn
        get() = dawn.on && dawn.still

    override fun sitDown(id: String) = seat.sitDown(id)

    override fun standUp() = seat.standUp()

    override fun toDawn() = dawn.come()

    override fun showMorning(seconds: Double) = dawn.show(seconds)

    override fun show(hand: Ghost?, act: TourAct) {
        val tips =
            when (act) {
                is TourAct.SitDown -> scene.onStrip(SEE_IT_AS)
                TourAct.StandUp -> scene.onStrip(STAND_UP)
                else -> fingersOnSky(scene.view.around(game.sun.direction(game.hour) + Vec(scene.view.x, 0.0, scene.view.z)))
            }
        light.show(hand, tips, eyes)
    }

    override fun leave() = onLeave()
}

/** Plays the tour in the full-size garden, if it is the tour that led here, once that stands still. */
@Composable
fun TourInside(tour: TourGuide, game: Game, scene: InsideScene, seat: BedView, dawn: HisMorning, playing: Boolean, onLeave: () -> Unit) {
    val playingNow by rememberUpdatedState(playing)
    val leave by rememberUpdatedState(onLeave)
    val hand = remember { TourHandInside(game, scene, seat, dawn, { playingNow }, { leave() }) }
    DisposableEffect(Unit) { onDispose { hand.light.close() } }
    LaunchedEffect(Unit) {
        if (!tour.entering) return@LaunchedEffect
        // Until then the table is still there, and this place cannot be left yet.
        snapshotFlow { Visit.arrived }.first { it }
        // Its words hang in the garden, and are not there while it grows.
        while (!scene.atRest && tour.on) withFrameNanos {}
        launch { hand.light.load() }
        launch { dawn.fetch() }
        snapshotFlow { tour.on }
            .collectLatest { on ->
                if (!on) {
                    hand.light.close()
                    tour.steppedBack()
                    return@collectLatest leave()
                }
                tour.playInside(hand)
            }
    }
}

package com.erwannl.sixhours

import android.os.SystemClock
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.geometry.Offset3D
import kotlin.math.hypot
import sixhours.LARGER
import sixhours.TapOrDrag
import sixhours.Thing
import sixhours.Vec
import sixhours.fixedUnder
import sixhours.swing

/** A hand that stays this near to where it began, in metres, trembles and drags nothing. */
private const val TREMBLE = 0.006

/** How long after a drag a tap still belongs to it, in milliseconds. */
private const val AFTER_DRAG = 300L

/** Turns a drag, which arrives as small steps in pixels, into a place in the garden. */
internal class TableHand(
    private val game: Game,
    private val scene: Scene,
    private val sounds: Sounds,
    private val haptics: Haptics,
    private val moment: SolvedMoment,
    private val thieves: SunThieves,
    private val lesson: GhostLesson?,
    private val onSunMoved: () -> Unit,
) {
    var content: SpatialViewContent? = null
    private var held: Entity? = null

    /** Whether there is something in the player's hand. */
    val holds
        get() = held != null
    private var page = 0
    private var at = Vector3.ZERO
    private val way = TapOrDrag(TREMBLE)
    private var releasedAt = 0L
    private var tappedAt = 0L

    fun grab(entity: Entity?, start: Offset3D) {
        // A second hand does not take the first one's thing away unfinished.
        if (held != null) release()
        scene.openAtOnce()
        way.begin()
        val thing = entity?.let(::thingOf)
        val sun = entity != null && scene.isSun(entity)
        // Nothing there: only the golden day ends, as with any touch. The letter and the page stay as they are.
        if (entity == null || thing == null && !sun && !scene.isEdge(entity)) {
            // Nor does the hand of light go on showing something to whoever wants to begin.
            if (lesson?.shows == true) lesson.touched()
            return moment.skip()
        }
        if (thing != null && game.guarded(thing.id)) return refuse(thing)
        // The lawn behind a house moves the sun, also for whoever wanted the house.
        haptics.take()
        held = entity
        page = game.page
        // Out of the hand of light, from where that had it.
        val shown = lesson?.touched(thing?.id)
        moment.skip(takesSun = sun)
        game.grab(placing = thing != null, thing?.id)
        thieves.grabbed(thing?.id)
        when {
            // The hand keeps its own position, so that snapping to the grid never eats small moves.
            thing != null -> {
                at = shown?.let { (x, z) -> Vec(x, 0.0, z).onTable() } ?: thing.spot()
                scene.lift(thing)
                shown?.let { (x, z) -> game.landing(thing.id, x, z).let { scene.carry(x, z, it, it.thing) } }
                sounds.play(Sound.PICK, at)
            }
            sun -> {
                at = scene.sunPosition
                scene.grabSun(true)
            }
            else -> at = onEdge(start)
        }
    }

    fun tap(entity: Entity, spot: Offset3D) {
        scene.openAtOnce()
        // The end of a drag can look like a tap, and must not turn what was just put down.
        if (way.isDrag && (held != null || SystemClock.uptimeMillis() - releasedAt < AFTER_DRAG)) return
        // One pinch that trembles is not two, and must not cost two moves.
        val now = SystemClock.uptimeMillis()
        if (now - tappedAt < TWICE) return
        tappedAt = now
        moment.skip()
        haptics.tap()
        lesson?.touched()
        val id = thingOf(entity)?.id
        if (id == null) {
            if (strokesCat(entity, spot)) return
            if (scene.isSun(entity) && thieves.tappedLawn(inRoom(spot))) return
            val fixed = fixedAt(entity, spot) ?: return
            scene.nod(fixed)
            return sounds.play(Sound.PICK, fixed.spot())
        }
        if (game.guarded(id)) return refuse(game.garden[id])
        if (!thieves.tapTurns(id)) return sounds.play(Sound.PICK, scene.positionOf(entity))
        val landing = game.turning(id)
        val before = game.garden
        game.turn(id)
        scene.showTurnOf(id, landing)
        if (game.garden != before) sounds.play(Sound.TURN, scene.positionOf(entity))
    }

    /** Somebody guards [thing] at this hour. The page says until when, beside what it takes. */
    private fun refuse(thing: Thing) {
        // A pinch that trembles comes as a drag and then as a tap, and is refused once.
        tappedAt = SystemClock.uptimeMillis()
        moment.skip()
        scene.nod(thing)
        thieves.watch.choose(thing.id)
        game.putLetterAway()
        sounds.play(Sound.PICK, thing.spot())
    }

    fun drag(step: Offset3D, kind: InteractionKind) {
        val entity = held ?: return
        // Another garden, or the tour, was opened under the hand: what it holds may be on that table too, but nobody took it there.
        if (game.page != page) return release()
        val sun = scene.isSun(entity)
        // A thing held in the fingers goes where they go; one held by a glance or a ray follows the aim.
        val pointing = !sun && kind != InteractionKind.DirectPinch && kind != InteractionKind.Poke
        val moved = inVolume(step) ?: return
        way.add(moved.asVec())
        if (scene.isEdge(entity)) {
            val next = at + scene.ontoEasel(moved, pointing)
            scene.swingTable(swing(at.asVec(), next.asVec(), TOO_CLOSE))
            at = next
            return
        }
        at += scene.ontoTable(moved, pointing)
        if (sun) {
            val before = game.hour
            game.dragSun(at.onSunPath(), scene.eyeOnSunPath)
            haptics.sunWent(before, game.hour)
            if (way.isDrag) onSunMoved()
        } else {
            val id = thingOf(entity)?.id ?: return
            val spot = at.inGarden()
            val landing = game.landing(id, spot.x, spot.z)
            game.move(id, spot.x, spot.z)
            scene.carry(spot.x, spot.z, landing, game.garden[id])
        }
    }

    fun release() {
        val entity = held ?: return
        held = null
        haptics.letGo()
        releasedAt = SystemClock.uptimeMillis()
        game.release()
        val thing = thingOf(entity)
        when {
            thing != null -> {
                // The scene hears of the last move a moment later, and the thing must not fall back first.
                scene.place(game.garden)
                scene.letGo()
                sounds.play(Sound.PUT, thing.spot())
            }
            scene.isSun(entity) -> scene.grabSun(false)
            scene.isEdge(entity) -> {
                game.turnTableTo(scene.restTable())
                if (way.isDrag && !game.touring) game.turnedTable = true
            }
        }
    }

    /** Nothing while a garden opens: what stands there is then still from the last one. */
    private fun thingOf(entity: Entity): Thing? {
        val id = scene.thingAt(entity) ?: return null
        return game.garden.things.firstOrNull { it.id == id }
    }

    /**
     * What cannot be moved and was pinched or tapped at [spot]. It has nothing to take hold of, so that no hand is stopped by
     * it on its way to a bed or to the sun: the pinch goes on to the lawn, and the look there tells what is in between.
     */
    private fun fixedAt(entity: Entity, spot: Offset3D): Thing? {
        if (scene.isBall(entity) || scene.building) return null
        val at = inRoom(spot) ?: return null
        return game.garden.fixedUnder(scene.fromMiddleOfTable(at).inGarden(), scene.stand)
    }

    /** The same for the cat, who purrs. */
    private fun strokesCat(entity: Entity, spot: Offset3D): Boolean {
        if (scene.isBall(entity)) return false
        val at = inRoom(spot) ?: return false
        return scene.strokeCat(scene.fromMiddleOfTable(at).inGarden()) { sounds.play(Sound.PURR, it) }
    }

    /** Where the hand took the edge. If that is unclear, it took the side in front of the player. */
    private fun onEdge(start: Offset3D): Vector3 {
        val from = inRoom(start)?.let(scene::fromMiddle)
        return from?.takeIf { hypot(it.x, it.z) in 0.2f * DRAWN..0.55f * DRAWN } ?: Vector3(0f, 0f, 0.3f * DRAWN)
    }

    private fun inRoom(at: Offset3D) =
        content?.convertPosition(Vector3(at.x, at.y, at.z), ViewCoordinateSpace.Local, scene.root)

    /** The conversion gives sizes in metres but leaves out how the table is turned. */
    private fun inVolume(step: Offset3D): Vector3? {
        val view = content ?: return null
        fun convert(v: Vector3) = view.convertPosition(v, ViewCoordinateSpace.Local, scene.root)
        return convert(Vector3(step.x, step.y, step.z)) - convert(Vector3.ZERO)
    }
}

/** How near the middle of the table a hand cannot turn it, in metres. */
private const val TOO_CLOSE = 0.06 * LARGER

private fun Vector3.asVec() = Vec(x.toDouble(), y.toDouble(), z.toDouble())

package com.erwannl.sixhours

import androidx.compose.runtime.snapshotFlow
import com.pico.spatial.core.ecs.Entity
import kotlin.math.hypot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import sixhours.EYE_HEIGHT
import sixhours.Garden
import sixhours.METRE_ON_TABLE
import sixhours.NAME_HALF_WIDE
import sixhours.Thing
import sixhours.Vec
import sixhours.lightEnd
import sixhours.seenFrom
import sixhours.shadeEnds

/** The names are read from further away here: their panels have so many times the dots, or the letters would be coarse. */
const val NAME_SHARP = 1.6f

/**
 * At true size a ray is as thick as an arm, not as a tree, and runs straight on to the true sun. The shade is
 * flat and thin, like the shadow of a rope: it only leads to its thief, around which a soft shade lies on the grass. The
 * light is a soft haze without a thread, which looks like a wire from here.
 */
private class AtTrueSize(private val eyes: Vec) :
    RayLook(
        0.3f, 0x2C3E44, 0.036f, light = 0xFFD98E, lightOpacity = 0.034f, nowOpacity = 0.055f, lightThick = 3.2f,
        sparks = 5, spark = 0.0018f, sparkRun = 8 * SCALE, lineDrop = 0.0050f * DRAWN, lineOpacity = 0.075f, haze = true,
    ) {
    override fun light(garden: Garden, from: Vec, way: Vec) = lightEnd(from, way, eyes)

    override fun shade(from: Vec, stop: Vec) = shadeEnds(from, stop, eyes)
}

/** Who steals the light of a bed, for the player who stands beside it. What [SunThieves] is for the table. */
class InsideThieves(private val game: Game, private val scene: InsideScene) {
    val watch = RayWatch(game)
    val names = List(THIEVES) { ThiefName(::hang) }
    private val eyes = Vec(scene.spot.x, EYE_HEIGHT, scene.spot.z)

    /** Made when the garden stands still, or when the first bed is asked: the way in does not wait for them. */
    private val rays = lazy { Rays(scene.table, AtTrueSize(eyes)) }
    private var closed = false

    fun prepare() {
        if (closed) return
        scene.drawPath(game.sun)
        rays.value
    }

    fun carry(name: ThiefName, face: Entity) = name.carry(face, scene.pages)

    /** Follows the game until the garden closes. */
    suspend fun follow() = coroutineScope {
        launch { snapshotFlow { Triple(watch.thieves, game.garden, game.uncounted) }.collect { (_, garden) -> show(garden) } }
        launch { snapshotFlow { game.hour }.collect { if (rays.isInitialized()) rays.value.showHour(it) } }
        // The tour, or a garden that is solved and has its party.
        launch { snapshotFlow { game.page }.drop(1).collect { watch.dismiss() } }
        launch { snapshotFlow { game.solved }.collect { if (it) watch.dismiss() } }
    }

    private fun show(garden: Garden) {
        val thieves = watch.thieves
        if (closed || thieves == null && !rays.isInitialized()) return
        colourPath()
        rays.value.show(thieves, garden, game.hour, game.sun.neverSets)
        val named = thieves?.named.orEmpty().take(THIEVES)
        val places = scene.namePlaces(garden, named, game.sun.direction(game.hour))
        names.forEachIndexed { i, name ->
            val id = named.getOrNull(i)
            if (thieves == null || id == null) name.leave() else name.say(thieves, id, places.getValue(id))
        }
    }

    /** The bed in whose place the player sits. Its rays would end between their eyes, so only the sky tells its day. */
    var seated: String? = null
        set(id) {
            field = id
            watch.dismiss()
            colourPath()
        }

    private fun colourPath() {
        if (closed) return
        scene.drawPath(game.sun)
        val bed = seated?.let { id -> game.garden.beds.firstOrNull { it.id == id } }
        scene.path?.ask(bed?.takeIf { !game.uncounted }?.let { game.garden.seenFrom(it, game.sun) } ?: watch.thieves?.spans)
    }

    /**
     * A tap on [bed], or on anything else if that is null. True if it may turn what it is on: a bed first shows its
     * light, and one that is dug in only shows it or puts it away.
     */
    fun tapTurns(bed: Thing?): Boolean {
        if (bed == null) {
            watch.dismiss()
            return true
        }
        if (bed.movable) return watch.tapTurns(bed.id)
        watch.toggle(bed.id)
        return false
    }

    fun tick(seconds: Float) {
        watch.tick(seconds)
        if (rays.isInitialized()) rays.value.tick(seconds, eyes * METRE_ON_TABLE)
        for (it in names) it.tick(seconds)
    }

    /** After the scene, which takes the rays along. */
    fun close() {
        closed = true
        if (rays.isInitialized()) rays.value.close()
    }

    /** As large as it looks right from here. Never switched off: a panel would not come back. */
    private fun hang(plate: Entity, at: Vec, size: Float) {
        if (size == 0f) return plate.shown(false)
        val far = hypot(hypot(at.x, at.z), at.y - EYE_HEIGHT)
        plate.face(at.metres(), size * (2 * NAME_HALF_WIDE * far / (NAME_WIDE * NAME_SHARP)).toFloat())
    }
}

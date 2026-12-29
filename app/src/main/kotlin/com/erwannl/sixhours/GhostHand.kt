package com.erwannl.sixhours

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.floor
import kotlin.math.pow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.EASEL_AT
import sixhours.EYE
import sixhours.GHOST_MORNING
import sixhours.GHOST_SUN
import sixhours.Ghost
import sixhours.INTO_THE_LIGHT
import sixhours.Landing
import sixhours.Lesson
import sixhours.LessonLook
import sixhours.LessonPart
import sixhours.Stand
import sixhours.TO_MORNING
import sixhours.Thing
import sixhours.Vec
import sixhours.fingersOnBed
import sixhours.fingersOnSun
import sixhours.ghostAt
import sixhours.landing

private const val GHOST_HAND = "hand"

/** The longest that its model may take, in milliseconds. Then the page comes without it. */
private const val HAND_COMES = 10_000L

/** From the shaded side of the hand to its bright rim: cool and white, so that it is seen before the gold of the sun. */
private val PEARL = listOf(0x4F78C4, 0xB4CDF5, 0xF4F7FF, 0xFFFFFF)

/** A hand of light that shows how the garden is played. It throws no shadow, and nothing can touch it. */
class GhostHand(private val room: Entity) {
    private val entity = Entity()
    private var open: Entity? = null
    private var pinch: Entity? = null
    private val pearl =
        shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply {
            // Its own fingers hide what is behind them.
            setDepthWrite(true)
            setBaseColorTexture(kept("pearl") { TextureResource.create(pearls()) })
        }
    private val glow =
        shining(0x86A8E0, BlendingMode.ADD).apply {
            setDepthWrite(false)
            setBaseColorTexture(kept("ghost glow") { TextureResource.create(glowPicture { far -> 0.55 * (1 - far).coerceAtLeast(0.0).pow(1.5) }) })
        }

    /** False if there is no such model. */
    suspend fun load(): Boolean {
        if (closed) return false
        // The table of an app that is opened once more shows the same model, and the older one must not take it away.
        holds = true
        Visit.models.keep(GHOST_HAND)
        val model = withTimeoutOrNull(HAND_COMES) { Visit.models.find(GHOST_HAND) } ?: return false
        if (closed || !room.valid) {
            model.destroy(true)
            letGo()
            return false
        }
        open = model.part("open")
        pinch = model.part("pinch")
        listOf(open, pinch).forEach { it?.paint(pearl) }
        entity.addChild(model)
        entity.addChild(ModelEntity(kept("ghost glow square") { squareMesh(0.34f) }, glow).at(-0.045f, -0.02f, -0.035f))
        entity.shadows(casts = false, receives = false)
        entity.enabled = false
        room.addChild(entity)
        return true
    }

    /** Its finger tips are at [tips], in the volume or on the stage, for somebody whose [eyes] are there. Without a [ghost] it is not there. */
    fun show(ghost: Ghost?, tips: Vec = Vec(0.0, 0.0, 0.0), eyes: Vec = EASEL_AT + EYE) {
        if (closed || !entity.valid) return
        val there = ghost?.there?.toFloat() ?: 0f
        val seen = there > 0.01f
        if (entity.selfEnabled != seen) entity.enabled = seen
        if (ghost == null || !seen) return
        // It comes from below, like the player's own.
        entity.position = tips.metres() + Vector3(-0.07f, -0.06f, 0.05f) * (1 - there)
        entity.quaternion = facingEye(tips - eyes + EYE)
        val size = 0.85f + 0.15f * there
        entity.scale = Vector3(size, size, size)
        pearl.setOpacity(0.93f * there)
        glow.setOpacity(there)
        open?.enabled = !ghost.holds
        pinch?.enabled = ghost.holds
    }

    private var closed = false

    fun close() {
        if (closed) return
        closed = true
        if (entity.valid) entity.destroy(true)
        listOf(pearl, glow).forEach { if (it.valid) it.close() }
        letGo()
    }

    private var holds = false

    /** It comes once in the life of a player, so nothing of it stays. */
    private fun letGo() {
        if (holds) Visit.models.release(GHOST_HAND)
        holds = false
        Visit.models.forget(GHOST_HAND)
    }

    /** One row of colours, a few dots high. */
    private fun pearls(): Bitmap {
        val wide = 64
        val row =
            List(wide) {
                val at = it / (wide - 1f) * (PEARL.size - 1)
                val i = at.toInt().coerceAtMost(PEARL.size - 2)
                (0xFF shl 24) or listOf(16, 8, 0).sumOf { shift ->
                    fun of(colour: Int) = colour shr shift and 0xFF
                    (of(PEARL[i]) + (of(PEARL[i + 1]) - of(PEARL[i])) * (at - i)).toInt() shl shift
                }
            }
        return Bitmap.createBitmap(IntArray(wide * 4) { row[it % wide] }, wide, 4, Bitmap.Config.ARGB_8888)
    }
}

/** What the lesson needs of the table: to move the real things there, and the hand of light over them. */
interface LessonTable {
    val stand: Stand

    fun grabSun(held: Boolean)

    fun moveSun(direction: Vec)

    fun lift(thing: Thing)

    fun carry(x: Double, z: Double, landing: Landing)

    fun letGo()

    fun showHappy(ids: Set<String>)

    /** The sound of something that happens to the bed [id], or to the sun. */
    fun play(sound: Sound, id: String? = null)

    /** False if there is no such model. */
    suspend fun loadHand(): Boolean

    fun showHand(ghost: Ghost?, tips: Vec)

    fun closeHand()

    /** Nothing may hold up the table now. */
    fun hush(on: Boolean)
}

/** The table that the player sees. */
class LessonOnScene(private val scene: Scene, private val sounds: Sounds) : LessonTable {
    private val hand = GhostHand(scene.root)

    override val stand
        get() = scene.stand

    override fun grabSun(held: Boolean) = scene.grabSun(held)

    override fun moveSun(direction: Vec) = scene.moveSun(direction)

    override fun lift(thing: Thing) = scene.lift(thing)

    override fun carry(x: Double, z: Double, landing: Landing) = scene.carry(x, z, landing, landing.thing)

    override fun letGo() = scene.letGo()

    override fun showHappy(ids: Set<String>) = scene.showHappy(ids)

    override fun play(sound: Sound, id: String?) = sounds.play(sound, if (id == null) scene.sunPosition else scene.placeOf(id))

    override suspend fun loadHand() = hand.load()

    override fun showHand(ghost: Ghost?, tips: Vec) = hand.show(ghost, tips)

    override fun closeHand() = hand.close()

    override fun hush(on: Boolean) {
        Visit.models.hush = on
    }
}

/**
 * The first lesson on the table, while there is no page yet. All that the hand of light moves is only moved on the table:
 * [Game] knows nothing of it, so that nothing is solved, counted or saved by it. [mayGoOn] ends it for good, and [clear]
 * takes away what else is on show before the hand comes.
 */
class GhostLesson(
    private val game: Game,
    private val scene: LessonTable,
    private val steps: FirstSteps,
    private val mayGoOn: () -> Boolean,
    private val clear: () -> Unit,
) {
    private val lesson = Lesson()

    var part by mutableStateOf(LessonPart.WAITS)
        private set

    val on
        get() = part != LessonPart.OVER

    /** Whether the player seems not to know how to take a thing. */
    var lost by mutableStateOf(false)
        private set

    /** Whether the hand is at work. What takes the headset's time, waits for it. */
    val shows
        get() = part == LessonPart.SHOWS_SUN || part == LessonPart.SHOWS_BED

    /** The hour that the hand has pulled the sun to, for as long as it has it. */
    var hour by mutableStateOf<Double?>(null)
        private set

    /** Where the hand has the bed, while it has it. */
    private var carried: Pair<Double, Double>? = null

    /** Whether the bed shows how well it does there. */
    private var pleased = false
    private var ghost = Ghost(0.0, false, 0.0)
    private var tips = Vec(0.0, 0.0, 0.0)
    private var before = 0.0

    /** Plays until it is over. [ready] once the garden can be seen, [busy] while the player holds something. */
    suspend fun play(ready: () -> Boolean, busy: () -> Boolean) = coroutineScope {
        var loaded = false
        launch {
            while (on && !ready()) withFrameNanos {}
            if (!on) return@launch
            // Without it there is nothing to see here.
            if (scene.loadHand()) loaded = true else stop()
        }
        var last = withFrameNanos { it }
        while (on) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
            if (!mayGoOn()) stop()
            if (!on) break
            lesson.tick(
                seconds,
                LessonLook(loaded && ready(), steps.step > SLIDE, game.garden.isMovedFrom(game.level.garden), game.solved, busy()),
            )
            if (lesson.part != part) turn()
            lost = lesson.lost
            if (shows) show(lesson.seconds) else fade(seconds)
        }
        // The last of it goes, and then all of it.
        while (ghost.there > 0.01) {
            val now = withFrameNanos { it }
            fade(((now - last) / 1e9).coerceAtMost(0.1))
            last = now
        }
        scene.closeHand()
    }

    /** What was shown came to its end, or something new begins. */
    private fun turn() {
        putBack()
        part = lesson.part
        Log.i("SixHours", "first lesson: $part")
        before = game.hour
        if (shows) clear()
        scene.hush(shows)
    }

    private fun show(seconds: Double) {
        if (part == LessonPart.SHOWS_SUN) {
            ghost = ghostAt(seconds)
            val at = GHOST_SUN.at(before, ghost.way)
            if (ghost.holds) {
                val from = hour ?: before.also { scene.grabSun(true) }
                scene.moveSun(game.sun.direction(at))
                hour = at
                if (floor(from) != floor(at)) scene.play(Sound.HOUR)
            } else if (hour != null) putBack()
            tips = fingersOnSun(game.sun.direction(hour ?: before), scene.stand)
        } else {
            if (seconds < TO_MORNING) game.showHour(GHOST_MORNING.at(before, seconds / TO_MORNING))
            else if (game.hour != GHOST_MORNING.hour) game.showHour(GHOST_MORNING.hour)
            ghost = ghostAt(seconds - TO_MORNING)
            val bed = game.garden[INTO_THE_LIGHT.id]
            val (x, z) = INTO_THE_LIGHT.at(bed, ghost.way)
            if (ghost.holds) {
                if (carried == null) {
                    scene.lift(bed)
                    scene.play(Sound.PICK, bed.id)
                }
                carried = x to z
                val landing = game.garden.landing(bed.id, x, z)
                scene.carry(x, z, landing)
                val inLight = ghost.way == 1.0
                if (inLight != pleased) scene.showHappy(if (inLight) setOf(bed.id) else game.happyNow)
                pleased = inLight
            } else if (carried != null) {
                putBack()
                scene.play(Sound.PUT, bed.id)
            }
            tips = fingersOnBed(x, z, scene.stand)
        }
        scene.showHand(ghost, tips)
    }

    /** It leaves where it was. */
    private fun fade(seconds: Double) {
        if (ghost.there <= 0.0) return
        ghost = ghost.copy(there = (ghost.there - seconds * 5).coerceAtLeast(0.0), holds = false)
        scene.showHand(ghost.takeIf { it.there > 0.01 }, tips)
    }

    /** The table shows the game again, as it is. */
    private fun putBack() {
        if (hour != null) {
            hour = null
            scene.grabSun(false)
            scene.moveSun(game.sun.direction(game.hour))
        }
        if (carried != null) {
            carried = null
            pleased = false
            scene.showHappy(game.happyNow)
            scene.letGo()
        }
    }

    /**
     * The player does something, and takes over what is on show: the sun stays where the hand of light had it. Tells where
     * that hand had the bed [id], if it is that one the player took out of it.
     */
    fun touched(id: String? = null): Pair<Double, Double>? {
        if (!on) return null
        val at = carried?.takeIf { id == INTO_THE_LIGHT.id }
        hour?.let {
            steps.sunIsAt(it)
            game.showHour(it)
        }
        lesson.touched()
        if (lesson.part != part) turn()
        return at
    }

    /** Ends it, with the garden as the player left it. */
    fun stop() {
        lesson.end()
        if (on) turn()
    }

    /** The table goes away, perhaps in the middle of it. */
    fun close() {
        scene.hush(false)
        scene.closeHand()
    }
}

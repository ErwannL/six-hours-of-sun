package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.Felt
import sixhours.Kind
import sixhours.Thing
import sixhours.Vec
import sixhours.nearness

/** Every sound comes from where it happens: the sun, the bed, the shed. tools/make_sounds.py makes them. */
enum class Sound {
    PICK,
    PUT,
    TURN,
    TABLE,
    HAPPY,
    UNHAPPY,
    SOLVED,
    HOUR,
    PAGE,

    /** A shadow reaches somebody, and leaves again. See ShadeSense.kt. */
    COOL,
    WARM,
}

/** The sun has one note for each step of its climb. */
const val SUN_NOTES = 8

/**
 * The voice of one garden, on the table or at full size. Places are in the space of [garden], where one metre
 * of the simulation is [metre] long. The panel's page turns in [still], which does not turn with the garden.
 * [score] is where the music comes from, and only [effects] are loaded besides the loops, once it is [calm].
 * For an [ear] that is in one place of the garden, what happens further away is softer.
 */
class Sounds(
    private val garden: Entity,
    private val still: Entity,
    private val metre: Float,
    private val score: Vector3 = Vector3.ZERO,
    private val effects: List<String> = EFFECTS,
    private var ear: Vec? = null,
    private val calm: () -> Boolean = { true },
) {
    private class Voice(val source: Entity, val player: AudioPlayerController) {
        var volume = 0f
        var playing = false

        /** What the distance leaves of it. */
        var near = 1f
    }

    private val voices = mutableMapOf<String, Voice>()
    private var things = emptyList<Thing>()

    /** How loud each loop should be. [glide] takes it there. */
    private var goals = emptyMap<String, Float>()
    private var on = false
    private var ready = false
    private var hushedUntil = 0L
    private var other = false

    /** The birds and the bees fall quiet in the shade. */
    var shaded = false

    /**
     * A game without sound is still a game, so a sound that cannot be loaded is only left out.
     *
     * Each one holds the main thread for a sixth of a second in the emulator, and so every picture too. So nothing
     * is loaded before the player sees a garden: then the score, and the rest with [glide].
     */
    suspend fun load() {
        val steps = Steps("sounds")
        // However long that takes: a garden that comes slowly needs all the memory there is.
        while (!(if (Visit.inside) Visit.arrived else Visit.tableStands)) delay(100)
        fetch(SCORE)
        ready = true
        if (on) startScore()
        steps.done("score")
    }

    private suspend fun loadTheRest() {
        waitUntil { !Visit.models.busy && calm() && !Memory.short }
        // What the hand does comes first: the birds can wait, a silent knock cannot.
        fetch(effects + (LOOPS - SCORE))
        Log.i(TAG, "sounds ready: ${voices.size} of ${effects.size + LOOPS.size}")
    }

    /** Whatever happens, there is sound in the end. */
    private suspend fun waitUntil(so: () -> Boolean) {
        withTimeoutOrNull(LONGEST_WAIT) { while (!so()) delay(100) }
    }

    private suspend fun fetch(names: List<String>) {
        for (name in names) {
            // A few frames between two sounds, or the garden stands still all the while.
            delay(BREATH)
            try {
                val resource = recording(name)
                val source = Entity()
                // The volumes are set by hand, for a table within reach and for a garden around the player: the other
                // mode, INVERSE_SQUARED, does not say from which distance on it counts. See [heardFrom].
                source.components.set(
                    ObjectAudioComponent(distanceAttenuationMode = DistanceAttenuationMode.FIXED)
                )
                // The panel stands still while the table turns.
                (if (name == Sound.PAGE.file) still else garden).addChild(source)
                if (name in SCORE) source.position = score
                val player = source.prepareAudio(resource) ?: continue
                if (name in LOOPS) player.setLoop(true)
                voices[name] = Voice(source, player)
                if (name in LOOPS) settle(things)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "no sound $name", e)
            }
        }
    }

    /** Takes every loop softly to the volume it should have, for as long as the game is open. */
    suspend fun glide() = coroutineScope {
        launch { loadTheRest() }
        while (true) {
            delay(GLIDE_STEP)
            if (!on || !ready) continue
            val hush = if (SystemClock.uptimeMillis() < hushedUntil) HUSHED else 1f
            for (name in LOOPS) {
                val voice = voices[name] ?: continue
                val shade = if (shaded && name in SHY) SUNK else 1f
                val goal = (goals[name] ?: 0f) * (if (name in SCORE) hush else shade) * voice.near
                // The score plays on unheard, to stay in time. A bird or a bee just comes and goes.
                if (name !in SCORE && !voice.playing && goal > 0f) start(voice)
                if (voice.volume == goal) continue
                val step = (goal - voice.volume) * GLIDE
                voice.volume = if (abs(step) < 0.0005f) goal else voice.volume + step
                quietly { voice.player.setVolume(voice.volume) }
                if (name !in SCORE && voice.volume == 0f) stop(voice)
            }
        }
    }

    /**
     * The score and the life of the garden follow the sun and the beds. [day] goes from 0 at sunrise
     * to 1 at sunset, and [happyShare] from 0 to 1, when every bed is happy.
     */
    fun follow(day: Float, happyShare: Float) {
        val now = day.coerceIn(0f, 1f)
        val height = sin(PI.toFloat() * now)
        val noon = ramp(height, 0.45f, 0.9f)
        // Sine and cosine keep the loudness level while one stem hands over to the next. At midday only
        // the noon stem is heard, so that is where dawn can become dusk.
        val low = cos(noon * PI.toFloat() / 2)
        val heat = ramp(height, 0.6f, 0.95f)
        val evening = ramp(now, 0.72f, 0.95f)
        goals =
            mapOf(
                "dawn" to if (now < 0.5f) low else 0f,
                "noon" to sin(noon * PI.toFloat() / 2),
                "dusk" to if (now < 0.5f) 0f else low,
                "company" to ramp(happyShare, 0f, 0.5f),
                "full" to ramp(happyShare, 0.5f, 1f),
                "wind" to 0.7f + 0.3f * height,
                "birds" to maxOf(1f - ramp(now, 0.15f, 0.5f), 0.25f) * (1 - evening),
                "bees" to heat,
                "cicadas" to ramp(height, 0.8f, 1f),
                "crickets" to evening,
            )
    }

    /** Tells what stands where: a tree sounds unlike a shed, and its birds go where it goes. */
    fun settle(things: List<Thing>) {
        this.things = things
        val tree = things.firstOrNull { it.kind == Kind.TREE }
        // Without a tree the birds sit on the tallest thing there is.
        val perch = tree ?: things.maxByOrNull { it.kind.height }
        val bed = things.firstOrNull { it.kind == Kind.BED }
        put("birds", perch?.let { Vec(it.x, it.kind.height, it.z) } ?: Vec(-4.0, 3.0, -4.0))
        put("wind", tree?.let { Vec(it.x, it.kind.height * 0.7, it.z) } ?: Vec(-4.0, 2.0, 0.0))
        put("bees", bed?.let { Vec(it.x, 0.6, it.z) } ?: Vec(0.0, 0.6, 0.0))
        put("cicadas", Vec(-4.5, 0.5, -4.5))
        put("crickets", Vec(4.0, 0.1, 4.0))
    }

    /** The player has another place in the garden now. */
    fun hearFrom(at: Vec) {
        if (at == ear) return
        ear = at
        settle(things)
    }

    fun play(sound: Sound, at: Vector3 = Vector3.ZERO) {
        if (sound == Sound.SOLVED) hushedUntil = SystemClock.uptimeMillis() + HUSH
        when (sound) {
            Sound.PICK,
            Sound.PUT -> {
                // Two of each, in turn, so that the same gesture never sounds quite the same twice.
                other = !other
                play("${sound.file}_${touched(at)}${if (other) 1 else 0}", at)
            }
            Sound.PAGE -> play(sound.file, PANEL_SIDE)
            else -> play(sound.file, at)
        }
    }

    /** The light has changed over a place at [at]. Never into the flourish of a solved garden. */
    fun feel(felt: Felt, at: Vector3) {
        if (SystemClock.uptimeMillis() < hushedUntil) return
        play(if (felt == Felt.COOL) Sound.COOL else Sound.WARM, at)
    }

    fun playSun(step: Int, at: Vector3) = play(sunNote(step), at)

    /** Something small has flown up out of the leaves. */
    fun rustle(at: Vector3) = play(RUSTLE, at)

    fun turn(on: Boolean) {
        if (on == this.on) return
        this.on = on
        if (!on) voices.values.forEach(::stop) else if (ready) startScore()
    }

    fun close() {
        on = false
        ready = false
        voices.values.forEach {
            stop(it)
            quietly { it.player.close() }
        }
        voices.clear()
    }

    /** All stems start together, silent. They are 40 or 20 seconds long, so they stay together. */
    private fun startScore() = SCORE.mapNotNull(voices::get).forEach(::start)

    private fun start(voice: Voice) {
        voice.volume = 0f
        voice.playing = true
        quietly {
            voice.player.setVolume(0f)
            voice.player.play()
        }
    }

    private fun stop(voice: Voice) {
        voice.volume = 0f
        voice.playing = false
        quietly { voice.player.stop() }
    }

    private fun play(name: String, at: Vector3) {
        if (!on) return
        val voice = voices[name] ?: return
        quietly {
            voice.source.position = at
            voice.player.stop()
            // The flourish is music, and everywhere.
            if (ear != null) voice.player.setVolume(if (name == Sound.SOLVED.file) 1f else heardFrom(at * (1 / metre)))
            voice.player.play()
        }
    }

    private fun put(name: String, spot: Vec) {
        val voice = voices[name] ?: return
        voice.source.position = spot.metres() * metre
        // The wind is all around, wherever it rustles.
        if (name != "wind") voice.near = heardFrom(spot.metres())
    }

    /** How loud something at [spot], in garden metres, is to the [ear]. */
    private fun heardFrom(spot: Vector3): Float {
        val ear = ear ?: return 1f
        return nearness((spot - ear.metres()).length().toDouble()).toFloat()
    }

    /** What the thing nearest to [at] is made of. */
    private fun touched(at: Vector3): String {
        val spot = at * (1 / metre)
        val thing = things.minByOrNull { (it.x - spot.x) * (it.x - spot.x) + (it.z - spot.z) * (it.z - spot.z) }
        return when (thing?.kind) {
            Kind.TREE -> "leaves"
            Kind.BED -> "clay"
            else -> "wood"
        }
    }

    /** The sound engine may refuse. That is worth a line in the log, never the game. */
    private inline fun quietly(act: () -> Unit) {
        try {
            act()
        } catch (e: Exception) {
            Log.w(TAG, "a sound failed", e)
        }
    }
}

/**
 * A recording stays for as long as the app runs, like the shapes that are [kept]: the table and the garden play the
 * same ones, and one of the two comes with every trip. Whoever leaves in the middle of this leaves nothing behind.
 */
private suspend fun recording(name: String): AudioResource {
    keptAlready<AudioResource>("sound $name")?.let { return it }
    val fresh =
        withContext(Dispatchers.IO + NonCancellable) {
            AudioResource.load(name, "asset://audio/$name.wav", LoadType.FROM_ASSETS)
        }
    // The table and the garden may both have been at it.
    val one = kept("sound $name") { fresh }
    if (one !== fresh) fresh.close()
    currentCoroutineContext().ensureActive()
    return one
}

/** The score and the life of the garden go with the hour and the beds, for as long as this runs. */
suspend fun Sounds.follow(game: Game) =
    snapshotFlow {
            val day = if (game.sun.dayLength > 0) (game.hour - game.sun.sunrise) / game.sun.dayLength else 0.5
            val wishes = game.garden.beds.size * game.level.seasons.size
            day.toFloat() to if (wishes > 0) game.happy.size.toFloat() / wishes else 0f
        }
        .collect { (day, happyShare) -> follow(day, happyShare) }

/** One note for each step of the sun's climb, from [where] the sun is. */
suspend fun Sounds.singWithSun(game: Game, where: () -> Vector3) {
    var last = game.hour
    snapshotFlow { game.sun.step(game.hour, SUN_NOTES) }
        .drop(1)
        .collect { step ->
            // A hand that trembles between two notes plays only one.
            if (abs(game.hour - last) > 0.1) {
                playSun(step, where())
                last = game.hour
            }
        }
}

private val Sound.file
    get() = name.lowercase()

private fun sunNote(step: Int) = "sun$step"

/** Goes softly from 0 at [from] to 1 at [to]. */
private fun ramp(value: Float, from: Float, to: Float): Float {
    val x = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

private const val TAG = "SixHours"

private val SCORE = listOf("dawn", "noon", "dusk", "company", "full")
private val LOOPS = SCORE + listOf("wind", "birds", "bees", "cicadas", "crickets")
private val TOUCHES =
    listOf(Sound.PICK, Sound.PUT).flatMap { touch ->
        listOf("wood", "clay", "leaves").flatMap { listOf("${touch.file}_${it}0", "${touch.file}_${it}1") }
    }
private val EFFECTS =
    TOUCHES + (Sound.entries - Sound.PICK - Sound.PUT).map { it.file } + List(SUN_NOTES, ::sunNote)

private const val RUSTLE = "pick_leaves0"

/** Who falls quiet when a shadow comes, and what is left of them. */
private val SHY = setOf("birds", "bees")
private const val SUNK = 0.25f

/** The panel stands to the right of the garden. */
private val PANEL_SIDE = Vector3(0.3f * DRAWN, 0f, 0f)

/** Between two sounds that are loaded, and the longest wait for anything else to be finished, in milliseconds. */
private const val BREATH = 120L
private const val LONGEST_WAIT = 20_000L

/** Every 40 ms a volume goes this part of the way that is left: a change takes about a second. */
private const val GLIDE_STEP = 40L
private const val GLIDE = 0.12f

/** The score steps back while the solved flourish plays. */
private const val HUSHED = 0.35f
private const val HUSH = 2800L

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
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.Felt
import sixhours.Kind
import sixhours.Land
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.Voice
import sixhours.Wind
import sixhours.isHeard
import sixhours.musicHeard
import sixhours.nearness
import sixhours.windHeard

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

    /** The last thing the player does in the last scene. */
    SEEN,

    /** A shadow reaches somebody, and leaves again. See ShadeSense.kt. */
    COOL,
    WARM,

    /** The cat, when somebody strokes him. */
    PURR,
}

/** The sun has one note for each step of its climb. */
const val SUN_NOTES = 8

/**
 * The voice of one garden, on the table or at full size. Places are in the space of [garden], where one metre
 * of the simulation is [metre] long. The panel's page turns in [still], which does not turn with the garden.
 * [score] is where the music comes from, and only [effects] are loaded besides the loops, once it is [calm].
 * For an [ear] that is in one place of the garden, what happens further away is softer. Whoever draws the wind tells
 * how strong the [gust] is. Who lives in the garden, and when they are heard, is in Voices.kt in core.
 */
class Sounds(
    private val garden: Entity,
    private val still: Entity,
    private val metre: Float,
    private val score: Vector3 = Vector3.ZERO,
    private val effects: List<String> = EFFECTS,
    private var ear: Vec? = null,
    private val calm: () -> Boolean = { true },
    private val gust: (() -> Double)? = null,
    /** Whether a frame may be held up now for a sound. */
    private val mayLoad: () -> Boolean = { !Visit.onTheWay && if (Visit.inside) Visit.arrived else Visit.tableStands },
    /** Waits for a moment in which nobody notices that a picture stands still, one for each part of the score. Without it the score comes first. */
    private val quiet: (suspend () -> Unit)? = null,
) {
    private class Player(val source: Entity, val player: AudioPlayerController) {
        var volume = 0f

        /** The volume that the player was last told: see [isHeard]. */
        var told = -1f
        var playing = false

        /** What the distance leaves of it. */
        var near = 1f

        /** How often it was heard, for one that rests, and how many seconds it has been silent and will be. */
        var turns = 0
        var silent = 0.0
        var rests = 0.0
    }

    private val voices = mutableMapOf<String, Player>()
    private var things = emptyList<Thing>()

    /** How loud each loop should be. [glide] takes it there. */
    private var goals = emptyMap<String, Float>()
    private var on = false
    private var ready = false

    /** Whether all of the score is here. Its parts have to begin together. */
    private var scored = false
    private var hushedUntil = 0L
    private var hush = HUSHED

    /** Whose garden it is: they are loaded once they have a chance to be heard. */
    private val here = MutableStateFlow(emptyList<Voice>())
    private var land = Land.TOULON
    private var today: Sun? = null
    private var played = 0.0
    private val chance = Random(SystemClock.uptimeMillis())
    private var other = false

    /** Whether the score is wanted. Without it, it plays on unheard, and so comes back in time. */
    var music = true

    /** The birds and the bees fall quiet in the shade. */
    var shaded = false

    /** The same while the player's own hand takes the light of a bed. */
    var underHand = false

    /**
     * A game without sound is still a game, so a sound that cannot be loaded is only left out.
     *
     * Each one holds the main thread for a sixth of a second in the emulator, and so every picture too. So nothing
     * is loaded before the player sees a garden, nor while one grows around them: then the score, and the rest with [glide].
     */
    suspend fun load() {
        val steps = Steps("sounds")
        // However long that takes: a garden that comes slowly needs all the memory there is.
        while (!mayLoad()) delay(100)
        ready = true
        if (quiet == null) loadScore(steps)
    }

    private suspend fun loadScore(steps: Steps) {
        fetch(SCORE, quiet)
        scored = true
        if (on) startScore()
        steps.done("score")
    }

    private suspend fun loadTheRest() {
        waitUntil { !Visit.models.busy && calm() && !Memory.short }
        coroutineScope {
            if (quiet != null) launch { loadScore(Steps("music")) }
            // What the hand does comes first: the birds can wait, a silent knock cannot.
            fetch(effects)
        }
        Log.i(LOG, "sounds ready: ${voices.size} of ${effects.size + SCORE.size}")
        // Another garden may be in another country. Nobody waits for its birds, and a hand on the date may still go on.
        here.collectLatest { them ->
            val missing = them.map { it.file } - voices.keys
            if (missing.isEmpty()) return@collectLatest
            delay(SETTLES)
            waitUntil { !Visit.models.busy && calm() && !Memory.short && !Visit.game.holding }
            fetch(missing)
            Log.i(LOG, "heard in $land: ${them.joinToString { it.file }}")
        }
    }

    /** Whatever happens, there is sound in the end. */
    private suspend fun waitUntil(so: () -> Boolean) {
        withTimeoutOrNull(LONGEST_WAIT) { while (!so()) delay(100) }
    }

    private suspend fun fetch(names: List<String>, wait: (suspend () -> Unit)? = null) {
        for (name in names) {
            // A few frames between two sounds, or the garden stands still all the while.
            delay(BREATH)
            while (!mayLoad()) delay(100)
            wait?.invoke()
            try {
                val start = SystemClock.elapsedRealtime()
                val resource = recording(name)
                val here = SystemClock.elapsedRealtime()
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
                if (FrameMeter.on) Log.i(LOG, "sound $name: ${here - start} ms to read, ${SystemClock.elapsedRealtime() - here} ms to prepare")
                val life = LIFE[name]
                if (name in SCORE || life != null && life.rests == null) player.setLoop(true)
                val voice = Player(source, player)
                // Not all at once, the moment they are there.
                if (life?.rests != null) voice.rests = life.rest(1.0, chance.nextDouble()) * chance.nextDouble()
                voices[name] = voice
                if (life != null) settle(things)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG, "no sound $name", e)
            }
        }
    }

    /** Takes everything that lasts softly to the volume it should have, for as long as the game is open. */
    suspend fun glide() = coroutineScope {
        launch { loadTheRest() }
        while (true) {
            delay(GLIDE_STEP)
            if (!on || !ready) continue
            played += GLIDE_STEP / 1000.0
            val hush = if (SystemClock.uptimeMillis() < hushedUntil) hush else 1f
            val score = if (music) musicHeard(played).toFloat() * hush else 0f
            for (name in SCORE) voices[name]?.let { glide(it, (goals[name] ?: 0f) * score) }
            for ((name, life) in LIFE) {
                val voice = voices[name] ?: continue
                val shade = if ((shaded || underHand) && life !in BOLD) SUNK else 1f
                val goal = (goals[name] ?: 0f) * shade * voice.near * if (life == Voice.WIND) wind() else 1f
                if (life.rests != null) takeTurns(life, voice, goal)
                // The score plays on unheard, to stay in time. A bee just comes and goes.
                else if (!voice.playing && goal > 0f) start(voice)
                if (life.rests == null || voice.silent < life.seconds) glide(voice, goal)
                if (goal == 0f && voice.volume == 0f && voice.playing) stop(voice)
            }
        }
    }

    private fun glide(voice: Player, goal: Float) {
        if (voice.volume == goal) return
        val step = (goal - voice.volume) * GLIDE
        voice.volume = if (abs(step) < 0.0005f) goal else voice.volume + step
        if (!isHeard(voice.told, voice.volume, goal)) return
        voice.told = voice.volume
        quietly { voice.player.setVolume(voice.volume) }
    }

    /** One that sings now and then: its song, a rest, and its song again, maybe from somewhere else. */
    private fun takeTurns(life: Voice, voice: Player, goal: Float) {
        voice.silent += GLIDE_STEP / 1000.0
        if (goal < FAINTEST_SONG || voice.silent < voice.rests) return
        voice.turns++
        voice.silent = 0.0
        // The rest begins when the song is over.
        voice.rests = life.seconds + life.rest((goals[life.file] ?: 1f).toDouble(), chance.nextDouble())
        put(life, voice)
        voice.volume = goal
        voice.told = goal
        voice.playing = true
        quietly {
            voice.player.stop()
            voice.player.setVolume(goal)
            voice.player.play()
        }
    }

    /** As strong as it is drawn at full size. On the table only the crown of a tree stirs, and it has a wind of its own. */
    private fun wind(): Float =
        windHeard(gust?.invoke() ?: Wind.of(land).strength(0.0, SystemClock.uptimeMillis() / 1000.0)).toFloat()

    /** The score follows the sun and the beds, and those who live there the hour under this [sun]. [happyShare] is 1 when every bed is happy. */
    fun follow(land: Land, sun: Sun, hour: Double, happyShare: Float) {
        val now = if (sun.dayLength > 0) ((hour - sun.sunrise) / sun.dayLength).toFloat().coerceIn(0f, 1f) else 0.5f
        val height = sin(PI.toFloat() * now)
        val noon = ramp(height, 0.45f, 0.9f)
        // Sine and cosine keep the loudness level while one stem hands over to the next. At midday only
        // the noon stem is heard, so that is where dawn can become dusk.
        val low = cos(noon * PI.toFloat() / 2)
        if (sun !== today) {
            today = sun
            this.land = land
            here.value = Voice.on(land, sun)
        }
        goals =
            mapOf(
                "dawn" to if (now < 0.5f) low else 0f,
                "noon" to sin(noon * PI.toFloat() / 2),
                "dusk" to if (now < 0.5f) 0f else low,
                "company" to ramp(happyShare, 0f, 0.5f),
                "full" to ramp(happyShare, 0.5f, 1f),
            ) + here.value.associate { it.file to it.loudness(land, sun, hour).toFloat() }
    }

    /** Tells what stands where. */
    fun settle(things: List<Thing>) {
        this.things = things
        for ((name, life) in LIFE) voices[name]?.let { put(life, it) }
    }

    /** The player has another place in the garden now. */
    fun hearFrom(at: Vec) {
        if (at == ear) return
        ear = at
        settle(things)
    }

    fun play(sound: Sound, at: Vector3 = Vector3.ZERO) {
        if (sound == Sound.SOLVED) stepBack(HUSH, HUSHED)
        // It has chords of its own.
        if (sound == Sound.SEEN) stepBack(HUSH_FOR_LAST, 0f)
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

    /** The score makes room, and then those who live there are the first to say something. */
    private fun stepBack(milliseconds: Long, to: Float) {
        hushedUntil = SystemClock.uptimeMillis() + milliseconds
        hush = to
        for ((name, life) in LIFE) {
            val voice = voices[name] ?: continue
            // Whoever sings just now is not interrupted.
            if (life.rests != null && voice.silent > life.seconds) voice.rests = voice.silent + ANSWERS + chance.nextDouble()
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
        if (!on) voices.values.forEach(::stop) else if (scored) startScore()
    }

    fun close() {
        on = false
        ready = false
        scored = false
        voices.values.forEach {
            stop(it)
            quietly { it.player.close() }
        }
        voices.clear()
    }

    /** All stems start together, silent. They are 40 or 20 seconds long, so they stay together. */
    private fun startScore() = SCORE.mapNotNull(voices::get).forEach(::start)

    private fun start(voice: Player) {
        voice.volume = 0f
        voice.told = 0f
        voice.playing = true
        quietly {
            voice.player.setVolume(0f)
            voice.player.play()
        }
    }

    private fun stop(voice: Player) {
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
            if (ear != null) voice.player.setVolume(if (name == Sound.SOLVED.file || name == Sound.SEEN.file) 1f else heardFrom(at * (1 / metre)))
            voice.player.play()
        }
    }

    private fun put(life: Voice, voice: Player) {
        val spot = life.spot(things, voice.turns).metres()
        quietly { voice.source.position = spot * metre }
        // The wind is all around, wherever it rustles.
        if (life != Voice.WIND) voice.near = heardFrom(spot)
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
            Log.w(LOG, "a sound failed", e)
        }
    }
}

/**
 * A recording stays for as long as the app runs, like the shapes that are [kept]: the table and the garden play the
 * same ones, and one of the two comes with every trip. Whoever leaves in the middle of this leaves nothing behind.
 */
private suspend fun recording(name: String): AudioResource {
    keptAlready<AudioResource>("sound $name")?.let { return it }
    val fresh = notLost { AudioResource.load(name, "asset://audio/$name.wav", LoadType.FROM_ASSETS) }
    // The table and the garden may both have been at it.
    val one = kept("sound $name") { fresh }
    if (one !== fresh) fresh.close()
    currentCoroutineContext().ensureActive()
    return one
}

/** The score and the life of the garden go with the hour and the beds, for as long as this runs. */
suspend fun Sounds.follow(game: Game) =
    snapshotFlow {
            val wishes = game.garden.beds.size * game.level.seasons.size
            Triple(game.sun, game.hour, game.level.place.land) to if (wishes > 0) game.happy.size.toFloat() / wishes else 0f
        }
        .collect { (now, happyShare) -> follow(now.third, now.first, now.second, happyShare) }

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

internal val Voice.file
    get() = name.lowercase()

private fun sunNote(step: Int) = "sun$step"

/** Goes softly from 0 at [from] to 1 at [to]. */
private fun ramp(value: Float, from: Float, to: Float): Float {
    val x = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}


private val SCORE = listOf("dawn", "noon", "dusk", "company", "full")
private val LIFE = Voice.entries.associateBy { it.file }
private val TOUCHES =
    listOf(Sound.PICK, Sound.PUT).flatMap { touch ->
        listOf("wood", "clay", "leaves").flatMap { listOf("${touch.file}_${it}0", "${touch.file}_${it}1") }
    }
private val EFFECTS =
    TOUCHES + (Sound.entries - Sound.PICK - Sound.PUT - Sound.SEEN).map { it.file } + List(SUN_NOTES, ::sunNote)

/** The last scene has a sound that nobody needs before. */
internal val LAST_EFFECTS = EFFECTS + Sound.SEEN.file

private const val RUSTLE = "pick_leaves0"

/** The birds and the bees fall quiet when a shadow comes, and this is left of them. These do not mind it. */
private val BOLD = setOf(Voice.WIND, Voice.CRICKETS, Voice.FROGS, Voice.SCOPS, Voice.OWL)
private const val SUNK = 0.25f

/** Nobody begins to sing who could hardly be heard. */
private const val FAINTEST_SONG = 0.04f

/** The panel stands to the right of the garden. */
private val PANEL_SIDE = Vector3(0.3f * DRAWN, 0f, 0f)

/** Between two sounds that are loaded, and the longest wait for anything else to be finished, in milliseconds. */
private const val BREATH = 120L
private const val LONGEST_WAIT = 20_000L

/** So long nothing may change before the voices of another place are loaded. */
private const val SETTLES = 1200L

/** Every 40 ms a volume goes this part of the way that is left: a change takes about a second. */
private const val GLIDE_STEP = 40L
private const val GLIDE = 0.12f

/** The score steps back while the solved flourish plays. */
private const val HUSHED = 0.35f
private const val HUSH = 4600L

/** Nothing else is music while the last scene has its own. */
private const val HUSH_FOR_LAST = 12_500L

/** The first birds are back so many seconds after the player has solved a garden: into the long chord. */
private const val ANSWERS = 2.4

package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every sound comes from where it happens: the sun, the bed, the shed. tools/make_sounds.py makes them. */
enum class Sound {
    PICK,
    PUT,
    TURN,
    TABLE,
    HAPPY,
    UNHAPPY,
    SOLVED,
}

/** The sun has one note for each step of its climb. */
const val SUN_NOTES = 8

class Sounds(private val scene: Scene) {
    private val sources = mutableMapOf<String, Pair<Entity, AudioPlayerController>>()
    private val resources = mutableListOf<AudioResource>()
    private var on = false

    /** A game without sound is still a game, so a sound that cannot be loaded is only left out. */
    suspend fun load() {
        val names = Sound.entries.map { it.file } + List(SUN_NOTES, ::sunNote) + GARDEN
        for (name in names) {
            try {
                val resource =
                    withContext(Dispatchers.IO) {
                        AudioResource.load(name, "asset://audio/$name.wav", LoadType.FROM_ASSETS)
                    }
                resources += resource
                val source = Entity()
                // The volumes are set by hand for a table within reach, so distance does not change them.
                source.components.set(
                    ObjectAudioComponent(distanceAttenuationMode = DistanceAttenuationMode.FIXED)
                )
                scene.table.addChild(source)
                source.prepareAudio(resource)?.let { sources[name] = source to it }
            } catch (e: Exception) {
                Log.w(TAG, "no sound $name", e)
            }
        }
        Log.i(TAG, "sounds ready: ${sources.size} of ${names.size}")
        sources[GARDEN]?.second?.apply {
            setLoop(true)
            setVolume(GARDEN_VOLUME)
        }
        if (on) startGarden()
    }

    fun play(sound: Sound, at: Vector3 = Vector3.ZERO) = play(sound.file, at)

    fun playSun(step: Int) = play(sunNote(step), scene.sunPosition)

    fun turn(on: Boolean) {
        if (on == this.on) return
        this.on = on
        if (on) startGarden() else sources.values.forEach { it.second.stop() }
    }

    fun close() {
        on = false
        sources.values.forEach { (_, player) ->
            player.stop()
            player.close()
        }
        sources.clear()
        resources.forEach { it.close() }
        resources.clear()
    }

    private fun startGarden() {
        val playing = sources[GARDEN]?.second?.play()
        Log.i(TAG, "garden sound: $playing")
    }

    private fun play(name: String, at: Vector3) {
        if (!on) return
        val (source, player) = sources[name] ?: return
        source.position = at
        player.stop()
        Log.i(TAG, "sound $name: ${player.play()}")
    }

    private val Sound.file
        get() = name.lowercase()

    private fun sunNote(step: Int) = "sun$step"
}

private const val TAG = "SixHours"
private const val GARDEN = "garden"
private const val GARDEN_VOLUME = 0.35f

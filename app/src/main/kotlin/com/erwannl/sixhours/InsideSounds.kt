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

private const val AIR = "garden"

/** Birds and wind around the player, and the notes of the sun: the table's own sounds, heard from inside. */
class InsideSounds(private val land: Entity) {
    private val players = mutableMapOf<String, Pair<Entity, AudioPlayerController>>()
    private val resources = mutableListOf<AudioResource>()
    private var on = false

    /** A garden without sound is still a garden, so a sound that cannot be loaded is only left out. */
    suspend fun load() {
        for (name in listOf(AIR) + List(SUN_NOTES) { "sun$it" }) {
            try {
                val resource =
                    withContext(Dispatchers.IO) {
                        AudioResource.load(name, "asset://audio/$name.wav", LoadType.FROM_ASSETS)
                    }
                resources += resource
                val source = Entity()
                source.components.set(ObjectAudioComponent(distanceAttenuationMode = DistanceAttenuationMode.FIXED))
                land.addChild(source)
                source.prepareAudio(resource)?.let { players[name] = source to it }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w("SixHours", "no sound $name inside", e)
            }
        }
        players[AIR]?.second?.apply {
            setLoop(true)
            setVolume(0.5f)
            if (on) play()
        }
    }

    fun turn(on: Boolean) {
        if (on == this.on) return
        this.on = on
        if (on) players[AIR]?.second?.play() else players.values.forEach { it.second.stop() }
    }

    fun playSun(step: Int, at: Vector3) {
        if (!on) return
        val (source, player) = players["sun$step"] ?: return
        source.position = at
        player.stop()
        player.play()
    }

    fun close() {
        on = false
        players.values.forEach { (_, player) ->
            player.stop()
            player.close()
        }
        players.clear()
        resources.forEach { it.close() }
        resources.clear()
    }
}

package com.erwannl.sixhours

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlinx.coroutines.CancellationException

/** The part of a house that lies a few millimetres before its walls, and carries nothing but shade. */
internal const val WALL_SHADE = "wall_shade"

/**
 * Lays the soft shade on the walls of [house] that eaves, shutters and sills leave there at every hour. A wall wears a
 * picture that repeats, so this has one of its own: see weathering in models/buildings.py. Whoever copies the house
 * copies this too. Without its picture the part stays unseen. Gives back what it is painted with.
 */
internal suspend fun shadeWalls(house: Entity, name: String, assets: AssetManager?): Material? {
    val skin = house.part(WALL_SHADE) ?: return null
    val paint =
        shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply {
            setDepthWrite(false)
            setOpacity(0f)
        }
    skin.paint(paint)
    skin.shadows()
    val file = "${name.model}_shade.png"
    try {
        val picture =
            keptAlready<TextureResource>(file)
                ?: notLost { assets?.open("models/$file")?.use { TextureResource.create(BitmapFactory.decodeStream(it)) } }?.let { made ->
                        // The house of the table and the one at full size may both have been at it.
                        kept(file) { made }.also { if (it !== made) made.close() }
                    }
                ?: return paint
        paint.setBaseColorTexture(picture)
        paint.setOpacity(1f)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SixHours", "no shade on the walls of $name", e)
    }
    return paint
}

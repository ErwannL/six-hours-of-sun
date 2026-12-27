package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlin.math.roundToInt
import sixhours.EYE_HEIGHT
import sixhours.Head
import sixhours.Vec
import sixhours.softly

/** Just beyond the page with the hour: what the player holds on to and reads never gets darker. In metres. */
private const val SHADE_AWAY = 0.95f

/** From here to there it gets darker, in degrees from straight ahead: to the sides, and above the horizon. */
private const val CLEAR_ASIDE = 24.0
private const val DARK_ASIDE = 62.0
private const val CLEAR_ABOVE = 24.0
private const val DARK_ABOVE = 60.0

/** So many steps from clear to dark: each one waits for the render thread. */
private const val SHADES = 25

/**
 * Darkens the edges of the view while the garden moves with the player or grows, and leaves the middle clear. It turns with
 * the player's head, but only from side to side: the system tells of the head a moment late, and a soft edge hides that.
 */
class Blinkers(private val room: Entity) {
    private val paint = shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply {
        setDepthWrite(false)
        setOpacity(0f)
        setBaseColorTexture(kept("blinkers") { TextureResource.create(shade()) })
    }
    private val dome =
        ModelEntity(kept("dome of the blinkers") { domeMesh(SHADE_AWAY, "blinkers", lowest = -90) }, paint).apply {
            shadows(casts = false, receives = false)
            enabled = false
            room.addChild(this)
        }
    private var drawn = 0

    /** [dark] goes from 0 to 1. The [head] is as the stage of the garden has it, if anybody knows. */
    fun show(dark: Double, head: Head?) {
        if (!paint.valid || !dome.valid) return
        val next = (dark * SHADES).roundToInt()
        if (next != drawn) {
            if ((next == 0) != (drawn == 0)) dome.enabled = next > 0
            drawn = next
            paint.setOpacity(next / SHADES.toFloat())
        }
        if (next == 0) return
        dome.position = (head?.at ?: Vec(0.0, EYE_HEIGHT, 0.0)).metres()
        dome.quaternion = aboutY(head?.turn?.toFloat() ?: 0f)
    }

    /** After the entities are gone. */
    fun close() {
        if (paint.valid) paint.close()
    }

    /** Laid around the dome like the picture of the sky: straight ahead at both ends, and straight up in the top row. */
    private fun shade(): Bitmap {
        val wide = 96
        val high = 48
        val dots =
            IntArray(wide * high) { i ->
                val around = 360.0 * (i % wide) / (wide - 1)
                val aside = minOf(around, 360 - around)
                val above = 90.0 * (1 - (i / wide) / (high - 1.0))
                val dark = maxOf(softly((aside - CLEAR_ASIDE) / (DARK_ASIDE - CLEAR_ASIDE)), softly((above - CLEAR_ABOVE) / (DARK_ABOVE - CLEAR_ABOVE)))
                ((dark * 255).roundToInt() shl 24) or 0x0B1512
            }
        return Bitmap.createBitmap(dots, wide, high, Bitmap.Config.ARGB_8888)
    }
}

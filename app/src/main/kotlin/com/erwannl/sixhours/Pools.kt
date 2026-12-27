package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import sixhours.DUSK
import sixhours.Garden
import sixhours.LAWN_DOTS
import sixhours.SunMap
import sixhours.happyPlaces
import sixhours.poolPicture

/** How strong the light gets in how many steps: each one waits for the render thread. */
private const val STEPS = 14

/** Just over the longest blades of the lawn, in metres of the garden. */
const val OVER_TABLE_GRASS = 0.130
const val OVER_TRUE_GRASS = 0.10

/**
 * The hours of sun of a whole day, on the lawn [turf] while something is in hand: the grass sinks into dusk, and light
 * is added to it where the sun comes. The grass itself, with every blade and the shadow of the hour, stays to be seen.
 */
class Pools(parent: Entity, metre: Float, over: Double, private val turf: PhysicallyBasedMaterial) {
    private val light = shining(0x000000, BlendingMode.ADD).apply { setDepthWrite(false) }
    private val sheet = ModelEntity(kept("ground") { groundMesh() }, light).shadows(casts = false, receives = false)
    private var picture: TextureResource? = null
    private var painted: Pair<SunMap, String?>? = null
    private var wanted = false
    private var strength = 0f
    private var drawn = 0
    private var closed = false

    init {
        sheet.scale = Vector3(metre, 1f, metre)
        sheet.position = Vector3(0f, (over * metre).toFloat(), 0f)
        sheet.enabled = false
        parent.addChild(sheet)
    }

    /** Lets the light of [map] lie on the lawn. For a bed that is [carried] it also says where that would be happy. */
    suspend fun show(grass: IntArray, garden: Garden, map: SunMap, carried: String?) {
        // A bed changes nothing about the light. So this is worked out when it is taken, and not again on its way.
        if (wanted && painted?.first === map && painted?.second == carried) return
        val bed = garden.beds.firstOrNull { it.id == carried }
        // A shed changes it with every step, and on its way nobody looks at single tufts.
        val side = if (bed != null) LAWN_DOTS else LAWN_DOTS / 2
        val dots = withContext(Dispatchers.Default) { poolPicture(map, grass, bed?.let { garden.happyPlaces(it, map) }, side) }
        // Not to be cancelled, or nobody would close what was made.
        val next =
            withContext(Dispatchers.Default + NonCancellable) {
                TextureResource.create(Bitmap.createBitmap(dots, side, side, Bitmap.Config.ARGB_8888))
            }
        if (closed) return next.close()
        light.setBaseColorTexture(next)
        picture?.close()
        picture = next
        painted = map to carried
        wanted = true
    }

    fun hide() {
        wanted = false
    }

    fun tick(seconds: Float) {
        val aim = if (wanted) 1f else 0f
        if (strength == aim && drawn == (aim * STEPS).toInt()) return
        strength += (aim - strength) * (1 - exp(-seconds * 7f))
        if (abs(aim - strength) < 0.02f) strength = aim
        val next = (strength * STEPS + 0.5f).toInt()
        if (next == drawn) return
        drawn = next
        val part = next / STEPS.toFloat()
        sheet.enabled = next > 0
        light.setBaseColor(Color4(part, part, part, 1f))
        fun dim(left: Double) = 1 - part * (1 - left.pow(2.2).toFloat())
        turf.setBaseColor(Color4(dim(DUSK.r), dim(DUSK.g), dim(DUSK.b), 1f))
    }

    /** After the entities are gone. */
    fun close() {
        closed = true
        listOfNotNull(light, picture).forEach { if (it.valid) it.close() }
    }
}

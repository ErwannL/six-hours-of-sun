package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import sixhours.AFTERGLOW
import sixhours.MELTS
import sixhours.TABLE_FOLLOWS
import sixhours.WELCOMES
import sixhours.farewell
import sixhours.gardenLeft
import sixhours.softly
import sixhours.sunHalo
import sixhours.welcome

/** How wide the light is in which the small garden goes, in metres: as wide as the garden, and half as much again. */
private const val WIDE = 1.5f

/** A round of soft light where the small garden stands, on the way back to the table. */
class Farewell(private val room: Entity) {
    private var light: ModelEntity? = null
    private val paint = lazy {
        shining(0x000000, BlendingMode.ADD).apply {
            setDepthWrite(false)
            setBaseColorTexture(kept("sunshine") { TextureResource.create(glowPicture(::sunHalo)) })
        }
    }

    fun show(seconds: Double, at: Vector3) {
        val round =
            light ?: ModelEntity(kept("light of the way back") { squareMesh(WIDE) }, paint.value).also {
                it.shadows(casts = false, receives = false)
                room.addChild(it)
                light = it
            }
        val strong = farewell(seconds).toFloat()
        round.enabled = strong > 0.01f
        // Before the garden, or it would lie in its own light.
        val way = Vector3(-at.x, 0f, -at.z).normalize()
        round.position = at + way * 0.35f + Vector3(0f, 0.12f + 0.1f * seconds.toFloat(), 0f)
        round.quaternion = aboutY(Math.toDegrees(atan2(way.x.toDouble(), way.z.toDouble())).toFloat())
        val size = 0.7f + 0.5f * softly(seconds / (MELTS + AFTERGLOW)).toFloat()
        round.scale = Vector3(size, size, size)
        paint.value.setBaseColor(Color4(1f * strong, 0.82f * strong, 0.52f * strong, 1f))
    }

    /** After the entities are gone. */
    fun close() {
        if (paint.isInitialized() && paint.value.valid) paint.value.close()
    }
}

/** The small garden melts into its light, and [showTable] is called when the table may come. Then the light goes too. */
suspend fun InsideScene.sayFarewell(showTable: () -> Unit) {
    var called = false
    val all = MELTS + AFTERGLOW
    animate(all) {
        val seconds = it * all
        vanish((seconds / MELTS).coerceAtMost(1.0), gardenLeft(seconds).toFloat())
        glow(seconds)
        if (!called && seconds >= TABLE_FOLLOWS) {
            called = true
            showTable()
        }
    }
}

/** How long the sky takes to hide a garden that is not small again, and then to go from the room, in seconds. */
private const val CLOSES = 0.4
private const val GOES = 0.7

/** The garden goes behind the sky, and [showTable] is called when the table may come. For whoever is not at their own place in it. */
suspend fun InsideScene.goBehindTheSky(showTable: () -> Unit) {
    animate(CLOSES) { sky.cover(it.toFloat()) }
    land.enabled = false
    showTable()
    sky.cover(0f)
    sky.appear(1f, 0f)
    animate(GOES) { sky.appear(1 - it.toFloat(), 0f) }
}

/** Golden light and petals over the table that has just come, until the player goes on: [busy]. */
suspend fun Scene.welcomeBack(busy: () -> Boolean) {
    try {
        animate(WELCOMES) { if (!busy()) celebrate((it * WELCOMES).toFloat() + 1f, welcome(it * WELCOMES).toFloat()) }
    } finally {
        if (!busy()) celebrate(0f, 0f)
        arriving = false
    }
}

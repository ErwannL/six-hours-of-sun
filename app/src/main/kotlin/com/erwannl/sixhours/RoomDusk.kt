package com.erwannl.sixhours

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sixhours.BEFORE_DUSK
import sixhours.BOWL_EYE
import sixhours.FIREFLIES
import sixhours.InTurn
import sixhours.Kind
import sixhours.RoomEvening
import sixhours.STARS
import sixhours.Spark
import sixhours.Thing
import sixhours.Tint
import sixhours.VOLUME
import sixhours.Vec
import sixhours.LIGHT_REACHES
import sixhours.bowl
import sixhours.bowlLook
import sixhours.drift
import sixhours.emberAt
import sixhours.evening
import sixhours.roomLook
import sixhours.softly
import sixhours.veilAt
import sixhours.windowLight
import sixhours.windowLightAt

/** Whether the player's own room takes the hour of the garden. A switch on the page, which is written down. */
object RoomDusk {
    private const val PREFERENCES = "comfort"
    private const val ON = "the room takes the hour"

    var on by mutableStateOf(true)
        private set

    /** Somebody who has turned off animations for the whole headset wants no room that changes either. */
    private var reduced = false

    val wanted
        get() = on && !reduced

    fun recall(context: Context) {
        on = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(ON, true)
        reduced = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    fun turn(context: Context) {
        on = !on
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(ON, on).apply()
    }
}

/** So many steps from noon to night, for the veil and for the rest: each one waits for the render thread. */
private const val VEIL_STEPS = 90
private const val STEPS = 24

/** So many while the dusk goes out in the colour it has. */
private const val LEFT_STEPS = 40

private const val VEIL = 0
private const val EMBER = 1
private const val NIGHT = 2

/** How strong the light of the sky behind the garden is, and that of the windows on the grass. */
private const val EMBER_LIGHT = 0.20f
private const val WINDOWS = 0.62f

/** The bowl alone, without the dusk all around, has less of that light: on a bright wall it would be a red stain. */
private const val BOWL_EMBER = 0.12f

/** How long the bowl takes to come when it has to do without the stage, in seconds. */
private const val BOWL_COMES = 1.5

/** Over the longest blades, and over the light of [Pools], in metres of the garden. */
private const val OVER_GRASS = OVER_TABLE_GRASS + 0.01

/** The dusk that hangs in the volume behind the garden: see core RoomDusk.kt. It has no hands and no shadows. */
private class DuskInVolume(private val scene: Scene) {
    val room = Entity().apply { enabled = false }
    private val nights = Entity().apply { enabled = false }
    private val sheets = List(2) { Entity() }
    private val swarms = List(2) { Entity() }

    private val veil = shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply { setDepthWrite(false); setOpacity(0f) }
    private val ember = light()
    private val star = light()
    private val fly = light()
    private val window = light()
    private val paints = listOf(veil, ember, star, fly, window)

    private val turns = InTurn(3)
    private val shown = intArrayOf(0, 0, 0)
    private var evening = 0.0
    private var left = 1.0
    private var house: Thing? = null
    private var time = 0.0
    private var swarm = 0

    /** How much of the bowl is there, from 0 to 1. None while the whole room has the dusk: see [RoomStage]. */
    private var alone = 0.0
    private var bowl: Entity? = null

    private fun light() = shining(0x000000, BlendingMode.ADD).apply { setDepthWrite(false) }

    /** The picture is the same for every table: after a trip it is still there. */
    private suspend fun painted(name: String, paint: () -> Bitmap): TextureResource =
        keptAlready(name) ?: withContext(Dispatchers.Default) { paint() }.let { kept(name) { TextureResource.create(it) } }

    /** One thing in a frame, while the garden goes on. */
    suspend fun make() {
        val steps = Steps("dusk over the room")
        // The middle is far back, for whatever is see-through is drawn from the back to the front.
        room.position = BEHIND
        withFrameNanos {}
        veil.setBaseColorTexture(painted("dusk", ::veilPicture))
        withFrameNanos {}
        ember.setBaseColorTexture(painted("ember", ::emberPicture))
        withFrameNanos {}
        window.setBaseColorTexture(painted("light of windows", ::windowPicture))
        withFrameNanos {}
        val glow = kept("spark") { TextureResource.create(glowPicture { far -> (exp(-(far * 3).pow(2)) * 0.9 + 0.16 * (1 - far).coerceAtLeast(0.0).pow(2)).coerceAtMost(1.0).pow(1 / 2.2) }) }
        star.setBaseColorTexture(glow)
        fly.setBaseColorTexture(glow)
        withFrameNanos {}
        val shape = kept("bowl of dusk") { bowlMesh() }
        room.addChild(ModelEntity(shape, veil).also { it.enabled = false; bowl = it })
        room.addChild(ModelEntity(shape, ember).at(0f, 0f, 0.004f))
        withFrameNanos {}
        nights.addChild(ModelEntity(kept("stars") { sparksMesh(STARS, "stars", BEHIND) }, star))
        swarms.forEachIndexed { i, it ->
            it.addChild(ModelEntity(kept("fireflies $i") { sparksMesh(FIREFLIES.filterIndexed { n, _ -> n % 2 == i }, "fireflies", BEHIND) }, fly))
            nights.addChild(it)
        }
        // Before the dusk itself, or that might be drawn over them.
        nights.position = Vector3(0f, 0f, BEFORE_DUSK.toFloat())
        room.addChild(nights)
        withFrameNanos {}
        val sheet = kept("sheet of light") { sheetMesh() }
        sheets.forEach {
            it.addChild(ModelEntity(sheet, window))
            it.enabled = false
            scene.table.addChild(it)
        }
        (sheets + room).forEach { it.shadows(casts = false, receives = false) }
        scene.root.addChild(room)
        steps.done("made")
    }

    /** Of the look of that [evening] so much is [left]. */
    fun show(evening: Double, left: Double, house: Thing?, seconds: Double) {
        val before = alone
        alone = (alone + if (RoomStage.bowl) seconds / BOWL_COMES else -seconds / BOWL_COMES).coerceIn(0.0, 1.0)
        if (alone != before && shown[VEIL] > 0) {
            turns.ask(VEIL)
            if (alone == 0.0 || alone == 1.0) turns.ask(EMBER)
        }
        if (evening != this.evening || left != this.left) {
            this.evening = evening
            this.left = left
            val look = roomLook(evening)
            val veil = (left * LEFT_STEPS).roundToInt().let { if (look.solid == 0.0 || it == 0) 0 else (evening * VEIL_STEPS).roundToInt() * (LEFT_STEPS + 1) + it }
            val steps = intArrayOf(veil, (look.ember * left * STEPS).roundToInt(), (look.night * left * STEPS).roundToInt())
            for (part in 0..2) if (steps[part] != shown[part]) {
                shown[part] = steps[part]
                turns.ask(part)
            }
        }
        turns.next()?.let(::tell)
        if (house != this.house) {
            this.house = house
            light(house)
        }
        if (shown[NIGHT] == 0) return
        time += seconds
        // One of the two in each frame: that is all that moves by itself.
        swarm = 1 - swarm
        swarms[swarm].position = drift(time, swarm).metres()
    }

    private fun tell(part: Int) {
        Told.one()
        val look = roomLook(evening)
        when (part) {
            VEIL -> {
                val on = shown[VEIL] > 0
                if (room.selfEnabled != on) room.enabled = on
                bowl?.let { if (it.selfEnabled != alone > 0) it.enabled = alone > 0 }
                if (alone == 0.0) return
                val over = bowlLook(evening)
                veil.setBaseColor(over.veil.asLight(1f))
                veil.setOpacity((over.solid * softly(alone) * left).toFloat())
            }
            EMBER -> ember.setBaseColor(EMBERS.asLight((if (RoomStage.bowl) BOWL_EMBER else EMBER_LIGHT) * (look.ember * left).toFloat()))
            NIGHT -> {
                val on = shown[NIGHT] > 0
                val night = (look.night * left).toFloat()
                if (nights.selfEnabled != on) {
                    nights.enabled = on
                    light(house)
                }
                star.setBaseColor(STARLIGHT.asLight(night))
                fly.setBaseColor(FIREFLY.asLight(night))
                window.setBaseColor(LAMPLIGHT.asLight(WINDOWS * night))
            }
        }
    }

    /** The light of the windows lies where the house stands. None while that is in the hand. */
    private fun light(house: Thing?) {
        val lit = house?.windowLight().orEmpty().takeIf { shown[NIGHT] > 0 }.orEmpty()
        sheets.forEachIndexed { i, sheet ->
            val it = lit.getOrNull(i)
            sheet.enabled = it != null
            if (it == null) return@forEachIndexed
            sheet.position = Vec(it.at.x, OVER_GRASS, it.at.z).onTable()
            sheet.quaternion = aboutY(it.turn.toFloat())
            sheet.scale = Vector3(SCALE, SCALE, (SCALE * it.deep / LIGHT_REACHES).toFloat())
        }
    }

    fun close() {
        (sheets + room).forEach { if (it.valid) it.destroy(true) }
        paints.forEach { if (it.valid) it.close() }
    }
}

/**
 * Lets the player's room follow the sun for as long as the table is on show. It waits until the garden [stands], and while
 * something else goes on that needs the room as it is, [away], the dusk goes. If any of it fails, it is made again, but not for ever.
 */
suspend fun roomTakesHour(context: Context, game: Game, scene: Scene, stands: suspend () -> Unit, away: () -> Boolean) {
    RoomDusk.recall(context)
    stands()
    repeat(TRIES) {
        followHour(game, scene, away)
        delay(TRIES_AGAIN)
    }
}

/** So many times the dusk is made, and so long after it has failed, in milliseconds. */
private const val TRIES = 3
private const val TRIES_AGAIN = 1000L

/** Returns only if it fails. */
private suspend fun followHour(game: Game, scene: Scene, away: () -> Boolean) {
    val dusk = DuskInVolume(scene)
    try {
        dusk.make()
        RoomStage.told.begins(scene)
        val room = RoomEvening()
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
            val aim = if (!RoomDusk.wanted || away() || AppSeen.paused) 0.0 else evening(scene.sunAt.y, game.sun.direction(12.0).y)
            // It waits for whoever carries it, and then comes softly: never first the one and then the other.
            val evening = room.tick(if (RoomStage.decided) aim else 0.0, seconds)
            RoomStage.told.says(scene, aim, evening, room.left)
            RoomStage.sees(aim, seconds)
            dusk.show(evening, room.left, game.garden.things.firstOrNull { it.kind == Kind.HOUSE && !(game.placing && it.movable) }, seconds)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG, "the dusk in the room has failed", e)
    } finally {
        RoomStage.told.ends(scene)
        dusk.close()
    }
}

private val EMBERS = Tint(1.0, 0.541, 0.235)
private val STARLIGHT = Tint(0.91, 0.933, 1.0)
private val FIREFLY = Tint(1.0, 0.80, 0.38)
private val LAMPLIGHT = Tint(1.0, 0.73, 0.43)

/** The colour as so much light, for a material that takes that and not the numbers of a picture. */
internal fun Tint.asLight(bright: Float) = Color4(r.pow(2.2).toFloat() * bright, g.pow(2.2).toFloat() * bright, b.pow(2.2).toFloat() * bright, 1f)

/** Where the bowl ends behind the garden: everything in it is measured from here. */
private val BEHIND = Vector3(0f, 0f, -0.6f)

private const val ACROSS = 128

private fun picture(wide: Int, high: Int, dot: (Double, Double) -> Int) =
    Bitmap.createBitmap(IntArray(wide * high) { i -> dot((i % wide + 0.5) / wide, (i / wide + 0.5) / high) }, wide, high, Bitmap.Config.ARGB_8888)

/** White, and as solid as there is dusk. A little noise, or so soft an edge shows its steps. */
private fun veilPicture(): Bitmap {
    val noise = Random(7)
    return picture(ACROSS, ACROSS) { x, y ->
        val there = veilAt(2 * x - 1, 1 - 2 * y)
        val solid = if (there == 0.0) 0 else (there * 255 + noise.nextDouble(-0.5, 0.5)).roundToInt().coerceIn(0, 255)
        (solid shl 24) or 0xFFFFFF
    }
}

/** So much light on black, to be added. */
private fun lightAt(light: Double) = (light.coerceIn(0.0, 1.0).pow(1 / 2.2) * 255).roundToInt().let { (0xFF shl 24) or (it shl 16) or (it shl 8) or it }

private fun emberPicture() = picture(ACROSS, ACROSS) { x, y -> lightAt(emberAt(2 * x - 1, 1 - 2 * y)) }

private fun windowPicture() = picture(96, 48) { x, y -> lightAt(windowLightAt(2 * x - 1, y)) }

private const val RINGS = 14
private const val SIDES = 48

/** Seen from inside, from [BOWL_EYE], measured from [BEHIND]. Its picture lies on it as that eye sees it. */
private fun bowlMesh(): MeshResource {
    val spots = listOf(0.0 to 0.0) + (1..RINGS).flatMap { ring -> (0 until SIDES).map { ring / RINGS.toDouble() to 2 * PI * it / SIDES } }.map { (far, angle) -> far * cos(angle) to far * sin(angle) }
    fun at(ring: Int, side: Int) = if (ring == 0) 0 else 1 + (ring - 1) * SIDES + side % SIDES
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = spots.map { (right, up) -> bowl(right, up).metres() - BEHIND },
            triangleIndices =
                (0 until RINGS).flatMap { ring ->
                    (0 until SIDES).flatMap { side ->
                        val outer = listOf(at(ring, side), at(ring + 1, side), at(ring + 1, side + 1))
                        if (ring == 0) outer else outer + listOf(at(ring, side), at(ring + 1, side + 1), at(ring, side + 1))
                    }
                },
            normals = spots.map { Vector3(0f, 0f, 1f) },
            tangents = emptyList(),
            uv0 = spots.map { (right, up) -> Vector2(((1 + right) / 2).toFloat(), ((1 + up) / 2).toFloat()) },
        ),
        aroundVolume(BEHIND),
        "dusk",
    )
}

/** Small lights as one shape, each a square with its face to [BOWL_EYE], measured from [from]. */
private fun sparksMesh(sparks: List<Spark>, name: String, from: Vector3): MeshResource {
    val corners = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions =
                sparks.flatMap { spark ->
                    val towards = (BOWL_EYE - spark.at).unit()
                    val right = Vec(towards.z, 0.0, -towards.x).unit()
                    val up = Vec(towards.y * right.z - towards.z * right.y, towards.z * right.x - towards.x * right.z, towards.x * right.y - towards.y * right.x)
                    corners.map { (x, y) -> (spark.at + (right * x + up * y) * (spark.size * 3)).metres() - from }
                },
            triangleIndices = sparks.indices.flatMap { n -> listOf(0, 1, 2, 0, 2, 3).map { 4 * n + it } },
            normals = sparks.flatMap { corners.map { Vector3(0f, 0f, 1f) } },
            tangents = emptyList(),
            uv0 = sparks.flatMap { corners.map { (x, y) -> Vector2(((1 + x) / 2).toFloat(), ((1 + y) / 2).toFloat()) } },
        ),
        aroundVolume(from),
        name,
    )
}

/** All of the volume, so that nothing in it is left out while the player looks at it. */
private fun aroundVolume(from: Vector3): BoundingBox {
    val half = (VOLUME * 0.5).metres()
    return boxBetween(half * -1f - from, half - from)
}

/** Lies before the wall: as wide as the house, and from the wall outwards, in metres of the garden. */
private fun sheetMesh(): MeshResource {
    val half = (Kind.HOUSE.width / 2).toFloat()
    val deep = LIGHT_REACHES.toFloat()
    val corners = listOf(-1f to 0f, 1f to 0f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, z) -> Vector3(x * half, 0f, z * deep) },
            triangleIndices = listOf(0, 3, 2, 0, 2, 1),
            normals = corners.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = corners.map { (x, z) -> Vector2((x + 1) / 2, 1 - z) },
        ),
        boxBetween(Vector3(-half, -0.01f, 0f), Vector3(half, 0.01f, deep)),
        "light of windows",
    )
}

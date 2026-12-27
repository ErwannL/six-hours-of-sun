package com.erwannl.sixhours

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import sixhours.BEHIND_THE_HOUSE
import sixhours.FOUR
import sixhours.Father
import sixhours.HER_SUMMER
import sixhours.HER_VIEW
import sixhours.KITCHEN
import sixhours.KITCHEN_AT
import sixhours.POT_WAITS
import sixhours.SHAPES
import sixhours.Vec
import sixhours.WINDOW_LIGHT
import sixhours.daylight
import sixhours.herPlace
import sixhours.placeForPot
import sixhours.shadowOnWall
import sixhours.slantOnGrass

private const val TAG = "SixHours"

/** What this scene shows and no other does. The models are given back when it closes. */
private const val FOUR_PLANTS = "tomato_four"
private const val POT = "tomato_pot"
private const val ROOM = "kitchen"
private val OWN_MODELS = listOf(FOUR_PLANTS, POT, ROOM)

/** As figures.py draws him: a square of two metres, the larger part of it before his feet, which are a little above its edge. */
private const val CELL = 2.0f
private const val FRONT = 1.2f
private const val FOOT = 0.04f
private const val IN_A_ROW = 4

/** His shadow lies on the blades of the grass, and on what stands out from the wall: shutters, sills and a frame of stone. */
private const val ON_GRASS = 0.075
private const val ON_WALL = 0.075

/** The light in the window lies behind its bars, and before the glass that the house has everywhere else. */
private const val BEHIND_BARS = 0.128

/** So dark is his shadow where the sun is strongest, and its colour is nearly none. */
private const val DARK = 0.66f

/** A game of its own for the last scene, so that nothing in it is written down as the player's. */
fun herSummer() =
    Game().apply {
        season = HER_SUMMER
        showHour(sun.sunrise)
    }

/**
 * What the last scene adds to the first garden at full size: the lit window with somebody behind the curtain, his
 * shadow, four tomatoes that get red, the kitchen, and one more tomato in a pot.
 *
 * It is made with the garden, while the table is on show. Only the kitchen comes later, see [furnishKitchen].
 */
class WindowScene(private val context: Context, val scene: InsideScene, private val game: Game, private val models: Models) {
    private val made = mutableListOf<Resource>()
    private var closed = false

    init {
        // Another visit may begin before this one has closed.
        OWN_MODELS.forEach(models::keep)
    }

    private fun <T : Resource> T.mine() = also { made += it }

    /** Its picture just as it was painted, and only as bright as [bright] says. */
    private fun glowing(picture: TextureResource?, mode: BlendingMode = BlendingMode.OPAQUE) =
        UnlitMaterial.create(mode)
            .apply {
                setApplyToneMapping(false)
                if (mode != BlendingMode.OPAQUE) setDepthWrite(false)
                picture?.let(::setBaseColorTexture)
            }
            .mine()

    private suspend fun picture(file: String): TextureResource? =
        try {
            // Not to be cancelled, or nobody would close what was made.
            val texture =
                notLost { context.assets.open("models/$file").use { TextureResource.create(BitmapFactory.decodeStream(it)) } }
            if (closed) {
                texture.close()
                // Nothing may be made after this any more.
                throw CancellationException("the last scene has closed")
            }
            texture.mine()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "no picture $file", e)
            null
        }

    // ---------------------------------------------------------------- the window

    private val window = Entity()
    private var her: UnlitMaterial? = null
    private var looks: UnlitMaterial? = null
    private var nobody: TextureResource? = null
    private var now: TextureResource? = null
    private var looksUp: Entity? = null
    private val calls = Entity()
    private var lawnLight: Pair<Entity, UnlitMaterial>? = null

    private suspend fun lightTheWindow() {
        val square = kept("lit window") { paneMesh((2 * KITCHEN.halfWide).toFloat(), (KITCHEN.high - KITCHEN.low).toFloat()) }
        window.position = Vec(KITCHEN.x, (KITCHEN.low + KITCHEN.high) / 2, KITCHEN.outside).metres()
        // Its face is to the garden, in the north.
        window.quaternion = aboutY(180f)
        her = glowing(picture("window_her.jpg"))
        looks = glowing(picture("window_looks.jpg"), BlendingMode.TRANSPARENT).apply { setOpacity(0f) }
        window.addChild(ModelEntity(square, her!!).at(0f, 0f, -BEHIND_BARS.toFloat()))
        looksUp = ModelEntity(square, looks!!).at(0f, 0f, -BEHIND_BARS.toFloat() + 0.003f).also {
            it.enabled = false
            window.addChild(it)
        }
        nobody = picture("window_nobody.jpg")
        now = picture("window_now.jpg")
        // What calls the player: the same light, in the air before the window.
        val warm = glowing(null, BlendingMode.ADD).apply {
            setBaseColor(colour(0x9A6426))
            setBaseColorTexture(kept("light of a window") { TextureResource.create(glowPicture { far -> 0.8 * exp(-far * 3.2) * (1 - far) }) })
        }
        calls.addChild(ModelEntity(kept("light of a window square") { squareMesh(1f) }, warm))
        calls.position = Vector3(0f, 0f, 0.12f)
        calls.enabled = false
        window.addChild(calls)
        window.shadows(casts = false, receives = false)
        window.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(1.6f, 1.6f, 0.2f)).offsetByTranslation(Vector3(0f, 0f, 0.2f))), touch()))
        window.components.set(InteractableComponent())
        scene.land.addChild(window)

        val (x, z, wide, deep) = WINDOW_LIGHT
        val glow = glowing(picture("window_light.jpg"), BlendingMode.ADD).apply { setBaseColor(Color4(0f, 0f, 0f, 1f)) }
        val lawn = ModelEntity(kept("light on the lawn") { paneMesh(wide.toFloat(), deep.toFloat()) }, glow)
        // Its top is the north, and its face looks up.
        lawn.quaternion = aboutX(-90f)
        lawn.position = Vec(x + wide / 2, 0.06, z + deep / 2).metres()
        lawn.shadows(casts = false, receives = false)
        lawn.enabled = false
        scene.land.addChild(lawn)
        lawnLight = lawn to glow
    }

    private var bright = -1f

    /** By day the light in there is weaker than the light out here. */
    private fun dim(day: Float) {
        val next = 1f - 0.34f * day
        if (abs(next - bright) < 0.02f) return
        bright = next
        for (it in listOf(her, looks)) it?.setBaseColor(Color4(next, next, next, 1f))
        lawnLight?.let { (lawn, glow) ->
            val there = ((0.42f - day) / 0.42f).coerceIn(0f, 1f)
            lawn.enabled = there > 0f && !seated
            glow.setBaseColor(Color4(there, there, there, 1f))
        }
    }

    private var up = 0f

    /** She lifts her head when he lifts his hat, and goes on looking for a while. Years later somebody comes to the window. */
    private fun follow(looksOut: Boolean, seconds: Float) {
        val next = (up + if (looksOut) seconds / 0.9f else -seconds / 2.5f).coerceIn(0f, 1f)
        if (next == up) return
        // A step to be seen, not one for every frame.
        val shown = (next * 16).toInt()
        if (shown != (up * 16).toInt() || next == 0f || next == 1f) {
            looksUp?.enabled = next > 0f
            looks?.setOpacity(shown / 16f)
        }
        up = next
    }

    // ---------------------------------------------------------------- his shadow

    private class Shadow(val holder: Entity, val inner: Entity, shapes: List<Entity>) {
        private val shapes = shapes.onEach { it.enabled = false }
        private var on: Entity? = null

        fun show(i: Int?) {
            val next = i?.let(shapes::get)
            if (next === on) return
            on?.enabled = false
            next?.enabled = true
            on = next
        }
    }

    private var onGrass: Shadow? = null
    private var onWall: Shadow? = null
    private var shade: UnlitMaterial? = null

    private suspend fun drawHim() {
        val picture = picture("father.png") ?: return
        val dark = glowing(picture, BlendingMode.TRANSPARENT).apply { setBaseColor(colour(0x17161C)) }
        shade = dark
        fun shadow(): Shadow {
            val inner = Entity()
            val shapes =
                listOf(true, false).flatMap { west ->
                    List(SHAPES) { i -> ModelEntity(kept("father $i ${if (west) "west" else "east"}") { shapeMesh(i, west) }, dark).also(inner::addChild) }
                }
            return Shadow(Entity().also { it.addChild(inner) }, inner, shapes).also {
                it.holder.shadows(casts = false, receives = false)
                scene.land.addChild(it.holder)
            }
        }
        onGrass = shadow()
        onWall = shadow()
    }

    private var darkness = -1f

    /** Puts his shadow where the sun of [way] throws it. A few numbers: he moves with every step of the sun. */
    fun showHim(father: Father?, way: Vec) {
        val there = father?.there ?: 0.0
        val i = father?.takeIf { there > 0.02 }?.let { it.shape + if (it.goesWest) 0 else SHAPES }
        onGrass?.show(i)
        onWall?.show(i)
        if (father == null || i == null) return
        val opacity = (there * DARK).toFloat()
        if (abs(opacity - darkness) > 0.03f || opacity != darkness && there == 1.0) {
            darkness = opacity
            shade?.setOpacity(opacity)
        }
        val foot = shadowOnWall(father.at, way)
        // What is below the grass, or behind the wall, is hidden by them.
        onWall?.holder?.position = Vec(foot.x, foot.y, foot.z - ON_WALL).metres()
        onGrass?.apply {
            val slant = slantOnGrass(way)
            holder.position = (father.at + Vec(0.0, ON_GRASS, 0.0)).metres()
            // Its up is the south now, and its face looks down: it has another behind it.
            holder.quaternion = aboutX(90f) * aboutZ(slant.last.toFloat())
            holder.scale = Vector3(slant.wide.toFloat(), slant.long.toFloat(), 1f)
            inner.quaternion = aboutZ(slant.first.toFloat())
        }
    }

    // ---------------------------------------------------------------- tomatoes

    private val reds = List(FOUR + 1) { matt(BlendingMode.OPAQUE, 0x7B9440, rough = 0.32f).mine() }
    private val fruits = mutableListOf<Entity>()
    private val ripe = FloatArray(FOUR + 1) { -1f }
    private var plants: Entity? = null

    private suspend fun plant() {
        val bed = game.garden.beds.first()
        val four = models.find(FOUR_PLANTS) ?: return
        for (i in 0 until FOUR) four.part("red_${i + 1}")?.let {
            it.paint(reds[i])
            fruits += it
        }
        four.position = Vec(bed.x, 0.0, bed.z).metres()
        four.shadows()
        scene.land.addChild(four)
        plants = four
        // Those of the game would be six, and pale.
        scene.clear(bed.id)
        for (i in 0 until FOUR) redden(i, 0.0)
    }

    /** From 0, green, over yellow to 1, as red as a tomato can be. */
    fun redden(i: Int, part: Double) {
        val next = (part * 24).toInt() / 24f
        if (ripe[i] == next) return
        ripe[i] = next
        val red = if (next < 0.5f) mix(GREEN, YELLOW, next * 2) else mix(YELLOW, RED, next * 2 - 1)
        reds[i].setBaseColor(Color4(red.x, red.y, red.z, 1f))
        fruits.getOrNull(i)?.scale = (0.72f + 0.28f * next).let { Vector3(it, it, it) }
    }

    private var pot: Entity? = null

    /** Where the pot stands or hangs. */
    var potAt = POT_WAITS
        private set
    private var goal = POT_WAITS
    private var lifted = false
    private var height = 0f

    fun isPot(entity: Entity?) = entity != null && entity.id == pot?.id

    fun lift() {
        lifted = true
    }

    /** The hand wants the pot at ([x], [z]). */
    fun carry(x: Double, z: Double) {
        goal = game.garden.placeForPot(x, z, BEHIND_THE_HOUSE)
    }

    fun putDown(): Vec {
        lifted = false
        return goal
    }

    private suspend fun bringPot() {
        val model = models.find(POT) ?: return
        if (closed) {
            model.destroy(true)
            return
        }
        model.part("red_1")?.paint(reds[FOUR])
        reds[FOUR].setBaseColor(Color4(RED.x, RED.y, RED.z, 1f))
        val holder = Entity()
        holder.addChild(model.shadows())
        holder.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(0.5f, 1.1f, 0.5f)).offsetByTranslation(Vector3(0f, 0.5f, 0f))), touch()))
        holder.components.set(InteractableComponent())
        holder.position = POT_WAITS.metres()
        holder.enabled = false
        scene.land.addChild(holder)
        pot = holder
    }

    // ---------------------------------------------------------------- the kitchen

    private var kitchen: Entity? = null
    private var curtains = listOf<Entity>()

    /** Everything that is not needed at once, while the first day goes by. */
    suspend fun furnishKitchen() {
        if (kitchen != null || closed) return
        val steps = Steps("the kitchen")
        bringPot()
        val look = picture("kitchen.jpg")
        val room = models.find(ROOM) ?: return
        if (closed || look == null) {
            room.destroy(true)
            return
        }
        room.paint(glowing(look))
        room.shadows(casts = false, receives = false)
        room.position = KITCHEN_AT.metres()
        room.enabled = false
        curtains = listOfNotNull(room.part("curtain_left"), room.part("curtain_right"))
        scene.land.addChild(room)
        kitchen = room
        steps.done("furnished")
    }

    val hasKitchen
        get() = kitchen != null

    private var seated = false

    /** Behind the closed sky: the player takes her chair. Of the house only the room is there then. */
    fun sitDown() {
        seated = true
        kitchen?.enabled = true
        window.enabled = false
        lawnLight?.first?.enabled = false
        scene.sitIndoors(HER_VIEW, herPlace())
        scene.showHouse(false)
    }

    /** The same back into the garden, years later: there is nobody at the table, and nothing in the bed. */
    fun standUp() {
        seated = false
        kitchen?.enabled = false
        plants?.enabled = false
        window.enabled = true
        nobody?.let { her?.setBaseColorTexture(it) }
        now?.let { looks?.setBaseColorTexture(it) }
        up = 0f
        looksUp?.enabled = false
        pot?.enabled = true
        bright = -1f
        scene.showHouse(true)
        scene.sitIn(null)
    }

    // ---------------------------------------------------------------- all of it

    suspend fun prepare() {
        lightTheWindow()
        drawHim()
        plant()
    }

    var calling = false
        set(on) {
            field = on
            calls.enabled = on
        }

    fun showSun(way: Vec) = dim(daylight(way).toFloat())

    fun tick(seconds: Float, time: Float, looksOut: Boolean) {
        if (closed) return
        if (!seated) follow(looksOut, seconds)
        if (calling) {
            // As slow as a breath.
            val size = 2.5f + 0.45f * sin(time * 1.9f)
            calls.scale = Vector3(size, size, size)
        }
        if (seated) curtains.forEachIndexed { i, it ->
            val wind = sin(time * 0.7f + i * 2f) + 0.4f * sin(time * 1.9f + i)
            // Only the one that hangs in the draught comes in, and never out.
            it.quaternion = aboutX((if (i == 1) 2.2f else 0.6f) * (wind + 1.2f)) * aboutZ(0.5f * wind)
        }
        val pot = pot ?: return
        if (!pot.selfEnabled) return
        val part = 1 - exp(-seconds * 14f)
        potAt += (goal - potAt) * part.toDouble()
        height += ((if (lifted) 0.12f else 0f) - height) * part
        pot.position = potAt.metres() + Vector3(0f, height, 0f)
    }

    /** After the garden, which takes all its entities along. */
    fun close() {
        if (closed) return
        closed = true
        made.forEach { if (it.valid) it.close() }
        OWN_MODELS.forEach(models::release)
        OWN_MODELS.forEach(models::forget)
    }
}

private val GREEN = Vector3(0.20f, 0.30f, 0.06f)
private val YELLOW = Vector3(0.72f, 0.34f, 0.04f)
private val RED = Vector3(0.66f, 0.025f, 0.015f)

private fun mix(a: Vector3, b: Vector3, part: Float) = a + (b - a) * part

/** Stands upright and faces the south. Its picture stands upright too. */
private fun paneMesh(wide: Float, high: Float) = picturePlane("pane", -wide / 2, -high / 2, wide / 2, high / 2, 0f, 0f, 1f, 1f, both = false)

/** One of his shapes, which goes to the [west] or to the east. It is seen from both sides, because the sun turns it about. */
private fun shapeMesh(i: Int, west: Boolean): MeshResource {
    val left = (i % IN_A_ROW).toFloat() / IN_A_ROW
    val low = 1 - (i / IN_A_ROW + 1).toFloat() * IN_A_ROW / SHAPES
    // A little less than its square, or a neighbour would show at the edge.
    val (from, to) = left + 0.002f to left + 1f / IN_A_ROW - 0.002f
    val (foot, top) = low + 0.002f to low + IN_A_ROW.toFloat() / SHAPES - 0.002f
    val back = CELL - FRONT
    return if (west) picturePlane("father", -FRONT, -FOOT, back, CELL - FOOT, to, foot, from, top, both = true)
    else picturePlane("father", -back, -FOOT, FRONT, CELL - FOOT, from, foot, to, top, both = true)
}

/** An upright plate from ([x0], [y0]) to ([x1], [y1]), with the part of its picture from ([u0], [v0]) to ([u1], [v1]). V goes up. */
private fun picturePlane(name: String, x0: Float, y0: Float, x1: Float, y1: Float, u0: Float, v0: Float, u1: Float, v1: Float, both: Boolean): MeshResource {
    val front = listOf(0, 1, 2, 0, 2, 3)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = listOf(Vector3(x0, y0, 0f), Vector3(x1, y0, 0f), Vector3(x1, y1, 0f), Vector3(x0, y1, 0f)),
            triangleIndices = if (both) front + front.reversed() else front,
            normals = List(4) { Vector3(0f, 0f, 1f) },
            tangents = emptyList(),
            uv0 = listOf(Vector2(u0, v0), Vector2(u1, v0), Vector2(u1, v1), Vector2(u0, v1)),
        ),
        boxBetween(Vector3(x0, y0, -0.01f), Vector3(x1, y1, 0.01f)),
        name,
    )
}

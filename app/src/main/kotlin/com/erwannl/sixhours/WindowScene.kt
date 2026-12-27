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
import sixhours.FOUR
import sixhours.Father
import sixhours.HERS
import sixhours.HER_SUMMER
import sixhours.HER_VIEW
import sixhours.KITCHEN
import sixhours.KITCHEN_AT
import sixhours.ODILES
import sixhours.OnCurtain
import sixhours.POT_BELONGS
import sixhours.POT_WAITS
import sixhours.SHAPES
import sixhours.SITS_FOR
import sixhours.Vec
import sixhours.WINDOW_LIGHT
import sixhours.beeAt
import sixhours.daylight
import sixhours.facing
import sixhours.herPlace
import sixhours.herShape
import sixhours.odileAt
import sixhours.passesBy
import sixhours.placeForPot
import sixhours.shadowOnWall
import sixhours.slantOnGrass
import sixhours.softly

private const val TAG = "SixHours"

/** What this scene shows and no other does. The models are given back when it closes. */
internal const val FOUR_PLANTS = "tomato_four"
private const val POT = "tomato_pot"
private const val ROOM = "kitchen"
private const val BEE = "bee"
private val OWN_MODELS = listOf(FOUR_PLANTS, POT, ROOM)

/** As figures.py draws him: a square of two metres, the larger part of it before his feet, which are a little above its edge. */
private const val CELL = 2.0f
private const val FRONT = 1.2f
private const val FOOT = 0.04f
private const val IN_A_ROW = 4

/** The same for the picture of the curtain. */
private const val ON_CURTAIN = 5

/** His shadow lies on the blades of the grass, and on what stands out from the wall: shutters, sills and a frame of stone. */
private const val ON_GRASS = 0.075
private const val ON_WALL = 0.075

/** The light in the window lies behind its bars, and before the glass that the house has everywhere else. */
private const val BEHIND_BARS = 0.128

/** So dark is his shadow where the sun is strongest, and its colour is nearly none. */
private const val DARK = 0.66f

/** So dark is whoever stands behind the curtain, and he himself before the evening sky. */
private const val BEHIND_CLOTH = 0.82f
private const val BEFORE_EVENING = 0.9f

/** The colour of a shadow, and of one on a lit curtain. */
private const val SHADE = 0x17161C
private const val WARM_SHADE = 0x3A1809

/** How long the pot takes to its place when nobody has found one, in seconds, and how high it is carried. */
private const val GOES_HOME = 3.6f
private const val GOES_HIGH = 0.38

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
    private var curtain: UnlitMaterial? = null
    private val behind = Entity()
    private var people = listOf<Entity>()
    private var onCurtain = -1
    private val calls = Entity()
    private var lawnLight: Pair<Entity, UnlitMaterial>? = null

    private suspend fun lightTheWindow() {
        val broad = (2 * KITCHEN.halfWide).toFloat()
        val high = (KITCHEN.high - KITCHEN.low).toFloat()
        window.position = Vec(KITCHEN.x, (KITCHEN.low + KITCHEN.high) / 2, KITCHEN.outside).metres()
        // Its face is to the garden, in the north.
        window.quaternion = aboutY(180f)
        curtain = glowing(picture("window_nobody.jpg"))
        window.addChild(ModelEntity(kept("lit window") { paneMesh(broad, high) }, curtain!!).at(0f, 0f, -BEHIND_BARS.toFloat()))
        picture("window_who.png")?.let { who ->
            val shade = glowing(who, BlendingMode.TRANSPARENT).apply {
                setBaseColor(colour(WARM_SHADE))
                setOpacity(BEHIND_CLOTH)
            }
            people =
                List(HERS + ODILES) { i ->
                    val mesh = kept("behind the curtain $i") { cellMesh("curtain", i, ON_CURTAIN, ON_CURTAIN, -broad / 2, -high / 2, broad / 2, high / 2, both = false) }
                    ModelEntity(mesh, shade).also {
                        it.enabled = false
                        behind.addChild(it)
                    }
                }
        }
        behind.position = Vector3(0f, 0f, PEOPLE_AT)
        window.addChild(behind)
        show(OnCurtain(herShape(0.0), 0.0, 0.0))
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

    /** One shape at a time, so that nobody ever has two heads. */
    private fun show(who: OnCurtain?) {
        val next = who?.shape ?: -1
        if (next != onCurtain) {
            people.getOrNull(onCurtain)?.enabled = false
            people.getOrNull(next)?.enabled = true
            onCurtain = next
        }
        // From the garden her right is at the left: she comes from the right side of the window.
        if (who != null) behind.position = Vector3(who.aside.toFloat(), who.up.toFloat(), PEOPLE_AT)
    }

    private var bright = -1f

    /** By day the light in there is weaker than the light out here. */
    private fun dim(day: Float) {
        val next = 1f - 0.34f * day
        if (abs(next - bright) < 0.02f) return
        bright = next
        curtain?.setBaseColor(Color4(next, next, next, 1f))
        lawnLight?.let { (lawn, glow) ->
            val there = ((0.42f - day) / 0.42f).coerceIn(0f, 1f)
            lawn.enabled = there > 0f && !seated
            glow.setBaseColor(Color4(there, there, there, 1f))
        }
    }

    private var up = 0f
    private var yearsLater = false
    private var comes = 0f

    /** She lifts her head and her hand when he lifts his hat, and goes on looking for a while. Years later somebody comes to the window. */
    private fun follow(looksOut: Boolean, seconds: Float, time: Float) {
        if (yearsLater) {
            if (!looksOut) return
            comes += seconds
            show(odileAt(comes.toDouble()))
        } else {
            up = (up + if (looksOut) seconds / 1.5f else -seconds / 2.6f).coerceIn(0f, 1f)
            show(OnCurtain(herShape(softly(up.toDouble())), 0.0, 0.0))
        }
        // They breathe.
        behind.scale = Vector3(1f, 1f + 0.004f * sin(time * 1.5f), 1f)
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
    private var himself: Shadow? = null
    private var shade: UnlitMaterial? = null

    private suspend fun drawHim() {
        val picture = picture("father.png") ?: return
        val dark = glowing(picture, BlendingMode.TRANSPARENT).apply { setBaseColor(colour(SHADE)) }
        shade = dark
        fun shadow(): Shadow {
            val inner = Entity()
            val shapes = List(SHAPES) { i -> ModelEntity(kept("father $i") { shapeMesh(i) }, dark).also(inner::addChild) }
            return Shadow(Entity().also { it.addChild(inner) }, inner, shapes).also {
                it.holder.shadows(casts = false, receives = false)
                scene.land.addChild(it.holder)
            }
        }
        onGrass = shadow()
        onWall = shadow()
        himself = shadow()
    }

    private var darkness = -1f

    /** Puts his shadow where the sun of [way] throws it. A few numbers: he moves with every step of the sun. */
    fun showHim(father: Father?, way: Vec) {
        val there = father?.there ?: 0.0
        val i = father?.takeIf { there > 0.02 }?.shape
        onGrass?.show(i)
        onWall?.show(i)
        if (father == null || i == null) return
        darken((there * DARK).toFloat(), whole = there == 1.0)
        // Seen from behind he goes the other way.
        val about = aboutY(if (father.goesWest) 180f else 0f)
        val foot = shadowOnWall(father.at, way)
        // What is below the grass, or behind the wall, is hidden by them.
        onWall?.holder?.position = Vec(foot.x, foot.y, foot.z - ON_WALL).metres()
        onWall?.inner?.quaternion = about
        onGrass?.apply {
            val slant = slantOnGrass(way)
            holder.position = (father.at + Vec(0.0, ON_GRASS, 0.0)).metres()
            // Its up is the south now, and its face looks down: it has another behind it.
            holder.quaternion = aboutX(90f) * aboutZ(slant.last.toFloat())
            holder.scale = Vector3(slant.wide.toFloat(), slant.long.toFloat(), 1f)
            inner.quaternion = aboutZ(slant.first.toFloat()) * about
        }
    }

    private fun darken(opacity: Float, whole: Boolean) {
        if (abs(opacity - darkness) <= 0.03f && !(whole && opacity != darkness)) return
        darkness = opacity
        shade?.setOpacity(opacity)
    }

    /** Whether he holds his hat up for whoever sits at the table. */
    var isGreeted = false
        private set

    /** He passes outside the kitchen, upright, dark before the evening. */
    private fun passBy(seconds: Double) {
        val father = passesBy(seconds)
        isGreeted = father.shape == SHAPES - 1
        val here = father.there > 0.02
        himself?.show(father.shape.takeIf { here })
        if (!here) return
        darken((father.there * BEFORE_EVENING).toFloat(), whole = father.there == 1.0)
        himself?.holder?.position = father.at.metres()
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
        colourOf(i, if (next < 0.5f) mix(GREEN, ORANGE, next * 2) else mix(ORANGE, RED, next * 2 - 1))
        fruits.getOrNull(i)?.scale = (0.72f + 0.28f * next).let { Vector3(it, it, it) }
    }

    /** They hang in the shade behind the house: a little light of their own keeps their colour from drowning in it. */
    private fun colourOf(i: Int, it: Vector3) {
        reds[i].setBaseColor(Color4(it.x, it.y, it.z, 1f))
        reds[i].setEmissiveColor(Color4(it.x * OWN_LIGHT, it.y * OWN_LIGHT, it.z * OWN_LIGHT, 1f))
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
        goal = game.garden.placeForPot(x, z)
    }

    fun putDown(): Vec {
        lifted = false
        return goal
    }

    private var wayHome = -1f
    private var from = POT_WAITS

    /** Nobody found a place for it: it goes to the best one by itself, softly and in a wide arc. */
    fun goHome() {
        if (goesHome) return
        lifted = false
        from = potAt
        wayHome = 0f
    }

    val goesHome
        get() = wayHome >= 0

    val isHome
        get() = wayHome >= GOES_HOME

    private suspend fun bringPot() {
        val model = models.find(POT) ?: return
        if (closed) {
            model.destroy(true)
            return
        }
        model.part("red_1")?.paint(reds[FOUR])
        colourOf(FOUR, RED)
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

    private var air = listOf<Entity>()
    private var bee: Entity? = null
    private var wings = listOf<Entity>()
    private var sits = 0.0

    /**
     * Everything that is not needed at once, while the first days go by. A large picture holds up a frame or two, so
     * each step waits for [night], when the sky is closed and nobody can see it.
     */
    suspend fun furnishKitchen(night: suspend (suspend () -> Unit) -> Unit) {
        if (kitchen != null || closed) return
        val steps = Steps("the kitchen")
        var look: TextureResource? = null
        night { look = picture("kitchen.jpg") }
        night { bringPot() }
        night {
            val room = models.find(ROOM)
            val picture = look
            if (closed || picture == null) room?.destroy(true) else if (room != null) furnish(room, picture)
        }
        if (kitchen != null) night { bringLife() }
        steps.done("furnished")
    }

    private fun furnish(room: Entity, look: TextureResource) {
        room.paint(glowing(look))
        room.shadows(casts = false, receives = false)
        room.position = KITCHEN_AT.metres()
        room.enabled = false
        curtains = listOfNotNull(room.part("curtain_left"), room.part("curtain_right"))
        scene.land.addChild(room)
        kitchen = room
    }

    /** The evening sun on the board and the table, the steam of the cup, and a bee. */
    private suspend fun bringLife() {
        val room = kitchen ?: return
        val light = glowing(picture("kitchen_air.jpg") ?: return, BlendingMode.ADD)
        fun sheet(name: String, i: Int, wide: Float, high: Float) = ModelEntity(kept(name) { cellMesh(name, i, 2, 1, -wide / 2, -high / 2, wide / 2, high / 2, both = false) }, light)
        val sun = listOf(sheet("sun on the board", 0, 0.62f, 0.28f), sheet("sun on the table", 0, 0.42f, 0.40f)).onEach { it.quaternion = aboutX(-90f) }
        air = sun + sheet("steam", 1, 0.085f, 0.19f)
        air.forEach {
            it.shadows(casts = false, receives = false)
            room.addChild(it)
        }
        stir(0f)
        val guest = models.find(BEE) ?: return
        if (closed) return guest.destroy(true).let {}
        wings = listOfNotNull(guest.part("wing_left"), guest.part("wing_right"))
        bee = Entity().also {
            it.addChild(guest.shadows(casts = false, receives = false))
            it.enabled = false
            scene.land.addChild(it)
        }
    }

    /** What moves in the kitchen, a handful of transforms. */
    private fun stir(time: Float) {
        curtains.forEachIndexed { i, it ->
            val wind = sin(time * 0.7f + i * 2f) + 0.4f * sin(time * 1.9f + i)
            // Only the one that hangs in the draught comes in, and never out.
            it.quaternion = aboutX((if (i == 1) 3.2f else 0.9f) * (wind + 1.2f)) * aboutZ(0.7f * wind)
        }
        if (air.size < 3) return
        // The sun goes down in the west, so its light goes to the east, and trembles with the leaves.
        val part = (sits / SITS_FOR).toFloat()
        val leaves = 0.004f * sin(time * 1.3f) + 0.002f * sin(time * 3.1f)
        air[0].position = Vector3(-0.22f + 0.26f * part + leaves, 0.8575f, 0.235f)
        air[1].position = Vector3(-0.04f + 0.13f * part + leaves, 0.7435f, 0.59f)
        // Right over the coffee: x and z as models/window.py puts the cup.
        val puff = 1f + 0.10f * sin(time * 0.9f) + 0.05f * sin(time * 2.3f)
        air[2].position = Vector3(0.40f, 0.80f + 0.088f * puff, 0.57f)
        air[2].scale = Vector3(1f + 0.22f * sin(time * 0.63f), puff, 1f)
        air[2].quaternion = aboutY(-20f) * aboutZ(4f * sin(time * 0.5f))
    }

    private fun fly(time: Float) {
        val bee = bee ?: return
        val at = beeAt(sits)
        if (bee.selfEnabled != (at != null)) bee.enabled = at != null
        val next = beeAt(sits + 0.1) ?: return
        if (at == null) return
        val way = next - at
        if (abs(way.x) + abs(way.z) > 0.004) bee.quaternion = aboutY(facing(way.x, way.z).toFloat())
        bee.position = at.metres() + Vector3(0.012f * sin(time * 5.3f), 0.012f * sin(time * 7.1f), 0.010f * sin(time * 4.1f))
        // Too fast for the eye, so it only has to blur.
        val beat = 38f * sin(time * 97f)
        wings.forEachIndexed { i, it -> it.quaternion = aboutZ(if (i == 0) -beat else beat) }
    }

    val hasKitchen
        get() = kitchen != null

    private var seated = false

    /** Behind the closed sky: the player takes her chair. Of the house only the room is there then. */
    fun sitDown() {
        seated = true
        sits = 0.0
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
        bee?.enabled = false
        himself?.show(null)
        plants?.enabled = false
        window.enabled = true
        yearsLater = true
        show(null)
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

    /** Only he and the four tomatoes: all that the tour shows of it. Behind the closed sky, for the bed changes at once. */
    suspend fun prepareHim() {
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
        if (calling) {
            // As slow as a breath.
            val size = 2.5f + 0.45f * sin(time * 1.9f)
            calls.scale = Vector3(size, size, size)
        }
        if (seated) {
            sits += seconds
            stir(time)
            fly(time)
            passBy(sits)
            return
        }
        follow(looksOut, seconds, time)
        if (goesHome && !isHome) {
            wayHome += seconds
            val way = (wayHome / GOES_HOME).coerceAtMost(1f).toDouble()
            goal = game.garden.placeForPot(POT_BELONGS.x, POT_BELONGS.z)
            potAt = from + (goal - from) * softly(way) + Vec(0.0, GOES_HIGH * sin(way * Math.PI), 0.0)
            pot?.position = potAt.metres()
            return
        }
        val pot = pot ?: return
        if (!pot.selfEnabled) return
        // Softly: also when the hand goes where the pot cannot follow.
        val part = 1 - exp(-seconds * 12f)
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

/** Colours of light, not of a screen: a fresh pale green, orange, and red. */
private val GREEN = Vector3(0.46f, 0.62f, 0.20f)
private val ORANGE = Vector3(0.88f, 0.27f, 0.03f)
private val RED = Vector3(0.70f, 0.025f, 0.015f)
private const val OWN_LIGHT = 0.14f

/** Whoever is behind the curtain is drawn a hair before it. */
private const val PEOPLE_AT = -BEHIND_BARS.toFloat() + 0.004f

private fun mix(a: Vector3, b: Vector3, part: Float) = a + (b - a) * part

/** Stands upright and faces the south. Its picture stands upright too. */
private fun paneMesh(wide: Float, high: Float) = picturePlane("pane", -wide / 2, -high / 2, wide / 2, high / 2, 0f, 0f, 1f, 1f, both = false)

/** One of his shapes, going to the right. It is seen from both sides, because the sun turns it about. */
private fun shapeMesh(i: Int) = cellMesh("father", i, IN_A_ROW, SHAPES / IN_A_ROW, FRONT - CELL, -FOOT, FRONT, CELL - FOOT, both = true)

/** The upright plate from ([x0], [y0]) to ([x1], [y1]) with cell [i] of a picture that has so many [across] and [down]. */
private fun cellMesh(name: String, i: Int, across: Int, down: Int, x0: Float, y0: Float, x1: Float, y1: Float, both: Boolean): MeshResource {
    val left = (i % across).toFloat() / across
    val low = 1 - (i / across + 1).toFloat() / down
    // A little less than the cell, or a neighbour would show at the edge.
    return picturePlane(name, x0, y0, x1, y1, left + 0.002f, low + 0.002f, left + 1f / across - 0.002f, low + 1f / down - 0.002f, both)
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

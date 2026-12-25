package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AnchorEntity
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.anchor.AnchorTarget
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import sixhours.EYE_HEIGHT
import sixhours.Garden
import sixhours.Kind
import sixhours.PLOT
import sixhours.Place
import sixhours.Prop
import sixhours.PropAt
import sixhours.Spot
import sixhours.Stand
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.distance
import sixhours.facing

/** The walls that catch a pinch are this far from the player, on every side. They cannot be seen. */
const val PINCH_AWAY = 3f

/** Butterflies are drawn for the table, where they are as big as a bed. Here one is four centimetres wide. */
private const val BUTTERFLY = 4f

/** The sign with the hour: how far away, how many times its size on the table, and how far above the sun in radians. */
private const val HOUR_AWAY = 8.0
private const val HOUR_SIZE = 8f
private const val HOUR_ABOVE = 0.1

/** The mown path around the plot lies a little lower than the lawn. */
private val PATH = Vec(0.0, -0.02, 0.0)

/**
 * The garden of the table at its true size, one metre for one metre. The player stands at the origin of
 * the stage, on the floor. The garden is put around them once, and then never moves.
 */
class InsideScene(val garden: Garden, val place: Place, val spot: Spot, private val models: Models) {
    /** The stage itself: the player's feet at the origin, what they first see towards -z. */
    val root = Entity()

    /** Everything with a place in the garden, in garden metres. */
    val land = Entity()
    val sky = SkyDome()

    /** Black before the player's eyes, for the way in and the way out. It follows the head, once there is a stage. */
    private var veil: Entity? = null
    private val dark = UnlitMaterial.create(BlendingMode.TRANSPARENT)

    private val turf = matt(BlendingMode.OPAQUE)
    private val window = matt(BlendingMode.OPAQUE, 0x1B2A33, rough = 0.08f)
    private val body = matt(BlendingMode.OPAQUE, 0x1D1A17)
    private val wings = listOf(0xF5F1E4, 0xF08A2C, 0x5C9BE6).map { matt(BlendingMode.OPAQUE, it, rough = 0.7f) }
    private val flight = Entity()
    private val butterflies = List(2) { Butterfly(wings[it % wings.size], body, it) }
    private val plants = mutableMapOf<String, Plants>()
    private var happy = listOf<Vector3>()
    private val animals = Animals(models, TRUE_SIZE)

    /** The happy beds: the robin drops in on them now and then. */
    private var blooming = listOf<Thing>()
    private var robinIs = Now.NOT_HERE
    private var wait = 0f
    private var lamps = -1f
    private var veiled = 1f

    /** Told when the robin takes off from the grass before the player, and where. */
    var onTakeOff: (Vector3) -> Unit = {}
    private var crown: Entity? = null
    private var time = 0f

    /** Where the sun stands, for the sounds: in its true direction, but near enough to be heard. */
    var sunNearby = Vector3.ZERO
        private set

    /** The hour, just above the sun while a hand moves it. In its direction, but not as far away. */
    private val hourSign = Entity()

    init {
        hourSign.scale = Vector3(HOUR_SIZE, HOUR_SIZE, HOUR_SIZE)
        hourSign.enabled = false
        root.addChild(hourSign)
        land.quaternion = aboutY(spot.turn.toFloat())
        land.position = spot.around(Vec(0.0, 0.0, 0.0)).metres()
        root.addChild(land)
        // The sky is centred on the player's eyes, so that the sun stands where the simulation says.
        sky.entity.position = Vec(spot.x, EYE_HEIGHT, spot.z).metres()
        land.addChild(sky.entity)
        sky.lightUp(land)
        flight.scale = Vector3(BUTTERFLY, BUTTERFLY, BUTTERFLY)
        butterflies.forEach { flight.addChild(it.entity) }
        flight.shadows(casts = false, receives = false)
        land.addChild(flight)
        land.addChild(animals.entity)
        root.addChild(pinchRoom())
        dark.setBaseColor(Color4(0f, 0f, 0f, 1f))
        dark.toGlobal()
        // The table must not drop this house while it is wanted here.
        models.inUse = place.house
    }

    /** What only makes sense on a stage: the light all around, and the veil before the eyes. */
    fun enter(content: SpatialViewContent) {
        content.addEntity(root)
        sky.fillShadows()
        veil =
            AnchorEntity(AnchorTarget.createCameraTarget()).also {
                it.addChild(ModelEntity(domeMesh(0.3f, "veil", lowest = -90), dark))
                content.addEntity(it)
            }
        showVeil(veiled)
    }

    fun carryHour(panel: Entity) {
        hourSign.addChild(panel)
    }

    fun showHour(on: Boolean) {
        hourSign.enabled = on
    }

    private fun placeHour(direction: Vec) {
        val sun = spot.around(direction + Vec(spot.x, 0.0, spot.z))
        val up = (asin(sun.y.coerceIn(-1.0, 1.0)) + HOUR_ABOVE).coerceAtMost(1.45)
        val side = atan2(sun.x, -sun.z)
        hourSign.position = (Vec(sin(side) * cos(up), sin(up), -cos(side) * cos(up)) * HOUR_AWAY + Vec(0.0, EYE_HEIGHT, 0.0)).metres()
        // Its face to the player.
        hourSign.quaternion = aboutY(-Math.toDegrees(side).toFloat()) * aboutX(Math.toDegrees(up).toFloat())
    }

    /** [part] goes from 0, nothing before the eyes, to 1, black. */
    fun showVeil(part: Float) {
        veiled = part
        dark.setOpacity(part)
        veil?.enabled = part > 0f
    }

    /**
     * The garden itself, and the land around it. Everything waits for the render thread now and then, so there is
     * a breath between two things: the table is still on show.
     */
    suspend fun build(lawn: List<Pair<MeshModel, BoundingBox>>, steps: Steps) {
        land.addChild(ModelEntity(groundMesh().mine(), turf).shadows(casts = false))
        for (thing in garden.things) {
            land.addChild(make(thing))
            breathe()
        }
        steps.done("garden")
        val meadow = models.make("meadow")
        meadow.shadows(casts = false)
        // Far things need no shadows, and must not cost any.
        listOf("hedges", "country").forEach { meadow.findEntity(it)?.shadows(casts = false, receives = false) }
        land.addChild(meadow)
        steps.done("meadow")
        for (it in lawn) {
            land.addChild(ModelEntity(it.mesh().mine(), turf).shadows(casts = false))
            breathe()
        }
        steps.done("lawn")
    }

    /** The day the garden was made ready for, once everything but the guests is there. */
    var ready: Sun? = null

    /** Where the props go and the hedgehog walks, until [decorate] has put them there. */
    var guests: Pair<List<PropAt>, Pair<Vec, Vec>?>? = null

    /**
     * What a gardener leaves about, and the animals. If they are not loaded yet, all this comes when the garden is
     * already on show. Whatever cannot be loaded is left out.
     */
    suspend fun decorate() {
        val (props, walk) = guests ?: return
        guests = null
        walk?.let { (from, to) -> animals.walkAlong(from + PATH, to + PATH) }
        props.firstOrNull { it.prop == Prop.BENCH }?.let { bench ->
            // On the cushion. It turns with the bench.
            val at = Stand(0.0, bench.turn).toRoom(Vec(-0.36, 0.53, 0.02))
            animals.sleepAt(Vec(bench.x, 0.0, bench.z) + PATH + at, bench.turn.toFloat() + 15f)
        }
        animals.load()
        for (at in props) {
            breathe()
            val model = models.find(at.prop.model) ?: continue
            model.part("glass")?.paint(window)
            model.position = (Vec(at.x, 0.0, at.z) + PATH).metres()
            model.quaternion = aboutY(at.turn.toFloat())
            land.addChild(model.shadows())
        }
    }

    /** Best is a perch at the height of the eyes, ahead of the player. The top of a tree is hidden by its own leaves. */
    private fun perch(): Vector3 {
        val best =
            garden.things
                .filter { it.kind != Kind.BED }
                .maxByOrNull {
                    val away = hypot(it.x - spot.x, it.z - spot.z).coerceAtLeast(0.1)
                    val ahead = ((it.x - spot.x) * spot.lookX + (it.z - spot.z) * spot.lookZ) / away
                    ahead * 1.5 + if (it.kind == Kind.FENCE || it.kind == Kind.SHED) 1.0 else if (it.kind == Kind.HOUSE) 0.5 else 0.0
                }
        // A garden without anything tall: on the bricks at its end.
        return best?.let { Vec(it.x, 0.0, it.z).metres() + it.perch(place) }
            ?: Vec(spot.lookX * (PLOT / 2), 0.05, spot.lookZ * (PLOT / 2)).metres()
    }

    /** Where the robin waits: on the grass before the player, a little to the left, where no leaves hide it. */
    private val greeting: Vector3? by lazy {
        listOf(-32.0, -44.0, -20.0, 30.0, 44.0)
            .map { Stand(0.0, -it).toRoom(Vec(spot.lookX, 0.0, spot.lookZ)) * 1.25 + Vec(spot.x, 0.02, spot.z) }
            .firstOrNull { at -> garden.things.all { it.distance(at.x, at.z) > 0.2 } }
            ?.metres()
    }

    /** It sits in the grass when the player opens their eyes, and flies off. Later it comes back for worms. */
    private fun leadRobin(seconds: Float) {
        val robin = animals.robin ?: return
        val at = greeting
        when (robinIs) {
            Now.NOT_HERE -> {
                robin.home = perch()
                if (veiled > 0.6f && at != null) {
                    robin.sitAt(at, facing(spot.x - at.x, spot.z - at.z).toFloat())
                    robinIs = Now.WAITING
                } else {
                    // Too late for that: nothing may pop up before the player's eyes, so it comes flying.
                    robin.comeFrom(Vec(spot.x + spot.lookX * 30, 12.0, spot.z + spot.lookZ * 30).metres())
                    robinIs = Now.AT_HOME
                }
            }
            Now.WAITING -> {
                if (veiled == 0f) wait += seconds
                if (wait > 1.3f) {
                    at?.let(onTakeOff)
                    robin.goHome()
                    robinIs = Now.AT_HOME
                    wait = 0f
                }
            }
            Now.AT_HOME -> {
                wait += seconds
                if (wait > 26f && blooming.isNotEmpty()) {
                    wait = 0f
                    robin.visit(blooming.random().corner(Vec(spot.x, 0.0, spot.z)), 7f)
                }
            }
        }
    }

    private enum class Now { NOT_HERE, WAITING, AT_HOME }

    private suspend fun make(thing: Thing): Entity {
        val holder = Entity()
        when (thing.kind) {
            Kind.HOUSE ->
                holder.addChild(models.make(place.house).also { it.part("glass")?.paint(window) })
            Kind.BED -> {
                holder.addChild(models.make("bed"))
                val name = thing.crop!!.model
                // One more entity in between, so that growing does not undo the scale of the model.
                val (well, sad) = listOf(name, "${name}_sad").map { Entity().apply { addChild(models.make(it)) } }
                holder.addChild(well)
                holder.addChild(sad)
                plants[thing.id] = Plants(well, sad)
            }
            Kind.TREE -> holder.addChild(models.make("tree").also { crown = it.findEntity("leaves") })
            else -> holder.addChild(models.make(thing.kind.name.lowercase()))
        }
        holder.shadows()
        holder.position = Vec(thing.x, 0.0, thing.z).metres()
        if (thing.turned) holder.quaternion = aboutY(90f)
        return holder
    }

    fun showHappy(ids: Set<String>) {
        plants.forEach { (id, them) -> them.feel(id in ids) }
        blooming = garden.beds.filter { it.id in ids }
        happy = blooming.map { Vec(it.x, 0.0, it.z).metres() * (1 / BUTTERFLY) }
        animals.showBlooming(blooming)
    }

    private var ground: TextureResource? = null

    fun showGround(bitmap: Bitmap) {
        val next = TextureResource.create(bitmap)
        turf.setBaseColorTexture(next)
        ground?.close()
        ground = next
    }

    fun moveSun(direction: Vec) {
        sky.moveSun(direction)
        sunNearby = (Vec(spot.x, EYE_HEIGHT, spot.z) + direction * 2.0).metres()
        animals.showSun(direction)
        placeHour(direction)
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clearness(direction) * 2.2f).coerceIn(0f, 1f)
        if (lamps == this.lamps || abs(lamps - this.lamps) < 0.01f) return
        this.lamps = lamps
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
    }

    /** Leaves in the wind, plants, butterflies and clouds. Never the player, nor the ground. */
    fun tick(seconds: Float) = meter.frame { live(seconds) }

    private val meter = FrameMeter("stage", root)

    private fun live(seconds: Float) {
        time += seconds
        plants.values.forEach { it.tick(seconds, time) }
        butterflies.forEach { it.tick(seconds, time, happy, dance = 0f) }
        crown?.quaternion = aboutX(0.5f * sin(time * 1.1f) + 0.25f * sin(time * 2.7f))
        leadRobin(seconds)
        animals.tick(seconds)
        sky.tick(time)
    }

    /** Made for this visit, and closed with it. Those of the models stay for the next. */
    private val made = mutableListOf<Resource>()

    private fun <T : Resource> T.mine() = also { made += it }

    /** Leaves nothing of this visit behind: the next one makes its own. */
    fun close() {
        listOfNotNull(root, veil).forEach { if (it.valid) it.destroy(true) }
        sky.close()
        (made + turf + window + body + dark + wings + listOfNotNull(ground)).forEach { if (it.valid) it.close() }
        if (models.inUse == place.house) models.inUse = null
    }
}

/** Lets a frame go by. A yield would not: Compose runs all that waits before it gives the thread back. */
private suspend fun breathe() = delay(1)

/** The file of a prop in models/. */
val Prop.model
    get() = name.lowercase()

/** A room of invisible walls around the player: wherever a pinch points, it finds something to hold. */
private fun pinchRoom(): Entity {
    val size = PINCH_AWAY * 2
    fun wall(w: Float, h: Float, d: Float, x: Float, y: Float, z: Float) =
        ShapeResource.createBox(Vector3(w, h, d)).offsetByTranslation(Vector3(x, y, z))
    val walls =
        listOf(-1f, 1f).flatMap { side ->
            listOf(
                wall(0.1f, size, size, side * PINCH_AWAY, PINCH_AWAY, 0f),
                wall(size, size, 0.1f, 0f, PINCH_AWAY, side * PINCH_AWAY),
            )
        } +
            wall(size, 0.1f, size, 0f, -0.05f, 0f) +
            wall(size, 0.1f, size, 0f, size, 0f)
    return Entity().apply {
        components.set(CollisionComponent(walls, PhysicsMaterialResource(0.5f, 0.5f, 0f)))
        components.set(InteractableComponent())
    }
}

/** The lawn between the blades, with the top left of its picture in the north-west corner. V goes up. */
private fun groundMesh(): MeshResource {
    val half = (PLOT / 2).toFloat()
    val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, z) -> Vector3(x * half, 0f, z * half) },
            triangleIndices = listOf(0, 3, 2, 0, 2, 1),
            normals = corners.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = corners.map { (x, z) -> Vector2((x + 1) / 2, (1 - z) / 2) },
        ),
        boxBetween(Vector3(-half, -0.01f, -half), Vector3(half, 0.01f, half)),
        "ground",
    )
}

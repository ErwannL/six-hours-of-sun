package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AnchorEntity
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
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
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import sixhours.EYE_HEIGHT
import sixhours.Garden
import sixhours.Growing
import sixhours.Kind
import sixhours.PLOT
import sixhours.Place
import sixhours.Pose
import sixhours.Prop
import sixhours.PropAt
import sixhours.Spot
import sixhours.Stand
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.distance
import sixhours.facing
import sixhours.softly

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

/** How deep the soil under the plot is while the garden is still a model, in garden metres. */
private const val SOIL_DEEP = 0.7f

/** The parts of the way from the small garden to the true one in which the sky and then the land appear. */
private val SKY_COMES = 0.0..0.38
private val LAND_COMES = 0.42..0.8
private val LIGHTS_COME = 0.45..0.75

/**
 * The garden of the table at its true size, one metre for one metre. The player stands at the origin of
 * the stage, on the floor. The garden grows around them until it has that size, and then never moves.
 */
class InsideScene(val garden: Garden, val place: Place, val spot: Spot, private val models: Models) {
    /** The stage itself: the player's feet at the origin, what they first see towards -z. */
    val root = Entity()

    /** Everything with a place in the garden, in garden metres. */
    val land = Entity()
    val sky = SkyDome()

    /** What there is to read and to press. It comes when the garden has come to rest. */
    val pages = Entity()

    /** What a gardener leaves about, outside the plot: it comes with the meadow. */
    private val outside = Entity()

    /** The country around the plot, part by part. Next to a bed and a cupboard it would only be in the way. */
    private var country = listOf<Entity>()

    /** A model needs something to stand on. At true size it is under the ground. */
    private val earth = matt(BlendingMode.OPAQUE, 0x4A3526)
    private val block = box(2 * EDGING, SOIL_DEEP, 2 * EDGING, earth).at(0f, -SOIL_DEEP / 2 - 0.04f, 0f)

    /** Whether the garden stands still, at its true size. */
    var atRest = true
        private set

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
    var veiled = 1f
        private set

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
        root.addChild(land)
        root.addChild(pages)
        land.addChild(outside)
        land.addChild(block.shadows(casts = false))
        // The sky is centred on the player's eyes, so that the sun stands where the simulation says. It has its
        // true size at once, and never moves: something steady to hold on to while the garden grows.
        sky.entity.position = Vec(0.0, EYE_HEIGHT, 0.0).metres()
        sky.entity.quaternion = aboutY(spot.turn.toFloat())
        root.addChild(sky.entity)
        sky.lightUp(land)
        flight.scale = Vector3(BUTTERFLY, BUTTERFLY, BUTTERFLY)
        butterflies.forEach { flight.addChild(it.entity) }
        flight.shadows(casts = false, receives = false)
        land.addChild(flight)
        outside.addChild(animals.entity)
        root.addChild(pinchRoom())
        dark.setBaseColor(Color4(0f, 0f, 0f, 1f))
        dark.toGlobal()
        // The table must not drop this house while it is wanted here.
        models.inUse = place.house
        stand(Pose(spot.around(Vec(0.0, 0.0, 0.0)), 1.0, spot.turn, 0.0))
        block.enabled = false
    }

    private fun stand(pose: Pose) {
        val size = pose.scale.toFloat()
        land.position = pose.at.metres()
        land.scale = Vector3(size, size, size)
        // As the table does it: turned about its own vertical, then tipped.
        land.quaternion = aboutX(pose.tip.toFloat()) * aboutY(pose.turn.toFloat())
        sky.fitShadows(size)
    }

    private var way: Growing? = null

    /** Leaves its true size, for a way that begins or ends at a table turned by [tableTurn]. */
    fun depart(tableTurn: Float) {
        atRest = false
        pages.enabled = false
        hourSign.enabled = false
        way = Growing(garden, spot, tableTurn.toDouble())
    }

    /** Small, in the player's room: [part] goes from 0, as it is on the table, to 1, upright. */
    fun straighten(part: Double) {
        stand(way?.straighten(part) ?: return)
    }

    /** [part] goes from 0, small, to 1, all around the player. */
    fun grow(part: Double) {
        stand(way?.grow(part) ?: return)
        block.enabled = part < 0.9
        sky.appear(part.within(SKY_COMES), part.within(LIGHTS_COME))
        showCountry(part.within(LAND_COMES))
    }

    /** From now on the garden stands still, and can be used. */
    fun arrive() {
        if (way != null) grow(1.0)
        way = null
        atRest = true
        pages.enabled = true
    }

    private var seen = 1f

    /** Lets the land around the plot fade in, from 0 to 1. */
    private fun showCountry(part: Float) {
        // Every step goes to each part of it, and in twenty steps nobody sees one.
        val next = ceil(part * 20) / 20
        if (next == seen) return
        val whole = next == 1f || seen == 1f
        seen = next
        for (it in country + outside) {
            it.enabled = next > 0f
            // Without the component everything is drawn as solid as before.
            if (next == 1f) it.components.remove(OpacityControllerComponent::class.java)
            else if (whole) it.components.set(OpacityControllerComponent(next))
            else it.components[OpacityControllerComponent::class.java]?.opacity = next
        }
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
        country = COUNTRY.mapNotNull(meadow::part)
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
            outside.addChild(model.shadows())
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
                if ((veiled > 0.6f || !atRest) && at != null) {
                    robin.sitAt(at, facing(spot.x - at.x, spot.z - at.z).toFloat())
                    robinIs = Now.WAITING
                } else {
                    // Too late for that: nothing may pop up before the player's eyes, so it comes flying.
                    robin.comeFrom(Vec(spot.x + spot.lookX * 30, 12.0, spot.z + spot.lookZ * 30).metres())
                    robinIs = Now.AT_HOME
                }
            }
            Now.WAITING -> {
                if (veiled == 0f && atRest) wait += seconds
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
    fun tick(seconds: Float) {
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
        (made + turf + earth + window + body + dark + wings + listOfNotNull(ground)).forEach { if (it.valid) it.close() }
        if (models.inUse == place.house) models.inUse = null
    }
}

/** From the middle of the plot to the outside of the bricks around it. */
private const val EDGING = 5.12f

/** What the model of the meadow holds besides those bricks, which belong to the plot. */
private val COUNTRY = listOf("country", "meadow", "wall", "tufts", "hedges")

/** Where this is in [range]: 0 before it and 1 after it, with soft ends. */
private fun Double.within(range: ClosedFloatingPointRange<Double>) =
    softly((this - range.start) / (range.endInclusive - range.start)).toFloat()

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

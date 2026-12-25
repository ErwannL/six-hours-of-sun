package com.erwannl.sixhours

import android.graphics.Bitmap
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
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.sin
import sixhours.EYE_HEIGHT
import sixhours.Garden
import sixhours.Kind
import sixhours.PLOT
import sixhours.Place
import sixhours.Spot
import sixhours.Thing
import sixhours.Vec

/** The walls that catch a pinch are this far from the player, on every side. They cannot be seen. */
const val PINCH_AWAY = 3f

/** Butterflies are drawn for the table, where they are as big as a bed. Here one is four centimetres wide. */
private const val BUTTERFLY = 4f

/**
 * The garden of the table at its true size, one metre for one metre. The player stands at the origin of
 * the stage, on the floor. The garden is put around them once, and then never moves.
 */
class InsideScene(private val garden: Garden, private val place: Place, private val spot: Spot) {
    /** The stage itself: the player's feet at the origin, what they first see towards -z. */
    val root = Entity()

    /** Everything with a place in the garden, in garden metres. */
    val land = Entity()
    val sky = SkyDome()

    /** Black before the player's eyes, for the way in and the way out. It follows the head. */
    val veil: Entity = AnchorEntity(AnchorTarget.createCameraTarget())
    private val dark = UnlitMaterial.create(BlendingMode.TRANSPARENT)

    private val models = Models()
    private val turf = matt(BlendingMode.OPAQUE)
    private val window = matt(BlendingMode.OPAQUE, 0x1B2A33, rough = 0.08f)
    private val body = matt(BlendingMode.OPAQUE, 0x1D1A17)
    private val wings = listOf(0xF5F1E4, 0xF08A2C, 0x5C9BE6).map { matt(BlendingMode.OPAQUE, it, rough = 0.7f) }
    private val flight = Entity()
    private val butterflies = List(4) { Butterfly(wings[it % wings.size], body, it) }
    private val plants = mutableMapOf<String, Plants>()
    private var happy = listOf<Vector3>()
    private var crown: Entity? = null
    private var time = 0f

    /** Where the sun stands, for the sounds: in its true direction, but near enough to be heard. */
    var sunNearby = Vector3.ZERO
        private set

    init {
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
        root.addChild(pinchRoom())
        dark.setBaseColor(Color4(0f, 0f, 0f, 1f))
        veil.addChild(ModelEntity(domeMesh(0.3f, "veil", lowest = -90), dark))
        showVeil(1f)
    }

    /** [part] goes from 0, nothing before the eyes, to 1, black. */
    fun showVeil(part: Float) {
        dark.setOpacity(part)
        veil.enabled = part > 0f
    }

    /** What anybody would notice missing comes first; the meadow and the grass last. */
    suspend fun build(lawn: List<Pair<MeshModel, BoundingBox>>) {
        val ground = ModelEntity(groundMesh(), turf)
        land.addChild(ground.shadows(casts = false))
        garden.things.forEach { land.addChild(make(it)) }
        lawn.forEach { land.addChild(ModelEntity(it.mesh(), turf).shadows(casts = false)) }
        val meadow = models.make("meadow")
        meadow.shadows(casts = false)
        // Far things need no shadows, and must not cost any.
        listOf("hedges", "country").forEach { meadow.findEntity(it)?.shadows(casts = false, receives = false) }
        land.addChild(meadow)
        sky.loadSkylight()
    }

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
        happy = garden.beds.filter { it.id in ids }.map { Vec(it.x, 0.0, it.z).metres() * (1 / BUTTERFLY) }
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
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clearness(direction) * 2.2f).coerceIn(0f, 1f)
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
    }

    /** Leaves in the wind, plants, butterflies and clouds. Never the player, nor the ground. */
    fun tick(seconds: Float) {
        time += seconds
        plants.values.forEach { it.tick(seconds, time) }
        butterflies.forEach { it.tick(seconds, time, happy, dance = 0f) }
        crown?.quaternion = aboutX(0.5f * sin(time * 1.1f) + 0.25f * sin(time * 2.7f))
        sky.tick(time)
    }

    /** Frees the models: they are large, and the table is about to load its own. */
    fun close() {
        listOf(root, veil).forEach { if (it.valid) it.destroy(true) }
        models.close()
        // These were made to outlive the things they are on.
        (listOf(turf, window, body) + wings).forEach { if (it.valid) it.close() }
        ground?.takeIf { it.valid }?.close()
    }
}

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
        BoundingBox(Vector3(-half, -0.01f, -half), Vector3(half, 0.01f, half)),
        "ground",
    )
}

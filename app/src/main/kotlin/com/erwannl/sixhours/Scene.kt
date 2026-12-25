package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import sixhours.Kind
import sixhours.METRE_ON_TABLE
import sixhours.PLOT
import sixhours.Place
import sixhours.Stand
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec

/** Metres on the table for one metre of garden: a 10 m plot becomes 56 cm. */
const val SCALE = METRE_ON_TABLE.toFloat()

/** How far from the middle of the plot the little sun travels. */
private const val ARC = 0.38f
private const val ARC_STEPS = 72
private const val ARC_SIDES = 6
private const val HOURS = 24

/** How far the garden is tipped towards the player, in degrees. */
const val TIP = 32.0
private const val PLOT_ON_TABLE = (PLOT * SCALE).toFloat()

/** Where the garden stands in the volume. */
private val EASEL = Vector3(-0.33f, -0.14f, -0.06f)

fun Vec.onTable() = Vector3((x * SCALE).toFloat(), (y * SCALE).toFloat(), (z * SCALE).toFloat())

fun Vector3.inGarden() = Vec(x / SCALE.toDouble(), y / SCALE.toDouble(), z / SCALE.toDouble())

/** Every entity on the table. It only shows things: [Game] decides where they are. */
class Scene {
    /** Stands still in the volume, garden on the left, panel on the right. */
    val root = Entity()

    /** The garden and its sun. Turned by the player; everything on it is placed in its own space. */
    val table = Entity()
    private val easel = Entity()
    private var turned = 0.0

    private val paint = Paint()
    private val models = Models()

    /** What stands in the garden now, by the id of the thing. */
    private val things = mutableMapOf<String, Entity>()

    /** Everything ever built, to be used again: a garden often has the same shed as the last one. */
    private val built = mutableMapOf<String, Entity>()
    private val plants = mutableMapOf<String, Plants>()
    private var happy = setOf<String>()

    private val turf = matt(BlendingMode.OPAQUE)
    private var turfTexture: TextureResource? = null
    private val ground = ModelEntity(plotMesh(), turf)

    private val sunBall = ball(0.024f, paint.sun)
    private val halo = List(4) { ball(0.03f + 0.008f * it, paint.halo[it]) }
    private val sunLight = Entity()
    private val sunLamp = DirectionalLightComponent(Color4(1f, 0.93f, 0.8f, 1f), SUNLIGHT, true)
    private var path: Entity? = null
    private val hours = List(HOURS) { ball(if (it == 12) 0.0055f else 0.0032f, paint.brass) }
    private var label: Entity? = null

    private val butterflies = List(4) { Butterfly(paint.wings[it % paint.wings.size], paint.dark, it) }
    private var time = 0f

    init {
        // Tipped towards the player like a book on a stand: from a chair, a flat plot is just a line.
        // Set back a little, or a tall house near the front edge sticks out of the volume and is cut.
        easel.position = EASEL
        easel.quaternion = aboutX(TIP.toFloat())
        root.addChild(easel)
        easel.addChild(table)
        table.addChild(north())
        table.addChild(ground)
        ground.canBeDragged(
            ShapeResource.createBox(Vector3(PLOT_ON_TABLE, 0.03f, PLOT_ON_TABLE))
                .offsetByTranslation(Vector3(0f, -0.015f, 0f))
        )
        hours.forEach { table.addChild(it) }

        halo.forEach { sunBall.addChild(it) }
        sunBall.canBeGrabbed(ShapeResource.createSphere(0.045f))
        table.addChild(sunBall)
        sunLight.components.set(sunLamp)
        table.addChild(sunLight)
        butterflies.forEach { table.addChild(it.entity) }
        table.family().forEach { it.shadows() }
        (listOf(sunBall) + halo + hours).forEach { it.shadows(casts = false, receives = false) }
    }

    /** The parts that every garden shares. */
    suspend fun load() {
        table.addChild(model("plot").shadows())
        val lawn = model("lawn").shadows(casts = false)
        (lawn.findEntity("lawn") ?: lawn).paint(turf)
        table.addChild(lawn)
    }

    /** The player's eye, in lengths of the sun's path. */
    val eyeOnSunPath
        get() = Stand(TIP, turned).eye * (1 / ARC.toDouble())

    /** Turns a movement in the volume into the same movement on the table. */
    fun ontoTable(v: Vector3, pointing: Boolean): Vector3 {
        val stand = Stand(TIP, turned)
        val inRoom = Vec(v.x.toDouble(), v.y.toDouble(), v.z.toDouble())
        val moved = if (pointing) stand.followPointer(inRoom) else stand.toGarden(inRoom)
        return Vector3(moved.x.toFloat(), moved.y.toFloat(), moved.z.toFloat())
    }

    fun turnTable(degrees: Float) {
        turned = degrees.toDouble()
        table.quaternion = aboutY(degrees)
        placeLabel()
    }

    /** The lawn moves the sun too: pinching anywhere on it is easier than reaching for the sun. */
    fun isSun(entity: Entity) = entity.id == sunBall.id || entity.id == ground.id

    /** The id of the thing [entity] stands for, if it stands for one. */
    fun thingAt(entity: Entity) = things.entries.firstOrNull { it.value.id == entity.id }?.key

    fun positionOf(entity: Entity) = if (isSun(entity)) sunPosition else entity.position

    val sunPosition
        get() = sunBall.position

    /** Puts the models of a new garden on the table. */
    suspend fun build(all: List<Thing>, place: Place) {
        val next = all.associate { thing -> thing.id to built.getOrPut(keyOf(thing, place)) { make(thing, place) } }
        things.values.forEach { it.removeFromParent() }
        things.clear()
        things.putAll(next)
        things.values.forEach { table.addChild(it) }
    }

    fun place(all: List<Thing>) =
        all.forEach { thing ->
            things[thing.id]?.let {
                it.position = Vec(thing.x, 0.0, thing.z).onTable()
                it.quaternion = if (thing.turned) QUARTER_TURN else NO_TURN
            }
        }

    /** The beds that get the light they ask for. */
    fun showHappy(ids: Set<String>) {
        happy = ids
        plants.forEach { (id, them) -> them.feel(id in ids) }
    }

    fun drawArc(sun: Sun) {
        path?.destroy(true)
        path =
            ModelEntity(pathMesh(sun), paint.brass).also {
                table.addChild(it)
                it.shadows(casts = false, receives = false)
            }
        hours.forEachIndexed { hour, bead ->
            val up = hour > sun.sunrise && hour < sun.sunset
            bead.enabled = up
            if (up) bead.position = sun.direction(hour.toDouble()).onArc()
        }
    }

    fun moveSun(direction: Vec) {
        sunBall.position = direction.onArc()
        sunLight.quaternion = lightTowards(direction)
        // Low sun shines through more air: it turns orange and weakens.
        val height = direction.y.toFloat().coerceIn(0f, 1f)
        val clear = (height / 0.5f).coerceAtMost(1f).let { it * (2 - it) }
        sunLamp.color = Color4(1f, 0.52f + 0.41f * clear, 0.22f + 0.60f * clear, 1f)
        sunLamp.intensity = SUNLIGHT * (0.3f + 0.7f * clear)
        paint.showSun(clear)
        placeLabel()
    }

    /** The little sign with the hour, which stays above the sun and upright. */
    fun carryLabel(entity: Entity) {
        label = entity
        root.addChild(entity)
        placeLabel()
    }

    private fun placeLabel() {
        val sun = sunBall.position
        val at = Stand(TIP, turned).toRoom(Vec(sun.x.toDouble(), sun.y.toDouble(), sun.z.toDouble()))
        label?.position = EASEL + Vector3(at.x.toFloat(), at.y.toFloat() + 0.06f, at.z.toFloat())
    }

    fun showGround(bitmap: Bitmap) {
        val next = TextureResource.create(bitmap)
        turf.setBaseColorTexture(next)
        turfTexture?.close()
        turfTexture = next
    }

    /** What moves by itself: leaves in the wind, plants that perk up, butterflies. */
    fun tick(seconds: Float) {
        time += seconds
        plants.forEach { (id, them) -> if (id in things) them.tick(seconds, time) }
        val beds = happy.mapNotNull { things[it]?.position }
        butterflies.forEach { it.tick(seconds, time, beds) }
        crown?.quaternion = aboutX(0.5f * sin(time * 1.1f) + 0.25f * sin(time * 2.7f))
    }

    /** Frees every model: the full-size garden is about to load its own. */
    fun close() {
        (listOf(root) + built.values).forEach { if (it.valid) it.destroy(true) }
        models.close()
    }

    private var crown: Entity? = null

    private suspend fun model(name: String) =
        models.make(name).also { it.scale = Vector3(SCALE, SCALE, SCALE) }

    private fun keyOf(thing: Thing, place: Place) =
        when (thing.kind) {
            Kind.HOUSE -> place.house
            Kind.BED -> "bed ${thing.id}"
            else -> thing.kind.name.lowercase()
        } + if (thing.movable) " loose" else ""

    private suspend fun make(thing: Thing, place: Place): Entity {
        val holder = Entity()
        when (thing.kind) {
            Kind.HOUSE ->
                holder.addChild(model(place.house).also { it.findEntity("glass")?.paint(paint.window) })
            Kind.BED -> {
                holder.addChild(model("bed"))
                val name = thing.crop!!.model
                // One more entity in between, so that growing does not undo the scale of the model.
                val (well, sad) = listOf(name, "${name}_sad").map { Entity().apply { addChild(model(it)) } }
                holder.addChild(well)
                holder.addChild(sad)
                plants[thing.id] = Plants(well, sad).apply { feel(thing.id in happy) }
            }
            Kind.TREE -> holder.addChild(model("tree").also { crown = it.findEntity("leaves") })
            else -> holder.addChild(model(thing.kind.name.lowercase()))
        }
        holder.shadows()
        if (thing.movable) {
            val height = maxOf(thing.kind.height, 0.8)
            val shape = ShapeResource.createBox(Vec(thing.kind.width, height, thing.kind.depth).onTable())
            holder.canBeGrabbed(shape.offsetByTranslation(Vec(0.0, height / 2, 0.0).onTable()))
        }
        return holder
    }

    /** A brass plate with an N, screwed to the north side of the tray. */
    private fun north(): Entity {
        val plate = Entity()
        plate.addChild(ModelEntity(MeshResource.createCylinder(0.004f, 0.017f), paint.brass))
        for (x in listOf(-0.0055f, 0.0055f)) {
            plate.addChild(box(0.003f, 0.002f, 0.017f, paint.dark).at(x, 0.003f, 0f))
        }
        plate.addChild(box(0.003f, 0.002f, 0.0195f, paint.dark).at(0f, 0.003f, 0f).apply { quaternion = aboutY(33f) })
        return plate.at(0f, -0.022f, -PLOT_ON_TABLE / 2 - 0.022f)
    }
}

private const val SUNLIGHT = 2200f

private class Paint {
    val sun = glow(0xFFE9B0)
    val halo = List(4) { glow(0xFFC45A, BlendingMode.ADD).apply { setOpacity(0.22f - 0.05f * it) } }
    val brass = matt(BlendingMode.OPAQUE, 0xC79A4B, rough = 0.32f, metal = 1f)
    val dark = matt(BlendingMode.OPAQUE, 0x1D1A17)
    val window = matt(BlendingMode.OPAQUE, 0x1B2A33, rough = 0.08f)
    val wings = listOf(0xF5F1E4, 0xF08A2C, 0x5C9BE6).map { matt(BlendingMode.OPAQUE, it, rough = 0.7f) }

    /** [clear] goes from 0 at sunrise and sunset to 1 when the sun is high. */
    fun showSun(clear: Float) {
        sun.setBaseColor(Color4(1f, 0.62f + 0.34f * clear, 0.25f + 0.55f * clear, 1f))
        halo.forEach { it.setBaseColor(Color4(1f, 0.42f + 0.35f * clear, 0.12f + 0.3f * clear, 1f)) }
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clear * 2.2f).coerceIn(0f, 1f)
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
    }

    private fun glow(hex: Int, mode: BlendingMode = BlendingMode.OPAQUE) =
        UnlitMaterial.create(mode).apply {
            setBaseColor(colour(hex))
            toGlobal()
        }
}

fun matt(mode: BlendingMode, hex: Int = 0xFFFFFF, rough: Float = 0.9f, metal: Float = 0f) =
    PhysicallyBasedMaterial.create(mode).apply {
        setBaseColor(colour(hex))
        setRoughness(rough)
        setMetallic(metal)
        // Shared by every garden: without this, clearing one garden closes them.
        toGlobal()
    }

fun colour(hex: Int) = Color4.fromSRGBHex("#%06X".format(hex))

private fun box(w: Float, h: Float, d: Float, material: Material) =
    ModelEntity(MeshResource.createBox(Vector3(w, h, d), 0f), material)

private fun ball(radius: Float, material: Material) =
    ModelEntity(MeshResource.createSphere(radius), material)

private fun Entity.at(x: Float, y: Float, z: Float) = apply { position = Vector3(x, y, z) }

/** An entity can be dragged only with both of these. */
private fun Entity.canBeDragged(shape: ShapeResource) {
    components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource(0.5f, 0.5f, 0f)))
    components.set(InteractableComponent())
}

private fun Entity.canBeGrabbed(shape: ShapeResource) {
    canBeDragged(shape)
    components.set(HoverEffectComponent())
}

var Entity.position: Vector3
    get() = components[TransformComponent::class.java]?.position ?: Vector3.ZERO
    set(value) {
        components[TransformComponent::class.java]?.position = value
    }

var Entity.quaternion: Quat
    get() = components[TransformComponent::class.java]?.quaternion ?: NO_TURN
    set(value) {
        components[TransformComponent::class.java]?.quaternion = value
    }

var Entity.scale: Vector3
    get() = components[TransformComponent::class.java]?.scaleVector ?: Vector3(1f, 1f, 1f)
    set(value) {
        components[TransformComponent::class.java]?.scaleVector = value
    }

/** The plot's surface, facing up, with the top left of the picture in the north-west corner. V goes up. */
private fun plotMesh(): MeshResource {
    val half = PLOT_ON_TABLE / 2
    val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, z) -> Vector3(x * half, 0f, z * half) },
            triangleIndices = listOf(0, 3, 2, 0, 2, 1),
            normals = corners.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = corners.map { (x, z) -> Vector2((x + 1) / 2, (1 - z) / 2) },
        ),
        BoundingBox(Vector3(-half, -0.001f, -half), Vector3(half, 0.001f, half)),
        "plot",
    )
}

/** The sun's way across the sky from sunrise to sunset, as a thin rod. */
private fun pathMesh(sun: Sun): MeshResource {
    val rings =
        (0..ARC_STEPS).map { i ->
            val hour = sun.sunrise + sun.dayLength * i / ARC_STEPS
            val centre = sun.direction(hour)
            val ahead = (sun.direction(hour + 0.05) - sun.direction(hour - 0.05)).unit()
            val out = (centre - ahead * (centre dot ahead)).unit()
            val side = Vec(ahead.y * out.z - ahead.z * out.y, ahead.z * out.x - ahead.x * out.z, ahead.x * out.y - ahead.y * out.x)
            (0 until ARC_SIDES).map { s ->
                val a = 2 * PI * s / ARC_SIDES
                centre.onArc() to (out * cos(a) + side * sin(a))
            }
        }
    val normals = rings.flatten().map { (_, n) -> Vector3(n.x.toFloat(), n.y.toFloat(), n.z.toFloat()) }
    val reach = ARC + 0.01f
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = rings.flatten().zip(normals) { (centre, _), n -> centre + n * 0.0011f },
            triangleIndices =
                (0 until ARC_STEPS).flatMap { i ->
                    (0 until ARC_SIDES).flatMap { s ->
                        val a = i * ARC_SIDES + s
                        val b = i * ARC_SIDES + (s + 1) % ARC_SIDES
                        listOf(a, b, b + ARC_SIDES, a, b + ARC_SIDES, a + ARC_SIDES)
                    }
                },
            normals = normals,
            tangents = emptyList(),
            uv0 = normals.map { Vector2(0f, 0f) },
        ),
        BoundingBox(Vector3(-reach, -reach, -reach), Vector3(reach, reach, reach)),
        "path",
    )
}

fun Vector3.onSunPath() = Vec(x / ARC.toDouble(), y / ARC.toDouble(), z / ARC.toDouble())

private fun Vec.onArc() = Vector3((x * ARC).toFloat(), (y * ARC).toFloat(), (z * ARC).toFloat())

private val NO_TURN = Quat(0f, 0f, 0f, 1f)
private val QUARTER_TURN = aboutY(90f)

private fun sine(degrees: Float) = sin(Math.toRadians(degrees / 2.0)).toFloat()

private fun cosine(degrees: Float) = cos(Math.toRadians(degrees / 2.0)).toFloat()

fun aboutX(degrees: Float) = Quat(sine(degrees), 0f, 0f, cosine(degrees))

fun aboutY(degrees: Float) = Quat(0f, sine(degrees), 0f, cosine(degrees))

fun aboutZ(degrees: Float) = Quat(0f, 0f, sine(degrees), cosine(degrees))

/** A light shines along its own -z axis: this turns -z to point away from the sun. */
fun lightTowards(sun: Vec): Quat {
    // Shortest turn from (0, 0, -1) to -sun: axis = from × to, w = 1 + from · to.
    val w = 1 + sun.z
    if (w < 1e-6) return aboutY(180f)
    val length = sqrt(sun.y * sun.y + sun.x * sun.x + w * w)
    return Quat((-sun.y / length).toFloat(), (sun.x / length).toFloat(), 0f, (w / length).toFloat())
}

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
import kotlin.math.sqrt
import sixhours.Crop
import sixhours.Kind
import sixhours.METRE_ON_TABLE
import sixhours.PLOT
import sixhours.Stand
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec

/** Metres on the table for one metre of garden: a 10 m plot becomes 56 cm. */
const val SCALE = METRE_ON_TABLE.toFloat()

/** How far from the middle of the plot the little sun travels. */
private const val ARC = 0.38f
private const val ARC_DOTS = 41

/** Roofs stick out a little, or their sides flicker against the walls. */
private const val EAVES = 0.2

/** How far the garden is tipped towards the player, in degrees. */
const val TIP = 32.0
private const val PLOT_ON_TABLE = (PLOT * SCALE).toFloat()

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
    private val things = mutableMapOf<String, Entity>()
    private val ground = UnlitMaterial.create(BlendingMode.OPAQUE)
    private var groundTexture: TextureResource? = null

    private val sunBall = ball(0.03f, paint.sun)
    private val sunLight = Entity()
    private val dots = List(ARC_DOTS) { ball(0.0025f, paint.arc) }

    init {
        // Tipped towards the player like a book on a stand: from a chair, a flat plot is just a line.
        // Set back a little, or a tall house near the front edge sticks out of the volume and is cut.
        easel.position = Vector3(-0.33f, -0.14f, -0.06f)
        easel.quaternion = aboutX(TIP.toFloat())
        root.addChild(easel)
        easel.addChild(table)
        table.addChild(ball(0.011f, paint.tomato).at(0f, 0.004f, -PLOT_ON_TABLE / 2 - 0.004f))
        table.addChild(box(PLOT_ON_TABLE + 0.02f, 0.03f, PLOT_ON_TABLE + 0.02f, paint.wood).at(0f, -0.0165f, 0f))
        table.addChild(ModelEntity(plotMesh(), ground).at(0f, 0f, 0f))
        dots.forEach { table.addChild(it) }

        sunBall.canBeGrabbed(ShapeResource.createSphere(0.045f))
        table.addChild(sunBall)
        sunLight.components.set(DirectionalLightComponent(Color4(1f, 0.93f, 0.8f, 1f), 1500f))
        table.addChild(sunLight)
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
    }

    fun isSun(entity: Entity) = entity.id == sunBall.id

    /** The id of the thing [entity] stands for, if it stands for one. */
    fun thingAt(entity: Entity) = things.entries.firstOrNull { it.value.id == entity.id }?.key

    fun positionOf(entity: Entity) = entity.position

    val sunPosition
        get() = sunBall.position

    /** Rebuilds the models for a new garden. */
    fun build(all: List<Thing>) {
        things.values.forEach { it.destroy(true) }
        things.clear()
        all.forEach { thing ->
            val entity = model(thing)
            if (thing.movable) {
                val height = maxOf(thing.kind.height, 0.8)
                val shape =
                    ShapeResource.createBox(
                        Vec(thing.kind.width, height, thing.kind.depth).onTable()
                    )
                entity.canBeGrabbed(shape.offsetByTranslation(Vec(0.0, height / 2, 0.0).onTable()))
            }
            things[thing.id] = entity
            table.addChild(entity)
        }
    }

    fun place(all: List<Thing>) =
        all.forEach { thing ->
            things[thing.id]?.let {
                it.position = Vec(thing.x, 0.0, thing.z).onTable()
                it.quaternion = if (thing.turned) QUARTER_TURN else NO_TURN
            }
        }

    fun drawArc(sun: Sun) =
        dots.forEachIndexed { i, dot ->
            val hour = sun.sunrise + sun.dayLength * i / (ARC_DOTS - 1)
            dot.position = sun.direction(hour).onArc()
        }

    fun moveSun(direction: Vec) {
        sunBall.position = direction.onArc()
        sunLight.quaternion = lightTowards(direction)
    }

    fun showGround(bitmap: Bitmap) {
        val next = TextureResource.create(bitmap)
        ground.setBaseColorTexture(next)
        groundTexture?.close()
        groundTexture = next
    }

    private fun model(thing: Thing): Entity {
        val holder = Entity()
        fun add(part: Entity, x: Double, y: Double, z: Double) {
            part.position = Vec(x, y, z).onTable()
            holder.addChild(part)
        }
        fun block(w: Double, h: Double, d: Double, m: Material) =
            Vec(w, h, d).onTable().let { box(it.x, it.y, it.z, m) }
        fun round(r: Double, m: Material) = ball((r * SCALE).toFloat(), m)

        val kind = thing.kind
        val (w, h, d) = Triple(kind.width, kind.height, kind.depth)
        when (kind) {
            Kind.HOUSE -> {
                add(block(w, h, d, paint.plaster), 0.0, h / 2, 0.0)
                add(block(w + EAVES, 0.2, d + EAVES, paint.slate), 0.0, h - 0.09, 0.0)
                for (side in listOf(-1.0, 1.0)) {
                    val face = side * d / 2
                    add(block(0.9, 2.1, 0.06, paint.door), 0.0, 1.05, face)
                    for (x in listOf(-1.9, 1.9)) {
                        add(block(1.1, 1.2, 0.06, paint.glass), x, 1.6, face)
                        add(block(1.1, 1.0, 0.06, paint.glass), x, 3.4, face)
                    }
                }
            }
            Kind.SHED -> {
                add(block(w, h, d, paint.wood), 0.0, h / 2, 0.0)
                add(block(w + EAVES, 0.12, d + EAVES, paint.slate), 0.0, h - 0.05, 0.0)
                add(block(0.8, 1.8, 0.06, paint.door), 0.0, 0.9, d / 2)
            }
            Kind.FENCE -> {
                val planks = 12
                repeat(planks) { i ->
                    val x = (i + 0.5) / planks * w - w / 2
                    add(block(w / planks * 0.94, h, 0.08, paint.wood), x, h / 2, 0.0)
                }
                for (y in listOf(0.4, 1.4)) add(block(w, 0.12, d * 0.8, paint.door), 0.0, y, 0.0)
            }
            Kind.TREE -> {
                val trunk =
                    ModelEntity(
                        MeshResource.createCylinder(
                            height = Thing.CROWN_HEIGHT.toFloat() * SCALE,
                            radius = Thing.TRUNK.toFloat() * SCALE,
                        ),
                        paint.door,
                    )
                add(trunk, 0.0, Thing.CROWN_HEIGHT / 2, 0.0)
                add(round(Thing.CROWN, paint.leaf), 0.0, Thing.CROWN_HEIGHT, 0.0)
            }
            Kind.BED -> bed(thing, w, d, ::add, ::block, ::round)
        }
        return holder
    }

    private fun bed(
        thing: Thing,
        w: Double,
        d: Double,
        add: (Entity, Double, Double, Double) -> Unit,
        block: (Double, Double, Double, Material) -> Entity,
        round: (Double, Material) -> Entity,
    ) {
        add(block(w, 0.24, d, paint.wood), 0.0, 0.12, 0.0)
        add(block(w - 0.16, 0.06, d - 0.16, paint.soil), 0.0, 0.24, 0.0)
        for (x in listOf(-0.45, 0.0, 0.45)) for (z in listOf(-0.22, 0.22)) {
            when (thing.crop!!) {
                Crop.TOMATO -> {
                    add(block(0.05, 0.9, 0.05, paint.wood), x, 0.7, z)
                    add(round(0.17, paint.leaf), x, 0.75, z)
                    add(round(0.09, paint.tomato), x + 0.13, 0.62, z + 0.1)
                    add(round(0.08, paint.tomato), x - 0.1, 0.9, z + 0.12)
                }
                Crop.LETTUCE -> {
                    add(round(0.16, paint.lettuce), x, 0.32, z)
                    add(round(0.1, paint.leaf), x, 0.42, z)
                }
                Crop.FERN -> {
                    for (turn in listOf(0f, 60f, 120f)) {
                        val frond = block(0.5, 0.04, 0.1, paint.fern)
                        frond.quaternion = aboutY(turn)
                        add(frond, x, 0.42, z)
                    }
                    add(round(0.07, paint.leaf), x, 0.38, z)
                }
            }
        }
    }
}

private class Paint {
    val sun: Material = glow(0xFFC94A)
    val arc: Material = glow(0xF6E3B0)
    val wood = matt(0xA9754A)
    val door = matt(0x5B3D2B)
    val plaster = matt(0xF1E9DA)
    val slate = matt(0x46525A)
    val glass = matt(0x86B3C4)
    val soil = matt(0x3D2A20)
    val leaf = matt(0x3F7D4A)
    val fern = matt(0x2D6B55)
    val lettuce = matt(0x9CCB5A)
    val tomato = matt(0xD9432F)

    private fun matt(hex: Int): Material =
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(colour(hex))
            setRoughness(0.9f)
            setMetallic(0f)
            // Shared by every garden: without this, clearing one garden closes them.
            toGlobal()
        }

    private fun glow(hex: Int): Material =
        UnlitMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(colour(hex))
            toGlobal()
        }

    private fun colour(hex: Int) = Color4.fromSRGBHex("#%06X".format(hex))
}

private fun box(w: Float, h: Float, d: Float, material: Material) =
    ModelEntity(MeshResource.createBox(Vector3(w, h, d), 0f), material)

private fun ball(radius: Float, material: Material) =
    ModelEntity(MeshResource.createSphere(radius), material)

private fun Entity.at(x: Float, y: Float, z: Float) = apply { position = Vector3(x, y, z) }

/** An entity can be hovered and dragged only with all three of these. */
private fun Entity.canBeGrabbed(shape: ShapeResource) {
    components.set(CollisionComponent(listOf(shape), PhysicsMaterialResource(0.5f, 0.5f, 0f)))
    components.set(InteractableComponent())
    components.set(HoverEffectComponent())
}

var Entity.position: Vector3
    get() = components[TransformComponent::class.java]?.position ?: Vector3.ZERO
    set(value) {
        components[TransformComponent::class.java]?.position = value
    }

private var Entity.quaternion: Quat
    get() = components[TransformComponent::class.java]?.quaternion ?: NO_TURN
    set(value) {
        components[TransformComponent::class.java]?.quaternion = value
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

fun Vector3.onSunPath() = Vec(x / ARC.toDouble(), y / ARC.toDouble(), z / ARC.toDouble())

private fun Vec.onArc() = Vector3((x * ARC).toFloat(), (y * ARC).toFloat(), (z * ARC).toFloat())

private val NO_TURN = Quat(0f, 0f, 0f, 1f)
private val QUARTER_TURN = aboutY(90f)

private fun aboutX(degrees: Float): Quat {
    val half = Math.toRadians(degrees / 2.0)
    return Quat(kotlin.math.sin(half).toFloat(), 0f, 0f, kotlin.math.cos(half).toFloat())
}

private fun aboutY(degrees: Float): Quat {
    val half = Math.toRadians(degrees / 2.0)
    return Quat(0f, kotlin.math.sin(half).toFloat(), 0f, kotlin.math.cos(half).toFloat())
}

/** A light shines along its own -z axis: this turns -z to point away from the sun. */
private fun lightTowards(sun: Vec): Quat {
    // Shortest turn from (0, 0, -1) to -sun: axis = from × to, w = 1 + from · to.
    val w = 1 + sun.z
    if (w < 1e-6) return aboutY(180f)
    val length = sqrt(sun.y * sun.y + sun.x * sun.x + w * w)
    return Quat((-sun.y / length).toFloat(), (sun.x / length).toFloat(), 0f, (w / length).toFloat())
}

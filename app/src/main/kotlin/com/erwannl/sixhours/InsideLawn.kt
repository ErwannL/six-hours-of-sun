package com.erwannl.sixhours

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import sixhours.Garden
import sixhours.Kind
import sixhours.PLOT
import sixhours.Spot
import sixhours.Vec
import sixhours.Wind
import sixhours.distance

private const val CELL = 0.25
private const val HALF = PLOT / 2

/** The wind moves the lawn in lanes across its way, so many metres wide. Neighbouring tufts belong to different ones now and then. */
private const val LANE = 1.3
private const val RAGGED = 0.55

/** Beyond the bricks grass is only built where the player stands, and not in the flowers behind the path. */
private const val BRICKS = 0.16
private const val PATH_WIDE = 1.1
private const val MEADOW_LOW = -0.02

/** A mesh may have more, but smaller ones are left out when they are behind the player. */
private const val MOST_POINTS = 30_000

/**
 * A lane with fewer points than this, at an end of the lawn, goes with the next one. Each lane is a mesh to make, to draw
 * and to move with every frame, and a handful of blades does not show that they sway with their neighbours.
 */
private const val FEW_POINTS = 700

/**
 * How the grass grows at one distance: blades on a square of [CELL], half their width, and whether they are
 * whole: bent, and there from behind too. Further away the player only ever sees the side that faces them.
 */
private enum class Grass(val until: Double, val blades: Int, val half: Double, val whole: Boolean) {
    AT_ONES_FEET(1.2, 44, 0.0034, true),
    NEAR(3.3, 32, 0.0046, false),
    FAR(Double.MAX_VALUE, 8, 0.0085, false),
}

/** Grass comes up in tufts of so many blades, which lean away from each other. */
private const val TUFT = 4

/** Some of the lawn, in a mesh of its own, around the place [at] where its lane crosses the middle of the garden. */
class Blades(val model: MeshModel, val box: BoundingBox, val at: Vec, val beyond: Boolean)

/**
 * The lawn for someone who stands in it. The one on the table has a blade every 5 cm: fine from above,
 * coarse at one's feet. This one is dense around [spot] and thins out where the eye cannot tell.
 *
 * Every blade takes its colour from the ground it stands on, through the same picture.
 */
fun lawnModels(garden: Garden, spot: Spot, wind: Wind): List<Blades> {
    val random = Random(6)
    val solid = garden.things.filter { it.kind != Kind.TREE && it.kind != Kind.FENCE }
    val done = mutableListOf<Blades>()
    val lanes = mutableMapOf<Pair<Int, Boolean>, Turf>()
    val out = ((PATH_WIDE + BRICKS) / CELL).toInt()
    val cells = -out until (PLOT / CELL).toInt() + out
    for (row in cells) {
        for (column in cells) {
            val west = column * CELL - HALF
            val north = row * CELL - HALF
            val beyond = maxOf(abs(west + CELL / 2), abs(north + CELL / 2)) > HALF
            val far = hypot(west + CELL / 2 - spot.x, north + CELL / 2 - spot.z)
            // Not to the centimetre, or the eye sees a ring where the grass changes.
            val about = far + random.nextDouble(-0.45, 0.45)
            val grass = Grass.entries.first { about < it.until }
            if (beyond && grass == Grass.FAR) continue
            repeat(grass.blades / TUFT) {
                val x = west + random.nextDouble() * CELL
                val z = north + random.nextDouble() * CELL
                // Where everybody treads, not much of it is left.
                val grows =
                    if (beyond) maxOf(abs(x), abs(z)) in HALF + BRICKS..HALF + PATH_WIDE
                    else solid.none { it.distance(x, z) < 0.02 } && random.nextDouble() > garden.wear(x, z) * 1.3
                val tall = random.nextDouble(0.035, 0.08)
                val way = random.nextDouble(2 * PI)
                val lane = floor((wind.along(x, z) + random.nextDouble(-RAGGED, RAGGED)) / LANE).toInt()
                if (!grows) return@repeat
                val turf = lanes.getOrPut(lane to beyond) { Turf(wind, (lane + 0.5) * LANE, if (beyond) MEADOW_LOW else 0.0) }
                repeat(TUFT) { turf.blade(x, z, tall, way + it * 2 * PI / TUFT, grass, spot, random) }
                if (turf.positions.size > MOST_POINTS) {
                    done += turf.model(beyond)
                    lanes -= lane to beyond
                }
            }
        }
    }
    for ((lane, turf) in lanes.toList().sortedBy { it.second.positions.size }) {
        if (turf.positions.size >= FEW_POINTS) continue
        val next = listOf(1, -1, 2, -2).firstNotNullOfOrNull { lanes[lane.first + it to lane.second] } ?: continue
        if (next.positions.size + turf.positions.size > MOST_POINTS) continue
        next.take(turf)
        lanes -= lane
    }
    lanes.forEach { (lane, turf) -> done += turf.model(lane.second) }
    return done
}

fun Blades.mesh() = MeshResource.createWithMeshModel(model, box, "lawn")

/** Collects blades around the place [along] metres down the wind, on ground that is [low]. */
private class Turf(wind: Wind, along: Double, private val low: Double) {
    private val at = Vec(wind.x * along, 0.0, wind.z * along)
    val positions = ArrayList<Vector3>()
    private val normals = ArrayList<Vector3>()
    private val uv = ArrayList<Vector2>()
    private val triangles = ArrayList<Int>()

    /** One blade of the tuft at ([tuftX], [tuftZ]), which leans towards [way]. */
    fun blade(tuftX: Double, tuftZ: Double, about: Double, way: Double, grass: Grass, spot: Spot, random: Random) {
        val b = way + random.nextDouble(-0.6, 0.6)
        val out = random.nextDouble(0.004, 0.02)
        val (x, z) = tuftX + cos(b) * out to tuftZ + sin(b) * out
        val tall = about * random.nextDouble(0.7, 1.2)
        val lean = tall * random.nextDouble(0.2, 0.9)
        val half = grass.half * random.nextDouble(0.8, 1.3)
        // The front of a single leaf lies to the left of its foot, so this turns it to the player, more or less.
        // Even after a step to the side, most of them can still be seen.
        val a = if (grass.whole) random.nextDouble(2 * PI) else atan2(x - spot.x, spot.z - z) + random.nextDouble(-0.9, 0.9)
        val (sideX, sideZ) = cos(a) * half to sin(a) * half
        val (tipX, tipZ) = cos(b) * lean to sin(b) * lean
        val first = positions.size
        point(x - sideX, 0.0, z - sideZ)
        point(x + sideX, 0.0, z + sideZ)
        if (grass.whole) {
            point(x + tipX * 0.35 - sideX * 0.8, tall * 0.6, z + tipZ * 0.35 - sideZ * 0.8)
            point(x + tipX * 0.35 + sideX * 0.8, tall * 0.6, z + tipZ * 0.35 + sideZ * 0.8)
        }
        point(x + tipX, tall, z + tipZ)
        val count = positions.size - first
        if (grass.whole) {
            // Each triangle twice, once for either side. One drawn from both sides would turn its light round.
            for (i in 0 until count - 2) {
                val (p, q, r) = Triple(first + i, first + i + 1, first + i + 2)
                triangles.addAll(listOf(p, q, r, p, r, q))
            }
        } else {
            triangles.addAll(listOf(first, first + 1, first + 2))
        }
        // Blades share the light of the ground, or the lawn sparkles like broken glass. Only their feet, deep in the
        // grass, look aside a little and stay darker: that is what makes a single blade stand out.
        val tip = Vector3((tipX * 5).toFloat(), 1f, (tipZ * 5).toFloat()).normalize()
        val foot = Vector3(cos(b).toFloat(), 1.1f, sin(b).toFloat()).normalize()
        val u = ((x + (random.nextDouble() - 0.5) * 0.1) / PLOT + 0.5).coerceIn(0.002, 0.998)
        val v = (0.5 - (z + (random.nextDouble() - 0.5) * 0.1) / PLOT).coerceIn(0.002, 0.998)
        val colour = Vector2(u.toFloat(), v.toFloat())
        repeat(count) {
            normals += if (it < 2) foot else tip
            uv += colour
        }
    }

    /** All blades of [other], each where it stands. */
    fun take(other: Turf) {
        val first = positions.size
        val aside = (other.at - at).metres()
        other.positions.mapTo(positions) { it + aside }
        normals += other.normals
        uv += other.uv
        other.triangles.mapTo(triangles) { it + first }
    }

    private fun point(x: Double, y: Double, z: Double) {
        positions += Vector3((x - at.x).toFloat(), (y + low).toFloat(), (z - at.z).toFloat())
    }

    fun model(beyond: Boolean): Blades {
        val low = Vector3(positions.minOf { it.x }, positions.minOf { it.y }, positions.minOf { it.z })
        val high = Vector3(positions.maxOf { it.x }, positions.maxOf { it.y }, positions.maxOf { it.z })
        return Blades(MeshModel(positions, triangles, normals, emptyList(), uv), boxBetween(low, high), at, beyond)
    }
}

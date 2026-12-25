package com.erwannl.sixhours

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import sixhours.Garden
import sixhours.Kind
import sixhours.PLOT
import sixhours.Spot
import sixhours.distance

private const val CELL = 0.25
private const val HALF = PLOT / 2

/** A mesh may have more, but smaller ones are left out when they are behind the player. */
private const val MOST_POINTS = 30_000

/**
 * How the grass grows at one distance: blades on a square of [CELL], half their width, and whether they are
 * whole: bent, and there from behind too. Further away the player only ever sees the side that faces them.
 */
private enum class Grass(val until: Double, val blades: Int, val half: Double, val whole: Boolean) {
    AT_ONES_FEET(1.25, 48, 0.0034, true),
    NEAR(3.3, 32, 0.0046, false),
    FAR(Double.MAX_VALUE, 8, 0.0085, false),
}

/** Grass comes up in tufts of so many blades, which lean away from each other. */
private const val TUFT = 4

/**
 * The lawn for someone who stands in it. The one on the table has a blade every 5 cm: fine from above,
 * coarse at one's feet. This one is dense around [spot] and thins out where the eye cannot tell.
 *
 * Every blade takes its colour from the ground it stands on, through the same picture.
 */
fun lawnModels(garden: Garden, spot: Spot): List<Pair<MeshModel, BoundingBox>> {
    val random = Random(6)
    val solid = garden.things.filter { it.kind != Kind.TREE && it.kind != Kind.FENCE }
    val cells = (PLOT / CELL).toInt()
    val done = mutableListOf<Pair<MeshModel, BoundingBox>>()
    var turf = Turf()
    for (row in 0 until cells) {
        for (column in 0 until cells) {
            val west = column * CELL - HALF
            val north = row * CELL - HALF
            val far = hypot(west + CELL / 2 - spot.x, north + CELL / 2 - spot.z)
            // Not to the centimetre, or the eye sees a ring where the grass changes.
            val about = far + random.nextDouble(-0.45, 0.45)
            val grass = Grass.entries.first { about < it.until }
            repeat(grass.blades / TUFT) {
                val x = west + random.nextDouble() * CELL
                val z = north + random.nextDouble() * CELL
                // Where everybody treads, not much of it is left.
                val grows = solid.none { it.distance(x, z) < 0.02 } && random.nextDouble() > garden.wear(x, z) * 1.3
                val tall = random.nextDouble(0.035, 0.08)
                val way = random.nextDouble(2 * PI)
                if (grows) repeat(TUFT) { turf.blade(x, z, tall, way + it * 2 * PI / TUFT, grass, spot, random) }
            }
            if (turf.positions.size > MOST_POINTS) {
                done += turf.model()
                turf = Turf()
            }
        }
    }
    if (turf.positions.isNotEmpty()) done += turf.model()
    return done
}

fun Pair<MeshModel, BoundingBox>.mesh() = MeshResource.createWithMeshModel(first, second, "lawn")

private class Turf {
    val positions = ArrayList<Vector3>(MOST_POINTS + 600)
    private val normals = ArrayList<Vector3>(MOST_POINTS + 600)
    private val uv = ArrayList<Vector2>(MOST_POINTS + 600)
    private val triangles = ArrayList<Int>(MOST_POINTS * 4)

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
        // grass, look aside and stay darker: that is what makes a single blade stand out.
        val tip = Vector3((tipX * 5).toFloat(), 1f, (tipZ * 5).toFloat()).normalize()
        val foot = Vector3(cos(b).toFloat(), 0.45f, sin(b).toFloat()).normalize()
        val u = ((x + (random.nextDouble() - 0.5) * 0.1) / PLOT + 0.5).coerceIn(0.002, 0.998)
        val v = (0.5 - (z + (random.nextDouble() - 0.5) * 0.1) / PLOT).coerceIn(0.002, 0.998)
        val colour = Vector2(u.toFloat(), v.toFloat())
        repeat(count) {
            normals += if (it < 2) foot else tip
            uv += colour
        }
    }

    private fun point(x: Double, y: Double, z: Double) {
        positions += Vector3(x.toFloat(), y.toFloat(), z.toFloat())
    }

    fun model(): Pair<MeshModel, BoundingBox> {
        val north = positions.minOf { it.z }
        val south = positions.maxOf { it.z }
        val wide = HALF.toFloat() + 0.1f
        return MeshModel(positions, triangles, normals, emptyList(), uv) to
            boxBetween(Vector3(-wide, 0f, north), Vector3(wide, 0.1f, south))
    }
}

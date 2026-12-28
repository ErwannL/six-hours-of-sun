package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue
import sixhours.Garden
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Style
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.eyesIn
import sixhours.solvedOnce
import sixhours.tallerFromBed

/** The same as BedTruthTest in core, with the walls and roofs that are drawn, triangle by triangle, instead of the blocks of the rules. */
class BedModelsTest {
    private val files = mutableMapOf<String, FloatArray>()

    /** The corners of all triangles of a model, in garden metres. */
    private fun shape(name: String) =
        files.getOrPut(name) {
            val file = ModelFile(name)
            file.parts.map { it.name }.distinct().flatMap(file::triangles).flatMap { listOf(it.first, it.second, it.third) }.toFloatArray()
        }

    private fun Thing.file(style: Style) = if (kind == Kind.HOUSE) "house_${style.name.lowercase()}" else kind.name.lowercase()

    /** Whether anything that is drawn stands between [eyes] and the sun. A tree is taken for the ball that it is to the rules. */
    private fun Garden.hides(eyes: Vec, way: Vec, style: Style) =
        things.any { thing ->
            when (thing.kind) {
                Kind.BED -> false
                Kind.TREE -> thing.shades(eyes, way)
                else -> {
                    val taller = if (thing.kind == Kind.HOUSE) style.tallerFromBed else 1.0
                    // Into the measures of the model, which is turned about its middle.
                    fun own(v: Vec) = if (thing.turned) Vec(-v.z, v.y, v.x) else v
                    val from = own(eyes - Vec(thing.x, 0.0, thing.z))
                    val ray = own(way)
                    meets(shape(thing.file(style)), Vec(from.x, from.y / taller, from.z), Vec(ray.x, ray.y / taller, ray.z))
                }
            }
        }

    private fun meets(t: FloatArray, p: Vec, r: Vec): Boolean {
        for (i in t.indices step 9) {
            val ax = t[i + 3] - t[i]; val ay = t[i + 4] - t[i + 1]; val az = t[i + 5] - t[i + 2]
            val bx = t[i + 6] - t[i]; val by = t[i + 7] - t[i + 1]; val bz = t[i + 8] - t[i + 2]
            val hx = r.y * bz - r.z * by; val hy = r.z * bx - r.x * bz; val hz = r.x * by - r.y * bx
            val a = ax * hx + ay * hy + az * hz
            if (abs(a) < 1e-12) continue
            val sx = p.x - t[i]; val sy = p.y - t[i + 1]; val sz = p.z - t[i + 2]
            val u = (sx * hx + sy * hy + sz * hz) / a
            if (u < 0 || u > 1) continue
            val qx = sy * az - sz * ay; val qy = sz * ax - sx * az; val qz = sx * ay - sy * ax
            val v = (r.x * qx + r.y * qy + r.z * qz) / a
            if (v >= 0 && u + v <= 1 && (bx * qx + by * qy + bz * qz) / a > 1e-3) return true
        }
        return false
    }

    private fun Vec.higher(by: Double): Vec {
        val up = asin(y) + by
        val flat = hypot(x, z)
        return Vec(x / flat * cos(up), sin(up), z / flat * cos(up))
    }

    @Test
    fun `no roof lets the sun through in the hours that it takes from all of a bed`() {
        for (level in LEVELS) for ((state, garden) in listOf("start" to level.garden, "solved" to level.solvedOnce())) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            for (bed in garden.beds) {
                val soil = listOf(-0.6, 0.0, 0.6).flatMap { u -> listOf(-0.5, 0.5).map { v -> Vec(bed.x + u * bed.halfX, 0.0, bed.z + v * bed.halfZ) } }
                val eyes = garden.eyesIn(bed, sun)
                var through = 0
                var edge = 0
                val looks = (sun.dayLength * 12).toInt()
                for (i in 0 until looks) {
                    val way = sun.direction(sun.sunrise + sun.dayLength * (i + 0.5) / looks)
                    if (soil.any { garden.isLit(it, way) }) continue
                    if (!garden.hides(eyes, way, level.place.style)) through += 5
                    // The upper edge of its disc, which is drawn 1.3 degrees from its middle.
                    if (!garden.hides(eyes, way.higher(0.0227), level.place.style)) edge += 5
                }
                if (edge > 0) println("${level.title}, ${season.label}, $state, ${bed.id}: the sun is seen for $through minutes, and a part of it for $edge")
                assertTrue(through <= 5, "${level.title}, ${season.label}, $state, ${bed.id}: $through minutes")
                assertTrue(edge <= 30, "${level.title}, ${season.label}, $state, ${bed.id}: a part of it for $edge minutes")
                if (level === LEVELS[0]) assertTrue(edge <= 5)
            }
        }
    }
}

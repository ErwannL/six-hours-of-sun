package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.Kind

class RaysTest {
    @Test
    fun `a ray in the shade is gone before the wall, and no ray has a blunt end`() {
        for (toSky in listOf(true, false)) {
            val ray = rayShape(toSky)
            val end = ray.points.maxOf { it.y }
            if (toSky) assertEquals(1f, end, 1e-4f) else assertTrue(end < 0.99f)
            for (edge in listOf(end, ray.points.minOf { it.y })) assertTrue(ray.points.filter { it.y == edge }.all { it.x == 0f })
            // A thin thread in a wide haze.
            assertTrue(ray.points.maxOf { it.x } > 6 * ray.points.takeLast(10).maxOf { it.x })
        }
    }

    @Test
    fun `a ray costs few triangles`() = assertTrue(rayShape(true).triangles.size / 3 <= 150)

    @Test
    fun `the line around a thief is thin and keeps clear of its walls`() {
        for (kind in listOf(Kind.HOUSE, Kind.SHED, Kind.FENCE)) {
            val out = lineShape(kind).points.map { p -> maxOf(abs(p.x) / SCALE - kind.width / 2, abs(p.z) / SCALE - kind.depth / 2) }
            assertTrue(out.max() < 0.55 && out.max() - 0.15 > 0.1, "$kind: ${out.max()}")
            // Nothing lies inside the walls.
            assertTrue(lineShape(kind).points.none { abs(it.x) / SCALE < kind.width / 2 && abs(it.z) / SCALE < kind.depth / 2 })
        }
    }
}

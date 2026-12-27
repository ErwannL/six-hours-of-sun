package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkyPathTest {
    private fun suns() = LEVELS.flatMap { level -> level.seasons.map { level to Sun(level.place.latitude, it.dayOfYear) } }

    @Test
    fun `every piece of the path faces the eye and lies where the sun goes`() {
        for (sun in suns().map { it.second } + listOf(Sun(70.0, 172), Sun(-80.0, 355), Sun(0.0, 80), Sun(23.44, 172))) {
            val path = SkyPath(sun)
            assertTrue(path.triangles.size / 3 in 900..1300, "${path.triangles.size / 3}")
            for ((a, b, c) in path.triangles.chunked(3)) {
                val (p, q, r) = listOf(a, b, c).map { path.points[it].first }
                assertTrue((q - p).cross(r - p) dot p < 0, "at latitude ${sun.latitude} one is seen from behind")
            }
            for ((at, part) in path.points) {
                assertTrue(part in 0.0..1.0)
                assertTrue(at dot sun.direction(sun.sunrise + sun.dayLength * part) > 0.9997)
            }
        }
    }

    @Test
    fun `the path is a thin thread that is lost near the horizon`() {
        for ((_, sun) in suns()) {
            val points = SkyPath(sun).points
            fun wide(from: Double, to: Double) = points.filter { it.second in from..to }.maxOf { (at, part) -> kotlin.math.acos((at dot sun.direction(sun.sunrise + sun.dayLength * part)).coerceIn(-1.0, 1.0)) }
            // The sun is 1.3 degrees from its middle to its edge.
            assertTrue(Math.toDegrees(wide(0.0, 1.0)) < 0.9)
            if (!sun.neverSets) assertTrue(wide(0.0, 0.01) < wide(0.45, 0.55) * 0.2)
        }
    }

    @Test
    fun `where the sun never rises there is no path`() = assertTrue(SkyPath(Sun(80.0, 355)).triangles.isEmpty())

    @Test
    fun `the path is golden for as long as the bed has sun, and the rest lies behind a thief`() {
        val count = 512
        for ((level, sun) in suns()) for (bed in level.garden.beds) {
            val thieves = Thieves(level.garden, bed, sun)
            val golden = thieves.spans.sunny(sun, count)
            assertEquals(thieves.spans.filter { it.thief == null }.sumOf { it.length }, golden.count { it } * sun.dayLength / count, 0.2)
            // The day is told in steps of ten minutes, so where the colour changes it may be a few minutes off.
            val wrong = (0 until count).count { i -> thieves.beam(sun.sunrise + sun.dayLength * (i + 0.5) / count)?.let { (it.thief == null) != golden[i] } == true }
            assertTrue(wrong < count / 25, "${level.title}, ${bed.id}: $wrong of $count")
        }
    }
}

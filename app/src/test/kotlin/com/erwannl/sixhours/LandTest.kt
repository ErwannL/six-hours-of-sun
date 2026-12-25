package com.erwannl.sixhours

import java.io.File
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.EYE_HEIGHT
import sixhours.LANDMARKS
import sixhours.LEVELS
import sixhours.Land
import sixhours.Sun

/** The six countries around the full-size garden: models/lands.py. */
class LandTest {
    private val meadow = ModelFile(MEADOW)

    @Test
    fun `every place has a country of its own, and no other file is left`() {
        assertEquals(Land.entries.size, LANDMARKS.map { it.country }.distinct().size)
        val files = File("src/main/assets/models").list()!!.filter { it.startsWith("land_") }.map { it.removeSuffix(".glb") }
        assertEquals(LANDMARKS.map { it.country }.toSet(), files.toSet())
    }

    @Test
    fun `field and country together cost no more than the one meadow did that was everywhere`() {
        for (place in LANDMARKS) {
            val land = ModelFile(place.country)
            println("${place.label}: ${meadow.triangles + land.triangles} triangles, ${(meadow.pictureBytes + land.pictureBytes) / 1_000_000} MB of pictures")
            assertTrue(meadow.triangles + land.triangles <= 49_944, place.label)
            assertTrue(meadow.pictureBytes + land.pictureBytes <= 24_291_000, place.label)
            assertEquals(setOf("country", "hedges", "wall"), land.parts.map { it.name }.toSet())
        }
    }

    /** The rules count light from the first minute of the sun to the last, as if there were no hills. */
    @Test
    fun `no hill hides the sun for longer than a quarter of an hour`() {
        for (level in LEVELS) {
            // How high the land stands in each of 360 directions, for somebody in the middle of the garden.
            val skyline = DoubleArray(360) { -90.0 }
            for ((x, y, z) in ModelFile(level.place.country).corners("country")) {
                val far = hypot(x, z).toDouble()
                val way = Math.toDegrees(atan2(x.toDouble(), -z.toDouble())).toInt().mod(360)
                val up = Math.toDegrees(atan2(y - EYE_HEIGHT, far))
                // Between two corners the land is as high as the higher one, at most.
                for (near in way - 1..way + 1) skyline[near.mod(360)] = max(skyline[near.mod(360)], up)
            }
            for (season in level.seasons) {
                val sun = Sun(level.place.latitude, season.dayOfYear)
                fun hidden(hour: Double): Boolean {
                    val at = sun.direction(hour)
                    return Math.toDegrees(asin(at.y)) < skyline[Math.toDegrees(atan2(at.x, -at.z)).toInt().mod(360)]
                }
                val minutes = (0 until 24 * 60).map { it / 60.0 }.filter { sun.isUp(it) }
                val morning = minutes.count { it < 12 && hidden(it) }
                val evening = minutes.count { it >= 12 && hidden(it) }
                println("${level.title}, ${season.label}: hidden for $morning minutes in the morning and $evening in the evening")
                assertTrue(max(morning, evening) <= if (sun.neverSets) 0 else 15, "${level.title}, ${season.label}: $morning, $evening")
            }
        }
    }
}

package com.erwannl.sixhours

import java.io.File
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.EYE_HEIGHT
import sixhours.Growing
import sixhours.LANDMARKS
import sixhours.LEVELS
import sixhours.Land
import sixhours.MEADOW_PIECES
import sixhours.PIECES_HALF
import sixhours.PLOT
import sixhours.Sun
import sixhours.landComes
import sixhours.plantsHigh
import sixhours.scaleAt
import sixhours.standingSpot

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
    fun `field and country together cost hardly more than the one meadow did that was everywhere`() {
        for (place in LANDMARKS) {
            val land = ModelFile(place.country)
            println("${place.label}: ${meadow.atRest + land.triangles} triangles, ${(meadow.pictureBytes + land.pictureBytes) / 1_000_000} MB of pictures")
            // A tenth more, for what grows and lies between the plot and the trees in Rio and Tromsø.
            assertTrue(meadow.atRest + land.triangles <= 54_900, place.label)
            assertTrue(meadow.pictureBytes + land.pictureBytes <= 24_291_000, place.label)
            assertEquals(setOf("country", "hedges", "wall"), land.parts.map { it.name }.toSet())
        }
    }

    @Test
    fun `what grows in the field hides no sun, and leaves the plot and the path around it free`() {
        for (place in LANDMARKS) {
            // Hedges and walls stand further out, and a high agave in Quito.
            val field = ModelFile(place.country).corners("hedges").filter { (x, _, z) -> hypot(x, z) < 12.5 }
            if (place.land == Land.RIO || place.land == Land.TROMSO) assertTrue(field.maxOf { it.second } < 1.1, place.label)
            assertTrue(field.all { (x, _, z) -> max(abs(x), abs(z)) > PLOT / 2 + 0.6 }, place.label)
        }
    }

    @Test
    fun `the meadow that spreads lies below the lawn, and costs less than the country that comes after it`() {
        val pieces = PIECES_HALF.indices.map { "spread_$it" }
        assertEquals(pieces, meadow.parts.map { it.name }.filter { it.startsWith("spread_") }.sorted())
        for ((ring, name) in pieces.withIndex()) {
            val corners = meadow.corners(name)
            assertTrue(corners.maxOf { hypot(it.first, it.third) } < PIECES_HALF[ring] * 1.45, name)
            // Only grass that grows outside of the plot stands up higher than its ground.
            for (piece in MEADOW_PIECES.filter { it.ring == ring }) for ((x, y, z) in corners) {
                val a = Math.toRadians(piece.turn)
                val (at, to) = piece.x + x * cos(a) + z * sin(a) to piece.z + z * cos(a) - x * sin(a)
                if (max(abs(at), abs(to)) < PLOT / 2) assertTrue(y - 0.08 < 0, "$name: $y at $at, $to")
            }
        }
        val drawn = MEADOW_PIECES.sumOf { piece -> meadow.parts.first { it.name == pieces[piece.ring] }.triangles }
        println("the meadow that spreads: $drawn triangles in ${MEADOW_PIECES.size} draw calls")
        assertTrue(drawn < 25_000, "$drawn")
    }

    /** The garden grows around the player, and with it the trees around it: none of them comes near their eyes. */
    @Test
    fun `nothing of the country comes near the eyes while it grows`() {
        for (level in LEVELS) {
            val spot = level.garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val way = Growing(level.garden, spot, 0.0)
            // Its other half of the earth has it turned about.
            val turned = if (level.place.land.turned(level.place.latitude)) -1 else 1
            val points = listOf("hedges", "wall").flatMap { ModelFile(level.place.country).corners(it) }.filterIndexed { i, _ -> i % 3 == 0 }
            var nearest = 99.0
            for (step in 0..50) {
                val part = step / 50.0
                val comes = landComes(part)
                if (comes == 0.0) continue
                val eye = way.eyesInGarden(part)
                val scale = scaleAt(part)
                for ((x, y, z) in points) {
                    // What lies at their feet is as near as the ground is.
                    if ((eye.y - y * plantsHigh(comes)) * scale > 0.6) continue
                    val away = hypot(hypot(x * turned - eye.x, z * turned - eye.z), y * plantsHigh(comes) - eye.y) * scale
                    if (away < nearest) nearest = away
                }
            }
            println("${level.title}: the country stays $nearest m away")
            assertTrue(nearest > 0.7, "${level.title}: $nearest")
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

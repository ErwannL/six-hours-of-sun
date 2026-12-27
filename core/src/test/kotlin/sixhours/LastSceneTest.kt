package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LastSceneTest {
    private val garden = LEVELS[0].garden
    private val house = garden["house"]
    private val bed = garden.beds.single()
    private val sun = Sun(LEVELS[0].place.latitude, HER_SUMMER.dayOfYear)
    private val hours = (0..1000).map { sun.sunrise + sun.dayLength * it / 1000 }

    @Test
    fun `the window is in the wall of the house that looks at the bed`() {
        assertEquals(house.z - house.halfZ, KITCHEN.outside, 1e-9)
        assertTrue(KITCHEN.x - KITCHEN.halfWide > house.x - house.halfX && KITCHEN.x + KITCHEN.halfWide < house.x + house.halfX)
        assertEquals(bed.x, KITCHEN.x)
        assertTrue(bed.z < KITCHEN.outside, "the letter says that it looks north, behind the house")
    }

    @Test
    fun `from her chair all four tomatoes are seen through the window, wherever the head is`() {
        assertTrue(HER_EYES.z > KITCHEN.inside && HER_EYES.z < house.z + house.halfZ)
        assertEquals(FOUR, FOUR_TOMATOES.size)
        for (ahead in listOf(0.0, HEAD_AHEAD)) for (at in FOUR_TOMATOES) {
            val eye = HER_EYES - Vec(0.0, 0.0, ahead)
            assertTrue(KITCHEN.shows(eye, at), "$at from $eye")
            // All of it, not only its middle.
            for (r in listOf(Vec(0.05, 0.0, 0.0), Vec(-0.05, 0.0, 0.0), Vec(0.0, 0.05, 0.0), Vec(0.0, -0.05, 0.0))) assertTrue(KITCHEN.shows(eye, at + r), "$at + $r from $eye")
        }
        for (at in FOUR_TOMATOES) assertTrue(abs(at.x - bed.x) < bed.halfX && abs(at.z - bed.z) < bed.halfZ, "$at grows in the bed")
    }

    @Test
    fun `the garden stands around her as it does around her eyes`() {
        val pose = herPlace()
        val eyes = Stand(0.0, pose.turn).toRoom(HER_EYES) * pose.scale + pose.at
        assertEquals(Vec(0.0, EYE_HEIGHT, 0.0), Vec(0.0, eyes.y, 0.0))
        assertTrue(hypot(eyes.x, eyes.z) < 1e-9)
        // Straight ahead is the bed.
        val at = Stand(0.0, pose.turn).toRoom(FOUR_TOMATOES[1]) + pose.at
        assertTrue(at.z < -1 && abs(at.x) < 0.5, "$at")
    }

    @Test
    fun `there it really is too dark for them`() {
        val day = BedDay(garden, bed, sun)
        assertTrue(day.hours < Crop.TOMATO.hours.start, "${day.hours}")
    }

    @Test
    fun `the player sees the bed and the window at once, and has room`() {
        val spot = BEHIND_THE_HOUSE
        assertEquals(1.0, hypot(spot.lookX, spot.lookZ), 1e-9)
        val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
        for (thing in garden.things) assertTrue(thing.leavesRoom(spot), thing.id)
        for (at in FOUR_TOMATOES + Vec(KITCHEN.x, 1.5, KITCHEN.outside)) {
            val seen = spot.around(at)
            assertTrue(seen.z < 0 && abs(seen.x / seen.z) < 0.6, "$at is at $seen")
            val way = at - eye
            val far = kotlin.math.sqrt(way dot way)
            assertTrue(garden.things.none { it.kind != Kind.BED && (it.crossed(eye, way.unit())?.start ?: 1e9) < far - 0.02 }, "$at")
        }
    }

    @Test
    fun `his shadow lies where the sun throws it`() {
        for (hour in hours.filter { it < HE_IS_GONE }) {
            val father = fatherAt(0, hour, sun)
            if (father.there == 0.0) continue
            val way = sun.direction(hour)
            val foot = shadowOnWall(father.at, way)
            assertEquals(KITCHEN.outside, foot.z)
            // From every point of the shadow on the wall the sun is right behind the point of the man that throws it.
            for ((ahead, high) in listOf(0.0 to 1.7, 0.3 to 1.0, -0.2 to 1.4)) {
                val man = father.at + Vec(ahead, high, 0.0)
                val dark = foot + Vec(ahead, high, 0.0)
                val back = (man - dark).unit()
                assertTrue((back dot way) > 0.999999, "$hour: $back and $way")
                val grass = shadowOnGrass(father.at, ahead, high, way)
                assertEquals(0.0, grass.y)
                assertTrue(((man - grass).unit() dot way) > 0.999999, "$hour")
            }
            // Nothing stands between him and the sun.
            assertTrue(garden.isLit(father.at + Vec(0.0, 1.2, 0.0), way), "$hour")
        }
    }

    @Test
    fun `two turns and a scale draw the shadow on the grass`() {
        for (hour in listOf(4.7, 5.2, 5.9, 6.6, 7.0)) {
            val way = sun.direction(hour)
            val s = slantOnGrass(way)
            assertTrue(s.wide > 0 && s.long > 0, "never turned inside out: $s")
            for ((ahead, high) in listOf(1.0 to 0.0, 0.0 to 1.0, -0.4 to 1.7)) {
                val a = Math.toRadians(s.first)
                val b = Math.toRadians(s.last)
                val x = (ahead * cos(a) - high * sin(a)) * s.wide
                val y = (ahead * sin(a) + high * cos(a)) * s.long
                val there = shadowOnGrass(Vec(0.0, 0.0, 0.0), ahead, high, way)
                assertEquals(there.x, x * cos(b) - y * sin(b), 1e-9)
                assertEquals(there.z, x * sin(b) + y * cos(b), 1e-9)
            }
        }
    }

    @Test
    fun `his shadow never leaves the wall of the house, and comes to the bed`() {
        for (day in 0 until FOUR) for (hour in hours) {
            val father = fatherAt(day, hour, sun)
            if (father.there < 0.5) continue
            val at = shadowOnWall(father.at, sun.direction(hour))
            assertTrue(at.x + 0.3 < house.x + house.halfX, "$hour: $at")
            assertTrue(at.x > -2.75, "he does not walk into the shed at $hour: $at")
        }
        val waters = hours.map { it to fatherAt(0, it, sun) }.filter { it.second.shape in WATERS until GREETS }
        assertTrue(waters.isNotEmpty())
        for ((hour, father) in waters) {
            assertEquals(1.0, father.there)
            // The water falls some 0.95 m before him.
            assertTrue(bed.distance(father.at.x - 1.1, father.at.z) == 0.0, "$hour: $father")
            // On the wall beside her window, not over it: they face each other.
            assertTrue(shadowOnWall(father.at, sun.direction(hour)).x > KITCHEN.x + KITCHEN.halfWide, "$hour")
        }
    }

    @Test
    fun `he goes with the sun, back too, and greets from the third day on`() {
        val steps = hours.filter { it < HE_IS_GONE }.zipWithNext()
        for (day in 0 until FOUR) for ((from, to) in steps) {
            val a = fatherAt(day, from, sun)
            val b = fatherAt(day, to, sun)
            assertTrue(abs(a.at.x - b.at.x) < 0.12, "$from: ${a.at.x} to ${b.at.x}")
            assertTrue(a.shape in 0 until SHAPES)
        }
        assertEquals(listOf(false, false, true, true), (0 until FOUR).map { day -> hours.any { fatherAt(day, it, sun).greets() } })
        assertTrue(hours.filter { it > HE_IS_GONE }.all { fatherAt(3, it, sun).there == 0.0 })
        assertEquals(0.0, fatherAt(0, sun.sunrise, sun).there)
    }

    @Test
    fun `one tomato a day gets red, after he has been there`() {
        for (day in 0 until FOUR) {
            assertEquals(day.toDouble(), (0 until FOUR).sumOf { redness(it, day, 5.9) }, 1e-9)
            assertEquals(day + 1.0, (0 until FOUR).sumOf { redness(it, day, 13.0) }, 1e-9)
        }
    }

    @Test
    fun `the four days take no more than ninety seconds when nobody touches the sun`() {
        val scene = LastScene()
        var hour = sun.sunrise
        var seconds = 0.0
        while (scene.part == Part.SUMMER && seconds < 300) {
            hour += pace(scene.day, hour) * 0.02
            seconds += 0.02
            if (scene.sunAt(hour, sun)) {
                scene.nextDay()
                hour = sun.sunrise
                seconds += 1.3
            }
        }
        assertEquals(Part.CALLS, scene.part)
        assertEquals(FOUR - 1, scene.day)
        assertTrue(seconds in 50.0..90.0, "$seconds")
    }

    @Test
    fun `the story only goes on`() {
        val scene = LastScene()
        assertFalse(scene.sitDown())
        assertFalse(scene.standUp())
        repeat(10) { scene.nextDay() }
        assertEquals(FOUR - 1, scene.day)
        assertFalse(scene.sunAt(12.0, sun))
        assertFalse(scene.sunAt(19.5, sun))
        assertEquals(Part.CALLS, scene.part)
        assertTrue(scene.sitDown())
        assertFalse(scene.sitDown())
        assertTrue(scene.standUp())
        assertFalse(scene.putDown(garden, POT_WAITS.x, POT_WAITS.z))
        assertTrue(scene.putDown(garden, bed.x, bed.z))
        assertEquals(Part.SEEN, scene.part)
    }

    @Test
    fun `a pot is seen in the bed and on the grass before the window, and not behind the shed or the wall`() {
        assertTrue(garden.seenFromKitchen(-1.5, 0.5))
        assertTrue(garden.seenFromKitchen(-1.2, -1.5))
        assertTrue(garden.seenFromKitchen(-0.8, -3.5))
        assertFalse(garden.seenFromKitchen(1.5, 0.5))
        assertFalse(garden.seenFromKitchen(-4.6, -1.5))
        assertFalse(garden.seenFromKitchen(-1.5, 4.0))
        assertFalse(garden.seenFromKitchen(POT_WAITS.x, POT_WAITS.z))
        // Not through the trunk either.
        val way = Vec(0.5 - HER_EYES.x, 0.0, -3.5 - HER_EYES.z)
        assertFalse(garden.seenFromKitchen(HER_EYES.x + way.x * 1.15, HER_EYES.z + way.z * 1.15))
    }

    @Test
    fun `a pot never stands in a wall or on the player`() {
        val spot = BEHIND_THE_HOUSE
        for (i in -30..30) for (j in -30..30) {
            val at = garden.placeForPot(i * 0.2, j * 0.2, spot)
            assertTrue(abs(at.x) < PLOT / 2 && abs(at.z) < PLOT / 2)
            for (thing in garden.things) if (thing.kind != Kind.BED) assertTrue(thing.distance(at.x, at.z) > 0.1, "$i $j: $at in ${thing.id}")
            assertTrue(hypot(at.x - spot.x, at.z - spot.z) > 0.3)
        }
        assertEquals(POT_WAITS, garden.placeForPot(POT_WAITS.x, POT_WAITS.z, spot))
    }
}

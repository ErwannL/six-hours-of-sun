package sixhours

import kotlin.math.abs
import kotlin.math.atan2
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
            assertTrue(a.shape in 0 until FACES)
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
                seconds += 1.8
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

    private val spot = BEHIND_THE_HOUSE

    /** How far to the right and how far up the player sees this, in degrees, from the middle of what they look at. */
    private fun seen(at: Vec) = Math.toDegrees(atan2(at.x, -at.z)) to Math.toDegrees(atan2(at.y - EYE_HEIGHT, hypot(at.x, at.z)))

    @Test
    fun `wherever a hand wants the pot, it stays before the player, out of every wall, and mostly in her sight`() {
        var all = 0
        var good = 0
        val places = mutableSetOf<Vec>()
        for (i in -60..60) for (j in -60..60) {
            val at = garden.placeForPot(i * 0.2, j * 0.2)
            for (thing in garden.things) if (thing.kind != Kind.BED) assertTrue(thing.distance(at.x, at.z) > 0.19, "$i $j: $at in ${thing.id}")
            val (right, up) = seen(spot.around(at + Vec(0.0, 0.3, 0.0)))
            assertTrue(right in -46.0..46.0 && up in -50.0..0.0, "$at is seen at $right, $up")
            assertTrue(hypot(at.x - spot.x, at.z - spot.z) in 1.1..3.3, "$at")
            // In the bed or out of it, never on its boards.
            assertTrue(abs(maxOf(abs(at.x - bed.x) - bed.halfX, abs(at.z - bed.z) - bed.halfZ)) > 0.199, "$at")
            assertEquals(at, garden.placeForPot(at.x, at.z).copy(y = at.y), "it stays where it is put")
            if (i in -13..3 && j in -6..3) {
                all++
                if (garden.seenFromKitchen(at.x, at.z)) good++
            }
            places += at
        }
        assertTrue(good > 0.6 * all, "$good of $all")
        assertTrue(places.size > 100)
        assertEquals(POT_WAITS, garden.placeForPot(POT_WAITS.x, POT_WAITS.z))
        assertTrue(garden.placeForPot(POT_BELONGS.x, POT_BELONGS.z).let { garden.seenFromKitchen(it.x, it.z) })
    }

    @Test
    fun `the pot stays under the hand, however far away the pinch itself is`() {
        val foot = spot.around(POT_WAITS)
        for (far in listOf(2.4, 5.0, 14.0)) {
            // The hand points at a wall behind the pot, and sweeps by twenty degrees to the right.
            val held = foot + Vec(0.0, 0.3, 0.0)
            val pot = PotInHand(foot, held, far)
            val from = atan2(foot.x, -foot.z)
            var at = foot
            var last = Vec(sin(from) * far, 0.0, -cos(from) * far)
            for (step in 1..40) {
                val now = from + Math.toRadians(20.0) * step / 40
                val next = Vec(sin(now) * far, 0.0, -cos(now) * far)
                at = pot.move(next - last, swings = false)
                last = next
            }
            assertEquals(20.0, seen(at).first - seen(foot).first, 3.5, "$far m")
            assertEquals(hypot(foot.x, foot.z), hypot(at.x, at.z), 0.45, "$far m")
        }
        // The way of the hand alone turns the pot as it turns the sun: ninety centimetres for 45 degrees.
        val swung = PotInHand(foot, foot + Vec(0.0, 0.3, 0.0), 14.0).move(Vec(0.3, 0.0, 0.0), swings = true)
        assertTrue(seen(swung).first - seen(foot).first in 10.0..25.0, "$swung")
    }

    @Test
    fun `whoever finds no place for the pot sees the end all the same`() {
        val scene = LastScene()
        assertFalse(scene.waits(1000.0, holds = false))
        repeat(3) { scene.nextDay() }
        scene.sunAt(HER_EVENING, sun)
        scene.sitDown()
        scene.standUp()
        assertFalse(scene.waits(ALONE_FOR - 1, holds = false))
        assertFalse(scene.waits(1.0, holds = true))
        assertFalse(scene.waits(ALONE_FOR - 1, holds = false))
        assertTrue(scene.waits(1.1, holds = false))
        // Never out of a hand that has it.
        assertFalse(scene.waits(TRIED_FOR, holds = true))
        assertTrue(scene.waits(2.1, holds = false))
        val at = garden.placeForPot(POT_BELONGS.x, POT_BELONGS.z)
        assertTrue(scene.putDown(garden, at.x, at.z))
    }

    @Test
    fun `the cards lie over no bed, no pot, no window and no cup`() {
        // Each half as wide and as high as it is drawn: 430 by 84 and some 250 by 60 dots, 1250 to the metre.
        val hint = Triple(HINT_AT, 0.172, 0.034)
        val back = Triple(WAY_BACK_AT, 0.075 * WAY_BACK_LARGER, 0.018 * WAY_BACK_LARGER)
        val inKitchen = Triple(WAY_BACK_IN_KITCHEN, 0.075 * WAY_BACK_SMALLER, 0.018 * WAY_BACK_SMALLER)
        // The emulator shows 39.6 degrees to every side, for eyes that were measured there.
        val eyes = Vec(0.0, EYE_HEIGHT + 0.04, -HEAD_AHEAD - 0.07)
        for ((at, wide, high) in listOf(hint, back, inKitchen)) (at - eyes).let {
            assertTrue(Math.toDegrees(kotlin.math.atan((abs(it.x) + wide) / -it.z)) < 38.5, "cut at the side: $at")
            assertTrue(Math.toDegrees(kotlin.math.atan((abs(it.y) + high) / -it.z)) < 38.5, "cut above or below: $at")
        }
        fun corners(x: ClosedFloatingPointRange<Double>, y: ClosedFloatingPointRange<Double>, z: ClosedFloatingPointRange<Double>) =
            listOf(x.start, x.endInclusive).flatMap { i -> listOf(y.start, y.endInclusive).flatMap { j -> listOf(z.start, z.endInclusive).map { k -> Vec(i, j, k) } } }
        val outside =
            mapOf(
                "bed" to corners(-2.25..-0.75, 0.0..1.2, 0.0..1.0),
                "window" to corners(KITCHEN.x - KITCHEN.halfWide..KITCHEN.x + KITCHEN.halfWide, KITCHEN.low..KITCHEN.high, 0.99..1.0),
                "pot" to corners(POT_WAITS.x - 0.2..POT_WAITS.x + 0.2, 0.0..0.9, POT_WAITS.z - 0.2..POT_WAITS.z + 0.2),
            ).mapValues { (_, all) -> all.map { seen(spot.around(it)) } }
        // The cup and its saucer, as models/window.py puts them on the table.
        val cup = (0 until 24).flatMap { i -> (i * Math.PI / 12).let { a -> listOf(Vec(-1.1 + 0.075 * cos(a), 0.74, 1.57 + 0.075 * sin(a)), Vec(-1.1 + 0.065 * cos(a), 0.82, 1.57 + 0.065 * sin(a))) } }.map { seen(HER_VIEW.around(it) + Vec(0.0, EYE_HEIGHT - HER_EYES.y, 0.0)) }
        fun clear(card: Triple<Vec, Double, Double>, thing: List<Pair<Double, Double>>, name: String) {
            val (right, up) = seen(card.first)
            val far = card.first.let { kotlin.math.sqrt((it - Vec(0.0, EYE_HEIGHT, 0.0)) dot (it - Vec(0.0, EYE_HEIGHT, 0.0))) }
            val wide = Math.toDegrees(card.second / far / cos(Math.toRadians(up)))
            val high = Math.toDegrees(card.third / far)
            val beside = right - wide > thing.maxOf { it.first } || right + wide < thing.minOf { it.first }
            val over = up - high > thing.maxOf { it.second } || up + high < thing.minOf { it.second }
            assertTrue(beside || over, "$name: $right +- $wide, $up +- $high, and $thing")
        }
        for ((name, thing) in outside) for (card in listOf(hint, back)) clear(card, thing, name)
        clear(inKitchen, cup, "cup")
        // Before the wall, and before the jug on the board of the window.
        assertTrue(HER_EYES.z + WAY_BACK_IN_KITCHEN.z > KITCHEN.inside + 0.15)
    }

    @Test
    fun `he passes the kitchen window, and takes his hat off where she can see him`() {
        val all = (0..(SITS_FOR * 50).toInt()).map { it / 50.0 to passesBy(it / 50.0) }
        assertTrue(all.first().second.there == 0.0 && all.last().second.there == 0.0)
        val greets = all.filter { it.second.shape == SHAPES - 1 && it.second.there == 1.0 }
        assertTrue(greets.last().first - greets.first().first in 1.8..3.5)
        // His head and his hat are in the window, between the second tomato and the third.
        for ((_, he) in greets) for (at in listOf(Vec(0.0, 1.6, 0.0), Vec(0.4, 1.9, 0.0))) assertTrue(KITCHEN.shows(HER_EYES, he.at + at))
        val between = FOUR_TOMATOES.map { HER_EYES.x + (it.x - HER_EYES.x) * (HER_EYES.z - greets[0].second.at.z) / (HER_EYES.z - it.z) }
        assertTrue(greets[0].second.at.x in between[1]..between[2], "$between")
        // He comes from behind the shed, not out of nothing, and is in no wall.
        val first = all.first { it.second.there > 0 }.second.at
        assertTrue(garden["shed"].crossed(HER_EYES, (first + Vec(0.0, 1.2, 0.0) - HER_EYES).unit()) != null || !KITCHEN.shows(HER_EYES, first + Vec(0.0, 1.2, 0.0)))
        for ((_, he) in all) assertTrue(garden.things.all { it.distance(he.at.x, he.at.z) > 0.2 }, "${he.at}")
        for ((a, b) in all.dropWhile { it.second.there == 0.0 }.zipWithNext()) assertTrue(abs(a.second.at.x - b.second.at.x) < 0.05 && abs(a.second.there - b.second.there) < 0.1)
    }

    @Test
    fun `a bee looks in, and keeps away from her eyes`() {
        val way = (0..(SITS_FOR * 50).toInt()).map { beeAt(it / 50.0) }
        assertTrue(way.first() == null && way.last() == null)
        for (at in way.filterNotNull()) {
            val to = at - HER_EYES
            assertTrue(to dot to > 0.4 * 0.4, "$at")
            if (at.z in KITCHEN.outside..KITCHEN.inside) assertTrue(abs(at.x - KITCHEN.x) < KITCHEN.halfWide && at.y in KITCHEN.low..KITCHEN.high, "$at")
        }
        assertTrue(way.filterNotNull().zipWithNext().all { (a, b) -> (b - a) dot (b - a) < 0.1 * 0.1 })
    }

    @Test
    fun `nobody behind the curtain jumps`() {
        assertEquals(0, herShape(0.0))
        assertEquals(HERS - 1, herShape(1.0))
        val all = (0..300).map { odileAt(it / 50.0) }
        assertEquals(HERS + ODILES - 1, all.last().shape)
        assertTrue(all.all { it.shape in HERS until HERS + ODILES })
        // Out of sight at first, beside the window.
        assertTrue(all.first().aside > KITCHEN.halfWide + 0.3)
        assertEquals(0.0, all.last().aside)
        for ((a, b) in all.zipWithNext()) assertTrue(abs(a.aside - b.aside) < 0.03)
        for ((a, b) in all.dropWhile { it.aside > 0 }.zipWithNext()) assertTrue(b.shape - a.shape in 0..1, "$a, $b")
    }

    @Test
    fun `a night is one way of the sun, from where the day ended to where the next begins`() {
        for (from in listOf(sun.sunset - 0.05, sun.sunset)) {
            assertEquals(sun.direction(from), sunAtNight(from, sun, 0.0))
            assertEquals(sun.direction(sun.sunrise), sunAtNight(from, sun, 1.0))
            val way = (0..120).map { sunAtNight(from, sun, it / 120.0) }
            // It never leaps: at the most five degrees in a frame, and no light is left while it goes fastest.
            for ((a, b) in way zip way.drop(1)) assertTrue((a dot b) > cos(Math.toRadians(5.0)), "$a to $b")
            val light = way.map { 1 - nightfall(it) }
            for ((a, b) in light zip light.drop(1)) assertTrue(abs(a - b) < 0.12, "$a to $b")
            assertEquals(1.0, light.first(), 1e-9)
            assertEquals(1.0, light.last(), 1e-9)
            // The lamp goes from the west to the east while it is out, so no shadow is seen to turn about.
            assertTrue(way.zip(light).filter { (at, _) -> abs(at.x) < 0.5 }.all { (_, lit) -> lit == 0.0 })
            // There is time enough in the dark for what holds up a frame.
            assertTrue(light.count { it == 0.0 } * NIGHT_LASTS / 120 in 0.6..1.5)
        }
    }

    @Test
    fun `by day nothing of the night is seen`() {
        for (hour in hours) assertEquals(0.0, nightfall(sun.direction(hour)), 1e-9)
    }

    @Test
    fun `the way back steps aside for him, and comes as soon as somebody looks for it`() {
        fun head(turn: Double, up: Double) = Head(Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD), turn, up)
        val ahead = head(0.0, 0.0)
        assertFalse(wayBackSteps(Part.SEATED, false, 0.5, ahead, false), "first everybody sees that there is one")
        assertTrue(wayBackSteps(Part.SEATED, false, 3.0, ahead, false))
        assertTrue(wayBackSteps(Part.SEATED, false, 3.0, head(20.0, 5.0), true), "looking to the left")
        // To the right is a negative turn.
        val at = head(-27.5, -24.0)
        for (gone in listOf(true, false)) assertFalse(wayBackSteps(Part.SEATED, false, 3.0, at, gone))
        assertFalse(wayBackSteps(Part.SEATED, false, 3.0, null, true), "a system that does not tell where the head is")
        // In between it stays as it is, so that it never flickers.
        val between = head(-9.0, -7.0)
        assertTrue(wayBackSteps(Part.SEATED, false, 3.0, between, true))
        assertFalse(wayBackSteps(Part.SEATED, false, 3.0, between, false))
    }

    @Test
    fun `while the sun or the pot is in hand there is nothing to read, and after it the way back is there`() {
        for (part in Part.entries) assertTrue(wayBackSteps(part, true, 0.0, null, false), "$part")
        for (part in Part.entries - Part.SEATED) assertFalse(wayBackSteps(part, false, 60.0, Head(Vec(0.0, EYE_HEIGHT, 0.0), 0.0), true), "$part")
    }
}

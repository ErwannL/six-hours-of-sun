package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.tan
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Whether the place of a bed shows what the signs say of it: the sun is there in the hours that count, and hidden in the others. */
class BedTruthTest {
    /** Minutes of one day. [apart]: the eyes have the sun and the rules do not count it, or the other way round. [lie]: all of the soil says otherwise. */
    private class Told(val rules: Double, val seen: Double, val apart: Double, val lie: Double)

    private fun told(garden: Garden, bed: Thing, sun: Sun, eyes: Vec = garden.eyesIn(bed, sun)): Told {
        val looks = (sun.dayLength * 60 / 2).toInt().coerceAtLeast(1)
        val minutes = sun.dayLength * 60 / looks
        var rules = 0
        var seen = 0
        var apart = 0
        var lie = 0
        for (i in 0 until looks) {
            val way = sun.direction(sun.sunrise + sun.dayLength * (i + 0.5) / looks)
            val soil = bed.bedPoints().count { garden.isLit(it, way) }
            val eye = garden.isLit(eyes, way)
            if (soil >= 3) rules++
            if (eye) seen++
            if (eye != (soil >= 3)) apart++
            if (soil == if (eye) 0 else BED_POINTS) lie++
        }
        return Told(rules * minutes, seen * minutes, apart * minutes, lie * minutes)
    }

    @Test
    fun `in every bed the sun is seen when it counts, before a garden is solved and after`() {
        val all = mutableListOf<Told>()
        val before = mutableListOf<Told>()
        for (level in LEVELS) for ((state, garden) in listOf("start" to level.garden, "solved" to level.solvedOnce())) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            for (bed in garden.beds) {
                val now = told(garden, bed, sun)
                // As it was once: in the middle, and as high as the leaves.
                val old = told(garden, bed, sun, Vec(bed.x, 0.215 + EYE_HEIGHT / 3, bed.z))
                all += now
                before += old
                println("${level.title}, ${season.label}, $state, ${bed.id}: rules %.1f h, seen %.1f h, apart %.0f min (was %.0f), plainly wrong %.0f (was %.0f)".format(now.rules / 60, now.seen / 60, now.apart, old.apart, now.lie, old.lie))
                assertTrue(now.lie <= 4, "${level.title}, ${bed.id}: ${now.lie} minutes plainly wrong")
                assertTrue(now.apart <= 140, "${level.title}, ${bed.id}: ${now.apart} minutes")
                if (level === LEVELS[0]) assertTrue(now.apart <= 10, "$state: ${now.apart}")
            }
        }
        println("apart: %.0f min on average, was %.0f; at most %.0f, was %.0f; over half an hour %d of %d, was %d".format(all.map { it.apart }.average(), before.map { it.apart }.average(), all.maxOf { it.apart }, before.maxOf { it.apart }, all.count { it.apart > 30 }, all.size, before.count { it.apart > 30 }))
        println("plainly wrong: at most %.0f min, was %.0f".format(all.maxOf { it.lie }, before.maxOf { it.lie }))
        assertTrue(all.map { it.apart }.average() < 17)
        assertTrue(all.count { it.apart > 30 } <= 10)
    }

    @Test
    fun `wherever the player puts a bed, the sun is never there in the hours without, nor gone in the full ones`() {
        val random = Random(7)
        var worst = 0.0
        var tried = 0
        repeat(400) {
            val level = LEVELS[if (it % 2 == 0) 0 else random.nextInt(LEVELS.size)]
            val bed = level.garden.beds.filter { b -> b.movable }.randomOrNull(random) ?: return@repeat
            val garden = level.garden.move(bed.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
            val sun = Sun(level.place.latitude, level.seasons.random(random).dayOfYear)
            tried++
            worst = maxOf(worst, told(garden, garden[bed.id], sun).lie)
        }
        println("$tried gardens, plainly wrong for at most %.0f minutes".format(worst))
        assertTrue(worst <= 20, "$worst")
    }

    @Test
    fun `nobody sits on the boards, and the same place is given twice`() {
        for (level in LEVELS) for (season in level.seasons) for (bed in level.garden.beds) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val eyes = level.garden.eyesIn(bed, sun)
            assertTrue(abs(eyes.x - bed.x) <= bed.halfX - 0.2 + 1e-9 && abs(eyes.z - bed.z) <= bed.halfZ - 0.2 + 1e-9)
            assertEquals(eyes, level.garden.eyesIn(bed, Sun(level.place.latitude, season.dayOfYear)))
            assertEquals(eyes, level.garden.placeOf(bed, sun).let { Vec(it.x, EYES_IN_BED, it.z) })
        }
    }

    @Test
    fun `neither the page nor the words of the tour sink behind the boards`() {
        val eye = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)
        for (level in LEVELS) for (season in level.seasons) for (bed in level.garden.beds) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.arrival(level.garden, sun)
            val control = level.garden.controlLook(spot)
            val view = level.garden.placeOf(bed, sun)
            val page = controlAt(control).let { it to it.y - CONTROL_HALF_HIGH * kotlin.math.cos(control.second) }
            val words = (wordsPlace(control) * WORDS_NEARER + WORDS_IN_BED).let { it to it.y - 0.04 }
            for ((at, low) in listOf(page, words)) {
                // How far the boards are in that direction, and how high they are there as the eye sees it.
                val way = view.toGarden(Vec(at.x - eye.x, 0.0, at.z - eye.z)).unit()
                val here = view.toGarden(eye.copy(y = 0.0)) * (1 / BED_LARGER) + Vec(view.x, 0.0, view.z)
                val far = minOf(((if (way.x > 0) 1 else -1) * bed.halfX + bed.x - here.x) / way.x, ((if (way.z > 0) 1 else -1) * bed.halfZ + bed.z - here.z) / way.z) * BED_LARGER
                val away = hypot(at.x - eye.x, at.z - eye.z)
                val boards = EYE_HEIGHT - (EYES_IN_BED - BOARDS) * BED_LARGER
                if (far < away) assertTrue((EYE_HEIGHT - low) / away < (EYE_HEIGHT - boards) / far, "${level.title}, ${bed.id}: $low at $away, the boards at $far")
                else assertTrue(low > EYE_HEIGHT - 0.75 + 0.1)
            }
        }
    }

    @Test
    fun `the words of the tour look as large in a bed as before`() {
        val eye = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)
        for (at in listOf(wordsPlace(0.4 to -0.4), wordsPlace(-0.4 to -0.4))) {
            val near = at * WORDS_NEARER + WORDS_IN_BED - eye
            val far = at - eye
            assertEquals(atan2(far.x, -far.z), atan2(near.x, -near.z), 1e-9)
            assertEquals(tan(far.y / hypot(far.x, far.z)), tan(near.y / hypot(near.x, near.z)), 1e-9)
        }
    }
}

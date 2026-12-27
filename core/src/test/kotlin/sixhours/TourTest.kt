package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TourTest {
    private val parts = (0..200).map { it / 200.0 }

    /** The garden and the hour before each step, as the script itself makes them. */
    private data class Scene(val level: Level, val garden: Garden, val hour: Double, val step: TourStep) {
        val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
    }

    private val scenes = buildList {
        var level = LEVELS[0]
        var garden = level.garden
        var hour = 10.0
        for (step in TOUR) {
            add(Scene(level, garden, hour, step))
            when (val act = step.act) {
                is TourAct.Open -> {
                    level = act.level
                    garden = act.garden
                    hour = 10.0
                }
                is TourAct.DrawSun -> hour = act.hour
                is TourAct.Carry -> garden = garden.move(act.id, act.x, act.z)
                else -> {}
            }
        }
        add(Scene(level, garden, hour, TOUR.last()))
    }

    @Test
    fun `it takes about ninety seconds`() {
        assertTrue(TOUR.all { it.seconds > 0 })
        assertTrue(TOUR.sumOf { it.seconds } in 80.0..95.0, "${TOUR.sumOf { it.seconds }}")
    }

    @Test
    fun `captions are short, and stay long enough to be read`() {
        for (caption in TOUR.map { it.caption }.distinct()) {
            assertTrue(caption.split(' ').size < 9, caption)
            // More would not fit on one line above the garden.
            assertTrue(caption.length in 1..46, caption)
            assertTrue(TOUR.filter { it.caption == caption }.sumOf { it.seconds } >= 3.5, caption)
        }
    }

    @Test
    fun `it opens gardens of the game, in places the rules allow`() {
        assertTrue(TOUR.first().act is TourAct.Open)
        for (act in TOUR.map { it.act }.filterIsInstance<TourAct.Open>()) {
            assertTrue(act.level in LEVELS)
            assertTrue(act.garden.isLegal())
            assertEquals(act.level.garden.things.map { it.id }, act.garden.things.map { it.id })
        }
    }

    @Test
    fun `the sun stays in the sky and moves like a hand`() {
        for (scene in scenes) {
            val act = scene.step.act as? TourAct.DrawSun ?: continue
            val hours = parts.map { act.at(scene.hour, it) }
            assertTrue(hours.all { scene.sun.isUp(it) })
            assertEquals(act.hour, hours.last(), 1e-9)
            assertTrue(abs(hours[1] - hours[0]) < 0.01 * abs(act.hour - scene.hour) + 1e-9)
        }
        assertEquals(listOf(0.0, 0.5, 1.0), listOf(-1.0, 0.5, 2.0).map(::likeAHand))
        assertTrue(parts.zipWithNext().all { (a, b) -> likeAHand(a) <= likeAHand(b) })
    }

    @Test
    fun `the bed is free to stand everywhere on its way, and ends in the sun`() {
        val scene = scenes.single { it.step.act is TourAct.Carry }
        val act = scene.step.act as TourAct.Carry
        val from = scene.garden[act.id]
        assertTrue(from.movable)
        assertFalse(scene.level.solvedBy(scene.garden))
        val way = parts.map { act.at(from, it) }
        assertEquals(from.x to from.z, way.first())
        val stand = Stand(TIPPED, scene.garden.bestTurn(TIPPED, scene.level.place.latitude))
        var garden = scene.garden
        for ((x, z) in way) {
            val landing = garden.landing(act.id, x, z)
            assertTrue(landing.free, "$x $z")
            garden = garden.move(act.id, x, z)
            assertEquals(landing.thing, garden[act.id])
            // No house or tree comes between the player and the bed.
            assertTrue(garden.seen(garden[act.id], stand) >= 0.75, "$x $z")
        }
        // No step of a frame at 20 frames a second is a jump.
        val frames = (scene.step.seconds * 20).toInt()
        val steps = (0..frames).map { act.at(from, it / frames.toDouble()) }
        assertTrue(steps.zipWithNext().all { (a, b) -> hypot(a.first - b.first, a.second - b.second) < 0.25 })
        assertTrue(scene.level.solvedBy(garden))
        assertEquals(1, scene.level.leastMoves(garden))
    }

    @Test
    fun `what the captions say is true`() {
        val shade = scenes.first { "in its shade" in it.step.caption && it.step.act == TourAct.Look }
        val bed = shade.garden["tomato"]
        assertFalse(shade.garden.isLit(Vec(bed.x, 0.0, bed.z), shade.sun.direction(shade.hour)))
        val happy = scenes.first { "six hours" in it.step.caption }
        assertTrue(BedDay(happy.garden, happy.garden["tomato"], happy.sun).hours > 6)
        for ((words, north) in listOf("points north" to true, "points south" to false)) {
            val still = scenes.first { words in it.step.caption && it.step.act == TourAct.Look }
            assertEquals(12.0, still.hour)
            // The sun is on the other side of the shadow. South is +z.
            assertEquals(north, still.sun.direction(12.0).z > 0)
        }
    }

    @Test
    fun `both noons are seen from the same side, with a front and every bed in view`() {
        val opened = TOUR.map { it.act }.filterIsInstance<TourAct.Open>().filter { it.turn != null }
        assertEquals(2, opened.size)
        assertEquals(1, opened.map { it.turn }.distinct().size)
        for (act in opened) {
            val stand = Stand(TIPPED, act.turn!!)
            assertTrue(act.garden.beds.all { act.garden.seen(it, stand) >= 0.75 })
            // The shadow of noon goes sideways for the player, where it is easiest to read.
            assertTrue(abs(stand.toRoom(Vec(0.0, 0.0, 1.0)).x) > 0.75)
            // Nobody looks at a bare end, and the sun, with the hour above it, hangs before no sign.
            assertTrue(frontSeen(stand) > 0.95)
            val sun = stand.toRoom(Sun(act.level.place.latitude, act.level.seasons[0].dayOfYear).direction(12.0) * SUN_PATH)
            assertTrue(act.garden.signsRead(stand))
            for (bed in act.garden.beds) {
                val sign = stand.toRoom(signPlate(bed, act.garden.signSpot(bed, stand), stand) * METRE_ON_TABLE)
                for (eye in EYES) assertTrue(((sun - eye).unit() dot (sign - eye).unit()) < 0.985, "${act.level.title}: the sun hides the sign of ${bed.id}")
            }
        }
    }

    @Test
    fun `it steps in once and back once, into the garden it mended`() {
        assertEquals(1, TOUR.count { it.act == TourAct.StepIn })
        assertEquals(1, TOUR.count { it.act == TourAct.StepBack })
        for ((i, step) in TOUR.withIndex()) {
            when (step.act) {
                is TourAct.Open, is TourAct.DrawSun, is TourAct.Ask, is TourAct.Carry, TourAct.StepIn -> assertFalse(i in TOUR_INSIDE)
                TourAct.WatchTheDay, TourAct.StepBack -> assertTrue(i in TOUR_INSIDE)
                TourAct.Look -> {}
            }
        }
        assertTrue(TOUR_INSIDE.first <= TOUR_INSIDE.last && TOUR_INSIDE.last < TOUR.lastIndex)
        val inside = scenes.first { it.step.act == TourAct.StepIn }
        assertTrue(inside.level.solvedBy(inside.garden))
        assertEquals(inside.garden, scenes.first { "six hours" in it.step.caption }.garden)
        assertTrue(scenes.last().level.solvedBy(scenes.last().garden))
    }

    @Test
    fun `the garden that is made ready at full size is the one the tour steps into`() {
        assertEquals(scenes.first { it.step.act == TourAct.StepIn }.level, TOUR_GARDEN)
    }
}

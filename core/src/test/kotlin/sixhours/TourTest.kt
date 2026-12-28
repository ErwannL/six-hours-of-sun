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
    fun `it takes ninety to a hundred and ten seconds, with all that has to be waited for`() {
        assertTrue(TOUR.all { it.seconds > 0 })
        // Measured in the emulator, or as long as it was made: the letter unfolds, the stage opens and the garden grows, light passes, the table comes.
        val waits =
            TOUR.sumOf {
                when (val act = it.act) {
                    is TourAct.Open -> if (act.open) 2.0 else 0.3
                    TourAct.StepIn -> 11.0
                    is TourAct.SitDown, TourAct.StandUp -> 0.9
                    TourAct.HisMorning -> 1.3
                    TourAct.StepBack -> 4.0
                    else -> 0.0
                }
            }
        assertTrue(TOUR.sumOf { it.seconds } + waits in 90.0..110.0, "${TOUR.sumOf { it.seconds }} + $waits")
    }

    @Test
    fun `it goes from the letter to his morning, in this order`() {
        val order = TOUR.map { it.act }.filter { it != TourAct.Look && it !is TourAct.DrawSun }.map { it::class }
        assertEquals(
            listOf(
                TourAct.Open::class, TourAct.Ask::class, TourAct.Carry::class, TourAct.Open::class, TourAct.Open::class, TourAct.StepIn::class,
                TourAct.SitDown::class, TourAct.WatchTheDay::class, TourAct.StandUp::class, TourAct.HisMorning::class, TourAct.StepBack::class,
            ),
            order,
        )
        assertEquals(TourAct.Look, TOUR.last().act)
    }

    @Test
    fun `her letter can be read at an easy speed`() {
        val read = TOUR.first()
        assertTrue((read.act as TourAct.Open).open)
        val words = letterOf(TOUR_GARDEN)!!.passages.single().split(' ').size
        assertTrue(words / (read.seconds / 60) < 140, "${words / (read.seconds / 60)} words a minute")
    }

    @Test
    fun `its words give nothing of the last letter away`() {
        for (caption in TOUR.map { it.caption.lowercase() }) {
            for (secret in listOf("mother", "window", "kitchen", "father", "see something red", "enough")) assertFalse(secret in caption, caption)
        }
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
        val shade = scenes[scenes.indexOfLast { "in its shade" in it.step.caption } + 1]
        val bed = shade.garden["tomato"]
        assertFalse(shade.garden.isLit(Vec(bed.x, 0.0, bed.z), shade.sun.direction(shade.hour)))
        val happy = scenes.first { "six hours" in it.step.caption }
        assertTrue(BedDay(happy.garden, happy.garden["tomato"], happy.sun).hours > 6)
        val midnight = scenes.first { "midnight" in it.step.caption && it.step.act == TourAct.Look }
        assertEquals(24.0, midnight.hour, 0.1)
        assertTrue(midnight.sun.direction(24.0).y > 0)
        // At seven the sun is before the player's eyes, and the roof takes it for most of the day.
        val seat = scenes.first { it.step.act == TourAct.WatchTheDay }
        val tomatoes = seat.garden["tomato"]
        val taken = seat.garden.seenFrom(tomatoes, seat.sun).first { it.thief == "house" }
        assertEquals(7.0, taken.from, 0.25)
        assertTrue(taken.length > 8)
        val place = seat.garden.placeOf(tomatoes, seat.sun)
        val there = place.around(seat.sun.direction(6.9) + Vec(place.x, 0.0, place.z))
        assertTrue(abs(Math.toDegrees(kotlin.math.atan2(there.x, -there.z))) < 30)
    }

    @Test
    fun `the garden without a night shows its front, and the midnight sun hides no sign`() {
        val scene = scenes.first { "midnight" in it.step.caption && it.step.act == TourAct.Look }
        val stand = Stand(TIPPED, scene.garden.bestTurn(TIPPED, scene.level.place.latitude))
        assertTrue(scene.garden.beds.all { scene.garden.seen(it, stand) >= 0.5 })
        assertTrue(frontSeen(stand) > 0.5, "${frontSeen(stand)}")
        assertTrue(scene.garden.signsRead(stand))
    }

    @Test
    fun `it steps in once and back once, to where the tomatoes were planted`() {
        assertEquals(1, TOUR.count { it.act == TourAct.StepIn })
        assertEquals(1, TOUR.count { it.act == TourAct.StepBack })
        for ((i, step) in TOUR.withIndex()) {
            when (step.act) {
                is TourAct.Open, is TourAct.DrawSun, is TourAct.Ask, is TourAct.Carry, TourAct.StepIn -> assertFalse(i in TOUR_INSIDE)
                is TourAct.SitDown, TourAct.WatchTheDay, TourAct.StandUp, TourAct.HisMorning, TourAct.StepBack -> assertTrue(i in TOUR_INSIDE)
                TourAct.Look -> {}
            }
        }
        assertTrue(TOUR_INSIDE.first <= TOUR_INSIDE.last && TOUR_INSIDE.last < TOUR.lastIndex)
        val inside = scenes.first { it.step.act == TourAct.StepIn }
        // His morning needs the bed where he waters it, and shows the place of the last scene.
        assertEquals(LEVELS[0].garden, inside.garden)
        val mended = scenes.first { "six hours" in it.step.caption }
        assertTrue(mended.level.solvedBy(mended.garden))
    }

    @Test
    fun `the garden that is made ready at full size is the one the tour steps into`() {
        assertEquals(scenes.first { it.step.act == TourAct.StepIn }.level, TOUR_GARDEN)
    }
}

package sixhours

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TourClockTest {
    private val frame = 0.05

    @Test
    fun `it shows every step for as long as it takes, and then it is over`() {
        val clock = TourClock()
        val seen = mutableListOf<Int>()
        while (!clock.over) {
            seen += clock.at
            var shown = 0.0
            while (!clock.done) {
                clock.tick(frame)
                shown += frame
            }
            assertEquals(clock.step.seconds, shown, frame + 1e-9)
            clock.next()
        }
        assertEquals(TOUR.indices.toList(), seen)
    }

    @Test
    fun `what is not there yet is waited for, and never left out`() {
        for (i in TOUR.indices) {
            val clock = TourClock().apply { goTo(i) }
            clock.tick(1.0)
            repeat(400) { clock.tick(0.1, ready = false) }
            assertEquals(i, clock.at)
            assertEquals(1.0, clock.seconds)
            assertFalse(clock.over)
            // It came after all, and the next wait begins anew.
            clock.tick(0.1)
            repeat(400) { clock.tick(0.1, ready = false) }
            assertFalse(clock.over)
        }
    }

    @Test
    fun `what never comes ends the tour, instead of a tour without it`() {
        val clock = TourClock()
        var seconds = 0.0
        while (!clock.over) {
            clock.tick(0.1, ready = false)
            seconds += 0.1
        }
        assertEquals(0, clock.at)
        assertEquals(TOUR_GIVES_UP, seconds, 0.2)
    }

    @Test
    fun `stopped at any step it goes no further`() {
        for (i in TOUR.indices) {
            val clock = TourClock().apply { goTo(i) }
            clock.tick(0.3)
            clock.stop()
            clock.tick(5.0)
            clock.next()
            clock.goTo(TOUR.lastIndex)
            assertTrue(clock.over)
            assertEquals(i, clock.at)
            assertEquals(0.3, clock.seconds)
        }
    }

    @Test
    fun `it only ever goes on`() {
        val clock = TourClock().apply { goTo(5) }
        clock.goTo(2)
        assertEquals(5, clock.at)
    }

    // ---------------------------------------------------------------- the hand

    private fun moments(step: TourStep) = generateSequence(0.0) { it + frame }.takeWhile { it < step.seconds }.toList() + step.seconds

    @Test
    fun `a hand is seen for all that is done, and for nothing else`() {
        for ((i, step) in TOUR.withIndex()) {
            val hands = moments(step).map { TOUR.handAt(i, it) }
            when (step.act) {
                is TourAct.DrawSun, is TourAct.Carry, is TourAct.Ask, TourAct.StepIn, is TourAct.SitDown, TourAct.StandUp, TourAct.WatchTheDay ->
                    assertTrue(hands.any { it!!.there > 0.99 && it.holds }, "$step")
                else -> assertTrue(hands.all { it == null }, "$step")
            }
        }
    }

    @Test
    fun `it comes and goes softly, and holds nothing before it is there`() {
        var last: Ghost? = null
        for ((i, step) in TOUR.withIndex()) for (t in moments(step)) {
            val now = TOUR.handAt(i, t)
            val before = last?.there ?: 0.0
            assertTrue(abs((now?.there ?: 0.0) - before) < 0.25, "$step after $t s")
            if (now?.holds == true) assertTrue(now.there > 0.75, "$step after $t s")
            assertTrue((now?.way ?: 0.0) in 0.0..1.0)
            last = now
        }
    }

    @Test
    fun `it keeps the sun from one step to the next, and brings everything all the way`() {
        for ((i, step) in TOUR.withIndex()) {
            if (step.act !is TourAct.DrawSun && step.act !is TourAct.Carry) continue
            assertEquals(0.0, TOUR.handAt(i, 0.0)!!.way)
            assertEquals(1.0, TOUR.handAt(i, step.seconds)!!.way)
            // Nothing moves that it does not hold.
            val moving = moments(step).zipWithNext().filter { (a, b) -> TOUR.handAt(i, a)!!.way != TOUR.handAt(i, b)!!.way }
            assertTrue(moving.all { (a, _) -> TOUR.handAt(i, a)!!.holds })
            if (TOUR[i + 1].act is TourAct.DrawSun) assertTrue(TOUR.handAt(i, step.seconds)!!.holds && TOUR.handAt(i + 1, 0.0)!!.holds)
        }
    }

    @Test
    fun `it touches in time, and leaves before the step ends`() {
        for ((i, step) in TOUR.withIndex()) {
            val touch = step.touch ?: continue
            assertTrue(touch in 1.0..step.seconds - 0.7, "$step")
            assertTrue(TOUR.handAt(i, touch)!!.holds)
            assertEquals(0.0, TOUR.handAt(i, step.seconds)!!.there, 1e-6)
        }
        assertNull(TOUR.last().touch)
        assertNotNull(TOUR.first { it.act is TourAct.SitDown }.touch)
    }

    private fun inVolume(tips: Vec) {
        val (low, high) = tips + HAND_FROM to tips + HAND_TO
        for ((at, half) in listOf(low.x to VOLUME.x, high.x to VOLUME.x, low.y to VOLUME.y, high.y to VOLUME.y, high.z to VOLUME.z)) assertTrue(abs(at) <= half / 2, "$tips")
    }

    @Test
    fun `on the table all of it fits into the volume`() {
        inVolume(fingersOnPanel())
        val level = LEVELS.first { it.title == "The sun that never sets" }
        val stand = Stand(TIPPED, level.garden.bestTurn(TIPPED, level.place.latitude))
        val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
        for (i in 0..140) inVolume(fingersOnSun(sun.direction(10 + i / 10.0), stand))
        assertTrue(fingersOnPanel().x in PANEL_AT.x - 0.05..PANEL_AT.x + 0.05 && fingersOnPanel().y < PANEL_AT.y - 0.15)
    }

    @Test
    fun `at full size it presses on the page, a little before it`() {
        val home = LEVELS[0]
        val spot = home.garden.standingSpot(Sun(home.place.latitude, home.seasons[0].dayOfYear), 10.0)
        val control = home.garden.controlLook(spot)
        val eyes = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)
        val page = controlAt(control)
        for (button in listOf(SEE_IT_AS, STAND_UP)) {
            val tips = fingersOnStrip(control, button)
            val away = tips - page
            assertTrue(hypot(hypot(away.x, away.y), away.z) < hypot(CONTROL_HALF_WIDE, CONTROL_HALF_HIGH))
            assertTrue((tips - eyes) dot (tips - eyes) < (page - eyes) dot (page - eyes))
            assertTrue(tips.y < page.y)
        }
    }

    // ---------------------------------------------------------------- his morning

    private val summer = Sun(LEVELS[0].place.latitude, HER_SUMMER.dayOfYear)
    private val eyes = Vec(FROM_AFAR.x, EYE_HEIGHT, FROM_AFAR.z)

    /** Whether nothing but the bed itself is between these eyes and [at], and it is well in view. */
    private fun sees(at: Vec): Boolean {
        val way = at - eyes
        val far = kotlin.math.sqrt(way dot way)
        val seen = FROM_AFAR.around(at)
        val side = Math.toDegrees(atan2(seen.x, -seen.z))
        val up = Math.toDegrees(asin((at.y - eyes.y) / far))
        return abs(side) < IN_VIEW - 3 && abs(up) < IN_VIEW - 3 &&
            LEVELS[0].garden.things.none { it.kind != Kind.BED && (it.crossed(eyes, way.unit())?.start ?: 1e9) < far - 0.05 }
    }

    @Test
    fun `from afar all of him and his four tomatoes are seen, all the time`() {
        val near = hypot(BEHIND_THE_HOUSE.x + 1.5, BEHIND_THE_HOUSE.z - 1.0)
        assertTrue(hypot(FROM_AFAR.x + 1.5, FROM_AFAR.z - 1.0) > near + 1.0)
        assertTrue(LEVELS[0].garden.things.all { it.distance(FROM_AFAR.x, FROM_AFAR.z) > 0.6 })
        assertTrue(FOUR_TOMATOES.all(::sees))
        for (i in 0..40) {
            val hour = hisHour(i * 0.25)
            val father = fatherAt(0, hour, summer)
            assertTrue(father.there > 0.6, "$hour")
            // Just before the wall: the wall itself is the house.
            val foot = shadowOnWall(father.at, summer.direction(hour)) + Vec(0.0, 0.0, -0.1)
            assertTrue(sees(foot + Vec(0.0, 0.5, 0.0)) && sees(foot + Vec(0.0, 1.8, 0.0)), "$hour $foot")
        }
    }

    @Test
    fun `he comes and waters to the end, and never lifts his hat`() {
        val seconds = TOUR.first { it.act == TourAct.HisMorning }.seconds
        val shapes = (0..(seconds * 20).toInt()).map { fatherAt(0, hisHour(it / 20.0), summer).shape }
        assertTrue(shapes.first() < STEPS)
        assertTrue(shapes.count { it in WATERS until GREETS } / 20.0 > 6.0)
        // That belongs to the last letter.
        assertTrue(shapes.none { it >= GREETS })
        // However long the table takes, he is still there.
        for (i in 0..60) assertTrue(fatherAt(0, hisHour(seconds + i), summer).let { it.there == 1.0 && it.shape in WATERS until GREETS })
    }
}

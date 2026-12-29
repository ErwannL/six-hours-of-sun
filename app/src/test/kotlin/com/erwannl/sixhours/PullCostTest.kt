package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.CROPS_LEAN
import sixhours.FLOWERS_LEAN
import sixhours.GRASS_LEANS
import sixhours.Hair
import sixhours.InTurn
import sixhours.LEANS_BY_A_HAIR
import sixhours.LEVELS
import sixhours.Sun
import sixhours.THIRDS
import sixhours.ToRead
import sixhours.Wind
import sixhours.arrival
import sixhours.daylight
import sixhours.leans

/** How often the headset is told something in a frame, while a hand pulls the sun through a day in five seconds, 60 frames each. */
class PullCostTest {
    private val frames = 300

    /** Transforms for all that leans with the wind, in one frame on average: a turn and a scale each time. */
    private fun wind(level: sixhours.Level, inTurn: Boolean): Double {
        val wind = Wind.of(level.place.land)
        val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
        val leans =
            lawnModels(level.garden, spot, wind).map { wind.along(it.at.x, it.at.z) to GRASS_LEANS } +
                List(12) { it - 6.0 to FLOWERS_LEAN } + (0.0 to GRASS_LEANS * 0.7) +
                level.garden.beds.map { wind.along(it.x, it.z) to (it.crop?.leans ?: CROPS_LEAN) }
        val hairs = leans.map { Hair(LEANS_BY_A_HAIR) }
        var told = 0
        for (frame in 0 until frames) for ((i, lean) in leans.withIndex()) {
            if (inTurn && (i + frame) % THIRDS != 0) continue
            if (hairs[i].moves(wind.lean(lean.first, frame / 60.0, lean.second))) told += 2
        }
        return told / frames.toDouble()
    }

    @Test
    fun `a pull tells the headset less than a garden at rest`() {
        for ((n, level) in LEVELS.withIndex()) {
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            if (sun.dayLength <= 0) continue
            val way = (0..frames).map { sun.direction(sun.sunrise + sun.dayLength * it / frames) }
            // As it was: four transforms and two for the sign, and the whole light whenever the sun is a little higher.
            var before = 0
            var shown = -1.0
            // As it is: three turns, and one part of the light in a frame.
            var now = 0
            val hairs = List(3) { Hair(0.01) }
            val turns = InTurn(3)
            for (it in way.drop(1)) {
                before += 6
                if (abs(it.y - shown) >= 0.004) before += 6.also { _ -> shown = it.y }
                now += 3
                for (i in 0..2) if (hairs[i].moves(if (i == 2) daylight(it) else clearness(it).toDouble())) turns.ask(i)
                if (turns.next() != null) now += 2
            }
            val rest = wind(level, inTurn = false)
            val pull = wind(level, inTurn = true)
            val (light, light0) = now / frames.toDouble() to before / frames.toDouble()
            println("garden ${n + 1}: at rest the wind %.0f, pulled before %.0f + %.1f = %.0f, now %.0f + %.1f = %.0f".format(rest, rest, light0, rest + light0, pull, light, pull + light))
            assertTrue(pull + light < rest, level.title)
            assertTrue(light <= 5.0, level.title)
            assertTrue(light < light0 * 0.6, "${level.title}: $light of $light0")
        }
    }

    @Test
    fun `the hour is written a dozen times a second, and not sixty`() {
        val sun = Sun(45.0, 172)
        val reading = ToRead(1 / 12.0)
        var written = sun.sunrise
        val signs = mutableListOf(clock(written))
        var before = 0
        var last = clock(written)
        for (frame in 1..frames) {
            val hour = sun.sunrise + sun.dayLength * frame / frames
            if (clock(hour) != last) last = clock(hour).also { before++ }
            reading.tick(hour, written, 1 / 60.0)?.let { written = it }
            if (clock(written) != signs.last()) signs += clock(written)
        }
        repeat(10) { reading.tick(sun.sunset, written, 1 / 60.0)?.let { written = it } }
        println("in five seconds the sign with the hour was drawn $before times, now ${signs.size}")
        assertTrue(signs.size <= ceil(frames / 60.0 * 13))
        assertEquals(sun.sunset, written)
    }
}

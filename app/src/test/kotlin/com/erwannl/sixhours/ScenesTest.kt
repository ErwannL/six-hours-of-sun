package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import sixhours.APRIL
import sixhours.BedDay
import sixhours.DECEMBER
import sixhours.JUNE
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Prop
import sixhours.SEPTEMBER
import sixhours.Sun
import sixhours.arrival
import sixhours.eveningWalk

/** What a full-size garden is made of, for every scene that the game can open: also those that show a date that does not count. */
class ScenesTest {
    private fun scenes(): Map<String, Game> =
        LEVELS.indices.flatMap { i -> LEVELS[i].seasons.map { "garden ${i + 1} on ${it.label}" to Game().apply { open(i); show(it) } } }.toMap() +
            mapOf(
                "her own" to Game().apply { openOwn() },
                "her own, in winter" to Game().apply { openOwn(); setLatitude(69.0); setDay(355) },
                "the last scene" to herSummer(),
                "the last scene, years later" to herSummer().apply { season = LEVELS[0].seasons[0]; showHour(sun.sunset - 1) },
                "his things" to hisThings(),
                "the short visit" to Game().apply { startTour(byHand = true); open(0) },
            )

    /** All that [furnish] asks the game for. */
    private fun check(name: String, game: Game) {
        val beds = game.garden.beds
        val ids = beds.map { it.id }
        assertEquals(ids, game.daysNow.map { it.first.id }, name)
        for ((bed, day) in game.daysNow) assertEquals(BedDay(game.garden, bed, game.sun).hours, day.hours, 1e-9, "$name: ${bed.id}")
        assertEquals(ids.toSet(), game.faresNow.keys, name)
        if (!game.level.byEye) assertEquals(game.daysNow.filter { (bed, day) -> day.hours in bed.crop!!.hours }.map { it.first.id }.toSet(), game.happyNow, name)
        else assertTrue(ids.containsAll(game.happyNow), name)
        beds.forEach { game.fares(it) }
        assertTrue(game.allDates.any { it.dayOfYear == game.sun.dayOfYear }, name)
    }

    @Test
    fun `every scene has what its garden is made of`() {
        for ((name, game) in scenes()) check(name, game)
    }

    @Test
    fun `any garden can show any date`() {
        for (i in LEVELS.indices) for (season in listOf(APRIL, JUNE, SEPTEMBER, DECEMBER)) check("garden ${i + 1} on ${season.label}", Game().apply { open(i); this.season = season })
    }

    @Test
    fun `a date that does not count changes nothing about what is solved`() {
        val game = Game()
        game.season = JUNE
        assertEquals(LEVELS[0].seasons.toSet(), game.days.keys)
        assertTrue(!game.solved)
        assertTrue(game.happy.all { it.first in LEVELS[0].seasons })
    }

    @Test
    fun `guests come to every scene but his wall, and in the last one the cat has its bench`() {
        for ((name, game) in scenes()) {
            val spot = if (name.startsWith("the last") || name == "his things") game.ownSpot else game.level.arrival(game.garden, game.sun, game.hour)
            val props = propsFor(game, game.garden, spot, game.allDates)
            // It may find no way, but must not fail.
            game.garden.eveningWalk(spot, props)
            if (name.startsWith("the last scene")) assertNotNull(props.firstOrNull { it.prop == Prop.BENCH }, name)
        }
        val his = hisThings()
        assertTrue(propsFor(his, his.garden, his.ownSpot, his.allDates).isEmpty())
        assertTrue(his.garden.things.none { it.kind == Kind.BED })
        assertEquals(Sun(his.level.place.latitude, his.season.dayOfYear).dayLength, his.sun.dayLength, 1e-9)
    }
}

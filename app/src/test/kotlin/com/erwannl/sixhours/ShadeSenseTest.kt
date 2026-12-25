package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import sixhours.seenFrom
import sixhours.standingSpot

/** Whose shadow it is that can be heard. */
class ShadeSenseTest {
    @Test
    fun `in the place of a bed a shadow is heard when the page there says that something takes the sun`() {
        val game = Game()
        val watch = RayWatch(game)
        for (level in 0..2) {
            game.open(level)
            val spot = game.garden.standingSpot(game.sun, game.hour)
            for (bed in game.garden.beds) for (span in game.garden.seenFrom(bed, game.sun)) {
                game.showHour((span.from + span.to) / 2)
                val light = assertNotNull(lightOn(game, watch, spot, bed.id))
                assertEquals(span.thief != null, light.shaded, "${bed.id} at ${game.hour}")
                assertNotEquals(lightOn(game, watch, spot)!!.name, light.name)
            }
        }
    }
}

package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RayWatchTest {
    private val game = Game()
    private val watch = RayWatch(game)

    @Test
    fun `a sign asks and asks no more`() {
        watch.toggle("tomato")
        assertEquals("house", assertNotNull(watch.thieves).named.first())
        watch.toggle("tomato")
        assertNull(watch.thieves)
    }

    @Test
    fun `the rays go when nobody does anything but not while the sun is moved`() {
        watch.show("tomato")
        repeat(30) {
            game.showHour(8.0 + it * 0.1)
            watch.tick(1f)
        }
        assertNotNull(watch.thieves)
        repeat(30) { watch.tick(1f) }
        assertNull(watch.bed)
    }

    @Test
    fun `the rays follow the bed and go with it`() {
        watch.show("tomato")
        val before = watch.thieves!!.lost
        game.grab(placing = true)
        game.move("tomato", -2.0, -3.0)
        assert(watch.thieves!!.lost != before)
        game.release()
        game.open(4)
        assertNull(watch.thieves)
    }
}

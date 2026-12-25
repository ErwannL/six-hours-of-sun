package com.erwannl.sixhours

import sixhours.Crop
import sixhours.Hint
import sixhours.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun `the first tap on a bed asks, and only a later one turns it`() {
        assertFalse(watch.tapTurns("tomato"))
        assertNotNull(watch.thieves)
        // Pinched twice in a hurry.
        watch.tick(0.2f)
        assertFalse(watch.tapTurns("tomato"))
        watch.tick(0.4f)
        assertTrue(watch.tapTurns("tomato"))
        repeat(30) { watch.tick(1f) }
        assertFalse(watch.tapTurns("tomato"))
    }

    @Test
    fun `another bed is asked first, too`() {
        game.open(1)
        watch.show("tomato")
        watch.tick(1f)
        assertFalse(watch.tapTurns("fern"))
        assertEquals("fern", watch.bed)
    }

    @Test
    fun `a bed that the hint wants turned turns at once`() {
        val bed = game.garden["tomato"]
        assertFalse(watch.tapTurns("tomato", Hint("tomato", 3.0, -1.5, turned = bed.turned)))
        watch.dismiss()
        assertFalse(watch.tapTurns("tomato", Hint("shed", 3.0, -1.5, turned = !bed.turned)))
        watch.dismiss()
        assertTrue(watch.tapTurns("tomato", Hint("tomato", 3.0, -1.5, turned = !bed.turned)))
    }

    @Test
    fun `the tour and the player do not see each other's rays`() {
        watch.show("tomato")
        game.startTour()
        assertNull(watch.thieves)
        game.open(0)
        watch.show("tomato")
        game.endTour()
        assertNull(watch.thieves)
    }

    @Test
    fun `a bed that was taken out does not hand its rays to the next one of its name`() {
        game.openOwn()
        game.add(Kind.BED, Crop.FERN)
        watch.show("fern")
        assertNotNull(watch.thieves)
        game.remove("fern")
        watch.tick(0.05f)
        game.add(Kind.BED, Crop.FERN)
        assertNull(watch.thieves)
    }
}

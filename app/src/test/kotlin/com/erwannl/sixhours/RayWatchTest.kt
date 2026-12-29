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
    fun `hours are told of a bed that was asked, and not of one that was only taken`() {
        assertNull(watch.figures)
        watch.held("tomato")
        assertNotNull(watch.thieves)
        assertNull(watch.figures)
        // A tap on its sign after that asks, and does not only put the rays away.
        watch.toggle("tomato")
        assertEquals("tomato", watch.figures)
        watch.held("tomato")
        assertEquals("tomato", watch.figures)
        repeat(30) { watch.tick(1f) }
        assertNull(watch.figures)
        watch.show("tomato")
        game.open(4)
        assertNull(watch.figures)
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

    @Test
    fun `the first tap on a shed only chooses it, and the next one turns it`() {
        game.open(2)
        assertFalse(watch.tapTurnsThing("shed"))
        assertEquals("shed", watch.chosen?.id)
        // The rays are those of the bed that loses the most to it.
        val lost = game.days.getValue(game.season).associate { (bed, day) -> bed.id to (day.thieves.lost["shed"] ?: 0.0) }
        assertEquals(lost.maxBy { it.value }.key, watch.bed)
        assertNotNull(watch.thieves)
        watch.tick(0.2f)
        assertFalse(watch.tapTurnsThing("shed"))
        watch.tick(0.4f)
        assertTrue(watch.tapTurnsThing("shed"))
        assertEquals(0, game.moves)
        repeat(30) { watch.tick(1f) }
        assertNull(watch.chosen)
        assertNull(watch.bed)
        assertFalse(watch.tapTurnsThing("shed"))
    }

    @Test
    fun `a shed that the hint wants turned turns at once, but only once the place was shown`() {
        game.open(2)
        val shed = game.garden["shed"]
        assertTrue(watch.tapTurnsThing("shed", Hint("shed", shed.x, shed.z, !shed.turned)))
        watch.dismiss()
        assertFalse(watch.tapTurnsThing("shed", Hint("shed", shed.x + 1, shed.z, shed.turned)))
    }

    @Test
    fun `asking for a bed ends the choice of a thing, and so does taking another one`() {
        game.open(2)
        watch.choose("shed")
        watch.show("tomato")
        assertNull(watch.chosen)
        assertEquals("tomato", watch.bed)
        // Whoever moves the shed wants to watch the light of the bed.
        watch.taken("shed")
        assertEquals("tomato", watch.bed)
        watch.choose("shed")
        watch.taken("shed")
        assertEquals("shed", watch.chosen?.id)
        watch.taken("house")
        assertNull(watch.chosen)
    }

    @Test
    fun `what a name says fits on its plate`() {
        for (level in sixhours.LEVELS.indices) {
            game.open(level)
            for ((_, day) in game.days.values.flatten()) for (thing in game.garden.things.filter { it.crop == null }) {
                val lines = chosenTakes(thing, day.thieves).lines()
                assertTrue(lines.size == if (thing.turns) 2 else 1)
                assertTrue(lines.all { it.length <= 17 }, "$lines")
            }
        }
    }
}

package sixhours

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayInsideTest {
    private val spot = Spot(0.0, 2.0, 0.0, -1.0)
    private val garden =
        Garden(
            listOf(
                Thing("shed", Kind.SHED, 3.0, -3.0, movable = true),
                Thing("bed", Kind.BED, -3.0, -3.0, movable = true, crop = Crop.LETTUCE),
                Thing("tree", Kind.TREE, -3.0, 3.0, movable = true),
            )
        )

    private fun near(a: Vec, b: Vec) = assertTrue(hypot(a.x - b.x, a.z - b.z) < 1e-6 && a.y == b.y, "$a is not $b")

    @Test
    fun `nothing is put down on the player`() {
        for (thing in garden.things) {
            assertFalse(garden.landingBeside(spot, thing.id, spot.x, spot.z).free, thing.id)
            assertTrue(garden.landing(thing.id, spot.x, spot.z).free, "${thing.id}: the table allows it")
            assertTrue(garden.landingBeside(spot, thing.id, 0.0, -1.5).free, thing.id)
        }
        // Everywhere the rule says yes, there is room to stand.
        for (x in -20..20) for (z in -20..20) for (thing in garden.things) {
            val landing = garden.landingBeside(spot, thing.id, x / 4.0, z / 4.0)
            if (landing.free) assertTrue(landing.thing.distance(spot.x, spot.z) >= ELBOW_ROOM)
        }
    }

    @Test
    fun `no level opens with something on the player's toes`() =
        LEVELS.forEach { level ->
            val at = level.garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear))
            level.garden.things.forEach { assertTrue(it.leavesRoom(at), "${level.title}: ${it.id}") }
        }

    @Test
    fun `turning asks for the same room`() {
        val fence = Garden(listOf(Thing("fence", Kind.FENCE, 0.0, 3.5, movable = true)))
        assertTrue(fence.things[0].leavesRoom(spot))
        assertFalse(fence.turningBeside(spot, "fence").free)
    }

    @Test
    fun `a thing stays where it is under a hand that does not move`() {
        val foot = Vec(1.0, 0.0, -4.0)
        for (grabbed in listOf(foot, Vec(1.2, 2.2, -3.5), Vec(0.8, 0.4, -4.1))) near(GroundAim(foot, grabbed).at(grabbed), foot)
    }

    @Test
    fun `a thing taken by its foot goes where the hand points`() {
        val aim = GroundAim(Vec(1.0, 0.0, -4.0), Vec(1.0, 0.0, -4.0))
        near(aim.at(Vec(-2.0, 0.0, -3.0)), Vec(-2.0, 0.0, -3.0))
        // The point may be anywhere along the ray.
        near(aim.at(Vec(-1.0, 0.8, -1.5)), Vec(-2.0, 0.0, -3.0))
    }

    @Test
    fun `a shed taken by its roof goes no farther than the hand`() {
        val roof = Vec(0.0, 2.2, -1.6)
        val gone = GroundAim(Vec(0.0, 0.0, -3.0), roof).at(roof + Vec(0.3, 0.0, 0.0))
        assertEquals(0.3, gone.x, 0.02)
        assertEquals(-3.0, gone.z, 0.1)
    }

    @Test
    fun `pointing at the sky does not throw it over the hills`() {
        val foot = Vec(0.0, 0.0, -3.0)
        val far = GroundAim(foot, foot).at(Vec(0.0, 5.0, -3.0))
        assertTrue(-far.z in 5.0..14.0, "$far")
        val near = GroundAim(foot, foot).at(Vec(0.0, -4.0, -0.01))
        assertTrue(near.z < 0.0, "$near")
    }

    @Test
    fun `a pergola that would shade a bed gives way`() {
        val sun = Sun(43.1, 172)
        val pergola = PropAt(Prop.PERGOLA, 0.0, 6.4, 180.0)
        val bed = Garden(listOf(Thing("bed", Kind.BED, 0.0, 0.0, crop = Crop.TOMATO)))
        assertEquals(emptyList(), bed.spoiledBy(listOf(pergola), sun))
        // In December the sun stands low in the south.
        val near = Garden(listOf(Thing("bed", Kind.BED, 0.0, 4.5, crop = Crop.TOMATO)))
        assertEquals(listOf(pergola), near.spoiledBy(listOf(pergola), Sun(43.1, 355)))
    }

    @Test
    fun `undo never brings a wall down on the player, nor builds anything`() {
        // The shed stood where the player is now, and was moved away on the table.
        val crowded = garden.move("shed", spot.x, spot.z)
        assertFalse(garden.canGoBackTo(crowded, spot))
        assertTrue(garden.canGoBackTo(garden.move("shed", 3.0, 0.0), spot))
        assertFalse(garden.canGoBackTo(garden.remove("bed"), spot))
        assertFalse(garden.remove("bed").canGoBackTo(garden, spot))
        val history = History(crowded).change(garden).change(garden.move("bed", -3.0, -1.0))
        assertEquals(garden, history.previous)
        assertEquals(crowded, history.undo().previous)
        assertEquals(null, history.undo().undo().previous)
    }
}

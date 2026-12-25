package sixhours

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StandTest {
    private fun near(a: Vec, b: Vec) = assertTrue((a - b).let { it dot it } < 1e-18, "$a is not $b")

    @Test
    fun `a hand movement and what it does to the garden look the same`() {
        for (turn in listOf(150.0, 240.0, -30.0, 60.0)) {
            val stand = Stand(32.0, turn)
            for (v in listOf(Vec(1.0, 0.0, 0.0), Vec(0.0, 1.0, 0.0), Vec(0.3, -0.2, 0.9))) {
                near(stand.toRoom(stand.toGarden(v)), v)
                near(stand.toGarden(stand.toRoom(v)), v)
            }
        }
    }

    @Test
    fun `half a turn sends east to the left`() = near(Stand(32.0, 180.0).toRoom(Vec(1.0, 0.0, 0.0)), Vec(-1.0, 0.0, 0.0))

    @Test
    fun `tipping shows the top of the garden to the player`() =
        assertTrue(Stand(32.0, 0.0).toRoom(Vec(0.0, 1.0, 0.0)).z > 0)

    @Test
    fun `what the hand points at stays on the ground and under the hand`() {
        val stand = Stand(32.0, 150.0)
        val moved = stand.followPointer(Vec(0.0, 0.1, 0.0))
        assertTrue(abs(moved.y) < 1e-12)
        val inRoom = stand.toRoom(moved)
        assertTrue(inRoom.z < 0, "pointing higher should push it away")
        assertTrue(inRoom.y > 0)
    }

    @Test
    fun `every garden opens with its beds in view`() =
        LEVELS.forEach { level ->
            val stand = Stand(32.0, level.garden.bestTurn(32.0, level.place.latitude))
            level.garden.beds.forEach { bed ->
                val seen = level.garden.seen(bed, stand)
                println("${level.title}, turned ${stand.turn}: ${bed.id} $seen")
                assertTrue(seen >= 0.75, "${level.title}: ${bed.id} is hidden")
            }
            val open = openness(level.place.latitude, stand)
            println("${level.title}: path open $open")
            assertTrue(open > 0.3, "${level.title}: the sun's path is a line")
        }

    /** Every angle the table can have on its way round, for a hand on its edge stops anywhere. */
    private fun everyTurn(check: (Double, Stand) -> Unit) = (0 until 360 step 3).forEach { check(it.toDouble(), Stand(TIPPED, it.toDouble())) }

    private fun inVolume(garden: Vec, stand: Stand) = roomAround(EASEL_AT + stand.toRoom(garden * METRE_ON_TABLE))

    @Test
    fun `everything stays inside the volume, however the table is turned`() = everyTurn { turn, stand ->
        for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
            for (y in listOf(-TRAY_DEEP, 0.0)) assertTrue(inVolume(Vec(sx * TRAY, y, sz * TRAY), stand) > 0, "the tray is cut at $turn")
            for (level in LEVELS) for (thing in level.garden.things) {
                // Whatever can be moved may end up in any corner of the plot. The models are a little taller than the rules.
                val places = listOf(thing.x to thing.z) + if (thing.movable) listOf(5 - thing.halfX, thing.halfX - 5).flatMap { x -> listOf(5 - thing.halfZ, thing.halfZ - 5).map { x to it } } else emptyList()
                for ((x, z) in places) {
                    // A tree is round: its top is over its middle.
                    val wide = if (thing.kind == Kind.TREE) 0.5 else 1.0
                    val top = Vec(x + sx * thing.halfX * wide, thing.kind.height + 0.56, z + sz * thing.halfZ * wide)
                    assertTrue(inVolume(top, stand) > 0, "${level.title}: ${thing.id} is cut at $turn")
                }
            }
        }
    }

    @Test
    fun `nothing in the player's own garden is cut, even a house in a corner`() = everyTurn { turn, stand ->
        for (kind in Kind.entries) for (turned in listOf(false, true)) {
            val thing = Thing("thing", kind, 0.0, 0.0, turned = turned, movable = true)
            for (x in listOf(5 - thing.halfX, thing.halfX - 5)) for (z in listOf(5 - thing.halfZ, thing.halfZ - 5)) for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
                val wide = if (kind == Kind.TREE) 0.5 else 1.0
                val top = Vec(x + sx * thing.halfX * wide, kind.height + 0.56, z + sz * thing.halfZ * wide)
                assertTrue(inVolume(top, stand) > 0, "a $kind at $x $z, turned $turned, is cut at $turn")
            }
        }
    }

    @Test
    fun `the sun and its light are never cut, and always wider than the sun itself`() = everyTurn { turn, stand ->
        for (latitude in listOf(-80.0, -37.8, 0.0, 43.1, 69.6, 80.0)) for (day in listOf(91, 172, 264, 355)) {
            val sun = Sun(latitude, day)
            if (sun.dayLength == 0.0) continue
            for (i in 0..48) {
                val at = sun.direction(sun.sunrise + sun.dayLength * i / 48)
                val glow = glowRadius(at, stand)
                assertTrue(glow > SUN_RADIUS * 1.9, "$latitude on day $day, turned $turn: only $glow of light")
                assertTrue(roomAround(EASEL_AT + stand.toRoom(at * SUN_PATH)) > glow)
            }
        }
    }

    @Test
    fun `the signs of the beds are never cut, wherever a bed stands`() = everyTurn { turn, stand ->
        // The sign may stand at any corner of its bed.
        for (crop in Crop.entries) for (turned in listOf(false, true)) {
            val bed = Thing("bed", Kind.BED, 0.0, 0.0, turned = turned, movable = true, crop = crop)
            for (x in listOf(5 - bed.halfX, bed.halfX - 5)) for (z in listOf(5 - bed.halfZ, bed.halfZ - 5)) {
                val there = bed.copy(x = x, z = z)
                val plate = signPlate(there, Garden(listOf(there)).signSpot(there, stand), stand)
                assertTrue(inVolume(plate, stand) > SIGN / 2 * METRE_ON_TABLE, "$crop at $x $z is cut at $turn")
            }
        }
    }

    @Test
    fun `the panel is whole, and stands clear of the garden`() {
        val halfX = 620 / DOTS_PER_METRE * PANEL_LARGER / 2
        val halfY = 640 / DOTS_PER_METRE * PANEL_LARGER / 2
        val yaw = Math.toRadians(PANEL_YAW)
        val pitch = Math.toRadians(PANEL_PITCH)
        for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
            // Both orders of the two turns: the SDK does not say which comes first.
            val y = sy * halfY * cos(pitch)
            val z = sy * halfY * sin(pitch)
            val tipped = Vec(sx * halfX * cos(yaw) + z * sin(yaw), y, -sx * halfX * sin(yaw) + z * cos(yaw))
            val turned = -sx * halfX * sin(yaw)
            val other = Vec(sx * halfX * cos(yaw), y - turned * sin(pitch), z + turned * cos(pitch))
            for (corner in listOf(tipped, other)) assertTrue(roomAround(PANEL_AT + corner) > 0.005, "$corner is cut")
        }
        // As the player sees them, from near and from far, whatever corner of the tray points at the panel.
        val left = PANEL_AT - EASEL_AT + Vec(-halfX * cos(yaw), 0.0, halfX * sin(yaw))
        for (eye in EYES) everyTurn { turn, stand ->
            for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
                val corner = stand.toRoom(Vec(sx * TRAY, 0.0, sz * TRAY) * METRE_ON_TABLE)
                assertTrue((corner - eye).let { it.x / -it.z } < (left - eye).let { it.x / -it.z }, "the panel hides the tray at $turn")
            }
        }
    }

    @Test
    fun `a garden with a house opens with the front of the house to the player`() =
        LEVELS.filter { level -> level.garden.things.any { it.kind == Kind.HOUSE } }.forEach { level ->
            val stand = Stand(TIPPED, level.garden.bestTurn(TIPPED, level.place.latitude))
            println("${level.title}: turned ${stand.turn}, front ${frontSeen(stand)}, lawn ${level.garden.lawnSeen(stand)}")
            fun plays(at: Stand) = level.garden.beds.all { level.garden.seen(it, at) >= 0.75 } && openness(level.place.latitude, at) > 0.33
            val possible = (0 until 360 step 15).map { Stand(TIPPED, it.toDouble()) }.filter(::plays).maxOf(::frontSeen)
            // In "One tree, two beds" the house stands behind its beds, and only its end can be seen with both.
            assertTrue(frontSeen(stand) > minOf(0.45, possible - 0.05), "${level.title}: a bare wall at ${stand.turn}, $possible is possible")
        }
}

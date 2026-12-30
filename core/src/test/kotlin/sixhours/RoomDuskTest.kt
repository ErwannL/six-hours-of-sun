package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoomDuskTest {
    private val days = LEVELS.flatMap { level -> level.seasons.map { Sun(level.place.latitude, it.dayOfYear) } }

    private fun Sun.eveningAt(hour: Double) = evening(direction(hour).y, direction(12.0).y)

    @Test
    fun `at noon the room is left alone, in every garden and on every date`() {
        for (sun in days) for (hour in listOf(11.0, 11.5, 12.0, 12.5, 13.0)) {
            val look = roomLook(sun.eveningAt(hour))
            assertEquals(0.0, look.solid + look.ember + look.night, "${sun.latitude} at $hour")
        }
        for (latitude in -80..80) assertEquals(0.0, Sun(latitude.toDouble(), 355).eveningAt(12.0), 1e-9)
    }

    @Test
    fun `where the sun sets it ends in blue dusk, and never darker`() {
        for (sun in days.filter { !it.neverSets }) {
            val look = roomLook(sun.eveningAt(sun.sunset))
            assertEquals(DARKEST, look.solid, 1e-6)
            assertEquals(1.0, look.night, 1e-6)
            assertTrue(look.veil.b > 2 * look.veil.r)
        }
        for (i in 0..1000) assertTrue(roomLook(i / 1000.0).solid <= 0.6 + 1e-9)
    }

    @Test
    fun `half past five in the first garden is amber, without stars`() {
        val look = roomLook(days[0].eveningAt(17.5))
        assertTrue(look.solid in 0.25..0.45 && look.veil.r > 2 * look.veil.b && look.ember > 0.5 && look.night == 0.0, "${look.solid} ${look.veil} ${look.ember} ${look.night}")
    }

    @Test
    fun `it grows with the evening and has no steps`() {
        val looks = (0..1000).map { roomLook(it / 1000.0) }
        for ((a, b) in looks.zipWithNext()) {
            assertTrue(b.solid >= a.solid && b.night >= a.night)
            assertTrue(b.solid - a.solid < 0.004 && abs(b.ember - a.ember) < 0.007 && b.night - a.night < 0.015)
            for (c in 0..2) assertTrue(abs(b.veil[c] - a.veil[c]) < 0.007)
        }
    }

    @Test
    fun `all around, more than two fifths of the light of the room always come through`() {
        for (i in 0..1000) assertTrue(roomLook(i / 1000.0).solid * ALL_AROUND <= 0.52)
    }

    @Test
    fun `on a white wall the bowl alone is thin, never grey, and has no edge`() {
        val white = Tint(1.0, 1.0, 1.0)
        for (i in 0..1000) {
            val evening = i / 1000.0
            val look = bowlLook(evening)
            assertTrue(look.solid <= 0.7 * roomLook(evening).solid + 1e-9 || roomLook(evening).solid < 0.05, "$evening")
            val wall = white.to(look.veil, look.solid)
            val parts = (0..2).map { wall[it] }
            assertTrue(parts.max() - parts.min() >= 0.2 * look.solid, "grey at $evening: $parts")
            assertTrue(parts.min() > 0.6, "a stain at $evening: $parts")
        }
        for (i in 0 until 200) assertTrue(veilAt(i / 200.0, 0.0) - veilAt((i + 1) / 200.0, 0.0) < 0.0085)
    }

    @Test
    fun `however fast the sun goes, the room follows softly, never swings back, and comes to rest`() {
        for (frame in listOf(1 / 90.0, 1 / 60.0, 1 / 30.0, 0.1)) {
            val room = RoomEvening()
            var last = 0.0
            var speed = 0.0
            var time = 0.0
            var sun = 0.0
            while (room.now < 1.0) {
                sun = minOf(1.0, sun + 0.2)
                val now = room.tick(sun, frame)
                val next = (now - last) / frame
                assertTrue(now >= last && next <= EVENING_FALLS + 1e-9)
                if (now < 1.0) assertTrue(abs(next - speed) <= EVENING_FALLS * (1 - Math.exp(-10 * frame)) + 1e-9, "$frame: from $speed to $next")
                speed = next
                last = now
                time += frame
                assertTrue(time < 8)
            }
            assertTrue(time > 3)
            while (room.now > 0) assertTrue(room.tick(0.0, frame) <= last).also { last = room.now }
            repeat(10) { assertEquals(0.0, room.tick(0.0, frame)) }
        }
    }

    @Test
    fun `another garden puts the dusk out in the colour it has, and only then the room follows the new sun`() {
        for (frame in listOf(1 / 60.0, 0.1)) for (first in listOf(1.0, 0.88)) for (next in listOf(0.0, 0.3, 0.6)) {
            val room = RoomEvening()
            repeat(1000) { room.tick(first, frame) }
            assertEquals(1.0, room.left)
            var solid = roomLook(first).solid
            var time = 0.0
            while (room.now > 0) {
                room.tick(next, frame)
                time += frame
                assertTrue(room.now == first || room.now == 0.0, "never through the red")
                val now = roomLook(room.now).solid * room.left
                assertTrue(now <= solid && solid - now < DARKEST * 1.6 * frame / DUSK_FADES + 1e-9)
                solid = now
            }
            assertTrue(time in DUSK_FADES - 1e-6..DUSK_FADES + 2 * frame)
            assertEquals(1.0, room.left)
            repeat(1000) { room.tick(next, frame) }
            assertEquals(next, room.now)
        }
    }

    @Test
    fun `an evening that is suddenly there comes in its own colour, and never through the red`() {
        for (frame in listOf(1 / 60.0, 0.1)) {
            val room = RoomEvening()
            repeat(10) { room.tick(0.0, frame) }
            var last = 0.0
            var time = 0.0
            do {
                assertEquals(1.0, room.tick(1.0, frame))
                assertTrue(room.left >= last && room.left - last < 1.6 * frame / DUSK_FADES + 1e-9)
                last = room.left
                time += frame
            } while (last < 1)
            assertTrue(time in DUSK_FADES - 1e-6..DUSK_FADES + 2 * frame)
        }
    }

    @Test
    fun `a hand that pulls the sun back takes the dusk with it`() {
        val room = RoomEvening()
        repeat(1000) { room.tick(1.0, 1 / 60.0) }
        for (i in 60 downTo 0) {
            room.tick(i / 60.0, 1 / 60.0)
            assertEquals(1.0, room.left)
        }
        assertTrue(room.now in 0.01..0.99)
    }

    @Test
    fun `the dusk is whole in the volume, and gone at its rim`() {
        for (i in 0 until 72) for (part in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val angle = 2 * PI * i / 72
            val (right, up) = part * cos(angle) to part * sin(angle)
            val at = bowl(right, up)
            assertTrue(roomAround(at) > 0.005, "$at")
            // It really ends in that direction, and lies on the bowl rather than where the search began.
            assertTrue(roomAround(at) < 0.3, "$right $up: $at")
            if (part == 1.0) assertEquals(0.0, veilAt(right, up) + emberAt(right, up), 1e-6)
        }
        assertEquals(1.0, veilAt(0.0, 0.0))
    }

    @Test
    fun `the garden stands before the dusk, whichever way it is turned`() {
        for (turn in 0 until 360 step 5) for (x in listOf(-5.0, 0.0, 5.0)) for (z in listOf(-5.0, 0.0, 5.0)) for (y in listOf(0.0, 3.0)) {
            val at = EASEL_AT + Stand(TIPPED, turn.toDouble()).toRoom(Vec(x, y, z) * METRE_ON_TABLE)
            val away = at - BOWL_EYE
            val right = away.x / -away.z / 0.88
            val up = away.y / -away.z / 0.535
            if (hypot(right, up) > 1) continue
            assertTrue(at.z > bowl(right, up).z, "turned $turn, $x $y $z")
        }
    }

    @Test
    fun `stars and fireflies are whole, also while they drift`() {
        assertEquals(46, STARS.size)
        val nearer = Vec(0.0, 0.0, BEFORE_DUSK)
        for (it in STARS) assertTrue(roomAround(it.at + nearer) > 3 * it.size, "${it.at}")
        for (it in FIREFLIES) assertTrue(roomAround(it.at + nearer) > 3 * it.size + DRIFTS, "${it.at}")
        assertTrue(BEFORE_DUSK > DRIFTS)
    }

    @Test
    fun `the light of the windows lies on the lawn`() {
        val houses =
            LEVELS.flatMap { it.garden.things }.filter { it.kind == Kind.HOUSE } +
                listOf(false, true).flatMap { turned -> listOf(-2.0, 0.0, 2.0).flatMap { x -> listOf(-2.0, 0.0, 2.0).map { Thing("h", Kind.HOUSE, x, it, turned) } } }
        for (house in houses.filter { it.fits() }) for (it in house.windowLight()) {
            val turn = Math.toRadians(it.turn)
            val end = it.at + Vec(sin(turn), 0.0, cos(turn)) * it.deep
            assertTrue(abs(end.x) <= PLOT / 2 && abs(end.z) <= PLOT / 2, "$house: $end")
            // It goes away from the house.
            assertTrue(hypot(end.x - house.x, end.z - house.z) > hypot(it.at.x - house.x, it.at.z - house.z))
        }
        for (i in -10..10) assertEquals(0.0, windowLightAt(i / 10.0, 0.0) + windowLightAt(i / 10.0, 1.0) + windowLightAt(1.0, 0.5), 1e-9)
    }
}

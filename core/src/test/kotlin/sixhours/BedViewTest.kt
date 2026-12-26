package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BedViewTest {
    private class Seat(val level: Level, val sun: Sun, val bed: Thing) {
        val garden = level.garden
        val place = garden.placeOf(bed, sun)
        val eyes = Vec(bed.x, EYES_IN_BED, bed.z)

        /** A place in the garden as the player finds it in the room. */
        fun inRoom(v: Vec) = place.inBed().let { pose -> Stand(pose.tip, pose.turn).toRoom(v) * pose.scale + pose.at }
    }

    private val seats =
        LEVELS.flatMap { level -> level.seasons.flatMap { season -> level.garden.beds.map { Seat(level, Sun(level.place.latitude, season.dayOfYear), it) } } }

    private fun Vec.length() = sqrt(this dot this)

    @Test
    fun `the player's eyes are where the leaves are, and the soil lies on the floor`() {
        for (seat in seats) {
            assertTrue((seat.inRoom(seat.eyes) - Vec(0.0, EYE_HEIGHT, 0.0)).length() < 1e-9)
            assertEquals(0.0, seat.inRoom(Vec(seat.bed.x, 0.215, seat.bed.z)).y, 1e-9)
        }
    }

    @Test
    fun `what takes the most sun is straight ahead, or its edge is in view`() {
        for (seat in seats) {
            val longest = seat.garden.seenFrom(seat.bed, seat.sun).filter { it.thief != null }.maxByOrNull { it.length } ?: continue
            val way = seat.sun.direction((longest.from + longest.to) / 2)
            fun aside(hour: Double) = (seat.inRoom(seat.eyes + seat.sun.direction(hour)) - Vec(0.0, EYE_HEIGHT, 0.0)).let { abs(atan2(it.x, -it.z)) }
            val edge = listOf(longest.from, longest.to).minOf(::aside)
            println("${seat.level.title}, ${seat.bed.id}: %.0f degrees from the middle, %.0f from an edge".format(Math.toDegrees(aside((longest.from + longest.to) / 2)), Math.toDegrees(edge)))
            val straight = aside((longest.from + longest.to) / 2) < 1e-6
            // What stands around a bed from morning to evening has no edge in the day, but the wall itself ends somewhere.
            val thief = seat.garden[longest.thief!!]
            val (wide, deep) = if (thief.turned) thief.kind.depth to thief.kind.width else thief.kind.width to thief.kind.depth
            val corner = listOf(-1, 1).flatMap { a -> listOf(-1, 1).map { b -> Vec(thief.x + a * wide / 2, 0.0, thief.z + b * deep / 2) } }
                .minOf { at -> (seat.inRoom(at) - Vec(0.0, EYE_HEIGHT, 0.0)).let { abs(atan2(it.x, -it.z)) } }
            println("    a corner at %.0f".format(Math.toDegrees(corner)))
            assertTrue(straight || edge < EDGE_IN_VIEW + 1e-6 || corner < EDGE_IN_VIEW + 1e-6)
            if (longest.length > 0.5) assertTrue(seat.garden[longest.thief!!].shades(seat.eyes, way), "${seat.level.title}, ${seat.bed.id}")
        }
    }

    @Test
    fun `the sun goes behind the roof when the path turns blue`() {
        for (seat in seats) {
            val seen = seat.garden.seenFrom(seat.bed, seat.sun)
            assertEquals(seat.sun.dayLength, seen.sumOf { it.length }, 1e-6)
            val hours = List(200) { seat.sun.sunrise + seat.sun.dayLength * (it + 0.5) / 200 }
            val wrong = hours.count { hour -> seat.garden.isLit(seat.eyes, seat.sun.direction(hour)) != (seen.first { hour < it.to }.thief == null) }
            assertTrue(wrong <= 4, "${seat.level.title}, ${seat.bed.id}: $wrong of 200")
            // It has to tell the same story as the rules, which ask six spots on the soil.
            val lit = seen.filter { it.thief == null }.sumOf { it.length }
            val hoursOfBed = BedDay(seat.garden, seat.bed, seat.sun).hours
            println("${seat.level.title}, ${seat.bed.id}: %.1f h seen, %.1f h by the rules".format(lit, hoursOfBed))
            assertTrue(abs(lit - hoursOfBed) < 2.5, "${seat.level.title}, ${seat.bed.id}: $lit and $hoursOfBed")
        }
    }

    @Test
    fun `nothing solid is within reach, and leaves neither`() {
        for (seat in seats) for (thing in seat.garden.things) {
            if (thing.id == seat.bed.id) continue
            val near = thing.distance(seat.bed.x, seat.bed.z) * BED_LARGER
            assertTrue(near > 1.2, "${seat.level.title}, ${seat.bed.id}: the ${thing.id} is $near m away")
            if (thing.kind == Kind.TREE) assertTrue((seat.eyes - Vec(thing.x, Thing.CROWN_HEIGHT, thing.z)).length() - Thing.CROWN > 0.4)
        }
    }

    @Test
    fun `standing up brings back the very same place`() {
        val garden = LEVELS[0].garden
        val spot = garden.standingSpot(Sun(43.0, 172))
        val end = Growing(garden, spot, 30.0).grow(1.0)
        val pose = spot.standing()
        assertTrue((pose.at - end.at).length() < 1e-9)
        assertEquals(end.scale, pose.scale, 1e-9)
        assertEquals(0.0, (end.turn - pose.turn).mod(360.0).let { minOf(it, 360 - it) }, 1e-9)
    }

    @Test
    fun `the button names the bed that was asked about, or the nearest`() {
        val garden = LEVELS[1].garden
        val spot = garden.standingSpot(Sun(56.0, 172))
        for (bed in garden.beds) assertEquals(bed, garden.bedToTry(spot, bed.id))
        assertEquals(garden.beds.minBy { it.distance(spot.x, spot.z) }, garden.bedToTry(spot, null))
        assertNull(Garden(emptyList()).bedToTry(spot, null))
        assertEquals(
            listOf("See it as the tomatoes do", "See it as the lettuce does", "See it as the ferns do", "See it as the strawberries do", "See it as the sunflowers do", "See it as the mint does"),
            Crop.entries.map { it.invitation },
        )
    }

    @Test
    fun `the page never says that the bed is in the sun while its hours stand still`() {
        var skimmed = 0
        for (seat in seats) for (i in 1 until 300) {
            val hour = seat.sun.sunrise + seat.sun.dayLength * i / 300
            val way = seat.sun.direction(hour)
            val soil = seat.bed.bedPoints().count { seat.garden.isLit(it, way) }
            val only = seat.garden.onlyLeavesLit(seat.bed, seat.sun, hour)
            if (only) skimmed++
            if (seat.garden.isLit(seat.eyes, way)) assertEquals(soil < 3, only)
        }
        assertTrue(skimmed > 0)
    }
}

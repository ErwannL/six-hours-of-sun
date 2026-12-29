package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Who is heard where, and when. */
class VoicesTest {
    /** Every day of the twelve gardens. */
    private val days = LEVELS.flatMap { level -> level.seasons.map { level.place.land to Sun(level.place.latitude, it.dayOfYear) } }.distinctBy { (land, sun) -> land to sun.dayOfYear }

    private fun day(land: Land, season: Season) = days.first { it.first == land && it.second.dayOfYear == season.dayOfYear }.second

    private fun Voice.at(land: Land, season: Season, hour: Double) = loudness(land, day(land, season), hour)

    @Test
    fun `cicadas sing in the heat of a summer day and never in April or in the north`() {
        assertEquals(1.0, Voice.CICADAS.at(Land.TOULON, JUNE, 13.0), 0.01)
        assertEquals(0.0, Voice.CICADAS.at(Land.TOULON, JUNE, 6.0))
        assertTrue(Voice.CICADAS.at(Land.TOULON, SEPTEMBER, 12.0) in 0.1..0.7)
        for ((land, sun) in days) {
            val hot = land == Land.RIO || land == Land.TOULON && sun.dayOfYear in listOf(JUNE.dayOfYear, SEPTEMBER.dayOfYear)
            assertEquals(hot, Voice.CICADAS in Voice.on(land, sun), "$land on day ${sun.dayOfYear}")
        }
    }

    @Test
    fun `the evening has voices of its own wherever the sun goes down, but for a winter in Toulon`() {
        val night = setOf(Voice.CRICKETS, Voice.FROGS, Voice.SCOPS, Voice.OWL)
        for ((land, sun) in days) {
            val heard = night.filter { it.loudness(land, sun, sun.sunset) > 0.3 }
            assertEquals(land != Land.TROMSO && !(land == Land.TOULON && sun.dayOfYear == DECEMBER.dayOfYear), heard.isNotEmpty(), "$land on day ${sun.dayOfYear}")
            assertTrue(night.all { it.loudness(land, sun, 12.0) == 0.0 }, "$land at noon")
        }
    }

    @Test
    fun `birds sing at dawn and are quieter at noon`() {
        val birds = setOf(Voice.BIRDS, Voice.ROBIN, Voice.PIGEON, Voice.SPARROW, Voice.KISKADEE, Voice.MAGPIE, Voice.GULL)
        for ((land, sun) in days) {
            fun song(hour: Double) = birds.maxOf { it.loudness(land, sun, hour) }
            val dawn = song(if (sun.neverSets) 4.0 else sun.sunrise + 0.5)
            assertTrue(dawn > 0.55, "$land on day ${sun.dayOfYear}: $dawn")
            assertTrue(song(12.0) < dawn * 0.62, "$land on day ${sun.dayOfYear}: ${song(12.0)} at noon, $dawn at dawn")
        }
    }

    @Test
    fun `no two places have the same voices, and only Tromso has gulls`() {
        val songs = days.groupBy({ it.first }, { (land, sun) -> Voice.on(land, sun).toSet() - Voice.WIND - Voice.BEES })
        assertEquals(Land.entries.size, songs.values.map { it.first() }.toSet().size)
        for ((land, heard) in songs) assertEquals(land == Land.TROMSO, heard.any { Voice.GULL in it }, "$land")
    }

    @Test
    fun `few have to be loaded for one day`() {
        for ((land, sun) in days) assertTrue(Voice.on(land, sun).size in 2..6, "$land on day ${sun.dayOfYear}: ${Voice.on(land, sun)}")
        assertEquals(5, Voice.on(Land.TOULON, day(Land.TOULON, APRIL)).size)
    }

    @Test
    fun `nothing leaps when the sun is pulled`() {
        for ((land, sun) in days) for (voice in Voice.entries) {
            var last = voice.loudness(land, sun, sun.sunrise)
            var hour = sun.sunrise
            while (hour < sun.sunset) {
                hour += 0.05
                val now = voice.loudness(land, sun, hour)
                assertTrue(now in 0.0..1.0 && abs(now - last) < 0.15, "$voice in $land at $hour: $last, then $now")
                last = now
            }
            if (sun.neverSets) assertEquals(voice.loudness(land, sun, 0.0), voice.loudness(land, sun, 24.0), 1e-9, "$voice at midnight")
        }
    }

    @Test
    fun `the seasons are turned round in the south, and days without a night or without a sun are no trouble`() {
        for (latitude in -80..80 step 5) for (day in 1..365 step 14) for (hour in 0..24) {
            val sun = Sun(latitude.toDouble(), day)
            val land = Land.at(latitude.toDouble())
            for (voice in Voice.entries) assertTrue(voice.loudness(land, sun, sun.within(hour.toDouble())) in 0.0..1.0, "$voice at $latitude on day $day")
        }
        assertTrue(Voice.CRICKETS.loudness(Land.MELBOURNE, Sun(-38.0, 20), Sun(-38.0, 20).sunset) > 0.9)
        assertTrue(Voice.CRICKETS.loudness(Land.MELBOURNE, Sun(-38.0, 200), Sun(-38.0, 200).sunset) < 0.05)
    }

    @Test
    fun `birds sit in the tree, and who comes from the edge comes from another side each time`() {
        val things = LEVELS.first { level -> level.garden.things.any { it.kind == Kind.TREE } }.garden.things
        val tree = things.first { it.kind == Kind.TREE }
        assertEquals(Vec(tree.x, Kind.TREE.height, tree.z), Voice.BIRDS.spot(things, 3))
        for (turn in 0..20) {
            val (one, next) = Voice.PIGEON.spot(things, turn) to Voice.PIGEON.spot(things, turn + 1)
            assertEquals(6.0, hypot(one.x, one.z), 1e-9)
            assertTrue(hypot(one.x - next.x, one.z - next.z) > 6)
            assertTrue(Voice.GULL.spot(things, turn).y > Kind.HOUSE.height)
        }
        // Even in a garden with nothing in it.
        for (voice in Voice.entries) voice.spot(emptyList(), 0)
    }

    @Test
    fun `who sings less rests longer`() {
        assertEquals(1.0, Voice.BIRDS.rest(1.0, 0.0))
        assertEquals(6.0, Voice.BIRDS.rest(1.0, 1.0))
        assertTrue(Voice.BIRDS.rest(0.3, 0.5) > 2 * Voice.BIRDS.rest(1.0, 0.5))
    }

    @Test
    fun `the wind is heard as it is seen`() {
        for (land in Land.entries) {
            val heard = (0 until 1200).map { windHeard(Wind.of(land).strength(0.0, it / 10.0)) }
            assertTrue(heard.min() in 0.25..0.45 && heard.max() > 0.7, "$land: ${heard.min()} to ${heard.max()}")
        }
    }

    @Test
    fun `after two rounds the music steps back for one`() {
        assertEquals(1.0, musicHeard(0.0))
        assertEquals(1.0, musicHeard(79.0))
        assertEquals(0.25, musicHeard(100.0), 1e-9)
        assertEquals(1.0, musicHeard(120.0), 1e-9)
        for (i in 0..2400) assertTrue(abs(musicHeard(i / 10.0) - musicHeard(i / 10.0 + 0.1)) < 0.03)
    }
}

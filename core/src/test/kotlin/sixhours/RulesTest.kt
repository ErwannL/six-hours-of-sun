package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The two gardens with a rule of their own. */
class RulesTest {
    private val nap = LEVELS.single { it.nap != null }
    private val byEye = LEVELS.single { it.byEye }

    @Test
    fun `the rules are where the story has them, and nowhere else`() {
        assertEquals(listOf("The shed in the way", "The shortest day"), listOf(nap, byEye).map { it.title })
        assertTrue("while he sleeps after lunch" in letterOf(nap)!!.sheets.joinToString())
        assertTrue("He said he knew about the sun" in letterOf(byEye)!!.sheets.joinToString())
        assertTrue(TOUR_GARDEN.nap == null && !TOUR_GARDEN.byEye && OwnGarden().level.let { it.nap == null && !it.byEye })
        // The page says it where the brief stands.
        assertTrue(nap.nap!!.from in nap.brief && nap.nap!!.until in nap.brief && "sleeps" in nap.brief)
        assertTrue("a day in each bed" in byEye.brief)
    }

    @Test
    fun `he sleeps while the sun is up, so the shed can always be moved`() {
        val rule = nap.nap!!
        assertTrue(nap.garden[rule.thing].movable)
        for (season in nap.seasons) Sun(nap.place.latitude, season.dayOfYear).let { assertTrue(rule.hours.start > it.sunrise && rule.hours.endInclusive < it.sunset) }
        assertTrue(rule.guards("shed", 12.9) && rule.guards("shed", 15.1))
        assertFalse(rule.guards("shed", 13.0) || rule.guards("shed", 15.0) || rule.guards("tree", 10.0) || rule.guards(null, 10.0))
    }

    @Test
    fun `without the shed there is no way`() {
        val solver = Solver(nap)
        val tree = nap.garden.things.indexOfFirst { it.id == "tree" }
        // All else that is loose is the tree, and wherever it is put, that is one move.
        assertEquals(setOf("shed", "tree"), nap.garden.things.filter { it.movable }.map { it.id }.toSet())
        assertTrue(solver.steps(solver.layout(nap.garden)).filter { it.thing == tree }.none { it.missed == 0.0 })
        assertTrue(solver.plan(nap.garden).any { it.thingId == "shed" })
    }

    @Test
    fun `the eye can judge the garden without numbers`() {
        // One date, and only beds move: the shadows of the day stay the same, however often it is tried.
        assertEquals(1, byEye.seasons.size)
        assertTrue(byEye.garden.things.filter { it.movable }.all { it.kind == Kind.BED })
        // Where the tomatoes are happy no shadow comes all day, and a gap lies between that and every other place.
        val solver = Solver(byEye)
        val end = solver.plan(byEye.garden).fold(byEye.garden) { garden, hint -> garden.follow(hint) }
        val sun = Sun(byEye.place.latitude, byEye.seasons[0].dayOfYear)
        fun places(id: String): List<Double> {
            val thing = byEye.garden.things.indexOfFirst { it.id == id }
            val from = solver.layout(end)
            return solver.steps(from, thing, from.turned[thing]).map { step -> solver.garden(solver.after(from, step)).let { BedDay(it, it[id], sun).hours } }
        }
        val (right, wrong) = places("tomato").partition { it in Crop.TOMATO.hours }
        assertTrue(right.count { it > sun.dayLength - 0.5 } > right.size / 2, "$right")
        assertTrue(right.min() > 6.2 && wrong.max() < 6, "${wrong.max()} and ${right.min()}")
        // The mint takes what it gets, in a third of the garden.
        places("mint").let { all -> assertTrue(all.count { it in Crop.MINT.hours } > all.size / 3) }
    }

    @Test
    fun `both beds are in the dark all day where they are found, and whoever sits there sees by what`() {
        val sun = Sun(byEye.place.latitude, byEye.seasons[0].dayOfYear)
        for (bed in byEye.garden.beds) {
            assertEquals(0.0, BedDay(byEye.garden, bed, sun).hours)
            assertTrue(byEye.garden.seenFrom(bed, sun).none { it.thief == null })
        }
        // What was learned about one bed stays true while the other is moved.
        val solved = byEye.solvedOnce()
        for (bed in solved.beds) for (x in listOf(-4.0, 0.0, 4.0)) {
            val other = solved.beds.single { it.id != bed.id }
            assertEquals(BedDay(solved, bed, sun).hours, BedDay(solved.move(other.id, x, -3.0), bed, sun).hours)
        }
    }

    @Test
    fun `from where the player stands first, the mint can be put right, and the tomatoes only from the table`() {
        val garden = byEye.garden
        val sun = Sun(byEye.place.latitude, byEye.seasons[0].dayOfYear)
        val spot = garden.standingSpot(sun)
        fun placesInView(id: String) =
            (-20..20).flatMap { x -> (-20..20).map { z -> garden.landing(id, x / 4.0, z / 4.0) } }
                .filter { it.free && it.thing.leavesRoom(spot) }.map { it.thing }.distinct()
                .count { garden.move(id, it.x, it.z).let { next -> next.behind(spot, it) == null && BedDay(next, it, sun).hours in it.crop!!.hours } }
        assertTrue(placesInView("mint") > 100)
        // The house stands before every good place: this is why the page sends whoever sat in a wrong one to the table.
        assertEquals(0, placesInView("tomato"))
    }

    @Test
    fun `a wrong day counts once for each place, and not where the bed was found`() {
        val start = byEye.garden
        val found = start["tomato"]
        val one = start.move("tomato", 3.0, 0.0)["tomato"]
        val two = start.move("tomato", 3.5, 0.0)["tomato"]
        assertTrue(one != found && two != one)
        var count = DayCount()
        assertFalse(count.knows(found) || count.looks(found))
        count = count.passed(found, false, start)
        assertEquals(0, count.wrong)
        assertTrue(count.knows(found) && !count.knows(one) && !count.knows(start))
        count = count.passed(one, false, start).passed(one, false, start).passed(two, true, start)
        assertEquals(1, count.wrong)
        // In a place that nobody knows, the plants look as they did last.
        val three = start.move("tomato", 4.0, 1.0)["tomato"]
        assertTrue(count.looks(two) && !count.looks(one) && count.looks(three))
        assertFalse(count.lookedAt(one).looks(three))
        assertEquals(count, count.lookedAt(three))
    }

    @Test
    fun `no wrong day earns what the fewest moves did, and old stars stay`() {
        assertEquals(listOf(3, 2, 2, 1), (0..3).map { byEye.starsFor(byEye.scoreOf(DayCount(it))) })
        assertEquals(1, byEye.starsFor(byEye.scoreOf(DayCount(told = true))))
        for (moves in 1..6) assertEquals(byEye.starsFor(moves), Progress.restore("solved $moves ${byEye.title}").stars(byEye))
        val days = Progress(playing = byEye.title to 3, days = 2 to listOf("mint", "told"))
        assertEquals(days, Progress.restore(days.save()))
        for (words in listOf(emptyList(), listOf("true"))) assertEquals(1 to words, Progress.restore(Progress(days = 1 to words).save()).days)
        for (text in listOf("days", "days x true")) assertEquals(Progress(), Progress.restore(text), text)
    }

    @Test
    fun `a hint without numbers says what is wrong`() {
        val garden = byEye.garden
        val days = byEye.seasons.associateWith { season -> Sun(byEye.place.latitude, season.dayOfYear).let { sun -> garden.beds.map { it to BedDay(garden, it, sun) } } }
        val words = Hint("tomato", 0.0, 0.0, false).clueByEye(garden, days, lived = true)
        assertEquals("Look at the tomatoes. The house takes too much of their sun.", words)
        assertEquals("Spend a day with the tomatoes, and watch the house.", Hint("tomato", 0.0, 0.0, false).clueByEye(garden, days, lived = false))
        for (id in listOf("tomato", "mint")) for (lived in listOf(true, false)) assertTrue(Hint(id, 0.0, 0.0, false).clueByEye(garden, days, lived).none { it.isDigit() })
    }

    @Test
    fun `whoever takes the shed too early learns when to come back`() {
        val sun = Sun(nap.place.latitude, nap.seasons[0].dayOfYear)
        val today = nap.garden.beds.map { it to BedDay(nap.garden, it, sun) }
        val words = nap.garden["shed"].inWords(today, nap.nap!!.refusal)
        assertTrue(words.endsWith(" He is awake. The shed moves from 13:00 to 15:00."), words)
        assertTrue(words.length <= 120 && "Tap" !in words, words)
    }
}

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
        assertTrue("Play" in byEye.brief)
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
    fun `a day counts once for each garden, and not for the one that was found`() {
        val start = byEye.garden
        val one = start.move("tomato", 3.0, 0.0)
        val two = start.move("tomato", 3.5, 0.0)
        var count = DayCount()
        assertFalse(count.knows(start))
        count = count.passed(start, start)
        assertEquals(0, count.days)
        assertTrue(count.knows(start) && !count.knows(one))
        count = count.passed(one, start).passed(one, start).passed(two, start)
        assertEquals(2, count.days)
        // Undo shows a garden that is known already.
        assertTrue(count.knows(one))
        assertEquals(one, count.lookedAt(one).seen.last())
        assertEquals(count, count.lookedAt(start.move("mint", 4.0, -4.0)))
    }

    @Test
    fun `the first right day earns what the fewest moves did, and old stars stay`() {
        assertEquals(listOf(3, 2, 2, 1), (1..4).map { byEye.starsFor(byEye.scoreOf(it)) })
        for (moves in 1..6) assertEquals(byEye.starsFor(moves), Progress.restore("solved $moves ${byEye.title}").stars(byEye))
        val days = Progress(playing = byEye.title to 3, days = 2 to true)
        assertEquals(days, Progress.restore(days.save()))
        for (text in listOf("days", "days 2", "days x true", "days 2 maybe")) assertEquals(Progress(), Progress.restore(text), text)
    }

    @Test
    fun `a hint without numbers says what is wrong`() {
        val garden = byEye.garden
        val days = byEye.seasons.associateWith { season -> Sun(byEye.place.latitude, season.dayOfYear).let { sun -> garden.beds.map { it to BedDay(garden, it, sun) } } }
        val words = Hint("tomato", 0.0, 0.0, false).clueByEye(garden, days)
        assertEquals("Look at the tomatoes. The house takes too much of their sun.", words)
        for (id in listOf("tomato", "mint")) assertTrue(Hint(id, 0.0, 0.0, false).clueByEye(garden, days).none { it.isDigit() })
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

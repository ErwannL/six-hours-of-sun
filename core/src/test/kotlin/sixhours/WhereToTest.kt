package sixhours

import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WhereToTest {
    /** Reads the sentence as a player does, and says what is wrong with it. Null if it is true of a garden that has the thing there. */
    private fun lie(words: String, hint: Hint, level: Level, before: Garden): String? {
        val from = before[hint.thingId]
        val it = from.copy(x = hint.x, z = hint.z, turned = hint.turned)
        val garden = Garden(before.things.map { t -> if (t.id == it.id) it else t })
        val far = hypot(it.x - from.x, it.z - from.z)
        if ("just a step" in words && far > 1.5) return "it is $far m"
        if (("to turn" in words) != (it.turned != from.turned)) return "turn"
        if ("beside your chair" in words) return if (hypot(it.x - level.seat!!.x, it.z - level.seat!!.z) < Thing.CROWN && it.kind == Kind.TREE) null else "chair"
        if (words.startsWith("Tap ")) return if (far < 0.01) null else "it has to move too"
        if ("out in the open" in words) return if (garden.things.all { o -> o.id == it.id || o.gapTo(it) > 1.5 }) null else "not open"
        val place = words.substringAfter(": ").replace(Regex("^Put the (nearest )?\\w+ "), "")
        val name = Regex("(?:under|beside|between|behind|by|from|close to) the (?:nearest )?(\\w+)").find(place)?.groupValues?.get(1) ?: return "no landmark in <$place>"
        val named = garden.things.filter { o -> o.id != it.id && (o.crop?.label ?: o.kind.label).lowercase() == name }
        // One of them is enough, for the words say "nearest" where there are two.
        if (named.size > 1 && "nearest $name" !in place) return "which $name?"
        return named.map { mark -> lieAbout(mark, place, it, level, garden) }.let { all -> if (null in all) null else all.firstOrNull() ?: "no $name" }
    }

    private fun lieAbout(mark: Thing, place: String, it: Thing, level: Level, garden: Garden): String? {
        val apart = hypot(it.x - mark.x, it.z - mark.z)
        val dates = level.seasons.map { s -> s to Sun(level.place.latitude, s.dayOfYear) }.filter { (s, _) -> " in " !in place || s.label.endsWith(place.substringAfterLast(" in ").trimEnd('.').substringBefore(",")) }
        if (dates.isEmpty()) return "no such date"
        if ("under the tree" in place || "leaves over" in place) return if (apart < 1.5) null else "not under the tree: $apart"
        val gap = mark.gapTo(it)
        if ("close to" in place) return if (gap <= 1.6) null else "not close: $gap"
        if ("right " in place && gap > 0.6) return "not right there: $gap"
        if ("few steps" in place && gap !in 1.5..4.5) return "$gap m are no few steps"
        if ("few steps" !in place && "between" !in place && gap > 1.6) return "too far away: $gap"
        // The compass, by the sun of the place itself, and not by the words of the game.
        val (dx, dz) = it.x - mark.x to it.z - mark.z
        fun side(sun: Vec) = (dx * sun.x + dz * sun.z) / hypot(sun.x, sun.z)
        for ((_, sun) in dates) {
            val noon = sun.direction(12.0)
            val good =
                when {
                    "morning sun" in place -> dx > 0 && side(sun.direction(8.0)) > 0
                    "evening sun" in place -> dx < 0 && side(sun.direction(16.0)) > 0
                    "shady side" in place || "away from the noon" in place -> side(noon) < 0
                    "sunny side" in place || "noon sun" in place -> side(noon) > 0
                    else -> return "no side in <$place>"
                }
            if (!good) return "wrong side"
        }
        // Whatever stands between a bed and the sun has to take that sun, and at that time of the day.
        if ("between" in place) {
            val half = if ("morning" in place) 4.0..12.0 else if ("evening" in place) 12.0..20.0 else 9.0..15.0
            val takes = dates.any { (_, sun) -> sun.moments().any { (hour, ray) -> hour in half && mark.bedPoints().any { p -> it.shades(p, ray) } } }
            if (!takes) return "it takes no such sun"
        }
        if ("shady side" in place && mark.kind == Kind.HOUSE && gap < 0.6) {
            val lost = dates.sumOf { (_, sun) -> if (it.kind == Kind.BED) Thieves(garden, it, sun).lost[mark.id] ?: 0.0 else 1.0 }
            if (lost < 0.5) return "no shade there"
        }
        return null
    }

    private fun check(level: Level, garden: Garden, hint: Hint, said: MutableSet<String>) {
        val words = hint.whereTo(level, garden)
        val nap = level.nap
        said += words
        assertEquals(null, lie(words, hint, level, garden), "${level.title}: $words")
        assertTrue(Regex("\\d| m |north|south|east|west").find(words) == null, words)
        // Two lines on the page, and three where somebody guards the thing.
        assertTrue(words.length <= 90, "${words.length}: $words")
        if (nap != null) assertTrue(words.length + nap.refusal.length <= 135)
    }

    @Test
    fun `every hint of the way through each garden is true, and so are those after whatever a player did first`() {
        val random = Random(5)
        for (level in LEVELS) {
            val solver = Solver(level)
            val said = mutableSetOf<String>()
            fun follow(start: Garden) {
                var garden = start
                for (hint in solver.plan(garden)) {
                    check(level, garden, hint, said)
                    garden = garden.follow(hint)
                }
            }
            follow(level.garden)
            println("${level.title}: ${said.joinToString(" | ")}")
            val loose = level.garden.things.filter { it.movable }
            repeat(12) {
                var garden = level.garden
                repeat(1 + random.nextInt(3)) { garden = garden.move(loose.random(random).id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0)) }
                if (level.seat == null || garden.things.all(level::leavesSeat)) follow(garden)
            }
            println("   ${said.size} ways to say it. The longest: ${said.maxBy { it.length }}")
        }
    }

    @Test
    fun `it is true of every place in every garden, not only of good ones`() {
        val random = Random(9)
        var open = 0
        var all = 0
        for (level in LEVELS) for (thing in level.garden.things.filter { it.movable }) repeat(60) {
            val there = level.garden.move(thing.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))[thing.id]
            val hint = Hint(thing.id, there.x, there.z, there.turned)
            if (there == thing) return@repeat
            val said = mutableSetOf<String>()
            check(level, level.garden, hint, said)
            all++
            if ("open" in said.single() || "close to" in said.single()) open++
        }
        println("$open of $all places have no better name than close to something, or in the open")
        assertTrue(open < all * 0.3)
    }

    @Test
    fun `a thing that only has to turn is not sent anywhere`() {
        val level = LEVELS[2]
        val shed = level.garden["shed"]
        assertEquals("Tap the shed to turn it.", Hint("shed", shed.x, shed.z, !shed.turned).whereTo(level, level.garden))
        assertEquals("The shed is in a good place.", Hint("shed", shed.x, shed.z, shed.turned).whereTo(level, level.garden))
        val ferns = LEVELS[1].garden["fern"]
        assertEquals("Tap the ferns to turn them.", Hint("fern", ferns.x, ferns.z, !ferns.turned).whereTo(LEVELS[1], LEVELS[1].garden))
    }
}

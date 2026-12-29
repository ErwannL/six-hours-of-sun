package sixhours

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InsideTest {
    /** Whether the spot keeps everything it promises. Outside the garden, over a wall, it cannot. */
    private fun check(garden: Garden, sun: Sun, name: String, hour: Double = 10.0): Boolean {
        val spot = garden.standingSpot(sun, hour)
        assertTrue(maxOf(abs(spot.x), abs(spot.z)) <= PLOT / 2 + 1.5, "$name: too far out at $spot")
        assertEquals(1.0, hypot(spot.lookX, spot.lookZ), 1e-9)
        garden.things.forEach {
            assertTrue(it.distance(spot.x, spot.z) >= ELBOW_ROOM, "$name: inside or against the ${it.id} at $spot")
        }
        val aim = garden.beds.map { spot.around(Vec(it.x, 0.0, it.z)) }
        assertTrue(aim.isEmpty() || aim.any { abs(it.x) < 1e-9 && it.z < 0 }, "$name: a bed is straight ahead")
        signsHideNothing(garden, spot, sun.direction(hour), name)
        if (maxOf(abs(spot.x), abs(spot.z)) > PLOT / 2 + 1.4) return false
        val far = aim.filter { abs(it.x) < 1e-9 }.maxOfOrNull { -it.z } ?: return true
        assertTrue(far in VIEW_OF_BED, "$name: $far m from the bed")
        for (wall in garden.things.filter { it.kind != Kind.BED && it.kind != Kind.TREE }) {
            assertTrue(wall.distance(spot.x, spot.z) >= CLEAR_AROUND, "$name: the ${wall.id} is in the player's back")
            // Measured another way than the spot was found: point by point along the wall.
            for (i in -20..20) for (side in listOf(-1, 1)) {
                val u = i / 20.0
                for (p in listOf(Vec(wall.x + u * wall.halfX, 0.0, wall.z + side * wall.halfZ), Vec(wall.x + side * wall.halfX, 0.0, wall.z + u * wall.halfZ))) {
                    val at = spot.around(p)
                    if (at.z < 0 && abs(at.x) < -at.z * 0.8) assertTrue(hypot(at.x, at.z) > CLEAR_AHEAD - 0.1, "$name: the ${wall.id} fills the view")
                }
            }
        }
        return true
    }

    /** Neither the page with the hour nor any sign covers a bed, except where there is no room for more. */
    private fun signsHideNothing(garden: Garden, spot: Spot, light: Vec, name: String) {
        val control = garden.controlLook(spot)
        val signs = garden.signPlaces(spot, control)
        assertEquals(garden.beds.map { it.id }.toSet(), signs.keys)
        for (at in signs.values) {
            val side = atan2(at.x, -at.z)
            val far = hypot(at.x, at.z)
            val up = atan2(at.y - EYE_HEIGHT, far)
            val sign = Patch(side - SIGN_HALF_WIDE, side + SIGN_HALF_WIDE, up - SIGN_HALF_HIGH, up + SIGN_HALF_HIGH)
            assertTrue(garden.beds.none { spot.patchOf(it).overlaps(sign) }, "$name: a sign hides a bed from $spot")
        }
    }

    private fun Level.sun() = Sun(place.latitude, seasons[0].dayOfYear)

    @Test
    fun `there is a free place for every sign of the first look`() {
        LEVELS.forEach { level ->
            val spot = level.arrival(level.garden, level.sun(), 10.0)
            val control = level.garden.controlLook(spot)
            level.garden.signPlaces(spot, control).forEach { (bed, at) ->
                val up = atan2(at.y - EYE_HEIGHT, hypot(at.x, at.z))
                // Above its own plants it may hang before the sky, but never over a roof.
                assertTrue(up < 0.16, "${level.title}: the sign of $bed hangs in the sky")
            }
        }
    }

    @Test
    fun `every garden opens with a view`() {
        LEVELS.forEach { level ->
            assertTrue(check(level.garden, level.sun(), level.title), "${level.title}: only from outside")
            println("${level.title}: ${level.arrival(level.garden, level.sun())}")
        }
    }

    @Test
    fun `the player has room and a view wherever the things were put`() {
        var good = 0
        var all = 0
        LEVELS.forEach { level ->
            val random = Random(7)
            repeat(40) { n ->
                var garden = level.garden
                repeat(4) {
                    garden.things.filter { it.movable }.forEach {
                        garden = garden.move(it.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                        if (random.nextBoolean()) garden = garden.turn(it.id)
                    }
                }
                if (check(garden, level.sun(), "${level.title}, garden $n", listOf(6.0, 10.0, 17.0)[n % 3])) good++
                all++
            }
        }
        println("a full view in $good of $all")
        assertTrue(good > all * 0.95, "a full view in only $good of $all")
    }

    @Test
    fun `a garden of one's own without beds has a view too`() {
        val sun = Sun(43.1, 172)
        check(Garden(emptyList()), sun, "nothing at all")
        check(Garden(OWN_START.things.filter { it.kind != Kind.BED }), sun, "no beds")
        check(OWN_START, Sun(80.0, 355), "the polar night")
        check(Garden(listOf(Thing("shed", Kind.SHED, 0.0, 0.0))), sun, "a shed in the middle")
    }

    @Test
    fun `the whole page with the way back is in view on arrival, and hides neither a bed nor the sun`() {
        var highest = -90.0
        LEVELS.forEachIndexed { i, level -> for (season in level.seasons) for (half in 18..36) {
            val hour = half / 2.0
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.arrival(level.garden, sun, hour)
            val control = level.garden.controlLook(spot)
            val name = "garden ${i + 1}, ${season.label}, at $hour: ${control.toList().map(Math::toDegrees)}"
            highest = maxOf(highest, Math.toDegrees(control.second))
            for (ahead in listOf(0.0, 0.1, HEAD_AHEAD)) {
                val page = controlPatch(control, ahead)
                // Each eye is 3 cm beside the middle of the head, and that is 3 degrees at most.
                for (eye in listOf(-0.032, 0.032)) for (u in listOf(-1, 1)) for (v in listOf(-1, 1)) {
                    // Worked out another way than the page was placed: corner by corner, as it is drawn.
                    val (side, up) = control
                    val lies = CONTROL_AWAY * cos(up) - v * CONTROL_HALF_HIGH * sin(up)
                    val x = lies * sin(side) + u * CONTROL_HALF_WIDE * cos(side) - eye
                    val z = lies * cos(side) - u * CONTROL_HALF_WIDE * sin(side) + HEAD_AHEAD - ahead
                    assertTrue(Math.toDegrees(abs(atan2(x, z))) < 39.6, "$name is cut for an eye $eye beside, $ahead ahead")
                    // The picture of the emulator is a square: whoever looks level has to see its last button too.
                    val y = CONTROL_AWAY * sin(up) + v * CONTROL_HALF_HIGH * cos(up)
                    assertTrue(Math.toDegrees(abs(atan2(y, z))) < 38.0, "$name is cut below, $ahead ahead: ${Math.toDegrees(atan2(y, z))}")
                }
                assertTrue(maxOf(abs(page.left), abs(page.right)) <= Math.toRadians(38.0), "$name is cut")
                assertTrue(page.low > Math.toRadians(-52.0), "$name is too low")
                // Whoever looks ahead has it out of the way: below, and at the side.
                assertTrue(page.high < Math.toRadians(-5.0), "$name is too high")
                val eyes = spot.copy(x = spot.x + spot.lookX * ahead, z = spot.z + spot.lookZ * ahead)
                assertTrue(level.garden.beds.none { eyes.patchOf(it).overlaps(page) }, "$name hides a bed")
                val light = spot.around(sun.direction(hour) + Vec(spot.x, 0.0, spot.z))
                val (x, y) = atan2(light.x, -light.z) to asin(light.y)
                assertTrue(x !in page.left..page.right || y !in page.low..page.high, "$name hides the sun")
            }
            assertTrue(abs(control.first) > Math.toRadians(17.5), "$name stands in the middle of the view")
            assertTrue(controlAt(control).y in 0.9..1.42, "$name is not as high as the waist")
            // Within an arm's length.
            val at = controlAt(control) + Vec(0.0, -EYE_HEIGHT, HEAD_AHEAD)
            assertEquals(CONTROL_AWAY, sqrt(at dot at), 1e-9)
        } }
        println("the highest page is seen at $highest degrees")
    }

    @Test
    fun `the page is a slim strip, and leaves most of what lies before the player free`() {
        // The page of before took 16.5 by 21 degrees, a sixth of what the emulator shows.
        val (wide, high) = listOf(CONTROL_HALF_WIDE, CONTROL_HALF_HIGH).map { Math.toDegrees(2 * atan2(it, CONTROL_AWAY)) }
        assertTrue(wide < 9.5 && high < 18, "$wide by $high degrees")
    }

    @Test
    fun `no sign is cut by the edge of the first look`() {
        for (level in LEVELS) for (season in level.seasons) for (hour in 9..18) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.arrival(level.garden, sun, hour.toDouble())
            for ((bed, at) in level.garden.signPlaces(spot, level.garden.controlLook(spot), level.garden.propsAround(spot, sun))) {
                val side = abs(Math.toDegrees(atan2(at.x, -at.z)))
                val half = Math.toDegrees(SIGN_HALF_WIDE)
                assertTrue(side + half <= IN_VIEW + 1e-6 || side - half >= IN_VIEW - 1e-6, "${level.title} at $hour: the sign of $bed at $side degrees")
            }
        }
    }

    @Test
    fun `the page of the tour does not hide its words`() {
        val garden = (TOUR.last { it.act is TourAct.Open }.act as TourAct.Open).garden
        val sun = LEVELS[0].sun()
        for (hour in listOf(9.0, 9.5, 10.0)) {
            val control = garden.controlLook(garden.standingSpot(sun, hour))
            for (ahead in listOf(0.0, HEAD_AHEAD))
                assertTrue(!lines(control).let { corners -> controlPatch(control, ahead).overlaps(seen(corners, ahead)) }, "at $hour: $control")
            assertTrue(inSquare(lines(control)), "at $hour the words are cut")
            // Below the plants of the bed, on its boards at most.
            val spot = garden.standingSpot(sun, hour)
            for (bed in garden.beds) assertTrue(seen(lines(control), HEAD_AHEAD).high < spot.patchOf(bed).let { (it.low + it.high) / 2 }, "at $hour the words hide the ${bed.id}")
        }
        for (step in TOUR_INSIDE) assertTrue(TOUR[step].caption.length <= WORDS_LETTERS, TOUR[step].caption)
    }

    private fun lines(control: Pair<Double, Double>): List<Vec> {
        val at = wordsPlace(control)
        val back = Math.toRadians(tippedTo(at, Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)))
        val high = WORDS_WIDE * 0.1 / 2
        return listOf(-1, 1).flatMap { u -> listOf(-1, 1).map { v -> at + Vec(u * WORDS_WIDE / 2, v * high * cos(back), v * high * sin(back)) } }
    }

    private fun seen(corners: List<Vec>, ahead: Double): Patch {
        val sides = corners.map { atan2(it.x, -it.z - ahead) }
        val ups = corners.map { atan2(it.y - EYE_HEIGHT, hypot(it.x, it.z + ahead)) }
        return Patch(sides.min(), sides.max(), ups.min(), ups.max())
    }

    /** A plate as wide as it is seen, before the player, point by point against everything that is drawn there. */
    private fun covered(garden: Garden, spot: Spot, props: List<PropAt>, at: Vec, ahead: Double): Boolean {
        val eye = Vec(spot.x + spot.lookX * ahead, EYE_HEIGHT, spot.z + spot.lookZ * ahead)
        val side = atan2(at.x, -at.z)
        val far = hypot(at.x, at.z)
        return (-4..4).any { u -> (-2..2).any { v ->
            val turned = side + u / 4.0 * SIGN_HALF_WIDE
            val p = Vec(sin(turned) * far, at.y + v / 2.0 * SIGN_HALF_HIGH * far, -cos(turned) * far)
            val way = Vec(spot.x, 0.0, spot.z) + spot.toGarden(p) - eye
            // In small steps along the look, unlike the code, which cuts lines with boxes.
            (1..200).any { i ->
                val q = eye + way * (i / 200.0)
                garden.things.any { t ->
                    when (t.kind) {
                        Kind.BED -> false
                        Kind.TREE -> t.distance(q.x, q.z) < 0.1 && q.y < Thing.CROWN_HEIGHT ||
                            hypot(hypot(q.x - t.x, q.z - t.z), q.y - Thing.CROWN_HEIGHT) < Thing.CROWN
                        else -> t.distance(q.x, q.z) == 0.0 && q.y < t.kind.height
                    }
                } || props.any { it.distance(q.x, q.z) == 0.0 && q.y < it.prop.height }
            }
        } }
    }

    @Test
    fun `the sign of a bed behind the house hangs low before what hides it, on the way there`() {
        var hidden = 0
        for ((i, level) in LEVELS.withIndex()) for (hour in 9..18) {
            val sun = level.sun()
            val spot = level.arrival(level.garden, sun, hour.toDouble())
            val signs = level.garden.signPlaces(spot, level.garden.controlLook(spot), level.garden.propsAround(spot, sun))
            for (bed in level.garden.beds) {
                if (level.garden.behind(spot, bed) == null) continue
                hidden++
                val at = signs.getValue(bed.id)
                val (side, up) = atan2(at.x, -at.z) to Math.toDegrees(atan2(at.y - EYE_HEIGHT, hypot(at.x, at.z)))
                val to = spot.patchOf(bed)
                assertTrue(up in -16.0..4.0, "garden ${i + 1} at $hour: the sign of ${bed.id} is $up degrees up")
                assertTrue(abs(side - (to.left + to.right) / 2) < 0.6, "garden ${i + 1} at $hour: the sign of ${bed.id} hangs somewhere else")
            }
        }
        assertTrue(hidden > 0)
    }

    @Test
    fun `no sign stands behind anything, at any hour`() {
        var beside = 0
        var all = 0
        LEVELS.forEachIndexed { i, level -> for (hour in 9..18) {
            val sun = level.sun()
            val spot = level.arrival(level.garden, sun, hour.toDouble())
            val props = level.garden.propsAround(spot, sun)
            val control = level.garden.controlLook(spot)
            level.garden.signPlaces(spot, control, props).forEach { (bed, at) ->
                for (ahead in listOf(0.0, HEAD_AHEAD))
                    assertTrue(!covered(level.garden, spot, props, at, ahead), "garden ${i + 1} at $hour: the sign of $bed at $at is hidden")
                val own = spot.patchOf(level.garden[bed])
                val side = atan2(at.x, -at.z)
                if (minOf(abs(side - own.left), abs(side - own.right)) < SIGN_HALF_WIDE + 0.04) beside++
                all++
            }
        } }
        println("$beside of $all signs stand beside their bed")
        assertTrue(beside > all * 0.6, "$beside of $all")
    }

    @Test
    fun `nor when beds were moved, to the bench or behind the tree`() {
        var good = 0
        var all = 0
        var byBench = 0
        LEVELS.forEach { level ->
            val sun = level.sun()
            val spot = level.arrival(level.garden, sun)
            // They stay where they were put on arrival.
            val props = level.garden.propsAround(spot, sun)
            val control = level.garden.controlLook(spot)
            val bench = props.firstOrNull { it.prop == Prop.BENCH }
            val random = Random(11)
            for (bed in level.garden.beds.filter { it.movable }) repeat(30) { n ->
                val (x, z) = if (n < 6 && bench != null) bench.x + (n - 2.5) * 0.4 to bench.z + (n - 2.5) * 0.4 else random.nextDouble(-5.0, 5.0) to random.nextDouble(-5.0, 5.0)
                val garden = level.garden.move(bed.id, x, z)
                if (garden == level.garden || !garden[bed.id].leavesRoom(spot)) return@repeat
                if (n < 6) byBench++
                all++
                val signs = garden.signPlaces(spot, control, props)
                if (signs.values.none { at -> listOf(0.0, HEAD_AHEAD).any { covered(garden, spot, props, at, it) } }) good++
            }
        }
        println("signs in sight in $good of $all, $byBench by the bench")
        assertTrue(byBench > 20)
        assertTrue(good == all, "$good of $all")
    }

    @Test
    fun `words lead to a sun that is out of sight`() {
        val spot = Spot(1.0, 2.0, 0.0, -1.0)
        assertEquals(null, spot.wayToSun(Vec(0.0, 0.2, -1.0).unit()))
        assertEquals("The sun is on your right", spot.wayToSun(Vec(1.0, 0.5, 0.0).unit()))
        assertEquals("The sun is on your left", spot.wayToSun(Vec(-1.0, 0.5, 0.1).unit()))
        assertEquals("Sun behind you, on the left", spot.wayToSun(Vec(-1.0, 0.5, 1.0).unit()))
        assertEquals("The sun is right behind you", spot.wayToSun(Vec(0.1, 0.5, 1.0).unit()))
        assertEquals("The sun is below the horizon", spot.wayToSun(Vec(0.0, -0.1, 1.0).unit()))
        assertEquals("The sun is right behind you", spot.wayToSun(Vec(0.0, -1e-16, 1.0).unit()))
    }

    @Test
    fun `turning the garden keeps heights and lengths`() {
        val spot = Spot(1.0, -2.0, 0.6, 0.8)
        val p = spot.around(Vec(1.6, 0.5, -1.2))
        assertEquals(0.0, p.x, 1e-9)
        assertEquals(0.5, p.y, 1e-9)
        assertEquals(-1.0, p.z, 1e-9)
        val back = spot.toGarden(p)
        assertEquals(0.6, back.x, 1e-9)
        assertEquals(0.8, back.z, 1e-9)
    }

    @Test
    fun `a pinch from the middle of the day can bring the sun to both ends`() {
        LEVELS.forEach { level ->
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            for (end in listOf(sun.sunrise + 0.2, sun.sunset - 0.2)) {
                var hour = 12.0
                var hand = sun.direction(hour)
                repeat(400) {
                    // The hand draws towards the place where the sun should go, a few centimetres at a time.
                    hand = (hand + (sun.direction(end) - hand).let { if (it dot it < 1e-9) it else it.unit() * 0.03 }).unit()
                    hour = sun.follow(hand, hour, Vec(0.0, 0.0, 0.0))
                }
                assertEquals(end, hour, 0.3, level.title)
            }
        }
    }

    /** The hours the sun passes from [hour] while a head turned by [turn] pulls it to the right, or to the left. */
    private fun pulled(level: Level, day: Int, hour: Double, turn: Double, x: Double, y: Double = 0.0): List<Double> {
        val sun = Sun(level.place.latitude, day)
        val spot = level.arrival(level.garden, sun)
        val head = Head(Vec(0.0, EYE_HEIGHT, 0.0), turn)
        var now = hour
        return List(400) {
            now = sun.push(now, spot.toGarden(head.toStage(Vec(x * 0.03, y * 0.03, 0.0))), spot.toGarden(head.toStage(Vec(0.0, 0.0, -1.0))), Vec(spot.lookX, 0.0, spot.lookZ))
            now
        }
    }

    @Test
    fun `whoever keeps pulling the sun to one side gets to that end of the day`() {
        for (level in LEVELS) for (season in level.seasons) for (turn in listOf(0.0, -1.0, 1.0, -20.0, 20.0, -45.0, -90.0, 90.0, 180.0)) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            if (sun.neverSets) continue
            val ends = listOf(1.0, -1.0).map { pulled(level, season.dayOfYear, 12.0, turn, it).last() }.sorted()
            assertEquals(sun.sunrise, ends[0], 0.25, "${level.title}, head turned by $turn")
            assertEquals(sun.sunset, ends[1], 0.25, "${level.title}, head turned by $turn")
            // It does not change its mind on the way.
            for (x in listOf(1.0, -1.0)) {
                val way = listOf(sun.sunrise + 1, 10.0, 12.0, 14.0, sun.sunset - 1).map { pulled(level, season.dayOfYear, it, turn, x)[4] - it }
                assertTrue(way.all { it > 0 } || way.all { it < 0 }, "${level.title}, head turned by $turn: $way")
            }
        }
    }

    @Test
    fun `the midnight sun goes all the way round`() {
        val level = LEVELS.first { Sun(it.place.latitude, it.seasons[0].dayOfYear).neverSets }
        for (turn in listOf(0.0, -45.0, -90.0, 90.0, 180.0)) for (side in listOf(1.0, -1.0)) {
            val end = pulled(level, level.seasons[0].dayOfYear, 10.0, turn, side).last()
            assertTrue((end - 10) * side > 24, "head turned by $turn, pulled to $side: $end")
        }
    }

    @Test
    fun `the sun stays under the hand of whoever looks at it`() {
        for (latitude in listOf(-37.8, 43.1, 55.95, 69.6)) {
            val sun = Sun(latitude, 80)
            for (hour in listOf(8.0, 10.0, 14.0, 16.0)) {
                val from = sun.direction(hour)
                val there = sun.push(hour, sun.direction(hour + 0.5) - from, from)
                assertEquals(hour + 0.5, there, 0.07, "$latitude at $hour")
            }
        }
    }

    @Test
    fun `the sky is blue at noon and warm towards the rising sun`() {
        val noon = skyColour(Vec(0.0, 0.8, -0.6), Vec(0.0, 0.9, 0.436))
        assertTrue(noon.b > noon.r * 1.5, "$noon")
        // Beside the sun, not at it: there it is nearly white.
        val dawn = skyColour(Vec(1.0, 0.05, 0.6).unit(), Vec(1.0, 0.0, 0.0))
        assertTrue(dawn.r > dawn.b * 1.5, "$dawn")
        for (i in -20..20) for (j in 0..20) {
            val c = skyColour(Vec(i / 10.0, j / 10.0, 1.0).unit(), Vec(0.0, 0.2, 0.98).unit())
            assertTrue(listOf(c.r, c.g, c.b).all { it in 0.0..1.0 && !it.isNaN() }, "$c")
        }
        assertTrue(abs(daylight(Vec(0.0, 0.0, 1.0))) < 1e-9)
    }
}

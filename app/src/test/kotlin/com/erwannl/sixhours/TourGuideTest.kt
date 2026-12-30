package com.erwannl.sixhours

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import sixhours.Crop
import sixhours.Ghost
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Level
import sixhours.TOUR
import sixhours.TOUR_INSIDE
import sixhours.TourAct

class TourGuideTest {
    /** Everything of the game that a player would notice. */
    private fun Game.all() =
        listOf(
            saved(), progress(), levelIndex, own, garden, moves, canUndo, hint, hour, season, tableTurn,
            solved, placing, holding, reading, answering, letter, soundOn, LEVELS.indices.map { listOf(stars(it), best(it), unlocked(it)) },
        )

    /** A table without a scene: only the game is real. */
    private class Table(val game: Game) : TourTable {
        var steppedIn = 0
        private var held: String? = null
        var sun = false
        val solvedIn = mutableSetOf<Int>()
        override val built
            get() = game.levelIndex

        override var opening by mutableStateOf(false)

        override val letterOpen
            get() = game.reading

        override suspend fun fetch(level: Level) {}

        override suspend fun loadHand() {}

        /** Whether the hand is seen now, and with what. */
        var hand: Ghost? = null

        override fun show(hand: Ghost?, act: TourAct) {
            this.hand = hand
        }

        override fun closeHand() {
            hand = null
        }

        override fun takeSun() {
            if (sun) return
            assertTrue(held == null)
            game.grab(placing = false)
            sun = true
        }

        override fun take(id: String) {
            game.grab(placing = true)
            held = id
        }

        override fun ask(id: String) {
            game.garden[id]
        }

        override fun carry(id: String, x: Double, z: Double) {
            assertEquals(held, id)
            game.move(id, x, z)
        }

        override fun letGo() {
            if (held == null && !sun) return
            game.release()
            if (game.solved) solvedIn += game.levelIndex
            held = null
            sun = false
        }

        override fun stepInside(): Boolean {
            steppedIn++
            return false
        }
    }

    /** A full-size garden without a scene: whatever is asked for comes [late] seconds later. */
    private class Around(val game: Game, val late: Double = 1.0) : TourGarden {
        val did = mutableListOf<String>()
        private var change: (() -> Unit)? = null
        private var left = 0.0
        private var bed: String? = null
        private var day = 0.0
        override var atDawn = false
        var morning = -1.0
        var handSeen = 0

        override val seated
            get() = change == null && bed != null

        override val standing
            get() = change == null && bed == null && !atDawn

        override val dayGoes
            get() = day > 0

        private fun later(what: String, then: () -> Unit) {
            assertNull(change, "$what comes too early")
            did += what
            left = late
            change = then
        }

        override fun sitDown(id: String) = later("sits in $id") {
            bed = id
            day = DAY_OF_A_BED
        }

        override fun standUp() = later("stands") { bed = null }

        override fun toDawn() = later("dawn") { atDawn = true }

        override fun showMorning(seconds: Double) {
            assertTrue(atDawn && seconds >= morning)
            morning = seconds
        }

        override fun show(hand: Ghost?, act: TourAct) {
            if (hand?.holds == true) handSeen++
        }

        override fun leave() {
            did += "leaves"
        }

        fun frame() {
            day -= 0.05
            left -= 0.05
            if (left <= 0) change?.let {
                change = null
                it()
            }
        }
    }

    /** Runs [block] with twenty frames a second, for at most [seconds] of them. Says how long it took. */
    private fun film(seconds: Double = 200.0, eachFrame: () -> Unit = {}, block: suspend () -> Unit): Double {
        var frames = 0
        runBlocking {
            val clock = BroadcastFrameClock()
            val job = launch(clock) { block() }
            yield()
            while (job.isActive && frames < seconds * 20) {
                Snapshot.sendApplyNotifications()
                frames++
                if (clock.hasAwaiters) clock.sendFrame(frames * 50_000_000L)
                yield()
                eachFrame()
            }
            job.cancelAndJoin()
        }
        return frames / 20.0
    }

    private fun TourGuide.playAll(table: Table, seconds: Double = 200.0, eachFrame: () -> Unit = {}): Double =
        film(seconds, eachFrame) {
            try {
                playOnTable(table)
            } finally {
                table.letGo()
            }
        }

    /** Players in different places: at the very start, in the middle of a garden, and in a garden of their own. */
    private fun players(): List<Game> {
        fun Game.drag(id: String, x: Double, z: Double) {
            grab(placing = true)
            move(id, x, z)
            release()
        }
        val fresh = Game().apply { resume(null) }
        val busy = Game().apply {
            resume(null)
            drag("tomato", 3.0, -1.5)
            open(3)
            drag("tomato", 3.0, 2.0)
            turn("fern")
            runBlocking { hint() }
            showHour(15.2)
            turnTableTo(tableTurn + 90f)
            turnTableTo(tableTurn + 90f)
        }
        val solved = Game().apply {
            resume(null)
            drag("tomato", 3.0, -1.5)
            showHour(8.0)
        }
        val gardener = Game().apply {
            openOwn()
            setLatitude(-33.9)
            setDay(100)
            add(Kind.BED, Crop.FERN)
            remove("tree")
            showHour(13.0)
        }
        // The first letter lies open on the page of the first one, and that of the fourth garden of the last.
        val reader = Game().apply { open(3) }
        assertTrue(fresh.reading && reader.reading && !gardener.reading)
        return listOf(fresh, busy, solved, gardener, reader)
    }

    @Test
    fun `the whole tour solves its garden, and the player's game is as it was`() {
        for (game in players()) {
            val before = game.all()
            val tour = TourGuide(game)
            val table = Table(game)
            tour.start()
            assertTrue(tour.on && game.touring)
            var hour = game.hour
            var drawn = false
            val took = tour.playAll(table) {
                // Whatever is written down in the meantime is the player's.
                assertEquals(before.take(2), listOf(game.saved(), game.progress()))
                if (drawn && table.sun) assertTrue(abs(game.hour - hour) < 0.3, "the sun jumps")
                hour = game.hour
                drawn = table.sun
            }
            assertFalse(tour.on)
            assertEquals(1, table.steppedIn)
            assertTrue(0 in table.solvedIn)
            val onTable = TOUR.filterIndexed { i, _ -> i !in TOUR_INSIDE && i != TOUR_INSIDE.first - 1 }.sumOf { it.seconds }
            assertEquals(onTable, took, 4.0)
            tour.tidyUp()
            assertFalse(game.touring)
            assertEquals(before, game.all())
        }
    }

    @Test
    fun `it begins with the letter, which goes when the sun is taken, and no other garden brings one`() {
        for (game in players()) {
            val tour = TourGuide(game)
            val table = Table(game)
            tour.start()
            var before = 0
            var after = 0
            tour.playAll(table) {
                if (!tour.on) return@playAll
                if (game.reading) before++
                if (game.reading) assertTrue(game.levelIndex == 0 && !table.sun) else after++
            }
            assertTrue(before / 20.0 in 8.0..10.5, "read for ${before / 20.0} s")
            assertTrue(after > 500)
            tour.tidyUp()
        }
    }

    @Test
    fun `stopped at any moment, it leaves nothing behind`() {
        for (game in players()) for (second in 0..58 step 2) {
            val before = game.all()
            val tour = TourGuide(game)
            tour.start()
            tour.playAll(Table(game), second.toDouble())
            tour.stop()
            assertNull(tour.caption)
            tour.tidyUp()
            assertEquals(before, game.all(), "stopped after $second s")
        }
    }

    @Test
    fun `the player's undo still works after the tour`() {
        val game = players()[1]
        val tour = TourGuide(game)
        tour.start()
        tour.playAll(Table(game), 25.0)
        tour.tidyUp()
        game.undo()
        game.undo()
        assertEquals(LEVELS[3].garden, game.garden)
        assertEquals(0, game.moves)
    }

    @Test
    fun `inside, it sits down for a day, stands up, sees his morning and goes back to the table for the end`() {
        val game = Game()
        val tour = TourGuide(game)
        val table = object : TourTable by Table(game) {
            override var opening by mutableStateOf(false)

            override fun stepInside(): Boolean {
                opening = true
                tour.steppingInside()
                return true
            }
        }
        tour.start()
        // The table waits until it is taken away.
        film(80.0) { tour.playOnTable(table) }
        assertTrue(tour.on && tour.entering && !tour.calledOff)
        assertEquals(LEVELS[0].garden, game.garden)
        val garden = Around(game)
        val took = film(eachFrame = garden::frame) { tour.playInside(garden) }
        assertEquals(listOf("sits in tomato", "stands", "dawn", "leaves"), garden.did)
        assertEquals(TOUR.slice(TOUR_INSIDE).sumOf { it.seconds }, took, 5.0)
        assertTrue(garden.handSeen > 40)
        assertTrue(garden.morning > 8.5)
        assertTrue(tour.on && !tour.entering)
        val last = film { tour.playOnTable(table) }
        assertEquals(TOUR.last().seconds, last, 1.0)
        assertFalse(tour.on)
    }

    @Test
    fun `whoever leaves the full-size garden by another way has ended the tour`() {
        val game = Game()
        val tour = TourGuide(game)
        val table = object : TourTable by Table(game) {
            override val opening = true

            override fun stepInside(): Boolean {
                tour.steppingInside()
                return true
            }
        }
        tour.start()
        film(80.0) { tour.playOnTable(table) }
        film(1.0) { tour.playInside(Around(game)) }
        assertTrue(tour.on)
        film(5.0) { tour.playOnTable(table) }
        assertFalse(tour.on)
    }

    @Test
    fun `a stage that opens for a tour that is over is called off`() {
        val tour = TourGuide(Game())
        tour.start()
        tour.steppingInside()
        tour.stop()
        assertTrue(tour.calledOff)
        // The player's own way in is not.
        tour.steppingInside()
        assertFalse(tour.calledOff)
    }

    @Test
    fun `what comes late inside is waited for, and nothing is left out`() {
        val game = Game()
        val tour = TourGuide(game).inside(game)
        val garden = Around(game, late = 20.0)
        val took = film(eachFrame = garden::frame) { tour.playInside(garden) }
        assertEquals(listOf("sits in tomato", "stands", "dawn", "leaves"), garden.did)
        assertTrue(took > TOUR.slice(TOUR_INSIDE).sumOf { it.seconds } + 50)
        assertTrue(garden.morning > 8.5)
    }

    @Test
    fun `stopped at any moment inside, it does nothing more but leave`() {
        val before = Game().all()
        for (second in 0..36) {
            val game = Game()
            val tour = TourGuide(game).inside(game)
            val garden = Around(game)
            film(second.toDouble(), garden::frame) { tour.playInside(garden) }
            tour.stop()
            val did = garden.did.toList()
            film(3.0, garden::frame) { tour.playInside(garden) }
            assertEquals(did + "leaves", garden.did, "stopped after $second s")
            assertNull(tour.caption)
            tour.tidyUp()
            assertEquals(before, game.all())
        }
    }

    /** Played on the table until it stands in the full-size garden. */
    private fun TourGuide.inside(game: Game) = apply {
        val table = object : TourTable by Table(game) {
            override val opening = true

            override fun stepInside(): Boolean {
                steppingInside()
                return true
            }
        }
        start()
        film(80.0) { playOnTable(table) }
        assertTrue(on && entering)
    }

    @Test
    fun `slow models make the table wait too`() {
        val game = Game()
        val real = Table(game)
        var built = 0
        var waits = 0
        val table = object : TourTable by real {
            override val built
                get() = built
        }
        val tour = TourGuide(game)
        tour.start()
        val took = film(300.0, eachFrame = {
            if (game.levelIndex != built && ++waits % 400 == 0) built = game.levelIndex
            // Nothing of the next garden is done before it stands there.
            if (game.levelIndex != built) assertNull(real.hand)
        }) { tour.playOnTable(table) }
        assertTrue(took > 90, "$took")
        assertEquals(1, real.steppedIn)
    }

    @Test
    fun `the app may be opened again while the tour carries a bed`() {
        // The tour carries the tomatoes, and this garden has none.
        val game = Game().apply {
            openOwn()
            remove("tomato")
        }
        val before = game.all()
        val tour = TourGuide(game)
        val real = Table(game)
        var carried = 0
        val table = object : TourTable by real {
            override fun carry(id: String, x: Double, z: Double) {
                // Fails if it is not there, as the real table does.
                game.garden[id]
                real.carry(id, x, z)
                // As LaunchActivity does it, between two frames.
                if (++carried == 10) tour.tidyUp()
            }
        }
        tour.start()
        film(60.0) { tour.playOnTable(table) }
        assertEquals(10, carried)
        assertEquals(before, game.all())
    }

    @Test
    fun `the table only goes for a garden that is still wanted`() {
        try {
            Visit.inside = true
            assertTrue(Visit.arrive() && Visit.arrived)
            // The app was opened again just before the garden could be seen: whoever opens it gets the table.
            Visit.inside = false
            Visit.arrived = false
            assertFalse(Visit.arrive() || Visit.arrived)
        } finally {
            Visit.inside = false
            Visit.arrived = false
        }
    }

    @Test
    fun `the touch that ends the tour does nothing else`() {
        val tour = TourGuide(Game())
        val touch = TourTouch(tour)
        assertFalse(touch.drags() || touch.taps())
        tour.start()
        assertTrue(touch.drags())
        assertFalse(tour.on)
        assertTrue(touch.taps())
    }

    @Test
    fun `a press ends the tour before it is a tap or a drag, and neither does anything else`() {
        var now = 1000L
        val tour = TourGuide(Game())
        val touch = TourTouch(tour) { now }
        for (drags in listOf(true, false)) {
            tour.start()
            touch.presses()
            assertFalse(tour.on)
            // However long the hand is held still before it moves or opens.
            now += 3000
            if (drags) assertTrue(touch.drags()).also { touch.dragEnds() }
            assertTrue(touch.taps())
            now += 3000
            // The next one is the player's.
            touch.presses()
            assertFalse(touch.drags())
            assertFalse(touch.taps())
        }
    }

    @Test
    fun `a tour that has not begun is called off by any touch, which is the player's own`() {
        for (touches in listOf<TourTouch.() -> Boolean>({ presses(); taps() }, { taps() }, { drags() })) {
            val tour = TourGuide(Game())
            tour.wanted = true
            assertFalse(TourTouch(tour) { 1000L }.touches())
            assertFalse(tour.wanted || tour.on)
        }
        val tour = TourGuide(Game())
        tour.wanted = true
        tour.start()
        assertTrue(tour.on && !tour.wanted)
    }
}

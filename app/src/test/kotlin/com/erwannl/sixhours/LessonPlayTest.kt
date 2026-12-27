package com.erwannl.sixhours

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import sixhours.GHOST_MORNING
import sixhours.GHOST_SUN
import sixhours.Ghost
import sixhours.INTO_THE_LIGHT
import sixhours.LEVELS
import sixhours.Landing
import sixhours.LessonPart
import sixhours.Stand
import sixhours.TIPPED
import sixhours.Thing
import sixhours.Vec

/** Plays the first lesson frame by frame in the real game, with the real steps of the page. Only the table is made up. */
class LessonPlayTest {
    /** Remembers for as long as the test runs. */
    private class Memory : ContextWrapper(null) {
        private val numbers = mutableMapOf<String, Int>()
        private val editor =
            object : SharedPreferences.Editor {
                override fun putInt(key: String, value: Int) = apply { numbers[key] = value }

                override fun putString(key: String, value: String?) = this

                override fun putStringSet(key: String, values: MutableSet<String>?) = this

                override fun putLong(key: String, value: Long) = this

                override fun putFloat(key: String, value: Float) = this

                override fun putBoolean(key: String, value: Boolean) = this

                override fun remove(key: String) = this

                override fun clear() = this

                override fun commit() = true

                override fun apply() {}
            }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            object : SharedPreferences {
                override fun getInt(key: String, or: Int) = numbers[key] ?: or

                override fun edit() = editor

                override fun getAll() = numbers

                override fun getString(key: String, or: String?) = or

                override fun getStringSet(key: String, or: MutableSet<String>?) = or

                override fun getLong(key: String, or: Long) = or

                override fun getFloat(key: String, or: Float) = or

                override fun getBoolean(key: String, or: Boolean) = or

                override fun contains(key: String) = key in numbers

                override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

                override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            }
    }

    /** A table that only knows what it was told, and fails if that makes no sense. */
    private class Table(val game: Game, val comes: Boolean = true) : LessonTable {
        override val stand = Stand(TIPPED, game.tableTurn.toDouble())
        var sunHeld = false
        var sun: Vec? = null
        var lifted: String? = null
        var at = 0.0 to 0.0
        var happy = setOf<String>()
        var ghost: Ghost? = null
        var closed = false
        var hushed = false
        val sounds = mutableListOf<Sound>()

        override fun grabSun(held: Boolean) {
            assertTrue(sunHeld != held)
            sunHeld = held
        }

        override fun moveSun(direction: Vec) {
            sun = direction
        }

        override fun lift(thing: Thing) {
            assertNull(lifted)
            lifted = thing.id
        }

        override fun carry(x: Double, z: Double, landing: Landing) {
            assertEquals(landing.thing.id, lifted)
            assertTrue(landing.free, "the hand of light carries the bed into something at $x $z")
            at = x to z
        }

        override fun letGo() {
            assertNotNull(lifted)
            lifted = null
        }

        override fun showHappy(ids: Set<String>) {
            happy = ids
        }

        override fun play(sound: Sound, id: String?) {
            sounds += sound
        }

        override suspend fun loadHand(): Boolean {
            // It takes a moment.
            repeat(3) { yield() }
            return comes
        }

        override fun showHand(ghost: Ghost?, tips: Vec) {
            assertFalse(closed)
            this.ghost = ghost
        }

        override fun closeHand() {
            closed = true
        }

        override fun hush(on: Boolean) {
            hushed = on
        }

        /** Whether everything is as the game has it, and no hand of light is left. */
        fun assertTidy(steps: String = "") {
            assertFalse(sunHeld, steps)
            assertNull(lifted, steps)
            assertFalse(hushed, steps)
            sun?.let { assertEquals(game.sun.direction(game.hour), it, steps) }
        }
    }

    private inner class Play(comes: Boolean = true) {
        val game = Game().apply { resume(null) }
        val steps = FirstSteps(game, Memory())
        val table = Table(game, comes)
        val lesson = GhostLesson(game, table, steps, { needsLesson(game, steps, going = true) }) {}
        var hand = false
        val parts = mutableListOf(lesson.part)
        var seconds = 0.0

        /** Thirty frames a second until the lesson is over or [most] seconds have gone. [each] is what the player does. */
        fun film(most: Double = 200.0, ready: () -> Boolean = { true }, each: () -> Unit = {}) = runBlocking {
            val clock = BroadcastFrameClock()
            val watching = launch(clock) { steps.watch { false } }
            val job = launch(clock) { lesson.play(ready) { hand } }
            yield()
            var frames = 0
            while (job.isActive && frames < most * 30) {
                Snapshot.sendApplyNotifications()
                frames++
                seconds = frames / 30.0
                if (clock.hasAwaiters) clock.sendFrame(frames * 33_333_333L)
                repeat(4) { yield() }
                if (lesson.part != parts.last()) parts += lesson.part
                // Unless the hand of light has it, the sun of the table is that of the game.
                if (lesson.hour == null) table.sun = game.sun.direction(game.hour)
                each()
            }
            if (job.isActive) {
                job.cancelAndJoin()
                // As the table does it when it goes away.
                lesson.close()
            }
            watching.cancelAndJoin()
        }

        /** What [Hand] in GardenTable.kt does. */
        fun drawSun(to: Double) {
            lesson.touched()
            game.grab(placing = false)
            hand = true
            game.showHour(to)
        }

        fun carryBed(x: Double, z: Double) {
            lesson.touched("tomato")
            if (!hand) game.grab(placing = true)
            hand = true
            game.move("tomato", x, z)
        }

        private var pulled = false

        /** To the morning, and lets go in the next frame. */
        fun pullOnce() {
            if (!pulled) drawSun(8.0) else if (hand) release()
            pulled = true
        }

        fun release() {
            game.release()
            hand = false
        }
    }

    @BeforeTest
    fun `opened by its icon`() {
        Visit.teaching = true
    }

    @AfterTest
    fun `and closed again`() {
        Visit.teaching = false
    }

    @Test
    fun `it plays from the first morning to a bed that is happy`() {
        val play = Play()
        val before = play.game.saved()
        var since = 0
        var part = LessonPart.WAITS
        play.film {
            if (play.lesson.part != part) since = 0
            part = play.lesson.part
            since++
            when (part) {
                // Nothing of what the hand of light does is the player's.
                LessonPart.SHOWS_SUN, LessonPart.SHOWS_BED -> {
                    assertEquals(before, play.game.saved())
                    assertFalse(play.game.solved)
                    assertTrue(play.table.hushed)
                }
                // One second to think, then the player does the same.
                LessonPart.SUN_IS_YOURS -> if (since == 30) play.drawSun(7.0) else if (since == 45) play.release()
                LessonPart.BED_IS_YOURS -> if (since == 30) play.carryBed(INTO_THE_LIGHT.x, INTO_THE_LIGHT.z) else if (since == 45) play.release()
                else -> {}
            }
        }
        assertEquals(LessonPart.entries.toList(), play.parts.toList())
        assertTrue(play.game.solved && play.game.stars(0) == 3)
        assertEquals(READ, play.steps.step)
        assertTrue(play.table.closed)
        play.table.assertTidy()
        assertTrue(play.table.sounds.containsAll(listOf(Sound.HOUR, Sound.PICK, Sound.PUT)))
        assertTrue(play.seconds < 40, "${play.seconds} s")
        // And it never comes again.
        assertFalse(needsLesson(play.game, play.steps))
        // Once the golden day has gone by the page has nothing left to teach, and shows the stars.
        assertTrue(play.steps.showing)
        play.steps.solved()
        assertFalse(play.steps.showing)
    }

    @Test
    fun `whoever only watches gets the page, and a garden that nobody has touched`() {
        val play = Play()
        val before = listOf(play.game.saved(), play.game.hour, play.steps.step)
        play.film()
        assertEquals(listOf(LessonPart.WAITS, LessonPart.SHOWS_SUN, LessonPart.SUN_IS_YOURS, LessonPart.OVER), play.parts)
        assertEquals(before, listOf(play.game.saved(), play.game.hour, play.steps.step))
        assertTrue(play.seconds in 25.0..40.0, "${play.seconds} s")
        play.table.assertTidy()
    }

    @Test
    fun `the player may take over at any moment, from where the hand of light is`() {
        // The hand shows the sun from 2.5 s on, and the bed later.
        for (tenth in 0..120) {
            val play = Play()
            var done = false
            play.film(most = 20.0) {
                if (done || play.seconds < tenth / 10.0) return@film
                done = true
                val held = play.lesson.hour
                play.lesson.touched()
                assertFalse(play.lesson.shows)
                play.table.assertTidy("after ${play.seconds} s")
                // The sun stays where it was pulled to, and does not count as the player's own pull.
                if (held != null) assertEquals(held, play.game.hour, 1e-9)
                assertEquals(SLIDE, play.steps.step)
            }
            assertTrue(done)
            assertEquals(LEVELS[0].garden, play.game.garden)
        }
    }

    @Test
    fun `the bed can be taken out of the hand of light, and then it is the player's`() {
        for (tenth in 0..95 step 3) {
            val play = Play()
            var shown = 0
            var taken = false
            play.film(most = 60.0) {
                when (play.lesson.part) {
                    LessonPart.SUN_IS_YOURS -> play.pullOnce()
                    LessonPart.SHOWS_BED -> if (shown++ == tenth * 3) {
                        val had = play.table.lifted?.let { play.table.at }
                        val at = play.lesson.touched("tomato")
                        assertEquals(had, at)
                        play.table.assertTidy("after ${play.seconds} s")
                        val (x, z) = at ?: (0.0 to -4.0)
                        play.carryBed(x, z)
                        taken = true
                    }
                    LessonPart.BED_IS_YOURS -> if (play.hand) {
                        play.carryBed(INTO_THE_LIGHT.x, INTO_THE_LIGHT.z)
                        play.release()
                    }
                    else -> {}
                }
            }
            assertTrue(taken)
            assertTrue(play.game.solved, "taken after $tenth tenths")
            assertEquals(LessonPart.OVER, play.lesson.part)
            assertEquals(1, play.game.moves)
        }
    }

    @Test
    fun `the hand of light shows the truth, and draws the sun without a jump`() {
        val play = Play()
        var last: Double? = null
        var furthest = 24.0
        var pleased = false
        play.film(most = 40.0) {
            play.lesson.hour?.let { hour ->
                last?.let { assertTrue(abs(it - hour) < 0.25, "from $it to $hour") }
                furthest = minOf(furthest, hour)
            }
            last = play.lesson.hour
            if (play.lesson.part == LessonPart.SUN_IS_YOURS) play.pullOnce()
            if ("tomato" in play.table.happy) {
                pleased = true
                assertEquals(GHOST_MORNING.hour, play.game.hour, 1e-9)
                assertEquals(INTO_THE_LIGHT.x to INTO_THE_LIGHT.z, play.table.at)
            }
        }
        assertEquals(GHOST_SUN.hour, furthest, 1e-9)
        assertTrue(pleased)
    }

    @Test
    fun `the tour, another garden and the app opened again end it at once`() {
        val ends = listOf<Play.() -> Unit>(
            { game.startTour() },
            { game.open(4) },
            { steps.skip() },
            { Visit.teaching = false },
            { lesson.stop() },
        )
        for ((i, end) in ends.withIndex()) for (second in listOf(1.0, 4.0, 6.0, 14.0)) {
            Visit.teaching = true
            val play = Play()
            var ended = 0.0
            play.film(most = 60.0) {
                if (ended == 0.0 && play.seconds >= second) {
                    ended = play.seconds
                    play.end()
                }
            }
            assertEquals(LessonPart.OVER, play.lesson.part)
            assertTrue(play.seconds - ended < 0.5, "way $i after $second s: ${play.seconds - ended}")
            assertTrue(play.table.closed)
            assertFalse(play.table.sunHeld || play.table.hushed || play.table.lifted != null)
        }
    }

    @Test
    fun `without its hand, or without a garden, the page comes`() {
        val none = Play(comes = false).apply { film() }
        assertEquals(LessonPart.OVER, none.lesson.part)
        assertTrue(none.seconds < 1)
        val never = Play().apply { film(ready = { false }) }
        assertEquals(LessonPart.OVER, never.lesson.part)
        assertTrue(never.seconds < 50)
    }

    @Test
    fun `the table may go away in the middle of it`() {
        for (second in 1..12) Play().apply {
            film(most = second.toDouble())
            assertFalse(table.hushed)
            assertTrue(table.closed)
        }
    }
}

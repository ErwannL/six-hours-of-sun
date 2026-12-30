package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import sixhours.EveningStage

/** The stage of the evening, with a system that is slow, says no, or closes what it likes. */
class StageKeeperTest {
    private val said = mutableListOf<String>()

    /** Plays the headset and what [AllAround] does on its stage. */
    private inner class Headset(private val scope: CoroutineScope, val keeper: StageKeeper) {
        var opened = 0
        var stands = false
        var comes = true
        var closes = true
        private var stage: Job? = null

        fun ask(refused: String? = null, answers: Long = 5, takes: Long = 5) =
            keeper.ask {
                opened++
                delay(answers)
                if (refused == null && comes) scope.launch {
                    delay(takes)
                    stands = true
                    val round = keeper.built()
                    if (round > 0) keeper.came(round)
                    stage = scope.launch {
                        if (round > 0) keeper.over(round)
                        if (!closes) return@launch
                        delay(5)
                        stands = false
                        if (round > 0) keeper.went(round) { false }
                    }
                }
                refused
            }

        fun closeBySystem(left: Boolean) {
            stage?.cancel()
            stands = false
            keeper.went(opened) { left }
        }
    }

    private fun play(patience: Long = 2000, story: suspend Headset.() -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job(coroutineContext[Job]))
        withTimeout(20_000) { Headset(scope, StageKeeper(scope, patience) { said += it }).story() }
        scope.coroutineContext[Job]!!.cancelAndJoin()
    }

    private suspend fun Headset.until(state: EveningStage) = keeper.now.first { it == state }

    @Test
    fun `it opens, and is gone before the garden asks`() = play {
        ask()
        until(EveningStage.OPEN)
        assertTrue(keeper.clear())
        assertFalse(stands)
        assertEquals(EveningStage.NONE, keeper.now.value)
        assertFalse(keeper.clear(), "there is nothing to wait for")
        assertEquals(listOf("asked", "open", "has to go", "closed"), said.map { it.substringAfter(": ").substringBefore(", after") })
        assertTrue(said.all { it.endsWith(" ms") })
    }

    @Test
    fun `a press at any moment waits until nothing is left of it`() {
        for (wait in listOf(0L, 3L, 8L, 12L, 40L)) play {
            ask(answers = 10, takes = 10)
            delay(wait)
            assertTrue(keeper.clear())
            assertFalse(stands, "$wait")
            // Nor does a late one come after that.
            delay(60)
            assertFalse(stands, "$wait")
            assertEquals(EveningStage.NONE, keeper.now.value)
            // Back at the table it opens again.
            ask()
            until(EveningStage.OPEN)
        }
    }

    @Test
    fun `however often it is asked for, there is one`() = play {
        repeat(5) { ask() }
        until(EveningStage.OPEN)
        repeat(5) { ask() }
        delay(30)
        assertEquals(1, opened)
    }

    @Test
    fun `a no is taken for an answer, until the app is opened again`() = play {
        ask(refused = "not allowed")
        until(EveningStage.BOWL)
        repeat(3) { ask() }
        delay(30)
        assertEquals(1, opened)
        assertFalse(keeper.clear())
        keeper.afresh()
        ask()
        until(EveningStage.OPEN)
    }

    @Test
    fun `one that breaks, never answers, or never comes leaves the bowl`() {
        play {
            keeper.ask { error("no such stage") }
            until(EveningStage.BOWL)
        }
        play(patience = 30) {
            keeper.ask { delay(100_000); null }
            until(EveningStage.BOWL)
        }
        play(patience = 30) {
            comes = false
            ask()
            until(EveningStage.BOWL)
        }
    }

    @Test
    fun `one that comes after it was given up is not waited for, and goes`() = play(patience = 30) {
        ask(takes = 100)
        until(EveningStage.BOWL)
        delay(150)
        assertFalse(stands)
        assertEquals(EveningStage.BOWL, keeper.now.value)
    }

    @Test
    fun `one that does not go holds nobody up for long`() = play(patience = 30) {
        ask()
        until(EveningStage.OPEN)
        closes = false
        assertTrue(keeper.clear())
        assertEquals(EveningStage.BOWL, keeper.now.value)
    }

    @Test
    fun `closed by the system it is not asked for again, but whoever left the app gets it back`() {
        play {
            ask()
            until(EveningStage.OPEN)
            closeBySystem(left = false)
            until(EveningStage.BOWL)
        }
        play {
            ask()
            until(EveningStage.OPEN)
            closeBySystem(left = true)
            until(EveningStage.NONE)
        }
    }

    @Test
    fun `a question that the system calls off is answered with the bowl, and nobody waits for ever`() = play {
        keeper.ask { throw CancellationException("the window is gone") }
        until(EveningStage.BOWL)
        keeper.afresh()
        ask()
        until(EveningStage.OPEN)
    }

    @Test
    fun `refused after the player has left, it is asked for again when they come back`() = play {
        ask(refused = "in the background", answers = 20)
        keeper.leave()
        until(EveningStage.NONE)
        ask()
        until(EveningStage.OPEN)
    }

    @Test
    fun `a no to an earlier question says nothing about the stage that came since`() = play {
        ask(answers = 60, refused = "too late")
        keeper.leave()
        // The one before went without a word.
        keeper.went(1) { false }
        assertEquals(EveningStage.NONE, keeper.now.value)
        ask()
        until(EveningStage.OPEN)
        delay(100)
        assertEquals(EveningStage.OPEN, keeper.now.value)
    }

    @Test
    fun `one that the system takes apart late does not send its successor away`() = play(patience = 30) {
        ask()
        until(EveningStage.OPEN)
        closes = false
        keeper.leave()
        until(EveningStage.BOWL)
        keeper.afresh()
        ask()
        until(EveningStage.OPEN)
        keeper.went(1) { false }
        assertEquals(EveningStage.OPEN, keeper.now.value)
        assertFalse(keeper.leaves(1))
    }

    @Test
    fun `one that is open but shows nothing makes way for another, and the second time for the bowl`() = play {
        ask()
        until(EveningStage.OPEN)
        keeper.lost()
        until(EveningStage.NONE)
        ask()
        until(EveningStage.OPEN)
        keeper.lost()
        assertEquals(EveningStage.BOWL, keeper.now.value)
        // Whoever comes back to the app gets another chance.
        keeper.afresh()
        ask()
        until(EveningStage.OPEN)
        keeper.lost()
        until(EveningStage.NONE)
    }

    @Test
    fun `after the Home button a hand on the garden brings the stage back, but not for ever`() = play {
        repeat(5) {
            repeat(2) {
                until(EveningStage.NONE)
                ask()
                until(EveningStage.OPEN)
                keeper.lost()
            }
            assertEquals(EveningStage.BOWL, keeper.now.value)
            keeper.touched()
        }
        repeat(2) {
            until(EveningStage.NONE)
            ask()
            until(EveningStage.OPEN)
            keeper.lost()
        }
        keeper.touched()
        assertEquals(EveningStage.BOWL, keeper.now.value)
    }

    @Test
    fun `one that was refused is not asked for again by a touch`() = play {
        ask(refused = "no")
        until(EveningStage.BOWL)
        keeper.touched()
        assertEquals(EveningStage.BOWL, keeper.now.value)
    }

    @Test
    fun `one that is frozen and does not even go leaves the bowl after a second`() = play {
        ask()
        until(EveningStage.OPEN)
        closes = false
        keeper.lost()
        withTimeout(1500) { until(EveningStage.BOWL) }
    }
}

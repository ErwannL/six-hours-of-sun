package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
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
                    val expected = keeper.built()
                    if (expected) keeper.came()
                    stage = scope.launch {
                        keeper.now.first { !expected || it != EveningStage.ASKED && it != EveningStage.OPEN }
                        if (!closes) return@launch
                        delay(5)
                        stands = false
                        if (expected) keeper.went { false }
                    }
                }
                refused
            }

        fun closeBySystem(left: Boolean) {
            stage?.cancel()
            stands = false
            keeper.went { left }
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
}

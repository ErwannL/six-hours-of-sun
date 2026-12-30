package com.erwannl.sixhours

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.EveningStage
import sixhours.StageEvent

/**
 * Asks for the stage of the evening, and sees that it goes: see core EveningStage.kt. It knows nothing of the headset, so that
 * tests can play the system. All on one thread. [say] writes to the log.
 */
class StageKeeper(private val scope: CoroutineScope, private val patience: Long = PATIENCE, private val say: (String) -> Unit) {
    private val state = MutableStateFlow(EveningStage.NONE)
    val now: StateFlow<EveningStage>
        get() = state

    private var since = System.nanoTime()

    private fun on(event: StageEvent, words: String): Boolean {
        val before = state.value
        val next = before.after(event)
        if (next == before) return false
        say("the stage of the evening: $words, after ${(System.nanoTime() - since) / 1_000_000} ms")
        since = System.nanoTime()
        state.value = next
        return true
    }

    /** [open] gives null if the stage may come, and otherwise what is against it. */
    fun ask(open: suspend () -> String?) {
        if (!on(StageEvent.ASK, "asked")) return
        scope.launch {
            // An answer that never comes is no better than a no.
            val refused =
                try {
                    withTimeoutOrNull(patience) { Answer(open()) }.let { if (it == null) "no answer" else it.refused }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "failed, $e"
                }
            if (refused != null) fail(refused)
            else if (withTimeoutOrNull(patience) { state.first { it != EveningStage.ASKED } } == null) fail("allowed, but it never came")
        }
    }

    private class Answer(val refused: String?)

    /** A stage has been built. False if it is not the one that is waited for: then it has to go, and counts for nothing. */
    fun built() = state.value == EveningStage.ASKED || state.value == EveningStage.GOES

    fun came() = on(StageEvent.CAME, "open")

    fun leave() {
        if (!on(StageEvent.LEAVE, "has to go")) return
        scope.launch {
            // Whoever waits for it to go must not wait for ever.
            if (withTimeoutOrNull(patience) { state.first { it != EveningStage.GOES } } == null) fail("it does not go")
        }
    }

    /** The stage is no more. If nobody sent it away, either the player [left] the app, which takes a moment to show, or the system closed it. */
    fun went(left: () -> Boolean) {
        if (on(StageEvent.WENT, "closed")) return
        if (!on(StageEvent.LEAVE, "closed by the system")) return
        scope.launch {
            withTimeoutOrNull(TELLS) { while (!left()) delay(50) }
            if (left()) on(StageEvent.WENT, "the player has left") else fail("closed while the player was there")
        }
    }

    fun fail(why: String) {
        on(StageEvent.FAILED, "fallback to the bowl, $why")
    }

    fun afresh() {
        on(StageEvent.AFRESH, "may be asked for again")
    }

    /** Sends it away and waits until it is gone. True if there was one. */
    suspend fun clear(): Boolean {
        if (state.value.clear) return false
        leave()
        state.first { it.clear }
        return true
    }
}

/** How long an answer, a stage and its end may take, each, in milliseconds. */
private const val PATIENCE = 4000L

/** How long it may take to show that the player has left, in milliseconds. */
private const val TELLS = 1200L

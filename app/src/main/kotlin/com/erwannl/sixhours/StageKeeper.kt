package com.erwannl.sixhours

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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

    /** Which stage it is about, counted from 1. One of an earlier round may still be on its way out, and that one counts no longer. */
    private var round = 0
    private var lost = 0
    private var chances = 0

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
        val mine = ++round
        scope.launch {
            // An answer that never comes is no better than a no.
            val refused =
                try {
                    withTimeoutOrNull(patience) { Answer(open()) }.let { if (it == null) "no answer" else it.refused }
                } catch (e: CancellationException) {
                    // The system can call off the question alone. Whoever is not told waits for ever.
                    coroutineContext.ensureActive()
                    "called off"
                } catch (e: Exception) {
                    "failed, $e"
                }
            // One that is open needs no answer any more.
            if (round != mine || stands(mine)) return@launch
            // Sent away before it was there: then a no is as good.
            if (refused != null) on(StageEvent.WENT, "not needed, $refused") || fail(refused)
            else if (withTimeoutOrNull(patience) { state.first { it != EveningStage.ASKED } } == null) fail("allowed, but it never came")
        }
    }

    private class Answer(val refused: String?)

    /** A stage has been built: its round. 0 if it is not the one that is waited for: then it has to go, and counts for nothing. */
    fun built() = if (state.value == EveningStage.ASKED || state.value == EveningStage.GOES) round else 0

    /** Whether the stage of that round is open, and wanted. */
    fun stands(which: Int) = which == round && state.value == EveningStage.OPEN

    /** Whether it has to go. */
    fun leaves(which: Int) = which == round && state.value == EveningStage.GOES

    fun came(which: Int) = which == round && on(StageEvent.CAME, "open")

    /** Waits until the stage of that round has to go. */
    suspend fun over(which: Int) {
        state.first { which != round || it != EveningStage.ASKED && it != EveningStage.OPEN }
    }

    fun leave() = leave("has to go", patience)

    private fun leave(words: String, patience: Long) {
        if (!on(StageEvent.LEAVE, words)) return
        val mine = round
        scope.launch {
            // Whoever waits for it to go must not wait for ever.
            if (withTimeoutOrNull(patience) { state.first { it != EveningStage.GOES } } == null && round == mine) fail("it does not go")
        }
    }

    /** It is said to be open, but the player sees nothing of it. It makes way for another, and the second time for the bowl. */
    fun lost() {
        if (state.value != EveningStage.OPEN) return
        if (++lost > 1) fail("it stands still again").also { chances++ } else leave("it stands still, and has to go", minOf(patience, FROZEN))
    }

    /** The stage is no more. If nobody sent it away, either the player [left] the app, which takes a moment to show, or the system closed it. */
    fun went(which: Int, left: () -> Boolean) {
        if (which != round) return
        if (on(StageEvent.WENT, "closed")) return
        if (!on(StageEvent.LEAVE, "closed by the system")) return
        scope.launch {
            withTimeoutOrNull(TELLS) { while (!left()) delay(50) }
            if (left()) on(StageEvent.WENT, "the player has left") else fail("closed while the player was there")
        }
    }

    fun fail(why: String) = on(StageEvent.FAILED, "fallback to the bowl, $why")

    fun afresh() {
        lost = 0
        on(StageEvent.AFRESH, "may be asked for again")
    }

    /**
     * The player has a hand on the garden. Behind the question of the Home button a stage stands still, and the table does not:
     * whoever goes on playing after that has opened the app anew, and nothing else tells. But not again and again.
     */
    fun touched() {
        if (state.value == EveningStage.BOWL && lost > 1 && chances <= CHANCES) afresh()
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

/** So many times a stage that stood still gets another chance. */
private const val CHANCES = 5

/** How long a stage that stands still may take to go, in milliseconds: until then the room is bright. */
private const val FROZEN = 1000L

/** How long it may take to show that the player has left, in milliseconds. */
private const val TELLS = 1200L

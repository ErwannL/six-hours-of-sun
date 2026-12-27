package com.erwannl.sixhours

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.LEVELS
import sixhours.Level
import sixhours.TOUR
import sixhours.TOUR_INSIDE
import sixhours.TourAct

/** The longest wait for the models of a garden, and for the full-size garden, in milliseconds. */
private const val WAIT_FOR_GARDEN = 10_000L
private const val WAIT_FOR_STAGE = 60_000L

/** What the tour needs of the table. It moves the real things there, as the player's hand does. */
interface TourTable {
    /** The garden whose models stand on the table, by its number. */
    val built: Int

    /** Whether the full-size garden is being made ready. */
    val opening: Boolean

    /** Loads the models of a garden that comes later. */
    suspend fun fetch(level: Level)

    fun takeSun()

    fun take(id: String)

    /** Shows who takes the sun of the bed [id], as a tap on it does. */
    fun ask(id: String)

    /** The hand that holds [id] is at ([x], [z]). */
    fun carry(id: String, x: Double, z: Double)

    /** Puts down whatever is in hand. Nothing, if the hand is empty. */
    fun letGo()

    /** False if there is no way into the full-size garden. */
    fun stepInside(): Boolean
}

/**
 * Plays [TOUR] in the real game, on the table and in the full-size garden, and knows where it is on the way
 * from one to the other. The player's own game waits in [Game] until [tidyUp].
 */
class TourGuide(private val game: Game) {
    /** Whether the tour goes on. The game is only the player's again after [tidyUp]. */
    var on by mutableStateOf(false)
        private set

    private var step by mutableIntStateOf(0)

    /** The words for this moment, while the tour goes on. */
    val caption
        get() = if (on) TOUR[step].caption else null

    /** Asked for on the command line, to film the tour without a hand on the button. */
    var wanted = false

    /** Whether it is the tour, not the player, that asked for the full-size garden. */
    var entering = false
        private set

    fun start() {
        if (on) return
        game.startTour()
        step = 0
        entering = false
        on = true
    }

    /** Ends the tour. Whoever plays it lets go, and the garden on the table is the player's again. */
    fun stop() {
        on = false
    }

    /** Gives the game back to the player, as it was. */
    fun tidyUp() {
        on = false
        game.endTour()
    }

    /** To be told whenever the full-size garden is asked for. */
    fun steppingInside() {
        entering = on
    }

    /** To be told when the way in has come to an end: from now on nothing waits for a tour that is over. */
    fun steppedBack() {
        if (!on) entering = false
    }

    /** Whether the full-size garden was asked for by a tour that is over. */
    val calledOff
        get() = entering && !on

    /** Plays on as far as the steps on the table go. */
    suspend fun playOnTable(table: TourTable) = coroutineScope {
        // Back on the table without having asked: the player or the system closed the full-size garden.
        if (step in TOUR_INSIDE) stop()
        // The page beside the garden turns first: its lessons must not take the tour for the player's hand.
        repeat(2) { withFrameNanos {} }
        while (on && step !in TOUR_INSIDE) {
            val (act, seconds) = TOUR[step]
            when (act) {
                is TourAct.Open -> open(act, seconds, table)
                is TourAct.DrawSun -> {
                    table.takeSun()
                    val from = game.hour
                    during(seconds) { if (on) game.showHour(act.at(from, it)) }
                    table.letGo()
                }
                is TourAct.Carry -> {
                    val from = game.garden[act.id]
                    table.take(act.id)
                    // Opening the app again ends the tour at once, and then the garden is another, perhaps without this bed.
                    during(seconds) { part -> if (on) act.at(from, part).let { (x, z) -> table.carry(act.id, x, z) } }
                    table.letGo()
                }
                is TourAct.Ask -> {
                    table.ask(act.id)
                    during(seconds)
                }
                // It goes on inside. If the garden did not open, the tour goes on without it.
                TourAct.StepIn -> if (!stepInside(table)) step = TOUR_INSIDE.last
                else -> during(seconds)
            }
            next()
        }
    }

    private fun next() {
        if (step < TOUR.lastIndex) step++ else stop()
    }

    private suspend fun CoroutineScope.open(act: TourAct.Open, seconds: Double, table: TourTable) {
        val index = LEVELS.indexOf(act.level)
        game.open(index, act.garden)
        if (act.open) game.openLetter()
        // The nearest of all the turns that look the same.
        act.turn?.let { game.turnTableTo((it + 360 * ((game.tableTurn - it) / 360).roundToInt()).toFloat()) }
        withTimeoutOrNull(WAIT_FOR_GARDEN) { snapshotFlow { table.built }.first { it == index } }
        // The next house is on its way while this garden is on show, so that nobody waits for it.
        TOUR.drop(step + 1).firstNotNullOfOrNull { it.act as? TourAct.Open }?.let { launch { table.fetch(it.level) } }
        during(seconds)
    }

    /** Whether the player gets there. Then the table goes away during this, and [playInside] takes over. */
    private suspend fun stepInside(table: TourTable): Boolean {
        if (entering || !table.stepInside()) return false
        withTimeoutOrNull(WAIT_FOR_STAGE) {
            snapshotFlow { table.opening }.first { it }
            snapshotFlow { table.opening }.first { !it }
        }
        return false
    }

    /**
     * Plays the steps in the full-size garden. [playDay] starts the day there and returns when it is over, and
     * [leave] goes back to the table.
     */
    suspend fun playInside(playDay: suspend () -> Unit, leave: () -> Unit) {
        if (TOUR[step].act == TourAct.StepIn) step++
        while (on && step in TOUR_INSIDE) {
            val (act, seconds) = TOUR[step]
            when (act) {
                TourAct.WatchTheDay -> playDay()
                // Time to read that it goes back. The rest of it is the garden getting smaller.
                TourAct.StepBack -> during(seconds / 2)
                else -> during(seconds)
            }
            step++
        }
        entering = false
        leave()
    }
}

/** Calls [each] in every frame with the part of [seconds] that is over, up to 1. A pause of the app does not count. */
private suspend fun during(seconds: Double, each: (Double) -> Unit = {}) {
    var over = 0.0
    var last = withFrameNanos { it }
    while (over < seconds) {
        val now = withFrameNanos { it }
        over += ((now - last) / 1e9).coerceAtMost(0.1)
        last = now
        each((over / seconds).coerceAtMost(1.0))
    }
}

/** How long after the touch that ended the tour a tap still belongs to it, in milliseconds. */
private const val SAME_TOUCH = 400L

/** Any touch ends the tour, and does nothing else: the garden it was meant for is already gone. */
class TourTouch(private val tour: TourGuide) {
    private var dragging = false
    private var quietUntil = 0L

    /** True if a drag that starts belongs to the tour. */
    fun drags(): Boolean {
        dragging = false
        dragging = taps()
        return dragging
    }

    /** True if a tap belongs to the tour. */
    fun taps(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (!tour.on) return dragging || now < quietUntil
        tour.stop()
        quietUntil = now + SAME_TOUCH
        return true
    }

    /** The end of a drag can look like a tap. */
    fun dragEnds() {
        if (dragging) quietUntil = SystemClock.uptimeMillis() + SAME_TOUCH
        dragging = false
    }
}

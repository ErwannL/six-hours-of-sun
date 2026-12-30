package com.erwannl.sixhours

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import sixhours.Ghost
import sixhours.LEVELS
import sixhours.Level
import sixhours.TOUR
import sixhours.TOUR_GIVES_UP
import sixhours.TOUR_INSIDE
import sixhours.TourAct
import sixhours.TourClock
import sixhours.touch

/** How long the table may take to say that it opens the full-size garden, in seconds. */
private const val SAYS_SO = 2.0

/** What the tour needs of the table. It moves the real things there, as the player's hand does. */
interface TourTable {
    /** The garden whose models stand on the table, by its number. */
    val built: Int

    /** Whether the full-size garden is being made ready. */
    val opening: Boolean

    /** Whether her letter can be read. */
    val letterOpen: Boolean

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

    /** Brings the hand of light that does all this, or goes on without it. */
    suspend fun loadHand()

    /** The [hand] as it does [act] now, or none. */
    fun show(hand: Ghost?, act: TourAct)

    fun closeHand()
}

/** What the tour needs of the full-size garden, once that stands still around the player. */
interface TourGarden {
    /** The bed whose place the player has, and their own place: neither while light through leaves passes before their eyes. */
    val seated: Boolean
    val standing: Boolean

    /** Whether the day goes by. In the place of a bed it begins by itself. */
    val dayGoes: Boolean

    /** Whether the morning can be seen in which somebody waters the tomatoes. */
    val atDawn: Boolean

    fun sitDown(id: String)

    fun standUp()

    /** Goes to that morning, which then is as late as [showMorning] says, in seconds. */
    fun toDawn()

    fun showMorning(seconds: Double)

    fun show(hand: Ghost?, act: TourAct)

    /** Goes back to the table. */
    fun leave()
}

/**
 * Plays [TOUR] in the real game, on the table and in the full-size garden, and knows where it is on the way
 * from one to the other. The player's own game waits in [Game] until [tidyUp].
 */
class TourGuide(game: Game) : Guide(game) {
    private var clock = TourClock()

    /** The step on show, for whoever draws its words. */
    private var step by mutableIntStateOf(0)

    /** The words for this moment, while the tour goes on. */
    val caption
        get() = if (on) TOUR[step].caption else null

    /** Whether the hand is about to press the button that leads into the full-size garden. */
    val stepsIn
        get() = on && TOUR[step].act == TourAct.StepIn

    /** Asked for on the command line, to film the tour without a hand on the button. */
    var wanted = false

    fun start() {
        wanted = false
        if (on) return
        game.startTour()
        clock = TourClock()
        step = 0
        entering = false
        on = true
    }

    /** Ends the tour. Whoever plays it lets go, and the garden on the table is the player's again. */
    override fun stop() {
        wanted = false
        clock.stop()
        super.stop()
    }

    /** Plays on as far as the steps on the table go. */
    suspend fun playOnTable(table: TourTable) = coroutineScope {
        // Back on the table without having asked: the player or the system closed the full-size garden.
        if (step in TOUR_INSIDE) stop()
        var handThere = step > TOUR_INSIDE.last
        try {
            if (on && !handThere) launch {
                table.loadHand()
                handThere = true
            }
            // The page beside the garden turns first: its lessons must not take the tour for the player's hand.
            repeat(2) { withFrameNanos {} }
            while (on && step !in TOUR_INSIDE) {
                when (val act = clock.step.act) {
                    is TourAct.Open -> open(act, table)
                    TourAct.StepIn -> if (!stepInside(table)) goTo(TOUR_INSIDE.last)
                    else -> byHand(act, table) { handThere || clock.hand == null }
                }
                next()
            }
        } finally {
            table.closeHand()
        }
    }

    private fun next() {
        if (!on) return
        clock.next()
        if (clock.over) stop() else step = clock.at
    }

    private fun goTo(later: Int) {
        clock.goTo(later)
        step = clock.at
    }

    /** One frame after the other until this step was seen. Its time only runs while [ready], and [each] is told how much of it is over. */
    private suspend fun play(ready: () -> Boolean = { true }, until: () -> Boolean = { clock.done }, each: (Double) -> Unit = {}) {
        var last = withFrameNanos { it }
        while (on && !until()) {
            val now = withFrameNanos { it }
            // A pause of the app does not count.
            clock.tick(((now - last) / 1e9).coerceAtMost(0.1), ready())
            last = now
            if (clock.over) stop()
            // Opening the app again ends the tour at once, and then the garden is another, perhaps without this bed.
            if (on) each(clock.seconds)
        }
    }

    /** A step that the hand of light does: what it holds goes where the hand goes. */
    private suspend fun byHand(act: TourAct, table: TourTable, ready: () -> Boolean) {
        val hour = game.hour
        val bed = (act as? TourAct.Carry)?.let { game.garden[it.id] }
        val touch = clock.step.touch
        var asked = false
        var holds = false
        play(ready) { seconds ->
            val hand = clock.hand
            if (act is TourAct.Ask && !asked && touch != null && seconds >= touch) {
                asked = true
                table.ask(act.id)
            }
            // The sun stays between its fingers from one step to the next.
            if (hand?.holds == true && !holds) {
                holds = true
                if (act is TourAct.DrawSun) table.takeSun() else if (bed != null) table.take(bed.id)
            }
            if (hand?.holds == true) {
                if (act is TourAct.DrawSun) game.showHour(act.at(hour, hand.way))
                else if (bed != null) (act as TourAct.Carry).at(bed, hand.way).let { (x, z) -> table.carry(bed.id, x, z) }
            } else if (hand != null) table.letGo()
            table.show(hand, act)
        }
    }

    private suspend fun CoroutineScope.open(act: TourAct.Open, table: TourTable) {
        val index = LEVELS.indexOf(act.level)
        game.open(index, act.garden)
        if (act.open) game.openLetter()
        // The nearest of all the turns that look the same.
        act.turn?.let { game.turnTableTo((it + 360 * ((game.tableTurn - it) / 360).roundToInt()).toFloat()) }
        var fetched = false
        play(ready = { table.built == index && (!act.open || table.letterOpen) }) {
            if (fetched || table.built != index) return@play
            fetched = true
            // The next house is on its way while this garden is on show, so that nobody waits for it.
            TOUR.drop(step + 1).firstNotNullOfOrNull { it.act as? TourAct.Open }?.let { launch { table.fetch(it.level) } }
        }
    }

    /** Whether the player gets there. Then the table goes away during this, and [playInside] takes over. */
    private suspend fun stepInside(table: TourTable): Boolean {
        val touch = clock.step.touch ?: 0.0
        var asked = false
        var goes = false
        var opens = false
        play {
            if (!asked && it >= touch) {
                asked = true
                goes = !entering && table.stepInside()
            }
            opens = opens || table.opening
            table.show(clock.hand, TourAct.StepIn)
        }
        if (!on || !goes) return false
        inFrames(SAYS_SO) { opens || table.opening }
        inFrames(TOUR_GIVES_UP) { !table.opening }
        return false
    }

    /** Waits for [done], for so many [seconds] of frames at most. */
    private suspend fun inFrames(seconds: Double, done: () -> Boolean) {
        var left = seconds
        var last = withFrameNanos { it }
        while (on && left > 0 && !done()) {
            val now = withFrameNanos { it }
            left -= ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
        }
    }

    /** Plays the steps in the full-size garden. */
    suspend fun playInside(garden: TourGarden) {
        if (clock.step.act == TourAct.StepIn) next()
        while (on && step in TOUR_INSIDE) {
            val act = clock.step.act
            val touch = clock.step.touch
            var asked = false
            when (act) {
                is TourAct.SitDown, TourAct.StandUp ->
                    play {
                        if (!asked && touch != null && it >= touch) {
                            asked = true
                            if (act is TourAct.SitDown) garden.sitDown(act.id) else garden.standUp()
                        }
                        garden.show(clock.hand, act)
                    }
                // The day has a clock of its own. This one only lets it come to its end.
                TourAct.WatchTheDay -> play({ garden.seated }, { clock.done && !garden.dayGoes }) { garden.show(clock.hand, act) }
                TourAct.HisMorning -> {
                    play({ garden.standing }, { garden.standing })
                    if (on) garden.toDawn()
                    play({ garden.atDawn }) { if (garden.atDawn) garden.showMorning(it) }
                }
                // The words before it stay: he is what is seen last.
                else -> play({ garden.standing || garden.atDawn })
            }
            if (act == TourAct.StepBack) break
            next()
        }
        // The last step of these leads back: from here on the table has the word.
        next()
        entering = false
        garden.leave()
    }
}

/** How long after the touch that ended the tour a tap still belongs to it, in milliseconds. */
private const val SAME_TOUCH = 400L

/**
 * Any touch ends the tour, and does nothing else: the garden it was meant for is already gone. A tour that has not begun
 * yet does not begin any more, and then the touch is the player's: it is their own garden that is there.
 */
class TourTouch(private val tour: TourGuide, private val clock: () -> Long = SystemClock::uptimeMillis) {
    private var dragging = false

    /** The hand is still down that ended the tour. Whatever its press turns into belongs to the tour. */
    private var pressed = false
    private var quietUntil = 0L

    /** A hand closes, long before anybody knows whether that is a tap or a drag. */
    fun presses() {
        pressed = tour.on
        if (tour.on || tour.wanted) tour.stop()
    }

    /** True if a drag that starts belongs to the tour. */
    fun drags(): Boolean {
        dragging = false
        dragging = taps()
        return dragging
    }

    /** True if a tap belongs to the tour. */
    fun taps(): Boolean {
        val now = clock()
        val ended = pressed
        pressed = false
        if (!tour.on && !ended) {
            if (tour.wanted) tour.stop()
            return dragging || now < quietUntil
        }
        tour.stop()
        quietUntil = now + SAME_TOUCH
        return true
    }

    /** The end of a drag can look like a tap. */
    fun dragEnds() {
        if (dragging) quietUntil = clock() + SAME_TOUCH
        dragging = false
    }
}

/** For what hangs in the garden and is no button of the tour: a press on it, too, gives the game back, and does nothing else. */
internal fun Modifier.endsTour(tour: TourGuide) = onAnyTouch(blocked = { tour.on }) { if (tour.on || tour.wanted) tour.stop() }

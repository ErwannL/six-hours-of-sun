package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import sixhours.LEVELS
import sixhours.Thing

/*
 * The best of the game in five minutes, for whoever has no more: the first garden, the place of its tomatoes, one bed of the
 * garden without numbers, and the last scene. The player does all of it. What waits meanwhile is kept as for the tour.
 */

/** What the way into it is called, wherever that is. */
internal const val SHORT_VISIT = "A 5-minute visit"

private val NO_NUMBERS = LEVELS.indexOfFirst { it.byEye }

/** Where the visit is: the number of its [garden], from 0, and what is written over the page. */
enum class VisitStep(val garden: Int, val title: String) {
    /** The sun has still to be pulled. */
    SUN(0, LEVELS[0].title),

    /** The bed has still to be carried into the light. */
    BED(0, LEVELS[0].title),

    /** All is well there, and the player can take the place of the bed. */
    PLACE(0, LEVELS[0].title),

    /** Another garden, where only the place of a bed tells how it fares. */
    DAY(NO_NUMBERS, LEVELS[NO_NUMBERS].title),

    /** Before the last scene: whoever goes on gets to know how the story ends. */
    ENDING(NO_NUMBERS, "The last scene"),

    /** It has been seen. */
    OVER(NO_NUMBERS, "That was the visit"),
}

class ShortVisit(game: Game) : Guide(game) {
    var step by mutableStateOf(VisitStep.SUN)
        private set

    fun start() {
        if (on) return
        game.startTour(byHand = true)
        game.open(0)
        step = VisitStep.SUN
        entering = false
        on = true
    }

    /** The sun is pulled, or the player does not want to. */
    fun toBed() {
        if (step == VisitStep.SUN) step = VisitStep.BED
    }

    /** Left at the table. What did not open there was not the player's own garden. */
    fun leave() {
        Visit.table?.again = null
        stop()
    }

    /** The way in is over, however it went. Whoever leaves the visit after that calls off nothing. */
    override fun steppedBack() {
        entering = false
    }

    /** On from the place of a bed. The next garden comes with the table: see [follow]. */
    fun goOn() {
        step = if (step == VisitStep.DAY) VisitStep.ENDING else if (step < VisitStep.DAY) VisitStep.DAY else step
    }

    /** The full-size garden can be seen, or, if it is [theEnd], the last scene. */
    fun arrived(theEnd: Boolean) {
        entering = false
        if (on && theEnd && step == VisitStep.ENDING) step = VisitStep.OVER
    }

    /** Sees at the table what the player does there, as long as they are not [away] at full size, and puts the garden there that is next. */
    suspend fun follow(away: () -> Boolean) {
        var from: Double? = null
        snapshotFlow { if (!on || away()) null else Seen(step, game.hour, game.holding, game.placing, game.solved, game.garden.isMovedFrom(game.level.garden)) }
            .collect { now ->
                if (now == null) return@collect let { from = null }
                if (game.levelIndex != now.step.garden) return@collect game.open(now.step.garden)
                if (now.step != VisitStep.SUN) from = null
                if (now.step > VisitStep.BED) return@collect
                if (now.step == VisitStep.SUN && from == null) from = now.hour
                if (now.solved && !now.placing) step = VisitStep.PLACE
                // Not while it is still in hand: then the page would change unseen.
                else if (!now.holding && now.step == VisitStep.SUN && (now.moved || abs(now.hour - from!!) > 1)) step = VisitStep.BED
            }
    }

    private data class Seen(val step: VisitStep, val hour: Double, val holding: Boolean, val placing: Boolean, val solved: Boolean, val moved: Boolean)
}

/** What there is to do now. [tried] is a bed that was moved, but not into enough light. */
internal fun visitWords(step: VisitStep, tried: Boolean): String =
    when (step) {
        VisitStep.SUN -> "Take the sun, and pull it along its path. Watch the shadow of the house."
        VisitStep.BED ->
            if (tried) "Almost. Tomatoes ask for six hours of sun. Try another place."
            else "The tomatoes stand in that shadow. Carry the bed into the light."
        VisitStep.PLACE -> "All happy! Now take their place, and let a whole day go by over your head."
        VisitStep.DAY -> "No numbers here. Sit in one bed for a day, and see for yourself how it fares."
        VisitStep.ENDING ->
            "Every garden comes with a letter from Odile. Her father always planted his tomatoes behind the house, in the shade, and she never knew why.\nThe last scene shows why. It tells how the story ends."
        VisitStep.OVER -> "There are twelve gardens, each with a letter, and one of your own. Your game is just as you left it."
    }

/** The one button that leads on from the table. */
internal fun visitButton(step: VisitStep): String =
    when (step) {
        VisitStep.SUN -> "Next: move the bed"
        VisitStep.BED, VisitStep.PLACE -> "Sit where the tomatoes grow"
        VisitStep.DAY -> "Sit with the tomatoes"
        VisitStep.ENDING -> "See how it ends"
        VisitStep.OVER -> "To my own game"
    }

/** The page beside the garden during the visit: one thing to do, one way on, which is green once that is done, and the way out. */
@Composable
fun VisitPage(visit: ShortVisit, game: Game, opening: Boolean, onSit: (Thing) -> Unit) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        val step = visit.step
        Column(
            Modifier.width(PANEL_WIDTH).height(PANEL_HEIGHT).page().padding(PANEL_PAD),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.fillMaxWidth().height(76.dp), verticalArrangement = Arrangement.Center) {
                val last = VisitStep.ENDING.ordinal + 1
                Words(if (step == VisitStep.OVER) "Thank you" else "Short visit, ${step.ordinal + 1} of $last", 22, color = BrassInk, weight = FontWeight.SemiBold)
                Words(step.title, 32, weight = FontWeight.Bold, book = true)
            }
            val missed = Visit.table?.again != null && !opening
            val tried = !game.placing && game.garden.isMovedFrom(game.level.garden)
            val words = if (missed) "That did not open this time. Please try again." else visitWords(step, tried)
            if (step < VisitStep.ENDING) {
                Sentence(words, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold)
                Beds(game) { if (!opening) onSit(it) }
            } else Column(Modifier.weight(1f).fillMaxWidth().card(edge = Brass).padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
                for (part in words.split('\n')) Sentence(part, Modifier.fillMaxWidth(), lines = 4, largest = 30, book = true)
            }
            WayOn(
                if (opening) "Opening the garden..." else visitButton(step),
                Modifier.fillMaxWidth().height(84.dp),
                quiet = opening || step < VisitStep.PLACE,
            ) {
                if (opening) return@WayOn
                when (step) {
                    VisitStep.SUN -> visit.toBed()
                    VisitStep.ENDING -> Visit.lookOut()
                    VisitStep.OVER -> visit.leave()
                    else -> game.garden.beds.firstOrNull()?.let(onSit)
                }
            }
            if (step != VisitStep.OVER) Row(Modifier.fillMaxWidth().height(TARGET).press("Leave the visit", onClick = visit::leave), verticalAlignment = Alignment.CenterVertically) {
                Words("Leave the visit. My own game waits.", 22, Modifier.weight(1f), weight = FontWeight.SemiBold, align = TextAlign.Center)
            }
        }
    }

/** The strip at full size during the visit, in the place of [bed] or, on the way there, in the player's own. */
@Composable
fun VisitStrip(step: VisitStep, game: Game, bed: Thing?, playing: Boolean, onPlay: () -> Unit, onNext: () -> Unit, onLeave: () -> Unit) =
    Strip {
        val over = bed != null && game.evening
        Column(Modifier.fillMaxWidth().height(144.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (bed == null) StripLine("The same garden, at its true size", BrassInk)
            else if (!over) BedsOwnWords(game, bed)
            else {
                val hours = game.days.getValue(game.season).first { it.first.id == bed.id }.second.hours
                Words("The day is over", 22, color = InkSoft, weight = FontWeight.SemiBold)
                if (game.level.byEye) Mood.of(bed.crop!!, hours).let { Words(it.here, 26, color = it.color, weight = FontWeight.Bold) }
                else {
                    Words("${oneDigit(hours)} h of sun", 26, weight = FontWeight.Bold)
                    MoodWords(Mood.of(bed.crop!!, hours), 24)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            PlayHour(game, playing, onPlay, Modifier.weight(1f))
            Tool(CLOSE, "Leave", Modifier.width(72.dp), onClick = onLeave)
        }
        WayOn(if (step < VisitStep.DAY) "Next garden" else "The ending", Modifier.fillMaxWidth().height(72.dp), quiet = !over, sides = 8.dp, onClick = onNext)
    }

/** Offers it, as [WatchTour] does the tour, but [quiet]ly: playing comes first. */
@Composable
fun TakeVisit(onClick: () -> Unit) =
    Box(Modifier.width(118.dp).height(76.dp).press(SHORT_VISIT, edge = Leaf, edgeWidth = 2.dp, onClick = onClick), Alignment.Center) {
        Words("5-minute\nvisit", 22, color = Leaf, weight = FontWeight.Bold, lines = 2, align = TextAlign.Center)
    }

/** Follows the visit at the table. */
@Composable
fun VisitOnTable(visit: ShortVisit) = LaunchedEffect(Unit) { visit.follow { Visit.inside } }

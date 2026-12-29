package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sixhours.Crop
import sixhours.GARDENER
import sixhours.Season
import sixhours.Spot
import sixhours.Thing
import sixhours.bedToTry
import sixhours.canGoBackTo
import sixhours.invitation
import sixhours.wayToSun

/** What the player has done at full size since the app was opened. The strip tells of one thing after the other until then. */
object Known {
    var pulled by mutableStateOf(false)
    var moved by mutableStateOf(false)
    var asked by mutableStateOf(false)
}

/** The strip beside the way ahead: the day as a film, one line to read, and the ways to the bed and to the table. */
@Composable
fun Control(game: Game, spot: Spot, chair: ChairInside, hands: PlayersHands, playing: Boolean, asked: () -> String?, onPlay: () -> Unit, onDate: (Season) -> Unit, onSit: (Thing) -> Unit, onChair: () -> Unit, onBack: () -> Unit) {
    val dates = game.level.seasons.size > 1
    val high = if (dates) TWO_DATES else ONE_DATE
    Strip(high.gap) {
        val words by remember(spot) {
            derivedStateOf {
                // All signs are green, and yet it is not solved: that is about the other date.
                val other = game.level.seasons.firstOrNull { it != game.season && !game.own && !game.solved && game.happyNow.size == game.garden.beds.size }
                chair.words() ?: HAND_STEALS.takeIf { hands.bed != null } ?: MOVE_IT.takeIf { game.hintPlace != null && game.hintPlace(spot) == null } ?: stripWords(game.solved, other?.label, game.garden.things, spot.wayToSun(game.sun.direction(game.hour)), rule = if (game.level.seat == spot) seatOnStrip(game.seatShaded, game.hour) else game.dayOnStrip() ?: ruleOnStrip(game.level.nap, game.hour), first = game.uncounted, lookDown = hands.mayAsk, hinted = game.hintPlace?.takeIf { !game.guarded(it.id) } != null)
            }
        }
        Box(Modifier.fillMaxWidth().height(high.words.dp), contentAlignment = Alignment.Center) {
            StripLine(words, color = if (game.solved) Leaf else BrassInk)
        }
        if (dates) StripDates(game, high.dates, onDate)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            PlayHour(game, playing, onPlay, Modifier.weight(1f).height(high.hour.dp), low = dates)
            Tool(UNDO, "Undo", Modifier.width(68.dp).height(high.hour.dp), low = dates, enabled = chair.canUndo || game.previous?.let { game.garden.canGoBackTo(it, spot) } == true) { if (chair.canUndo) chair.undo() else game.undo() }
        }
        val bed by remember(spot) { derivedStateOf { game.garden.bedToTry(spot, asked() ?: game.bedToLive?.id) } }
        if (chair.offered && asked() == null) SitInChair(onChair)
        else bed?.let { it.crop?.let { crop -> SeeItAs(crop, high.seat, enabled = game.sun.dayLength > 0) { onSit(it) } } }
        WayOn("To the table", Modifier.fillMaxWidth().height(high.back.dp), BACK, sides = 8.dp, onClick = onBack)
    }
}

/** All that is needed in the place of [bed]: the hour, what it is like there, and the ways back. */
@Composable
fun BedControl(game: Game, bed: Thing, playing: Boolean, onPlay: () -> Unit, onStandUp: () -> Unit, onBack: () -> Unit) =
    Strip {
        Column(Modifier.fillMaxWidth().height(136.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { BedsOwnWords(game, bed) }
        PlayHour(game, playing, onPlay, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Tool(MORE, "Stand up", Modifier.weight(1.35f), primary = true, onClick = onStandUp)
            Tool(BACK, "Table", Modifier.weight(1f), onClick = onBack)
        }
    }

/** The paper of both. Its size never changes, and is the one of [sixhours.CONTROL_HALF_HIGH]. */
@Composable
internal fun Strip(gap: Int = ONE_DATE.gap, lines: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.width(216.dp).height(332.dp).page(rules = 1).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = lines,
    )

/** One line to read on the strip. It has room for two of 17 letters. */
@Composable
internal fun StripLine(words: String, color: Color) =
    Sentence(words, Modifier.fillMaxWidth().padding(horizontal = 2.dp), color = color, weight = FontWeight.Bold, lines = 2, largest = 24, smallest = 20, align = TextAlign.Center)

/** The hour, which is also what lets the day go by. On its own, so that nothing else is drawn again for every step of the sun. */
@Composable
internal fun PlayHour(game: Game, playing: Boolean, onPlay: () -> Unit, modifier: Modifier, low: Boolean = false) {
    val can = game.sun.dayLength > 0
    val name = if (playing) "Stop" else "Play"
    Column(
        modifier.height(76.dp).alpha(if (can) 1f else NOT_NOW).press(if (playing) name else "Play the day", enabled = can, onClick = onPlay),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Words(clock(game.hourOnPage), if (low) 26 else 32, weight = FontWeight.Bold, book = true)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Sketch(if (playing) STOP else PLAY, Modifier.size(if (low) 20.dp else 22.dp), Ink)
            Words(name, if (low) 20 else 22, weight = FontWeight.SemiBold)
        }
    }
}

/** The way into the place of a bed. It names what grows there. */
@Composable
private fun SeeItAs(crop: Crop, high: Int, enabled: Boolean, onClick: () -> Unit) = WayToSeat(crop.invitation, inTwo(crop.invitation), enabled, high, onClick)

@Composable
internal fun WayToSeat(name: String, inTwo: String, enabled: Boolean, high: Int = ONE_DATE.seat, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().height(high.dp).alpha(if (enabled) 1f else NOT_NOW).press(name, edge = Leaf, edgeWidth = 2.dp, enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(inTwo, 21, Modifier.weight(1f), color = Leaf, weight = FontWeight.Bold, lines = 2, align = TextAlign.Center)
    }

/** "See it as the" stands on a line of its own: what follows is as long as that. */
internal fun inTwo(invitation: String) = invitation.replaceFirst(" the ", " the\n")

/** For whoever asked the page where to put a thing, and then stepped in. */
internal const val HINTED = "The pale shape shows where"

/** The one thing to read on the strip, in two short lines at most: how it ends, or what to try next, or where the sun is. */
internal fun stripWords(solved: Boolean, otherDate: String?, things: List<Thing>, wayToSun: String?, known: Known = Known, rule: String? = null, first: Boolean = false, lookDown: Boolean = false, hinted: Boolean = false): String {
    val loose = things.filter { it.movable }.map { it.kind.label.lowercase() }.distinct()
    return when {
        solved -> "All happy! $GARDENER has written"
        hinted -> HINTED
        otherDate != null -> "Not yet happy on $otherDate"
        // Where the garden is about the way into a bed, that comes before what has not been learned yet.
        first && rule != null -> rule
        !known.pulled -> "Pull anywhere to move the sun"
        rule != null -> rule
        !known.moved && loose.isNotEmpty() -> "Take ${loose.singleOrNull()?.let { "the $it" } ?: "anything loose"} to move it"
        !known.asked && things.any { it.crop != null } -> "Tap a bed to see its light"
        // At night there is none.
        lookDown && wayToSun != null -> LOOK_DOWN
        else -> wayToSun ?: "The sun is before you"
    }
}

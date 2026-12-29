package com.erwannl.sixhours

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch
import sixhours.Garden
import sixhours.Kind
import sixhours.LAST_LETTER
import sixhours.Letter
import sixhours.Season
import sixhours.Thing
import sixhours.clue
import sixhours.clueByEye
import sixhours.clueOfSeat
import sixhours.inWords

private const val DAY_IN_SECONDS = 9.0

// Any larger and the edge of the volume cuts it.
val PANEL_WIDTH = 620.dp
val PANEL_HEIGHT = 640.dp
val PANEL_PAD = 22.dp
private val GAP = 10.dp
val PAGE_WIDTH: Dp = PANEL_WIDTH - PANEL_PAD * 2

/** The page beside the garden. It keeps its size, so that nothing moves away under the player's eyes. */
@Composable
fun Panel(game: Game, steps: FirstSteps, opening: Boolean = false, chosen: Thing? = null, onTour: (() -> Unit)? = null, onSeeAs: (Thing) -> Unit = {}, onStepInside: (() -> Unit)? = null) {
    var picking by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var ownPage by remember { mutableStateOf(OwnPage.BEDS) }
    var book by remember { mutableStateOf<Letter?>(null) }
    LaunchedEffect(steps) { steps.watch { playing } }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val whole = game.garden
        if (playTheDay(game)) {
            steps.sawTheDay()
            game.dayPassed(whole)
        } else if (game.placing) game.dayBroken()
        playing = false
    }

    // Whoever takes a bed wants to see its hours, and whether it helped. The list and the book can wait.
    LaunchedEffect(game.placing) {
        if (!game.placing) return@LaunchedEffect
        picking = false
        book = null
    }

    // The page cannot grow with the headset's text size: its smallest words are large already.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Column(
            Modifier.width(PANEL_WIDTH).height(PANEL_HEIGHT).page().padding(PANEL_PAD),
            verticalArrangement = Arrangement.spacedBy(GAP),
        ) {
            val open = book
            val again = Visit.table?.again
            if (again != null && !opening) DidNotOpen(again) { Visit.table?.again = null }
            else if (open != null) LetterBook(game, open) {
                book = null
                // After the last letter the way leads to the player's own garden.
                if (game.own) picking = false
            }
            else if (picking) Picker(game, opening, onTour, onLetters = { book = game.found.find { it == game.letter } ?: game.found.lastOrNull() }) { picking = false }
            else {
                Header(game, bare = steps.inGarden, opening, onTour, onStepInside) { picking = true }
                if (steps.inGarden) {
                    FirstLesson(steps, Modifier.weight(1f))
                    return@Column
                }
                if (game.own) OwnGardenPages(game, ownPage) { ownPage = it }
                else {
                    SeasonTabs(game)
                    // The first garden waits for its last step, and nobody is hurried while something is in hand.
                    if (game.solved && !game.placing && !steps.showing) {
                        Solved(game, onSeeAs = { if (!opening) onSeeAs(it) }) { if (game.lastLetterWaits) book = LAST_LETTER else if (game.isLast) picking = true else game.open(game.levelIndex + 1) }
                    } else {
                        Message(game, steps, chosen)
                        Beds(game)
                    }
                }
                DayRuler(game.sun, { game.hour }, game.level.nap?.hours ?: NOON.takeIf { game.level.seat != null }) {
                    playing = false
                    game.showHour(it)
                }
                Tools(game, playing, wanted = !playing && !game.solved && (steps.reading || game.uncounted && game.moves > 0)) { playing = !playing }
            }
        }
    }
}

/** Runs the sun through its day. False if the player took it back, or opened another garden or date. */
internal suspend fun playTheDay(game: Game): Boolean {
    val sun = game.sun
    val solved = game.solved
    var last = withFrameNanos { it }
    var part = 0.0
    game.showHour(sun.sunrise)
    var shown = game.hour
    while (true) {
        val now = withFrameNanos { it }
        // The time that the app is put away does not count.
        part += ((now - last) / 1e9).coerceAtMost(0.1) / DAY_IN_SECONDS
        last = now
        // A garden solved in the meantime has a golden day of its own, which needs the sun.
        if (game.placing || game.solved != solved) return false
        if (game.sun !== sun || abs(game.hour - shown) > 1e-6) return false
        game.showHour(sun.sunrise + sun.dayLength * part)
        shown = game.hour
        if (part >= 1) return true
    }
}

@Composable
private fun Header(
    game: Game,
    bare: Boolean,
    opening: Boolean,
    onTour: (() -> Unit)?,
    onStepInside: (() -> Unit)?,
    onPick: () -> Unit,
) =
    Row(
        Modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val level = game.level
        Column(Modifier.weight(1f)) {
            // Two dates have their own tabs.
            val date = level.seasons.singleOrNull()?.let { ", ${it.label}" }.orEmpty()
            // The player's own garden has no number: it does not come after another.
            val where = if (game.own) level.place.label else level.place.label.substringBefore(",")
            val number = if (game.own) "" else "${game.levelIndex + 1}. "
            Words("$number$where$date", 22, color = BrassInk, weight = FontWeight.SemiBold)
            // A long title is written smaller rather than cut.
            val size = if (level.title.length <= 18) 32 else if (onStepInside == null) 29 else 26
            Words(level.title, size, weight = FontWeight.Bold, book = true)
        }
        if (bare) {
            // At the very first start, beside the first lesson: whoever wants to play just goes on.
            onTour?.let { WatchTour(it) }
            return@Row
        }
        Tool(GARDENS, "Gardens", Modifier.width(100.dp), onClick = onPick)
        onStepInside?.let { StepInside(opening, quiet = game.solved, it) }
    }

/** Green as long as it is the way on. In a solved garden it is [quiet], for there the next garden is. */
@Composable
private fun StepInside(opening: Boolean, quiet: Boolean, onClick: () -> Unit) =
    Row(
        Modifier.width(130.dp).height(76.dp)
            .press("Step into the garden", paper = if (opening) LeafPale else if (quiet) PaperLight else Leaf, edge = Leaf, edgeWidth = 2.dp, onClick = { if (!opening) onClick() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(
            if (opening) "Opening the\ngarden..." else "Step into\nthe garden",
            22,
            Modifier.weight(1f),
            color = if (opening || quiet) Leaf else PaperLight,
            weight = FontWeight.Bold,
            lines = 2,
            align = TextAlign.Center,
        )
    }

/** One thing to read at a time: what the [chosen] thing takes, a hint, a first step or the brief. */
@Composable
private fun Message(game: Game, steps: FirstSteps, chosen: Thing?) {
    val hint = game.hint
    when {
        // Somebody who tapped the thing of the hint still wants the hint.
        chosen != null && chosen.id != hint?.thingId -> Sentence(chosen.inWords(game.days.getValue(game.season), game.level.nap?.refusal?.takeIf { game.guarded(chosen.id) }), weight = FontWeight.SemiBold)
        hint != null ->
            Row(
                Modifier.fillMaxWidth().card(paper = LeafPale, edge = Leaf, edgeWidth = 2.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sketch(HINT, Modifier.size(36.dp), Leaf)
                val words = if (game.placeShown) hintInWords(game.garden, hint.thingId, hint.x, hint.z, hint.turned) else if (game.uncounted) hint.clueByEye(game.garden, game.days) else game.level.clueOfSeat(hint, game.garden) ?: hint.clue(game.garden, game.days)
                Sentence(words + game.whenToMove(hint.thingId), weight = FontWeight.SemiBold, lines = game.fewLines)
            }
        game.dayLost -> Sentence("A bed was moved, so that day does not count. Press Play again.", color = Rust, weight = FontWeight.Bold)
        game.nothingToMove -> Sentence("Leave everything where it is, and press Play.", color = Leaf, weight = FontWeight.Bold)
        steps.showing -> FirstStepsCard(steps, game.solved)
        else ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Brief(game, Modifier.weight(1f))
                LetterButton(game::openLetter)
            }
    }
}

/** Three beds on two dates leave room for two lines. */
internal val Game.fewLines
    get() = if (level.seasons.size > 1 && garden.beds.size > 2) 2 else 3

/** "Move the shed 2 m north and 1.5 m east, and tap to turn it." */
fun hintInWords(garden: Garden, thingId: String, x: Double, z: Double, turned: Boolean): String {
    val thing = garden.things.find { it.id == thingId } ?: return "Try to move something else."
    val name = if (thing.kind == Kind.BED) "bed of ${thing.crop?.label?.lowercase()}" else thing.kind.label.lowercase()
    fun way(by: Double, more: String, less: String) =
        if (abs(by) < 0.01) null else "${"%.2f".format(Locale.ROOT, abs(by)).trimEnd('0').trimEnd('.')} m ${if (by > 0) more else less}"
    val ways = listOfNotNull(way(z - thing.z, "south", "north"), way(x - thing.x, "east", "west"))
    val turn = turned != thing.turned
    return when {
        ways.isEmpty() && turn -> "Tap the $name to turn it."
        ways.isEmpty() -> "The $name is in a good place."
        else -> "Move the $name ${ways.joinToString(" and ")}" + if (turn) ", and tap to turn it." else "."
    }
}

/** The dates of the garden, when it has to work on more than one. */
@Composable
private fun SeasonTabs(game: Game) {
    if (game.level.seasons.size < 2) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        game.level.seasons.forEach { SeasonTab(game, it, Modifier.weight(1f)) }
    }
}

@Composable
private fun SeasonTab(game: Game, season: Season, modifier: Modifier) {
    val shown = season == game.season
    val beds = game.level.garden.beds.size
    val happy = game.happy.count { it.first == season } == beds
    val ink = if (shown) PaperLight else Ink
    Row(
        modifier.height(60.dp).press(season.label, paper = if (shown) Ink else PaperLight) { game.show(season) },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(if (happy) CHECK else NOT_YET, Modifier.size(22.dp), ink)
        Words(season.label, 22, color = ink, weight = FontWeight.Bold)
        Words(if (happy) "happy" else "not yet", 22, color = ink)
    }
}

/** The beds share the room between the message and the ruler, and say as much as fits in it. */
@Composable
fun ColumnScope.Beds(game: Game) =
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val beds = game.days.getValue(game.season)
        if (beds.isEmpty()) return@BoxWithConstraints
        val gap = 8.dp
        val cards = beds.size + if (game.level.seat == null) 0 else 1
        val each = (maxHeight - gap * (cards - 1)) / cards
        val detail = Detail.fitting(each)
        val height = minOf(each, if (detail == Detail.LARGE) 270.dp else 136.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            beds.forEach { (bed, day) ->
                if (game.uncounted) bed.crop?.let { UncountedCard(it, Modifier.height(height)) }
                else BedCard(bed, day, game.sun, { game.hour }, detail, Modifier.height(height))
            }
            if (game.level.seat != null) SeatCard(game.seatShaded, Modifier.height(height))
        }
    }

@Composable
private fun Tools(game: Game, playing: Boolean, wanted: Boolean, onPlay: () -> Unit) {
    val scope = rememberCoroutineScope()
    var thinking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val even = Modifier.weight(1f)
        Tool(if (playing) STOP else PLAY, if (playing) "Stop" else "Play", even, enabled = game.sun.dayLength > 0, wanted = wanted, onClick = onPlay)
        Tool(UNDO, "Undo", even, enabled = game.canUndo) { game.undo() }
        Tool(PUT_BACK, "Reset", even, enabled = game.garden != game.level.garden || game.moves > 0) { game.restart() }
        val hinted = game.hint != null
        // Without a goal there is nothing to give a hint about.
        if (!game.own) Tool(if (game.placeShown) CLOSE else HINT, if (game.placeShown) "Hide" else if (hinted) "Where?" else if (thinking) "Wait..." else "Hint", even, enabled = !thinking && !game.solved, wanted = hinted && !game.placeShown) {
            if (game.placeShown) game.clearHint()
            // First what is wrong, and only then where to put it.
            else if (hinted) game.showPlace()
            else scope.launch {
                thinking = true
                try {
                    game.hint()
                } finally {
                    thinking = false
                }
            }
        }
        Tool(TURN, "Turn", even) { game.turnTable() }
        Tool(if (game.soundOn) SOUND_ON else SOUND_OFF, if (game.soundOn) "Sound" else "Muted", even) { game.soundOn = !game.soundOn }
    }
}

/** The hour, carried by the sun itself. */
@Composable
fun HourSign(hour: () -> Double) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(PaperLight).border(2.dp, Brass, shape).padding(start = 10.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(SUN, Modifier.size(26.dp), Brass)
        Words(clock(hour()), 28, weight = FontWeight.Bold)
    }
}

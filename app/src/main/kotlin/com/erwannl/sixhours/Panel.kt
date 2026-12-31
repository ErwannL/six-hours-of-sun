package com.erwannl.sixhours

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch
import sixhours.Heard
import sixhours.LAST_LETTER
import sixhours.Letter
import sixhours.Season
import sixhours.Thing
import sixhours.clue
import sixhours.clueByEye
import sixhours.clueOfSeat
import sixhours.inWords
import sixhours.whereTo

private const val DAY_IN_SECONDS = 9.0

// Any larger and the edge of the volume cuts it.
val PANEL_WIDTH = 620.dp
val PANEL_HEIGHT = 640.dp
val PANEL_PAD = 22.dp
private val GAP = 10.dp

/** The lowest that anything to press may be: from where the page is read, 2.5 degrees. */
val TARGET = 62.dp
val PAGE_WIDTH: Dp = PANEL_WIDTH - PANEL_PAD * 2

/** The page beside the garden. It keeps its size, so that nothing moves away under the player's eyes. */
@Composable
fun Panel(game: Game, steps: FirstSteps, opening: Boolean = false, chosen: Thing? = null, asking: Asking = Asking.NOBODY, onTour: (() -> Unit)? = null, onVisit: (() -> Unit)? = null, onSeeAs: (Thing) -> Unit = {}, onStepInside: (() -> Unit)? = null) {
    var picking by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var ownPage by remember { mutableStateOf(OwnPage.BEDS) }
    var book by remember { mutableStateOf<Letter?>(null) }
    LaunchedEffect(steps) { steps.watch { playing } }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        if (playTheDay(game)) {
            steps.sawTheDay()
            game.dayAtTable()
        }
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
            else if (picking) Picker(game, opening, onTour, onVisit, onLetters = { book = game.found.find { it == game.letter } ?: game.found.lastOrNull() }) { picking = false }
            else {
                Header(game, bare = steps.inGarden, opening, onTour, onVisit, onStepInside) { picking = true }
                if (steps.inGarden) {
                    FirstLesson(steps, Modifier.weight(1f))
                    return@Column
                }
                if (game.own) OwnGardenPages(game, ownPage, asking) { ownPage = it }
                else {
                    SeasonTabs(game)
                    // The first garden waits for its last step, and nobody is hurried while something is in hand.
                    if (game.solved && !game.placing && !steps.showing) {
                        Solved(game, onSeeAs = { if (!opening) onSeeAs(it) }) { if (game.lastLetterWaits) book = LAST_LETTER else if (game.isLast) picking = true else game.open(game.levelIndex + 1) }
                    } else {
                        Message(game, steps, chosen)
                        Beds(game, asking) { if (!opening) onSeeAs(it) }
                    }
                }
                DayRuler(
                    game.sun,
                    game.dayShown,
                    { game.hourOnPage },
                    game.level.nap?.hours ?: NOON.takeIf { game.level.seat != null },
                    play = { place -> PlayDay(game, playing, wanted = !playing && !game.solved && (steps.reading || game.nothingToMove), place) { playing = !playing } },
                ) {
                    playing = false
                    game.showHour(it)
                }
                Tools(game)
            }
        }
    }
}

/** The page while it is turned: the garden that it is about is not there yet. Nothing can be pressed on it. */
@Composable
fun BlankPage() =
    Box(Modifier.width(PANEL_WIDTH).height(PANEL_HEIGHT).page().onAnyTouch(blocked = { true }) {}, contentAlignment = Alignment.Center) {
        Sketch(SUN, Modifier.size(96.dp).alpha(NOT_NOW), Brass)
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
    onVisit: (() -> Unit)?,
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
            Sentence(level.title, weight = FontWeight.Bold, lines = 1, largest = 32, smallest = 24, book = true)
        }
        if (bare) {
            // At the very first start, beside the first lesson: whoever wants to play just goes on.
            onVisit?.let { TakeVisit(it) }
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
            if (opening) "Opening\nthe garden" else "Step into\nthe garden",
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
        chosen != null && chosen.id != hint?.thingId -> Sentence(chosen.inWords(game.daysNow, game.level.nap?.refusal?.takeIf { game.guarded(chosen.id) }), weight = FontWeight.SemiBold)
        hint != null ->
            Row(
                Modifier.fillMaxWidth().card(paper = LeafPale, edge = Leaf, edgeWidth = 2.dp).padding(horizontal = 14.dp, vertical = if (game.fewLines < 3) 3.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sketch(HINT, Modifier.size(36.dp), Leaf)
                val words = if (game.placeShown) remember(hint, game.garden) { hint.whereTo(game.level, game.garden) } else if (game.uncounted) hint.clueByEye(game.garden, game.days, lived = game.dayCount.knows(game.garden[hint.thingId])) else game.level.clueOfSeat(hint, game.garden) ?: hint.clue(game.garden, game.days)
                Sentence(words + game.whenToMove(hint.thingId), weight = FontWeight.SemiBold, lines = game.fewLines)
            }
        game.nothingToMove -> Sentence(ALL_IN_PLACE, color = Leaf, weight = FontWeight.Bold)
        game.onlyShadows -> Sentence(ONLY_SHADOWS, color = BrassInk, weight = FontWeight.Bold)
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
    val happy = game.happy.count { it.first == season } == beds && !game.placing
    val ink = if (shown) PaperLight else Ink
    Row(
        modifier.height(TARGET).press(season.label, paper = if (shown) Ink else PaperLight) { game.show(season) },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(if (happy) CHECK else NOT_YET, Modifier.size(22.dp), ink)
        Words(season.label, 22, color = ink, weight = FontWeight.Bold)
        Words(if (game.placing) NOT_NOW_SAID else if (happy) "happy" else "not yet", 22, color = ink)
    }
}

/** Which bed the player asks about, on the page as on its sign: only of that one the hours are told. */
class Asking(val bed: () -> String?, val toggle: (String) -> Unit) {
    companion object {
        val NOBODY = Asking({ null }, {})
    }
}

/** The beds share the room between the message and the ruler, and say as much as fits in it. */
@Composable
fun ColumnScope.Beds(game: Game, asking: Asking = Asking.NOBODY, onSit: (Thing) -> Unit = {}) =
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val beds = game.daysNow
        if (beds.isEmpty()) return@BoxWithConstraints
        val gap = 8.dp
        val cards = beds.size + if (game.level.seat == null) 0 else 1
        val each = (maxHeight - gap * (cards - 1)) / cards
        val detail = Detail.fitting(each)
        val height = minOf(each, if (detail == Detail.LARGE) 230.dp else 136.dp)
        val shown = game.dayShown
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            beds.forEach { (bed, day) ->
                val crop = bed.crop ?: return@forEach
                val asked = asking.bed() == bed.id
                val ask = { asking.toggle(bed.id) }
                if (game.uncounted) UncountedCard(crop, game.fares(bed), Modifier.height(height).clickable(onClick = ask), asked) { onSit(bed) }
                else if (!asked) QuietCard(crop, Mood.of(crop, day.hours).takeUnless { game.placing }, detail, Modifier.height(height), ask)
                else BedCard(bed, day, game.sun, shown, { game.hourOnPage }, detail, Modifier.height(height), waits = game.placing, onAsk = ask)
            }
            if (game.level.seat != null) SeatCard(game.seatShaded.takeUnless { game.placing }, Modifier.height(height))
        }
    }

/** The hour, and what lets the day go by. [wanted] puts a thick ring around it. */
@Composable
private fun PlayDay(game: Game, playing: Boolean, wanted: Boolean, modifier: Modifier, onPlay: () -> Unit) {
    val can = game.sun.dayLength > 0
    val name = if (playing) "Stop" else "Play"
    Column(
        modifier.alpha(if (can) 1f else NOT_NOW).press(if (playing) name else "Play the day", edge = Leaf, edgeWidth = if (wanted) 5.dp else 2.dp, enabled = can, onClick = onPlay),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Words(clock(game.hourOnPage), 26, weight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Sketch(if (playing) STOP else PLAY, Modifier.size(22.dp), Leaf)
            Words(name, 22, color = Leaf, weight = FontWeight.Bold)
        }
    }
}

/** What helps, and only while it can. The table itself is turned by its edge, so all that is needed for that is to know it. */
@Composable
private fun Tools(game: Game) {
    val changed = game.garden != game.level.garden || game.moves > 0
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (game.canUndo) SmallTool(UNDO, "Undo") { game.undo() }
        if (changed) SmallTool(PUT_BACK, "Reset") { game.restart() }
        // Once the table has been turned nobody has to say how, and after two gardens there is enough to read.
        if (changed || game.canUndo || game.turnedTable || game.levelIndex > 1) Spacer(Modifier.weight(1f))
        else {
            Sketch(TURN, Modifier.padding(start = 6.dp).size(28.dp), InkSoft)
            Words("Pull the edge to turn it", 22, Modifier.weight(1f), color = InkSoft)
        }
        // Without a goal there is nothing to give a hint about.
        if (!game.own && !game.solved) HintTool(game)
        // Close together: with "Undo", "Reset" and "Where?" beside them there is not a hair to spare.
        Row {
            val context = LocalContext.current
            SmallTool(if (RoomDusk.on) ROOM_ON else ROOM_OFF, if (RoomDusk.on) "The room follows the sun" else "The room stays bright", bare = true) { RoomDusk.turn(context) }
            SmallTool(drawn(game.heard), game.heard.label, bare = true) { game.heard = game.heard.next }
        }
    }
}

/** Waves for everything, a leaf in their place for the garden alone, and a cross for nothing. */
private fun drawn(heard: Heard) =
    when (heard) {
        Heard.EVERYTHING -> SOUND_ON
        Heard.GARDEN -> SOUND_GARDEN
        Heard.NOTHING -> SOUND_OFF
    }

/** First what is wrong, and only then where to put it. */
@Composable
private fun HintTool(game: Game) {
    val scope = rememberCoroutineScope()
    var thinking by remember { mutableStateOf(false) }
    val hinted = game.hint != null
    if (game.placeShown) return SmallTool(CLOSE, "Hide") { game.clearHint() }
    SmallTool(HINT, if (hinted) "Where?" else if (thinking) "Wait..." else "Hint", wanted = hinted, enabled = !thinking) {
        if (hinted) return@SmallTool game.showPlace()
        scope.launch {
            thinking = true
            try {
                game.hint()
            } finally {
                thinking = false
            }
        }
    }
}

/** A low tool, with its name beside it, or [bare] with the drawing alone. */
@Composable
private fun SmallTool(drawing: Drawing, name: String, wanted: Boolean = false, enabled: Boolean = true, bare: Boolean = false, onClick: () -> Unit) =
    Row(
        Modifier.height(TARGET).widthIn(min = TARGET).alpha(if (enabled) 1f else NOT_NOW)
            .press(name, edge = if (wanted) Leaf else if (bare) Color.Transparent else Brass, edgeWidth = if (wanted) 4.dp else 1.dp, enabled = enabled, paper = if (bare) Color.Transparent else PaperLight, onClick = onClick)
            .padding(horizontal = if (bare) 0.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(drawing, Modifier.size(28.dp), if (bare) InkSoft else Ink)
        if (!bare) Words(name, 24, weight = FontWeight.SemiBold)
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

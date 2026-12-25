package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import sixhours.BedDay
import sixhours.Crop
import sixhours.DAYS
import sixhours.Kind
import sixhours.LANDMARKS
import sixhours.LATITUDES
import sixhours.MOST_THINGS
import sixhours.OWN_TITLE
import sixhours.Place
import sixhours.Sun
import sixhours.Thing
import sixhours.add
import sixhours.corner
import sixhours.stepDay
import sixhours.stepLatitude
import sixhours.tidyLatitude

/** The four pages about the player's own garden. */
enum class OwnPage(val title: String, val share: Float) {
    BEDS("Hours", 1f),
    WHERE("Place and day", 1.55f),
    PUT_IN("Put in", 1f),
    TAKE_OUT("Take out", 1.15f),
}

private val GAP = 8.dp

/** Takes the place of the brief and the beds when the garden is the player's own. */
@Composable
fun ColumnScope.OwnGardenPages(game: Game, page: OwnPage, onPage: (OwnPage) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
        OwnPage.entries.forEach { PageTab(it, shown = it == page, Modifier.weight(it.share)) { onPage(it) } }
    }
    when (page) {
        OwnPage.BEDS -> OwnBeds(game)
        OwnPage.WHERE -> WhereAndWhen(game, Modifier.weight(1f))
        OwnPage.PUT_IN -> Shelf(game, Modifier.weight(1f))
        OwnPage.TAKE_OUT -> Standing(game, Modifier.weight(1f))
    }
}

/** The open page is written light on dark, like the date on show in a garden with two of them. */
@Composable
private fun PageTab(page: OwnPage, shown: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Row(
        modifier.height(60.dp).press(page.title + if (shown) ", open" else "", paper = if (shown) Ink else PaperLight, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(page.title, 22, Modifier.weight(1f), color = if (shown) PaperLight else Ink, weight = FontWeight.Bold, align = TextAlign.Center)
    }

private const val FULL_CARDS = 4
private const val SMALL_ACROSS = 3

/** The hours of every bed: in full while there are few, and in short when there are many. */
@Composable
private fun ColumnScope.OwnBeds(game: Game) {
    val beds = game.days.getValue(game.season)
    if (beds.size <= 1) Words(game.level.brief, 22, lines = 3)
    if (beds.size in 1..FULL_CARDS) Beds(game)
    else if (beds.isEmpty()) {
        Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Sketch(drawingOf(Crop.TOMATO), Modifier.size(64.dp))
            Words("No beds yet", 28, weight = FontWeight.Bold, book = true)
            Words("Put one in, and read here how much sun it gets.", 22, color = InkSoft)
        }
    } else Grid(beds, Modifier.weight(1f)) { (bed, day), modifier -> SmallBed(bed, day, modifier) }
}

/** Three across, and as many rows of the same height as it takes. A short last row keeps its places as wide. */
@Composable
private fun <T> Grid(items: List<T>, modifier: Modifier, rows: Int = (items.size + SMALL_ACROSS - 1) / SMALL_ACROSS, item: @Composable (T, Modifier) -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GAP)) {
        val lines = items.chunked(SMALL_ACROSS)
        repeat(rows) { line ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                val here = lines.getOrNull(line).orEmpty()
                here.forEach { item(it, Modifier.weight(1f).fillMaxHeight()) }
                repeat(SMALL_ACROSS - here.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

@Composable
private fun SmallBed(bed: Thing, day: BedDay, modifier: Modifier) {
    val crop = bed.crop ?: return
    val mood = Mood.of(crop, day.hours)
    val happy = mood == Mood.HAPPY
    Row(
        modifier.card(edge = if (happy) Leaf else Brass.copy(alpha = 0.6f), edgeWidth = if (happy) 2.dp else 1.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(drawingOf(crop), Modifier.size(46.dp))
        Column {
            Words(hours(day), 22, color = mood.color, weight = FontWeight.Bold)
            MoodWords(mood, 20)
        }
    }
}

/** Where on earth the garden is, and what day it is there. */
@Composable
private fun WhereAndWhen(game: Game, modifier: Modifier) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GAP)) {
        val latitude = game.level.place.latitude
        val day = game.season.dayOfYear
        Choice(
            game.level.place.label,
            aside = noonInWords(game.sun),
            less = "One degree south" to { game.setLatitude(stepLatitude(latitude, -1)) },
            more = "One degree north" to { game.setLatitude(stepLatitude(latitude, 1)) },
            modifier = Modifier.weight(1.2f),
        ) {
            LatitudeSlider(latitude) { game.setLatitude(it) }
        }
        Choice(
            game.season.label,
            aside = dayInWords(game.sun),
            less = "The day before" to { game.setDay(stepDay(day, -1)) },
            more = "The day after" to { game.setDay(stepDay(day, 1)) },
            modifier = Modifier.weight(1f),
        ) {
            DaySlider(day) { game.setDay(it) }
        }
    }

fun noonInWords(sun: Sun): String {
    val degrees = Math.toDegrees(noonHeight(sun)).roundToInt()
    return when {
        sun.dayLength == 0.0 -> "the noon sun stays down"
        degrees < 1 -> "the noon sun is under 1° high"
        else -> "the noon sun is $degrees° high"
    }
}

fun dayInWords(sun: Sun) =
    when {
        sun.neverSets -> "the sun never sets"
        sun.dayLength == 0.0 -> "the sun never rises"
        else -> "${oneDigit(sun.dayLength)} h from sunrise to sunset"
    }

/** A slider with its value above it, and a button at each end for the smallest step. */
@Composable
private fun Choice(
    value: String,
    aside: String,
    less: Pair<String, () -> Unit>,
    more: Pair<String, () -> Unit>,
    modifier: Modifier,
    slider: @Composable () -> Unit,
) =
    Column(modifier.fillMaxWidth().card().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(value, 26, Modifier.weight(1f), weight = FontWeight.Bold, book = true)
            Words(aside, 20, color = InkSoft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton(MINUS, less)
            Box(Modifier.width(SLIDER)) { slider() }
            StepButton(PLUS, more)
        }
    }

@Composable
private fun StepButton(drawing: Drawing, step: Pair<String, () -> Unit>) =
    Box(Modifier.size(60.dp).press(step.first, onClick = step.second), contentAlignment = Alignment.Center) {
        Sketch(drawing, Modifier.size(28.dp))
    }

/** The width of both sliders: the page less the edges of the card, the buttons and the gaps beside them. */
private val SLIDER = PAGE_WIDTH - 20.dp - 120.dp - 24.dp

/** A hand or a ray that slides along the width, from 0 to 1. */
@Composable
private fun Modifier.slides(onPart: (Double) -> Unit): Modifier {
    // A slide must outlive the drawing of each new value.
    val show by rememberUpdatedState(onPart)
    return pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> show(change.position.x.toDouble() / size.width) } }
}

private val SPAN = LATITUDES.endInclusive - LATITUDES.start

/** How far along the slider a latitude is, from 0 in the south to 1 in the north. */
private fun along(latitude: Double) = ((latitude - LATITUDES.start) / SPAN).toFloat()

/** Neighbours take turns above and below the line, or their names would run into each other. */
private fun above(index: Int) = index % 2 == 0

/** Toulon and Tromsø share a side, and Toulon has the room to give way. */
private fun nudge(place: Place) = if (place.name == "Toulon") (-14).dp else 0.dp

private val Place.name
    get() = label.substringBefore(",")

/** South on the left, north on the right, and the places of the other gardens where they really are. */
@Composable
private fun LatitudeSlider(latitude: Double, onLatitude: (Double) -> Unit) {
    val show by rememberUpdatedState(onLatitude)
    fun near(part: Double) = tidyLatitude(LATITUDES.start + part * SPAN, reach = 1.5)
    Box(
        Modifier.width(SLIDER)
            .height(88.dp)
            .slides { show(near(it)) }
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    val part = at.x / size.width
                    // On the line it is a latitude that is asked for, and beside it a name.
                    val beside = abs(at.y - size.height / 2) > 18.dp.toPx()
                    val named = LANDMARKS.filterIndexed { i, _ -> above(i) == at.y < size.height / 2 }
                    show(if (beside) named.minBy { abs(along(it.latitude) - part) }.latitude else near(part.toDouble()))
                }
            }
    ) {
        LANDMARKS.forEachIndexed { i, place ->
            val here = place.latitude == latitude
            val left = SLIDER * along(place.latitude) - 60.dp + nudge(place)
            Box(Modifier.offset(left, if (above(i)) 0.dp else 62.dp).width(120.dp), Alignment.Center) {
                Words(place.name, 20, color = if (here) Leaf else InkSoft, weight = if (here) FontWeight.Bold else FontWeight.Medium)
            }
        }
        Canvas(Modifier.width(SLIDER).height(88.dp)) {
            rail()
            LANDMARKS.forEachIndexed { i, place ->
                val x = along(place.latitude) * size.width
                drawLine(BrassInk, Offset(x, center.y), Offset(x, center.y + (if (above(i)) -17 else 17).dp.toPx()), 2.dp.toPx())
            }
            knob(along(latitude))
        }
    }
}

/** The first letters of the months stand under their middle. */
@Composable
private fun DaySlider(day: Int, onDay: (Int) -> Unit) {
    val show by rememberUpdatedState(onDay)
    fun near(part: Double) = (part * DAYS.last).toInt() + 1
    Box(
        Modifier.width(SLIDER)
            .height(64.dp)
            .slides { show(near(it)) }
            .pointerInput(Unit) { detectTapGestures { show(near(it.x.toDouble() / size.width)) } }
    ) {
        Row(Modifier.offset(y = 38.dp).width(SLIDER)) {
            "JFMAMJJASOND".forEach { Words(it.toString(), 20, Modifier.weight(1f), color = InkSoft, align = TextAlign.Center) }
        }
        Canvas(Modifier.width(SLIDER).height(40.dp)) {
            rail()
            for (month in 0..12) {
                val x = size.width * month / 12
                drawLine(BrassInk, Offset(x, center.y - 6.dp.toPx()), Offset(x, center.y + 6.dp.toPx()), 2.dp.toPx())
            }
            knob((day - 0.5f) / DAYS.last)
        }
    }
}

private fun DrawScope.rail() = drawLine(Brass, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round)

private fun DrawScope.knob(part: Float) {
    val at = Offset(part * size.width, center.y)
    drawCircle(PaperLight, 16.dp.toPx(), at)
    drawCircle(Ink, 13.dp.toPx(), at)
    drawCircle(SunGold, 9.dp.toPx(), at)
}

/** Everything that can be put in, in the order of the shelf. */
private val GOODS: List<Pair<Kind, Crop?>> =
    listOf(Kind.HOUSE, Kind.SHED, Kind.FENCE, Kind.TREE).map { it to null } + Crop.entries.map { Kind.BED to it }

private const val SHELF_ACROSS = 4

/** One of each kind. What is pressed appears on the free spot nearest to the middle of the garden. */
@Composable
private fun Shelf(game: Game, modifier: Modifier) {
    val garden = game.garden
    val fits = remember(garden) { Kind.entries.filter { garden.add(it) != null }.toSet() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GAP)) {
        GOODS.chunked(SHELF_ACROSS).forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                row.forEach { (kind, crop) ->
                    val open = kind in fits
                    Column(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .alpha(if (open) 1f else 0.45f)
                            .press("Put in: ${nameOf(kind, crop)}", enabled = open) { game.add(kind, crop) },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Sketch(drawingOf(kind, crop), Modifier.size(50.dp))
                        Words(nameOf(kind, crop), 20, weight = FontWeight.SemiBold)
                    }
                }
                val left = SHELF_ACROSS - row.size
                if (left > 0) Words(shelfNote(garden.things.size, fits), 20, Modifier.weight(left + 0.06f).align(Alignment.CenterVertically).padding(start = 6.dp), color = InkSoft, lines = 3)
            }
        }
    }
}

private fun nameOf(kind: Kind, crop: Crop?) = crop?.label ?: kind.label

fun shelfNote(standing: Int, fits: Set<Kind>) =
    when {
        standing >= MOST_THINGS -> "$MOST_THINGS things are all a garden holds. Take one out first."
        fits.size < Kind.entries.size -> "There is no room left for the pale ones."
        else -> "$standing of $MOST_THINGS places taken. New things land near the middle."
    }

/** Everything that stands in the garden, with its corner. A press takes it out, and "Undo" puts it back. */
@Composable
private fun Standing(game: Game, modifier: Modifier) {
    val things = game.garden.things
    if (things.isEmpty()) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Words("An empty lawn", 28, weight = FontWeight.Bold, book = true)
            Words("Nothing here to take out.", 22, color = InkSoft)
        }
        return
    }
    // Always four rows, so that the buttons keep their size while things come and go.
    Grid(things, modifier, rows = MOST_THINGS / SMALL_ACROSS) { thing, place ->
        val name = nameOf(thing.kind, thing.crop)
        Row(
            place.press("Take out: $name, ${thing.corner}") { game.remove(thing.id) }.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sketch(drawingOf(thing.kind, thing.crop), Modifier.size(40.dp))
            Column {
                Words(name, 20, weight = FontWeight.SemiBold)
                Words(thing.corner, 20, color = InkSoft)
            }
        }
    }
}

/** The way into the player's own garden: always open, on every page of the picker. */
@Composable
fun OwnCard(here: Boolean, onOpen: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .height(154.dp)
            .press(OWN_TITLE, paper = LeafPale, edge = Leaf, edgeWidth = if (here) 4.dp else 2.dp, onClick = onOpen)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.width(170.dp).height(118.dp)) {
            val ground = size.height - 4.dp.toPx()
            drawLine(Leaf, Offset(0f, ground), Offset(size.width, ground), 3.dp.toPx(), StrokeCap.Round)
            glowingSun(Offset(30.dp.toPx(), 30.dp.toPx()), 40.dp.toPx(), glow = 0.6f)
            standing(drawingOf(Kind.HOUSE, null), 78.dp.toPx(), 38.dp.toPx(), ground)
            standing(drawingOf(Kind.TREE, null), 62.dp.toPx(), 106.dp.toPx(), ground)
            standing(drawingOf(Crop.SUNFLOWER), 40.dp.toPx(), 4.dp.toPx(), ground)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Words(OWN_TITLE, 28, weight = FontWeight.Bold, book = true)
            Words("Any place on earth, any day, and whatever you want in it.", 20, lines = 2)
            if (here) Words("You are here", 20, color = Leaf, weight = FontWeight.Bold)
        }
    }

/** A drawing whose foot stands on the [ground]. They leave about a tenth free below. */
private fun DrawScope.standing(drawing: Drawing, side: Float, left: Float, ground: Float) =
    translate(left, ground - side * 0.92f) { sketchAt(drawing, side, Ink) }

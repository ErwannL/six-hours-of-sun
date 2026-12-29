package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import sixhours.BedDay
import sixhours.Crop
import sixhours.Sun
import sixhours.Thing
import sixhours.roomToWrite
import sixhours.taste

// All the days on the page stand exactly under each other.
private val MARGIN = 84.dp
private val GAP = 12.dp
private val CARD_PAD = 12.dp
private val DAY = PAGE_WIDTH - CARD_PAD * 2 - MARGIN - GAP

/** The part of the day that the page shows: from the first light to the last on any date of the garden. */
class DayShown(suns: List<Sun>) {
    private val lit = suns.filter { it.dayLength > 0 }
    val from = lit.minOfOrNull { it.sunrise } ?: 0.0
    val to = lit.maxOfOrNull { it.sunrise + it.dayLength } ?: 24.0

    /** Where an [hour] stands along it, from 0 to 1. */
    fun part(hour: Double) = ((hour - from) / (to - from)).toFloat()

    fun hourAt(part: Float) = from + part.coerceIn(0f, 1f) * (to - from)
}

val Game.dayShown
    get() = DayShown(level.seasons.map { Sun(level.place.latitude, it.dayOfYear) })

/** How much room there is for a bed, and how large that lets it write. */
enum class Detail(val height: Dp, val picture: Dp, val title: Int, val wants: Int, val hours: Int, val bar: Dp) {
    SHORT(0.dp, 50.dp, 24, 22, 28, 22.dp),
    FULL(80.dp, 64.dp, 24, 22, 30, 28.dp),
    TALL(112.dp, 72.dp, 28, 22, 44, 34.dp),
    LARGE(170.dp, 84.dp, 34, 26, 60, 46.dp);

    companion object {
        fun fitting(height: Dp) = entries.last { height >= it.height }
    }
}

/** What a bed says about its day, in words, with a drawing that says the same. */
enum class Mood(val words: String, val drawing: Drawing, val color: Color) {
    HAPPY("happy", CHECK, Leaf),
    TOO_LITTLE("too little", MORE, Rust),
    TOO_MUCH("too much", LESS, Rust);

    companion object {
        fun of(crop: Crop, hours: Double) =
            when {
                hours in crop.hours -> HAPPY
                hours < crop.hours.start -> TOO_LITTLE
                else -> TOO_MUCH
            }
    }
}

/** What stands for the hours of a bed while something is carried: the shadow on the lawn is to be read then, not a number. */
internal const val NOT_NOW_SAID = "..."

/** One bed unasked: what grows there, what it asks for in a word, and in another how it fares. A tap tells its hours. */
@Composable
fun QuietCard(crop: Crop, mood: Mood?, detail: Detail, modifier: Modifier = Modifier, onAsk: () -> Unit) =
    Row(
        modifier.fillMaxWidth().bedCard(mood == Mood.HAPPY).clickable(onClickLabel = "Show its hours", onClick = onAsk).padding(horizontal = CARD_PAD),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(MARGIN), contentAlignment = Alignment.Center) { Sketch(drawingOf(crop), Modifier.size(detail.picture)) }
        Column(Modifier.weight(1f)) {
            Words(crop.label, detail.title, weight = FontWeight.Bold, book = true)
            Words(crop.taste, detail.wants, color = InkSoft)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (mood == null) Words(NOT_NOW_SAID, 26, color = InkSoft, weight = FontWeight.Bold) else MoodWords(mood, if (detail == Detail.LARGE) 30 else 26)
            // Where there is room for it, for whoever wants to know more.
            if (detail >= Detail.FULL) Words(ASK_HOURS, 22, color = InkSoft)
        }
    }

internal const val ASK_HOURS = "Tap for its hours"

/** One bed: what grows there, how many hours of sun it gets and whether it likes that, and below it the same day as a bar. While it [waits], neither is told. */
@Composable
fun BedCard(bed: Thing, day: BedDay, sun: Sun, shown: DayShown, hour: () -> Double, detail: Detail, modifier: Modifier = Modifier, waits: Boolean = false, onAsk: () -> Unit = {}) {
    val crop = bed.crop ?: return
    val mood = Mood.of(crop, day.hours)
    val number = if (waits) NOT_NOW_SAID else hours(day)
    val ink = if (waits) InkSoft else mood.color
    Row(
        modifier.fillMaxWidth().bedCard(mood == Mood.HAPPY && !waits).clickable(onClickLabel = "Hide its hours", onClick = onAsk).padding(horizontal = CARD_PAD),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(MARGIN), contentAlignment = Alignment.Center) { Sketch(drawingOf(crop), Modifier.size(detail.picture)) }
        Column(Modifier.width(DAY), verticalArrangement = Arrangement.spacedBy(if (detail == Detail.LARGE) 12.dp else if (detail == Detail.SHORT) 1.dp else 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (detail >= Detail.TALL) {
                    Column(Modifier.weight(1f)) {
                        Words(crop.label, detail.title, weight = FontWeight.Bold, book = true)
                        Words(crop.wants, detail.wants, color = InkSoft)
                    }
                    if (detail == Detail.LARGE) Column(horizontalAlignment = Alignment.End) {
                        Words(number, detail.hours, color = ink, weight = FontWeight.Bold)
                        if (!waits) MoodWords(mood, 24)
                    } else {
                        if (!waits) MoodWords(mood, 22)
                        Words(number, detail.hours, color = ink, weight = FontWeight.Bold)
                    }
                } else {
                    // Strawberries leave less room for what they ask for.
                    val long = crop.label.length > 10
                    Words(crop.label, if (long) 22 else detail.title, weight = FontWeight.Bold, book = true)
                    Words(if (long) crop.wish.replace(" to ", "–") else crop.wish, detail.wants, Modifier.weight(1f), color = InkSoft)
                    if (!waits) MoodWords(mood, 22)
                    Words(number, detail.hours, color = ink, weight = FontWeight.Bold)
                }
            }
            DayStrip(day, sun, shown, hour, detail.bar, waits)
        }
    }
}

/** The paper of whatever has a wish. It turns green when that has come true. */
fun Modifier.bedCard(happy: Boolean) = card(paper = if (happy) HappyPaper else PaperLight, edge = if (happy) Leaf else Color.Transparent, edgeWidth = 2.dp)

private val HappyPaper = Color(0xFFEDF3DB)

@Composable
fun MoodWords(mood: Mood, size: Int) =
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Sketch(mood.drawing, Modifier.size(size.dp), mood.color)
        Words(mood.words, size, color = mood.color, weight = FontWeight.Bold)
    }

fun hours(day: BedDay) = "${oneDigit(day.hours)} h"

/** The day of a bed, from sunrise to sunset: gold as high as the share of the bed in the sun, and in the shade the name of what throws it. */
@Composable
private fun DayStrip(day: BedDay, sun: Sun, shown: DayShown, hour: () -> Double, height: Dp, waits: Boolean) {
    val measurer = rememberTextMeasurer()
    val names =
        remember(day, height) {
            // A low bar is no higher than its words.
            val size = if (height < 26.dp) 19.sp else 22.sp
            day.thieves.spans.mapNotNull { span ->
                val thief = span.thief?.let(day.thieves::nameOf) ?: return@mapNotNull null
                val room = day.roomToWrite(span) ?: return@mapNotNull null
                room to listOf("the $thief", thief).map { measurer.measure(it, TextStyle(ShadeInk, size, FontWeight.SemiBold), maxLines = 1) }
            }
        }
    Canvas(Modifier.width(DAY).height(height)) {
        fun at(hour: Double) = shown.part(hour) * size.width
        val rise = at(sun.sunrise)
        val set = at(sun.sunrise + sun.dayLength)
        val round = CornerRadius(8.dp.toPx())
        val whole = Path().apply { addRoundRect(RoundRect(rise, 0f, set, size.height, round)) }
        // Night is no part of it, so that nobody takes it for shade.
        clipPath(whole) {
            drawRect(if (waits) PaperDeep else Shade, Offset(rise, 0f), Size(set - rise, size.height))
            if (!waits) for (h in floor(shown.from).toInt() until ceil(shown.to).toInt()) {
                // The sun rises and sets within an hour, and what is missing of that one is night, not shade.
                val light = (minOf(h + 1.0, sun.sunrise + sun.dayLength) - maxOf(h.toDouble(), sun.sunrise)).toFloat()
                if (light <= 0) continue
                val share = (day.byHour[h % 24].toFloat() / light).coerceAtMost(1f)
                if (share <= 0) continue
                val top = size.height * (1 - share)
                // A hair wider, or a thin line of shade shines through between two hours.
                drawRect(SunGold, Offset(at(h.toDouble()), top), Size(at(h + 1.0) - at(h.toDouble()) + 1, size.height - top))
            }
        }
        // Read while drawing, so that a sun on the move only redraws.
        val now = at(hour())
        if (!waits) for ((room, words) in names) {
            // The line of the hour must not cross a name out: the name stands on one side of it, or waits until it has gone by.
            val from = at(room.start)
            val to = at(room.endInclusive)
            val sides = if (now in from..to) listOf(from to now - 3.dp.toPx(), now + 3.dp.toPx() to to).sortedByDescending { (a, b) -> b - a } else listOf(from to to)
            val (left, right) = sides.first()
            val fits = words.firstOrNull { it.size.width + 8.dp.toPx() <= right - left } ?: continue
            drawText(fits, topLeft = Offset(left + (right - left - fits.size.width) / 2, (size.height - fits.size.height) / 2))
        }
        // The hour on show, the same line through every bed.
        drawLine(PaperLight, Offset(now, 0f), Offset(now, size.height), 6.dp.toPx())
        drawLine(Ink, Offset(now, 0f), Offset(now, size.height), 3.dp.toPx())
    }
}

/** The shade on the bar, and its colour for words, dark enough to be read there and on paper. */
private val Shade = Color(0xFFD5DBE8)
internal val ShadeInk = Color(0xFF3F5590)

/** The day itself, with its sunrise and its sunset, and before it [play]. The sun on it can be slid, like the one above the garden. */
@Composable
fun DayRuler(sun: Sun, shown: DayShown, hour: () -> Double, asleep: ClosedFloatingPointRange<Double>? = null, play: @Composable (Modifier) -> Unit, onHour: (Double) -> Unit) {
    // A slide must outlive the drawing of each new hour.
    val show by rememberUpdatedState(onHour)
    val days by rememberUpdatedState(shown)
    // Past the end, a day without a sunset would begin again and the knob jump to the other side.
    fun slide(x: Float, width: Int) = show(days.hourAt(x / width).coerceIn(0.0, 23.99))
    Row(
        Modifier.padding(horizontal = CARD_PAD).height(RULER),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        play(Modifier.width(MARGIN).height(RULER))
        Box(
            Modifier.width(DAY)
                .height(RULER)
                .pointerInput(Unit) { detectTapGestures { slide(it.x, size.width) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> slide(change.position.x, size.width) }
                }
        ) {
            Canvas(Modifier.width(DAY).height(KNOB)) {
                val y = size.height / 2
                val knob = KNOB.toPx()
                fun at(hour: Double) = shown.part(hour) * size.width
                drawLine(Brass, Offset(at(sun.sunrise), y), Offset(at(sun.sunrise + sun.dayLength), y), 4.dp.toPx(), StrokeCap.Round)
                asleep?.let { drawLine(Leaf, Offset(at(it.start), y), Offset(at(it.endInclusive), y), 14.dp.toPx()) }
                val here = Offset(at(hour()).coerceIn(knob / 2, size.width - knob / 2), y)
                drawCircle(PaperLight, knob / 2, here)
                drawCircle(Brass, knob / 2 - 1.dp.toPx(), here, style = Stroke(2.dp.toPx()))
                translate(here.x - knob * 0.4f, y - knob * 0.4f) {
                    sketchAt(SUN, knob * 0.8f, BrassInk)
                    drawCircle(SunGold, knob * 0.136f, Offset(knob * 0.4f, knob * 0.4f))
                }
            }
            when {
                sun.neverSets -> Edge("The sun never sets", 0.5f)
                sun.dayLength == 0.0 -> Edge("The sun never rises", 0.5f)
                else -> {
                    // In a short winter's day the two names step aside for each other.
                    val middle = shown.part(12.0)
                    val apart = maxOf(shown.part(sun.sunset) - middle, EDGE / 2 / DAY)
                    Edge("Sunrise ${clock(sun.sunrise)}", middle - apart)
                    Edge("Sunset ${clock(sun.sunset)}", middle + apart)
                }
            }
        }
    }
}

private val RULER = 76.dp
private val KNOB = 44.dp
private val EDGE = 140.dp

/** The name of a moment, under it, but never off the ruler. */
@Composable
private fun Edge(words: String, part: Float) {
    val width = if (part == 0.5f) 220.dp else EDGE
    val left = (DAY * part - width / 2).coerceIn(0.dp, DAY - width)
    Box(Modifier.offset(left, KNOB + 2.dp).width(width), contentAlignment = if (left <= 0.dp) Alignment.CenterStart else if (left >= DAY - width) Alignment.CenterEnd else Alignment.Center) {
        Words(words, 22, color = InkSoft)
    }
}

fun clock(hour: Double): String {
    val minutes = (hour * 60).toInt()
    return "%d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
}

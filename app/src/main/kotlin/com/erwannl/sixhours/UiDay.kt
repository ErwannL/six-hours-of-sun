package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import sixhours.BedDay
import sixhours.Crop
import sixhours.Sun
import sixhours.Thing
import sixhours.roomToWrite

// All the days on the page stand exactly under each other: midnight is on the left, midnight on the right.
private val MARGIN = 68.dp
private val GAP = 12.dp
private val CARD_PAD = 12.dp
private val DAY = PAGE_WIDTH - CARD_PAD * 2 - MARGIN - GAP

/** How much of a bed's day there is room to tell. */
enum class Detail(val height: Dp) {
    SHORT(58.dp),
    FULL(80.dp),
    LARGE(190.dp);

    companion object {
        fun fitting(height: Dp) = entries.last { height >= it.height || it == SHORT }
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

/** One bed: what grows there, when the sun reaches it, and how that adds up against what it asks for. */
@Composable
fun BedCard(bed: Thing, day: BedDay, sun: Sun, hour: () -> Double, detail: Detail, modifier: Modifier = Modifier) {
    val crop = bed.crop ?: return
    val mood = Mood.of(crop, day.hours)
    val card =
        modifier
            .fillMaxWidth()
            .card(edge = if (mood == Mood.HAPPY) Leaf else Brass.copy(alpha = 0.6f), edgeWidth = if (mood == Mood.HAPPY) 2.dp else 1.dp)
            .padding(horizontal = CARD_PAD)
    if (detail == Detail.LARGE) {
        Column(card, verticalArrangement = Arrangement.SpaceEvenly) {
            Line({ Sketch(drawingOf(crop), Modifier.size(68.dp)) }) {
                Column(Modifier.weight(1f)) {
                    Words(crop.label, 28, weight = FontWeight.Bold, book = true)
                    Words(crop.wants, 22, color = InkSoft)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Words(hours(day), 32, color = mood.color, weight = FontWeight.Bold)
                    MoodWords(mood, 22)
                }
            }
            Line({ Words("When", 22, color = InkSoft) }) { DayStrip(day, sun, hour, 34.dp) }
            Line({ Words("Total", 22, color = InkSoft) }) { TotalStrip(crop, day, sun, 26.dp) }
        }
    } else {
        Row(card, horizontalArrangement = Arrangement.spacedBy(GAP), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(MARGIN), contentAlignment = Alignment.Center) {
                Sketch(drawingOf(crop), Modifier.size(if (detail == Detail.FULL) 66.dp else 50.dp))
            }
            Column(Modifier.width(DAY), verticalArrangement = Arrangement.spacedBy(if (detail == Detail.FULL) 4.dp else 0.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Strawberries leave less room for what they ask for.
                    Words(crop.label, if (crop.label.length > 10) 22 else 24, weight = FontWeight.Bold, book = true)
                    Words(crop.wish, 22, Modifier.weight(1f), color = InkSoft)
                    Words(hours(day), 24, color = mood.color, weight = FontWeight.Bold)
                    MoodWords(mood, 22)
                }
                DayStrip(day, sun, hour, 24.dp)
                if (detail == Detail.FULL) TotalStrip(crop, day, sun, 16.dp)
            }
        }
    }
}

@Composable
private fun Line(margin: @Composable () -> Unit, day: @Composable RowScope.() -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(MARGIN), contentAlignment = Alignment.Center) { margin() }
        Row(Modifier.padding(start = GAP).width(DAY), verticalAlignment = Alignment.CenterVertically, content = day)
    }

@Composable
fun MoodWords(mood: Mood, size: Int) =
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Sketch(mood.drawing, Modifier.size(size.dp), mood.color)
        Words(mood.words, size, color = mood.color, weight = FontWeight.Bold)
    }

fun hours(day: BedDay) = "${oneDigit(day.hours)} h"

/** The day of a bed from midnight to midnight: a column for each hour, as high as the share of the bed in the sun. */
@Composable
private fun DayStrip(day: BedDay, sun: Sun, hour: () -> Double, height: Dp) {
    val measurer = rememberTextMeasurer()
    // Who takes the light, written into the empty stretches where there is room.
    val names =
        remember(day, height) {
            day.thieves.spans.mapNotNull { span ->
                val thief = span.thief?.let(day.thieves::nameOf) ?: return@mapNotNull null
                val room = day.roomToWrite(span) ?: return@mapNotNull null
                room to listOf("the $thief", thief).map { measurer.measure(it, TextStyle(ShadeInk, STRIP_WORDS, FontWeight.SemiBold), maxLines = 1) }
            }
        }
    Canvas(Modifier.width(DAY).height(height)) {
        val round = CornerRadius(5.dp.toPx())
        val rise = at(sun.sunrise)
        val set = at(sun.sunset)
        drawRoundRect(Paper, cornerRadius = round)
        clipRect(left = rise, right = set) {
            day.byHour.forEachIndexed { h, share ->
                if (share <= 0) return@forEachIndexed
                val top = size.height * (1 - share.toFloat())
                val width = size.width / 24
                drawRect(SunGold, Offset(h * width, top), Size(width, size.height - top))
                drawLine(BrassInk, Offset(h * width, top + 1), Offset((h + 1) * width, top + 1), 2.dp.toPx())
            }
        }
        // Read while drawing, so that a sun on the move only redraws.
        val now = at(hour())
        for ((room, words) in names) {
            // The line of the hour must not cross a name out: the name stands on one side of it, or waits until it has gone by.
            val from = at(room.start)
            val to = at(room.endInclusive)
            val sides = if (now in from..to) listOf(from to now - 3.dp.toPx(), now + 3.dp.toPx() to to).sortedByDescending { (a, b) -> b - a } else listOf(from to to)
            val (left, right) = sides.first()
            val fits = words.firstOrNull { it.size.width + 8.dp.toPx() <= right - left } ?: continue
            drawText(fits, topLeft = Offset(left + (right - left - fits.size.width) / 2, (size.height - fits.size.height) / 2))
        }
        night(0f, rise)
        night(set, size.width)
        drawRoundRect(BrassInk, cornerRadius = round, style = Stroke(1.dp.toPx()))
        // The hour on show, the same line through every bed.
        drawLine(PaperLight, Offset(now, 0f), Offset(now, size.height), 6.dp.toPx())
        drawLine(Ink, Offset(now, 0f), Offset(now, size.height), 3.dp.toPx())
    }
}

/** The colour of the shade, dark enough to be read on paper. The strip of a small card is no higher than these words. */
internal val ShadeInk = Color(0xFF3F5590)
private val STRIP_WORDS = 20.sp

/** Night is hatched, so that it never looks like shade. */
private fun DrawScope.night(from: Float, to: Float) =
    clipRect(left = from, right = to) {
        drawRect(Night.copy(alpha = 0.30f))
        val step = 7.dp.toPx()
        var x = from - size.height
        while (x < to) {
            drawLine(Night, Offset(x, size.height), Offset(x + size.height, 0f), 1.dp.toPx())
            x += step
        }
    }

/** The hours added up from left to right, against the green stretch where the crop is happy. */
@Composable
private fun TotalStrip(crop: Crop, day: BedDay, sun: Sun, height: Dp) =
    Canvas(Modifier.width(DAY).height(height)) {
        // A full day is the longest a bed can get, and always fits.
        val most = maxOf(sun.dayLength, 12.0)
        fun x(hours: Double) = (hours / most * size.width).toFloat().coerceIn(0f, size.width)
        val from = x(crop.hours.start)
        val to = x(crop.hours.endInclusive)
        val middle = size.height / 2
        drawRect(LeafPale, Offset(from, 0f), Size(to - from, size.height))
        for (h in 0..most.toInt()) {
            drawLine(InkSoft, Offset(x(h.toDouble()), size.height), Offset(x(h.toDouble()), size.height * 0.72f), 1.dp.toPx())
        }
        drawLine(SunGold, Offset(4.dp.toPx(), middle), Offset(maxOf(x(day.hours), 4.dp.toPx()), middle), 8.dp.toPx(), StrokeCap.Round)
        // The two ends of what it wants, like brackets.
        fun bracket(x: Float, inward: Float) {
            val path = Path().apply {
                moveTo(x + inward, 1f)
                lineTo(x, 1f)
                lineTo(x, size.height - 1)
                lineTo(x + inward, size.height - 1)
            }
            drawPath(path, Leaf, style = Stroke(3.dp.toPx()))
        }
        val lip = 7.dp.toPx()
        bracket(from.coerceAtLeast(1.5f), lip)
        if (crop.hours.endInclusive < most) bracket(to, -lip)
        val end = x(day.hours).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
        drawCircle(Ink, 7.dp.toPx(), Offset(end, middle))
        drawCircle(SunGold, 4.dp.toPx(), Offset(end, middle))
    }

/** The day itself, with its sunrise and its sunset. The sun on it can be slid, like the one above the garden. */
@Composable
fun DayRuler(sun: Sun, hour: () -> Double, asleep: ClosedFloatingPointRange<Double>? = null, onHour: (Double) -> Unit) {
    // A slide must outlive the drawing of each new hour.
    val show by rememberUpdatedState(onHour)
    // Past the end, a day without a sunset would begin again and the knob jump to the other side.
    fun slide(x: Float, width: Int) = show((x / width * 24.0).coerceIn(0.0, 23.99))
    Row(
        Modifier.padding(horizontal = CARD_PAD).height(60.dp),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(clock(hour()), 24, Modifier.width(MARGIN), weight = FontWeight.Bold, align = TextAlign.Center)
        Box(
            Modifier.width(DAY)
                .height(60.dp)
                .pointerInput(Unit) { detectTapGestures { slide(it.x, size.width) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> slide(change.position.x, size.width) }
                }
        ) {
            Canvas(Modifier.width(DAY).height(32.dp)) {
                val y = size.height / 2
                val dots = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))
                drawLine(InkSoft, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), pathEffect = dots)
                drawLine(Brass, Offset(at(sun.sunrise), y), Offset(at(sun.sunset), y), 4.dp.toPx(), StrokeCap.Round)
                asleep?.let { drawLine(Leaf, Offset(at(it.start), y), Offset(at(it.endInclusive), y), 12.dp.toPx()) }
                for (h in 0..24) {
                    val long = if (h % 6 == 0) 8.dp.toPx() else 4.dp.toPx()
                    drawLine(InkSoft, Offset(at(h.toDouble()), y - long), Offset(at(h.toDouble()), y + long), 1.dp.toPx())
                }
                val knob = 32.dp.toPx()
                drawCircle(PaperLight, knob / 2, Offset(at(hour()), y))
                translate(at(hour()) - knob / 2, y - knob / 2) {
                    sketchAt(SUN, knob, BrassInk)
                    drawCircle(SunGold, knob * 0.17f, Offset(knob / 2, knob / 2))
                }
            }
            when {
                sun.neverSets -> Edge("The sun never sets", 12.0)
                sun.dayLength == 0.0 -> Edge("The sun never rises", 12.0)
                else -> {
                    // In a short winter's day the two names step aside for each other. Noon stays halfway.
                    val apart = maxOf(sun.dayLength / 2, 24.0 * (EDGE / 2 / DAY))
                    Edge("Sunrise ${clock(sun.sunrise)}", 12 - apart)
                    Edge("Sunset ${clock(sun.sunset)}", 12 + apart)
                }
            }
        }
    }
}

private val EDGE = 140.dp

/** The name of a moment, under it, but never off the ruler. */
@Composable
private fun Edge(words: String, hour: Double) {
    val width = if (hour == 12.0) 220.dp else EDGE
    val left = (DAY * (hour / 24).toFloat() - width / 2).coerceIn(0.dp, DAY - width)
    Box(Modifier.offset(left, 32.dp).width(width), contentAlignment = Alignment.Center) {
        Words(words, 22, color = InkSoft)
    }
}

private fun DrawScope.at(hour: Double) = (hour / 24 * size.width).toFloat()

fun clock(hour: Double): String {
    val minutes = (hour * 60).toInt()
    return "%d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
}

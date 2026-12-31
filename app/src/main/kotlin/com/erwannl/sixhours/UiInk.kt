package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.pico.spatial.ui.design.LocalTextStyle
import com.pico.spatial.ui.design.Text
import sixhours.Crop
import sixhours.Kind

// The colours of a garden almanac. Every text colour stands at least 4.5:1 above every paper it is used on.
val Paper = Color(0xFFF3EAD3)
val PaperLight = Color(0xFFFCF7EA)
val PaperDeep = Color(0xFFE3D5B4)
val Ink = Color(0xFF2B2A20)
val InkSoft = Color(0xFF5A5240)
val Brass = Color(0xFFA87B26)
val BrassInk = Color(0xFF73500F)
val SunGold = Color(0xFFEBAA22)
val Leaf = Color(0xFF37652A)
val LeafPale = Color(0xFFD5E2B8)
val Rust = Color(0xFF933616)
val Night = Color(0xFF46546A)
private val Fruit = Color(0xFFD5492C)
private val Salad = Color(0xFF98BC55)
private val SaladHeart = Color(0xFFCBDE93)
private val Frond = Color(0xFF5E8F45)
private val FrondDark = Color(0xFF45733A)
private val Seeds = Color(0xFF5B3A1B)
private val Wood = Color(0xFFC99A5B)

/** One mark of the pen: an outline in SVG path data, filled or drawn along. */
class Mark(d: String, val color: Color?, val width: Float?) {
    val path by lazy { PathParser().parsePathString(d).toPath() }
}

/** Marks laid over each other in a square, [box] units wide. */
class Drawing(val box: Float, vararg val marks: Mark)

/** A mark without a colour takes the one the drawing is shown in. */
private fun line(d: String, color: Color? = null, width: Float = 2f) = Mark(d, color, width)

private fun fill(d: String, color: Color? = null) = Mark(d, color, null)

fun DrawScope.sketch(drawing: Drawing, tint: Color = Ink) {
    val zoom = size.minDimension / drawing.box
    withTransform({ scale(zoom, zoom, pivot = Offset.Zero) }) {
        for (mark in drawing.marks) {
            val color = mark.color ?: tint
            if (mark.width == null) drawPath(mark.path, color)
            else drawPath(mark.path, color, style = Stroke(mark.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun Sketch(drawing: Drawing, modifier: Modifier, tint: Color = Ink) = Canvas(modifier) { sketch(drawing, tint) }

/** The one way to write on the panel. The titles are in the hand of an old almanac, the rest is plain. */
@Composable
fun Words(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    color: Color = Ink,
    weight: FontWeight = FontWeight.Medium,
    book: Boolean = false,
    lines: Int = 1,
    align: TextAlign = TextAlign.Start,
) =
    Text(
        if (lines > 1) text.together() else text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = if (book) FontFamily.Serif else null,
        lineHeight = (size * 1.26f).sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        style = if (lines > 1) LocalTextStyle.current.merge(EVEN) else LocalTextStyle.current,
    )

/** Lines of about the same length, so that no word is left alone on the last one. */
internal val EVEN = TextStyle(lineBreak = LineBreak.Heading)

/** Something to be read in peace: as large as fits into so many [lines], from [largest] down to [smallest]. */
@Composable
fun Sentence(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ink,
    weight: FontWeight = FontWeight.Medium,
    lines: Int = 3,
    largest: Int = BODY,
    smallest: Int = 22,
    align: TextAlign = TextAlign.Start,
    book: Boolean = false,
) {
    val whole = remember(text) { text.together() }
    BoxWithConstraints(modifier, contentAlignment = if (align == TextAlign.Center) Alignment.Center else Alignment.CenterStart) {
        val measurer = rememberTextMeasurer()
        val style = LocalTextStyle.current.merge(EVEN)
        val size =
            remember(whole, constraints, largest, smallest, lines, weight, book) {
                val room = Constraints(maxWidth = constraints.maxWidth)
                (largest downTo smallest).firstOrNull { size ->
                    val drawn = measurer.measure(whole, style.merge(TextStyle(fontSize = size.sp, fontWeight = weight, fontFamily = if (book) FontFamily.Serif else null, lineHeight = (size * 1.26f).sp)), constraints = room)
                    drawn.lineCount <= lines && drawn.size.height <= constraints.maxHeight
                } ?: smallest
            }
        Words(whole, size, color = color, weight = weight, book = book, lines = lines + 1, align = align)
    }
}

/** A number and what it counts stay on one line. */
private fun String.together() = replace(NUMBER, "$1\u00A0")

private val NUMBER = Regex("([0-9]) ")

/** The size of a sentence on a page: 20 thousandths of the distance it is read from. Labels have 22, which leaves their capitals two thirds of a degree. */
const val BODY = 26

/** A number with one digit behind the point, whatever the language of the headset. */
fun oneDigit(number: Double) = "%.1f".format(Locale.ROOT, number)

/** A crop as it would stand on the seed packet. */
fun drawingOf(crop: Crop): Drawing =
    when (crop) {
        Crop.TOMATO -> TOMATO
        Crop.LETTUCE -> LETTUCE
        Crop.FERN -> FERN
        Crop.STRAWBERRY -> STRAWBERRY
        Crop.SUNFLOWER -> SUNFLOWER
        Crop.MINT -> MINT
    }

/** What stands on the plot, drawn like the crops. A bed shows what grows in it. */
fun drawingOf(kind: Kind, crop: Crop?): Drawing =
    when (kind) {
        Kind.HOUSE -> HOUSE
        Kind.SHED -> SHED
        Kind.FENCE -> FENCE
        Kind.TREE -> TREE
        Kind.BED -> drawingOf(crop ?: Crop.TOMATO)
    }

private val TOMATO =
    Drawing(
        64f,
        fill("M32 22C46 15 59 26 57 40C55 54 42 61 32 58C22 61 9 54 7 40C5 26 18 15 32 22Z", Fruit),
        line("M32 22C46 15 59 26 57 40C55 54 42 61 32 58C22 61 9 54 7 40C5 26 18 15 32 22Z", Ink, 1.8f),
        line("M14 38C14 33 16 30 19 28M15 45C15.4 46.6 16 47.6 17 49", PaperLight, 2.4f),
        line("M47 52C50 49.5 52 46 52.5 42M43 54.5L44 54", Ink, 1.2f),
        line("M32 23C32 16 35 11 41 7", Leaf, 3.4f),
        fill("M32 23C27 19 20 19 14 24C20 27 25 27 28 25C25 29 25 34 27 38C31 35 32 30 32 26C34 30 36 34 40 36C40 31 39 28 36 25C41 28 46 27 51 23C44 18 37 19 32 23Z", Leaf),
        line("M32 23C27 19 20 19 14 24C20 27 25 27 28 25C25 29 25 34 27 38C31 35 32 30 32 26C34 30 36 34 40 36C40 31 39 28 36 25C41 28 46 27 51 23C44 18 37 19 32 23Z", Ink, 1.2f),
    )

private val LETTUCE =
    Drawing(
        64f,
        fill("M32 58C20 61 8 53 8 43C2 39 4 30 10 28C8 20 16 13 22 16C25 7 39 7 42 16C49 13 56 20 54 28C60 30 62 39 56 43C56 53 44 61 32 58Z", Salad),
        line("M32 58C20 61 8 53 8 43C2 39 4 30 10 28C8 20 16 13 22 16C25 7 39 7 42 16C49 13 56 20 54 28C60 30 62 39 56 43C56 53 44 61 32 58Z", Ink, 1.8f),
        line("M29 56C20 52 14 45 11 37M35 56C44 52 50 45 53 37M17 45L12 44M47 45L52 44M14 24L19 27M50 24L45 27", Leaf, 1.6f),
        fill("M32 53C22 52 16 43 20 35C17 28 24 21 32 25C40 21 47 28 44 35C48 43 42 52 32 53Z", SaladHeart),
        line("M32 53C22 52 16 43 20 35C17 28 24 21 32 25C40 21 47 28 44 35C48 43 42 52 32 53Z", Ink, 1.3f),
        line("M32 53L32 32M32 46C27 44 25 41 24 37M32 46C37 44 39 41 40 37M32 38L29 34M32 38L35 34", Leaf, 1.6f),
    )

private val FERN =
    Drawing(
        64f,
        fill("M27.0 49.2Q31.8 46.9 32.4 41.6Q27.6 43.9 27.0 49.2ZM27.0 49.2Q22.6 46.2 17.7 48.4Q22.1 51.4 27.0 49.2ZM24.5 44.5Q29.1 41.8 29.2 36.4Q24.6 39.1 24.5 44.5ZM24.5 44.5Q19.9 41.9 15.3 44.5Q19.9 47.1 24.5 44.5ZM21.8 40.1Q25.7 37.2 25.3 32.4Q21.4 35.3 21.8 40.1ZM21.8 40.1Q17.3 38.2 13.3 41.0Q17.8 42.9 21.8 40.1ZM18.7 36.3Q21.8 33.5 21.0 29.4Q17.9 32.2 18.7 36.3ZM18.7 36.3Q14.8 35.0 11.6 37.7Q15.6 39.0 18.7 36.3ZM15.3 32.8Q17.4 30.5 16.5 27.5Q14.4 29.9 15.3 32.8ZM15.3 32.8Q12.3 32.2 10.2 34.5Q13.2 35.1 15.3 32.8ZM11.7 29.9Q12.8 28.3 12.0 26.5Q10.9 28.1 11.7 29.9ZM11.7 29.9Q9.7 29.7 8.5 31.3Q10.5 31.5 11.7 29.9ZM7.7 27.4Q8.0 26.7 7.7 26.1Q7.3 26.8 7.7 27.4ZM7.7 27.4Q7.0 27.4 6.6 28.0Q7.3 28.0 7.7 27.4ZM37.0 52.1Q41.5 55.0 46.3 52.7Q41.9 49.8 37.0 52.1ZM37.0 52.1Q37.3 46.8 32.9 43.8Q32.6 49.1 37.0 52.1ZM39.6 48.7Q43.7 52.1 48.7 50.4Q44.6 47.0 39.6 48.7ZM39.6 48.7Q40.5 43.5 36.5 40.0Q35.6 45.2 39.6 48.7ZM42.5 45.8Q45.8 49.4 50.6 48.4Q47.3 44.8 42.5 45.8ZM42.5 45.8Q43.9 41.1 40.7 37.4Q39.2 42.1 42.5 45.8ZM45.7 43.2Q48.0 46.6 52.2 46.3Q49.8 43.0 45.7 43.2ZM45.7 43.2Q47.4 39.5 45.1 36.0Q43.4 39.8 45.7 43.2ZM49.2 41.1Q50.7 43.9 53.8 44.1Q52.3 41.3 49.2 41.1ZM49.2 41.1Q50.9 38.5 49.5 35.7Q47.8 38.3 49.2 41.1ZM53.1 39.4Q53.8 41.3 55.7 41.6Q55.0 39.8 53.1 39.4ZM53.1 39.4Q54.3 37.9 53.7 36.0Q52.4 37.6 53.1 39.4ZM57.3 38.2Q57.5 38.9 58.1 39.1Q58.0 38.4 57.3 38.2ZM57.3 38.2Q57.8 37.7 57.6 37.0Q57.1 37.5 57.3 38.2Z", Frond),
        fill("M31.7 46.6Q39.6 46.7 43.8 40.0Q35.9 39.9 31.7 46.6ZM31.7 46.6Q27.8 39.7 19.8 39.5Q23.8 46.4 31.7 46.6ZM31.9 41.0Q40.0 41.4 44.5 34.7Q36.5 34.3 31.9 41.0ZM31.9 41.0Q28.2 33.8 20.2 33.3Q23.9 40.4 31.9 41.0ZM32.4 35.5Q40.1 36.2 44.8 29.9Q37.0 29.2 32.4 35.5ZM32.4 35.5Q29.0 28.4 21.3 27.5Q24.6 34.6 32.4 35.5ZM33.0 30.1Q40.2 31.1 44.8 25.5Q37.6 24.5 33.0 30.1ZM33.0 30.1Q30.2 23.4 23.1 22.3Q25.9 29.0 33.0 30.1ZM33.9 25.0Q40.1 26.1 44.4 21.4Q38.1 20.2 33.9 25.0ZM33.9 25.0Q31.7 19.0 25.5 17.7Q27.7 23.7 33.9 25.0ZM35.0 20.0Q40.1 21.1 43.7 17.4Q38.7 16.2 35.0 20.0ZM35.0 20.0Q33.5 15.0 28.4 13.7Q29.9 18.7 35.0 20.0ZM36.3 15.1Q40.1 16.2 43.0 13.6Q39.2 12.5 36.3 15.1ZM36.3 15.1Q35.3 11.3 31.6 10.1Q32.6 13.9 36.3 15.1ZM37.8 10.4Q40.3 11.3 42.2 9.7Q39.8 8.8 37.8 10.4ZM37.8 10.4Q37.4 7.9 35.0 7.0Q35.5 9.6 37.8 10.4ZM39.6 5.9Q40.6 6.3 41.4 5.7Q40.5 5.3 39.6 5.9ZM39.6 5.9Q39.5 4.9 38.5 4.5Q38.6 5.5 39.6 5.9Z", FrondDark),
        line("M32 60 Q30 28 40 5 M31 60 Q24 36 7 27 M33 60 Q40 42 58 38", Leaf, 1.8f),
    )

private val STRAWBERRY =
    Drawing(
        64f,
        fill("M32 60C20 55 8 41 9 28C10 18 22 16 32 20C42 16 54 18 55 28C56 41 44 55 32 60Z", Fruit),
        line("M32 60C20 55 8 41 9 28C10 18 22 16 32 20C42 16 54 18 55 28C56 41 44 55 32 60Z", Ink, 1.8f),
        line("M17 32L17.4 34M27 33L27.2 35M37 33L36.8 35M47 32L46.6 34M22 42L22.4 44M32 42V44M42 42L41.6 44M27 51L27.3 53M37 51L36.7 53", SunGold, 2.4f),
        fill("M32 20C26 12 18 12 11 17C16 19 18 24 22 24C21 27 22 30 24 33C28 31 30 28 32 24C34 28 36 31 40 33C42 30 43 27 42 24C46 24 48 19 53 17C46 12 38 12 32 20Z", Leaf),
        line("M32 20C26 12 18 12 11 17C16 19 18 24 22 24C21 27 22 30 24 33C28 31 30 28 32 24C34 28 36 31 40 33C42 30 43 27 42 24C46 24 48 19 53 17C46 12 38 12 32 20Z", Ink, 1.2f),
        line("M32 20C32 14 34 9 39 5", Leaf, 3.4f),
    )

private val SUNFLOWER =
    Drawing(
        64f,
        line("M32 34C33 44 31 52 32 61", Leaf, 3.4f),
        fill("M32 57C22 58 14 53 11 44C22 42 30 47 32 57ZM32 54C34 45 42 40 53 41C51 51 43 56 32 54Z", Frond),
        line("M32 57C22 58 14 53 11 44C22 42 30 47 32 57ZM32 54C34 45 42 40 53 41C51 51 43 56 32 54Z", Ink, 1.2f),
        fill("M40.2 20.9Q46.4 19.3 51.9 24.4Q45.4 28.1 39.7 25.0ZM39.7 24.9Q46.0 26.3 48.5 33.4Q41.0 33.6 37.4 28.2ZM37.5 28.1Q42.4 32.3 41.3 39.7Q34.6 36.5 33.9 30.0ZM34.0 30.0Q36.4 36.0 32.0 42.0Q27.6 36.0 30.0 30.0ZM30.1 30.0Q29.4 36.5 22.7 39.7Q21.6 32.3 26.5 28.1ZM26.6 28.2Q23.0 33.6 15.5 33.4Q18.0 26.3 24.3 24.9ZM24.3 25.0Q18.6 28.1 12.1 24.4Q17.6 19.3 23.8 20.9ZM23.8 21.1Q17.3 21.2 13.3 14.9Q20.5 12.9 25.2 17.3ZM25.2 17.4Q19.4 14.5 18.7 7.0Q26.0 8.6 28.2 14.7ZM28.1 14.7Q24.4 9.5 27.2 2.6Q32.9 7.3 32.1 13.7ZM31.9 13.7Q31.1 7.3 36.8 2.6Q39.6 9.5 35.9 14.7ZM35.8 14.7Q38.0 8.6 45.3 7.0Q44.6 14.5 38.8 17.4ZM38.8 17.3Q43.5 12.9 50.7 14.9Q46.7 21.2 40.2 21.1Z", SunGold),
        line("M40.2 20.9Q46.4 19.3 51.9 24.4Q45.4 28.1 39.7 25.0ZM39.7 24.9Q46.0 26.3 48.5 33.4Q41.0 33.6 37.4 28.2ZM37.5 28.1Q42.4 32.3 41.3 39.7Q34.6 36.5 33.9 30.0ZM34.0 30.0Q36.4 36.0 32.0 42.0Q27.6 36.0 30.0 30.0ZM30.1 30.0Q29.4 36.5 22.7 39.7Q21.6 32.3 26.5 28.1ZM26.6 28.2Q23.0 33.6 15.5 33.4Q18.0 26.3 24.3 24.9ZM24.3 25.0Q18.6 28.1 12.1 24.4Q17.6 19.3 23.8 20.9ZM23.8 21.1Q17.3 21.2 13.3 14.9Q20.5 12.9 25.2 17.3ZM25.2 17.4Q19.4 14.5 18.7 7.0Q26.0 8.6 28.2 14.7ZM28.1 14.7Q24.4 9.5 27.2 2.6Q32.9 7.3 32.1 13.7ZM31.9 13.7Q31.1 7.3 36.8 2.6Q39.6 9.5 35.9 14.7ZM35.8 14.7Q38.0 8.6 45.3 7.0Q44.6 14.5 38.8 17.4ZM38.8 17.3Q43.5 12.9 50.7 14.9Q46.7 21.2 40.2 21.1Z", BrassInk, 1.2f),
        fill("M32 12.5A9.5 9.5 0 1 1 31.99 12.5Z", Seeds),
        line("M32 12.5A9.5 9.5 0 1 1 31.99 12.5Z", Ink, 1.4f),
        line("M29.0 22.4L29.2 22.4M31.6 19.0L31.8 19.0M35.0 21.6L35.2 21.6M32.4 25.0L32.6 25.0M37.8 20.3L38.0 20.3M37.3 24.9L37.5 24.9M33.7 27.8L33.9 27.8M29.1 27.3L29.3 27.3M26.2 23.7L26.4 23.7M26.7 19.1L26.9 19.1M30.3 16.2L30.5 16.2M34.9 16.7L35.1 16.7", SunGold, 1.6f),
    )

private val MINT =
    Drawing(
        64f,
        line("M32 61C31 48 33 34 32 18", Leaf, 2.8f),
        fill("M32.0 49.0L25.9 54.0L25.1 52.8L20.2 54.6L19.5 53.2L15.1 52.7L14.3 51.3L10.5 48.2L9.6 47.4L7.5 43.8L10.9 41.3L12.0 41.0L16.8 39.7L18.0 38.8L22.3 40.1L23.5 39.1L27.3 42.7L28.5 41.9ZM32.0 49.0L35.5 41.9L36.7 42.7L40.5 39.1L41.7 40.1L46.0 38.8L47.2 39.7L52.0 41.0L53.1 41.3L56.5 43.8L54.4 47.4L53.5 48.2L49.7 51.3L48.9 52.7L44.5 53.2L43.8 54.6L38.9 52.8L38.1 54.0ZM32.0 34.0L25.8 37.9L25.2 36.7L20.5 37.7L20.0 36.3L16.1 35.3L15.6 34.0L12.5 30.6L11.8 29.7L10.4 26.1L13.8 24.3L14.8 24.1L19.4 23.5L20.6 22.8L24.3 24.5L25.6 23.7L28.5 27.6L29.7 27.0ZM32.0 34.0L34.3 27.0L35.5 27.6L38.4 23.7L39.7 24.5L43.4 22.8L44.6 23.5L49.2 24.1L50.2 24.3L53.6 26.1L52.2 29.7L51.5 30.6L48.4 34.0L47.9 35.3L44.0 36.3L43.5 37.7L38.8 36.7L38.2 37.9ZM32.0 22.0L27.0 23.7L26.8 22.7L23.4 22.7L23.4 21.6L20.9 20.2L20.8 19.2L19.4 16.3L19.1 15.6L18.9 12.8L21.6 12.1L22.3 12.1L25.5 12.5L26.5 12.2L28.7 14.1L29.7 13.7L30.9 16.9L31.8 16.7ZM32.0 22.0L32.2 16.7L33.1 16.9L34.3 13.7L35.3 14.1L37.5 12.2L38.5 12.5L41.7 12.1L42.4 12.1L45.1 12.8L44.9 15.6L44.6 16.3L43.2 19.2L43.1 20.2L40.6 21.6L40.6 22.7L37.2 22.7L37.0 23.7ZM32.0 20.0L27.8 16.8L28.4 16.2L26.5 13.4L27.4 12.7L27.1 9.9L27.9 9.2L29.5 6.4L29.9 5.8L32.0 4.0L34.1 5.8L34.5 6.4L36.1 9.2L36.9 9.9L36.6 12.7L37.5 13.4L35.6 16.2L36.2 16.8Z", Frond),
        line("M32.0 49.0L25.9 54.0L25.1 52.8L20.2 54.6L19.5 53.2L15.1 52.7L14.3 51.3L10.5 48.2L9.6 47.4L7.5 43.8L10.9 41.3L12.0 41.0L16.8 39.7L18.0 38.8L22.3 40.1L23.5 39.1L27.3 42.7L28.5 41.9ZM32.0 49.0L35.5 41.9L36.7 42.7L40.5 39.1L41.7 40.1L46.0 38.8L47.2 39.7L52.0 41.0L53.1 41.3L56.5 43.8L54.4 47.4L53.5 48.2L49.7 51.3L48.9 52.7L44.5 53.2L43.8 54.6L38.9 52.8L38.1 54.0ZM32.0 34.0L25.8 37.9L25.2 36.7L20.5 37.7L20.0 36.3L16.1 35.3L15.6 34.0L12.5 30.6L11.8 29.7L10.4 26.1L13.8 24.3L14.8 24.1L19.4 23.5L20.6 22.8L24.3 24.5L25.6 23.7L28.5 27.6L29.7 27.0ZM32.0 34.0L34.3 27.0L35.5 27.6L38.4 23.7L39.7 24.5L43.4 22.8L44.6 23.5L49.2 24.1L50.2 24.3L53.6 26.1L52.2 29.7L51.5 30.6L48.4 34.0L47.9 35.3L44.0 36.3L43.5 37.7L38.8 36.7L38.2 37.9ZM32.0 22.0L27.0 23.7L26.8 22.7L23.4 22.7L23.4 21.6L20.9 20.2L20.8 19.2L19.4 16.3L19.1 15.6L18.9 12.8L21.6 12.1L22.3 12.1L25.5 12.5L26.5 12.2L28.7 14.1L29.7 13.7L30.9 16.9L31.8 16.7ZM32.0 22.0L32.2 16.7L33.1 16.9L34.3 13.7L35.3 14.1L37.5 12.2L38.5 12.5L41.7 12.1L42.4 12.1L45.1 12.8L44.9 15.6L44.6 16.3L43.2 19.2L43.1 20.2L40.6 21.6L40.6 22.7L37.2 22.7L37.0 23.7ZM32.0 20.0L27.8 16.8L28.4 16.2L26.5 13.4L27.4 12.7L27.1 9.9L27.9 9.2L29.5 6.4L29.9 5.8L32.0 4.0L34.1 5.8L34.5 6.4L36.1 9.2L36.9 9.9L36.6 12.7L37.5 13.4L35.6 16.2L36.2 16.8Z", Ink, 1.2f),
        line("M32.0 49.0L12.4 44.8M32.0 49.0L51.6 44.8M32.0 34.0L14.7 27.7M32.0 34.0L49.3 27.7M32.0 22.0L21.5 14.7M32.0 22.0L42.5 14.7M32.0 20.0L32.0 7.2", LeafPale, 1.4f),
    )

private val HOUSE =
    Drawing(
        64f,
        fill("M10 30H54V57H10Z", PaperLight),
        line("M10 30V57H54V30", Ink, 1.8f),
        fill("M32 9L60 32H4Z", Fruit),
        line("M32 9L60 32H4Z", Ink, 1.8f),
        fill("M27 40H37V57H27Z", Leaf),
        line("M27 40H37V57H27Z", Ink, 1.3f),
        fill("M15 38H22V46H15ZM42 38H49V46H42Z", Night),
        line("M15 38H22V46H15ZM42 38H49V46H42ZM34.5 49V50", Ink, 1.3f),
    )

private val SHED =
    Drawing(
        64f,
        fill("M12 26L52 20V57H12Z", Wood),
        line("M20 25V57M28 24V57M44 22V57", BrassInk, 1.3f),
        line("M12 26L52 20V57H12Z", Ink, 1.8f),
        fill("M6 23L57 13L58 20L7 30Z", Night),
        line("M6 23L57 13L58 20L7 30Z", Ink, 1.6f),
        fill("M29 34H42V57H29Z", Wood),
        line("M29 34H42V57H29ZM29 57L42 34M39 46V48", Ink, 1.4f),
    )

private val FENCE =
    Drawing(
        64f,
        fill("M4 27H60V32H4ZM4 45H60V50H4Z", Wood),
        line("M4 27H60V32H4ZM4 45H60V50H4Z", Ink, 1.3f),
        fill("M7 57V20L12 14L17 20V57ZM20 57V20L25 14L30 20V57ZM33 57V20L38 14L43 20V57ZM46 57V20L51 14L56 20V57Z", Wood),
        line("M7 57V20L12 14L17 20V57ZM20 57V20L25 14L30 20V57ZM33 57V20L38 14L43 20V57ZM46 57V20L51 14L56 20V57Z", Ink, 1.6f),
    )

private val TREE =
    Drawing(
        64f,
        fill("M28 60C30 52 29 46 28 40H37C36 46 36 52 38 60Z", Wood),
        line("M28 60C30 52 29 46 28 40H37C36 46 36 52 38 60Z", Ink, 1.5f),
        fill("M32 44C26 49 15 47 14 39C5 37 5 26 13 23C12 13 22 8 29 11C36 3 49 8 49 17C58 19 60 31 52 35C51 45 39 49 32 44Z", Frond),
        line("M32 44C26 49 15 47 14 39C5 37 5 26 13 23C12 13 22 8 29 11C36 3 49 8 49 17C58 19 60 31 52 35C51 45 39 49 32 44Z", Ink, 1.8f),
        line("M20 25C21 21 24 19 27 19M34 19C38 16 42 18 43 21M21 36C24 39 28 38 30 35M38 34C42 37 46 34 46 30", FrondDark, 2.2f),
    )

private const val PALM = "M8.5 14V4.2A1.6 1.6 0 0 1 11.7 4.2V10.2A1.5 1.5 0 0 1 14.7 10.4V11A1.5 1.5 0 0 1 17.6 11.2V12A1.4 1.4 0 0 1 20.3 12.2V16C20.3 19.6 18 22 14.5 22H13C10.6 22 9.2 20.9 8 19L4.6 14C3.7 12.6 5.6 11.2 6.8 12.4Z"
/** A hand that has hold of what is just above its finger, at (10, 3). */
val HAND = Drawing(24f, fill(PALM, PaperLight), line(PALM, Ink, 1.3f), line("M11.7 10.2V12.6M14.7 11V13M17.6 12V13.6", Ink, 1.1f))

private const val SPEAKER = "M4 9.5H7.5L12 5.5V18.5L7.5 14.5H4Z"

val SUN = Drawing(24f, fill("M12 6.8A5.2 5.2 0 1 1 11.99 6.8Z"), line("M12.00 4.8L12.00 1.4 M15.6 5.76L16.6 4.03 M18.24 8.4L21.18 6.7 M19.2 12.00L21.2 12.00 M18.24 15.6L21.18 17.3 M15.6 18.24L16.6 19.97 M12.00 19.2L12.00 22.6 M8.4 18.24L7.4 19.97 M5.76 15.6L2.82 17.3 M4.8 12.00L2.8 12.00 M5.76 8.4L2.82 6.7 M8.4 5.76L7.4 4.03", width = 1.5f))
val PLAY = Drawing(24f, line("M2.5 18A9.5 9.5 0 0 1 21.5 18M1.5 20.5H22.5"), fill("M9.8 10.5L16 14.3L9.8 18Z"))
val STOP = Drawing(24f, line("M2.5 18A9.5 9.5 0 0 1 21.5 18M1.5 20.5H22.5"), fill("M9 11.5H15V17.5H9Z"))
val UNDO = Drawing(24f, line("M8.5 4.5L3.5 9.5L8.5 14.5M4 9.5H14.5A5 5 0 0 1 14.5 19.5H9"))
val PUT_BACK = Drawing(24f, line("M4.5 12A7.5 7.5 0 1 0 7.2 6.2M7 2V6.7H11.7"))
val HINT = Drawing(24f, line("M9.5 18.5H14.5M10.5 21.5H13.5M9.5 15.5C9.5 13 6.5 12 6.5 8.3A5.5 5.5 0 0 1 17.5 8.3C17.5 12 14.5 13 14.5 15.5ZM12 15V10.5"))
val TURN = Drawing(24f, line("M12 3L20.5 7.5L12 12L3.5 7.5ZM3.5 13.5C6 19.5 15 21 20 15.5M20.5 20V15H15.5"))
val SOUND_ON = Drawing(24f, line(SPEAKER), line("M15.2 9A4.2 4.2 0 0 1 15.2 15M18 6.2A8.2 8.2 0 0 1 18 17.8"))
val SOUND_GARDEN = Drawing(24f, line(SPEAKER), line("M15.4 15.6C14.2 11.2 16.6 8.2 21 8C21.4 12.6 19 15.8 15.4 15.6Z"))
val SOUND_OFF = Drawing(24f, line(SPEAKER), line("M15.8 9.5L20.8 14.5M20.8 9.5L15.8 14.5"))
private const val ARMCHAIR = "M6.5 11.5V8A3 3 0 0 1 9.5 5H14.5A3 3 0 0 1 17.5 8V11.5M3.5 13A1.8 1.8 0 0 1 7 13V15H17V13A1.8 1.8 0 0 1 20.5 13V18.5H3.5ZM5.5 18.5V20.5M18.5 18.5V20.5"
val ROOM_ON = Drawing(24f, line(ARMCHAIR), fill("M12 7.2A1.9 1.9 0 1 1 11.99 7.2Z"))
val ROOM_OFF = Drawing(24f, line(ARMCHAIR))
val GARDENS = Drawing(24f, line("M3.5 3.5H10.5V10.5H3.5ZM13.5 3.5H20.5V10.5H13.5ZM3.5 13.5H10.5V20.5H3.5ZM13.5 13.5H20.5V20.5H13.5Z"))
val NEXT = Drawing(24f, line("M4.5 12H19.5M13.5 6L19.5 12L13.5 18", width = 2.4f))
val BACK = Drawing(24f, line("M19.5 12H4.5M10.5 6L4.5 12L10.5 18", width = 2.4f))
val CLOSE = Drawing(24f, line("M6 6L18 18M18 6L6 18", width = 2.4f))
val PLUS = Drawing(24f, line("M12 5V19M5 12H19", width = 2.8f))
val MINUS = Drawing(24f, line("M5 12H19", width = 2.8f))
val LOCK = Drawing(24f, line("M5.5 10.5H18.5V20.5H5.5ZM8.5 10.5V7.5A3.5 3.5 0 0 1 15.5 7.5V10.5M12 14.5V16.5"))
val CHECK = Drawing(24f, line("M4.5 12.5L10 18L20 6.5", width = 3f))
val MORE = Drawing(24f, line("M12 20.5V4.5M5.5 11L12 4.5L18.5 11", width = 3f))
val LESS = Drawing(24f, line("M12 3.5V19.5M5.5 13L12 19.5L18.5 13", width = 3f))
val NOT_YET = Drawing(24f, line("M12 4.5A7.5 7.5 0 1 1 11.99 4.5Z", width = 2.4f))
val STAR = Drawing(24f, fill("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", SunGold), line("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", BrassInk, 1.5f))
val STAR_EMPTY = Drawing(24f, line("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", Brass, 1.3f))

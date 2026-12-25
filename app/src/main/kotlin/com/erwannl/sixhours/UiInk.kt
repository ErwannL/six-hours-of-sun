package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.pico.spatial.ui.design.Text
import sixhours.Crop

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
        text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = weight,
        fontFamily = if (book) FontFamily.Serif else null,
        lineHeight = (size * 1.26f).sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
    )

/** A number with one digit behind the point, whatever the language of the headset. */
fun oneDigit(number: Double) = "%.1f".format(Locale.ROOT, number)

/** A crop as it would stand on the seed packet. */
@Suppress("REDUNDANT_ELSE_IN_WHEN")
fun drawingOf(crop: Crop): Drawing =
    when (crop) {
        Crop.TOMATO -> TOMATO
        Crop.LETTUCE -> LETTUCE
        Crop.FERN -> FERN
        // For a crop that is planted before it is drawn.
        else -> SPROUT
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

private val SPROUT =
    Drawing(
        64f,
        fill("M31 34C16 36 8 28 8 16C22 15 31 22 31 34Z", Frond),
        fill("M33 28C33 15 42 8 56 9C57 22 47 30 33 28Z", FrondDark),
        line("M32 58C32 46 32 38 32 28", Leaf, 3f),
        line("M18 58C26 55 38 55 46 58", BrassInk, 2.4f),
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
val SOUND_OFF = Drawing(24f, line(SPEAKER), line("M15.8 9.5L20.8 14.5M20.8 9.5L15.8 14.5"))
val GARDENS = Drawing(24f, line("M3.5 3.5H10.5V10.5H3.5ZM13.5 3.5H20.5V10.5H13.5ZM3.5 13.5H10.5V20.5H3.5ZM13.5 13.5H20.5V20.5H13.5Z"))
val NEXT = Drawing(24f, line("M4.5 12H19.5M13.5 6L19.5 12L13.5 18", width = 2.4f))
val BACK = Drawing(24f, line("M19.5 12H4.5M10.5 6L4.5 12L10.5 18", width = 2.4f))
val CLOSE = Drawing(24f, line("M6 6L18 18M18 6L6 18", width = 2.4f))
val LOCK = Drawing(24f, line("M5.5 10.5H18.5V20.5H5.5ZM8.5 10.5V7.5A3.5 3.5 0 0 1 15.5 7.5V10.5M12 14.5V16.5"))
val CHECK = Drawing(24f, line("M4.5 12.5L10 18L20 6.5", width = 3f))
val MORE = Drawing(24f, line("M12 20.5V4.5M5.5 11L12 4.5L18.5 11", width = 3f))
val LESS = Drawing(24f, line("M12 3.5V19.5M5.5 13L12 19.5L18.5 13", width = 3f))
val NOT_YET = Drawing(24f, line("M12 4.5A7.5 7.5 0 1 1 11.99 4.5Z", width = 2.4f))
val STAR = Drawing(24f, fill("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", SunGold), line("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", BrassInk, 1.5f))
val STAR_EMPTY = Drawing(24f, line("M12.00 2.4L14.7 8.88L21.7 9.45L16.37 14.02L18.00 20.85L12.00 17.2L6.00 20.85L7.63 14.02L2.3 9.45L9.3 8.88Z", Brass, 1.3f))

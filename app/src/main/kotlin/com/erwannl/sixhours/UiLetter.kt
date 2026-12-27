package com.erwannl.sixhours

import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import sixhours.GARDENER
import sixhours.LAST_LETTER
import sixhours.LETTERS
import sixhours.Letter

/**
 * The gardener's hand: the one the headset comes with. Where there is none the system would quietly
 * take its plain letters, and the slanted ones of the almanac look more like a pen.
 */
private val hand: TextStyle by lazy {
    val has = Typeface.create("cursive", Typeface.NORMAL) != Typeface.create("no such letters", Typeface.NORMAL)
    if (has) TextStyle(fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Medium)
    else TextStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)
}

private fun handOf(size: Int) = hand.copy(color = Ink, fontSize = size.sp, lineHeight = (size * 1.25f).sp, letterSpacing = 0.sp)

/** Written by hand, as large as there is room for and never larger than [largest]. Nothing is ever cut. */
@Composable
internal fun Handwriting(text: String, largest: Int, modifier: Modifier = Modifier, ruled: Boolean = false) =
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val measurer = rememberTextMeasurer()
        val (size, lines) =
            remember(text, largest, constraints) {
                val room = Constraints(maxWidth = constraints.maxWidth)
                val sizes = (largest downTo SMALLEST).asSequence().map { it to measurer.measure(text, handOf(it), constraints = room) }
                sizes.firstOrNull { it.second.size.height <= constraints.maxHeight } ?: sizes.last()
            }
        Text(
            text,
            Modifier.fillMaxWidth().drawBehind {
                if (ruled) for (i in 0 until lines.lineCount) {
                    val y = lines.getLineBaseline(i) + 5.dp.toPx()
                    drawLine(Brass.copy(alpha = 0.3f), Offset(0f, y), Offset(this.size.width, y), 1.dp.toPx())
                }
            },
            style = handOf(size),
        )
    }

private const val SMALLEST = 18

/** One sheet of a letter on writing paper. Below it her name, if it is the end of the letter, and what there is to press. */
@Composable
fun LetterCard(letter: Letter, modifier: Modifier, sheet: Int = 0, answered: Boolean = false, below: @Composable RowScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().card(edge = Brass, edgeWidth = 2.dp).padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // A new paragraph starts a little to the right.
        Handwriting(letter.sheets[sheet].replace("\n", "\n      "), 32, Modifier.weight(1f).fillMaxWidth(), ruled = true)
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val ends = sheet == letter.sheets.lastIndex && !letter.sheets[sheet].endsWith(GARDENER)
            Handwriting(if (ends) GARDENER else "", 38, Modifier.weight(1f))
            below()
        }
        if (answered) Answer(letter)
    }

/** The two sentences that come with the first garden, above its lesson. Once the lesson goes on they have been read. */
@Composable
fun FirstLetter(game: Game) {
    val letter = game.letter ?: return
    DisposableEffect(letter) { onDispose { game.putLetterAway() } }
    Note(letter.sheets[0], 90)
}

/** What she writes back about a garden that is solved. */
@Composable
fun Answer(letter: Letter) = Note(letter.answer, 72)

@Composable
internal fun Note(text: String, high: Int) =
    Row(
        Modifier.fillMaxWidth().height(high.dp).card(edge = Brass).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(MAIL, Modifier.size(34.dp), BrassInk)
        Handwriting(text, 28, Modifier.weight(1f))
    }

/** The way back to the letter of the garden on the table. */
@Composable
fun LetterButton(onClick: () -> Unit) =
    Row(
        Modifier.width(64.dp).height(56.dp).press("Read $GARDENER's letter again", onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(MAIL, Modifier.size(32.dp), BrassInk)
    }

/** Every letter found so far, to be read one after the other like the story they are. */
@Composable
fun ColumnScope.LetterBook(game: Game, first: Letter, onClose: () -> Unit) {
    val pages = remember(game.found) { game.found.flatMap { letter -> letter.sheets.indices.map { letter to it } } }
    var page by remember { mutableIntStateOf(pages.indexOfFirst { it.first == first }.coerceAtLeast(0)) }
    val (letter, sheet) = pages.getOrNull(page) ?: return
    val last = letter == LAST_LETTER
    // The last letter counts as read once its end has been seen.
    LaunchedEffect(page) { if (!last || sheet == letter.sheets.lastIndex) game.read(letter) }
    Row(
        Modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val number = LETTERS.indexOf(letter) + 1
            Words(if (last) "The last letter" else "Letter $number of ${LETTERS.size}", 20, color = BrassInk, weight = FontWeight.SemiBold)
            Words(letter.garden, if (letter.garden.length <= 16) 30 else 23, weight = FontWeight.Bold, book = true)
        }
        Tool(BACK, "Back", Modifier.width(84.dp), enabled = page > 0) { page-- }
        Tool(NEXT, "More", Modifier.width(84.dp), enabled = page < pages.lastIndex) { page++ }
        Tool(CLOSE, "Close", Modifier.width(84.dp), onClick = onClose)
    }
    val solved = game.best(LETTERS.indexOf(letter)) != null
    LetterCard(letter, Modifier.weight(1f), sheet, answered = solved && !last) {
        when {
            last && sheet < letter.sheets.lastIndex -> {
                WayOn("Look out of the window", drawing = SUN, onClick = Visit::lookOut)
                WayOn("Read on") { page++ }
            }
            last ->
                WayOn("Your own garden") {
                    if (!game.own) game.openOwn()
                    onClose()
                }
            letter == LETTERS.last() && pages.last().first != LAST_LETTER ->
                Words("One more letter comes when all twelve gardens are happy.", 20, Modifier.width(300.dp), color = InkSoft, lines = 2)
        }
    }
}

val MAIL = Drawing(24f, Mark("M2.5 5.5H21.5V18.5H2.5Z", null, 2f), Mark("M3 6.5L12 13.5L21 6.5", null, 2f))

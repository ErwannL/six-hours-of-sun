package com.erwannl.sixhours

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sixhours.opensTheEnding

/** The height of the two cards below the gardens. With them the page is full. */
val LAST_CARDS = 168.dp

/** The way to the last scene, open to everybody. It [knows] whether the player has read how the story ends, and else asks once more. */
@Composable
fun LastSceneCard(knows: Boolean, modifier: Modifier, enabled: Boolean, onOpen: () -> Unit) {
    var asked by remember { mutableStateOf<Long?>(null) }
    val words = if (knows) "Look out of the window." else if (asked == null) "It gives the ending away." else "Press again to see it now."
    Column(
        modifier
            .height(LAST_CARDS)
            .alpha(if (enabled) 1f else NOT_NOW)
            .press("The last scene. $words", paper = if (asked == null) PaperLight else LeafPale, edge = if (asked == null) Brass else Leaf, edgeWidth = if (asked == null) 2.dp else 4.dp, enabled = enabled) {
                val now = SystemClock.uptimeMillis()
                if (opensTheEnding(knows, asked, now)) onOpen() else if (asked == null) asked = now
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        // A lit window in the evening, and not a word about who sits there.
        Canvas(Modifier.fillMaxWidth().height(42.dp)) {
            val pane = Size(11.dp.toPx(), 13.dp.toPx())
            drawRoundRect(Ink, Offset.Zero, Size(64.dp.toPx(), size.height), CornerRadius(8.dp.toPx()))
            for (i in 0..1) for (j in 0..1)
                drawRect(SunGold, Offset(20.dp.toPx() + i * 13.dp.toPx(), 7.dp.toPx() + j * 15.dp.toPx()), pane)
        }
        Words("The last scene", 26, weight = FontWeight.Bold, book = true)
        Words(words, 22, color = if (asked == null) InkSoft else Leaf, weight = if (asked == null) FontWeight.Medium else FontWeight.Bold, lines = 2)
    }
}

/** On the page of a solved garden, for whoever will not play all twelve: the last scene, and the same question first. */
@Composable
fun LastSceneOffer(modifier: Modifier, onOpen: () -> Unit) {
    var asked by remember { mutableStateOf<Long?>(null) }
    val words = if (asked == null) "Short of time? See the last scene" else "It gives the ending away. Press again"
    Row(
        modifier.height(60.dp).press(words, paper = if (asked == null) PaperLight else LeafPale, edge = if (asked == null) Brass else Leaf, edgeWidth = if (asked == null) 2.dp else 4.dp) {
            val now = SystemClock.uptimeMillis()
            if (opensTheEnding(knows = false, asked, now)) onOpen() else if (asked == null) asked = now
        }.padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(SUN, Modifier.size(26.dp), BrassInk)
        Words(words, 22, weight = FontWeight.Bold)
    }
}

/** When the way into a garden failed: said once, on the whole page, with the way to try it again. */
@Composable
fun ColumnScope.DidNotOpen(way: WayAgain, onClose: () -> Unit) =
    Column(
        Modifier.weight(1f).fillMaxWidth().card(edge = Brass, edgeWidth = 2.dp).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Words("${if (way.toWindow) "The last scene" else "The garden"} did not open this time.", 30, weight = FontWeight.Bold, book = true, lines = 2, align = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WayOn("Try again", onClick = way.go)
            Row(Modifier.height(60.dp).press("Stay at the table", onClick = onClose).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("Stay at the table", 22, weight = FontWeight.Bold)
            }
        }
    }

/** The way in that failed: [go] tries it again. */
class WayAgain(val toWindow: Boolean, val go: () -> Unit)

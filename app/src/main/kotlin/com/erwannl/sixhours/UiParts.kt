package com.erwannl.sixhours

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import kotlin.random.Random

val CardShape = RoundedCornerShape(18.dp)

/** A page of the almanac: paper with its fibres, and the brass [rules] around it. A narrow one has room for one. */
fun Modifier.page(rules: Int = 2) =
    clip(RoundedCornerShape(34.dp)).drawWithCache {
        val paper = Brush.radialGradient(listOf(PaperLight, Paper, PaperDeep), size.center(), size.maxDimension * 0.85f)
        // The same seed each time, so that the paper never flickers.
        val chance = Random(7)
        val fibres =
            List(170) {
                val from = Offset(chance.nextFloat() * size.width, chance.nextFloat() * size.height)
                from to from + Offset((chance.nextFloat() - 0.5f) * 22.dp.toPx(), (chance.nextFloat() - 0.5f) * 7.dp.toPx())
            }
        fun frame(inset: Dp, width: Dp) =
            Triple(Offset(inset.toPx(), inset.toPx()), inset.toPx(), width.toPx())
        val frames = listOf(frame(6.dp, 2.dp), frame(11.dp, 1.dp)).take(rules)
        onDrawBehind {
            drawRect(paper)
            fibres.forEach { (from, to) -> drawLine(BrassInk.copy(alpha = 0.09f), from, to, 1.dp.toPx()) }
            for ((corner, inset, width) in frames) {
                drawRoundRect(
                    Brass,
                    corner,
                    Size(size.width - 2 * inset, size.height - 2 * inset),
                    CornerRadius(34.dp.toPx() - inset),
                    Stroke(width),
                )
            }
        }
    }

private fun Size.center() = Offset(width / 2, height / 2)

/** Something to press. The system lights it up under the eyes or the ray, as it does its own buttons. */
@Composable
fun Modifier.press(
    label: String,
    paper: Color = PaperLight,
    edge: Color = Brass,
    edgeWidth: Dp = 1.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier =
    clip(CardShape)
        .spatialHoverEffect(SpatialHoverStyle.Default, enabled)
        .background(paper)
        .border(edgeWidth, edge, CardShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }

/** How much is left of what cannot be pressed now: enough to read what it is. */
const val NOT_NOW = 0.6f

/** A tool of the bench: a drawing with its name below. [wanted] puts a thick ring around the one to try next. A [low] one fits in 58 dots. */
@Composable
fun Tool(
    drawing: Drawing,
    name: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    wanted: Boolean = false,
    low: Boolean = false,
    onClick: () -> Unit,
) {
    val ink = if (primary) PaperLight else Ink
    Column(
        modifier
            .height(76.dp)
            .alpha(if (enabled) 1f else NOT_NOW)
            .press(
                name,
                paper = if (primary) Leaf else PaperLight,
                edge = if (wanted) Leaf else Brass,
                edgeWidth = if (wanted) 4.dp else 1.dp,
                enabled = enabled,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(if (low) 0.dp else 3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Sketch(drawing, Modifier.size(if (low) 26.dp else 32.dp), ink)
        Words(name, 22, color = ink, weight = FontWeight.SemiBold)
    }
}

/** The way on: a green button with words and an arrow. There is one on a page, and whatever else is offered there is [quiet]. */
@Composable
fun WayOn(name: String, modifier: Modifier = Modifier, drawing: Drawing = NEXT, quiet: Boolean = false, sides: Dp = 18.dp, onClick: () -> Unit) =
    Row(
        modifier.height(TARGET).press(name, paper = if (quiet) PaperLight else Leaf, edge = Leaf, edgeWidth = 2.dp, onClick = onClick).padding(horizontal = sides),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (quiet) Leaf else PaperLight
        // An arrow stands where it points to.
        if (drawing === BACK) Sketch(drawing, Modifier.size(26.dp), ink)
        Words(name, 22, color = ink, weight = FontWeight.Bold)
        if (drawing !== BACK) Sketch(drawing, Modifier.size(26.dp), ink)
    }

/** The other way, for a place where something else is the way on. */
@Composable
fun Quietly(name: String, onClick: () -> Unit) =
    Row(Modifier.height(TARGET).press(name, onClick = onClick).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Words(name, 22, weight = FontWeight.Bold)
    }

/** A card lying on the page. */
fun Modifier.card(paper: Color = PaperLight, edge: Color = Brass.copy(alpha = 0.6f), edgeWidth: Dp = 1.dp) =
    clip(CardShape).background(paper).border(edgeWidth, edge, CardShape)

package com.erwannl.sixhours

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import sixhours.BedDay
import sixhours.Sun
import sixhours.Thing

/** Three stars, the won ones full and the others empty. */
@Composable
fun Stars(won: Int, size: Dp, modifier: Modifier = Modifier) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(3) { Sketch(if (it < won) STAR else STAR_EMPTY, Modifier.size(size)) }
    }

/** What takes the place of the brief when everybody is happy: the stars, something true about the sun, and the way on. */
@Composable
fun ColumnScope.Solved(game: Game, onNext: () -> Unit) {
    val dawn = remember(game.levelIndex) { Animatable(0f) }
    LaunchedEffect(game.levelIndex) { dawn.animateTo(1f, tween(2200, easing = FastOutSlowInEasing)) }
    Column(
        Modifier.weight(1f).fillMaxWidth().card(paper = LeafPale, edge = Leaf, edgeWidth = 2.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.height(64.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val won = game.stars(game.levelIndex)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(3) { index ->
                    Sketch(
                        if (index < won) STAR else STAR_EMPTY,
                        // One after the other, each with a small breath of its own.
                        Modifier.size(40.dp).graphicsLayer {
                            val part = (dawn.value * 2.5f - index * 0.45f).coerceIn(0f, 1f)
                            alpha = part
                            scaleX = 0.5f + 0.5f * part + 0.2f * sin(part * PI.toFloat())
                            scaleY = scaleX
                        },
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Words("All happy!", 28, color = Leaf, weight = FontWeight.Bold, book = true)
                moves(game)?.let { Words(it, 20, color = Ink) }
            }
            WayOn(if (game.isLast) "All gardens" else "Next garden", drawing = if (game.isLast) GARDENS else NEXT, onClick = onNext)
        }
        // The picture takes the room that is left, if there is enough of it.
        Canvas(
            Modifier.weight(1f).fillMaxWidth().drawWithContent { if (size.height > 44.dp.toPx()) drawContent() }
        ) {
            noon(Sun(game.level.place.latitude, game.season.dayOfYear), dawn.value)
        }
        // With two dates there are tabs above, and less room.
        Words(game.level.fact, if (game.level.seasons.size > 1) 20 else 21, lines = 4)
    }
}

private fun moves(game: Game): String? {
    val best = game.best(game.levelIndex)
    val now = game.moves.takeIf { it > 0 }?.let { "In $it ${if (it == 1) "move" else "moves"}" }
    return when {
        now == null -> best?.let { "Best: $it" }
        best != null && best < game.moves -> "$now, best $best"
        else -> now
    }
}

/** The sun climbs to its noon height behind a small house, whose shadow draws back as it does. */
private fun DrawScope.noon(sun: Sun, part: Float) {
    val ground = size.height - 6.dp.toPx()
    val middle = Offset(size.width / 2, ground)
    val reach = minOf(size.width * 0.38f, 190.dp.toPx())
    val high = (ground - 18.dp.toPx()) * sin(noonHeight(sun)).toFloat()
    // From the horizon on the left to straight above the middle.
    fun at(p: Float): Offset {
        val angle = p * PI.toFloat() / 2
        return Offset(middle.x - reach * cos(angle), ground - high * sin(angle))
    }
    val path = Path().apply {
        moveTo(middle.x - reach, ground)
        for (i in 1..40) at(i / 20f).let { lineTo(it.x, it.y) }
    }
    drawPath(path, BrassInk, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
    drawLine(Leaf, Offset(size.width * 0.06f, ground), Offset(size.width * 0.94f, ground), 2.dp.toPx())

    val high2 = 15.dp.toPx()
    val half = 11.dp.toPx()
    val shadow = Path().apply {
        moveTo(middle.x - half, ground)
        lineTo(middle.x + half + (1 - part) * reach * 0.8f, ground)
        lineTo(middle.x + half, ground - high2 * 0.35f)
        close()
    }
    drawPath(shadow, Ink.copy(alpha = 0.35f))
    house(middle, high2)

    glowingSun(at(part), 34.dp.toPx(), glow = part)
}

/** A small house seen from the front, standing on [foot]. */
fun DrawScope.house(foot: Offset, high: Float) {
    val half = high * 0.73f
    val walls = Path().apply {
        moveTo(foot.x - half, foot.y)
        lineTo(foot.x - half, foot.y - high * 0.6f)
        lineTo(foot.x, foot.y - high * 1.15f)
        lineTo(foot.x + half, foot.y - high * 0.6f)
        lineTo(foot.x + half, foot.y)
        close()
    }
    drawPath(walls, PaperLight)
    drawPath(walls, Ink, style = Stroke(2.dp.toPx()))
}

/** The sun, [side] wide, in a light that grows with [glow]. */
fun DrawScope.glowingSun(spot: Offset, side: Float, glow: Float) {
    drawCircle(SunGold.copy(alpha = 0.25f), side * (0.55f + 0.25f * glow), spot)
    translate(spot.x - side / 2, spot.y - side / 2) { sketchAt(SUN, side, BrassInk) }
    drawCircle(SunGold, side * 0.17f, spot)
}

/** A drawing at a size of its own, in the corner of whatever is being drawn. */
fun DrawScope.sketchAt(drawing: Drawing, side: Float, tint: Color) =
    scale(side / size.minDimension, Offset.Zero) { sketch(drawing, tint) }

/** Each bed in a few words, once there is nothing left to work out. */
@Composable
fun HappyRow(beds: List<Pair<Thing, BedDay>>) =
    Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        beds.forEach { (bed, day) ->
            val crop = bed.crop ?: return@forEach
            Row(
                Modifier.weight(1f).height(72.dp).card(edge = Leaf, edgeWidth = 2.dp).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sketch(drawingOf(crop), Modifier.size(50.dp))
                Column {
                    Words(crop.label, 22, weight = FontWeight.Bold, book = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Sketch(CHECK, Modifier.size(18.dp), Leaf)
                        Words(hours(day), 20, color = Leaf, weight = FontWeight.Bold)
                    }
                }
            }
        }
    }

/** How high the sun stands at noon, as an angle in radians. */
fun noonHeight(sun: Sun) = asin(sun.direction(12.0).y.coerceIn(-1.0, 1.0))

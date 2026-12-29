package com.erwannl.sixhours

import android.content.Context
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import sixhours.Crop
import sixhours.DOTS_PER_METRE
import sixhours.Garden
import sixhours.LessonPart
import sixhours.NOTE_HIGH
import sixhours.PANEL_LARGER

internal const val SLIDE = 0
private const val MOVE = 1
internal const val READ = 2
internal const val DONE = 3

/** Three things to do in the first garden, one at a time. Each one goes by when the player has done it. */
class FirstSteps(private val game: Game, context: Context) {
    private val memory = context.getSharedPreferences("first steps", Context.MODE_PRIVATE)

    var step by mutableIntStateOf(memory.getInt("step", SLIDE))
        private set

    val showing
        get() = step < DONE && game.levelIndex == 0

    /** The first two steps are about the garden: the page holds nothing else until they are done. */
    val inGarden
        get() = showing && step < READ

    /** The last step is about the panel: its button is worth pointing out. */
    val reading
        get() = showing && step == READ

    /** Where the sun was when the player last found it. */
    private var from = 0.0

    /** Somebody else has moved the sun to [hour], and the player takes it from there. */
    fun sunIsAt(hour: Double) {
        from = hour
    }

    /** Follows the sun and the bed. The [playing] sun does not count: the player's hand has to move it. */
    suspend fun watch(playing: () -> Boolean) {
        from = game.hour
        var level = game.levelIndex
        snapshotFlow { Now(game.levelIndex, game.hour, game.garden, game.placing) }
            .collect { now ->
                // A garden that opens sets its own hour, which nobody has slid.
                if (playing() || now.level != level) from = now.hour
                level = now.level
                if (!showing) return@collect
                if (step == SLIDE && abs(now.hour - from) > 1) go(MOVE)
                if (step < READ && !now.placing && now.garden.isMovedFrom(game.level.garden)) go(READ)
            }
    }

    private data class Now(val level: Int, val hour: Double, val garden: Garden, val placing: Boolean)

    fun sawTheDay() {
        if (reading) go(DONE)
    }

    /** The bed is happy, and its golden day went by: there is nothing left to teach, and the stars can come. */
    fun solved() {
        if (showing) go(DONE)
    }

    fun skip() {
        // Its letter was read above the lesson, and must not open again below it.
        game.putLetterAway()
        go(DONE)
    }

    private fun go(to: Int) {
        step = to
        memory.edit().putInt("step", to).apply()
    }
}

/** Whether anything stands somewhere else. To turn the bed on the spot is not what the lesson asks for. */
internal fun Garden.isMovedFrom(start: Garden) = things.zip(start.things).any { (now, before) -> now.x != before.x || now.z != before.z }

@Composable
fun rememberFirstSteps(game: Game): FirstSteps {
    val context = LocalContext.current
    return remember { FirstSteps(game, context) }
}

/** What to do while the hand of light shows the garden, below the letter: there is no page yet. */
@Composable
fun LessonNote(game: Game, lesson: GhostLesson, onTour: () -> Unit, onVisit: () -> Unit, onSkip: () -> Unit) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Column(
            Modifier.width(NOTE_WIDTH).height(NOTE_HEIGHT).page().padding(PANEL_PAD),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                val (who, what) = wordsOf(lesson.part, tried = game.garden.isMovedFrom(game.level.garden) && !game.placing, lesson.lost)
                Words(who, 24, color = if (lesson.shows) BrassInk else Leaf, weight = FontWeight.Bold)
                Words(what, 28, weight = FontWeight.Bold, book = true, lines = 2)
            }
            OtherWays(onTour, onVisit, onSkip)
        }
    }

/** What else there is for whoever does not want to be shown the garden now. */
@Composable
internal fun OtherWays(onTour: () -> Unit, onVisit: () -> Unit, onSkip: () -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WayOn("Watch the tour", Modifier.weight(1f), PLAY, sides = 6.dp, onClick = onTour)
        for ((name, label, act) in listOf(Triple(SHORT_VISIT, SHORT_VISIT, onVisit), Triple("Skip", "Skip the first steps", onSkip)))
            Row(Modifier.width(if (act === onVisit) 200.dp else 86.dp).height(TARGET).press(label, onClick = act), verticalAlignment = Alignment.CenterVertically) {
                Words(name, 22, Modifier.weight(1f), weight = FontWeight.Bold, align = TextAlign.Center)
            }
    }

private val NOTE_WIDTH = 580.dp
private val NOTE_HEIGHT = (NOTE_HIGH * DOTS_PER_METRE / PANEL_LARGER).dp

/**
 * Whose turn it is, and what there is to see or to do. [tried] is a bed that was moved, but not into enough light, and
 * [lost] a player who has not taken anything yet.
 */
internal fun wordsOf(part: LessonPart, tried: Boolean, lost: Boolean = false): Pair<String, String> =
    when (part) {
        LessonPart.WAITS -> "Good morning" to "The garden is waking up."
        LessonPart.SHOWS_SUN -> "Watch, or take the sun yourself" to "The hand pulls the sun back, and light reaches the bed."
        LessonPart.SUN_IS_YOURS ->
            if (lost) "Too far to reach?" to "Point at the sun, hold a pinch or the trigger, and pull."
            else "Your turn" to "Take the sun, and pull it along its path."
        LessonPart.SHOWS_BED -> "Watch, or take the bed yourself" to "The hand carries the bed out of the shade."
        LessonPart.BED_IS_YOURS ->
            if (tried) "Almost" to "Tomatoes ask for six hours of sun. Try another place."
            else if (lost) "Too far to reach?" to "Point at the bed, hold a pinch or the trigger, and pull."
            else "Your turn" to "Take the bed, and carry it into the light."
        LessonPart.OVER -> "" to ""
    }

/** The whole page for one thing to do: a moving picture of it, and a few big words. */
@Composable
fun FirstLesson(steps: FirstSteps, modifier: Modifier) {
    val loop by rememberInfiniteTransition("lesson").animateFloat(0f, 1f, infiniteRepeatable(tween(4500, easing = LinearEasing)), "loop")
    Column(
        modifier.fillMaxWidth().card(paper = LeafPale, edge = Leaf, edgeWidth = 2.dp).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            // There, and a rest at the end, so that the eye has time to see what changed.
            val part = FastOutSlowInEasing.transform((loop * 1.5f - 0.1f).coerceIn(0f, 1f))
            if (steps.step == SLIDE) sunSlides(part) else bedMoves(part)
        }
        Words(
            if (steps.step == SLIDE) "Take the sun, and slide it along its path." else "Now drag the bed out of the shade.",
            30,
            weight = FontWeight.Bold,
            book = true,
            lines = 2,
        )
        Row(Modifier.fillMaxWidth().height(76.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { StepMarks(steps.step) }
            Skip(steps)
        }
    }
}

/** The last step sits above the bed's own card, which is what there is to read. */
@Composable
fun FirstStepsCard(steps: FirstSteps, solved: Boolean) =
    Row(
        Modifier.fillMaxWidth().card(paper = LeafPale, edge = Leaf, edgeWidth = 2.dp).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(PLAY, Modifier.size(48.dp), Leaf)
        Column(Modifier.weight(1f)) {
            StepMarks(steps.step)
            val why = if (solved) "The bed is happy! Watch its day go by." else "Press Play, and see when the sun reaches the bed."
            Sentence(why, weight = FontWeight.SemiBold)
        }
        Skip(steps)
    }

@Composable
private fun StepMarks(step: Int) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Words("Step ${step + 1} of 3", 22, color = Leaf, weight = FontWeight.Bold)
        repeat(3) { Sketch(if (it < step) CHECK else NOT_YET, Modifier.size(20.dp), Leaf) }
    }

@Composable
private fun Skip(steps: FirstSteps) =
    Row(
        Modifier.width(76.dp).height(TARGET).press("Skip the first steps", onClick = steps::skip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words("Skip", 22, Modifier.weight(1f), weight = FontWeight.SemiBold, align = TextAlign.Center)
    }

/** A hand slides the sun over the house, and the shadow goes round to the other side. */
private fun DrawScope.sunSlides(part: Float) {
    val ground = size.height - 28.dp.toPx()
    val middle = Offset(size.width / 2, ground)
    val reach = minOf(size.width * 0.4f, 200.dp.toPx())
    val high = ground - 40.dp.toPx()
    fun at(p: Float) = Offset(middle.x - reach * cos(p * PI.toFloat()), ground - high * sin(p * PI.toFloat()))
    val path = Path().apply {
        moveTo(middle.x - reach, ground)
        for (i in 1..40) at(i / 40f).let { lineTo(it.x, it.y) }
    }
    drawPath(path, BrassInk, style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 8.dp.toPx()))))
    // From the morning to the evening.
    val hour = 0.2f + 0.6f * part
    val tall = 74.dp.toPx()
    val tip = middle.x + tall * 1.1f / tan(hour * PI.toFloat())
    lawn(ground)
    shade(minOf(middle.x - tall * 0.73f, tip), maxOf(middle.x + tall * 0.73f, tip), ground)
    house(middle, tall)
    val sun = at(hour)
    glowingSun(sun, 62.dp.toPx(), glow = 0.6f)
    hand(sun + Offset(0f, 12.dp.toPx()))
}

/** A hand draws the bed from the house's shade into the light. */
private fun DrawScope.bedMoves(part: Float) {
    val ground = size.height - 28.dp.toPx()
    val tall = 110.dp.toPx()
    val foot = Offset(size.width * 0.3f, ground)
    val edge = foot.x + tall * 1.75f
    lawn(ground)
    shade(foot.x - tall * 0.73f, edge, ground)
    house(foot, tall)
    glowingSun(Offset(size.width * 0.09f, 40.dp.toPx()), 62.dp.toPx(), glow = 0.6f)

    val side = 78.dp.toPx()
    val from = foot.x + tall * 0.8f
    val left = from + (size.width - 24.dp.toPx() - side - from) * part
    // The bed is lifted a little on its way.
    val lift = 14.dp.toPx() * sin(part * PI.toFloat())
    translate(left, ground - side - lift) {
        sketchAt(drawingOf(Crop.TOMATO), side, Ink)
        if (left < edge - side / 2) drawCircle(Ink.copy(alpha = 0.25f), side * 0.42f, Offset(side / 2, side * 0.58f))
    }
    hand(Offset(left + side * 0.6f, ground - side * 0.42f - lift))
}

private fun DrawScope.lawn(ground: Float) = drawLine(Leaf, Offset(0f, ground), Offset(size.width, ground), 3.dp.toPx(), StrokeCap.Round)

private fun DrawScope.shade(from: Float, to: Float, ground: Float) {
    val left = from.coerceIn(0f, size.width)
    drawRoundRect(Ink.copy(alpha = 0.45f), Offset(left, ground), Size(to.coerceIn(0f, size.width) - left, 12.dp.toPx()), CornerRadius(4.dp.toPx()))
}

/** The hand, with the tip of its finger at [tip]. */
private fun DrawScope.hand(tip: Offset) {
    val side = 62.dp.toPx()
    translate(tip.x - side * 10 / 24, tip.y - side * 3 / 24) { sketchAt(HAND, side, Ink) }
}

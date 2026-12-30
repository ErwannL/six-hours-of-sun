package com.erwannl.sixhours

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.Crop
import sixhours.DOTS_PER_METRE
import sixhours.GARDENER
import sixhours.LETTER_HIGH
import sixhours.LETTER_WIDE
import sixhours.PANEL_LARGER
import sixhours.PANEL_PITCH
import sixhours.PANEL_YAW
import sixhours.Thing
import sixhours.invitation
import sixhours.letterAt
import sixhours.passages

/** How long the letter takes to open or to fold, in seconds. */
private const val UNFOLDS = 1.0

/** Everybody is happy: the garden has a moment for itself before her answer comes, in milliseconds. */
private const val ANSWER_WAITS = 1300L

/** The longest that it waits for its writing, and for its garden, in milliseconds. */
private const val DRAWS = 4000L
private const val GARDEN_STANDS = 15_000L

/** Hardly there: what is not there at all is not drawn either. */
private const val UNSEEN = 0.01f

private val WIDE = (LETTER_WIDE * DOTS_PER_METRE / PANEL_LARGER).dp
private val HIGH = (LETTER_HIGH * DOTS_PER_METRE / PANEL_LARGER).dp

/** Large enough to be read by somebody who only glances at it. */
private const val LARGE = 52

/**
 * The letter that came with the garden, as a sheet folded once, which stands beside the model with her name on it. It
 * opens before the player, and folds as soon as they take something. [Game] knows whether it is open; this shows it.
 */
class LetterOnTable(room: Entity) {
    private val card = Entity()
    private val halves = List(2) { Entity() }
    private val papers = listOf(0xF6EDD9, 0xDDD0B4).map { shining(it) }

    /** What is written on it, one passage after the other. */
    var words by mutableStateOf(listOf<String>())
        private set

    var page by mutableIntStateOf(0)
        private set

    /** How much of the writing is seen. */
    var ink by mutableFloatStateOf(0f)
        private set

    /** How much of her name is seen on the folded sheet. */
    var name by mutableFloatStateOf(1f)
        private set

    /** Whether the writing is wanted, and drawn: with the first letter that takes seconds, and nobody shall see blank paper. */
    var opens by mutableStateOf(false)
        private set
    private var written by mutableStateOf<String?>(null)
    private var signed by mutableStateOf(false)

    /** To be told what the face of the letter has just drawn: a passage, or nothing but her name. */
    fun drew(passage: String?) {
        if (passage == null) signed = true else written = passage
    }

    /** Waits until [done], and then until that has been on show. A table that nobody sees may draw nothing at all. */
    private suspend fun drawn(done: () -> Boolean) {
        withTimeoutOrNull(DRAWS) {
            snapshotFlow(done).first { it }
            repeat(3) { withFrameNanos {} }
        }
    }

    private var part = 0.0
    private var there = false

    init {
        card.quaternion = aboutY(PANEL_YAW.toFloat()) * aboutX(PANEL_PITCH.toFloat())
        halves.forEachIndexed { i, half ->
            half.addChild(box(LETTER_WIDE.toFloat(), LETTER_HIGH.toFloat() / 2, 0.0015f, papers[i]).at(0f, -LETTER_HIGH.toFloat() / 4, 0f))
            card.addChild(half)
        }
        card.shadows(casts = false, receives = false)
        room.addChild(card)
        show(0.0)
    }

    /** The writing lies on the half that never turns over, and reaches beyond the fold once both lie flat. */
    fun carry(sheet: Entity) {
        sheet.components[TransformComponent::class.java]?.apply {
            position = Vector3(0f, 0f, 0.004f)
            scaleVector = Vector3(1f, 1f, 1f) * PANEL_LARGER.toFloat()
        }
        halves[0].addChild(sheet)
    }

    private fun show(part: Double) {
        this.part = part
        val pose = letterAt(part)
        card.position = pose.at.metres()
        card.shown(there, pose.size.toFloat())
        halves[0].quaternion = aboutX(pose.front.toFloat())
        halves[1].quaternion = aboutX(pose.back.toFloat())
        ink = pose.ink.toFloat()
        name = (1 - 3 * part).toFloat().coerceAtLeast(0f)
    }

    private suspend fun turnTo(aim: Double) {
        val from = part
        val way = abs(aim - from)
        if (way > 0) animate(UNFOLDS * way) { show(from + (aim - from) * it) }
    }

    /** Opens and folds it as the game goes on. It waits until its face [mayDraw], and for the garden that it is about to [stand]. */
    suspend fun follow(game: Game, sounds: Sounds, mayDraw: () -> Boolean, stand: () -> Boolean) {
        snapshotFlow { Triple(game.letter, game.reading, game.answering) }
            .collectLatest { (letter, reading, answering) ->
                val next =
                    when {
                        letter == null -> null
                        // Whoever reads it again in a solved garden finds the answer behind it.
                        reading -> letter.passages + listOfNotNull(letter.answer.takeIf { game.solved })
                        answering -> listOf(letter.answer)
                        else -> null
                    }
                if (part > 0 && (next == null || next != words)) {
                    if (part > 0.5) sounds.play(Sound.PAGE)
                    turnTo(0.0)
                }
                if (next == null) opens = false
                if (letter != null && !there) {
                    withTimeoutOrNull(GARDEN_STANDS) { snapshotFlow(mayDraw).first { it } }
                    drawn { signed }
                }
                there = letter != null
                show(part)
                if (next == null) return@collectLatest
                if (next != words) page = 0
                words = next
                // What it was the last time says nothing about now.
                if (!opens) written = null
                opens = true
                // On the way back from the full-size garden the table is there before it is seen.
                snapshotFlow { Visit.shrinking }.first { !it }
                withTimeoutOrNull(GARDEN_STANDS) { snapshotFlow(stand).first { it } }
                drawn { written == words.getOrNull(page) }
                if (answering && part == 0.0) delay(ANSWER_WAITS)
                sounds.play(Sound.PAGE)
                turnTo(1.0)
            }
    }

    fun readOn() {
        if (page < words.lastIndex) page++
    }

    /** After the table, which takes the sheet along. */
    fun close() = papers.forEach { if (it.valid) it.close() }
}

/** The face of the letter: her name while it is folded, and one passage when it is open. Empty until it may be [drawn]. */
@Composable
fun LetterSheet(letter: LetterOnTable, game: Game, drawn: Boolean, onSeeAs: (Thing) -> Unit) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Box(Modifier.size(WIDE, HIGH)) {
            if (!drawn) return@Box
            // Drawn before it is seen.
            if (letter.opens || letter.ink > 0f) LetterWriting(letter, game, onSeeAs)
            if (letter.ink == 0f) {
                // Only the lower half is there, and lies over what is written.
                Box(
                    Modifier.align(Alignment.BottomCenter).size(WIDE, HIGH / 2).tells { letter.drew(null) }.graphicsLayer { alpha = letter.name }.clickable(onClickLabel = "Read $GARDENER's letter", onClick = game::openLetter),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(Modifier.fillMaxWidth().height(HIGH / 2).padding(horizontal = 40.dp), Arrangement.spacedBy(30.dp), Alignment.CenterVertically) {
                        // She draws one on every letter.
                        Sketch(drawingOf(Crop.TOMATO), Modifier.size(170.dp))
                        Handwriting(GARDENER, 120, Modifier.weight(1f))
                    }
                }
            }
        }
    }

@Composable
private fun LetterWriting(letter: LetterOnTable, game: Game, onSeeAs: (Thing) -> Unit) =
    Column(
        Modifier.fillMaxSize().graphicsLayer { alpha = letter.ink.coerceAtLeast(UNSEEN) }.paper().padding(start = 40.dp, end = 34.dp, top = 30.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val passage = letter.words.getOrNull(letter.page) ?: return@Column
        val ends = letter.page == letter.words.lastIndex
        Handwriting(passage, LARGE, Modifier.weight(1f).fillMaxWidth().tells { letter.drew(passage) })
        // The page with the way on is behind this letter: what is best to see next can be pressed right here.
        val bed = game.bedToOffer?.takeIf { game.answering && ends }
        Row(Modifier.fillMaxWidth().height(TARGET), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Handwriting(if (ends && !passage.endsWith(GARDENER)) GARDENER else "", 46, Modifier.weight(1f))
            if (bed != null) Quietly("Thank you", onClick = game::putLetterAway)
            else if (ends) WayOn(if (game.answering) "Thank you" else "To the garden", onClick = game::putLetterAway)
            else WayOn("Read on", onClick = letter::readOn)
        }
        if (bed != null) WayOn(bed.crop!!.invitation, Modifier.fillMaxWidth(), drawing = SUN) {
            // The writing is drawn before the sheet has opened. Nobody shall be taken away by what they cannot see.
            if (letter.ink < 1f) return@WayOn
            game.putLetterAway()
            onSeeAs(bed)
        }
    }

/** Calls [drew] once all of this has been drawn. */
private fun Modifier.tells(drew: () -> Unit) = drawWithContent {
    drawContent()
    drew()
}

/** Writing paper that was folded once across its middle. */
private fun Modifier.paper() = drawBehind {
    drawRect(Color(0xFFF8F1E0))
    val middle = size.height / 2
    val deep = 26.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, BrassInk.copy(alpha = 0.14f)), middle - deep, middle), Offset(0f, middle - deep), Size(size.width, deep))
    drawLine(PaperLight, Offset(0f, middle), Offset(size.width, middle), 2.dp.toPx())
}

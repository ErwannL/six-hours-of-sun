package com.erwannl.sixhours

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.ui.platform.metersToDp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import sixhours.EASEL_AT
import sixhours.EYE
import sixhours.Ghost
import sixhours.LARGER
import sixhours.Level
import sixhours.TOUR_GARDEN
import sixhours.Thing
import sixhours.TourAct
import sixhours.Vec
import sixhours.fingersOnBed
import sixhours.fingersOnPanel
import sixhours.fingersOnSun
import sixhours.landing
import sixhours.tippedTo

/** The name of the panel with the words of the tour, on the table and in the full-size garden. */
const val CAPTION = "caption"

/** How wide the line above the table may get, in metres: as far as the volume goes on its left. */
internal const val CAPTION_WIDE = 0.88f * DRAWN

/** Above the sun's path and the hour the sun carries, and below the top of the volume. */
internal val CAPTION_AT = Vec(EASEL_AT.x, 0.4 * LARGER, 0.1 * LARGER)

/** Its height as a part of its width. */
internal const val CAPTION_HIGH = 0.085f

/** The size of its letters, as a part of its width, on the table and in the full-size garden, whose lines are shorter. */
private const val LETTERS = 0.037f
const val LARGE_LETTERS = 0.048f

/** The hand of the tour on the table. It does what the player's hand does, and with the same sounds. */
private class TourHand(
    private val game: Game,
    private val scene: Scene,
    private val sounds: Sounds,
    private val builtNow: () -> Int,
    private val letterNow: () -> Boolean,
    private val openingNow: () -> Boolean,
    private val onAsk: (String) -> Unit,
    private val onStepInside: () -> (() -> Unit)?,
) : TourTable {
    private var sun = false
    private var thing: String? = null

    override val built
        get() = builtNow()

    override val opening
        get() = openingNow()

    override val letterOpen
        get() = letterNow()

    private var light: GhostHand? = null

    /** Where the hand has the bed, or had it last. */
    private var bedAt: Pair<Double, Double>? = null

    override suspend fun loadHand() {
        closeHand()
        light = GhostHand(scene.root).also { it.load() }
    }

    override fun show(hand: Ghost?, act: TourAct) {
        val light = light ?: return
        val bed = (act as? TourAct.Ask)?.id ?: (act as? TourAct.Carry)?.id
        val tips =
            when {
                act == TourAct.StepIn -> fingersOnPanel()
                act is TourAct.DrawSun -> fingersOnSun(game.sun.direction(game.hour), scene.stand)
                // It is not there if the app was opened again.
                bed != null -> (bedAt ?: game.garden.things.firstOrNull { it.id == bed }?.let { it.x to it.z })?.let { (x, z) -> fingersOnBed(x, z, scene.stand) }
                else -> null
            }
        if (act !is TourAct.Carry) bedAt = null
        light.show(hand.takeIf { tips != null }, tips ?: return)
    }

    override fun closeHand() {
        light?.close()
        light = null
        bedAt = null
    }

    override suspend fun fetch(level: Level) {
        scene.prepare(level.garden.things, level.place)
        // The large pictures are only for the garden that the tour steps into. The others stay on the table.
        val large = TOUR_GARDEN.garden.things.atFullSize(TOUR_GARDEN.place)
        val place = TOUR_GARDEN.place
        if (level == TOUR_GARDEN) {
            // It comes next. The player's own, made ready before the tour, only takes the room for its country.
            Visit.drop()
            Visit.models.leaveOthers(place)
            Visit.models.fetchQuietly(large) { false }
        } else {
            // Its house would be given back as soon as the next garden is there.
            Visit.models.fetchQuietly(large - place.house - place.country - place.border) { false }
        }
    }

    override fun takeSun() {
        if (sun) return
        game.grab(placing = false)
        scene.grabSun(true)
        sun = true
    }

    override fun take(id: String) {
        val taken = game.garden[id]
        game.grab(placing = true, id)
        scene.lift(taken)
        sounds.play(Sound.PICK, taken.onTable())
        thing = id
    }

    override fun ask(id: String) {
        onAsk(id)
        sounds.play(Sound.PICK, game.garden[id].onTable())
    }

    override fun carry(id: String, x: Double, z: Double) {
        val landing = game.garden.landing(id, x, z)
        game.move(id, x, z)
        scene.carry(x, z, landing, game.garden[id])
        bedAt = x to z
    }

    override fun letGo() {
        val held = thing
        if (!sun && held == null) return
        game.release()
        if (sun) scene.grabSun(false)
        if (held != null) {
            // The scene hears of the last move a moment later, and the thing must not fall back first.
            scene.place(game.garden)
            scene.letGo()
            // It is not there if the app was opened again: that gave the player's garden back while the tour held a bed.
            game.garden.things.firstOrNull { it.id == held }?.let { sounds.play(Sound.PUT, it.onTable()) }
        }
        sun = false
        thing = null
    }

    override fun stepInside() = onStepInside()?.also { it() } != null

    private fun Thing.onTable() = Vec(x, 0.0, z).onTable()
}

private enum class Now { PLAY, TIDY_UP, NOTHING }

/** Plays the tour on the table, and puts the player's garden back when it is over. [onEnd] comes just before that. */
@Composable
fun TourOnTable(
    tour: TourGuide,
    game: Game,
    scene: Scene,
    sounds: Sounds,
    built: () -> Int,
    letterOpen: () -> Boolean,
    opening: Boolean,
    onStepInside: (() -> Unit)?,
    onAsk: (String) -> Unit,
    onEnd: () -> Unit,
) {
    val openingNow by rememberUpdatedState(opening)
    val stepNow by rememberUpdatedState(onStepInside)
    val hand = remember { TourHand(game, scene, sounds, built, letterOpen, { openingNow }, onAsk, { stepNow }) }
    // Before the table goes away, or the thing would be put down on a table that is gone.
    DisposableEffect(Unit) {
        onDispose {
            hand.letGo()
            hand.closeHand()
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow {
                when {
                    Visit.inside -> Now.NOTHING
                    tour.on -> Now.PLAY
                    Visit.short.on -> Now.NOTHING
                    game.touring -> Now.TIDY_UP
                    else -> Now.NOTHING
                }
            }
            .collectLatest { now ->
                when (now) {
                    Now.PLAY ->
                        try {
                            tour.playOnTable(hand)
                        } finally {
                            hand.letGo()
                        }
                    Now.TIDY_UP -> {
                        onEnd()
                        tour.tidyUp()
                    }
                    Now.NOTHING -> {}
                }
            }
    }
    LaunchedEffect(Unit) {
        if (!tour.wanted) return@LaunchedEffect
        delay(3000)
        // A press has called it off meanwhile.
        if (tour.wanted) tour.start()
    }
}

/** Hangs the words of the tour above the table. */
fun Entity.hangCaption(panel: Entity) {
    panel.components[TransformComponent::class.java]?.apply {
        position = CAPTION_AT.metres()
        // Its face to the player, and never turned aside: that would make its line slant.
        eulerAngles = EulerAngles(tippedTo(CAPTION_AT - EASEL_AT, EYE).toFloat(), 0f, 0f)
    }
    addChild(panel)
}

/** Above the table: as wide as there is room, whatever the density of the headset. */
@Composable
fun TableCaption(tour: TourGuide) {
    val wide = CAPTION_WIDE.metersToDp.let { if (it.value in 300f..4000f) it else 1540.dp }
    Caption(tour, wide)
}

/** The words of the tour, one short line at a time. Without words the panel keeps its size and stays empty. */
@Composable
fun Caption(tour: TourGuide, wide: Dp, letters: Float = LETTERS) {
    // The words that are seen, which fade before the next ones come.
    var words by remember { mutableStateOf(tour.caption) }
    val ink = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { tour.caption }
            .collectLatest { next ->
                if (words != next) ink.animateTo(0f, tween(220))
                words = next
                if (next != null) ink.animateTo(1f, tween(420))
            }
    }
    // Sizes follow from the width alone: 46 letters fit on the line, and the text size of the headset is left out.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Box(Modifier.endsTour(tour).width(wide).height(wide * (CAPTION_HIGH + (letters - LETTERS) * 1.4f)), contentAlignment = Alignment.Center) {
            val line = words ?: return@Box
            Box(
                Modifier.alpha(ink.value).card(paper = Paper, edge = Brass, edgeWidth = 2.dp)
                    .padding(horizontal = wide * 0.022f, vertical = wide * 0.008f),
            ) {
                Words(line, (wide.value * letters).toInt(), weight = FontWeight.SemiBold, book = true, align = TextAlign.Center)
            }
        }
    }
}

/** The page beside the garden during the tour: the beds and their day, as always, and a way out that is easy to hit. */
@Composable
fun TourPage(tour: TourGuide, game: Game, opening: Boolean) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Column(
            Modifier.width(PANEL_WIDTH).height(PANEL_HEIGHT).page().padding(PANEL_PAD),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.fillMaxWidth().height(76.dp), verticalArrangement = Arrangement.Center) {
                Words("${game.level.place.label.substringBefore(",")}, ${game.season.label}", 22, color = BrassInk, weight = FontWeight.SemiBold)
                Words(game.level.title, 32, weight = FontWeight.Bold, book = true)
            }
            Beds(game)
            // The hand of the tour is about to press this. For anybody else it is one more way out, as the whole page is.
            if (tour.stepsIn) WayOn(if (opening) "Opening the garden..." else "Step into the garden", Modifier.fillMaxWidth().height(84.dp)) { tour.stop() }
            else Words(
                if (opening) "Opening the garden..." else "The tour plays by itself. Your own game waits.",
                22,
                Modifier.fillMaxWidth(),
                color = InkSoft,
                lines = 2,
                align = TextAlign.Center,
            )
            WayOn("Stop the tour", Modifier.fillMaxWidth().height(84.dp), STOP) { tour.stop() }
        }
    }

/** Offers the tour, in two lines, beside whatever else there is to do. */
@Composable
fun WatchTour(onClick: () -> Unit) =
    Row(
        Modifier.width(118.dp).height(76.dp).press("Watch the tour", paper = Leaf, edge = Leaf, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words("Watch\nthe tour", 22, Modifier.weight(1f), color = PaperLight, weight = FontWeight.Bold, lines = 2, align = TextAlign.Center)
    }

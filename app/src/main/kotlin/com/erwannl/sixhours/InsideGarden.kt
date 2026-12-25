package com.erwannl.sixhours

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.geometry.Offset3D
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sixhours.BedDay
import sixhours.CONTROL_AWAY
import sixhours.EYE_HEIGHT
import sixhours.Spot
import sixhours.Thing
import sixhours.Vec
import sixhours.controlLook
import sixhours.signPlaces
import sixhours.standingSpot
import sixhours.until
import sixhours.wayToSun

private const val TAG = "SixHours"
private const val CONTROL = "control"
private const val HOUR = "hour"

/** Slower than on the table: around oneself, a shadow that sweeps too fast is unpleasant. */
private const val DAY_IN_SECONDS = 24.0

/** How far a hand that points from afar moves, in metres, to swing the sun through 45 degrees. */
private const val ARM = 0.9f

/** How long the eyes take to open, in milliseconds. */
private const val WAKING = 900

/** Until the table has closed. The small garden stands where it was, so nothing seems to change. */
private const val TABLE_GOES = 500L

/** How long the garden takes to stand upright, and to grow, in seconds. The way back is shorter. */
private const val STRAIGHTEN = 0.8
private const val GROW = 3.6
private const val SHRINK = 2.2
private const val LIE_BACK = 0.5

/** The garden from inside, exactly as it was left on the table. Only the sun can be moved here. */
@Composable
fun InsideGarden(game: Game, onBack: suspend () -> Unit) {
    val context = LocalContext.current
    // Made ready while the table was on show. Without it, the player waits behind the veil.
    val scene = remember {
        Visit.take()?.also {
            // Everything is there, so it can start as the model that stood on the table a moment ago.
            it.showVeil(0f)
            it.depart(game.tableTurn)
            it.grow(0.0)
            it.straighten(0.0)
        } ?: InsideScene(game.garden, game.level.place, game.garden.standingSpot(game.sun, game.hour), Visit.models)
    }
    val spot = scene.spot
    var entered by remember { mutableStateOf(false) }
    val sounds = remember {
        // The music has no place of its own here, so it comes from above.
        val above = Vec(spot.x, 5.0, spot.z).metres()
        Sounds(scene.land, still = scene.root, metre = 1f, score = above, effects = EFFECTS_INSIDE)
    }
    val hand = remember { SunHand(game, spot, scene.root) }
    val veil = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            sounds.close()
            scene.close()
        }
    }
    LaunchedEffect(Unit) {
        if (scene.ready == null) scene.furnish(context, game, Visit.models)
        snapshotFlow { entered }.first { it }
        Visit.steps.done("the stage is open")
        // The first frame that shows everything takes longer than the others.
        repeat(2) { withFrameNanos {} }
        Visit.steps.done("the first frames are drawn")
        Visit.arrived = true
        if (!scene.atRest) {
            delay(TABLE_GOES)
            animate(STRAIGHTEN, scene::straighten)
            animate(GROW, scene::grow)
        }
        scene.arrive()
        // Never while something moves: the garden does not wait for its bench, nor stumble over it.
        launch {
            try {
                scene.decorate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the garden stays without its decorations", e)
            }
        }
        if (scene.veiled > 0f) veil.animateTo(0f, tween(WAKING, easing = LinearOutSlowInEasing)) { scene.showVeil(value) }
        Visit.steps.done("inside the garden, at $spot")
    }
    LaunchedEffect(Unit) {
        snapshotFlow { game.sun.direction(game.hour) }.collect { scene.moveSun(it) }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { game.sun.direction(game.hour) }
            .conflate()
            .collect { scene.sky.showAir(withContext(Dispatchers.Default) { SkyDome.paintAir(it) }) }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            scene.tick(((now - last) / 1e9f).coerceAtMost(0.1f))
            last = now
        }
    }
    LaunchedEffect(holding || playing) {
        // It stays a moment, to be read once the hand is still.
        if (!holding && !playing) delay(1500)
        scene.showHour(holding || playing)
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val sun = game.sun
        // On from where the sun stands, or from the morning if the day is over.
        val from = if (game.hour > sun.sunset - 0.1) sun.sunrise else game.hour
        val start = withFrameNanos { it }
        do {
            val hour = from + sun.dayLength * (withFrameNanos { it } - start) / 1e9 / DAY_IN_SECONDS
            game.showHour(hour)
        } while (hour < sun.sunset)
        playing = false
    }
    LaunchedEffect(Unit) {
        scene.onTakeOff = sounds::rustle
        sounds.settle(game.garden.things)
        sounds.load()
        sounds.glide()
    }
    LaunchedEffect(Unit) { sounds.follow(game) }
    LaunchedEffect(Unit) { sounds.singWithSun(game) { scene.sunNearby } }
    LifecycleStartEffect(game.soundOn) {
        Log.i(TAG, "the garden is on show")
        sounds.turn(game.soundOn)
        onStopOrDispose {
            Log.i(TAG, "the garden is hidden")
            sounds.turn(false)
        }
    }
    SpatialView(
        modifier =
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, value ->
                        if (!scene.atRest) return@detectSpatialDragGesture
                        Log.i(TAG, "inside: grab ${value.interactionKind}")
                        playing = false
                        holding = true
                        hand.grab()
                    },
                    onDragEnd = { holding = false },
                    onDragCancel = { holding = false },
                    onDrag = {
                        if (holding) hand.drag(it.dragAmount, it.interactionKind)
                    },
                )
            },
        initial = { content, attachments ->
            hand.content = content
            scene.enter(content)
            entered = true
            attachments.entity(HOUR)?.let(scene::carryHour)
            val control = game.garden.controlLook(spot, game.sun.direction(game.hour))
            attachments.entity(CONTROL)?.let { scene.pages.show(it, reach(control), 0.95f) }
            val signs = game.garden.signPlaces(spot, control)
            game.garden.beds.forEach { bed ->
                val at = signs.getValue(bed.id).metres()
                // Further signs are larger, to be read from here.
                attachments.entity(bed.id)?.let { scene.pages.show(it, at, (0.85f * hypot(at.x, at.z)).coerceIn(1.2f, 4f)) }
            }
        },
        attachments = {
            AttachmentPanel(CONTROL) {
                Control(
                    game = game,
                    spot = spot,
                    playing = playing,
                    onPlay = { playing = !playing },
                    onBack = {
                        if (!leaving) {
                            leaving = true
                            playing = false
                            scope.launch {
                                scene.depart(game.tableTurn)
                                animate(SHRINK) { scene.grow(1 - it) }
                                animate(LIE_BACK) { scene.straighten(1 - it) }
                                onBack()
                            }
                        }
                    },
                )
            }
            AttachmentPanel(HOUR) { HourSign(game) }
            game.garden.beds.forEach { bed -> AttachmentPanel(bed.id) { BedSign(game, bed) } }
        },
    )
}

/** Calls [show] for every frame with the part that is over, from 0 to 1. After a pause it goes on from where it stopped. */
private suspend fun animate(seconds: Double, show: (Double) -> Unit) {
    var part = 0.0
    var last = withFrameNanos { it }
    while (part < 1) {
        val now = withFrameNanos { it }
        part = (part + ((now - last) / 1e9).coerceAtMost(0.07) / seconds).coerceAtMost(1.0)
        last = now
        show(part)
    }
}

/** The place of a page to hold on to, in a direction to the right and up. */
private fun reach(look: Pair<Double, Double>): Vector3 {
    val (side, up) = look
    val flat = CONTROL_AWAY * cos(up)
    return Vec(flat * sin(side), EYE_HEIGHT + CONTROL_AWAY * sin(up), -flat * cos(side)).metres()
}

/** Puts a panel at a place on the stage, its face to the player's eyes. */
private fun Entity.show(panel: Entity, at: Vector3, size: Float) {
    panel.components[TransformComponent::class.java]?.apply {
        position = at
        val up = atan2(at.y - EYE_HEIGHT.toFloat(), hypot(at.x, at.z))
        eulerAngles = EulerAngles(Math.toDegrees(up.toDouble()).toFloat(), Math.toDegrees(atan2(-at.x, -at.z).toDouble()).toFloat(), 0f)
        scaleVector = Vector3(size, size, size)
    }
    addChild(panel)
}

/** A page of the almanac to hold on to: the hour, the day as a film, and the way back. */
@Composable
private fun Control(game: Game, spot: Spot, playing: Boolean, onPlay: () -> Unit, onBack: () -> Unit) =
    Column(
        Modifier.width(384.dp).page().padding(horizontal = 30.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Hour(game)
        WayToSun(game, spot)
        Words("${game.level.place.label.substringBefore(',')}, ${game.season.label}", 22, color = InkSoft)
        Tool(if (playing) STOP else PLAY, if (playing) "Stop" else "Play the day", Modifier.fillMaxWidth(), onClick = onPlay)
        WayOn("Back to the table", Modifier.fillMaxWidth(), BACK, onBack)
        Words("Pinch anywhere and drag to move the sun", 22, lines = 2, align = TextAlign.Center)
    }

/** On its own, so that the rest of the page is not drawn again for every step of the sun. */
@Composable
private fun Hour(game: Game) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Sketch(SUN, Modifier.size(44.dp), BrassInk)
        Words(clock(game.hour), 46, weight = FontWeight.Bold, book = true)
    }

/** For whoever does not see the sun from here. The line stays when they do, so that nothing jumps. */
@Composable
private fun WayToSun(game: Game, spot: Spot) {
    val way by remember { derivedStateOf { spot.wayToSun(game.sun.direction(game.hour)) } }
    Words(way ?: "The sun is before you", 22, color = BrassInk, weight = FontWeight.SemiBold)
}

/** What the bed has had since the morning, what it gets in the whole day, and whether the sun is on it now. */
@Composable
private fun BedSign(game: Game, bed: Thing) {
    val crop = bed.crop ?: return
    val day = remember(game.garden, game.sun) { BedDay(game.garden, bed, game.sun) }
    // In tenths of an hour: the sign is only drawn again when a number on it changes.
    val soFar by remember(day) { derivedStateOf { oneDigit(day.until(game.hour, game.sun)) } }
    val lit by remember { derivedStateOf { game.garden.isLit(Vec(bed.x, 0.0, bed.z), game.sun.direction(game.hour)) } }
    val mood = Mood.of(crop, day.hours)
    val happy = mood == Mood.HAPPY
    Row(
        Modifier.card(Paper, edge = if (happy) Leaf else Brass, edgeWidth = 3.dp).padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(drawingOf(crop), Modifier.size(72.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Words("${crop.label}: ${crop.wish}", 24, weight = FontWeight.Bold, book = true)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("$soFar h so far", 28, color = if (lit) BrassInk else Night, weight = FontWeight.Bold)
                Words(if (lit) "in the sun now" else "in the shade now", 20, color = if (lit) BrassInk else Night)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("${oneDigit(day.hours)} h in the whole day", 22, color = mood.color, weight = FontWeight.Bold)
                MoodWords(mood, 22)
            }
        }
    }
}

/**
 * Moves the sun along its path with a pinch that may start anywhere. The hand carries an invisible point
 * that starts at the sun, one unit from the eyes, and the sun goes where it is seen closest to that point.
 */
private class SunHand(private val game: Game, private val spot: Spot, private val root: Entity) {
    var content: SpatialViewContent? = null
    private var at = Vec(0.0, 0.0, 0.0)

    fun grab() {
        at = game.sun.direction(game.hour)
    }

    fun drag(step: Offset3D, kind: InteractionKind) {
        val view = content ?: return
        fun convert(v: Vector3) = view.convertPosition(v, ViewCoordinateSpace.Local, root)
        val moved = convert(Vector3(step.x, step.y, step.z)) - convert(Vector3.ZERO)
        // A ray sweeps over the walls of the pinch room, so the sun turns as far as it does. A hand moves less.
        val ray = kind == InteractionKind.Pointer || kind == InteractionKind.RayBasedPinch
        val reach = if (ray) PINCH_AWAY else ARM
        val onStage = Vec(moved.x / reach.toDouble(), moved.y / reach.toDouble(), moved.z / reach.toDouble())
        // Always one unit away, or a hand that wandered off would have to come all the way back.
        at = (at + spot.toGarden(onStage)).unit()
        game.dragSun(at, Vec(0.0, 0.0, 0.0))
    }
}

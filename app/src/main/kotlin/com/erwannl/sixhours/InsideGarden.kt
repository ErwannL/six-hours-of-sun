package com.erwannl.sixhours

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.geometry.Offset3D
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sixhours.BedDay
import sixhours.Spot
import sixhours.SunMap
import sixhours.Thing
import sixhours.Vec
import sixhours.standingSpot

private const val TAG = "SixHours"
private const val CONTROL = "control"

/** Slower than on the table: around oneself, a shadow that sweeps too fast is unpleasant. */
private const val DAY_IN_SECONDS = 24.0

/** How far a hand that points from afar moves, in metres, to swing the sun through 45 degrees. */
private const val ARM = 0.9f

private val Moss = Color(0xF016302F)
private val Cream = Color(0xFFF6EFE0)
private val Mist = Color(0xFFD3DCD2)
private val Gold = Color(0xFFF0B541)
private val Leaf = Color(0xFF9CCB5A)

/** The garden from inside, exactly as it was left on the table. Only the sun can be moved here. */
@Composable
fun InsideGarden(game: Game, onBack: () -> Unit) {
    val context = LocalContext.current
    val spot = remember { game.garden.standingSpot(game.level.place.latitude) }
    val scene = remember { InsideScene(game.garden, game.level.place, spot) }
    val sounds = remember { InsideSounds(scene.land) }
    val hand = remember { SunHand(game, spot, scene.root) }
    val veil = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            sounds.close()
            scene.close()
        }
    }
    LaunchedEffect(Unit) {
        try {
            val lawn = withContext(Dispatchers.Default) { lawnModels(game.garden, spot) }
            val (clouds, turf) =
                withContext(Dispatchers.IO) {
                    listOf("clouds", "turf").map { name ->
                        context.assets.open("models/$name.png").use { BitmapFactory.decodeStream(it) }
                    }
                }
            scene.sky.showClouds(clouds)
            scene.showGround(
                withContext(Dispatchers.Default) { Lawn(turf).paint(SunMap(game.garden, game.sun), plainly = false) }
            )
            scene.build(lawn)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Better a garden with something missing than a player left in the dark.
            Log.e(TAG, "the full-size garden is not complete", e)
        }
        // Everything is in memory now, but the first frame that shows it takes longer than the others.
        repeat(3) { withFrameNanos {} }
        scene.showHappy(game.happyNow)
        veil.animateTo(0f, tween(1200)) { scene.showVeil(value) }
        Log.i(TAG, "inside the garden, at $spot")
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
    LaunchedEffect(Unit) { sounds.load() }
    LifecycleStartEffect(game.soundOn) {
        sounds.turn(game.soundOn)
        onStopOrDispose { sounds.turn(false) }
    }
    LaunchedEffect(Unit) {
        var last = game.hour
        snapshotFlow { game.sun.step(game.hour, SUN_NOTES) }
            .drop(1)
            .collect { step ->
                // A hand that trembles between two notes plays only one.
                if (abs(game.hour - last) > 0.1) {
                    sounds.playSun(step, scene.sunNearby)
                    last = game.hour
                }
            }
    }

    SpatialView(
        modifier =
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, value ->
                        Log.i(TAG, "inside: grab ${value.interactionKind}")
                        playing = false
                        hand.grab()
                    },
                    onDragEnd = {},
                    onDragCancel = {},
                    onDrag = {
                        Log.i(TAG, "inside: drag ${it.interactionKind} ${it.dragAmount}")
                        hand.drag(it.dragAmount, it.interactionKind)
                    },
                )
            },
        initial = { content, attachments ->
            hand.content = content
            content.addEntity(scene.root)
            content.addEntity(scene.veil)
            // Within reach of the right hand, and out of the way of the bed.
            attachments.entity(CONTROL)?.let { scene.root.show(it, Vector3(0.52f, 1.02f, -0.56f), 1.1f) }
            game.garden.beds.forEach { bed ->
                val at = spot.around(Vec(bed.x, 0.0, bed.z)).metres()
                val far = hypot(at.x, at.z)
                // At the near edge of the bed, below the eyes. Further signs are larger, to be read from here.
                val near = 1 - 0.75f / far.coerceAtLeast(1f)
                attachments.entity(bed.id)?.let {
                    scene.root.show(it, Vector3(at.x * near, 0.42f, at.z * near), (0.9f * far).coerceIn(1.2f, 4f))
                }
            }
        },
        attachments = {
            AttachmentPanel(CONTROL) {
                Control(
                    game = game,
                    playing = playing,
                    onPlay = { playing = !playing },
                    onBack = {
                        if (!leaving) {
                            leaving = true
                            playing = false
                            scope.launch {
                                veil.animateTo(1f, tween(450)) { scene.showVeil(value) }
                                onBack()
                            }
                        }
                    },
                )
            }
            game.garden.beds.forEach { bed -> AttachmentPanel(bed.id) { BedSign(game, bed) } }
        },
    )
}

/** Puts a panel at a place on the stage, turned to the player and tipped back like a page on a desk. */
private fun Entity.show(panel: Entity, at: Vector3, size: Float) {
    panel.components[TransformComponent::class.java]?.apply {
        position = at
        eulerAngles = EulerAngles(-24f, Math.toDegrees(atan2(-at.x, -at.z).toDouble()).toFloat(), 0f)
        scaleVector = Vector3(size, size, size)
    }
    addChild(panel)
}

@Composable
private fun Control(game: Game, playing: Boolean, onPlay: () -> Unit, onBack: () -> Unit) =
    Column(
        Modifier.clip(RoundedCornerShape(24.dp)).background(Moss).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(clock(game.hour), color = Gold, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text(
            "${game.level.place.label.substringBefore(',')}, ${game.season.label}",
            color = Mist,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onPlay) { Text(if (playing) "Stop" else "Play the day") }
            Button(onClick = onBack) { Text("Back to the table") }
        }
        Text("Pinch anywhere and drag to move the sun", color = Cream, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }

/** What the bed gets in the whole day, and whether the sun is on it now. */
@Composable
private fun BedSign(game: Game, bed: Thing) {
    val crop = bed.crop ?: return
    val day = remember(game.garden, game.sun) { BedDay(game.garden, bed, game.sun) }
    val lit = game.garden.isLit(Vec(bed.x, 0.0, bed.z), game.sun.direction(game.hour))
    val happy = day.hours in crop.hours
    Column(
        Modifier.clip(RoundedCornerShape(18.dp)).background(Moss).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${crop.label}: ${crop.wish}", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Text(
            String.format(Locale.ROOT, "%.1f h of sun today", day.hours),
            color = if (happy) Leaf else Gold,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(if (lit) "In the sun now" else "In the shade now", color = if (lit) Gold else Mist, fontSize = 20.sp)
    }
}

private fun clock(hour: Double): String {
    val minutes = (hour * 60).toInt()
    return String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60)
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

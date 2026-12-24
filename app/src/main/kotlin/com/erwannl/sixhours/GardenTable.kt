package com.erwannl.sixhours

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.geometry.Offset3D
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor
import sixhours.SunMap
import sixhours.Thing
import sixhours.Vec

/** The table: a plot of land, the sun above it and a panel beside it. */
@Composable
fun GardenTable() {
    val context = LocalContext.current
    val save = remember { context.getSharedPreferences("game", Context.MODE_PRIVATE) }
    val game = remember {
        Game().apply {
            LaunchActivity.levelToTest?.let { open(it) } ?: resume(save.getString(LAST_GARDEN, null))
        }
    }
    val scene = remember { Scene() }
    val sounds = remember { Sounds(scene) }
    val hand = remember { Hand(game, scene, sounds) }

    LaunchedEffect(Unit) {
        scene.load()
        var built = -1
        snapshotFlow { game.levelIndex to game.garden }
            .collect { (level, garden) ->
                if (level != built) scene.build(garden.things, game.level.place)
                built = level
                scene.place(garden.things)
            }
    }
    val turn = remember { Animatable(game.tableTurn) }
    LaunchedEffect(Unit) {
        scene.turnTable(turn.value)
        snapshotFlow { game.tableTurn }
            .collectLatest { turn.animateTo(it, tween(700)) { scene.turnTable(value) } }
    }
    LaunchedEffect(Unit) { snapshotFlow { game.sun }.collect { scene.drawArc(it) } }
    LaunchedEffect(Unit) {
        snapshotFlow { game.sun.direction(game.hour) }.collect { scene.moveSun(it) }
    }
    LaunchedEffect(Unit) {
        // A drag goes through many gardens: only one where the hand rests is worth writing down.
        snapshotFlow { game.saved() }
            .collectLatest {
                delay(300)
                save.edit().putString(LAST_GARDEN, it).apply()
            }
    }
    PlaySounds(game, scene, sounds)
    LaunchedEffect(Unit) {
        snapshotFlow { game.happyNow }.collect { scene.showHappy(it) }
    }
    LaunchedEffect(Unit) {
        val lawn =
            withContext(Dispatchers.IO) {
                context.assets.open("models/turf.png").use { Lawn(BitmapFactory.decodeStream(it)) }
            }
        // The day's light changes only with the garden and the date. The shadows are the real sun's work.
        var known: Triple<Any, Any, SunMap>? = null
        snapshotFlow { Triple(game.garden, game.sun, game.placing) }
            .conflate()
            .collect { (garden, sun, placing) ->
                val picture =
                    withContext(Dispatchers.Default) {
                        val map =
                            known?.takeIf { it.first == garden && it.second === sun }?.third
                                ?: SunMap(garden, sun).also { known = Triple(garden, sun, it) }
                        lawn.paint(map, plainly = placing)
                    }
                scene.showGround(picture)
            }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // After a pause, life goes on from where it stopped.
            scene.tick(((now - last) / 1e9f).coerceAtMost(0.1f))
            last = now
        }
    }

    SpatialView(
        modifier =
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onDragStart = { _, value ->
                            Log.i(TAG, "grab ${value.interactionKind} ${value.targetEntity?.id}")
                            hand.grab(value.targetEntity)
                        },
                        onDragEnd = { hand.release() },
                        onDragCancel = { hand.release() },
                        onDrag = {
                            Log.i(TAG, "drag ${it.interactionKind} ${it.dragAmount}")
                            hand.drag(it.dragAmount, it.interactionKind)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onTap = { value ->
                            Log.i(TAG, "tap ${value.targetEntity?.id}")
                            value.targetEntity?.let(hand::tap)
                        },
                    )
                },
        initial = { content, attachments ->
            hand.content = content
            content.addEntity(scene.root)
            attachments.entity(PANEL)?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    position = Vector3(0.43f, -0.02f, 0.1f)
                    eulerAngles = EulerAngles(-8f, -18f, 0f)
                    scaleVector = Vector3(1.15f, 1.15f, 1.15f)
                }
                scene.root.addChild(panel)
            }
            attachments.entity(HOUR)?.let(scene::carryLabel)
        },
        attachments = {
            AttachmentPanel(PANEL) { Panel(game) }
            AttachmentPanel(HOUR) { HourSign(game) }
        },
    )
}

private const val TAG = "SixHours"
private const val PANEL = "panel"
private const val HOUR = "hour"
private const val LAST_GARDEN = "last garden"

/** The sounds that follow the garden itself. The hand plays its own. */
@Composable
private fun PlaySounds(game: Game, scene: Scene, sounds: Sounds) {
    LaunchedEffect(Unit) {
        sounds.load()
        sounds.glide()
    }
    DisposableEffect(Unit) { onDispose { sounds.close() } }
    LaunchedEffect(Unit) { snapshotFlow { game.garden }.collect { sounds.settle(it.things) } }
    LaunchedEffect(Unit) {
        snapshotFlow {
                val day = if (game.sun.dayLength > 0) (game.hour - game.sun.sunrise) / game.sun.dayLength else 0.5
                val wishes = game.garden.beds.size * game.level.seasons.size
                day.toFloat() to if (wishes > 0) game.happy.size.toFloat() / wishes else 0f
            }
            .collect { (day, happyShare) -> sounds.follow(day, happyShare) }
    }
    LaunchedEffect(Unit) {
        // A tick each time the sun passes a full hour. A leap is a new garden, not a hand on the sun.
        snapshotFlow { game.levelIndex to floor(game.hour).toInt() }
            .runningReduce { before, now ->
                if (now.first == before.first && abs(now.second - before.second) <= 2) {
                    sounds.play(Sound.HOUR, scene.sunPosition)
                }
                now
            }
            .collect {}
    }
    LaunchedEffect(Unit) {
        // The panel turns a page for another garden or another date.
        snapshotFlow { game.levelIndex to game.season }.drop(1).collect { sounds.play(Sound.PAGE) }
    }
    // Silent when the player wants it, and when the garden is not on show.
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
                    sounds.playSun(step)
                    last = game.hour
                }
            }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { game.tableTurn to game.levelIndex }
            .runningReduce { before, now ->
                if (now.second == before.second) sounds.play(Sound.TABLE)
                now
            }
            .collect {}
    }
    LaunchedEffect(Unit) {
        snapshotFlow { game.garden to game.happy }
            .runningReduce { before, now ->
                val (garden, happy) = now
                // A garden that is opened or put back has nothing to say yet.
                if (garden !== game.level.garden) {
                    val better = happy - before.second
                    val worse = before.second - happy
                    if (better.isNotEmpty() && game.solved) sounds.play(Sound.SOLVED)
                    else if (better.isNotEmpty()) sounds.play(Sound.HAPPY, garden[better.first().second].spot())
                    else if (worse.isNotEmpty()) sounds.play(Sound.UNHAPPY, garden[worse.first().second].spot())
                }
                now
            }
            .collect {}
    }
}

private fun Thing.spot() = Vec(x, 0.0, z).onTable()

/** Turns a drag, which arrives as small steps in pixels, into a place in the garden. */
private class Hand(
    private val game: Game,
    private val scene: Scene,
    private val sounds: Sounds,
) {
    var content: SpatialViewContent? = null
    private var held: Entity? = null
    private var at = Vector3.ZERO

    fun grab(entity: Entity?) {
        held = entity
        game.grab(placing = entity != null && scene.thingAt(entity) != null)
        // The hand keeps its own position, so that snapping to the grid never eats small moves.
        if (entity != null) at = scene.positionOf(entity)
        entity?.takeIf { scene.thingAt(it) != null }?.let { sounds.play(Sound.PICK, at) }
    }

    fun tap(entity: Entity) {
        val id = scene.thingAt(entity) ?: return
        val before = game.garden
        game.turn(id)
        if (game.garden != before) sounds.play(Sound.TURN, scene.positionOf(entity))
    }

    fun drag(step: Offset3D, kind: InteractionKind) {
        val entity = held ?: return
        val sun = scene.isSun(entity)
        // A thing held in the fingers goes where they go; one held by a glance or a ray follows the aim.
        val pointing = !sun && kind != InteractionKind.DirectPinch && kind != InteractionKind.Poke
        at += onTable(step, pointing) ?: return
        if (sun) {
            game.dragSun(at.onSunPath(), scene.eyeOnSunPath)
        } else {
            val spot = at.inGarden()
            scene.thingAt(entity)?.let { game.move(it, spot.x, spot.z) }
        }
    }

    fun release() {
        held?.takeIf { scene.thingAt(it) != null }?.let { sounds.play(Sound.PUT, scene.positionOf(it)) }
        held = null
        game.release()
    }

    private fun onTable(step: Offset3D, pointing: Boolean): Vector3? {
        val view = content ?: return null
        fun convert(v: Vector3) = view.convertPosition(v, ViewCoordinateSpace.Local, scene.root)
        // The conversion gives sizes in metres but leaves out how the table is turned.
        return scene.ontoTable(convert(Vector3(step.x, step.y, step.z)) - convert(Vector3.ZERO), pointing)
    }
}

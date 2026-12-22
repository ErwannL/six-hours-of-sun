package com.erwannl.sixhours

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import sixhours.SunMap

/** The table: a plot of land, the sun above it and a panel beside it. */
@Composable
fun GardenTable(game: Game = remember { Game().apply { open(LaunchActivity.firstLevel) } }) {
    val scene = remember { Scene() }
    val hand = remember { Hand(game, scene) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        var built = -1
        snapshotFlow { game.levelIndex to game.garden }
            .collect { (level, garden) ->
                if (level != built) scene.build(garden.things)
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
        // The day's light changes only with the garden and the date; the shadows, with every hour.
        var known: Triple<Any, Any, SunMap>? = null
        snapshotFlow { Triple(game.garden, game.sun, game.hour) }
            .conflate()
            .collect { (garden, sun, hour) ->
                val picture =
                    withContext(Dispatchers.Default) {
                        val map =
                            known?.takeIf { it.first == garden && it.second === sun }?.third
                                ?: SunMap(garden, sun).also { known = Triple(garden, sun, it) }
                        paintGround(garden, map, sun.direction(hour))
                    }
                scene.showGround(picture)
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
                            value.targetEntity?.let(scene::thingAt)?.let(game::turn)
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
        },
        attachments = { AttachmentPanel(PANEL) { Panel(game) } },
    )
}

private const val TAG = "SixHours"
private const val PANEL = "panel"

/** Turns a drag, which arrives as small steps in pixels, into a place in the garden. */
private class Hand(private val game: Game, private val scene: Scene) {
    var content: SpatialViewContent? = null
    private var held: Entity? = null
    private var at = Vector3.ZERO

    fun grab(entity: Entity?) {
        held = entity
        // The hand keeps its own position, so that snapping to the grid never eats small moves.
        if (entity != null) at = scene.positionOf(entity)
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
        held = null
    }

    private fun onTable(step: Offset3D, pointing: Boolean): Vector3? {
        val view = content ?: return null
        fun convert(v: Vector3) = view.convertPosition(v, ViewCoordinateSpace.Local, scene.root)
        // The conversion gives sizes in metres but leaves out how the table is turned.
        return scene.ontoTable(convert(Vector3(step.x, step.y, step.z)) - convert(Vector3.ZERO), pointing)
    }
}

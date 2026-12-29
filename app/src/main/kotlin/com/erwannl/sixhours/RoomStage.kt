package com.erwannl.sixhours

import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.SpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import sixhours.EYE_HEIGHT
import sixhours.roomLook

private const val EVENING = "evening"
private const val STEPS_OF_ALL = 90

/**
 * A trial, and nothing of it is there for players: the dusk all around, and not only behind the table. A volume cannot draw
 * beyond itself, so this opens a stage beside the table, which holds nothing but a see-through ball around the player.
 * Whether the headset leaves the table and other apps where they are is what it has to show. Before the start:
 * adb shell setprop log.tag.SixHoursRoom DEBUG
 */
object RoomStage {
    private val asked by lazy { Log.isLoggable("SixHoursRoom", Log.DEBUG) }

    /** Whether it can be seen. Then the volume keeps its own veil to itself. */
    var open = false
        internal set

    /** The evening in the room, from 0 to 1. */
    var evening = 0.0

    fun register(scope: SpatialAppScope) {
        if (asked) with(scope) { Stage(id = EVENING) { AllAround() } }
    }

    suspend fun open(navigator: SpatialNavigator) {
        if (!asked || open) return
        try {
            val answer = navigator.openStage(EVENING, StageStyle.Mixed)
            Log.i(LOG, "the stage for the evening: ${if (answer is OpenStageResult.Allowed) "allowed" else "not allowed, $answer"}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG, "the stage for the evening did not open", e)
        }
    }

    /** There is only one stage at a time, and the garden needs it. */
    suspend fun close(navigator: SpatialNavigator) {
        if (!asked || !open) return
        try {
            navigator.closeStage()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(LOG, "the stage for the evening did not close", e)
        }
    }
}

@Composable
private fun AllAround() {
    val paint = remember { shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply { setDepthWrite(false); setOpacity(0f) } }
    val dome = remember { ModelEntity(kept("dome of the evening") { domeMesh(5f, "evening", lowest = -90) }, paint).shadows(casts = false, receives = false).at(0f, EYE_HEIGHT.toFloat(), 0f) }
    DisposableEffect(Unit) {
        onDispose {
            RoomStage.open = false
            if (dome.valid) dome.destroy(true)
            if (paint.valid) paint.close()
        }
    }
    LaunchedEffect(Unit) {
        var drawn = -1
        while (true) {
            withFrameNanos {}
            RoomStage.open = true
            val next = (RoomStage.evening * STEPS_OF_ALL).roundToInt()
            if (next == drawn || !paint.valid) continue
            drawn = next
            val look = roomLook(RoomStage.evening)
            paint.setBaseColor(look.veil.asLight(1f))
            paint.setOpacity(look.solid.toFloat())
        }
    }
    SpatialView(Modifier.fillMaxSize(), initial = { content, _ -> content.addEntity(dome) }, attachments = {})
}

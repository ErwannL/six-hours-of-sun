package com.erwannl.sixhours

import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.SpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.ALL_AROUND
import sixhours.EYE_HEIGHT
import sixhours.EveningStage
import sixhours.roomLook
import sixhours.softly

private const val EVENING = "evening"

/** So many steps the dome is told of, from noon to night and from nothing to all of it. */
private const val STEPS_OF_ALL = 90
private const val STEPS_OF_FADE = 24

/** How long the dusk takes to come and to go when it is not the sun that brings it, in seconds. It goes before the garden comes. */
private const val COMES = 0.8f
private const val GOES = 0.3f

/** The table has been left alone for so long: then a stage may open. In milliseconds. */
private const val QUIET = 1000L

/** With so much evening the stage waits for no quiet moment. The room begins to change at 0.22. */
private const val NEAR = 0.08

/** How long the system may take to close it, in milliseconds. */
private const val CLOSES = 1500L

/** How long there may be no table before the dusk goes too, in milliseconds. */
private const val NO_TABLE = 500L

/** For so long the table may say nothing before the dusk goes, in milliseconds. A long frame is no silence. */
private const val SILENT = 700L

/**
 * The dusk all around the player, and not only behind the table. A volume cannot draw beyond itself, so this opens a stage
 * beside the table that holds nothing but one see-through dome, which is not drawn as long as there is no evening.
 *
 * It opens in the first quiet moment after the garden stands: that costs a frame or two, which would show in the hand of
 * whoever pulls the sun into the evening. Without it there is the bowl in the volume: see core EveningStage.kt. To have only
 * that, before the start: adb shell setprop log.tag.SixHoursBowl DEBUG
 */
object RoomStage {
    private val bowlOnly by lazy { Log.isLoggable("SixHoursBowl", Log.DEBUG) }

    internal val keeper by lazy { StageKeeper(MainScope()) { Log.i(LOG, it) }.apply { if (bowlOnly) fail("asked for") } }

    /** Whether the bowl shows the dusk, for want of a stage. */
    val bowl
        get() = keeper.now.value == EveningStage.BOWL

    /** Whether it is known who shows it. Until then the evening waits. */
    val decided
        get() = keeper.now.value.decided

    /** Whether there is a table that brings the evening: see [roomTakesHour]. */
    var ready by mutableStateOf(false)

    /** The evening in the room, from 0 to 1. */
    var evening = 0.0
        private set

    private var near = false
    private var dusky by mutableStateOf(false)

    private var told = 0L

    /** Whether the table still says so. One that the system has put away gets no frames: nobody may be left in its dusk. */
    val heard
        get() = System.nanoTime() - told < SILENT * 1_000_000

    /** The sun says how much evening there should be, [aim], and so much there is [now]. */
    fun comes(aim: Double, now: Double) {
        told = System.nanoTime()
        near = aim > NEAR
        evening = now
        dusky = now > 0
    }

    fun register(scope: SpatialAppScope) = with(scope) { Stage(id = EVENING) { AllAround() } }

    /** The app was opened anew: what was refused before may be allowed now. */
    fun afresh() {
        if (!bowlOnly) keeper.afresh()
    }

    fun leave() = keeper.leave()

    /** Returns once there is none any more, or none that will ever go. True if there was one. */
    suspend fun gone() = keeper.clear()

    /** For as long as a table is there: a stage while the only one is [free], and never while a hand is [busy]. Another table may take over: then this one is not [mine]. */
    suspend fun keep(navigator: SpatialNavigator, mine: () -> Boolean, free: () -> Boolean, busy: () -> Boolean) =
        snapshotFlow { mine() && free() && ready && !AppSeen.hidden && (RoomDusk.wanted || dusky) }.collectLatest { wanted ->
            if (!wanted) {
                if (mine() || Visit.table == null) leave()
                return@collectLatest
            }
            while (true) {
                keeper.now.first { it == EveningStage.NONE }
                var quiet = 0L
                while (AppSeen.paused || !near && quiet < QUIET) {
                    delay(100)
                    quiet = if (busy()) 0 else quiet + 100
                }
                keeper.ask {
                    var answer = navigator.openStage(EVENING, StageStyle.Mixed)
                    // For the system the garden that was left may still be on its way out.
                    var tries = STAGE_TRIES
                    while (answer !is OpenStageResult.Allowed && tries-- > 0) {
                        delay(STAGE_AGAIN)
                        answer = navigator.openStage(EVENING, StageStyle.Mixed)
                    }
                    if (answer is OpenStageResult.Allowed) null else "not allowed, $answer"
                }
            }
        }
}

@Composable
private fun AllAround() {
    val navigator = LocalSpatialNavigator.current
    val activity = LocalContext.current.activity()
    val keeper = RoomStage.keeper
    val expected = remember { keeper.built() }
    val paint = remember { shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply { setDepthWrite(false); setOpacity(0f) } }
    val dome = remember {
        ModelEntity(kept("dome of the evening") { domeMesh(5f, "evening", lowest = -90) }, paint).shadows(casts = false, receives = false).at(0f, EYE_HEIGHT.toFloat(), 0f).also { it.enabled = false }
    }
    // How much of it is there, from 0 to 1, whatever the hour.
    val there = remember { floatArrayOf(0f) }
    DisposableEffect(Unit) {
        onDispose {
            if (expected) keeper.went { AppSeen.hidden || AppSeen.paused }
            if (dome.valid) dome.destroy(true)
            if (paint.valid) paint.close()
        }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        if (expected) keeper.came()
        var drawn = 0
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            val stays = keeper.now.value == EveningStage.OPEN && RoomStage.heard && !AppSeen.paused && !AppSeen.hidden
            there[0] = (there[0] + if (stays) seconds / COMES else -seconds / GOES).coerceIn(0f, 1f)
            val look = roomLook(RoomStage.evening)
            val part = softly(there[0].toDouble())
            val fade = (part * STEPS_OF_FADE).roundToInt()
            val next = if (look.solid == 0.0 || fade == 0) 0 else (RoomStage.evening * STEPS_OF_ALL).roundToInt() * (STEPS_OF_FADE + 1) + fade
            if (next == drawn || !paint.valid || !dome.valid) continue
            drawn = next
            if (next > 0) {
                Told.one()
                paint.setBaseColor(look.veil.asLight(1f))
                paint.setOpacity((look.solid * ALL_AROUND * part).toFloat())
            }
            if (dome.selfEnabled != next > 0) dome.enabled = next > 0
        }
    }
    LaunchedEffect(Unit) {
        // Whoever has left the app may get no frames any more, in which it could fade. It comes back from nothing.
        snapshotFlow { AppSeen.paused || AppSeen.hidden }.collectLatest {
            if (!it) return@collectLatest
            if (!AppSeen.hidden) delay((GOES * 1000).toLong() + 200)
            there[0] = 0f
            if (dome.valid) dome.enabled = false
        }
    }
    LaunchedEffect(Unit) {
        // The player has closed the table: nobody may be left in a dusk without a sun.
        snapshotFlow { Visit.table == null }.collectLatest {
            if (!it) return@collectLatest
            delay(NO_TABLE)
            keeper.leave()
        }
    }
    LaunchedEffect(Unit) {
        keeper.now.first { !expected || it != EveningStage.ASKED && it != EveningStage.OPEN }
        withTimeoutOrNull((GOES * 1000).toLong() + 100) { while (there[0] > 0f) withFrameNanos {} }
        // One that nobody waits for any more may only close itself: by now the stage of the system can be the garden's.
        if (expected && keeper.now.value == EveningStage.GOES || activity == null && !Visit.onTheWay && !Visit.stage) orElseMissing("the stage of the evening did not close") {
            navigator.closeStage()
            // Gone by then, and this with it. If not, it goes the other way.
            delay(CLOSES)
        }
        activity?.finish()
    }
    SpatialView(Modifier.fillMaxSize(), initial = { content, _ -> content.addEntity(dome) }, attachments = {})
}

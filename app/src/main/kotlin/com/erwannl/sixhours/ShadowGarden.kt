package com.erwannl.sixhours

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.EYE_HEIGHT
import sixhours.FOOT_OF_WALL
import sixhours.FindTheHour
import sixhours.HIS_LAMP
import sixhours.HIS_THINGS_WAIT
import sixhours.HIS_WALL
import sixhours.NOBODYS_HOUR
import sixhours.OnHisWall
import sixhours.Vec
import sixhours.softly

/** The model of the heap. No other garden shows it, so it goes when this closes. */
internal const val HIS_THINGS = "his_things"

private const val VEIL_WAITS = 5000L
private const val WAY_BACK = "way back"
private const val LINE = "line"

/** Low before the player, over the grass between the things, where it hides none of them. */
private val BACK_AT = Vec(0.0, EYE_HEIGHT - 0.78, -1.05)
private const val BACK_LARGER = 1.3

/** As in the last scene, in seconds and milliseconds. */
private const val SPREAD = 1.3
private const val COVER = 0.4
private const val OPEN = 0.7
private const val TABLE_GOES = 450L
private const val SKY_WAITS = 90L

/** How long the sun takes for the rest of the way once somebody is found, and their light to come and go, in seconds. */
private const val SETTLES = 1.1
private const val WARMS = 1.4f

/** A game of its own, with only the house in it, so that nothing here is written down as the player's garden. */
fun hisThings() =
    Game().apply {
        resume(HIS_WALL.save())
        showHour(NOBODYS_HOUR)
    }

/**
 * His things behind the house: see core HisShadow.kt. All that is on the wall is the engine's own shadow of what stands
 * before it, under the true sun of that hour. It comes and goes as [WindowGarden] does.
 */
@Composable
fun ShadowGarden(game: Game, made: InsideScene, onShow: suspend () -> Boolean, onLeave: suspend () -> Unit, onBack: suspend (vanish: suspend (showTable: () -> Unit) -> Unit) -> Unit) {
    val context = LocalContext.current
    val scene = remember {
        made.apply {
            // First only the sky comes, and the garden once that hides the room and the table.
            land.enabled = false
            sky.appear(0f, 0f)
            sky.narrowShadows(HIS_LAMP.toFloat())
        }
    }
    val hand = remember { WindowHand(game, scene) }
    val sounds = remember {
        Sounds(scene.land, still = scene.root, metre = 1f, score = Vec(scene.spot.x, 5.0, scene.spot.z).metres(), effects = LAST_EFFECTS, ear = Vec(scene.spot.x, EYE_HEIGHT, scene.spot.z), gust = scene::gust, mayLoad = { Visit.arrived })
    }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val words = remember { mutableStateOf(HIS_THINGS_WAIT) }
    val pages = remember { WindowPages(scene, BACK_AT, BACK_LARGER) }
    val finds = remember { FindTheHour() }
    var entered by remember { mutableStateOf(false) }
    // While the garden comes or goes, and while the sun goes by itself, nothing else happens.
    var busy by remember { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }

    fun leave() {
        if (leaving) return
        leaving = true
        hand.release()
        pages.hideAll()
        scope.launch {
            while (busy) withFrameNanos {}
            busy = true
            launch { onLeave() }
            // The garden stays until there is a table: nobody waits before an empty sky.
            onBack { showTable -> scene.goBehindTheSky(showTable) }
        }
    }

    /** The last minutes of the way the sun goes by itself, and then the shadow is whole. */
    fun found(who: OnHisWall) {
        busy = true
        hand.release()
        sounds.play(Sound.SEEN)
        Visit.game.shadowFound(who)
        // Neither the table nor its garden is there to write it down.
        saveGame(context, Visit.game)
        scope.launch {
            try {
                val from = game.hour
                animate(SETTLES) { game.showHour(from + (who.hour - from) * softly(it)) }
                words.value = who.found
                pages.showLine(true)
            } finally {
                busy = false
            }
        }
    }

    DisposableEffect(Unit) {
        // Another visit may begin before this one has closed.
        Visit.models.keep(HIS_THINGS)
        onDispose {
            hand.release()
            sounds.close()
            scene.close()
            Visit.models.release(HIS_THINGS)
            Visit.models.forget(HIS_THINGS)
        }
    }
    LaunchedEffect(Unit) {
        // Before the sky spreads: behind it nobody should wait.
        orElseMissing("his things are not there") {
            Visit.models.find(HIS_THINGS)?.shadows()?.let {
                if (scene.closed) return@let it.destroy(true).let {}
                it.position = FOOT_OF_WALL.metres()
                scene.land.addChild(it)
            }
        }
        snapshotFlow { entered }.first { it }
        repeat(2) { withFrameNanos {} }
        animate(SPREAD) { scene.sky.appear(it.toFloat(), 0f) }
        animate(COVER) { scene.sky.cover(it.toFloat()) }
        if (!onShow()) {
            // The table stays, and must be seen until the stage has closed.
            scene.sky.cover(0f)
            scene.sky.appear(0f, 0f)
            return@LaunchedEffect
        }
        scene.land.enabled = true
        delay(TABLE_GOES)
        // The country may still be on its way, and nobody shall see the garden without it.
        withTimeoutOrNull(VEIL_WAITS) { while (!scene.landed) withFrameNanos {} }
        repeat(3) { withFrameNanos {} }
        animate(OPEN) { scene.sky.cover(1 - it.toFloat()) }
        scene.arrive()
        busy = false
        pages.showLine(true)
        Visit.steps.done("before his things")
        orElseMissing("the garden with his things is not complete") {
            scene.decorate()
            scene.invite()
            scene.sharpen { !leaving && !busy && !hand.holds }
        }
    }
    LaunchedEffect(Unit) { snapshotFlow { game.sun.direction(game.hour) }.collect(scene::moveSun) }
    LaunchedEffect(hand.holds) {
        scene.sunMoves = hand.holds
        scene.sunHeld = hand.holds
    }
    LaunchedEffect(Unit) {
        snapshotFlow { game.sun.direction(game.hour) }
            .conflate()
            .collect {
                scene.sky.showAir(withContext(Dispatchers.Default) { SkyDome.paintAir(it) }, it)
                delay(SKY_WAITS)
            }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var warm = 0f
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            scene.tick(seconds)
            val before = finds.here
            if (!busy && !leaving) finds.tick(game.hour, seconds.toDouble())?.let(::found)
            // Whoever goes on with the sun has read the words.
            if (before != null && finds.here == null || words.value == HIS_THINGS_WAIT && abs(game.hour - NOBODYS_HOUR) > 1) pages.showLine(false)
            val aim = if (finds.here != null) 1f else 0f
            if (warm != aim) {
                warm = if (aim > warm) minOf(aim, warm + seconds / WARMS) else maxOf(aim, warm - seconds / WARMS)
                scene.sky.warm(warm)
            }
        }
    }
    LaunchedEffect(Unit) {
        // The app was opened again, and its table is about to come.
        snapshotFlow { Visit.inside }.first { !it }
        hand.release()
        busy = true
    }
    LaunchedEffect(Unit) {
        scene.onTakeOff = sounds::rustle
        sounds.load()
        sounds.glide()
    }
    LaunchedEffect(Unit) { sounds.settle(game.garden.things) }
    LaunchedEffect(Unit) {
        // The music is fuller with everybody who has been found.
        snapshotFlow { Triple(game.hour, game.sun, Visit.game.shadowsFound.size) }.collect { (hour, sun, found) ->
            sounds.follow(game.level.place.land, sun, hour, found.toFloat() / OnHisWall.entries.size)
        }
    }
    LifecycleStartEffect(Unit) {
        sounds.music = Visit.game.heard.music
        sounds.turn(Visit.game.heard.sounds)
        onStopOrDispose { sounds.turn(false) }
    }
    SpatialView(
        modifier =
            Modifier.fillMaxSize()
                .feltBy(haptics)
                .pointerInput(Unit) {
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onDragStart = { at, value -> if (!busy && !leaving) hand.grab(value.targetEntity, at, value.interactionKind) },
                        onDragEnd = { hand.release() },
                        onDragCancel = { hand.release() },
                        onDrag = { if (!busy) hand.drag(it.dragAmount, it.inputDevicePose?.rawPosition) },
                    )
                },
        initial = { content, attachments ->
            hand.content = content
            scene.enter(content)
            attachments.entity(WAY_BACK)?.let(pages::carryWayBack)
            attachments.entity(LINE)?.let(pages::carryLine)
            entered = true
        },
        attachments = {
            AttachmentPanel(WAY_BACK) { Plainly { WayOn("Back to the table", drawing = BACK, onClick = ::leave) } }
            AttachmentPanel(LINE) {
                Plainly { Box(Modifier.width(470.dp).height(132.dp).card().padding(horizontal = 24.dp, vertical = 8.dp), Alignment.Center) { Handwriting(words.value, 44) } }
            }
        },
    )
}

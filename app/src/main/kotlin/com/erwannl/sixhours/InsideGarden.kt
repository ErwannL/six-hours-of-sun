package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.platform.metersToDp
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.BedDay
import sixhours.Celebrations
import sixhours.EYES_IN_BED
import sixhours.EYE_HEIGHT
import sixhours.GroundAim
import sixhours.Kind
import sixhours.Season
import sixhours.Spot
import sixhours.Stretched
import sixhours.Thing
import sixhours.Vec
import sixhours.bedToTry
import sixhours.canGoBackTo
import sixhours.landingBeside
import sixhours.leavesRoom
import sixhours.turningBeside
import sixhours.until
import sixhours.wayToSun

private const val TAG = "SixHours"
private const val CONTROL = "control"
private const val HOUR = "hour"
private const val THIEF = "thief"

/** Slower than on the table: around oneself, a shadow that sweeps too fast is unpleasant. */
private const val DAY_IN_SECONDS = 24.0

/** How far a hand that points from afar moves, in metres, to swing the sun through 45 degrees. */
private const val ARM = 0.9f

/** The table stays until the garden that rises from it hides it. Before that, the player would see an empty room. */
private const val TABLE_GOES = 1300L

/** The longest that the small garden waits for its country before it grows, in milliseconds. */
internal const val LAND_WAITS = 5000L

/**
 * How long the garden takes to stand upright, and to grow, in seconds. The way back is shorter, but no faster than a
 * stomach likes, and the table takes that long to come anyway: core Comfort.kt.
 */
private const val RISE = 1.0
private const val GROW = 3.6
private const val SHRINK = 2.8
private const val LIE_BACK = 0.5

/** How long somebody who sat in a bed has to look down again before the table opens, in milliseconds. */
private const val EYES_COME_DOWN = 1500L

/** How long it takes the small garden to shrink to a seed once the table is ready, in seconds. */
private const val VANISH = 0.35

/** How long a table that was out of sight takes to be seen, in seconds. It is called so much before the seed is gone. */
private const val TABLE_SHOWS = 0.1

/**
 * The garden from inside, exactly as it was left on the table. Everything that moves there can be moved here too.
 * [made] was made ready while the table was on show. [onShow] is told that it can be seen, and says whether it is
 * still wanted. The table can be built from [onLeave] on, while the garden gets small. [onBack] waits for it, and
 * then makes the small garden vanish, which says when the table may be seen: never both, and never neither.
 */
@Composable
fun InsideGarden(game: Game, made: InsideScene, onShow: suspend () -> Boolean, onLeave: suspend () -> Unit, onBack: suspend (vanish: suspend (showTable: () -> Unit) -> Unit) -> Unit) {
    val context = LocalContext.current
    val scene = remember {
        // Everything is there, so it can start as the model that stood on the table a moment ago.
        made.apply {
            depart(game.tableTurn)
            grow(0.0)
            rise(0.0)
        }
    }
    val spot = scene.spot
    var entered by remember { mutableStateOf(false) }
    val sounds = remember {
        // The music has no place of its own here, so it comes from above.
        val above = Vec(spot.x, 5.0, spot.z).metres()
        Sounds(scene.land, still = scene.root, metre = 1f, score = above, ear = Vec(spot.x, EYE_HEIGHT, spot.z), calm = { scene.atRest })
    }
    val thieves = remember { InsideThieves(game, scene) }
    val seat = remember { BedView(game, scene, thieves) }
    val haptics = rememberHaptics()
    val hand = remember { InsideHand(game, scene, sounds, haptics, thieves) }
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }

    val perMetre = SIGN_WIDTH.metersToDp.let { if (it.value in 30f..300f) it else 84.dp } / SIGN_WIDTH

    val tour = Visit.tour
    fun leave() {
        if (leaving) return
        leaving = true
        playing = false
        hand.release()
        thieves.watch.dismiss()
        scope.launch {
            // Whoever leaves while the garden still grows sees it to its end first.
            while (!scene.atRest) withFrameNanos {}
            // From the place of a bed the way back leads through their own.
            val satInBed = seat.bed != null
            seat.standUp()
            while (!seat.still) withFrameNanos {}
            scene.depart(game.tableTurn, back = true)
            launch {
                // The system puts the table where the head points when it opens. In a bed one looks up at the sun, so
                // the garden first gets small in front of the player and brings their eyes down again.
                if (satInBed) delay(EYES_COME_DOWN)
                onLeave()
            }
            animate(SHRINK) { scene.grow(1 - it) }
            animate(LIE_BACK) { scene.straighten(1 - it) }
            Visit.steps.done("the garden is small again")
            // The table may take another second. The garden goes on getting smaller meanwhile, more and more slowly.
            val waiting = launch {
                val start = withFrameNanos { it }
                while (true) scene.dwindle((withFrameNanos { it } - start) / 1e9)
            }
            onBack { showTable ->
                waiting.cancel()
                animate(VANISH) {
                    scene.vanish(it)
                    if (it >= 1 - TABLE_SHOWS / VANISH) showTable()
                }
            }
        }
    }
    fun sitDown(bed: Thing) {
        // A touch that ends the tour does nothing else.
        if (tour.on || leaving || !scene.atRest || !seat.still) return
        playing = false
        hand.release()
        seat.sitDown(bed.id)
    }
    fun standUp() {
        playing = false
        hand.release()
        seat.standUp()
    }
    TourInside(tour, playing, { scene.atRest }, onPlay = { playing = true }, onLeave = ::leave)

    DisposableEffect(Unit) {
        onDispose {
            // Whatever is still in hand is put down, as the table does it.
            hand.release()
            seat.giveBackHour()
            sounds.close()
            scene.close()
            thieves.close()
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { entered }.first { it }
        Visit.steps.done("the stage is open")
        // The first frame that shows everything takes longer than the others.
        repeat(2) { withFrameNanos {} }
        Visit.steps.done("the first frames are drawn")
        val shown = async {
            delay(TABLE_GOES)
            onShow()
        }
        animate(RISE, scene::rise)
        if (!scene.landed) {
            // It stands before the player, small and upright, and has its petals until there is a country to grow into.
            scene.celebrate()
            withTimeoutOrNull(LAND_WAITS) { while (!scene.landed) withFrameNanos {} }
            Visit.steps.done(if (scene.landed) "the land is there" else "the land comes later")
        }
        animate(GROW, scene::grow)
        if (!shown.await()) return@LaunchedEffect
        scene.arrive()
        // Never while something moves: the garden does not wait for its bench, nor stumble over it.
        launch {
            try {
                while (!scene.landed) delay(100)
                scene.decorate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the garden stays without its decorations", e)
            }
            // Whoever is on the way back by now has no use for them.
            if (!leaving) thieves.prepare()
            try {
                // Here, where there are frames to wait for.
                scene.sharpen { !game.placing && !leaving && seat.still }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the garden keeps its small pictures", e)
            }
        }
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
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            scene.tick(seconds)
            thieves.tick(seconds)
            last = now
        }
    }
    LaunchedEffect(Unit) {
        // The first one stands here already, unless it was changed just now.
        snapshotFlow { game.garden }.collect { scene.place(it) }
    }
    LaunchedEffect(Unit) { thieves.follow() }
    LaunchedEffect(Unit) {
        // The app was opened again, and its table is about to come: from now on the sun is moved there.
        snapshotFlow { Visit.inside }.first { !it }
        playing = false
        hand.release()
        seat.giveBackHour()
    }
    LaunchedEffect(seat.bed) { sounds.hearFrom(Vec(scene.view.x, if (seat.bed == null) EYE_HEIGHT else EYES_IN_BED, scene.view.z)) }
    LaunchedEffect(Unit) { seat.follow(onSeated = { if (!leaving && Visit.inside) playing = true }) }
    LaunchedEffect(Unit) { snapshotFlow { game.happyNow }.drop(1).collect { scene.showHappy(it) } }
    LaunchedEffect(Unit) {
        var refining: Job? = null
        // What the lawn shows, and whether that is only the quick picture.
        var casting = scene.garden.casting
        var coarse = false
        snapshotFlow { game.garden to game.placing }
            .drop(1)
            .conflate()
            .collect { (garden, placing) ->
                val lawn = scene.painter ?: return@collect
                val sun = game.sun
                refining?.cancel()
                // While a thing is in hand, the lawn shows where the light is.
                if (placing) scene.pools.show(lawn.turf, garden, withContext(Dispatchers.Default) { Visit.light.of(garden, sun) }, game.carried)
                else scene.pools.hide()
                // A bed changes nothing about it.
                if (garden.casting != casting) {
                    scene.showGround(withContext(Dispatchers.Default) { lawn.quickly(Visit.light.of(garden, sun)) })
                    casting = garden.casting
                    coarse = true
                }
                if (coarse && !placing) refining = launch { coarse = !scene.refine(context, game) }
            }
    }
    LaunchedEffect(Unit) {
        val celebrations = Celebrations()
        snapshotFlow { (game.solved && !game.placing) to (game.garden == game.level.garden) }
            .collect { (solved, untouched) ->
                if (celebrations.due(game.levelIndex, solved, untouched)) {
                    sounds.play(Sound.SOLVED)
                    scene.celebrate()
                }
            }
    }
    LaunchedEffect(Unit) {
        // A bed says at once whether its new place suits it, as on the table.
        var last = game.happy
        snapshotFlow { game.happy }
            .collect { happy ->
                fun bed(ids: Set<Pair<Season, String>>) = game.garden.beds.firstOrNull { bed -> ids.any { it.second == bed.id } }
                val better = bed(happy - last)
                val worse = bed(last - happy)
                last = happy
                if (better != null) sounds.play(Sound.HAPPY, better.foot().metres())
                else if (worse != null) sounds.play(Sound.UNHAPPY, worse.foot().metres())
            }
    }
    LaunchedEffect(Unit) {
        // The table, which writes the game down otherwise, is not there.
        snapshotFlow { game.saved() to game.progress() }
            .drop(1)
            .collectLatest {
                delay(300)
                saveGame(context, game)
            }
    }
    LaunchedEffect(holding || playing, seat.bed) {
        // The page says it to somebody in a bed: over there the sign would hang before roofs that hide the sun.
        if (seat.bed != null) return@LaunchedEffect scene.showHour(false)
        // It stays a moment, to be read once the hand is still.
        if (!holding && !playing) delay(1500)
        scene.showHour(holding || playing)
    }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val sun = game.sun
        // On from where the sun stands, or from the morning if the day is over.
        val from = if (game.hour > sun.sunset - 0.1) sun.sunrise else game.hour
        val day = if (seat.bed != null) DAY_OF_A_BED else DAY_IN_SECONDS
        var hour = from
        var last = withFrameNanos { it }
        do {
            val now = withFrameNanos { it }
            // The time that the app is put away does not count.
            hour += sun.dayLength * ((now - last) / 1e9).coerceAtMost(0.1) / day
            last = now
            game.showHour(hour)
        } while (hour < sun.sunset)
        playing = false
    }
    LaunchedEffect(Unit) {
        scene.onTakeOff = sounds::rustle
        sounds.load()
        sounds.glide()
    }
    LaunchedEffect(Unit) { snapshotFlow { game.garden }.collect { sounds.settle(it.things) } }
    LaunchedEffect(Unit) { sounds.follow(game) }
    LaunchedEffect(Unit) { sounds.singWithSun(game) { scene.sunNearby } }
    LaunchedEffect(Unit) { sounds.feelShade(game, thieves.watch, metre = 1f, spot) { seat.bed } }
    LaunchedEffect(Unit) { haptics.feelHappy(game) }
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
            Modifier.fillMaxSize()
                .feltBy(haptics)
                .pointerInput(Unit) {
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onDragStart = { at, value ->
                            if (tour.on) return@detectSpatialDragGesture tour.stop()
                            if (!scene.atRest || leaving || !seat.still) return@detectSpatialDragGesture
                            playing = false
                            holding = hand.grab(value.targetEntity, at, value.interactionKind)
                        },
                        onDragEnd = {
                            hand.release()
                            holding = false
                        },
                        onDragCancel = {
                            hand.release()
                            holding = false
                        },
                        onDrag = { hand.drag(it.dragAmount, it.inputDevicePose?.rawPosition) },
                    )
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onTap = { value -> 
                            if (tour.on) tour.stop() else if (scene.atRest && !leaving && seat.bed == null && seat.still) value.targetEntity?.let(hand::tap)
                        },
                    )
                },
        initial = { content, attachments ->
            hand.content = content
            scene.enter(content)
            entered = true
            attachments.entity(HOUR)?.let(scene::carryHour)
            // The page first: the signs keep clear of it.
            attachments.entity(CONTROL)?.let { scene.carryControl(it, game.sun.direction(game.hour)) }
            attachments.entity(CAPTION)?.let(scene::carryCaption)
            game.garden.beds.forEach { bed -> attachments.entity(bed.id)?.let { scene.carrySign(bed.id, it) } }
            thieves.names.forEachIndexed { i, name -> attachments.entity("$THIEF $i")?.let { thieves.carry(name, it) } }
        },
        attachments = {
            AttachmentPanel(CONTROL) {
                // Like the page on the table, it leaves the headset's text size out: its lines are counted, and would be cut.
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                    Box(Modifier.onAnyTouch { tour.stop() }) {
                        val play = { playing = !playing && !leaving && seat.still }
                        val bed = seat.bed?.let { id -> game.garden.beds.firstOrNull { it.id == id } }
                        if (bed != null) BedControl(game, bed, scene.view, playing, onPlay = play, onStandUp = ::standUp, onBack = ::leave)
                        else Control(game, spot, playing, asked = { thieves.watch.bed }, onPlay = play, onSit = ::sitDown, onBack = ::leave)
                    }
                }
            }
            AttachmentPanel(CAPTION) { Caption(tour, 1000.dp) }
            AttachmentPanel(HOUR) { HourSign { game.hour } }
            scene.garden.beds.forEach { bed -> AttachmentPanel(bed.id) { BedSign(game, bed.id) } }
            thieves.names.forEachIndexed { i, name -> AttachmentPanel("$THIEF $i") { ThiefFace(name, perMetre * NAME_SHARP) } }
        },
    )
}

/** Calls [show] for every frame with the part that is over, from 0 to 1. After a pause it goes on from where it stopped. */
internal suspend fun animate(seconds: Double, show: (Double) -> Unit) {
    var part = 0.0
    var last = withFrameNanos { it }
    while (part < 1) {
        val now = withFrameNanos { it }
        part = (part + ((now - last) / 1e9).coerceAtMost(0.1) / seconds).coerceAtMost(1.0)
        last = now
        show(part)
    }
}

/** A page of the almanac to hold on to: the hour, the day as a film, and the way back. */
@Composable
private fun Control(game: Game, spot: Spot, playing: Boolean, asked: () -> String?, onPlay: () -> Unit, onSit: (Thing) -> Unit, onBack: () -> Unit) =
    ControlPage {
        Hour(game)
        WayToSun(game, spot)
        if (game.solved) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Stars(game.stars(game.levelIndex), 28.dp)
                Words("All happy!", 24, color = Leaf, weight = FontWeight.Bold, book = true)
            }
        } else if (!game.own && game.happyNow.size == game.garden.beds.size && game.level.seasons.size > 1) {
            // All signs are green, and yet it is not solved: the other date can only be seen on the table.
            val other = game.level.seasons.first { it != game.season }
            Words("Happy now, not yet on ${other.label}", 20, color = Leaf, weight = FontWeight.SemiBold)
        } else {
            Words("${game.level.place.label.substringBefore(',')}, ${game.season.label}", 22, color = InkSoft)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tool(if (playing) STOP else PLAY, if (playing) "Stop" else "Play the day", Modifier.weight(1f), enabled = game.sun.dayLength > 0, onClick = onPlay)
            Tool(UNDO, "Undo", Modifier.weight(1f), enabled = game.previous?.let { game.garden.canGoBackTo(it, spot) } == true) { game.undo() }
        }
        val bed by remember(spot) { derivedStateOf { game.garden.bedToTry(spot, asked()) } }
        bed?.let { it.crop?.let { crop -> SeeItAs(crop, enabled = game.sun.dayLength > 0) { onSit(it) } } }
        WayOn("Back to the table", Modifier.fillMaxWidth(), BACK, onBack)
        Words(howTo(game.garden.things), 18, lines = 4, align = TextAlign.Center)
    }

/** All that is needed in the place of [bed]: the hour and the sun, what it is like there, and the ways back. */
@Composable
private fun BedControl(game: Game, bed: Thing, view: Spot, playing: Boolean, onPlay: () -> Unit, onStandUp: () -> Unit, onBack: () -> Unit) =
    ControlPage {
        Hour(game)
        WayToSun(game, view)
        BedsOwnWords(game, bed)
        WayOn("Stand up again", Modifier.fillMaxWidth(), MORE, onStandUp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tool(if (playing) STOP else PLAY, if (playing) "Stop" else "Play the day", Modifier.weight(1f), onClick = onPlay)
            Tool(BACK, "To the table", Modifier.weight(1f), onClick = onBack)
        }
        Words("Drag anywhere to move the sun", 18)
    }

/** The paper of both. Its size never changes, and is the one of [sixhours.CONTROL_HALF_HIGH]: the fullest page needs 487 of the 490. */
@Composable
private fun ControlPage(lines: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.width(384.dp).height(490.dp).page().padding(horizontal = 30.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = lines,
    )

/** What a tap and a drag do in the garden of these [things]. Four lines of the page, so 125 letters at most. */
internal fun howTo(things: List<Thing>): String {
    val beds = things.filter { it.kind == Kind.BED }
    val loose = things.filter { it.movable }.map { it.kind.label.lowercase() }.distinct()
    fun named(kinds: List<String>) = if (kinds.size > 2) "anything loose" else kinds.joinToString(" or ") { "the $it" }
    val what = named(loose)
    val round = named(things.filter { it.turns }.map { it.kind.label.lowercase() }.distinct())
    val tap =
        when {
            beds.isEmpty() -> if (round.isEmpty()) "" else "Tap $round to turn it. "
            beds.all { it.movable } -> "Tap a bed for its light, again to turn it. "
            beds.any { it.movable } -> "Tap a bed for its light, a loose one again to turn it. "
            round.isEmpty() -> "Tap a bed for its light. "
            else -> "Tap a bed for its light, $round to turn it. "
        }
    return tap + if (loose.isEmpty()) "Drag anywhere to move the sun" else "Drag $what to move it, anywhere else to move the sun"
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
    val way by remember(spot) { derivedStateOf { spot.wayToSun(game.sun.direction(game.hour)) } }
    Words(way ?: "The sun is before you", 22, color = BrassInk, weight = FontWeight.SemiBold)
}

/** What the bed has had since the morning, what it gets in the whole day, and whether the sun is on it now. */
@Composable
private fun BedSign(game: Game, id: String) {
    val bed = game.garden.things.firstOrNull { it.id == id } ?: return
    val crop = bed.crop ?: return
    val day = remember(game.garden, game.sun) { BedDay(game.garden, bed, game.sun) }
    // In tenths of an hour: the sign is only drawn again when a number on it changes.
    val soFar by remember(day) { derivedStateOf { oneDigit(day.until(game.hour, game.sun)) } }
    val lit by remember(bed) { derivedStateOf { game.garden.isLit(Vec(bed.x, 0.0, bed.z), game.sun.direction(game.hour)) } }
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

private fun Thing.foot() = Vec(x, 0.0, z)

/** A drag shorter than this, in metres, is a tap that trembled. */
private const val TREMBLE = 0.03

/** How long after a drag a tap still belongs to it, in milliseconds. */
private const val AFTER_DRAG = 300L

/** What cannot be the distance of anything that was pinched, in metres. Then a usual one is taken. */
private val TRUE_DISTANCE = 0.3..30.0
private const val USUAL_DISTANCE = 3.0

/** The cosine of 15 degrees. */
private const val NEAR_THE_SUN = 0.966

/**
 * Moves the sun or a thing with a pinch. The sun goes along its path, and a pinch for it may start anywhere: the
 * sun goes along as far as the hand does, whichever way the player looks. A thing stays under the hand that points at it.
 */
private class InsideHand(
    private val game: Game,
    private val scene: InsideScene,
    private val sounds: Sounds,
    private val haptics: Haptics,
    private val thieves: InsideThieves,
) {
    var content: SpatialViewContent? = null
    private val spot = scene.spot
    private val eyes = Vec(0.0, EYE_HEIGHT, 0.0)
    private var busy = false

    /** The thing in hand, or none when it is the sun. */
    private var held: String? = null
    private var aim: GroundAim? = null

    /** The thing's foot in the garden, wherever the rules let it land. */
    private var foot = Vec(0.0, 0.0, 0.0)

    /** The place the hand holds, around the player's feet. */
    private var at = Vec(0.0, 0.0, 0.0)

    /** How far the hand has to go for the sun to swing by 45 degrees, in metres. */
    private var reach = 1.0
    private var kind = InteractionKind.Unknown

    /** How many times faster than the hand the sun goes. */
    private var pull = 1.0
    private var stretched = Stretched()
    private var lastHand: Vec? = null
    private var travel = 0.0
    private var releasedAt = 0L

    /** Whether the hand has the sun now. */
    fun grab(entity: Entity?, start: Offset3D, kind: InteractionKind): Boolean {
        // A second hand does not take the first one's thing away unfinished.
        release()
        busy = true
        haptics.take()
        travel = 0.0
        this.kind = kind
        // Nobody carries a shed that is three times as large: from the place of a bed only the sun can be moved.
        val thing = if (scene.view === spot) entity?.let(scene::movableAt) else null
        val place = convert(start) ?: eyes
        val far = (place - eyes).length()
        val clear = far in TRUE_DISTANCE
        Log.i(TAG, "inside: grab ${thing?.id ?: "the sun"}, $kind, $far m away")
        // What is pointed at from afar sweeps as far as the ray does. In the fingers it moves as far as the hand.
        val fingers = kind == InteractionKind.DirectPinch || kind == InteractionKind.Poke
        reach = if (fingers) ARM.toDouble() else if (clear) far.coerceAtLeast(0.6) else USUAL_DISTANCE
        stretched = Stretched()
        lastHand = null
        held = thing?.id
        if (thing == null) {
            // The sun itself stays under the hand. The sky around it goes twice as fast, or a day would take many pulls.
            val toSun = scene.view.toGarden((place - eyes) * (1 / far.coerceAtLeast(0.01))) dot game.sun.direction(game.hour)
            pull = if (clear && toSun > NEAR_THE_SUN) 1.0 else 2.0
            return true
        }
        foot = thing.foot()
        val aside = spot.around(foot)
        at = if (clear) place else aside
        aim = GroundAim(aside, at)
        game.grab(placing = true, thing.id)
        scene.lift(thing)
        sounds.play(Sound.PICK, foot.metres())
        return false
    }

    /** [by] is where the hand itself is, if the system tells. */
    fun drag(step: Offset3D, by: Offset3D?) {
        if (!busy) return
        val given = (convert(step) ?: return) - (convert(Offset3D(0f, 0f, 0f)) ?: return)
        val moved = if (kind == InteractionKind.GazePinch) scene.head.pinched(given) else given
        travel += moved.length()
        if (kind == InteractionKind.GazePinch) stretched.add(moved.length(), wayOfHand(by))
        // The rays are for looking. Not sooner: a tap that trembles begins as a drag, and it may be the second one.
        if (travel > TREMBLE) thieves.watch.dismiss()
        val id = held
        // A system that tells only of the hand itself: it swings what it holds from the lap.
        val swing = if (kind == InteractionKind.GazePinch && !stretched.isSo) ARM.toDouble() else reach
        if (id == null) {
            val before = game.hour
            game.pushSun(scene.view.toGarden(moved * (pull / swing)), scene.view.toGarden(scene.head.ahead), scene.view.toGarden(Vec(0.0, 0.0, -1.0)))
            haptics.sunWent(before, game.hour)
            return
        }
        when (kind) {
            // In the fingers, it goes where they go.
            InteractionKind.DirectPinch, InteractionKind.Poke -> foot += spot.toGarden(moved)
            else -> {
                at += moved * if (kind == InteractionKind.GazePinch && !stretched.isSo) (at - eyes).length() / ARM else 1.0
                foot = spot.toGarden(aim?.at(at) ?: return) + Vec(spot.x, 0.0, spot.z)
            }
        }
        // The app was opened again in the middle of this, and the game went back to another garden.
        if (game.garden.things.none { it.id == id }) return
        val landing = game.garden.landingBeside(spot, id, foot.x, foot.z)
        // On the table there is nobody in the way. Here the player is.
        if (landing.thing.leavesRoom(spot)) game.move(id, foot.x, foot.z)
        scene.carry(foot.x, foot.z, landing, game.garden[id])
    }

    /** How far the hand itself has gone since the last step, in metres. */
    private fun wayOfHand(by: Offset3D?): Double? {
        val now = by?.let(::convert)
        val last = lastHand
        lastHand = now
        return if (now == null || last == null) null else (now - last).length()
    }

    fun release() {
        if (!busy) return
        busy = false
        haptics.letGo()
        releasedAt = SystemClock.uptimeMillis()
        Log.i(TAG, "inside: let go of ${held ?: "the sun"} after $travel m, reach $reach, ${if (stretched.isSo) "stretched" else "as the hand"}, at ${game.hour} h")
        val id = held ?: return
        held = null
        game.release()
        // The scene hears of the last move a moment later, and the thing must not fall back first.
        scene.place(game.garden)
        scene.letGo()
        game.garden.things.firstOrNull { it.id == id }?.let { sounds.play(Sound.PUT, it.foot().metres()) }
    }

    /** A bed first shows its light. Then a quarter turn, for as much as there is room. */
    fun tap(entity: Entity) {
        // The end of a drag can look like a tap.
        if (travel > TREMBLE && (busy || SystemClock.uptimeMillis() - releasedAt < AFTER_DRAG)) return
        haptics.tap()
        if (!thieves.tapTurns(scene.bedAt(entity))) {
            // Asked, or, if it is dug in, perhaps asked no more.
            thieves.watch.bed?.let { sounds.play(Sound.PICK, game.garden[it].foot().metres()) }
            return
        }
        val thing = scene.movableAt(entity) ?: return
        val landing = game.garden.turningBeside(spot, thing.id)
        if (landing.free) game.turn(thing.id)
        scene.showTurnOf(thing.id, landing)
        if (landing.free) sounds.play(Sound.TURN, thing.foot().metres())
    }

    private fun convert(v: Offset3D): Vec? {
        val view = content ?: return null
        val p = view.convertPosition(Vector3(v.x, v.y, v.z), ViewCoordinateSpace.Local, scene.root)
        return Vec(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())
    }

    private fun Vec.length() = sqrt(this dot this)
}

package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sixhours.BedDay
import sixhours.CHAIR
import sixhours.Celebrations
import sixhours.EYES_IN_BED
import sixhours.EYE_HEIGHT
import sixhours.GroundAim
import sixhours.Season
import sixhours.Spot
import sixhours.Stretched
import sixhours.TapOrDrag
import sixhours.Thing
import sixhours.Vec
import sixhours.bedToTry
import sixhours.behind
import sixhours.landHoldsUp
import sixhours.leavesRoom
import sixhours.taste

private const val TAG = "SixHours"
private const val CONTROL = "control"
private const val HOUR = "hour"
private const val THIEF = "thief"
private const val HANDS = "hands"

/** The page with the words of the tour. */
private val WORDS_WIDTH = 1000.dp

/** Slower than on the table: around oneself, a shadow that sweeps too fast is unpleasant. */
private const val DAY_IN_SECONDS = 24.0

/** How far a hand that points from afar moves, in metres, to swing the sun through 45 degrees. */
private const val ARM = 0.9f

/** The table stays until the garden that rises from it hides it. Before that, the player would see an empty room. */
private const val TABLE_GOES = 1300L

/** How long a picture of the sky stays while the sun is pulled, in milliseconds. */
private const val AIR_RESTS = 60L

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

/** How long after the player's arrival the rays are made, and the first fine picture comes, in milliseconds: one thing after the other. */
private const val RAYS_WAIT = 1500L
private const val PICTURES_WAIT = 5000L

/** How long the player sees the garden from their own place before they get that of a bed, if they asked for it at the table. In milliseconds. */
private const val LOOKS_ROUND = 2500L

/**
 * The garden from inside, exactly as it was left on the table. Everything that moves there can be moved here too.
 * [made] was made ready while the table was on show. [onShow] is told that it can be seen, and says whether it is
 * still wanted. The table can be built from [onLeave] on, while the garden gets small. [onBack] waits for it, and
 * then makes the small garden vanish, which says when the table may be seen: one melts into the other, and there is never neither.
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
        Sounds(scene.land, still = scene.root, metre = 1f, score = above, ear = Vec(spot.x, EYE_HEIGHT, spot.z), calm = { scene.atRest }, gust = scene::gust, quiet = scene::quietMoment)
    }
    val thieves = remember { InsideThieves(game, scene) }
    val chair = remember { ChairInside(game, scene) }
    val seat = remember { BedView(game, scene, thieves, chair) }
    val scope = rememberCoroutineScope()
    val dawn = remember { HisMorning(context, scene, sounds, scope) }
    val haptics = rememberHaptics()
    val hands = remember { PlayersHands(context.applicationContext, context.activity(), scene) }
    val shadow = remember { PlayersShadow(scene, hands) }
    val hand = remember { InsideHand(game, scene, sounds, haptics, thieves, chair) }
    // Decided once: a page that comes later is never seen.
    val asks = remember { hands.mayAsk }

    // What the visit came here for: once the player goes on, it is ahead of them.
    val visited = remember { Visit.short.step }
    var playing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }

    /** Whether the garden was solved here, and her answer waits at the table. */
    var answered by remember { mutableStateOf(false) }

    // While something is in hand there is only the hour by the sun, and the sign of the bed that it is about.
    val aside = rememberAside(about = { if (holding) game.garden.bedToTry(spot, thieves.watch.bed)?.id else game.heldBed }) { holding || game.holding || chair.held }
    LaunchedEffect(holding, game.placing, thieves.watch.bed) {
        if (holding) Known.pulled = true
        if (game.placing) Known.moved = true
        if (thieves.watch.bed != null) Known.asked = true
    }

    val perMetre = SIGN_WIDTH.metersToDp.let { if (it.value in 30f..300f) it else 84.dp } / SIGN_WIDTH

    val tour = Visit.tour
    /** How far the garden has grown, and what makes it grow. */
    var grown by remember { mutableDoubleStateOf(0.0) }
    var wayIn: Job? by remember { mutableStateOf(null) }
    fun leave() {
        if (leaving) return
        leaving = true
        // Whoever leaves while the garden still grows has seen enough: it gets small again from there.
        if (!scene.atRest) {
            wayIn?.cancel()
            Visit.onTheWay = false
        }
        playing = false
        hand.release()
        // Nobody could read it here, whatever was taken in hand since.
        if (answered) game.answerComes()
        thieves.watch.dismiss()
        scope.launch {
            // From the place of a bed the way back leads through their own.
            val satInBed = seat.bed != null
            seat.standUp()
            while (!seat.still || !dawn.still) withFrameNanos {}
            if (dawn.on) {
                // He stays until there is a table, and then the sky hides him.
                launch { onLeave() }
                return@launch onBack { showTable ->
                    scene.showPages(false)
                    scene.goBehindTheSky(showTable)
                }
            }
            scene.depart(game.tableTurn, back = true)
            launch {
                // The system puts the table where the head points when it opens. In a bed one looks up at the sun, so
                // the garden first gets small in front of the player and brings their eyes down again.
                if (satInBed) delay(EYES_COME_DOWN)
                onLeave()
            }
            animate(SHRINK * grown.coerceAtLeast(0.1)) { scene.grow(grown * (1 - it)) }
            animate(LIE_BACK) { scene.straighten(1 - it) }
            Visit.steps.done("the garden is small again")
            // The table may take another second. The garden goes on getting smaller meanwhile, more and more slowly.
            val waiting = launch {
                val start = withFrameNanos { it }
                while (true) scene.dwindle((withFrameNanos { it } - start) / 1e9)
            }
            onBack { showTable ->
                waiting.cancel()
                scene.sayFarewell(showTable)
            }
        }
    }
    fun sitDown(id: String) {
        // A touch that ends the tour does nothing else.
        if (tour.on || leaving || !scene.atRest || !seat.still) return
        playing = false
        hand.release()
        seat.sitDown(id)
    }
    fun standUp() {
        playing = false
        hand.release()
        seat.standUp()
    }
    /** What a tab beside the table does. Whatever is in hand or asked about stays so, and a day that goes by stops, as there. */
    fun showDate(season: Season) {
        if (tour.on || leaving || !scene.atRest || !seat.still || season == game.season) return
        playing = false
        game.show(season)
        sounds.play(Sound.PAGE)
    }
    LaunchedEffect(Unit) {
        // A short visit that was left here: the player's own garden waits at the table.
        if (game.visiting) snapshotFlow { Visit.short.on || !Visit.arrived }.first { !it }.let { leave() }
    }
    TourInside(tour, game, scene, seat, dawn, playing, onLeave = ::leave)

    DisposableEffect(Unit) {
        onDispose {
            // Whatever is still in hand is put down, as the table does it.
            hand.release()
            seat.giveBackHour()
            hands.close()
            sounds.close()
            scene.close()
            thieves.close()
            dawn.close()
        }
    }
    LaunchedEffect(Unit) {
        wayIn = coroutineContext[Job]
        snapshotFlow { entered }.first { it }
        Visit.steps.done("the stage is open")
        // The first frame that shows everything takes longer than the others.
        repeat(2) { withFrameNanos {} }
        Visit.steps.done("the first frames are drawn")
        val shown = async {
            delay(TABLE_GOES)
            onShow()
        }
        Visit.rising = true
        // Behind that, the headset gets to know the country before it has to show all of it at once.
        val met = launch {
            while (!scene.landed) withFrameNanos {}
            scene.meetLand()
        }
        animate(RISE, scene::rise)
        Visit.steps.done("the small garden stands")
        if (!met.isCompleted) {
            // It stands before the player, small and upright, and has its petals until there is a country to grow into.
            if (!scene.landed) scene.celebrate()
            // The meadow comes long before the rest of the country, and spreads for as long as that takes. Land that comes
            // later still grows out of the ground around the player: see [InsideScene.addCountry].
            val start = withFrameNanos { it }
            var spreads: Long? = null
            var now = start
            while (landHoldsUp(scene.landed, met.isCompleted, (now - start) / 1e9)) {
                now = withFrameNanos { it }
                if (scene.hasMeadow) scene.waitInMeadow((now - (spreads ?: now.also { spreads = it })) / 1e9)
            }
            Visit.steps.done(if (scene.landed) "the land is there" else "the land comes later")
        }
        met.cancelAndJoin()
        animate(GROW) {
            grown = it
            scene.grow(it)
        }
        Visit.steps.done("the garden has grown")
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
            if (!leaving) shadow.load()
            // Whoever is on the way back by now has no use for them.
            delay(RAYS_WAIT)
            if (!leaving) scene.drawPath(game.sun)
            delay(RAYS_WAIT)
            if (!leaving) thieves.prepare()
            try {
                scene.invite()
                delay(PICTURES_WAIT)
                // Here, where there are frames to wait for.
                scene.sharpen { !game.placing && !leaving && seat.still }
                if (!leaving) scene.drawOtherPaths()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "the garden keeps its small pictures", e)
            }
            scene.settled = true
        }
        Visit.steps.done("inside the garden, at $spot")
        // Whoever asked at the table for the place of a bed sees the garden for a moment, and then as that bed does.
        val asked = Visit.toBed ?: return@LaunchedEffect
        Visit.toBed = null
        delay(LOOKS_ROUND)
        snapshotFlow { holding || game.placing }.first { !it }
        // Whoever has sat down by themselves meanwhile keeps their day.
        if (seat.bed == null) sitDown(asked)
    }
    LaunchedEffect(Unit) {
        followSun({ (dawn.on || seat.bed != null) to game.sun }, { dawn.sun ?: game.sun.direction(game.hour) }, scene::moveSun)
    }
    LaunchedEffect(Unit) {
        snapshotFlow { dawn.sun ?: game.sun.direction(game.hour) }
            .conflate()
            .collect {
                if (!scene.sky.needsAir(it)) return@collect
                scene.sky.showAir(withContext(Dispatchers.Default) { SkyDome.paintAir(it) }, it)
                // Each is a new picture for the headset, and the light around the sun goes with it in every frame. The last one always comes.
                delay(AIR_RESTS)
            }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            game.readHour(seconds.toDouble(), pages = !holding && !game.holding && !chair.held)
            scene.keepCat(game, sunHeld = holding)
            scene.tick(seconds)
            thieves.tick(seconds)
            chair.tick(seconds)
            shadow.tick(seconds)
            val free = !holding && !game.placing && !chair.held && !tour.on && !leaving
            hands.steal(free, seconds.toDouble(), sounds)
            hands.offer(free && !playing && Known.pulled, seconds.toDouble())
            last = now
        }
    }
    LaunchedEffect(Unit) {
        // The first one stands here already, unless it was changed just now.
        snapshotFlow { game.garden }.collect { scene.place(it) }
    }
    LaunchedEffect(Unit) { snapshotFlow { game.hintPlace(spot) }.collectLatest(scene::showHint) }
    LaunchedEffect(Unit) { snapshotFlow { game.sun }.drop(1).collect(scene::turnTo) }
    LaunchedEffect(Unit) { thieves.follow() }
    LaunchedEffect(Unit) { chair.follow() }
    LaunchedEffect(Unit) {
        // The app was opened again, and its table is about to come: from now on the sun is moved there.
        snapshotFlow { Visit.inside }.first { !it }
        playing = false
        hand.release()
        seat.giveBackHour()
    }
    LaunchedEffect(seat.bed) { sounds.hearFrom(Vec(scene.view.x, if (seat.bed == null) EYE_HEIGHT else EYES_IN_BED, scene.view.z)) }
    LaunchedEffect(Unit) { seat.follow(onSeated = {
        if (leaving || !Visit.inside) return@follow
        if (seat.bed == CHAIR) scope.launch { chair.satDown { sounds.play(Sound.HAPPY, chair.foot.metres()) } } else playing = true
    }) }
    LaunchedEffect(Unit) { snapshotFlow { game.happyNow }.drop(1).collect { scene.showHappy(it) } }
    LaunchedEffect(Unit) { snapshotFlow { game.faresNow }.collect { scene.showFares(it) } }
    LaunchedEffect(Unit) {
        // In a garden without numbers, the evening tells whoever sits in a bed how it fares. It does not matter who moved the sun.
        snapshotFlow { seat.bed?.takeIf { seat.still && !leaving && Visit.inside && game.evening } }
            .collect { id ->
                val before = game.happy
                if (id == null || !game.dayLived(id) || game.happy != before) return@collect
                // They look as they did, and the sounds below say nothing then.
                game.garden[id].let { sounds.play(if (game.fares(it) == Mood.HAPPY) Sound.HAPPY else Sound.UNHAPPY, it.foot().metres()) }
            }
    }
    LaunchedEffect(Unit) {
        var refining: Job? = null
        // What the lawn shows, and whether that is only the quick picture.
        var casting = scene.garden.casting
        var coarse = false
        var day = game.sun
        snapshotFlow { Triple(game.garden, game.sun, game.placing) }
            .drop(1)
            .conflate()
            .collect { (garden, sun, placing) ->
                val lawn = scene.painter ?: return@collect
                refining?.cancel()
                // The sun glides to another date. The lawn is painted once it is there, or it would stumble.
                if (sun !== day && !placing) delay(SUN_GLIDES)
                // While a thing is in hand, the lawn shows where the light is.
                if (placing && !game.level.byEye) scene.pools.show(lawn.turf, garden, withContext(Dispatchers.Default) { Visit.light.of(garden, sun) }, game.carried)
                else scene.pools.hide()
                // A bed changes nothing about it.
                if (garden.casting != casting || sun !== day) {
                    scene.showGround(withContext(Dispatchers.Default) { lawn.quickly(garden, Visit.light.of(garden, sun)) })
                    casting = garden.casting
                    day = sun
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
                    // It lies open beside the model when the player comes back to it: see leave().
                    answered = true
                    game.answerComes()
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
        snapshotFlow { Triple(game.saved(), game.progress(), game.satInBed) }
            .drop(1)
            .collectLatest {
                delay(300)
                saveGame(context, game)
            }
    }
    LaunchedEffect(holding || playing) { scene.sunMoves = holding || playing }
    LaunchedEffect(holding) { scene.sunHeld = holding }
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
    LaunchedEffect(game.heard) { sounds.music = game.heard.music }
    LifecycleStartEffect(game.heard.sounds) {
        Log.i(TAG, "the garden is on show")
        sounds.turn(game.heard.sounds)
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
                            if (tour.on) tour.stop() else if (scene.atRest && !leaving && seat.bed == null && seat.still) value.targetEntity?.let { if (chair.feels(it) && hand.steady) sitDown(CHAIR) else hand.tap(it, value.position) }
                        },
                    )
                },
        initial = { content, attachments ->
            hand.content = content
            scene.enter(content)
            entered = true
            attachments.entity(HOUR)?.let(scene::carryHour)
            // The page first: the signs keep clear of it.
            attachments.entity(CONTROL)?.let { scene.carryControl(it) }
            attachments.entity(CAPTION)?.let(scene::carryCaption)
            attachments.entity(HANDS)?.let(hands::carry)
            game.garden.beds.forEach { bed -> attachments.entity(bed.id)?.let { scene.carrySign(bed.id, it) } }
            thieves.names.forEachIndexed { i, name -> attachments.entity("$THIEF $i")?.let { thieves.carry(name, it) } }
        },
        attachments = {
            AttachmentPanel(CONTROL) {
                // Like the page on the table, it leaves the headset's text size out: its lines are counted, and would be cut.
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                    Box(Modifier.fades { aside.seen }.onAnyTouch { tour.stop() }) {
                        val play = { playing = !playing && !leaving && seat.still }
                        val bed = seat.bed?.let { id -> game.garden.beds.firstOrNull { it.id == id } }
                        if (game.visiting) VisitStrip(visited, game, bed, playing, onPlay = play, onNext = {
                            if (!leaving && scene.atRest && seat.still) {
                                Visit.short.goOn()
                                leave()
                            }
                        }, onLeave = Visit.short::stop)
                        else if (seat.bed == CHAIR) ChairControl(game, chair, playing, onPlay = play, onStandUp = ::standUp, onBack = ::leave)
                        else if (bed != null) BedControl(game, bed, playing, onPlay = play, onStandUp = ::standUp, onBack = ::leave)
                        else Control(game, spot, chair, hands, playing, asked = { thieves.watch.bed }, onPlay = play, onDate = ::showDate, onSit = { sitDown(it.id) }, onChair = { sitDown(CHAIR) }, onBack = ::leave)
                    }
                }
            }
            AttachmentPanel(CAPTION) { Caption(tour, WORDS_WIDTH, LARGE_LETTERS) }
            AttachmentPanel(HOUR) { Box(Modifier.endsTour(tour)) { HourSign { game.hourRead } } }
            scene.garden.beds.forEach { bed -> AttachmentPanel(bed.id) { Box(Modifier.endsTour(tour).fades { aside.seen(bed.id) }) { BedSign(game, bed.id, spot, asked = { thieves.watch.figures == bed.id }, hour = { if (aside.hides(bed.id)) game.hourOnPage else game.hourRead }) { hands.bed == bed.id } } } }
            if (asks) AttachmentPanel(HANDS) { Box(Modifier.fades { aside.seen }) { HandsQuestion(hands::answer) } }
            thieves.names.forEachIndexed { i, name -> AttachmentPanel("$THIEF $i") { Box(Modifier.endsTour(tour).fades { aside.seen }) { ThiefFace(name, perMetre * NAME_SHARP) } } }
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

/** The size of the one line that counts on a sign, and of the others, in dots. */
internal const val VERDICT = 40
internal const val SIGN_WISH = 26
internal const val SIGN_NOTE = 24

/** What the bed wants, and in one line whether its day suits it, with its hours for whoever [asked]. More only where it cannot be seen. */
@Composable
internal fun BedSign(game: Game, id: String, spot: Spot, asked: () -> Boolean, hour: () -> Double, underHand: () -> Boolean) {
    val bed = game.garden.things.firstOrNull { it.id == id } ?: return
    val crop = bed.crop ?: return
    val day = remember(game.garden, game.sun) { BedDay(game.garden, bed, game.sun) }
    val lit by remember(bed) { derivedStateOf { game.garden.isLit(Vec(bed.x, 0.0, bed.z), game.sun.direction(hour())) } }
    // Where nobody sees the bed, the sign hangs before what hides it, and has to say so.
    val behind = remember(game.garden) { game.garden.behind(spot, bed)?.let { "behind the ${it.label.lowercase()}" } }
    // While something is carried, its shadow is to be read. Without numbers only what the player has learned is known.
    val mood = if (game.placing) null else if (game.uncounted) game.fares(bed) else Mood.of(crop, day.hours)
    val words = if (game.uncounted) mood?.here ?: "Sit here to know" else mood?.let { if (asked()) "${hours(day)}, ${it.words}" else it.words.replaceFirstChar(Char::uppercase) } ?: NOT_NOW_SAID
    Row(
        Modifier.card(Paper, edge = if (mood == Mood.HAPPY) Leaf else Brass, edgeWidth = 3.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sketch(drawingOf(crop), Modifier.size(72.dp))
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Words("${crop.label}: ${if (asked()) crop.wish else crop.taste}", SIGN_WISH, color = InkSoft, weight = FontWeight.Bold, book = true)
            Words(words, VERDICT, color = mood?.color ?: InkSoft, weight = FontWeight.Bold)
            // The hours do not change for a hand: the rules know nothing of it.
            (if (lit && underHand()) "your hand takes it" else behind)?.let { Words(it, SIGN_NOTE, color = Night, weight = FontWeight.SemiBold) }
        }
    }
}

private fun Thing.foot() = Vec(x, 0.0, z)

/** A hand that stays this near to where it began, in metres, trembles and drags nothing. */
private const val TREMBLE = 0.009

/** How long after a drag a tap still belongs to it, in milliseconds. */
private const val AFTER_DRAG = 300L

/** Two taps in less time are one, in milliseconds. */
internal const val TWICE = 450L

/** What cannot be the distance of anything that was pinched, in metres. Then a usual one is taken. */
private val TRUE_DISTANCE = 0.3..30.0
private const val USUAL_DISTANCE = 3.0

/** The player's eyes when the garden comes, and as long as nobody tells of them. */
private val ON_ARRIVAL = Vec(0.0, EYE_HEIGHT, 0.0)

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
    private val chair: ChairInside,
) {
    var content: SpatialViewContent? = null
    private val spot = scene.spot

    /** From where the player points at what they hold. They may have walked, but not far while they hold it. */
    private var eyes = ON_ARRIVAL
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
    private val way = TapOrDrag(TREMBLE)
    private var releasedAt = 0L
    private var tappedAt = 0L

    /** Whether the hand has the sun now. */
    fun grab(entity: Entity?, start: Offset3D, kind: InteractionKind): Boolean {
        // A second hand does not take the first one's thing away unfinished.
        release()
        busy = true
        haptics.take()
        way.begin()
        this.kind = kind
        // Nobody carries a shed that is three times as large: from the place of a bed only the sun can be moved.
        val his = scene.view === spot && entity != null && chair.feels(entity)
        val thing = if (scene.view === spot) entity?.let(scene::movableAt)?.takeUnless { game.guarded(it.id) } else null
        // The sun is as far away from everywhere.
        eyes = scene.eyes?.takeIf { his || thing != null } ?: ON_ARRIVAL
        val place = convert(start) ?: eyes
        val far = (place - eyes).length()
        val clear = far in TRUE_DISTANCE
        Log.i(TAG, "inside: grab ${if (his) CHAIR else thing?.id ?: "the sun"}, $kind, $far m away")
        // What is pointed at from afar sweeps as far as the ray does. In the fingers it moves as far as the hand.
        val fingers = kind == InteractionKind.DirectPinch || kind == InteractionKind.Poke
        reach = if (fingers) ARM.toDouble() else if (clear) far.coerceAtLeast(0.6) else USUAL_DISTANCE
        stretched = Stretched()
        lastHand = null
        held = if (his) CHAIR else thing?.id
        if (held == null) {
            // The sun itself stays under the hand. The sky around it goes twice as fast, or a day would take many pulls.
            val toSun = scene.view.toGarden((place - eyes) * (1 / far.coerceAtLeast(0.01))) dot game.sun.direction(game.hour)
            pull = if (clear && toSun > NEAR_THE_SUN) 1.0 else 2.0
            return true
        }
        foot = thing?.foot() ?: chair.foot
        val aside = spot.around(foot)
        at = if (clear) place else aside
        aim = GroundAim(aside, at, eyes)
        if (thing != null) {
            game.grab(placing = true, thing.id)
            scene.lift(thing)
        } else chair.lift()
        sounds.play(Sound.PICK, foot.metres())
        return false
    }

    /** [by] is where the hand itself is, if the system tells. */
    fun drag(step: Offset3D, by: Offset3D?) {
        if (!busy) return
        val given = (convert(step) ?: return) - (convert(Offset3D(0f, 0f, 0f)) ?: return)
        val moved = if (kind == InteractionKind.GazePinch) scene.head.pinched(given) else given
        if (kind == InteractionKind.GazePinch) stretched.add(moved.length(), wayOfHand(by))
        // A system that tells only of the hand itself: it swings what it holds from the lap.
        val swing = if (kind == InteractionKind.GazePinch && !stretched.isSo) ARM.toDouble() else reach
        way.add(moved, larger = swing / ARM)
        // The rays are for looking. Not sooner: a tap that trembles begins as a drag, and it may be the second one.
        if (way.isDrag) thieves.watch.dismiss()
        val id = held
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
        if (id == CHAIR) return chair.carry(foot)
        // The app was opened again in the middle of this, and the game went back to another garden.
        if (game.garden.things.none { it.id == id }) return
        val landing = game.landing(id, foot.x, foot.z, spot)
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
        Log.i(TAG, "inside: let go of ${held ?: "the sun"} after ${way.farthest} m, reach $reach, ${if (stretched.isSo) "stretched" else "as the hand"}, at ${game.hour} h")
        val id = held ?: return
        held = null
        if (id == CHAIR) {
            chair.letGo()
            return sounds.play(Sound.PUT, chair.foot.metres())
        }
        game.release()
        // The scene hears of the last move a moment later, and the thing must not fall back first.
        scene.place(game.garden)
        scene.letGo()
        game.garden.things.firstOrNull { it.id == id }?.let { sounds.play(Sound.PUT, it.foot().metres()) }
    }

    /** Whether a tap now is one, and not the end of a drag. */
    val steady
        get() = !way.isDrag || !busy && SystemClock.uptimeMillis() - releasedAt >= AFTER_DRAG

    /** A bed first shows its light. Then a quarter turn, for as much as there is room. */
    fun tap(entity: Entity, tapped: Offset3D) {
        // The end of a drag can look like a tap.
        val now = SystemClock.uptimeMillis()
        if (way.isDrag && (busy || now - releasedAt < AFTER_DRAG)) return
        // One pinch that trembles is not two: the second would turn what the first has asked about.
        if (now - tappedAt < TWICE) return
        tappedAt = now
        haptics.tap()
        // What can be taken stands before him.
        if (scene.bedAt(entity) == null && scene.movableAt(entity) == null && convert(tapped)?.let { at -> scene.strokeCat(at) { sounds.play(Sound.PURR, it.metres()) } } == true) return
        if (!thieves.tapTurns(scene.bedAt(entity))) {
            // Asked, or, if it is dug in, perhaps asked no more.
            thieves.watch.bed?.let { sounds.play(Sound.PICK, game.garden[it].foot().metres()) }
            return
        }
        val thing = scene.movableAt(entity)
        if (thing == null || game.guarded(thing.id)) {
            scene.nod(entity, guarded = thing)?.let { sounds.play(Sound.PICK, it.foot().metres()) }
            return
        }
        val landing = game.turning(thing.id, spot)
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

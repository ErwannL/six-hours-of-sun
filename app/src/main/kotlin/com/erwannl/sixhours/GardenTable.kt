package com.erwannl.sixhours

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.geometry.Offset3D
import com.pico.spatial.ui.platform.metersToDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import sixhours.SunMap
import sixhours.Celebrations
import sixhours.DOTS_PER_METRE
import sixhours.LARGER
import sixhours.LEVELS
import sixhours.LessonPart
import sixhours.MELTS
import sixhours.NOTE_AT
import sixhours.PANEL_AT
import sixhours.PANEL_LARGER
import sixhours.PANEL_PITCH
import sixhours.PANEL_YAW
import sixhours.TapOrDrag
import sixhours.Thing
import sixhours.Vec
import sixhours.fixedUnder
import sixhours.swing

/** The table: a plot of land, the sun above it and a panel beside it. */
@Composable
fun GardenTable(game: Game, opening: Boolean = false, onStands: () -> Unit = {}, onSeeAs: (Thing) -> Unit = {}, onStepInside: (() -> Unit)? = null) {
    val context = LocalContext.current
    val steps = remember { Steps("table") }
    val scene = remember { Scene(Visit.models).also { steps.done("scene") } }
    val thieves = remember { SunThieves(game, scene) }
    val save = remember { context.getSharedPreferences("hands", Context.MODE_PRIVATE) }
    val sounds = remember { Sounds(scene.table, still = scene.root, metre = SCALE) }
    val moment = remember { SolvedMoment(game, scene) }
    // Once the player has moved the sun, nobody has to show how.
    var knowsSun by remember { mutableStateOf(save.getBoolean(KNOWS_SUN, false)) }
    val tour = Visit.tour
    val firstSteps = rememberFirstSteps(game)
    // Before there is a page, a hand of light shows the first garden: once, and to nobody who knows it.
    val lesson = remember {
        if (!needsLesson(game, firstSteps)) null
        else GhostLesson(game, LessonOnScene(scene, sounds), firstSteps, { needsLesson(game, firstSteps, going = true) && !tour.on && !Visit.inside }) { thieves.watch.dismiss() }
    }
    val page = remember { Entity().apply { shown(lesson == null) } }
    val note = remember { Entity().apply { shown(lesson != null) } }
    val letter = remember { LetterOnTable(scene.root) }
    val haptics = rememberHaptics()
    // Nothing to read hangs around while something is in hand, but the sign of the bed that it is about.
    val aside = rememberAside(about = { game.heldBed }) { game.holding }
    // The page also makes room for the letter, which opens where it is.
    val pageAside = rememberAside { game.holding || game.reading || game.answering }
    val hand = remember {
        Hand(game, scene, sounds, haptics, moment, thieves, lesson) {
            if (!knowsSun) {
                knowsSun = true
                save.edit().putBoolean(KNOWS_SUN, true).apply()
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            // Whatever is still in hand here is put down, or the next table opens with it in the air. Only here: this
            // table may go late, when the player has something in hand in the full-size garden.
            hand.release()
            lesson?.close()
            scene.close()
            thieves.close()
            letter.close()
        }
    }
    // The full-size garden shows what was here when its stage opened. From then on nothing may change on this side.
    LaunchedEffect(Unit) { snapshotFlow { Visit.inside }.collect { if (it) hand.release() } }
    val touch = remember { TourTouch(tour) }
    var standing by remember { mutableIntStateOf(-1) }
    var painted by remember { mutableStateOf(false) }
    // The hour of the first morning, which goes by while the first garden comes up.
    var dawn by remember { mutableStateOf(Visit.sunrise()) }
    val openingNow by rememberUpdatedState(opening)
    TourOnTable(tour, game, scene, sounds, { standing }, { letter.ink >= 1f && !game.answering }, opening, onStepInside, { thieves.watch.show(it) }) { moment.skip(takesSun = true) }
    GardenLooksForward(scene, sounds, opening)
    val signWidth = SIGN_WIDTH.metersToDp.let { if (it.value in 30f..300f) it else (SIGN_WIDTH * DOTS_PER_METRE).dp }

    LaunchedEffect(Unit) {
        steps.done("first frame")
        // Which plants come first depends on it.
        scene.showHappy(game.happyNow)
        scene.load(game.garden.things, game.level.place)
        steps.done("tray and lawn")
        var built: Any? = null
        snapshotFlow { game.garden to game.level.place }
            .collect { (garden, place) ->
                // In the player's own garden, things come and go while it is open.
                val wanted = Triple(game.levelIndex, garden.things.map { it.id }, place.house)
                if (wanted != built) scene.build(garden.things, place)
                built = wanted
                // The models that a hint is about may only have come now.
                scene.showHint(hinted(game))
                // The garden can have changed while its models were loading. Then it comes by again.
                if (garden == game.garden) scene.place(garden)
                standing = wanted.first
            }
    }
    LaunchedEffect(Unit) {
        // Once the light lies on the lawn too, and two frames have shown it. A hidden volume may have no frames.
        snapshotFlow { standing >= 0 && painted }.first { it }
        withTimeoutOrNull(1000) { repeat(2) { withFrameNanos {} } }
        steps.done("it stands")
        onStands()
    }
    LaunchedEffect(Unit) {
        // What the player does not see yet, and better pictures for what they see.
        snapshotFlow { standing to Visit.models.came }
            .collectLatest { (level, _) ->
                if (level >= 0) scene.finish { !game.placing && !game.touring && !openingNow && !Visit.inside && lesson?.shows != true }
            }
    }
    LaunchedEffect(Unit) {
        var away = false
        snapshotFlow { Visit.shrinking }
            .collect { shrinking ->
                if (shrinking) scene.sprout(0.0)
                else if (away) {
                    // The garden from around the player melts away now: see core WayBack.kt. A volume that gets no
                    // frames is there at once, rather than never.
                    withTimeoutOrNull(LONGEST_SPROUT) { animate(MELTS, scene::sprout) }
                    scene.sprout(1.0)
                    scene.feelAgain()
                    launch { scene.welcomeBack { openingNow || moment.playing } }
                }
                away = shrinking
            }
    }
    LaunchedEffect(Unit) {
        var melted = false
        snapshotFlow { Visit.rising }
            .collectLatest { rising ->
                if (rising) {
                    melted = true
                    // The small garden is there first: never a moment with neither.
                    delay(COMES_FIRST)
                    animate(MELTS) { scene.sprout(1 - it) }
                } else if (melted && !Visit.shrinking) {
                    // The garden did not come after all.
                    melted = false
                    scene.sprout(1.0)
                    scene.feelAgain()
                }
            }
    }
    LaunchedEffect(Unit) { scene.loadAnimals() }
    LaunchedEffect(Unit) { letter.follow(game, sounds) { standing == game.levelIndex && painted } }
    LaunchedEffect(Unit) { fathersChair(game, scene.table, SCALE) { scene.stand.eye * (1 / SCALE.toDouble()) } }
    LaunchedEffect(Unit) { chairOnTable(game, scene.table, SCALE) }
    LaunchedEffect(Unit) {
        lesson?.play(ready = { standing >= 0 && painted && dawn == null }, busy = { hand.holds })
        Visit.teaching = false
    }
    LaunchedEffect(Unit) {
        // The note goes and the page unfolds, as soon as the lesson is over.
        if (lesson == null) return@LaunchedEffect
        snapshotFlow { lesson.on }.first { !it }
        note.shown(false)
        if (!Visit.tour.on) sounds.play(Sound.PAGE)
        val start = withFrameNanos { it }
        var part = 0f
        while (part < 1) {
            part = ((withFrameNanos { it } - start) / 1e9f / UNFOLDS).coerceAtMost(1f)
            page.shown(true, 0.7f + 0.3f * part * (2 - part))
        }
    }
    // Once for each garden: whoever sleeps is not woken because the table turns.
    LaunchedEffect(Unit) { snapshotFlow { game.levelIndex }.collect { scene.giveBeds(game.tableTurn) } }
    LaunchedEffect(Unit) {
        // A solved garden: the next one can be on its way while the player looks around.
        snapshotFlow { LEVELS.getOrNull(game.levelIndex + 1)?.takeIf { game.solved } }
            .collectLatest { next ->
                // Never together with the garden that the player still waits for.
                snapshotFlow { standing >= 0 && painted }.first { it }
                while (Memory.short) delay(1000)
                next?.let { scene.prepare(it.garden.things, it.place) }
            }
    }
    LaunchedEffect(Unit) {
        scene.turnTable(game.tableTurn)
        snapshotFlow { game.tableTurn }.collect { scene.aimTable(it) }
    }
    LaunchedEffect(Unit) {
        val celebrations = Celebrations()
        // A thing still in hand has not solved anything: it may only be passing by.
        snapshotFlow { Triple(game.page, game.solved && !game.placing, game.garden == game.level.garden) }
            .collectLatest { (level, solved, untouched) ->
                if (celebrations.due(level, solved, untouched)) {
                    game.answerComes()
                    moment.play()
                }
                // The first garden is solved, and its golden day was seen or sent away: the lesson is over.
                if (solved && level == 0) firstSteps.solved()
            }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { hinted(game) to game.levelIndex }
            .collect { (there, _) -> scene.showHint(there) }
    }
    LaunchedEffect(Unit) { snapshotFlow { game.sun to game.level.nap }.collect { (sun, nap) -> scene.drawArc(sun, nap) } }
    LaunchedEffect(Unit) {
        // The sun comes up over a table that is still empty, and the shadows are there when the things come.
        val sun = game.sun
        val aim = game.hour
        if (dawn != null) {
            var part = 0f
            var last = withFrameNanos { it }
            // Whoever takes the sun, or opens another garden, has it at once.
            while (part < 1 && game.hour == aim && game.sun === sun) {
                val eased = part * part * (3 - 2 * part)
                val hour = sun.sunrise + (aim - sun.sunrise) * eased
                dawn = hour
                scene.moveSun(sun.direction(hour), coarse = true)
                val now = withFrameNanos { it }
                part += ((now - last) / 1e9f).coerceAtMost(0.1f) / DAWN
                last = now
            }
            dawn = null
        }
        followSun({ game.levelIndex to game.sun }, { game.sun.direction(game.hour) }) { scene.moveSun(it) }
    }
    LaunchedEffect(Unit) {
        // A drag goes through many gardens: only one where the hand rests is worth writing down.
        snapshotFlow { Triple(game.saved(), game.progress(), game.soundOn) }
            .collectLatest {
                delay(300)
                saveGame(context, game)
            }
    }
    LaunchedEffect(Unit) { thieves.follow() }
    PlaySounds(game, scene, sounds)
    LaunchedEffect(Unit) { sounds.feelShade(game, thieves.watch, metre = SCALE) }
    LaunchedEffect(Unit) { haptics.feelHappy(game) }
    LaunchedEffect(Unit) { showNap(game, scene, sounds) }
    LaunchedEffect(Unit) {
        snapshotFlow { game.happyNow }.collect { scene.showHappy(it) }
    }
    LaunchedEffect(Unit) {
        val lawn = Visit.lawn.onTable(context)
        // The shadows are the real sun's work. The picture only holds the light of a whole day.
        var shown: SunMap? = null
        var coarse = false
        snapshotFlow { Triple(game.garden, game.sun, game.placing) }
            .conflate()
            .collect { (garden, sun, placing) ->
                val map = withContext(Dispatchers.Default) { Visit.light.of(garden, sun) }
                if (placing && !game.level.byEye) scene.pools.show(lawn.grass, garden, map, game.carried) else scene.pools.hide()
                // A bed changes nothing about it. Its tufts come back once the hand has let go.
                if (map !== shown || coarse && !placing) {
                    coarse = placing
                    scene.showGround(withContext(Dispatchers.Default) { lawn.paint(map, garden, coarse = placing) })
                }
                shown = map
                painted = true
            }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // After a pause, life goes on from where it stopped.
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            scene.tick(seconds)
            thieves.tick(seconds)
            // While the hand of light has something to show, the sparks wait.
            val mayTry = lesson == null || !lesson.on || lesson.part == LessonPart.SUN_IS_YOURS
            scene.showTrail(!knowsSun && game.page == 0 && dawn == null && mayTry, game.sun, game.hour)
            last = now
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
                            Log.i(TAG, "grab ${value.interactionKind} ${value.targetEntity?.id}")
                            if (!touch.drags() && !Visit.inside) hand.grab(value.targetEntity, at)
                        },
                        onDragEnd = {
                            touch.dragEnds()
                            hand.release()
                        },
                        onDragCancel = {
                            touch.dragEnds()
                            hand.release()
                        },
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
                            if (!touch.taps() && !Visit.inside) value.targetEntity?.let { hand.tap(it, value.position) }
                        },
                    )
                },
        initial = { content, attachments ->
            hand.content = content
            content.addEntity(scene.root)
            attachments.entity(PANEL)?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    // What holds it is hidden before the page is wanted: see [Entity.shown].
                    position = Vector3.ZERO
                    eulerAngles = EulerAngles(PANEL_PITCH.toFloat(), PANEL_YAW.toFloat(), 0f)
                    scaleVector = Vector3(1f, 1f, 1f) * PANEL_LARGER.toFloat()
                }
                page.addChild(panel)
            }
            attachments.entity(NOTE)?.let { paper ->
                paper.components[TransformComponent::class.java]?.apply {
                    eulerAngles = EulerAngles(PANEL_PITCH.toFloat(), PANEL_YAW.toFloat(), 0f)
                    scaleVector = Vector3(1f, 1f, 1f) * PANEL_LARGER.toFloat()
                }
                note.addChild(paper)
            }
            page.position = PANEL_AT.metres()
            note.position = NOTE_AT.metres()
            listOf(page, note).forEach(scene.root::addChild)
            attachments.entity(LETTER)?.let(letter::carry)
            attachments.entity(CAPTION)?.let(scene.root::hangCaption)
            attachments.entity(HOUR)?.let(scene::carryLabel)
            scene.signs.forEachIndexed { i, sign -> attachments.entity("$BED_SIGN $i")?.let(sign::carry) }
            thieves.names.names.forEachIndexed { i, name -> attachments.entity("$THIEF $i")?.let { thieves.names.carry(name, it) } }
        },
        attachments = {
            AttachmentPanel(PANEL) {
                Box(Modifier.fades { pageAside.seen }.onAnyTouch(blocked = { Visit.inside }) { if (tour.on) tour.stop() else moment.skip() }) {
                    if (game.touring) TourPage(tour, game, opening)
                    else Panel(game, firstSteps, opening, thieves.watch.chosen, onTour = { tour.start() }.takeIf { !opening }, onSeeAs = onSeeAs, onStepInside = onStepInside)
                }
            }
            if (lesson != null) AttachmentPanel(NOTE) {
                Box(Modifier.fades { aside.seen }) {
                    LessonNote(
                        game,
                        lesson,
                        onTour = {
                            lesson.stop()
                            tour.start()
                        },
                        onSkip = {
                            lesson.stop()
                            firstSteps.skip()
                        },
                    )
                }
            }
            AttachmentPanel(LETTER) {
                Box(Modifier.onAnyTouch(blocked = { Visit.inside || tour.on }) { if (tour.on) tour.stop() else moment.skip() }) { LetterSheet(letter, game, onSeeAs = { if (!opening) onSeeAs(it) }) }
            }
            AttachmentPanel(CAPTION) { TableCaption(tour) }
            AttachmentPanel(HOUR) { HourSign { dawn ?: lesson?.hour ?: game.hour } }
            scene.signs.forEachIndexed { i, sign ->
                AttachmentPanel("$BED_SIGN $i") {
                    Box(Modifier.fades { aside.seen(sign.bed) }) {
                        SignFace(game, sign, signWidth) {
                            // Like any other touch it ends the tour, or the golden day.
                            if (!touch.taps()) {
                                moment.skip()
                                lesson?.touched()
                                thieves.watch.toggle(it)
                            }
                        }
                    }
                }
            }
            thieves.names.names.forEachIndexed { i, name ->
                AttachmentPanel("$THIEF $i") { Box(Modifier.fades { aside.seen }) { ThiefFace(name, signWidth / SIGN_WIDTH) } }
            }
        },
    )
}

/** How long the first morning takes, in seconds: about as long as the first garden needs to come. */
private const val DAWN = 5f

/** The longest that the table takes to come after a visit to the full-size garden, in milliseconds. */
private const val LONGEST_SPROUT = 1500L

/** How long the page takes to unfold after the first lesson, in seconds. */
private const val UNFOLDS = 0.35f

/** Whether the player has still to find out how the garden is played. A lesson that is [going] may have moved the bed. */
internal fun needsLesson(game: Game, steps: FirstSteps, going: Boolean = false) =
    Visit.teaching && !game.touring && game.levelIndex == 0 && steps.step < (if (going) DONE else READ) &&
        game.stars(0) == 0 && (going || game.garden == game.level.garden)

private const val TAG = "SixHours"
private const val PANEL = "panel"
private const val NOTE = "note"
private const val LETTER = "letter"
private const val HOUR = "hour"
private const val BED_SIGN = "sign"
private const val THIEF = "thief"
private const val KNOWS_SUN = "knows the sun"

/** The thing of the hint: where it stands, and once the player asks for more, where the hint wants it. */
private fun hinted(game: Game): Thing? {
    val hint = game.hint ?: return null
    val thing = game.garden.things.firstOrNull { it.id == hint.thingId }
    return if (game.placeShown) thing?.copy(x = hint.x, z = hint.z, turned = hint.turned) else thing
}

/** Tells of every press, and leaves it to whatever was pressed, unless that is [blocked]. */
internal fun Modifier.onAnyTouch(blocked: () -> Boolean = { false }, action: () -> Unit) =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                // Asked first: a touch that ends the tour does nothing else.
                val stops = blocked()
                action()
                if (stops) event.changes.forEach { it.consume() }
            }
        }
    }

/** The sounds that follow the garden itself. The hand plays its own. */
@Composable
private fun PlaySounds(game: Game, scene: Scene, sounds: Sounds) {
    LaunchedEffect(Unit) {
        sounds.load()
        sounds.glide()
    }
    DisposableEffect(Unit) { onDispose { sounds.close() } }
    LaunchedEffect(Unit) { snapshotFlow { game.garden }.collect { sounds.settle(it.things) } }
    LaunchedEffect(Unit) { sounds.follow(game) }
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
    LaunchedEffect(Unit) { sounds.singWithSun(game) { scene.sunPosition } }
    LaunchedEffect(Unit) {
        snapshotFlow { game.tableTurn to game.levelIndex }
            .runningReduce { before, now ->
                if (now.second == before.second) sounds.play(Sound.TABLE)
                now
            }
            .collect {}
    }
    LaunchedEffect(Unit) {
        // Solving happens when the hand lets go, not on the way past a good spot.
        // Picking something up in a solved garden and putting it back is not solving it again.
        var last = game.garden.takeIf { game.solved }
        snapshotFlow { game.page to game.solved }
            .runningReduce { before, now ->
                if (now.second && !before.second && now.first == before.first && game.garden != last) sounds.play(Sound.SOLVED)
                if (now.second) last = game.garden
                now
            }
            .collect {}
    }
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(game.page, game.garden, game.happy) }
            .runningReduce { before, now ->
                val (level, garden, happy) = now
                // A garden that is opened or put back has nothing to say yet, nor has a bed that was taken out.
                if (level == before.first && garden !== game.level.garden) {
                    fun spotOf(ids: Set<Pair<Any, String>>) = garden.things.firstOrNull { thing -> ids.any { it.second == thing.id } }?.spot()
                    val better = spotOf(happy - before.third)
                    val worse = spotOf(before.third - happy)
                    if (better != null) sounds.play(Sound.HAPPY, better)
                    else if (worse != null) sounds.play(Sound.UNHAPPY, worse)
                }
                now
            }
            .collect {}
    }
}

private fun Thing.spot() = Vec(x, 0.0, z).onTable()

/** A hand that stays this near to where it began, in metres, trembles and drags nothing. */
private const val TREMBLE = 0.006

/** How long after a drag a tap still belongs to it, in milliseconds. */
private const val AFTER_DRAG = 300L

/** Turns a drag, which arrives as small steps in pixels, into a place in the garden. */
private class Hand(
    private val game: Game,
    private val scene: Scene,
    private val sounds: Sounds,
    private val haptics: Haptics,
    private val moment: SolvedMoment,
    private val thieves: SunThieves,
    private val lesson: GhostLesson?,
    private val onSunMoved: () -> Unit,
) {
    var content: SpatialViewContent? = null
    private var held: Entity? = null

    /** Whether there is something in the player's hand. */
    val holds
        get() = held != null
    private var page = 0
    private var at = Vector3.ZERO
    private val way = TapOrDrag(TREMBLE)
    private var releasedAt = 0L
    private var tappedAt = 0L

    fun grab(entity: Entity?, start: Offset3D) {
        // A second hand does not take the first one's thing away unfinished.
        if (held != null) release()
        way.begin()
        val thing = entity?.let(::thingOf)
        val sun = entity != null && scene.isSun(entity)
        // Nothing there: only the golden day ends, as with any touch. The letter and the page stay as they are.
        if (entity == null || thing == null && !sun && !scene.isEdge(entity)) return moment.skip()
        if (thing != null && game.guarded(thing.id)) return refuse(thing)
        // The lawn behind a house moves the sun, also for whoever wanted the house.
        haptics.take()
        held = entity
        page = game.page
        // Out of the hand of light, from where that had it.
        val shown = lesson?.touched(thing?.id)
        moment.skip(takesSun = sun)
        game.grab(placing = thing != null, thing?.id)
        thieves.grabbed(thing?.id)
        when {
            // The hand keeps its own position, so that snapping to the grid never eats small moves.
            thing != null -> {
                at = shown?.let { (x, z) -> Vec(x, 0.0, z).onTable() } ?: thing.spot()
                scene.lift(thing)
                shown?.let { (x, z) -> game.landing(thing.id, x, z).let { scene.carry(x, z, it, it.thing) } }
                sounds.play(Sound.PICK, at)
            }
            sun -> {
                at = scene.sunPosition
                scene.grabSun(true)
            }
            else -> at = onEdge(start)
        }
    }

    fun tap(entity: Entity, spot: Offset3D) {
        // The end of a drag can look like a tap, and must not turn what was just put down.
        if (way.isDrag && (held != null || SystemClock.uptimeMillis() - releasedAt < AFTER_DRAG)) return
        // One pinch that trembles is not two, and must not cost two moves.
        val now = SystemClock.uptimeMillis()
        if (now - tappedAt < TWICE) return
        tappedAt = now
        moment.skip()
        haptics.tap()
        lesson?.touched()
        val id = thingOf(entity)?.id
        if (id == null) {
            if (scene.isSun(entity) && thieves.tappedLawn(inRoom(spot))) return
            val fixed = fixedAt(entity, spot) ?: return
            scene.nod(fixed)
            return sounds.play(Sound.PICK, fixed.spot())
        }
        if (game.guarded(id)) return refuse(game.garden[id])
        if (!thieves.tapTurns(id)) return sounds.play(Sound.PICK, scene.positionOf(entity))
        val landing = game.turning(id)
        val before = game.garden
        game.turn(id)
        scene.showTurnOf(id, landing)
        if (game.garden != before) sounds.play(Sound.TURN, scene.positionOf(entity))
    }

    /** Somebody guards [thing] at this hour. The page says until when, beside what it takes. */
    private fun refuse(thing: Thing) {
        // A pinch that trembles comes as a drag and then as a tap, and is refused once.
        tappedAt = SystemClock.uptimeMillis()
        moment.skip()
        scene.nod(thing)
        thieves.watch.choose(thing.id)
        game.putLetterAway()
        sounds.play(Sound.PICK, thing.spot())
    }

    fun drag(step: Offset3D, kind: InteractionKind) {
        val entity = held ?: return
        // Another garden, or the tour, was opened under the hand: what it holds may be on that table too, but nobody took it there.
        if (game.page != page) return release()
        val sun = scene.isSun(entity)
        // A thing held in the fingers goes where they go; one held by a glance or a ray follows the aim.
        val pointing = !sun && kind != InteractionKind.DirectPinch && kind != InteractionKind.Poke
        val moved = inVolume(step) ?: return
        way.add(moved.asVec())
        if (scene.isEdge(entity)) {
            val next = at + scene.ontoEasel(moved, pointing)
            scene.swingTable(swing(at.asVec(), next.asVec(), TOO_CLOSE))
            at = next
            return
        }
        at += scene.ontoTable(moved, pointing)
        if (sun) {
            val before = game.hour
            game.dragSun(at.onSunPath(), scene.eyeOnSunPath)
            haptics.sunWent(before, game.hour)
            if (way.isDrag) onSunMoved()
        } else {
            val id = thingOf(entity)?.id ?: return
            val spot = at.inGarden()
            val landing = game.landing(id, spot.x, spot.z)
            game.move(id, spot.x, spot.z)
            scene.carry(spot.x, spot.z, landing, game.garden[id])
        }
    }

    fun release() {
        val entity = held ?: return
        held = null
        haptics.letGo()
        releasedAt = SystemClock.uptimeMillis()
        game.release()
        val thing = thingOf(entity)
        when {
            thing != null -> {
                // The scene hears of the last move a moment later, and the thing must not fall back first.
                scene.place(game.garden)
                scene.letGo()
                sounds.play(Sound.PUT, thing.spot())
            }
            scene.isSun(entity) -> scene.grabSun(false)
            scene.isEdge(entity) -> game.turnTableTo(scene.restTable())
        }
    }

    /** Nothing while a garden opens: what stands there is then still from the last one. */
    private fun thingOf(entity: Entity): Thing? {
        val id = scene.thingAt(entity) ?: return null
        return game.garden.things.firstOrNull { it.id == id }
    }

    /**
     * What cannot be moved and was pinched or tapped at [spot]. It has nothing to take hold of, so that no hand is stopped by
     * it on its way to a bed or to the sun: the pinch goes on to the lawn, and the look there tells what is in between.
     */
    private fun fixedAt(entity: Entity, spot: Offset3D): Thing? {
        if (scene.isBall(entity) || scene.building) return null
        val at = inRoom(spot) ?: return null
        return game.garden.fixedUnder(scene.fromMiddleOfTable(at).inGarden(), scene.stand)
    }

    /** Where the hand took the edge. If that is unclear, it took the side in front of the player. */
    private fun onEdge(start: Offset3D): Vector3 {
        val from = inRoom(start)?.let(scene::fromMiddle)
        return from?.takeIf { hypot(it.x, it.z) in 0.2f * DRAWN..0.55f * DRAWN } ?: Vector3(0f, 0f, 0.3f * DRAWN)
    }

    private fun inRoom(at: Offset3D) =
        content?.convertPosition(Vector3(at.x, at.y, at.z), ViewCoordinateSpace.Local, scene.root)

    /** The conversion gives sizes in metres but leaves out how the table is turned. */
    private fun inVolume(step: Offset3D): Vector3? {
        val view = content ?: return null
        fun convert(v: Vector3) = view.convertPosition(v, ViewCoordinateSpace.Local, scene.root)
        return convert(Vector3(step.x, step.y, step.z)) - convert(Vector3.ZERO)
    }
}

/** How near the middle of the table a hand cannot turn it, in metres. */
private const val TOO_CLOSE = 0.06 * LARGER

private fun Vector3.asVec() = Vec(x.toDouble(), y.toDouble(), z.toDouble())

/** The small garden rises for so long, in milliseconds, before the one on the table melts away. */
private const val COMES_FIRST = 150L

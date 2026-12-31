package com.erwannl.sixhours

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.metersToDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.floor
import sixhours.SunMap
import sixhours.Celebrations
import sixhours.DOTS_PER_METRE
import sixhours.FirstMorning
import sixhours.LEVELS
import sixhours.LONGEST_BLANK
import sixhours.LessonPart
import sixhours.MELTS
import sixhours.NOTE_AT
import sixhours.PANEL_AT
import sixhours.PANEL_LARGER
import sixhours.PANEL_PITCH
import sixhours.PANEL_YAW
import sixhours.Thing
import sixhours.Unboxed
import sixhours.Vec
import sixhours.pageTurned

/** The table: a plot of land, the sun above it and a panel beside it. */
@Composable
fun GardenTable(game: Game, opening: Boolean = false, onStands: () -> Unit = {}, onSeeAs: (Thing) -> Unit = {}, onStepInside: (() -> Unit)? = null) {
    val context = LocalContext.current
    val steps = remember { Steps("table") }
    // The box is closed at the first look, wherever the sun is.
    val lid = remember { Visit.opensBox }
    // Whether the player comes back from the full-size garden, which is still small before them.
    val back = remember { Visit.shrinking }
    val scene = remember {
        Scene(Visit.models).also {
            it.arriving = back
            // Nothing hangs in the air before the box is there.
            if (!back) it.sprout(0.0)
            it.nextHouse = game.waiting?.second?.house
            steps.done("scene")
        }
    }
    val thieves = remember { SunThieves(game, scene) }
    val asking = remember { Asking({ thieves.watch.figures }, thieves.watch::toggle) }
    val save = remember { context.getSharedPreferences("hands", Context.MODE_PRIVATE) }
    val sounds = remember {
        // Each sound holds up a picture. After a trip the music waits for moments in which nobody notices.
        Sounds(scene.table, still = scene.root, metre = SCALE, calm = { !scene.arriving }, quiet = if (back) scene::quietMoment else null)
    }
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
        TableHand(game, scene, sounds, haptics, moment, thieves, lesson) {
            // What somebody learns on a short visit belongs to that.
            if (!knowsSun && !game.touring) {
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
    // Which house that is. In the player's own garden another place brings another one.
    var housed by remember { mutableStateOf("") }
    // The page turns together with the garden, and is blank until then, unless that takes too long.
    var tooLong by remember { mutableIntStateOf(-1) }
    fun turned() = pageTurned(standing, game.levelIndex, if (tooLong == game.levelIndex) LONGEST_BLANK else 0.0)
    // Whoever comes back does not see the panels yet. Drawn for the first time all at once, they would hold up the small
    // garden: so they come one after the other. The same goes for the first garden of all, below whose note nothing of
    // them is seen, while the letter alone takes long to be written for the first time.
    var drawn by remember { mutableIntStateOf(if (back || lesson != null) 0 else ALL_PANELS) }
    // The box is there, and the garden has risen in it. Whoever comes back sees neither happen.
    var boxed by remember { mutableStateOf(back) }
    var risen by remember { mutableStateOf(back) }
    // The hour of the first morning, which goes by while the first garden comes up.
    var dawn by remember { mutableStateOf(Visit.sunrise()) }
    /** The player does something: the sun stays where the morning had it for whoever [takesSun], or is at once where the game has it. */
    fun endMorning(takesSun: Boolean = false) {
        val hour = dawn ?: return
        dawn = null
        if (!takesSun) return
        firstSteps.sunIsAt(hour)
        game.showHour(hour)
    }
    /** A press beside the garden, on what there is to read. */
    fun pressed() {
        RoomStage.touched()
        if (tour.on || tour.wanted) return tour.stop()
        moment.skip()
        if (lesson?.shows == true) lesson.touched()
    }
    val openingNow by rememberUpdatedState(opening)
    TourOnTable(tour, game, scene, sounds, { standing }, { letter.ink >= 1f && !game.answering }, opening, onStepInside, { thieves.watch.show(it) }) { moment.skip(takesSun = true) }
    VisitOnTable(Visit.short)
    GardenLooksForward(scene, sounds, opening)
    val signWidth = SIGN_WIDTH.metersToDp.let { if (it.value in 30f..300f) it else (SIGN_WIDTH * DOTS_PER_METRE).dp }

    LaunchedEffect(Unit) {
        steps.done("first frame")
        // Which plants come first depends on it.
        scene.showFares(game.faresNow)
        scene.showHappy(game.happyNow)
        // The very first look: a closed box, which opens while the sun comes up. Later it opens fast.
        val seen = save.getBoolean(SAW_LID, false)
        scene.load(game.garden.things, game.level.place, lid, firstEver = !seen, back) {
            steps.done(it.said)
            if (it == Unboxed.BOX) boxed = true
            if (it == Unboxed.STANDS) risen = true
            if (it != Unboxed.OPENS || !lid) return@load
            sounds.play(Sound.TABLE)
            save.edit().putBoolean(SAW_LID, true).apply()
        }
        var built: Any? = null
        snapshotFlow { game.garden to game.level.place }
            .collect {
                // The player may go on while the next garden is on its way.
                while (game.known != built) {
                    val wanted = game.known
                    val another = standing != game.levelIndex || housed != wanted.third
                    if (!scene.build(game.garden.things, game.level.place, wanted, another) { game.known == wanted }) continue
                    built = wanted
                    housed = wanted.third
                }
                scene.stay()
                val garden = game.garden
                // The models that a hint is about may only have come now.
                scene.showHint(hinted(game))
                scene.place(garden)
                if (standing >= 0 && standing != game.levelIndex) scene.changing?.done("the page and the garden change")
                standing = game.levelIndex
                tooLong = -1
            }
    }
    LaunchedEffect(Unit) {
        // Each press on the way to another garden, and how long that takes.
        snapshotFlow { game.levelIndex }.drop(1).collectLatest {
            scene.changing = Steps("to garden ${it + 1}").apply { done("asked for, and the page is blank") }
            delay((LONGEST_BLANK * 1000).toLong())
            if (standing != it) tooLong = it
        }
    }
    LaunchedEffect(Unit) {
        if (lesson != null) withTimeoutOrNull(LONGEST_UNDRAWN) { snapshotFlow { standing >= 0 && risen || !lesson.on }.first { it } }
        while (drawn < ALL_PANELS) {
            // A hidden volume may have no frames.
            withTimeoutOrNull(50) { withFrameNanos {} }
            drawn++
        }
        if (back) steps.done("the panels are drawn")
    }
    LaunchedEffect(Unit) {
        // Once the light lies on the lawn too, and two frames have shown it. A hidden volume may have no frames.
        snapshotFlow { standing >= 0 && painted && (lesson != null || drawn == ALL_PANELS) }.first { it }
        withTimeoutOrNull(LONGEST_RISE) { snapshotFlow { risen }.first { it } }
        risen = true
        withTimeoutOrNull(1000) { repeat(2) { withFrameNanos {} } }
        steps.done("it stands, and so does its light")
        snapshotFlow { drawn == ALL_PANELS }.first { it }
        onStands()
    }
    LaunchedEffect(Unit) {
        // The lawn for the moment between two gardens.
        snapshotFlow { standing >= 0 && painted && risen }.first { it }
        scene.arrived(after = 3)
        if (scene.needsBare) scene.keepBare(Visit.lawn.onTable(context).let { withContext(Dispatchers.Default) { it.paintBare(game.sun) } })
    }
    LaunchedEffect(Unit) {
        // What the player does not see yet, and better pictures for what they see.
        snapshotFlow { (if (risen) standing else -1) to Visit.models.came }
            .collectLatest { (level, _) ->
                if (level >= 0) scene.finish { !game.placing && (!game.touring || game.visiting) && !openingNow && !Visit.inside && lesson?.shows != true }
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
                    scene.feelInTurn()
                    Visit.steps.done("the table has come")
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
    LaunchedEffect(Unit) { letter.follow(game, sounds, { drawn >= 2 }) { standing == game.levelIndex && painted && risen } }
    LaunchedEffect(Unit) {
        snapshotFlow { risen }.first { it }
        fathersChair(game, scene.table, SCALE) { scene.stand.eye * (1 / SCALE.toDouble()) }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { risen }.first { it }
        chairOnTable(game, scene.table, SCALE)
    }
    LaunchedEffect(Unit) {
        // The time to read the letter begins when it can be read.
        lesson?.play(ready = { standing >= 0 && painted && risen && dawn == null && (!game.reading || letter.ink >= 1f) }, busy = { hand.holds })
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
    // Once for each garden: whoever is on its way is not sent back because the table turns.
    LaunchedEffect(Unit) { snapshotFlow { game.levelIndex }.collect { scene.giveWalk(game.tableTurn) } }
    LaunchedEffect(Unit) {
        // A solved garden: the next one can be on its way while the player looks around. On a short visit it is the
        // player's own, which has to be on the table as soon as they leave.
        snapshotFlow { game.waiting?.takeIf { game.visiting } ?: LEVELS.getOrNull(game.levelIndex + 1)?.takeIf { game.solved && !game.visiting }?.let { it.garden to it.place } }
            .collectLatest { next ->
                next?.let { scene.nextHouse = it.second.house }
                // Never together with the garden that the player still waits for.
                snapshotFlow { standing >= 0 && painted && risen }.first { it }
                scene.arrived(after = 4)
                while (Memory.short) delay(1000)
                next?.let { (garden, place) -> scene.prepare(garden.things, place) }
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
    LaunchedEffect(Unit) { snapshotFlow { game.hintPlace }.collectLatest { scene.pale.show(it) } }
    // The name on the box, too, is that of the garden in it.
    LaunchedEffect(Unit) { snapshotFlow { (game.level.title to game.level.place.label).takeIf { standing < 0 || standing == game.levelIndex && housed == game.level.place.house } }.filterNotNull().collectLatest { (title, place) -> scene.write(title, place) } }
    LaunchedEffect(Unit) { snapshotFlow { game.sun to game.level.nap }.collect { (sun, nap) -> scene.drawArc(sun, nap) } }
    LaunchedEffect(Unit) {
        if (dawn != null) firstMorning(game, scene, { snapshotFlow { boxed }.first { it } }, { risen }, { dawn != null }) { dawn = it }
        dawn = null
        followSun({ game.levelIndex to game.sun }, { game.sun.direction(game.hour) }) { scene.moveSun(it) }
    }
    LaunchedEffect(Unit) {
        // A drag goes through many gardens: only one where the hand rests is worth writing down.
        snapshotFlow { listOf(game.saved(), game.progress(), game.heard, game.turnedTable) }
            .collectLatest {
                delay(300)
                saveGame(context, game)
            }
    }
    LaunchedEffect(Unit) { thieves.follow() }
    LaunchedEffect(Unit) { roomTakesHour(context, game, scene, { snapshotFlow { standing >= 0 && painted && risen && dawn == null }.first { it }.also { scene.arrived() } }) { openingNow || Visit.rising || Visit.shrinking || Visit.inside } }
    PlaySounds(game, scene, sounds)
    LaunchedEffect(Unit) { sounds.feelShade(game, thieves.watch, metre = SCALE) }
    LaunchedEffect(Unit) { haptics.feelHappy(game) }
    LaunchedEffect(Unit) { showNap(game, scene, sounds) }
    LaunchedEffect(Unit) {
        snapshotFlow { game.happyNow }.collect { scene.showHappy(it) }
    }
    LaunchedEffect(Unit) { snapshotFlow { game.faresNow }.collect { scene.showFares(it) } }
    LaunchedEffect(Unit) { paintLawn(game, scene, Visit.lawn.onTable(context), { !risen || standing >= 0 && standing != game.levelIndex }) { painted = true } }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // After a pause, life goes on from where it stopped.
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            game.readHour(seconds.toDouble(), pages = !game.holding)
            if (standing == game.levelIndex) scene.keepCat(game)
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
                .onAnyTouch { RoomStage.touched(); touch.presses() }
                .pointerInput(Unit) {
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onDragStart = { at, value ->
                            Log.i(LOG, "grab ${value.interactionKind} ${value.targetEntity?.id}")
                            RoomStage.touched()
                            if (touch.drags() || Visit.inside) return@detectSpatialDragGesture
                            endMorning(takesSun = value.targetEntity?.let(scene::isSun) == true)
                            hand.grab(value.targetEntity, at)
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
                            hand.drag(it.dragAmount, it.interactionKind)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onTap = { value ->
                            Log.i(LOG, "tap ${value.targetEntity?.id}")
                            if (touch.taps() || Visit.inside) return@detectSpatialTapGesture
                            endMorning()
                            value.targetEntity?.let { hand.tap(it, value.position) }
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
                Box(Modifier.fades { pageAside.seen }.onAnyTouch(blocked = { Visit.inside }, ::pressed)) {
                    if (drawn < 1) return@Box Box(Modifier.size(PANEL_WIDTH, PANEL_HEIGHT))
                    // It is still there, or it would forget what was open on it.
                    Box(Modifier.graphicsLayer { alpha = if (turned()) 1f else 0f }) {
                        if (game.visiting) VisitPage(Visit.short, game, opening, onSit = onSeeAs)
                        else if (game.touring) TourPage(tour, game, opening)
                        else Panel(game, firstSteps, opening, thieves.watch.chosen, asking, onTour = { tour.start() }.takeIf { !opening }, onVisit = { Visit.short.start() }.takeIf { !opening }, onSeeAs = onSeeAs, onStepInside = onStepInside)
                    }
                    if (!turned()) BlankPage()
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
                        onVisit = {
                            lesson.stop()
                            Visit.short.start()
                        },
                        onSkip = {
                            lesson.stop()
                            firstSteps.skip()
                        },
                    )
                }
            }
            AttachmentPanel(LETTER) {
                Box(Modifier.onAnyTouch(blocked = { Visit.inside || tour.on }, ::pressed)) { LetterSheet(letter, game, drawn >= 2, onSeeAs = { if (!opening) onSeeAs(it) }) }
            }
            AttachmentPanel(CAPTION) { TableCaption(tour) }
            AttachmentPanel(HOUR) { Box(Modifier.endsTour(tour)) { HourSign { dawn ?: lesson?.hour ?: game.hourRead } } }
            scene.signs.forEachIndexed { i, sign ->
                AttachmentPanel("$BED_SIGN $i") {
                    Box(Modifier.size(signWidth).endsTour(tour).fades { aside.seen(sign.bed) }) {
                        // Until the garden comes, the sign of the old one would tell of the new one.
                        if (drawn < 3 + i || !turned()) return@Box
                        SignFace(game, sign, signWidth, asks = { sign.bed == thieves.watch.figures }) {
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
                AttachmentPanel("$THIEF $i") { Box(Modifier.endsTour(tour).fades { aside.seen }) { ThiefFace(name, signWidth / SIGN_WIDTH) } }
            }
        },
    )
}

/**
 * The sun goes up its rail while the box is still closed, from the moment when it [comes], and goes on over the garden as
 * that rises. [show] gets the hour.
 * Whoever takes anything, or opens another garden, has the sun at once, for then it no longer [goes]. Once the garden [stands] it hurries.
 */
private suspend fun firstMorning(game: Game, scene: Scene, comes: suspend () -> Unit, stands: () -> Boolean, goes: () -> Boolean, show: (Double) -> Unit) {
    val sun = game.sun
    val aim = game.hour
    val morning = FirstMorning(sun, aim)
    scene.moveSun(sun.direction(sun.sunrise))
    comes()
    var last = withFrameNanos { it }
    while (!morning.over && goes() && game.hour == aim && game.sun === sun) {
        val hour = morning.hour
        show(hour)
        scene.moveSun(sun.direction(hour), coarse = true)
        val now = withFrameNanos { it }
        morning.tick(((now - last) / 1e9).coerceAtMost(0.1), stands())
        last = now
    }
}

/** Paints the light of a whole day on the lawn, for each garden and date, and in steps for one that still [rises]. The shadows are the real sun's work. */
private suspend fun paintLawn(game: Game, scene: Scene, lawn: Lawn, rises: () -> Boolean, onPainted: () -> Unit) {
    var shown: SunMap? = null
    var coarse = false
    snapshotFlow { Triple(game.garden, game.sun, game.placing) to game.known }
        .conflate()
        .collect { (now, known) ->
            val (garden, sun, placing) = now
            val map = withContext(Dispatchers.Default) { Visit.light.of(garden, sun) }
            if (placing && !game.level.byEye) scene.pools.show(lawn.grass, garden, map, game.carried) else scene.pools.hide()
            // A bed changes nothing about it. Its tufts come back once the hand has let go.
            val fresh = map !== shown || coarse && !placing
            if (fresh) coarse = placing
            val pictures =
                if (!fresh) emptyList()
                else if (rises() && !placing) Visit.lawn.shade(lawn, garden, sun)
                else withContext(Dispatchers.Default) { listOf(lawn.paint(map, garden, coarse = placing)) }
            scene.showGround(pictures, known)
            shown = map
            onPainted()
        }
}

/** By what the scene knows a garden. In the player's own one, things come and go while it is open. */
private val Game.known
    get() = Triple(levelIndex, garden.things.map { it.id }, level.place.house)

/** The longest that anything waits until the garden has risen, in milliseconds. A hidden volume may have no frames. */
private const val LONGEST_RISE = 4000L

/** The longest that the page and the letter of the first garden stay empty because that does not come, in milliseconds. */
private const val LONGEST_UNDRAWN = 15_000L

/** For the log: when each step of the first look came. */
private val Unboxed.said
    get() =
        when (this) {
            Unboxed.BOX -> "the box is there"
            Unboxed.ALL -> "everything is there"
            Unboxed.OPENS -> "it opens"
            Unboxed.STANDS -> "the garden stands"
        }

/** The longest that the table takes to come after a visit to the full-size garden, in milliseconds. */
private const val LONGEST_SPROUT = 1500L

/** The page, the letter and the signs. */
private const val ALL_PANELS = 2 + SIGNS

/** How long the page takes to unfold after the first lesson, in seconds. */
private const val UNFOLDS = 0.35f

/** Whether the player has still to find out how the garden is played. A lesson that is [going] may have moved the bed. */
internal fun needsLesson(game: Game, steps: FirstSteps, going: Boolean = false) =
    Visit.teaching && !game.touring && game.levelIndex == 0 && steps.step < (if (going) DONE else READ) &&
        game.stars(0) == 0 && (going || game.garden == game.level.garden)

private const val PANEL = "panel"
private const val NOTE = "note"
private const val LETTER = "letter"
private const val HOUR = "hour"
private const val BED_SIGN = "sign"
private const val THIEF = "thief"
private const val KNOWS_SUN = "knows the sun"
private const val SAW_LID = "saw the lid"

/** The thing of the hint: where it stands, and once the player asks for more, where the hint wants it. */
private fun hinted(game: Game): Thing? {
    val hint = game.hint ?: return null
    return game.hintPlace ?: game.garden.things.firstOrNull { it.id == hint.thingId }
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
    LaunchedEffect(game.heard) { sounds.music = game.heard.music }
    LifecycleStartEffect(game.heard.sounds) {
        sounds.turn(game.heard.sounds)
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

internal fun Thing.spot() = Vec(x, 0.0, z).onTable()

/** The small garden rises for so long, in milliseconds, before the one on the table melts away. */
private const val COMES_FIRST = 150L

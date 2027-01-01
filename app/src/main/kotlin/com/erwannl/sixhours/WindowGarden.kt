package com.erwannl.sixhours

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.EYE_HEIGHT
import sixhours.FOUR
import sixhours.FOUR_TOMATOES
import sixhours.HINT_AT
import sixhours.HER_EVENING
import sixhours.HER_EYES
import sixhours.LEVELS
import sixhours.LastScene
import sixhours.NIGHT_LASTS
import sixhours.Part
import sixhours.PotInHand
import sixhours.SITS_FOR
import sixhours.Stretched
import sixhours.Vec
import sixhours.WATERS
import sixhours.WAY_BACK_AT
import sixhours.WAY_BACK_IN_KITCHEN
import sixhours.WAY_BACK_LARGER
import sixhours.WAY_BACK_SMALLER
import sixhours.fatherAt
import sixhours.greets
import sixhours.nightfall
import sixhours.pace
import sixhours.redness
import sixhours.seenFromKitchen
import sixhours.sunAtNight
import sixhours.wayBackSteps

private const val WAY_BACK = "way back"
private const val LINE = "line"

/** How long the sky takes to spread over the room at first, and to cover everything and open again later, in seconds. */
private const val SPREAD = 1.3
private const val COVER = 0.4
private const val OPEN = 0.7

/** How long the table has to go behind the closed sky, in milliseconds. */
private const val TABLE_GOES = 450L

/** The longest that the sky stays closed because the country is still on its way, in milliseconds. */
private const val COUNTRY_COMES = 5000L

/** After so many seconds without a hand the day goes on by itself. */
private const val HANDS_OFF = 1.2f

/** Nobody has to know what to do: after so many seconds the window opens all the same. */
private const val CALLS_FOR = 20f

/** At the table: when the line comes, and from when on a pinch leads out again, in seconds. */
private const val LINE_COMES = 2.2f
private const val MAY_GO = 7f

/** How long the pot waits before there are words about it, in seconds. */
private const val POT_WAITS_FOR = 6f

/** When she who came to the window has her hand on the curtain: then there is a last line. */
private const val SAID_AT = 6f

/** The sun goes on so many times a second when it goes by itself, and its sky is painted so often, in milliseconds. */
private const val SUN_STEPS = 30
private const val SKY_WAITS = 90L

/** Years later it is evening too, so many hours before the sun goes down. */
private const val BEFORE_SUNSET = 0.8

/**
 * "Four was enough", the last letter, for whoever wants to see it: see [LastScene] for what comes when. It comes and
 * goes as [InsideGarden] does, and its game is its own.
 */
@Composable
fun WindowGarden(game: Game, made: InsideScene, onShow: suspend () -> Boolean, onLeave: suspend () -> Unit, onBack: suspend (vanish: suspend (showTable: () -> Unit) -> Unit) -> Unit) {
    val context = LocalContext.current
    val scene = remember {
        made.apply {
            // First only the sky comes, and the garden once that hides the room and the table.
            land.enabled = false
            sky.appear(0f, 0f)
        }
    }
    val window = remember { WindowScene(context.applicationContext, scene, game, Visit.models) }
    val story = remember { LastScene() }
    val hand = remember { WindowHand(game, scene, window) { story.part } }
    val sounds = remember {
        val spot = scene.spot
        Sounds(scene.land, still = scene.root, metre = 1f, score = Vec(spot.x, 5.0, spot.z).metres(), effects = LAST_EFFECTS, ear = Vec(spot.x, EYE_HEIGHT, spot.z), gust = scene::gust, mayLoad = { Visit.arrived })
    }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val words = remember { mutableStateOf("") }
    val pages = remember { WindowPages(scene) }
    var nothingToRead by remember { mutableStateOf(false) }
    val aside = rememberAside { nothingToRead }
    var entered by remember { mutableStateOf(false) }
    // While the sky is closed, or the garden comes or goes, nothing else happens.
    var busy by remember { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }
    val since = remember { floatArrayOf(0f) }
    val nights = remember { Nights { story.part != Part.SUMMER } }

    // The sun of a night, while one goes by.
    var atNight by remember { mutableStateOf<Vec?>(null) }
    fun sunNow() = atNight ?: game.sun.direction(game.hour)

    /** Closes the sky, lets [change] happen behind it, and opens it again. */
    fun behindTheSky(change: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                pages.showLine(false)
                animate(COVER) { scene.sky.cover(it.toFloat()) }
                change()
                // What is new is drawn once before it is seen.
                repeat(2) { withFrameNanos {} }
                animate(OPEN) { scene.sky.cover(1 - it.toFloat()) }
            } finally {
                // Whatever happened, nobody is left behind a closed sky.
                scene.sky.cover(0f)
                since[0] = 0f
                busy = false
            }
        }
    }
    /** From one day to the next, over the same garden: the sun goes on below the horizon, and its light goes out and comes again. */
    fun night() {
        if (busy) return
        busy = true
        scope.launch {
            val from = game.hour
            val sun = game.sun
            var next = false
            try {
                animate(NIGHT_LASTS) {
                    val way = sunAtNight(from, sun, it)
                    atNight = way
                    nights.dark = nightfall(way) >= 1
                    // At its darkest, although nothing in the garden jumps by it.
                    if (it >= 0.5 && !next) {
                        next = true
                        story.nextDay()
                    }
                }
            } finally {
                nights.dark = false
                if (!next) story.nextDay()
                game.showHour(sun.sunrise)
                atNight = null
                since[0] = 0f
                busy = false
            }
        }
    }
    fun standUp() {
        if (busy || story.part != Part.SEATED) return
        hand.release()
        behindTheSky {
            story.standUp()
            window.standUp()
            pages.placeWayBack(inKitchen = false)
            game.season = LEVELS[0].seasons[0]
            game.showHour(game.sun.sunset - BEFORE_SUNSET)
            sounds.hearFrom(Vec(scene.spot.x, EYE_HEIGHT, scene.spot.z))
            words.value = "Put it where somebody will see it."
        }
    }
    fun sitDown() {
        if (busy || leaving || story.part != Part.CALLS || !window.hasKitchen) return
        hand.release()
        behindTheSky {
            story.sitDown()
            window.calling = false
            window.sitDown()
            pages.placeWayBack(inKitchen = true)
            sounds.hearFrom(HER_EYES)
            words.value = "Four was enough."
        }
    }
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

    DisposableEffect(Unit) {
        onDispose {
            hand.release()
            sounds.close()
            scene.close()
            window.close()
        }
    }
    LaunchedEffect(Unit) {
        // Before the sky spreads: behind it nobody should wait.
        orElseMissing("the last scene begins without all of its things") {
            window.prepare()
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
        withTimeoutOrNull(COUNTRY_COMES) { while (!scene.landed) withFrameNanos {} }
        repeat(3) { withFrameNanos {} }
        animate(OPEN) { scene.sky.cover(1 - it.toFloat()) }
        scene.arrive()
        busy = false
        Visit.steps.done("at the window")
        orElseMissing("the last scene is not complete") {
            scene.decorate()
            scene.invite()
            launch {
                orElseMissing("the garden keeps its small pictures") {
                    scene.sharpen { !leaving && (nights.dark || story.part >= Part.NOW && !busy && !hand.holds) }
                }
            }
            window.furnishKitchen(nights::work)
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { sunNow() }.collect {
            scene.moveSun(it)
            window.showSun(it)
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { sunNow() }
            .conflate()
            .collect {
                scene.sky.showAir(withContext(Dispatchers.Default) { SkyDome.paintAir(it) }, it)
                // The sun moves all the time here. A new sky for every frame is a new picture for every frame.
                delay(SKY_WAITS)
            }
    }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var time = 0f
        var red = 0
        var pouring = false
        var unspent = 0f
        var greeted = false
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            time += seconds
            scene.tick(seconds)
            val summer = story.part == Part.SUMMER
            val father = if (summer) fatherAt(story.day, game.hour, game.sun) else null
            window.showHim(father, game.sun.direction(game.hour))
            window.tick(seconds, time, father?.greets() ?: (story.part == Part.SEEN))
            if (summer) {
                for (i in 0 until FOUR) window.redden(i, redness(i, story.day, game.hour))
                val done = (0 until FOUR).count { redness(it, story.day, game.hour) > 0.99 }
                if (done > red) sounds.play(Sound.HAPPY, FOUR_TOMATOES[done - 1].metres())
                red = done
                // The water falls into the leaves.
                val pours = father != null && father.shape in WATERS until WATERS + 2 && father.there > 0.5
                if (pours && !pouring) sounds.rustle(FOUR_TOMATOES[story.day].metres())
                pouring = pours
            }
            nothingToRead = !busy && !leaving && wayBackSteps(story.part, hand.holds, since[0].toDouble(), scene.head.now, nothingToRead)
            if (busy || leaving) continue
            since[0] += seconds
            if (hand.holds) since[0] = 0f
            when (story.part) {
                Part.SUMMER -> {
                    unspent = if (since[0] > HANDS_OFF) unspent + seconds else 0f
                    if (unspent >= 1f / SUN_STEPS) {
                        game.showHour(game.hour + pace(story.day, game.hour) * unspent)
                        unspent = 0f
                    }
                    if (story.sunAt(game.hour, game.sun)) night()
                    if (story.part == Part.CALLS) {
                        since[0] = 0f
                        hand.release()
                    }
                }
                Part.CALLS -> {
                    if (window.hasKitchen && !window.calling) window.calling = true
                    // It holds its breath at the hour that is outside the kitchen.
                    if (game.hour != HER_EVENING) game.showHour(HER_EVENING)
                    if (since[0] > CALLS_FOR) if (window.hasKitchen) sitDown() else leave()
                }
                Part.SEATED -> {
                    if (since[0] > LINE_COMES) pages.showLine(true, atTable = true)
                    // His hat is off.
                    if (window.isGreeted != greeted) {
                        greeted = window.isGreeted
                        if (greeted) sounds.play(Sound.HAPPY, FOUR_TOMATOES[1].metres())
                    }
                    if (since[0] > SITS_FOR) standUp()
                }
                Part.NOW -> {
                    if (hand.holds || window.goesHome) pages.showLine(false) else if (since[0] > POT_WAITS_FOR) pages.showLine(true)
                    if (story.waits(seconds.toDouble(), hand.holds)) window.goHome()
                    if (window.isHome && story.putDown(game.garden, window.potAt.x, window.potAt.z)) {
                        sounds.play(Sound.SEEN)
                        since[0] = 0f
                    }
                    // The window says when somebody there would see it.
                    val seen = (hand.holds || window.goesHome) && game.garden.seenFromKitchen(window.potAt.x, window.potAt.z)
                    if (seen != window.calling) window.calling = seen
                }
                Part.SEEN -> {
                    window.calling = false
                    if (since[0] < SAID_AT) pages.showLine(false)
                    else {
                        words.value = "Now somebody sees it."
                        pages.showLine(true)
                    }
                    if (game.hour < game.sun.sunset - 0.12) game.showHour(game.hour + 0.11 * seconds)
                }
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
        // The music gets fuller with every tomato, and stays with the player after that.
        snapshotFlow { game.hour to game.sun }.collect { (hour, sun) ->
            val red = if (story.part == Part.SUMMER) (0 until FOUR).sumOf { redness(it, story.day, hour) } else FOUR.toDouble()
            sounds.follow(game.level.place.land, sun, hour, (red / FOUR).toFloat())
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
                        onDragStart = { at, value ->
                            if (busy || leaving) return@detectSpatialDragGesture
                            when (story.part) {
                                Part.CALLS -> sitDown()
                                Part.SEATED -> if (since[0] > MAY_GO) standUp()
                                Part.SEEN -> {}
                                else -> {
                                    hand.grab(value.targetEntity, at, value.interactionKind)
                                    if (story.part == Part.NOW) sounds.play(Sound.PICK, window.potAt.metres())
                                }
                            }
                        },
                        onDragEnd = { if (hand.putDown(story)) sounds.play(Sound.SEEN) else hand.release() },
                        onDragCancel = { hand.release() },
                        onDrag = { if (!busy) hand.drag(it.dragAmount, it.inputDevicePose?.rawPosition) },
                    )
                }
                .pointerInput(Unit) {
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any(),
                        onTap = {
                            if (story.part == Part.CALLS) sitDown() else if (story.part == Part.SEATED && since[0] > MAY_GO) standUp()
                        },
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
            AttachmentPanel(WAY_BACK) { Plainly { Box(Modifier.fades { aside.seen }) { WayOn("Back to the table", drawing = BACK, onClick = ::leave) } } }
            AttachmentPanel(LINE) {
                Plainly { Box(Modifier.width(430.dp).height(84.dp).card().padding(horizontal = 24.dp, vertical = 8.dp), Alignment.Center) { Handwriting(words.value, 44) } }
            }
        },
    )
}

/** What takes a frame or more is done [work] by work in the dark of a night, or at once when no more nights come. */
private class Nights(private val over: () -> Boolean) {
    var dark by mutableStateOf(false)

    suspend fun work(task: suspend () -> Unit) {
        while (!dark && !over()) delay(50)
        task()
    }
}

/** Without the headset's own text size, like all pages of the garden. */
@Composable
internal fun Plainly(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f), content = content)

/** The two things there are to read: one line of the letter, and the way back, which only steps aside while there is something to hold or to look at. */
internal class WindowPages(private val scene: InsideScene, private val outside: Vec = WAY_BACK_AT, private val larger: Double = WAY_BACK_LARGER) {
    private val back = Entity()
    private val line = Entity()

    init {
        // Hidden by their size: one that is not enabled when the stage opens never shows.
        back.shown(false)
        line.shown(false)
        scene.root.addChild(back)
        scene.root.addChild(line)
    }

    private var gone = false

    fun carryWayBack(panel: Entity) {
        wayBack = panel
        placeWayBack(inKitchen = false)
        back.addChild(panel)
        back.shown(true)
    }

    private var wayBack: Entity? = null

    /** The room is too small for where it hangs outside. */
    fun placeWayBack(inKitchen: Boolean) {
        wayBack?.face((if (inKitchen) WAY_BACK_IN_KITCHEN else outside).metres(), 0.7f * (if (inKitchen) WAY_BACK_SMALLER else larger).toFloat())
    }

    private var panel: Entity? = null

    fun carryLine(panel: Entity) {
        this.panel = panel
        line.addChild(panel)
    }

    private var on = false

    /** [atTable]: on the table before her, where a letter would lie. */
    fun showLine(on: Boolean, atTable: Boolean = false) {
        if (on == this.on || on && gone) return
        this.on = on
        if (on) panel?.face((if (atTable) Vec(0.02, EYE_HEIGHT - 0.40, -0.64) else HINT_AT).metres(), if (atTable) 0.9f else 1f)
        line.shown(on)
    }

    fun hideAll() {
        gone = true
        showLine(false)
        back.shown(false)
    }
}

/** How far a hand moves to swing the sun through 45 degrees, in metres, as in the other gardens. */
private const val ARM = 0.9
private const val FASTER = 2.0

/** Pulls the sun as in every garden, and in the end a pot over the grass. There is nothing else to hold, so a pinch may begin anywhere. */
internal class WindowHand(private val game: Game, private val scene: InsideScene, private val window: WindowScene? = null, private val part: () -> Part = { Part.SUMMER }) {
    var content: SpatialViewContent? = null
    private val eyes = Vec(0.0, EYE_HEIGHT, 0.0)
    private var kind = InteractionKind.Unknown
    private var reach = ARM
    private var pot: PotInHand? = null
    private var stretched = Stretched()
    private var lastHand: Vec? = null
    var holds by mutableStateOf(false)
        private set

    fun grab(entity: Entity?, start: Offset3D, kind: InteractionKind) {
        release()
        holds = true
        this.kind = kind
        val place = convert(start)
        val far = place?.let { (it - eyes).length() } ?: 0.0
        val clear = far in 0.3..30.0
        val fingers = kind == InteractionKind.DirectPinch || kind == InteractionKind.Poke
        reach = if (fingers || kind == InteractionKind.GazePinch || !clear) ARM else far.coerceAtLeast(0.6)
        Log.i(LOG, "at the window: grab in ${part()}, $kind, $far m away")
        if (window == null || part() != Part.NOW || window.goesHome) return
        stretched = Stretched()
        lastHand = null
        val foot = scene.spot.around(window.potAt)
        val held = if (clear && place != null && window.isPot(entity)) place else foot + Vec(0.0, 0.3, 0.0)
        pot = PotInHand(foot, held, if (clear) far else (held - eyes).length())
        window.lift()
    }

    /** [by] is where the hand itself is, if the system tells. */
    fun drag(step: Offset3D, by: Offset3D?) {
        if (!holds) return
        val given = (convert(step) ?: return) - (convert(Offset3D(0f, 0f, 0f)) ?: return)
        val moved = if (kind == InteractionKind.GazePinch) scene.head.pinched(given) else given
        val pot = pot
        if (pot == null) {
            if (part() == Part.NOW) return
            val view = scene.view
            game.pushSun(view.toGarden(moved * (FASTER / reach)), view.toGarden(scene.head.ahead), view.toGarden(Vec(0.0, 0.0, -1.0)))
            return
        }
        val gaze = kind == InteractionKind.GazePinch
        if (gaze) stretched.add(moved.length(), wayOfHand(by))
        val foot = scene.spot.toGarden(if (kind == InteractionKind.DirectPinch || kind == InteractionKind.Poke) pot.carry(moved) else pot.move(moved, swings = gaze && !stretched.isSo))
        window?.carry(foot.x + scene.spot.x, foot.z + scene.spot.z)
    }

    /** How far the hand itself has gone since the last step, in metres. */
    private fun wayOfHand(by: Offset3D?): Double? {
        val now = by?.let(::convert)
        val last = lastHand
        lastHand = now
        return if (now == null || last == null) null else (now - last).length()
    }

    /** True if somebody sees the pot where it stands now, and the story is over. */
    fun putDown(story: LastScene): Boolean {
        val had = pot != null
        release()
        if (!had) return false
        val at = window?.putDown() ?: return false
        return story.putDown(game.garden, at.x, at.z)
    }

    fun release() {
        if (!holds) return
        holds = false
        if (pot != null) window?.putDown()
        pot = null
    }

    private fun convert(v: Offset3D): Vec? {
        val p = (content ?: return null).convertPosition(Vector3(v.x, v.y, v.z), ViewCoordinateSpace.Local, scene.root)
        return Vec(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())
    }

    private fun Vec.length() = sqrt(this dot this)
}

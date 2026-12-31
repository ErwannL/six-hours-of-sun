package com.erwannl.sixhours

import android.app.Application
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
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
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openWindowContainer
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.BEFORE_HIS_WALL
import sixhours.BEHIND_THE_HOUSE
import sixhours.Heard
import sixhours.LEVELS
import sixhours.VOLUME
import sixhours.solvedOnce
import sixhours.arrival

class SixHoursApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Memory.watch(this)
        AppSeen.watch(this)
        // In a build for players: adb shell setprop log.tag.SixHours DEBUG
        Visit.models.assets = assets
        FrameMeter.on = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 || Log.isLoggable(LOG, Log.DEBUG)
        val saved = getSharedPreferences(GAME, Context.MODE_PRIVATE)
        Visit.game.resume(saved.getString(LAST_GARDEN, null))
        Visit.game.resumeProgress(saved.getString(PROGRESS, null))
        Visit.game.heard = Heard.of(saved.getString(HEARD, null), saved.getBoolean(SOUND, true))
        Visit.game.satInBed = saved.getBoolean(SAT_IN_BED, false)
        Visit.game.turnedTable = saved.getBoolean(TURNED_TABLE, false)
        launch(::sixHours)
    }
}

/** One table that was opened. Another may still be on its way out, and that one no longer counts. */
class TableShown {
    /** Whether a garden stands on it, and can be seen. */
    var stands by mutableStateOf(false)

    /** The way in from here that failed, until the player tries again or goes on. */
    var again: WayAgain? by mutableStateOf(null)
}

/** What the table and the full-size garden share. Each has an activity of its own, so it lives with the app. */
object Visit {
    /** The one game. The table writes it down, and the garden shows the same one. */
    val game = Game()

    /** Plays the game by itself, on the table and in the garden, and then gives it back. */
    val tour = TourGuide(game)

    /** Leads the player through the best of it in five minutes, and then gives it back. */
    val short = ShortVisit(game)

    /** Whether the full-size garden was asked for by a tour or a short visit that is over. */
    val calledOff
        get() = tour.calledOff || short.calledOff

    /** Whether the player stands in the garden. The table closes when this turns true, the garden when false. */
    var inside by mutableStateOf(false)

    /** Whether a stage with a garden is still there. It may take some time to close, and another one opens only after that. */
    var stage by mutableStateOf(false)

    /** Whether the garden that is on its way is for nobody any more, while the table still stands. */
    val inVain
        get() = inside && !arrived && !shrinking && calledOff

    /** Whether the garden can be seen. Until then the table stays, or the player has nothing but an empty room. */
    var arrived by mutableStateOf(false)

    /**
     * The garden can be seen: from now on the table is not needed. False if nobody wants it any more: the tour that
     * asked for it was stopped, or the app was opened again meanwhile, and then the table must stay.
     */
    fun arrive(): Boolean {
        arrived = inside && !calledOff
        if (arrived) short.arrived(theEnd = atWindow != null)
        return arrived
    }

    /** The table that is there to stay. None from the moment on when it is told to close. */
    var table: TableShown? by mutableStateOf(null)

    /** While the garden around the player gets small again, a table that is there already keeps out of sight. */
    var shrinking by mutableStateOf(false)

    /** While the garden rises that is about to grow around the player, the one on the table melts away: never two of them. */
    var rising by mutableStateOf(false)

    /** Whether a garden stands on it. On the way back, the small garden stays until then. */
    val tableStands
        get() = table?.stands == true

    /**
     * From the press on the button until the garden stands around the player, or does not open after all. Whatever holds
     * up a frame and is not needed on the way waits for its end: sounds, and the finest picture of the lawn.
     */
    @Volatile var onTheWay = false

    /** Every model, for as long as the app runs. The table and the garden take their copies from here. */
    val models by lazy { Models() }

    /** How much light every spot gets in a day. */
    val light = LightKept()

    /** Its lawn, painted before anybody asks for it. */
    val lawn = LawnAhead()

    private var warm = false

    /**
     * Asks for the first table before there is a volume to put it in: the models come while the system is still
     * opening it. What this does not manage, the table asks for again. That is also how it goes right after the
     * headset was switched on: until the table is on show, the app stays as small as it can.
     */
    fun warmUp(context: Context) {
        if (warm) return
        if (Memory.justStarted || Memory.short) {
            Log.i(LOG, "nothing comes ahead: the headset is short of memory, or was only just switched on")
            return
        }
        warm = true
        // Before all else: the box is seen closed only if its lid is there as early as the box itself.
        if (opensBox) models.start(listOf(LID))
        models.startTable(game.garden.things, game.level.place, game.faresNow)
        val garden = game.garden
        val sun = game.sun
        // The first time this takes long, because nothing of it has run before: so it does not wait for the table.
        later { lawn.shadeAhead(context, garden, sun) }
    }

    private var risen = false

    /** Whether the box is closed on the next table, and opens once its garden is there. Not for whoever comes back or is in a hurry. */
    val opensBox
        get() = !shrinking && !tour.wanted && !stepInAtOnce

    /** The hour of the first sunrise, once for as long as the app runs. None where it never sets, nor for whoever is in a hurry. */
    fun sunrise(): Double? = game.sun.sunrise.takeIf { opensBox && !risen && !game.sun.neverSets }.also { risen = true }

    /** The first garden as it was in her last summer, for as long as the player is on the way to it or there. See WindowScene.kt. */
    var atWindow: Game? = null
        private set
    var toWindow by mutableStateOf(false)

    /** The player wants to see the last scene. The table takes them there. */
    fun lookOut() {
        behind = false
        toWindow = true
    }

    /** The same for what comes after it: his things behind the house, see ShadowGarden.kt. */
    fun lookBehind() {
        behind = true
        toWindow = true
    }

    private var behind = false

    /** From now on the way in leads to that scene, or to his things, or with false to the garden of the game again. */
    fun turnToWindow(on: Boolean, toHisThings: Boolean = behind) {
        toWindow = false
        behind = false
        atWindow = if (!on) null else if (toHisThings) hisThings() else herSummer()
    }

    private val staged
        get() = atWindow ?: game

    /** Whether this garden is made for where the player wants to go: the first one is also the one before the kitchen window. */
    private fun suits(scene: InsideScene) = scene.shows(staged) && atWindow.let { if (it == null) scene.spot != BEHIND_THE_HOUSE && scene.spot != BEFORE_HIS_WALL else scene.spot == it.ownSpot }

    /** The full-size garden, made ready while the table is still on show. */
    private var ready: InsideScene? = null

    /** Begins with the press that asks for the garden, or for the table: to write down how long each step took, and its longest frame. */
    var steps = Steps("stepping in", frames = true)

    private val oneAtATime = Mutex()

    suspend fun prepare(context: Context) {
        oneAtATime.withLock {
            if (ready?.let(::suits) != true) make(context)
            ready?.awaited = true
        }
        steps.done("the garden is ready to rise")
    }

    /**
     * The same before anybody asks, once the player leaves the garden as it is for a while: then the way in is short.
     * Made again if by now another place to stand is better, because the sun has moved on.
     */
    suspend fun prepareAhead(context: Context) =
        oneAtATime.withLock {
            // On the way to the last scene there is nothing to guess.
            if (atWindow != null) return@withLock
            val spot = withContext(Dispatchers.Default) { game.level.arrival(game.garden, game.sun, game.hour) }
            // Whoever was on the way into this one never got there, if they are still at a table.
            ready?.awaited = false
            if (ready?.let { it.shows(game) && it.spot == spot } != true) make(context)
        }

    private suspend fun make(context: Context) {
        drop()
        ready = prepareInside(context, staged, models) { !calledOff }
    }

    /** The bench and the animals for a garden that was made before they were there. */
    fun decorateAhead() {
        val scene = ready ?: return
        later {
            if (!scene.landed || scene.awaited) return@later
            scene.decorate()
            scene.invite()
        }
    }

    private val finish = MainScope()
    private var working = 0

    /** Work that goes on by itself. If it fails, something is missing in the garden, but the app stays open. */
    fun later(work: suspend () -> Unit) {
        working++
        finish.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(LOG, "something is left out", e)
            } catch (e: OutOfMemoryError) {
                Log.e(LOG, "no memory for something that nobody has to have", e)
            } finally {
                working--
            }
        }
    }

    /** Whether the full-size garden is being made. What can wait, waits for it. */
    val busy
        get() = oneAtATime.isLocked || working > 0

    /** The garden that is ready, for whoever closes it again. None if it is no longer the one of the game. */
    fun take(): InsideScene? {
        val scene = ready ?: return null
        ready = null
        if (suits(scene)) return scene
        scene.close()
        return null
    }

    fun drop() {
        ready?.close()
        ready = null
    }

    /** There was no memory for the garden: it goes, and so does the country around it. Both come again when somebody asks. */
    fun giveBack() {
        drop()
        models.leaveNoLand()
        Runtime.getRuntime().gc()
    }

    /**
     * Whether the first garden may be shown by a hand of light before there is a page: only to whoever opened the app by
     * its icon, and only until that is over. The table knows whether the player still needs it.
     */
    var teaching by mutableStateOf(false)

    /** The bed that the way in leads to, for whoever asked for its place at the table. None for everybody else. */
    var toBed: String? = null

    /** Asked for on the command line, to look at the full-size garden without a hand on the button. */
    var stepInAtOnce = false

    /**
     * Mixed, although nothing of the room is to be seen: the sky and the ground of the garden cover it all.
     * On a full stage the system fades to the room as soon as the player walks a few steps.
     */
    var style = StageStyle.Mixed
}

private const val GAME = "game"
private const val LAST_GARDEN = "last garden"
private const val PROGRESS = "progress"
private const val HEARD = "heard"

/** From before the music could be left out: only read. */
private const val SOUND = "sound"
private const val SAT_IN_BED = "sat in bed"
private const val TURNED_TABLE = "turned the table"

/** Writes down where the player is and what they have done so far. */
fun saveGame(context: Context, game: Game) =
    context
        .getSharedPreferences(GAME, Context.MODE_PRIVATE)
        .edit()
        .putString(LAST_GARDEN, game.saved())
        .putString(PROGRESS, game.progress())
        .putString(HEARD, game.heard.name)
        .putBoolean(SAT_IN_BED, game.satInBed)
        .putBoolean(TURNED_TABLE, game.turnedTable)
        .apply()

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // To look at one garden while testing: adb shell am start -n <this activity> --ei level 3
        // or the same garden solved, with --ez solved true
        // and to watch the tour: --ez tour true
        // and to stand in it: --ez inside true, on a full stage to compare: --ez full true
        // and to begin the short visit: --ez visit true
        // and to see the last scene at once: --ez window true
        // and what comes after it: --ez shadow true
        // The garden asks for its table through this activity too: then the visit and a tour go on.
        if (!Visit.shrinking) {
            startAfresh()
            Visit.warmUp(applicationContext)
        }
        super.onCreate(savedInstanceState)
    }

    private fun startAfresh() {
        RoomStage.afresh()
        // A tour or a visit that was left half way is over.
        Visit.short.stop()
        Visit.short.steppedBack()
        Visit.tour.tidyUp()
        val level = intent.getIntExtra("level", 0)
        if (level > 0) (level - 1).coerceIn(LEVELS.indices).let { Visit.game.open(it, if (intent.getBooleanExtra("solved", false)) LEVELS[it].solvedOnce() else LEVELS[it].garden) }
        // Without numbers a garden is only solved once somebody has spent a day in its beds.
        if (level > 0 && intent.getBooleanExtra("solved", false)) Visit.game.run { garden.beds.forEach { dayLived(it.id) } }
        Visit.tour.wanted = intent.getBooleanExtra("tour", false)
        val window = intent.getBooleanExtra("window", false)
        val shadow = intent.getBooleanExtra("shadow", false)
        Visit.turnToWindow(window || shadow, toHisThings = shadow)
        Visit.stepInAtOnce = window || shadow || intent.getBooleanExtra("inside", false)
        if (intent.getBooleanExtra("full", false)) Visit.style = StageStyle.Full
        val visits = intent.getBooleanExtra("visit", false) && !Visit.tour.wanted && !Visit.stepInAtOnce
        if (visits) Visit.short.start()
        Visit.teaching = level == 0 && !visits && !Visit.tour.wanted && !Visit.stepInAtOnce
        // Whoever opens the app gets the table, whatever was left open.
        Visit.inside = false
        Visit.arrived = false
        Visit.onTheWay = false
    }
}

private const val TABLE = "garden"
private const val GARDEN = "inside"

/** How long the table has the headset for itself, in milliseconds. */
private const val IDLE = 3000L

/** The same for a table that comes after a trip: its own sounds and animals still have to come, and the way in is not wanted again so soon. */
private const val AFTER_A_TRIP = 8000L

/** How long after that its animals and tools wait, so that the garden itself is made first, in milliseconds. */
private const val GUESTS_LATER = 2500L

/** After so long without a change, the full-size garden is made ready, in milliseconds. */
private const val RESTS = 1500L

/** The models of the garden on show, as the full-size garden needs them. */
private val Game.fullSize
    get() = garden.things.atFullSize(level.place)

/** How long the small garden waits for the table that takes its place, in milliseconds. */
private const val TABLE_COMES = 20_000L

/** So many times it waits that long for a table that is open, but whose garden does not come. */
private const val WAITS_FOR_IT = 2

/** The longest that the way in waits for the table to answer the press, in milliseconds. */
private const val FIRST_ANSWER = 100L

/** The longest that the stage stays for that, in milliseconds. */
private const val TAKEN_APART = 2000L

/** How long a stage that was allowed to open may take, in milliseconds. */
private const val STAGE_COMES = 20_000L

/** So many times more the garden asks for its stage right after the evening had one, and so long after each other, in milliseconds. */
internal const val STAGE_TRIES = 5
internal const val STAGE_AGAIN = 200L

/**
 * One volume, the size of a big model on a table, which can be left open next to other apps. And one stage
 * that takes the whole space, for the same garden at its true size.
 */
fun sixHours(scope: SpatialAppScope) =
    with(scope) {
        WindowContainer(
            id = TABLE,
            form = Form.Volumetric,
            defaultSize = VOLUME.run { WindowContainerSize(x.toFloat(), y.toFloat(), z.toFloat(), LengthUnit.Meters) },
            enableMaterialBackground = false,
            worldScale = WorldScale.Fixed,
        ) {
            PicoTheme { Table() }
        }
        Stage(id = GARDEN) {
            PicoTheme { Inside() }
        }
        RoomStage.register(scope)
    }

/** The activity that shows this, or none. */
internal tailrec fun Context.activity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }

@Composable
private fun Table() {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val app = LocalContext.current.applicationContext
    val activity = LocalContext.current.activity()
    val me = remember { TableShown() }
    // Whoever comes from the full-size garden has just been there. On a short visit they go on at once.
    val back = remember { Visit.shrinking && !Visit.game.visiting }
    var opening by remember { mutableStateOf(false) }
    // Whoever is taken to the full-size garden at once gets no evening before.
    var straightIn by remember { mutableStateOf(Visit.stepInAtOnce) }
    fun stepInside(toBed: String? = null) {
        if (opening) return
        opening = true
        Visit.onTheWay = true
        Visit.steps = Steps("stepping in", frames = true)
        Visit.toBed = toBed
        me.again = null
        // It takes a moment to go, and the garden needs the only stage there is.
        RoomStage.leave()
        // By the time it has failed, nobody may know any more where it led.
        val toWindow = Visit.atWindow != null
        val toHisThings = Visit.atWindow?.own == true
        Visit.tour.steppingInside()
        Visit.short.steppingInside()
        scope.launch {
            try {
                // The table answers the press first: see [GardenLooksForward]. Hidden, it has no frames.
                withTimeoutOrNull(FIRST_ANSWER) { repeat(2) { withFrameNanos {} } }
                Visit.steps.done("the table has answered")
                Visit.prepare(app)
                // The last one may have been called off, and the system takes its time to close a stage.
                withTimeoutOrNull(STAGE_COMES) { snapshotFlow { Visit.stage }.first { !it } }
                if (!Visit.calledOff) {
                    val evening = RoomStage.gone()
                    if (evening) Visit.steps.done("the evening has gone from the room")
                    var answer = navigator.openStage(GARDEN, Visit.style)
                    // For the system the evening may still be on its way out.
                    var tries = if (evening) STAGE_TRIES else 0
                    while (answer !is OpenStageResult.Allowed && tries-- > 0 && !Visit.calledOff) {
                        delay(STAGE_AGAIN)
                        answer = navigator.openStage(GARDEN, Visit.style)
                    }
                    if (answer is OpenStageResult.Allowed) {
                        Visit.steps.done("the stage may open")
                        // As a rule this table closes now. If the stage goes first, or never comes, the way in is open again.
                        withTimeoutOrNull(STAGE_COMES) { snapshotFlow { Visit.inside }.first { it } }
                        snapshotFlow { Visit.inside }.first { !it }
                    } else {
                        Log.w(LOG, "the garden did not open: $answer")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(LOG, "the garden did not open", e)
            } catch (e: OutOfMemoryError) {
                Log.e(LOG, "no memory for the garden", e)
                Visit.giveBack()
            }
            Visit.drop()
            Visit.turnToWindow(false)
            // This table is still the way on, so nobody ever arrived. A tour sees to itself.
            val missed = Visit.table === me && !Visit.arrived && (!Visit.game.touring || Visit.game.visiting) && !Visit.calledOff
            Visit.tour.steppedBack()
            Visit.short.steppedBack()
            opening = false
            Visit.onTheWay = false
            if (missed) me.again = WayAgain(toWindow && !toHisThings) { if (toHisThings) Visit.lookBehind() else if (toWindow) Visit.lookOut() else stepInside(toBed) }
        }
    }
    fun goes() {
        if (Visit.table === me) Visit.table = null
    }
    DisposableEffect(Unit) {
        Visit.table = me
        onDispose {
            goes()
            // Closed before there was a stage: then nobody else ends the way in.
            if (!Visit.inside) Visit.onTheWay = false
        }
    }
    LaunchedEffect(Unit) {
        // Once the player has settled down, all that the full-size garden needs comes in quietly.
        delay(if (back) AFTER_A_TRIP else IDLE)
        val game = Visit.game
        // Nothing big before the garden stands, however long that takes. Just after the headset was switched on it
        // takes long because memory is short, and with all this on top Android closed the app.
        snapshotFlow { me.stands }.first { it }
        // The tour sees to that itself. On a short visit it is as in any garden.
        fun selfPlaying() = game.touring && !game.visiting
        fun notNow() = game.placing || opening || Memory.short
        // A trip leaves small things behind that the SDK only frees when Kotlin says that nobody has them any more.
        launch(Dispatchers.Default) { Runtime.getRuntime().gc() }
        // The land and its sky first: the way in waits for nothing else, and somebody may press the button at any time. They
        // come while the letter is read and the lesson goes on, one by one.
        Visit.models.fetchQuietly(listOf(MEADOW) + if (game.touring) emptyList() else listOf(game.level.place.country, game.level.place.border), ::notNow)
        while (Memory.short) delay(1000)
        if (!opening) SkyDome.fetchPictures(app)
        launch {
            // The table began with small pictures. The same things at full size need the others. The tour
            // sees to that itself, because it only steps into one garden.
            snapshotFlow { if (selfPlaying()) emptyList() else game.fullSize }
                .collectLatest {
                    if (it.isNotEmpty()) Visit.models.leaveOthers(game.level.place)
                    Visit.models.fetchQuietly(it, ::notNow)
                }
        }
        Visit.models.fetchQuietly(listOf(MEADOW), ::notNow)
        while (Memory.short) delay(1000)
        // Whoever paints the lawn has a picture to unpack first. That need not wait for the press.
        Visit.later { Visit.lawn.keeper(app) }
        SkyDome.fetchPictures(app)
        launch {
            // Who comes late finds the garden anyway: see [InsideScene.decorate].
            delay(GUESTS_LATER)
            Visit.models.fetchQuietly(GUESTS) { notNow() || Visit.busy }
            Log.i(LOG, "everything for the full-size garden is loaded")
            Visit.decorateAhead()
        }
        snapshotFlow { listOf(game.garden, game.sun, game.hour, game.placing, Visit.teaching) }
            .collectLatest {
                // Only a garden that the player leaves as it is for a while is worth the work.
                delay(RESTS)
                // They come one by one: all at once would hold up the table. What never comes is left out.
                Visit.models.fetchQuietly(game.fullSize + MEADOW) { notNow() || selfPlaying() }
                while (Memory.short) delay(1000)
                if (!game.placing && !selfPlaying() && !opening && !Visit.inside && !Visit.teaching) {
                    try {
                        Visit.prepareAhead(app)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(LOG, "the garden is not made ahead", e)
                    } catch (e: OutOfMemoryError) {
                        // Nobody has asked for it yet. The table must stay.
                        Log.e(LOG, "no memory to make the garden ahead", e)
                        Visit.giveBack()
                    }
                }
            }
    }
    LaunchedEffect(Unit) {
        // The app was opened once more, and has another table now. One is enough.
        snapshotFlow { Visit.table }.first { it != null && it !== me }
        Log.i(LOG, "another table takes over")
        // Both can be in one task, and the navigator closes whole tasks. So only this activity goes.
        activity?.finish()
    }
    LaunchedEffect(Unit) {
        // The table goes only once the garden is there, and never leaves the player with neither.
        snapshotFlow { Visit.arrived }.first { it }
        goes()
        navigator.closeWindowContainer()
    }
    LaunchedEffect(Unit) {
        // On the way back the garden's own stage has to go first: there is only one at a time.
        RoomStage.keep(
            navigator,
            mine = { Visit.table === me },
            free = { me.stands && !straightIn && !opening && !Visit.toWindow && !Visit.inside && !Visit.stage && !Visit.shrinking },
            busy = { Visit.game.holding || Visit.game.placing },
        )
    }
    LaunchedEffect(Unit) {
        if (!Visit.stepInAtOnce) return@LaunchedEffect
        Visit.stepInAtOnce = false
        delay(3000)
        stepInside()
        straightIn = false
    }
    LaunchedEffect(Unit) {
        snapshotFlow { Visit.toWindow }.collect {
            if (!it) return@collect
            Visit.toWindow = false
            if (opening || Visit.inside) return@collect
            Visit.turnToWindow(true)
            stepInside()
        }
    }
    GardenTable(Visit.game, opening, onStands = { me.stands = true }, onSeeAs = { stepInside(it.id) }) { stepInside() }
}

/** The garden of the game around the player, or the last scene, which comes and goes in the same way. */
@Composable
private fun AtFullSize(atWindow: Game?, made: InsideScene, onShow: suspend () -> Boolean, onLeave: suspend () -> Unit, onBack: suspend (suspend (() -> Unit) -> Unit) -> Unit) =
    if (atWindow?.own == true) ShadowGarden(atWindow, made, onShow, onLeave, onBack) else if (atWindow != null) WindowGarden(atWindow, made, onShow, onLeave, onBack) else InsideGarden(Visit.game, made, onShow, onLeave, onBack)

@Composable
private fun Inside() {
    val navigator = LocalSpatialNavigator.current
    val app = LocalContext.current.applicationContext
    var returning by remember { mutableStateOf(false) }
    var scene by remember { mutableStateOf(Visit.take()) }
    val atWindow = remember { Visit.atWindow }
    DisposableEffect(Unit) {
        Visit.inside = true
        Visit.stage = true
        Visit.steps.done("the stage is built")
        onDispose {
            Visit.stage = false
            Visit.onTheWay = false
            if (Visit.atWindow === atWindow) Visit.turnToWindow(false)
            Visit.arrived = false
            Visit.shrinking = false
            Visit.rising = false
            // Closed by the system, not by the button: the table is needed again, unless it has not gone yet.
            val wanted = Visit.inside && !returning && Visit.table == null
            Visit.inside = false
            if (wanted) {
                try {
                    app.openWindowContainer(TABLE)
                } catch (e: RuntimeException) {
                    Log.w(LOG, "the table did not open again", e)
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { Visit.inside }.first { !it }
        // The app can also be opened again while the player stands in the garden. Then its table takes a moment.
        withTimeoutOrNull(TABLE_COMES) { snapshotFlow { Visit.tableStands }.first { it } }
        // It has melted away by now. Taken apart in one frame, it would hold up the table that has just come.
        if (returning && atWindow == null) withTimeoutOrNull(TAKEN_APART) { scene?.takeApart() }
        navigator.closeStage()
    }
    LaunchedEffect(Unit) {
        // Whoever left the visit or the tour meanwhile has the table at once, however long the stage takes to close.
        snapshotFlow { Visit.inVain }.first { it }
        // The table has to have seen that somebody was on the way.
        repeat(2) { withFrameNanos {} }
        if (!Visit.inVain) return@LaunchedEffect
        scene?.root?.enabled = false
        Visit.rising = false
        Visit.inside = false
        Visit.steps.done("called off, and the table is back")
    }
    LaunchedEffect(Unit) {
        // The player went on at the table after all was ready. The table is still there, so nobody waits in the dark.
        if (scene == null) {
            try {
                scene = prepareInside(app, atWindow ?: Visit.game, Visit.models) { !Visit.calledOff }?.also { it.awaited = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(LOG, "the garden could not be made", e)
            } catch (e: OutOfMemoryError) {
                Log.e(LOG, "no memory for the garden", e)
                Visit.giveBack()
            }
        }
        if (scene == null) return@LaunchedEffect navigator.closeStage()
        // A garden that is never seen, perhaps because the app was put away just now, must not keep the table waiting.
        if (withTimeoutOrNull(STAGE_COMES) { snapshotFlow { Visit.arrived }.first { it } } == null) {
            Log.w(LOG, "the garden was not seen in time")
            navigator.closeStage()
        }
    }
    val made = scene ?: return
    AtFullSize(
        atWindow,
        made,
        onShow = {
            Visit.arrive().also {
                if (!it) navigator.closeStage()
            }
        },
        onLeave = {
            returning = true
            Visit.rising = false
            Visit.shrinking = true
            // The table that comes gets the garden of the game ready again.
            if (Visit.atWindow === atWindow) Visit.turnToWindow(false)
            Visit.steps = Steps("going back", frames = true)
            // The table that opens now must not close at once, as the last one did. It takes a while to be built.
            Visit.arrived = false
            try {
                navigator.openWindowContainer(TABLE)
            } catch (e: RuntimeException) {
                if (e is CancellationException) throw e
                // None is on its way: if the system closes the garden now, that has to open one.
                returning = false
                Log.w(LOG, "the table did not open yet", e)
            }
        },
        onBack = { vanish ->
            try {
                // Never without one of them. A table that does not come at all is asked for again.
                var waited = 0
                while (true) {
                    withTimeoutOrNull(TABLE_COMES) { snapshotFlow { Visit.tableStands }.first { it } }
                    // One that is there without its garden is still the way on, and nobody waits for ever.
                    if (Visit.tableStands || Visit.table != null && ++waited == WAITS_FOR_IT) break
                    if (Visit.table == null) navigator.openWindowContainer(TABLE)
                }
                Visit.steps.done("the table stands")
                // The small garden melts into its light while the table comes: see core WayBack.kt.
                vanish { Visit.shrinking = false }
                Visit.inside = false
            } catch (e: RuntimeException) {
                if (e is CancellationException) throw e
                Log.w(LOG, "the table did not open", e)
                // Closing the stage opens it another way.
                returning = false
                navigator.closeStage()
            }
        },
    )
}

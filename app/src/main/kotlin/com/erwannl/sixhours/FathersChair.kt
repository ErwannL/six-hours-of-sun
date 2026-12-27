package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import sixhours.CHAIR
import sixhours.CHAIR_GARDEN
import sixhours.ChairAt
import sixhours.EYE_HEIGHT
import sixhours.Garden
import sixhours.Kind
import sixhours.PropAt
import sixhours.Seen
import sixhours.Thing
import sixhours.Vec
import sixhours.bestShade
import sixhours.chairAt
import sixhours.chairByFerns
import sixhours.chairNear
import sixhours.chairSeen
import sixhours.fromChair
import sixhours.spoiledBy

/** The garden has a moment for itself first, in milliseconds. */
private const val COMES_AFTER = 1600L

/** She has written, and that is read first, in milliseconds. */
private const val SPEAKS_AFTER = 4000L

/** So long the shade is looked at before her answer comes, in milliseconds. */
private const val THANKS_AFTER = 3500L

/** Whoever has sat in the sun so often is told where to look. */
private const val TRIES = 2

private const val MODEL = "chair"

/** Whether the garden on show is his, and solved. */
private val Game.hasChair
    get() = solved && letter?.garden == CHAIR_GARDEN

/**
 * "He took his chair out to the ferns this evening." It stands on the table as soon as that garden is solved, and as long
 * as it is: in [ground], which is measured in garden metres times [metre], for somebody whose [eye] is in garden metres.
 * Once it was given its shade it stands there, with his hat.
 */
suspend fun fathersChair(game: Game, ground: Entity, metre: Float, eye: () -> Vec) {
    var chair: Entity? = null
    snapshotFlow { game.garden.takeIf { game.hasChair } }
        .collectLatest { garden: Garden? ->
            val place = game.chairPlace ?: game.chairLeft?.takeIf { it.first == garden }?.second
            val at = garden?.let { withContext(Dispatchers.Default) { it.chairInShade(game, place) ?: it.chairByFerns(game.sun, eye()) } }
            if (at == null) {
                chair?.takeIf { it.valid }?.enabled = false
                return@collectLatest
            }
            delay(COMES_AFTER)
            val it = chair ?: Visit.models.find(MODEL)?.shadows() ?: return@collectLatest
            chair = it
            if (!it.valid) return@collectLatest
            if (!ground.valid) return@collectLatest it.destroy(true).let {}
            it.part("hat")?.enabled = game.chairPlace != null
            it.position = Vector3(at.x.toFloat() * metre, 0f, at.z.toFloat() * metre)
            it.quaternion = aboutY(at.turn.toFloat())
            it.scale = Vector3(0.01f, 0.01f, 0.01f) * metre
            ground.addChild(it)
            it.enabled = true
            animate(0.5) { part -> (metre * grown(part)).let { size -> it.scale = Vector3(size, size, size) } }
        }
}

private fun grown(part: Double) = (1 - (1 - part) * (1 - part)).toFloat().coerceAtLeast(0.01f)

/** Where it was given its shade, or right beside that if something else stands there by now. */
private fun Garden.chairInShade(game: Game, place: Pair<Double, Double>?): ChairAt? =
    place?.let { chairNear(it.first, it.second) }?.let { (x, z) -> chairAt(x, z, game.sun) }

/**
 * The same chair in the full-size garden, where it can be carried and sat in. Nothing depends on it: the rules know
 * nothing of it, and the garden is solved already. Whether he has his shade at four can only be seen from the chair.
 */
class ChairInside(private val game: Game, private val scene: InsideScene) {
    /** Where it stands. None until it has come. */
    var at by mutableStateOf<ChairAt?>(null)
        private set

    /** Whether it can be used: it has come, and the garden is still solved. */
    val open by derivedStateOf { at != null && (game.hasChair || game.placing) }

    /** Whether the player is asked to do something with it. The tour plays by itself. */
    val offered
        get() = open && !game.touring

    var held by mutableStateOf(false)
        private set

    /** Whether her answer is on the strip. */
    var thanked by mutableStateOf(false)
        private set

    private var speaks by mutableStateOf(false)
    private var moved by mutableStateOf(false)
    private var tries by mutableIntStateOf(0)
    private var shade by mutableStateOf<String?>(null)

    /** Where it stood before, for whoever has put it where they cannot reach it. */
    private var before by mutableStateOf<ChairAt?>(null)

    private val spot = scene.spot
    private val eyes = Vec(spot.x, EYE_HEIGHT, spot.z)
    private var props = listOf<PropAt>()
    private var holder: Entity? = null
    private var body: Entity? = null
    private var hat: Entity? = null
    private var mover: Mover? = null
    private var turn = 0f
    private var hand = 0.0 to 0.0

    /** What whoever sits in it sees of the sun now. */
    val look by derivedStateOf { at?.let { game.garden.fromChair(it.x, it.z, game.sun, game.hour, props) } }

    private fun atFour(at: ChairAt) = game.garden.fromChair(at.x, at.z, game.sun, props = props)

    private val done
        get() = game.chairPlace != null

    /** The one thing to read on the strip while the chair is there, or none. */
    fun words(): String? {
        val at = at
        if (at == null || !offered || !speaks) return null
        return chairWords(held, done, moved, tries, shade, before != null && !game.garden.chairSeen(at.x, at.z, eyes))
    }

    /** Follows the game until the garden closes. */
    suspend fun follow() {
        val late = !game.hasChair
        snapshotFlow { game.hasChair }.first { it }
        if (late) delay(COMES_AFTER)
        // Nothing is loaded while the garden grows: it would stumble before the player's eyes.
        else if (!Visit.models.has(listOf(MODEL))) while (!scene.atRest) delay(100)
        // Changed again meanwhile. It comes all the same, and is seen when the garden is solved.
        val model = Visit.models.find(MODEL) ?: return
        val garden = game.garden
        val sun = game.sun
        feelProps()
        // As it was left, if it can be taken there from where the player stands now.
        val place = game.chairPlace ?: game.chairLeft?.takeIf { (left, at) -> left == garden && garden.chairSeen(at.first, at.second, eyes) }?.second
        val first = withContext(Dispatchers.Default) { garden.chairInShade(game, place) ?: garden.chairByFerns(sun, eyes, spot, props) }
        if (scene.closed || first == null) return model.destroy(true).let {}
        val inner = Entity().apply { addChild(model.shadows()) }
        val outer = Entity().apply { addChild(inner) }
        // Back to garden metres, as all that stands here.
        outer.scale = Vector3(SCALE, SCALE, SCALE)
        hat = model.part("hat")?.also { it.enabled = done }
        body = inner
        turn = first.turn.toFloat()
        inner.quaternion = aboutY(turn)
        mover = Mover(outer, LOW_LIFT).also { it.jumpTo(first.asThing()) }
        inner.scale = Vector3(0.01f, 0.01f, 0.01f)
        holder = outer
        scene.table.addChild(outer)
        at = first
        settle()
        animate(0.5) { part -> grown(part).let { inner.scale = Vector3(it, it, it) } }
        while (!scene.atRest) delay(100)
        if (scene.closed) return
        outer.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(0.65f, 1.05f, 0.65f)).offsetByTranslation(Vector3(0f, 0.525f, 0f))), touch()))
        outer.components.set(InteractableComponent())
        if (late) delay(SPEAKS_AFTER)
        speaks = true
        snapshotFlow { game.garden to open }.collect { settle() }
    }

    private fun feelProps() {
        props = scene.around.let { it - game.garden.spoiledBy(it, *scene.dates.toTypedArray()).toSet() }
    }

    /** The garden has changed around it: it makes room. */
    private fun settle() {
        holder?.enabled = open && !seated
        val now = at ?: return
        feelProps()
        if (held) return
        val (x, z) = game.garden.chairNear(now.x, now.z, spot) ?: return
        if (x != now.x || z != now.z) {
            before = null
            stand(game.garden.chairAt(x, z, game.sun))
        }
    }

    private fun stand(there: ChairAt) {
        at = there
        mover?.letGo(there.asThing())
    }

    private fun ChairAt.asThing() = Thing(CHAIR, Kind.BED, x, z)

    // ---------------------------------------------------------------- in hand

    fun feels(entity: Entity) = open && holder?.id == entity.id

    val foot
        get() = at.let { Vec(it?.x ?: 0.0, 0.0, it?.z ?: 0.0) }

    fun lift() {
        val now = at ?: return
        held = true
        hand = now.x to now.z
        mover?.hold()
    }

    /** The hand wants it at [foot]. It goes along walls and beds, and never into them. */
    fun carry(foot: Vec) {
        if (!held) return
        hand = game.garden.chairNear(foot.x, foot.z, spot) ?: return
        mover?.follow(hand.first, hand.second)
    }

    fun letGo() {
        if (!held) return
        held = false
        val from = at ?: return
        before = from
        moved = true
        stand(game.garden.chairAt(hand.first, hand.second, game.sun))
        // His hat stays on it, wherever it goes from now on.
        left(hand)
    }

    val canUndo
        get() = open && before != null

    fun undo() {
        val back = before ?: return
        before = null
        stand(back)
        left(back.x to back.z)
    }

    private fun left(there: Pair<Double, Double>) {
        if (done) game.chairStands(there) else game.chairLeft = game.garden to there
    }

    // ---------------------------------------------------------------- in the chair

    /** The chair itself is not seen by whoever sits in it. */
    var seated = false
        set(value) {
            field = value
            thanked = false
            holder?.enabled = open && !value
        }

    /** The sky is open, and it is four. True if he has his shade for the first time. */
    suspend fun satDown(cheer: () -> Unit) {
        val here = at ?: return
        moved = false
        if (atFour(here).sun != Seen.HIDDEN) {
            tries++
            if (tries < TRIES) return
            val garden = game.garden
            val sun = game.sun
            val around = props
            shade = withContext(Dispatchers.Default) { garden.bestShade(sun, spot, around) }
            return
        }
        if (done) return
        game.chairStands(here.x to here.z)
        before = null
        hat?.enabled = true
        cheer()
        delay(THANKS_AFTER)
        if (seated) thanked = true
    }

    fun tick(seconds: Float) {
        mover?.tick(seconds, 0f)
        val aim = at?.turn?.toFloat() ?: return
        if (turn == aim) return
        turn += (aim - turn) * (1 - exp(-seconds * 9f))
        if (abs(aim - turn) < 0.1f) turn = aim
        body?.quaternion = aboutY(turn)
    }
}

/** What to do with his chair, in two short lines. [lost]: it stands where the player cannot take it. */
internal fun chairWords(held: Boolean, done: Boolean, moved: Boolean, tries: Int, shade: String?, lost: Boolean): String =
    when {
        held -> "Where is the sun at four?"
        done -> "He hung his hat on the chair"
        moved -> "Sit down and look for the sun"
        tries == 0 -> "At four the sun is in his eyes"
        lost -> "Undo brings his chair back"
        // Leaves begin high up. Only from further away are they before a low sun.
        tries >= TRIES && shade != null -> "Try ${if (shade == "tree") "far" else "right"} behind the $shade"
        else -> "Carry his chair out of the sun"
    }

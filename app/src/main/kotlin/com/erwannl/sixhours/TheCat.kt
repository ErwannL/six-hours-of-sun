package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.hypot
import kotlin.math.sin
import sixhours.CHAIR_GARDEN
import sixhours.CatBody
import sixhours.CatGround
import sixhours.CatPose
import sixhours.Garden
import sixhours.OldCat
import sixhours.Taken
import sixhours.Turned
import sixhours.Vec
import sixhours.chair

/** How much room the player and a chair take up on the lawn, in metres around their middle. */
private const val AROUND_PLAYER = 0.45
private const val AROUND_CHAIR = 0.35

/** The player has to go so far before the cat thinks again, in metres. */
private const val PLAYER_WENT = 0.35

private fun Turned.quat() = aboutY(yaw.toFloat()) * aboutX(pitch.toFloat()) * aboutZ(roll.toFloat())

/** The pieces that models/cat.py makes, moved as a [CatPose] says. He is shown [size] times as large as he is. */
class CatShape(model: Entity, private val size: Float) {
    val entity = Entity().apply { scale = Vector3(size, size, size) }
    private val trunk = Entity().also(entity::addChild)
    private val place = Pose(entity)
    private val whole = Pose(trunk)
    private val bodies = CatBody.entries.associateWith { model.piece(it.name.lowercase(), trunk) }
    private val body = bodies.mapValues { (_, it) -> it?.let(::Pose) }
    private val legs = listOf("fl", "fr", "bl", "br").map { model.piece("leg_$it", trunk) }
    private val leg = legs.map { it?.let(::Pose) }
    private val head = model.piece("head", trunk)
    private val skull = head?.let(::Pose)
    private val awake = head?.let { model.piece("awake", it) }
    private val asleep = head?.let { model.piece("asleep", it) }
    private val tail = mutableListOf<Entity>()
    private val tails: List<Pose>
    private var shown: CatBody? = null
    private var sees: Boolean? = null

    init {
        // Each piece of the tail hangs on the one before.
        for (n in 1..3) model.piece("tail_$n", tail.lastOrNull() ?: trunk)?.let(tail::add)
        tails = tail.map(::Pose)
        tails.drop(1).forEach { it.position = Vector3(0f, 0f, -CatPose.TAIL_PIECE.toFloat()) }
        leg.forEachIndexed { i, it -> it?.position = CatPose.HIPS[i].metres() }
        // What is left of the model has nothing to show.
        model.destroy(true)
        entity.shadows()
    }

    private fun Entity.piece(name: String, to: Entity) =
        part(name)?.also {
            it.removeFromParent()
            to.addChild(it)
        }

    fun show(at: Vec, yaw: Double, pose: CatPose, swap: Double, time: Float) {
        place.position = at.metres()
        place.quaternion = aboutY(yaw.toFloat())
        if (pose.body != shown) {
            shown = pose.body
            bodies.forEach { (kind, it) -> it?.enabled = kind == pose.body }
            legs.forEach { it?.enabled = pose.body == CatBody.STAND }
            // Curled up he has it round himself, as a part of his body.
            tail.firstOrNull()?.enabled = pose.body != CatBody.CURL
        }
        if (pose.awake != sees) {
            sees = pose.awake
            awake?.enabled = pose.awake
            asleep?.enabled = !pose.awake
        }
        whole.position = Vector3(0f, pose.up.toFloat(), 0f)
        whole.quaternion = pose.trunk.quat()
        // He breathes, and gives a little when he lies down or gets up.
        val gives = (swap * swap).toFloat()
        val breath = if (pose.body == CatBody.STAND) 0f else 0.018f * sin(time * 1.6f)
        body[pose.body]?.scale = Vector3(1f + 0.06f * gives, 1f + breath - 0.2f * gives, 1f + 0.06f * gives)
        skull?.position = pose.neck.metres()
        skull?.quaternion = pose.head.quat()
        if (pose.body != CatBody.CURL) {
            tails.firstOrNull()?.position = pose.rump.metres()
            tails.forEachIndexed { i, it -> it.quaternion = pose.tail[i].quat() }
        }
        if (pose.body == CatBody.STAND) leg.forEachIndexed { i, it ->
            it?.quaternion = aboutX(pose.legs[i].toFloat())
            it?.scale = Vector3(1f, if (i > 1) pose.reach.toFloat() else 1f, 1f)
        }
    }
}

/** The father's old cat in one of the two gardens: his mind is [OldCat] in core, his shape comes later or never. */
class TheCat(private val size: Float) {
    private val mind = OldCat(size.toDouble())
    private var shape: CatShape? = null
    private var bed: Pair<Vec, Float>? = null
    private var time = 0f

    /** What he knows of the garden. Another object means that something has changed. */
    private var garden: Garden? = null
    private var page: Int? = null
    private var player: Vec? = null
    private var at: Vec? = null

    /** The entity to put into the garden. Null if the model did not come. */
    suspend fun load(models: Models): Entity? =
        models.find("cat")?.let { CatShape(it, size) }?.also {
            shape = it
            it.entity.enabled = false
            show()
        }?.entity

    /** Where there is no lawn for him he sleeps in one place. */
    fun sleepAt(at: Vec, degrees: Float) {
        if (garden != null) return
        bed = at to degrees
        show()
    }

    /**
     * He lives on the lawn of [game]. [eye] is where the player looks from, in garden metres. With [stands] they are in the garden
     * themselves, and he goes round them. The [sunHeld] tells whether the sun is in somebody's hand.
     */
    fun live(game: Game, eye: Vec?, stands: Boolean, sunHeld: Boolean) {
        val here = eye.takeIf { stands }
        val went = here != null && player?.let { hypot(it.x - here.x, it.z - here.z) > PLAYER_WENT } != false
        val chair = game.level.seat?.chair ?: game.chairOnLawn
        mind.eye = eye
        mind.sunHeld = sunHeld
        mind.see(game.sun, game.hour)
        if (garden === game.garden && page == game.page && !went && chair == at) return
        val other = page != game.page
        garden = game.garden
        page = game.page
        at = chair
        if (went) player = here
        val taken = listOfNotNull(player?.let { Taken(it.x, it.z, AROUND_PLAYER) }, chair?.let { Taken(it.x, it.z, AROUND_CHAIR) })
        mind.live(CatGround(game.garden, size.toDouble(), taken))
        if (other) mind.settle()
    }

    /** Somebody strokes him if [means] says that it is he whom they point at. True if he likes it. Where he starts to purr is told to [purrs]. */
    fun stroke(means: (at: Vec, large: Double) -> Boolean, purrs: (Vec) -> Unit): Boolean {
        if (shape == null || garden == null || !means(mind.at, size.toDouble())) return false
        val already = mind.purrs
        if (!mind.stroke()) return false
        if (!already) purrs(mind.at)
        return true
    }

    fun tick(seconds: Float) {
        time += seconds
        if (garden != null) mind.tick(seconds.toDouble())
        show()
    }

    private fun show() {
        val shape = shape ?: return
        val bed = bed
        if (garden != null) shape.show(mind.at, mind.yaw, mind.pose, mind.swap, time)
        else if (bed != null) shape.show(bed.first, bed.second.toDouble(), CatPose.CURL, 0.0, time)
        else return
        if (!shape.entity.selfEnabled) shape.entity.enabled = true
    }
}

/** Where the father's chair stands on the lawn, as far as it was put there by hand. */
private val Game.chairOnLawn: Vec?
    get() = if (letter?.garden != CHAIR_GARDEN || !solved) null else (chairPlace ?: chairLeft?.second)?.let { (x, z) -> Vec(x, 0.0, z) }

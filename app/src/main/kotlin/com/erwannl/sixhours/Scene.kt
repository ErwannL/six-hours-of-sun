package com.erwannl.sixhours

import android.graphics.Bitmap
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.light.ShadowProjectionType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.EASEL_AT
import sixhours.Garden
import sixhours.Kind
import sixhours.LARGER
import sixhours.Landing
import sixhours.MELTS
import sixhours.METRE_ON_TABLE
import sixhours.NearCorner
import sixhours.PLOT
import sixhours.Nap
import sixhours.Place
import sixhours.SUN_PATH
import sixhours.SUN_RADIUS
import sixhours.Stand
import sixhours.Sun
import sixhours.TIPPED
import sixhours.Thing
import sixhours.Vec
import sixhours.facing
import sixhours.fromMeeting
import sixhours.nods
import sixhours.tableThere
import sixhours.nearestRest

/** Metres on the table for one metre of garden: a 10 m plot becomes 78 cm. */
const val SCALE = METRE_ON_TABLE.toFloat()

/** How many times larger the table is than the one that its details, below in metres, were drawn for. */
const val DRAWN = LARGER.toFloat()

/** How far from the middle of the plot the little sun travels. */
private const val ARC = SUN_PATH.toFloat()
private const val ARC_STEPS = 72
private const val ARC_SIDES = 6
private const val HOURS = 24

/** How far the ends of a thing that stands fast move when somebody wants to take it, in metres of garden. */
private const val NODS = 0.06

/** How far the garden is tipped towards the player, in degrees. */
const val TIP = TIPPED
private const val PLOT_ON_TABLE = (PLOT * SCALE).toFloat()

/** Where the garden stands in the volume. */
private val EASEL = EASEL_AT.metres()

fun Vec.onTable() = Vector3((x * SCALE).toFloat(), (y * SCALE).toFloat(), (z * SCALE).toFloat())

fun Vector3.inGarden() = Vec(x / SCALE.toDouble(), y / SCALE.toDouble(), z / SCALE.toDouble())

/** The wooden edge of the tray, in metres of garden: its middle beside the plot, and its top below the lawn. */
private const val EDGE = 0.37
private const val WOOD = -0.43

/** What stands on the table for one thing of a garden. */
private class Standing(val entity: Entity) {
    val mover = Mover(entity)

    /** Holds the models. It grows out of the lawn, and [entity], which hands can feel, keeps its size. */
    val body = Entity().also(entity::addChild)
    val pieces = mutableListOf<Piece>()
    var plants: Plants? = null
    var crown: Entity? = null

    /** How far it has grown, from 0 to 1. */
    private var grown = 1f

    /** It comes up from now on, rather than being there at once. */
    fun comeUp() {
        grown = 0f
        grow(0f)
    }

    fun grow(seconds: Float) {
        if (grown == 1f && seconds > 0f) return
        grown = minOf(grown + seconds / COMES_UP, 1f)
        val size = (1 - exp(-6f * grown) * cos(8f * grown) * (1 - grown)).coerceAtLeast(0.01f)
        body.scale = Vector3(size, size, size)
    }
}

/** How long a thing takes to come up on an empty table, in seconds. */
private const val COMES_UP = 0.7f

/** One model of a thing, in [slot]. [dress] gives it what the file does not know. */
private class Piece(val name: String, val slot: Entity, val dress: (Entity) -> Unit) {
    var file: String? = null
    var shown: Entity? = null
}

/** Every entity on the table. It only shows things: [Game] decides where they are. */
class Scene(private val models: Models) {
    /** Stands still in the volume, garden on the left, panel on the right. */
    val root = Entity()

    /** The garden and its sun. Turned by the player; everything on it is placed in its own space. */
    val table = Entity()
    private val easel = Entity()
    private var turned = 0.0
    private var aimedTurn = 0.0
    var stand = Stand(TIP, 0.0)
        private set

    private var swinging = false

    private val paint = PAINT

    /** What stands in the garden now, by the id of the thing. */
    private val things = mutableMapOf<String, Standing>()

    /** Everything ever built, to be used again: a garden often has the same shed as the last one. */
    private val built = mutableMapOf<String, Standing>()
    private var garden = Garden(emptyList())
    private var happy = setOf<String>()

    /** Where the happy beds are in the [air]: what butterflies want to know. */
    private var visits = listOf<Vector3>()

    /** Who lives here. Its space is that of the garden, in true metres. */
    private val animals = Animals(models, ON_TABLE)
    private var place: Place? = null
    private var perch: Thing? = null

    /** A bed that has just become happy: the robin goes and has a look. */
    private var calling: String? = null
    private val standing = CompletableDeferred<Unit>()
    private var held: String? = null
    private val marks = Marks(paint.guide, paint.stop, paint.light)
    val signs = List(SIGNS) { BedSign(paint.dark, root, table) }

    private val turf = matt(BlendingMode.OPAQUE, FRESH)
    private var turfTexture: TextureResource? = null
    private val ground = ModelEntity(kept("plot") { plotMesh() }, turf)

    /** The light of a day, while a thing is in hand. */
    val pools = Pools(table, SCALE, OVER_TABLE_GRASS, turf)

    private val littleSun = LittleSun()
    private val sunBall = littleSun.ball
    private val sunLight = Entity()
    private val sunLamp = DirectionalLightComponent(Color4(1f, 0.93f, 0.8f, 1f), SUNLIGHT, true).apply {
        // The whole shadow map on the garden: by default it is spread over metres of empty room.
        shadowProjectionType = ShadowProjectionType.Fixed(0.05f, 1.4f * DRAWN, 1.05f * DRAWN, 1.05f * DRAWN)
    }
    private var path: Entity? = null
    private var napPath: Entity? = null

    /** The thing of a hint, and the one that is loose for a while: both call out. */
    private var hinted: String? = null
    private var loose: String? = null
    private val hours = List(HOURS) { ball((if (it == 12) 0.0055f else 0.0032f) * DRAWN, paint.brass) }
    private var label: Entity? = null
    private var sunNow = Vec(0.0, 1.0, 0.0)
    private val trail = SunTrail(paint.spark)

    /** The brass trim of the tray. Whoever takes it turns the table. */
    private val rim = Entity()

    private val meter = FrameMeter("table", root)

    private val butterflies =
        ButterflyShape().let { shape ->
            List(8) { Butterfly(paint.wings[it % paint.wings.size], paint.dark, it, guest = it >= 3, shape) }
        }

    /** Where they fly, in the measures they are drawn in. */
    private val air = Entity()
    private val petals = Petals(paint.petals)

    /** How much there is to celebrate, from 0 to 1. */
    private var golden = 0f
    private var goldenTime = 0f
    private var time = 0f

    init {
        // Tipped towards the player like a book on a stand: from a chair, a flat plot is just a line.
        // Set back a little, or a tall house near the front edge sticks out of the volume and is cut.
        easel.position = EASEL
        easel.quaternion = aboutX(TIP.toFloat())
        root.addChild(easel)
        easel.addChild(table)
        table.addChild(north())
        table.addChild(ground)
        ground.canBeDragged(
            ShapeResource.createBox(Vector3(PLOT_ON_TABLE, 0.03f * DRAWN, PLOT_ON_TABLE))
                .offsetByTranslation(Vector3(0f, -0.015f * DRAWN, 0f))
        )
        hours.forEach { table.addChild(it) }

        sunBall.canBeDragged(ShapeResource.createSphere(0.055f * DRAWN))
        table.addChild(sunBall)
        sunLight.components.set(sunLamp)
        table.addChild(sunLight)
        butterflies.forEach { air.addChild(it.entity) }
        air.scale = Vector3(DRAWN, DRAWN, DRAWN)
        table.addChild(air)
        buildRim()
        table.family().forEach { it.shadows() }
        (sunBall.family() + hours).forEach { it.shadows(casts = false, receives = false) }
        // These light up or guide: none of them has a shadow of its own.
        listOf(marks.entity, trail.entity, petals.entity).forEach { table.addChild(it) }
        petals.entity.scale = Vector3(DRAWN, DRAWN, DRAWN)
        animals.entity.scale = Vector3(SCALE, SCALE, SCALE)
        table.addChild(animals.entity)
        faceMarks()
    }

    /**
     * The table after a visit to the full-size garden: [part] goes from 0, where it cannot be seen, to 1. It comes out of
     * nothing, nearly as large as it is, for the system may have put it far from where the small garden was. The page comes
     * with it. Before that it is hidden by scale only: see [shown].
     */
    fun sprout(part: Double) {
        val size = if (part > 0) fromMeeting(part).toFloat() else 0.0001f
        if (part > 0) root.solid(tableThere(part * MELTS).toFloat())
        root.scale = Vector3(size, size, size)
        root.position = EASEL * (1 - size)
    }

    /** What was put on the table while it was small may still be felt as small, although it is drawn at its size. */
    fun feelAgain() {
        for (it in things.values.map { it.entity } + listOf(ground, sunBall, rim)) {
            val shapes = it.components[CollisionComponent::class.java]?.collisionShape ?: continue
            it.components.set(CollisionComponent(shapes, touch()))
        }
    }

    private fun buildRim() {
        val out = (PLOT / 2 + EDGE).toFloat() * SCALE
        val wide = 0.034f * DRAWN
        val sides = listOf(0f to -out, 0f to out, -out to 0f, out to 0f)
        for ((x, z) in sides) {
            val thin = 0.003f * DRAWN
            val high = 0.004f * DRAWN
            val along = 2 * out + thin
            val size = if (x == 0f) Vector3(along, high, thin) else Vector3(thin, high, along)
            rim.addChild(ModelEntity(kept("rim ${size.x} ${size.z}") { MeshResource.createBox(size, 0f) }, paint.brass).at(x, WOOD.toFloat() * SCALE + 0.0005f * DRAWN, z))
        }
        // Wider and deeper than the wood, for a hand that is not precise, but never over the lawn.
        val shapes =
            sides.map { (x, z) ->
                val far = PLOT_ON_TABLE / 2 + wide / 2 + 0.001f
                val length = PLOT_ON_TABLE + 2 * wide
                val deep = 0.055f * DRAWN
                val size = if (x == 0f) Vector3(length, deep, wide) else Vector3(wide, deep, length)
                ShapeResource.createBox(size)
                    .offsetByTranslation(Vector3(if (x == 0f) 0f else sign(x) * far, -0.022f * DRAWN, if (z == 0f) 0f else sign(z) * far))
            }
        rim.components.set(CollisionComponent(shapes, touch()))
        rim.components.set(InteractableComponent())
        table.addChild(rim)
    }

    /** The parts that every garden shares. What the [first] one needs besides is on its way behind them. */
    suspend fun load(first: List<Thing>, place: Place) {
        models.startTable(first, place, happy)
        models.fetch(SHARED)
        table.addChild(model("plot").shadows())
        val lawn = model("lawn").shadows(casts = false)
        lawn.part("lawn")?.paint(turf)
        table.addChild(lawn)
    }

    /** The animals come when the garden stands, and never keep it waiting. */
    suspend fun loadAnimals() {
        standing.await()
        animals.load()
    }

    /**
     * The cat goes to sleep, and the hedgehog has its walk, on the wooden edge in front of the player when the
     * table is turned by [turn]. Nothing can be put there, and it lies below the lawn: they shade no bed.
     */
    fun giveBeds(turn: Float) {
        val corner = NearCorner.of(turn.toDouble())
        val out = PLOT / 2 + EDGE
        val top = Vec(0.0, WOOD + 0.045, 0.0)
        val cushion = corner.best(3.6, out)
        val away = corner.best(0.0, 1.0)
        animals.sleepAt(cushion + top, facing(away.x, away.z).toFloat())
        // In the north a brass plate is in the way.
        animals.walkAlong(corner.other(4.9, out) + top, corner.other(if (corner.otherIsNorth) 1.0 else -4.9, out) + top)
    }

    /** The player's eye, in lengths of the sun's path. */
    val eyeOnSunPath
        get() = stand.eye * (1 / ARC.toDouble())

    /** Turns a movement in the volume into the same movement on the table. */
    fun ontoTable(v: Vector3, pointing: Boolean) = onto(stand, v, pointing)

    /** The same for a table that is not turned: what counts for a hand that turns it. */
    fun ontoEasel(v: Vector3, pointing: Boolean) = onto(Stand(TIP, 0.0), v, pointing)

    /** A place in the volume, measured from the middle of the plot. */
    fun fromMiddle(at: Vector3) = ontoEasel(at - EASEL, pointing = false)

    /** The same on the table, however it is turned. */
    fun fromMiddleOfTable(at: Vector3) = ontoTable(at - EASEL, pointing = false)

    private fun onto(stand: Stand, v: Vector3, pointing: Boolean): Vector3 {
        val inRoom = Vec(v.x.toDouble(), v.y.toDouble(), v.z.toDouble())
        val moved = if (pointing) stand.followPointer(inRoom) else stand.toGarden(inRoom)
        return Vector3(moved.x.toFloat(), moved.y.toFloat(), moved.z.toFloat())
    }

    fun turnTable(degrees: Float) {
        turned = degrees.toDouble()
        aimedTurn = turned
        showTurn()
        placeSigns()
    }

    /** Turns the table there without haste. */
    fun aimTable(degrees: Float) {
        aimedTurn = degrees.toDouble()
        placeSigns()
    }

    /** The table goes with the hand, by [degrees] at a time. */
    fun swingTable(degrees: Double) {
        swinging = true
        turned += degrees
        aimedTurn = turned
        showTurn()
    }

    /** The hand is off the edge: the angle at which the table comes to rest. */
    fun restTable(): Float {
        swinging = false
        aimTable(nearestRest(turned).toFloat())
        return aimedTurn.toFloat()
    }

    private fun showTurn() {
        stand = Stand(TIP, turned)
        table.quaternion = aboutY(turned.toFloat())
        placeLabel()
        faceMarks()
        signs.forEach { it.stale = true }
    }

    /** What stands on the table and has to look upright to the player. */
    private fun faceMarks() {
        marks.face(aboutY(-turned.toFloat()) * aboutX(-TIP.toFloat()))
        littleSun.show(sunNow, stand)
    }

    /** The lawn moves the sun too: pinching anywhere on it is easier than reaching for the sun. */
    fun isSun(entity: Entity) = entity.id == sunBall.id || entity.id == ground.id

    /** The sun itself, which hangs before the garden: whoever points at it does not mean what is behind it. */
    fun isBall(entity: Entity) = entity.id == sunBall.id

    fun isEdge(entity: Entity) = entity.id == rim.id

    /** The id of the thing [entity] stands for, if it stands for one. */
    fun thingAt(entity: Entity) = if (building) null else things.entries.firstOrNull { it.value.entity.id == entity.id }?.key

    fun positionOf(entity: Entity) = if (isSun(entity)) sunPosition else entity.position

    /** Where the thing [id] stands on the table. */
    fun placeOf(id: String) = things[id]?.entity?.position ?: Vector3.ZERO

    val sunPosition
        get() = sunBall.position

    /** What stands on the table is still from the last garden, and must not be mistaken for this one's. */
    var building = false
        private set

    /** Puts the models of a new garden on the table. */
    suspend fun build(all: List<Thing>, place: Place) {
        building = true
        try {
            change(all, place)
        } finally {
            building = false
        }
    }

    private suspend fun change(all: List<Thing>, place: Place) {
        // On an empty table each thing comes as soon as it can. A garden that is there stays until the next is whole.
        val empty = things.isEmpty()
        if (empty) models.startTable(all, place, happy)
        else models.fetch(all.inOrder().flatMap { modelsOf(it, place) }.map(models::onTable))
        val next = mutableMapOf<String, Standing>()
        val used = mutableSetOf<String>()
        for (thing in if (empty) all.soon(place) else all.inOrder()) {
            // A frame for each: all together they would hold up the headset, and also whatever else is on show.
            breathe()
            val mood = if (empty && thing.kind == Kind.BED) thing.id in happy else null
            if (empty) models.fetch(modelsOf(thing, place, mood).map(models::onTable))
            // A garden with two sheds needs two of them.
            val kind = keyOf(thing, place)
            val key = generateSequence(1) { it + 1 }.map { "$kind $it" }.first { used.add(it) }
            next[thing.id] =
                built.getOrPut(key) { make(thing, place, mood) }.apply {
                    if (!empty) return@apply
                    mover.jumpTo(thing)
                    mover.tick(1f, time)
                    plants?.feel(thing.id in happy)
                    // On the way back from the full-size garden everything stands where it stood.
                    if (!Visit.shrinking) comeUp()
                    table.addChild(entity)
                }
        }
        letGo()
        this.place = place
        calling = null
        animals.robin?.goHome()
        things.values.forEach { it.entity.removeFromParent() }
        things.clear()
        things.putAll(next)
        for (thing in all) next.getValue(thing.id).apply {
            mover.jumpTo(thing)
            plants?.feel(thing.id in happy)
            if (!empty) table.addChild(entity)
        }
        // One house is as heavy as all the rest: only this one and the next stay.
        models.names.filter { it.model.let { house -> house.startsWith("house_") && house != place.house && house != nextHouse } }.forEach { file ->
            built.keys.filter { it.startsWith(file.model) }.forEach { key ->
                built.remove(key)?.let { old ->
                    old.entity.destroy(true)
                    old.pieces.forEach(::letGoOf)
                }
            }
            models.forget(file)
        }
        standing.complete(Unit)
    }

    /** The house first, for it is what the player knows the garden by. But if it takes long, the others do not wait for it. */
    private suspend fun List<Thing>.soon(place: Place): List<Thing> {
        val house = filter { it.kind == Kind.HOUSE }
        val came = withTimeoutOrNull(HOUSE_FIRST) { models.fetch(house.flatMap { modelsOf(it, place) }.map(models::onTable)) } != null
        return inOrder().let { if (came) it else it - house.toSet() + house }
    }

    /**
     * Once the garden stands: first what the beds would show in another mood, and then, whenever the player is [calm],
     * the models with the fine pictures, in place of their twins as soon as they are here. Nobody sees the change.
     */
    suspend fun finish(calm: () -> Boolean) {
        for (thing in things.values.toList()) for (piece in thing.pieces.toList()) {
            if (piece.shown == null) put(piece, thing)
        }
        things.values.forEach { it.plants?.complete() }
        for (thing in built.values.toList()) for (piece in thing.pieces) {
            val twin = piece.file?.takeIf { it.isTwin } ?: continue
            if (!models.has(listOf(piece.name))) continue
            while (!calm()) delay(200)
            if (closed || !thing.entity.valid) return
            val old = piece.shown
            put(piece, thing)
            try {
                // Both for a moment, rather than none.
                withTimeoutOrNull(500) { repeat(2) { withFrameNanos {} } }
            } finally {
                if (old?.valid == true) old.destroy(true)
                models.release(twin)
                // At once, not when all have changed: together the twins of a garden take some 30 MB.
                forgetTwins()
            }
        }
        forgetTwins()
    }

    /** Puts the best model there is into its place. */
    private suspend fun put(piece: Piece, thing: Standing) {
        val file = models.onTable(piece.name)
        val model = model(file)
        // It may have taken a while to load.
        if (closed || !thing.entity.valid) return model.destroy(true).let {}
        piece.dress(model)
        piece.slot.addChild(model.shadows())
        if (file.isTwin) models.keep(file)
        piece.file = file
        piece.shown = model
    }

    private fun letGoOf(piece: Piece) {
        piece.file?.takeIf { it.isTwin }?.let(models::release)
        piece.file = null
    }

    /** Twins that nobody shows any more, and whose better halves are here, only take room. */
    private fun forgetTwins() = models.names.filter { it.isTwin && models.has(listOf(it.model)) }.forEach(models::forget)

    private var nextHouse: String? = null

    /** Fetches the models of the garden that comes next, while the player is busy with this one. */
    suspend fun prepare(all: List<Thing>, place: Place) {
        nextHouse = place.house
        models.fetch(all.flatMap { modelsOf(it, place) }.map(models::onTable))
    }

    fun place(garden: Garden) {
        this.garden = garden
        perch = garden.perch()
        garden.things.forEach { things[it.id]?.mover?.goTo(it) }
        findVisits()
        placeSigns()
    }

    private fun placeSigns() {
        // The best place for a sign depends on where the table comes to rest, not on the way there.
        val rest = Stand(TIP, aimedTurn)
        signs.forEachIndexed { i, sign ->
            val bed = garden.beds.getOrNull(i)?.id
            sign.standBy(bed, garden, rest)
            sign.hide(bed == held && held != null)
        }
    }

    private fun findVisits() {
        val blooming = garden.beds.filter { it.id in happy }
        visits = blooming.map { Vec(it.x, 0.0, it.z).onTable() * (1 / DRAWN) }
        animals.showBlooming(blooming)
    }

    /** The hand has [thing]. It hangs over the garden until [letGo]. */
    fun lift(thing: Thing) {
        held = thing.id
        animals.robin?.goHome()
        things[thing.id]?.mover?.hold()
        marks.show(thing, null)
        placeSigns()
    }

    /** The hand is at ([x], [z]) and wants [landing]. The game has the thing [standing] there, or where it last fitted. */
    fun carry(x: Double, z: Double, landing: Landing, standing: Thing) {
        val thing = landing.thing
        val roomX = PLOT / 2 - thing.halfX
        val roomZ = PLOT / 2 - thing.halfZ
        things[thing.id]?.mover?.follow(x.coerceIn(-roomX, roomX), z.coerceIn(-roomZ, roomZ))
        marks.show(standing, thing.takeIf { !landing.free })
    }

    fun letGo() {
        marks.hide()
        val id = held ?: return
        held = null
        garden.things.firstOrNull { it.id == id }?.let { things[id]?.mover?.letGo(it) }
        placeSigns()
    }

    /** The thing turns, or shakes its head when there is no room for [landing]. */
    fun showTurnOf(id: String, landing: Landing) {
        val mover = things[id]?.mover ?: return
        if (landing.free) {
            mover.hop()
        } else {
            mover.shake()
            marks.refuseFor(0.9f, landing.thing)
        }
    }

    /** [thing] stands fast, and says that it was meant. */
    fun nod(thing: Thing) {
        if (!building) things[thing.id]?.mover?.nod(thing.nods(NODS))
    }

    /** Shows a move worth trying: the thing calls out, and its new place glows. */
    fun showChosen(thing: Thing?) = marks.choose(thing)

    fun showHint(there: Thing?) {
        marks.hint(there)
        hinted = there?.id
        callOut()
    }

    /** What was guarded can be moved now. */
    fun showLoose(id: String?) {
        loose = id
        callOut()
    }

    private fun callOut() = things.forEach { (id, it) -> it.mover.callOut(id == hinted || id == loose) }

    fun grabSun(held: Boolean) {
        littleSun.grab(held)
    }

    /** [strength] goes from 0 to 1 and back while a solved garden has its golden day, [time] in seconds. */
    fun celebrate(time: Float, strength: Float) {
        // The golden day tidies up behind itself, also when the table went away in the middle of it.
        if (closed) return
        golden = strength
        goldenTime = time
        shine()
    }

    /** Sparks ahead of the sun, for a player who has not found out that it moves. */
    fun showTrail(on: Boolean, sun: Sun, hour: Double) {
        trail.show(on)
        if (on) trail.tick(time, sun, hour)
    }

    /** The beds that get the light they ask for. */
    fun showHappy(ids: Set<String>) {
        calling = (ids - happy).firstOrNull() ?: calling
        happy = ids
        things.forEach { (id, it) -> it.plants?.feel(id in ids) }
        findVisits()
    }

    fun drawArc(sun: Sun, nap: Nap? = null) {
        path?.destroy(true)
        path = null
        napPath?.destroy(true)
        napPath = napOnPath(sun, nap, paint.light)?.also(table::addChild)
        path =
            ModelEntity(pathMesh(sun), paint.brass).also {
                table.addChild(it)
                it.shadows(casts = false, receives = false)
            }
        hours.forEachIndexed { hour, bead ->
            val up = sun.isUp(hour.toDouble())
            bead.enabled = up
            if (up) bead.position = sun.direction(hour.toDouble()).onArc()
        }
    }

    /** While the day begins the light changes in steps that are [coarse]: the models are coming at the same time. */
    fun moveSun(direction: Vec, coarse: Boolean = false) {
        littleSun.show(direction, stand)
        sunLight.quaternion = lightTowards(direction)
        // The shadow map is drawn from where the light stands, so it has to stand outside the garden.
        sunLight.position = Vector3(direction.x.toFloat(), direction.y.toFloat(), direction.z.toFloat()) * SHADOW_FROM
        sunNow = direction
        animals.showSun(direction)
        shine(if (coarse) 0.05f else 0.01f)
        placeLabel()
    }

    /** The robin goes where its perch goes, and to a bed that has just become happy once the hand is off it. */
    private fun sendRobin() {
        val robin = animals.robin ?: return
        val on = perch?.let { things[it.id] }
        val place = place
        robin.home =
            if (on == null || place == null) Vec(-PLOT / 2 - EDGE, WOOD, -PLOT / 2 - EDGE).metres()
            else on.entity.position * (1 / SCALE) + perch!!.perch(place)
        val bed = garden.beds.firstOrNull { it.id == calling } ?: return
        if (held != null) return
        calling = null
        if (bed.id in happy) robin.visit(bed.corner(stand.eye * (1 / METRE_ON_TABLE)), 6f)
    }

    private var shown = -1f to -1f

    private fun shine(step: Float = 0.01f) {
        // Low sun shines through more air: it turns orange. It weakens less than a real one, because it only
        // grazes the lawn, and the shadows have to be read in the evening too.
        val height = sunNow.y.toFloat().coerceIn(0f, 1f)
        val clear = (height / 0.5f).coerceAtMost(1f).let { it * (2 - it) }
        // Each of these waits for the render thread, so only a change that shows is worth it.
        if (abs(clear - shown.first) < step && golden == shown.second) return
        shown = clear to golden
        // A garden to celebrate has the light of the evening all day long.
        sunLamp.color = Color4(1f, 0.52f + (0.41f - 0.2f * golden) * clear, 0.22f + (0.60f - 0.36f * golden) * clear, 1f)
        sunLamp.intensity = SUNLIGHT * (0.65f + 0.35f * clear) * (1 + 0.2f * golden)
        (clear * (1 - 0.4f * golden)).let {
            littleSun.colour(it)
            paint.showSun(it)
        }
    }

    /** The little sign with the hour, which stays above the sun and upright. */
    fun carryLabel(entity: Entity) {
        label = entity
        entity.scale = Vector3(DRAWN, DRAWN, DRAWN)
        root.addChild(entity)
        placeLabel()
    }

    private fun placeLabel() {
        val sun = sunBall.position
        // Before the sun, whose light would wash the numbers out.
        val at = stand.toRoom(Vec(sun.x.toDouble(), sun.y.toDouble(), sun.z.toDouble()))
        label?.position = EASEL + Vector3(at.x.toFloat(), at.y.toFloat() + SUN_RADIUS.toFloat() * 1.15f + 0.034f * DRAWN, at.z.toFloat() + 0.05f * DRAWN)
    }

    suspend fun showGround(bitmap: Bitmap) {
        // Not to be cancelled, or nobody would close what was made.
        val next = notLost { TextureResource.create(bitmap) }
        if (closed) return next.close()
        if (turfTexture == null) turf.setBaseColor(colour(0xFFFFFF))
        turf.setBaseColorTexture(next)
        turfTexture?.close()
        turfTexture = next
    }

    /** What moves by itself: leaves in the wind, plants that perk up, butterflies. */
    fun tick(seconds: Float) = meter.frame { live(seconds) }

    private fun live(seconds: Float) {
        time += seconds
        if (!swinging && turned != aimedTurn) {
            turned += (aimedTurn - turned) * (1 - exp(-seconds * 7.0))
            if (abs(aimedTurn - turned) < 0.05) turned = aimedTurn
            showTurn()
        }
        val wind = aboutX(0.5f * sin(time * 1.1f) + 0.25f * sin(time * 2.7f))
        for (it in things.values) {
            it.mover.tick(seconds, time)
            it.grow(seconds)
            it.plants?.tick(seconds, time)
            it.crown?.quaternion = wind
        }
        marks.tick(seconds, time)
        littleSun.tick(time)
        pools.tick(seconds)
        for (it in signs) it.tick(seconds, stand, EASEL)
        for (it in butterflies) it.tick(seconds, time, visits, golden)
        petals.tick(goldenTime, golden)
        sendRobin()
        animals.tick(seconds)
    }

    private var closed = false

    /** Frees everything but the models, which the full-size garden shares. */
    fun close() {
        closed = true
        (listOf(root) + built.values.map { it.entity }).forEach { if (it.valid) it.destroy(true) }
        // These were made to outlive the things they are on, and every new table makes its own.
        (littleSun.materials + turf).forEach { if (it.valid) it.close() }
        turfTexture?.takeIf { it.valid }?.close()
        pools.close()
        built.values.forEach { it.pieces.forEach(::letGoOf) }
        forgetTwins()
    }

    private suspend fun model(name: String) =
        models.make(name).also { it.scale = Vector3(SCALE, SCALE, SCALE) }

    private fun keyOf(thing: Thing, place: Place) =
        when (thing.kind) {
            Kind.HOUSE -> place.house
            Kind.BED -> "bed ${thing.crop}"
            else -> thing.kind.name.lowercase()
        } + if (thing.movable) " loose" else ""

    /** With a [mood], a bed for now only gets the plants that show it: [finish] brings the others. */
    private suspend fun make(thing: Thing, place: Place, mood: Boolean?): Standing {
        val holder = Entity()
        val made = Standing(holder)
        suspend fun piece(name: String, slot: Entity = made.body, now: Boolean = true, dress: (Entity) -> Unit = {}) =
            Piece(name, slot, dress).let {
                made.pieces += it
                if (now) put(it, made)
            }
        when (thing.kind) {
            Kind.HOUSE -> piece(place.house) { it.part("glass")?.paint(paint.window) }
            Kind.BED -> {
                piece("bed")
                val name = thing.crop!!.model
                // One more entity in between, so that growing does not undo the scale of the model.
                val (well, sad) = List(2) { Entity().also(made.body::addChild) }
                made.plants = Plants(well, sad).apply { if (mood != null) lacks(!mood) }
                piece(name, well, now = mood != false)
                piece("${name}_sad", sad, now = mood != true)
            }
            Kind.TREE -> piece("tree") { made.crown = it.findEntity("leaves") }
            else -> piece(thing.kind.name.lowercase())
        }
        if (thing.movable) {
            val height = maxOf(thing.kind.height, 0.8)
            val shape = ShapeResource.createBox(Vec(thing.kind.width, height, thing.kind.depth).onTable())
            holder.canBeDragged(shape.offsetByTranslation(Vec(0.0, height / 2, 0.0).onTable()))
        }
        return made
    }

    /** A brass plate with an N, screwed to the north side of the tray. */
    private fun north(): Entity {
        val plate = Entity()
        plate.addChild(ModelEntity(kept("plate") { MeshResource.createCylinder(0.004f, 0.017f) }, paint.brass))
        for (x in listOf(-0.0055f, 0.0055f)) {
            plate.addChild(box(0.003f, 0.002f, 0.017f, paint.dark).at(x, 0.003f, 0f))
        }
        plate.addChild(box(0.003f, 0.002f, 0.0195f, paint.dark).at(0f, 0.003f, 0f).apply { quaternion = aboutY(33f) })
        plate.scale = Vector3(DRAWN, DRAWN, DRAWN)
        return plate.at(0f, -0.022f * DRAWN, -PLOT_ON_TABLE / 2 - 0.022f * DRAWN)
    }
}

/** What every garden on the table has. Neither is used anywhere else, so neither has a twin. */
private val SHARED = listOf("plot", "lawn")

/** Asks for all that an empty table shows first, best before anybody waits for it. Beds in [happy] show it. */
fun Models.startTable(things: List<Thing>, place: Place, happy: Set<String>) {
    start(SHARED + things.inOrder().flatMap { modelsOf(it, place, it.id in happy) }.map(::onTable))
}

/** The lawn before its picture is there. */
private const val FRESH = 0x6B7F42

/** The longest that the others wait for the house, in milliseconds. */
private const val HOUSE_FIRST = 2500L

/** In what order things come to an empty table: the house gives it its place, and then the garden is about its beds. */
private fun List<Thing>.inOrder() = sortedBy { ORDER.indexOf(it.kind) }

private val ORDER = listOf(Kind.HOUSE, Kind.BED, Kind.TREE, Kind.SHED, Kind.FENCE)

/** Strong, over a lawn painted a little darker: what the sun does not reach then falls back clearly. */
private const val SUNLIGHT = 2900f

/** How far from the middle of the garden its light stands, in metres. */
private const val SHADOW_FROM = 0.7f * DRAWN

/** The colours of every table: made with the first one, like the shapes that are [kept]. */
private val PAINT by lazy { Paint() }

private class Paint {
    val brass = matt(BlendingMode.OPAQUE, 0xC79A4B, rough = 0.5f, metal = 0.6f)
    val dark = matt(BlendingMode.OPAQUE, 0x1D1A17)

    /** Brass that can still be made out in the shade of a house. */
    val guide =
        matt(BlendingMode.OPAQUE, 0xE0A840, rough = 0.32f, metal = 0.6f).apply {
            setEmissiveColor(Color4(0.5f, 0.32f, 0.08f, 1f))
        }
    val stop = shining(0xE2402C)
    val light = shining(0xFFE08A)
    val spark = shining(0xFFC45A, BlendingMode.ADD).apply { setOpacity(0.8f) }
    val petals = listOf(0xFFF4F0, 0xF7B9C6, 0xF9D77A).map { matt(BlendingMode.OPAQUE, it, rough = 0.8f) }
    val window = matt(BlendingMode.OPAQUE, 0x1B2A33, rough = 0.08f)
    val wings = listOf(0xF5F1E4, 0xF08A2C, 0x5C9BE6).map { matt(BlendingMode.OPAQUE, it, rough = 0.7f) }

    /** [clear] goes from 0 at sunrise and sunset to 1 when the sun is high. */
    fun showSun(clear: Float) {
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clear * 2.2f).coerceIn(0f, 1f)
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
    }
}

/** A colour that needs no light, and is shown as painted: with tone mapping even gold turns grey. */
internal fun shining(hex: Int, mode: BlendingMode = BlendingMode.OPAQUE) =
    UnlitMaterial.create(mode).apply {
        setBaseColor(colour(hex))
        setApplyToneMapping(false)
        toGlobal()
    }

internal fun matt(mode: BlendingMode, hex: Int = 0xFFFFFF, rough: Float = 0.9f, metal: Float = 0f) =
    PhysicallyBasedMaterial.create(mode).apply {
        setBaseColor(colour(hex))
        setRoughness(rough)
        setMetallic(metal)
        // Shared by every garden: without this, clearing one garden closes them.
        toGlobal()
    }

internal fun colour(hex: Int) = Color4.fromSRGBHex("#%06X".format(hex))

internal fun box(w: Float, h: Float, d: Float, material: Material) =
    ModelEntity(kept("box $w $h $d") { MeshResource.createBox(Vector3(w, h, d), 0f) }, material)

internal fun ball(radius: Float, material: Material) =
    ModelEntity(kept("ball $radius") { MeshResource.createSphere(radius) }, material)

internal fun Entity.at(x: Float, y: Float, z: Float) = apply { position = Vector3(x, y, z) }

/** How everything feels that a hand can take: the SDK wants to know, although nothing here ever falls. */
internal fun touch() = kept("touch") { PhysicsMaterialResource(0.5f, 0.5f, 0f) }

/**
 * An entity can be dragged only with both of these. None glows under the player's look: the system's glow turns a bed or the
 * sun into a grey ghost, and a player looks at them all the time. What is taken has its brass ring: see [Marks].
 */
internal fun Entity.canBeDragged(shape: ShapeResource) {
    components.set(CollisionComponent(listOf(shape), touch()))
    components.set(InteractableComponent())
}

/**
 * What an entity that moves by itself was last told. Most of what lives in a garden sits still most of the time,
 * and then has nothing to tell the renderer. For parts that nobody else moves.
 */
class Pose(private val entity: Entity) {
    var position: Vector3? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.position = value
        }

    var quaternion: Quat? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.quaternion = value
        }

    var scale: Vector3? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.scale = value
        }
}

var Entity.position: Vector3
    get() = components[TransformComponent::class.java]?.position ?: Vector3.ZERO
    set(value) {
        components[TransformComponent::class.java]?.position = value
    }

var Entity.quaternion: Quat
    get() = components[TransformComponent::class.java]?.quaternion ?: NO_TURN
    set(value) {
        components[TransformComponent::class.java]?.quaternion = value
    }

var Entity.scale: Vector3
    get() = components[TransformComponent::class.java]?.scaleVector ?: Vector3(1f, 1f, 1f)
    set(value) {
        components[TransformComponent::class.java]?.scaleVector = value
    }

/** The plot's surface, facing up, with the top left of the picture in the north-west corner. V goes up. */
private fun plotMesh(): MeshResource {
    val half = PLOT_ON_TABLE / 2
    val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, z) -> Vector3(x * half, 0f, z * half) },
            triangleIndices = listOf(0, 3, 2, 0, 2, 1),
            normals = corners.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = corners.map { (x, z) -> Vector2((x + 1) / 2, (1 - z) / 2) },
        ),
        boxBetween(Vector3(-half, -0.001f, -half), Vector3(half, 0.001f, half)),
        "plot",
    )
}

/** The sun's way across the sky from sunrise to sunset, as a thin rod. */
/** The way of the sun, or a part of it that is so many times as [thick]. */
internal fun pathMesh(sun: Sun, from: Double = sun.sunrise, to: Double = from + sun.dayLength, steps: Int = ARC_STEPS, thick: Float = 1f): MeshResource {
    val rings =
        (0..steps).map { i ->
            val hour = from + (to - from) * i / steps
            val centre = sun.direction(hour)
            val ahead = (sun.direction(hour + 0.05) - sun.direction(hour - 0.05)).unit()
            val out = (centre - ahead * (centre dot ahead)).unit()
            val side = Vec(ahead.y * out.z - ahead.z * out.y, ahead.z * out.x - ahead.x * out.z, ahead.x * out.y - ahead.y * out.x)
            (0 until ARC_SIDES).map { s ->
                val a = 2 * PI * s / ARC_SIDES
                centre.onArc() to (out * cos(a) + side * sin(a))
            }
        }
    val normals = rings.flatten().map { (_, n) -> Vector3(n.x.toFloat(), n.y.toFloat(), n.z.toFloat()) }
    val reach = ARC + 0.01f
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = rings.flatten().zip(normals) { (centre, _), n -> centre + n * (0.0011f * DRAWN * thick) },
            triangleIndices =
                (0 until steps).flatMap { i ->
                    (0 until ARC_SIDES).flatMap { s ->
                        val a = i * ARC_SIDES + s
                        val b = i * ARC_SIDES + (s + 1) % ARC_SIDES
                        listOf(a, b, b + ARC_SIDES, a, b + ARC_SIDES, a + ARC_SIDES)
                    }
                },
            normals = normals,
            tangents = emptyList(),
            uv0 = normals.map { Vector2(0f, 0f) },
        ),
        boxBetween(Vector3(-reach, -reach, -reach), Vector3(reach, reach, reach)),
        "path",
    )
}

fun Vector3.onSunPath() = Vec(x / ARC.toDouble(), y / ARC.toDouble(), z / ARC.toDouble())

internal fun Vec.onArc() = Vector3((x * ARC).toFloat(), (y * ARC).toFloat(), (z * ARC).toFloat())

private val NO_TURN = Quat(0f, 0f, 0f, 1f)

private fun sine(degrees: Float) = sin(Math.toRadians(degrees / 2.0)).toFloat()

private fun cosine(degrees: Float) = cos(Math.toRadians(degrees / 2.0)).toFloat()

fun aboutX(degrees: Float) = Quat(sine(degrees), 0f, 0f, cosine(degrees))

fun aboutY(degrees: Float) = Quat(0f, sine(degrees), 0f, cosine(degrees))

fun aboutZ(degrees: Float) = Quat(0f, 0f, sine(degrees), cosine(degrees))

/** A light shines along its own -z axis: this turns -z to point away from the sun. */
fun lightTowards(sun: Vec): Quat {
    // Shortest turn from (0, 0, -1) to -sun: axis = from × to, w = 1 + from · to.
    val w = 1 + sun.z
    if (w < 1e-6) return aboutY(180f)
    val length = sqrt(sun.y * sun.y + sun.x * sun.x + w * w)
    return Quat((-sun.y / length).toFloat(), (sun.x / length).toFloat(), 0f, (w / length).toFloat())
}

/**
 * The box from its lowest to its highest corner. The box of the SDK takes its centre and half its size, and a mesh
 * with a wrong box is left out as soon as the player turns away from where the SDK believes it is.
 */
fun boxBetween(low: Vector3, high: Vector3) = BoundingBox((low + high) * 0.5f, (high - low) * 0.5f)

package com.erwannl.sixhours

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.light.ShadowProjectionType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.BoxLid
import sixhours.EASEL_AT
import sixhours.Fares
import sixhours.Garden
import sixhours.GardenChange
import sixhours.InTurn
import sixhours.Kind
import sixhours.LARGER
import sixhours.Landing
import sixhours.Leaves
import sixhours.MELTS
import sixhours.METRE_ON_TABLE
import sixhours.NearCorner
import sixhours.PLOT
import sixhours.QuietMoment
import sixhours.RISES
import sixhours.RAIL_REACH
import sixhours.Nap
import sixhours.Place
import sixhours.SUN_PATH
import sixhours.SUN_RADIUS
import sixhours.Stand
import sixhours.Sun
import sixhours.TIPPED
import sixhours.Thing
import sixhours.Unboxed
import sixhours.Unboxing
import sixhours.Vec
import sixhours.Wind
import sixhours.catUnder
import sixhours.bearing
import sixhours.fromMeeting
import sixhours.litPart
import sixhours.looks
import sixhours.nods
import sixhours.sunRail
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

/** How far the ends of a thing that stands fast move when somebody wants to take it, in metres of garden. */
private const val NODS = 0.06

/** How far the garden is tipped towards the player, in degrees. */
const val TIP = TIPPED
private const val PLOT_ON_TABLE = (PLOT * SCALE).toFloat()

/** Where the garden stands in the volume. */
private val EASEL = EASEL_AT.metres()

fun Vec.onTable() = Vector3((x * SCALE).toFloat(), (y * SCALE).toFloat(), (z * SCALE).toFloat())

fun Vector3.inGarden() = Vec(x / SCALE.toDouble(), y / SCALE.toDouble(), z / SCALE.toDouble())

/** The wooden edge of the box, in metres of garden: its middle beside the plot, and its top below the lawn. */
private const val EDGE = 0.37
private const val WOOD = -0.10

/** What stands on the table for one thing of a garden. */
private class Standing(val entity: Entity) {
    val mover = Mover(entity)

    /** Holds the models. It grows out of the lawn, and [entity], which hands can feel, keeps its size. */
    val body = Entity().also(entity::addChild)
    val pieces = mutableListOf<Piece>()
    var plants: Plants? = null
    var crown: Entity? = null

    /** How far it has grown, from 0 to 1. */
    var grown = 1f
        private set

    /** It comes up from now on, rather than being there at once. */
    fun comeUp() {
        grow(-1f)
    }

    /** By this [part] of the way. */
    fun grow(part: Float) {
        if (grown == 1f && part > 0f) return
        grown = (grown + part).coerceIn(0f, 1f)
        draw(1f)
    }

    /** So much is [left] of it, while another garden is wanted. */
    fun draw(left: Float) {
        val size = ((1 - exp(-6f * grown) * cos(8f * grown) * (1 - grown)) * left).coerceAtLeast(SEED)
        body.scale = Vector3(size, size, size)
    }

    /** It is there, whatever it was before. */
    fun standUp() {
        grown = 1f
        draw(1f)
    }
}

/** How large a thing is before it comes up: too small to be seen, but never nothing. */
private const val SEED = 0.001f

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

    /** How the beds fare, by their ids. */
    private var fares = mapOf<String, Fares>()

    private fun lookOf(thing: Thing) = fares[thing.id]?.look ?: Leaves.WELL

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

    /** Where a hint wants its thing. */
    val pale = PaleThing(table, plants = true)
    val signs = List(SIGNS) { BedSign(paint.dark, root, table) }

    private val turf = matt(BlendingMode.OPAQUE, FRESH)
    private var turfTexture: TextureResource? = null

    /** The pictures of the lawn that is on its way, with less or more of its shade: the first is bare, the last has all of it. */
    private var shades = listOf<TextureResource>()

    /** The lawn with all the shade of the garden that stands, and the one without any, for as long as none does. */
    private var whole: TextureResource? = null
    private var bare: TextureResource? = null

    /** For which garden they are, or else the picture on show. */
    private var shadesFor: Any? = null

    /** Which garden stands on the table. */
    private var standsFor: Any? = null

    /** All that casts a shadow there. */
    private var casters = listOf<Standing>()
    private val ground = ModelEntity(kept("plot") { plotMesh() }, turf)

    /** What the garden grows on. Without a lid it comes up with it, out of the [soil] at the bottom of the box. */
    private val sod = Entity()
    private var sodAt = -1.0
    private var soil: Entity? = null

    /** The light of a day, while a thing is in hand. */
    val pools = Pools(table, SCALE, OVER_TABLE_GRASS, turf)

    private val littleSun = LittleSun()
    private val sunBall = littleSun.ball

    /** The light stands at the end of this, outside the garden: the shadow map is drawn from there. */
    private val beam = Entity()
    private val sunLight = Entity().at(0f, 0f, SHADOW_FROM)
    private val sunLamp = DirectionalLightComponent(Color4(1f, 0.93f, 0.8f, 1f), SUNLIGHT, true).apply {
        // The whole shadow map on the garden: by default it is spread over metres of empty room.
        shadowProjectionType = ShadowProjectionType.Fixed(0.05f, 1.4f * DRAWN, 1.05f * DRAWN, 1.05f * DRAWN)
    }
    private var path: Entity? = null
    private var napPath: Entity? = null

    /** The thing of a hint, and the one that is loose for a while: both call out. */
    private var hinted: String? = null
    private var loose: String? = null
    private var label: Entity? = null
    private var sunNow = Vec(0.0, 1.0, 0.0)
    val sunAt
        get() = sunNow

    private val trail = SunTrail(paint.spark)

    /** What the garden stands in, and the lid of it. */
    private val box = SeedBox(table)

    /** What comes when, as long as the table is new. */
    private var unboxing = Unboxing()
    private var rise = RISES.toFloat()

    /** From the garden that stands to the next one. */
    private val change = GardenChange()

    /** Begins with the press that asks for another garden, for the log. */
    var changing: Steps? = null

    /** The wood of the box, to all sides. Whoever takes it turns the table. */
    private val rim = Entity()

    private val meter = FrameMeter("table", root)
    private var trial: Trial? = if (Sway.shears) null else Trial(table)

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
        table.addChild(sod)
        sod.addChild(ground)
        ground.canBeDragged(
            ShapeResource.createBox(Vector3(PLOT_ON_TABLE, 0.03f * DRAWN, PLOT_ON_TABLE))
                .offsetByTranslation(Vector3(0f, -0.015f * DRAWN, 0f))
        )

        sunBall.canBeDragged(ShapeResource.createSphere(0.055f * DRAWN))
        table.addChild(sunBall)
        sunLight.components.set(sunLamp)
        beam.addChild(sunLight)
        table.addChild(beam)
        butterflies.forEach { air.addChild(it.entity) }
        air.scale = Vector3(DRAWN, DRAWN, DRAWN)
        // They fly over flowers, not over a lid.
        air.enabled = false
        table.addChild(air)
        buildRim()
        table.family().forEach { it.shadows() }
        sunBall.family().forEach { it.shadows(casts = false, receives = false) }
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
        for (it in felt()) feel(it)
    }

    /** The same, one thing in each frame, for a table that is on show: what is taken first comes first. */
    fun feelInTurn() {
        toFeel.clear()
        toFeel += felt()
    }

    private val toFeel = ArrayDeque<Entity>()

    private fun felt() = listOf(sunBall, ground, rim) + things.values.map { it.entity }

    private fun feel(it: Entity) {
        if (!it.valid) return
        val shapes = it.components[CollisionComponent::class.java]?.collisionShape ?: return
        it.components.set(CollisionComponent(shapes, touch()))
    }

    private fun buildRim() {
        val wide = 0.057f
        val sides = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)
        // All of the wood, its drawers as well, but never over the lawn.
        val shapes =
            sides.map { (x, z) ->
                val far = PLOT_ON_TABLE / 2 + wide / 2 + 0.001f
                val length = PLOT_ON_TABLE + 2 * wide
                val deep = 0.115f
                val size = if (x == 0f) Vector3(length, deep, wide) else Vector3(wide, deep, length)
                ShapeResource.createBox(size)
                    .offsetByTranslation(Vector3(if (x == 0f) 0f else sign(x) * far, -0.05f, if (z == 0f) 0f else sign(z) * far))
            }
        rim.components.set(CollisionComponent(shapes, touch()))
        rim.components.set(InteractableComponent())
        table.addChild(rim)
    }

    /**
     * The parts that every garden shares. What the [first] one needs besides is on its way behind them. Nothing is seen
     * before the box has come, which is closed at first with a [lid]. Whoever comes [back] sees none of it. It [tell]s of
     * each step of the first look.
     */
    suspend fun load(first: List<Thing>, place: Place, lid: Boolean = false, firstEver: Boolean = false, back: Boolean = false, tell: (Unboxed) -> Unit = {}) {
        // Small, and asked for first, for the box is not complete without it.
        if (lid) models.start(listOf(LID))
        // No lawn lies about without its box.
        ground.enabled = false
        models.startTable(first, place, fares)
        // Under a lid nobody misses the lawn.
        if (withTimeoutOrNull(NO_BOX) { models.fetch(if (lid) listOf(BOX) else SHARED) } == null) appear(back)
        if (lid) withTimeoutOrNull(LID_COMES) { models.fetch(listOf(LID)) }
        withTimeoutOrNull(NAME_COMES) { box.named.await() }
        val wood = model(BOX).shadows()
        wood.part("lamps")?.paint(paint.window)
        val boards = BoxLid(firstEver)
        val closed = lid && models.has(listOf(LID)) && box.close(model(LID), boards)
        unboxing = if (closed) Unboxing(boards, tell = tell) else Unboxing(rise = if (back) 0.0 else RISES, tell = tell)
        rise = (if (closed) boards.rises else RISES).toFloat()
        // Without a lid one looks into the box, which has no bottom of its own.
        if (!closed && !back) soil = box(SOIL_WIDE * SCALE, 0.02f * SCALE, SOIL_WIDE * SCALE, paint.soil).at(0f, SOIL_LIES * SCALE, 0f).shadows(casts = false).also(table::addChild)
        table.addChild(wood)
        appear(back)
        unboxing.boxIsThere()
        if (back) breathe()
        val lawn = model("lawn").shadows(casts = false)
        lawn.part("lawn")?.paint(turf)
        sod.addChild(lawn)
        ground.enabled = true
        showSod()
    }

    /** Puts the lawn where it is by now. */
    private fun showSod() {
        val up = unboxing.lawn
        if (up == sodAt) return
        sodAt = up
        sod.enabled = up > 0
        sod.position = Vector3(0f, (-SOD_SINKS * (1 - up)).toFloat() * SCALE, 0f)
        if (up < 1) return
        feel(ground)
        soil?.destroy(true)
        soil = null
    }

    /** Everything on the table is seen from now on, unless the garden around the player is still there, or rises already. */
    private fun appear(back: Boolean) {
        if (back || Visit.rising) return
        sprout(1.0)
        feelAgain()
    }

    /** Whether the player has only just come back to this table. What can wait, waits until it has come out of its light. */
    var arriving = false

    suspend fun arrived(after: Int = 0) {
        if (!arriving) return
        withTimeoutOrNull(LONGEST_ARRIVAL) { while (arriving) delay(100) }
        // All that has waited would begin in one frame. So each has its own number.
        delay(after * APART)
    }

    private val quiet = QuietMoment()
    private var quietComes: CompletableDeferred<Unit>? = null

    /** Waits until nothing is in anybody's hand, and nothing is celebrated. */
    suspend fun quietMoment() = CompletableDeferred<Unit>().also { quietComes = it }.await()

    /** The animals come when the garden stands, and never keep it waiting. */
    suspend fun loadAnimals() {
        standing.await()
        while (!unboxing.has(Unboxed.STANDS)) delay(100)
        arrived(after = 1)
        val steps = Steps("animals of the table")
        animals.load(::breathe)
        steps.done("loaded")
    }

    /**
     * The hedgehog has its walk on the wooden edge in front of the player when the table is turned by [turn]. Nothing
     * can be put there, and it lies below the lawn: it shades no bed.
     */
    fun giveWalk(turn: Float) {
        val corner = NearCorner.of(turn.toDouble())
        val out = PLOT / 2 + EDGE
        val top = Vec(0.0, WOOD + 0.02, 0.0)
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

    /** The name of the garden, on the enamel of the box. */
    suspend fun write(title: String, place: String) = box.write(title, place)

    /** Somebody takes something: whatever is still opening or growing is there now, or as soon as it has come. */
    fun openAtOnce() {
        if (!unboxing.take()) return
        box.show()
        if (change.comes) things.values.forEach { it.grow(1f) }
        showSod()
        shade()
        placeSigns()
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
        box.face(stand)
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

    /**
     * Puts the models of a new garden on the table, which is known as [name]. False if meanwhile another one is wanted,
     * for [still] says no: then nobody sees this one. If it is [another] garden, and not the same one with a thing more,
     * the old one goes when all of the new one is ready, so that nobody waits before an empty lawn.
     */
    suspend fun build(all: List<Thing>, place: Place, name: Any, another: Boolean, still: () -> Boolean): Boolean {
        building = true
        try {
            return change(all, place, name, another, still)
        } finally {
            building = false
        }
    }

    private fun leave() {
        change.leave()
        animals.robin?.goHome()
        placeSigns()
    }

    /** The garden that is there is the one that is wanted. */
    fun stay() {
        // The next garden may have been called off: no house that stands here goes for it.
        place?.let { comingHouse = it.house }
        if (!change.goes) return
        change.stay()
        changing?.done("the old garden stays")
        shade()
    }

    /** Waits for the models of a garden, but only as long as that is [still] wanted. */
    private suspend fun come(wanted: List<String>, still: () -> Boolean): Boolean {
        val coming = models.start(wanted)
        while (coming.any { !it.isCompleted }) {
            if (!still()) return false
            delay(10)
        }
        return still()
    }

    private suspend fun change(all: List<Thing>, place: Place, name: Any, another: Boolean, still: () -> Boolean): Boolean {
        // On an empty table each thing is put in its place as soon as it can be, but none rises before all are there. A garden
        // that is there stays until the next is whole.
        val empty = things.isEmpty()
        if (empty) models.startTable(all, place, fares)
        else if (!come(all.inOrder().flatMap { modelsOf(it, place) }.map(models::onTable), still)) return false
        comingHouse = place.house
        val next = mutableMapOf<String, Standing>()
        val used = mutableSetOf<String>()
        for (thing in if (empty) all.soon(place) else all.inOrder()) {
            // A frame for each: all together they would hold up the headset, and also whatever else is on show.
            breathe()
            if (!still()) return false
            val mood = if (empty && thing.kind == Kind.BED) lookOf(thing) else null
            if (empty) models.fetch(modelsOf(thing, place, mood).map(models::onTable))
            // A garden with two sheds needs two of them.
            val kind = keyOf(thing, place)
            val key = generateSequence(1) { it + 1 }.map { "$kind $it" }.first { used.add(it) }
            next[thing.id] =
                built.getOrPut(key) { make(thing, place, mood) }.apply {
                    if (!empty) return@apply
                    mover.jumpTo(thing)
                    mover.tick(1f, time)
                    plants?.feel(lookOf(thing))
                    // On the way back from the full-size garden everything stands where it stood.
                    if (!Visit.shrinking && !unboxing.has(Unboxed.STANDS)) comeUp()
                    table.addChild(entity)
                    // If the lid has waited for too long, each comes up by itself.
                    things[thing.id] = this
                }
        }
        // The shade on the lawn belongs to what stands there: they come in the same frame.
        withTimeoutOrNull(SHADE_COMES) { while (shadesFor != name && still()) delay(10) }
        if (!still()) return false
        if (!empty) changing?.done("the new garden is ready")
        if (another && things.values.any { it.grown > 0f }) leave()
        // Hidden there are no frames in which it could go.
        if (change.goes) withTimeoutOrNull(LONGEST_LEAVE) { while (!change.gone && still()) delay(5) }
        if (!still()) return false
        letGo()
        this.place = place
        calling = null
        animals.robin?.goHome()
        if (!empty) things.values.forEach { it.entity.removeFromParent() }
        things.clear()
        things.putAll(next)
        for (thing in all) next.getValue(thing.id).apply {
            mover.jumpTo(thing)
            plants?.feel(lookOf(thing))
            if (empty) return@apply
            // The player went on before anything had risen here, or the old garden is gone.
            if (change.goes || !unboxing.has(Unboxed.STANDS)) comeUp() else standUp()
            table.addChild(entity)
        }
        if (change.goes) {
            change.swap()
            // It belongs to what is gone.
            whole?.let { if (it !== turfTexture) it.close() }
            whole = null
        }
        unboxing.allIsThere()
        showSod()
        casters = all.filter { it.kind != Kind.BED }.map { next.getValue(it.id) }
        standsFor = name
        shade()
        standing.complete(Unit)
        return true
    }

    /** The house of the garden that comes, or stands. */
    private var comingHouse: String? = null

    /** One house is as heavy as all the rest: only this one and the next stay. The others go one by one. */
    private suspend fun letHousesGo() {
        fun old() = if (building) emptyList() else models.names.filter { it.model.let { house -> house.startsWith("house_") && house != comingHouse && house != nextHouse } }
        for (file in old()) {
            breathe()
            if (closed) return
            if (file !in old()) continue
            built.keys.filter { it.startsWith(file.model) }.forEach { key ->
                built.remove(key)?.let { old ->
                    old.entity.destroy(true)
                    old.pieces.forEach(::letGoOf)
                }
            }
            models.forget(file)
        }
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
        arrived(after = 2)
        while (!change.stands) delay(100)
        letHousesGo()
        // A lid that came too late is not wanted any more.
        if (box.open) models.forget(LID)
        for (thing in things.values.toList()) for (piece in thing.pieces.toList()) {
            if (piece.shown != null) continue
            // Each copy takes the main thread a moment, and after a trip all their models are here already.
            breathe()
            put(piece, thing)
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

    /** The house that stays besides the one on show: that of the garden that comes next. */
    var nextHouse: String? = null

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
            sign.hide(bed == held && held != null || !unboxing.has(Unboxed.STANDS) || !change.stands)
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

    /** The cat lives here as the [game] has the garden, once it stands. */
    fun keepCat(game: Game) {
        if (!building && things.isNotEmpty()) animals.cat.live(game, stand.eye * (1 / SCALE.toDouble()), stands = false, sunHeld)
    }

    /** A tap at [spot] in the garden may be meant for the cat. */
    fun strokeCat(spot: Vec, purrs: (Vector3) -> Unit) =
        !building && animals.cat.stroke({ at, large -> garden.catUnder(spot, stand, at, large) }) { purrs(it.metres() * SCALE) }

    private var sunHeld = false

    fun grabSun(held: Boolean) {
        sunHeld = held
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
        findVisits()
    }

    /** How each bed looks, and by how much its day is off. */
    fun showFares(all: Map<String, Fares>) {
        fares = all
        things.forEach { (id, it) -> all[id]?.let { fares -> it.plants?.feel(fares.look) } }
    }

    /** Leaves follow the light where it is now, and those in the player's hand most of all. */
    private fun lightLeaves() =
        garden.beds.forEach { bed -> fares[bed.id]?.let { things[bed.id]?.plants?.hold(bearing(it, garden.litPart(bed, sunNow), sunNow, inHand = bed.id == held), bed.turned) } }

    fun drawArc(sun: Sun, nap: Nap? = null) {
        path?.destroy(true)
        path = null
        napPath?.destroy(true)
        napPath = napOnPath(sun, nap, paint.light)?.also(table::addChild)
        path =
            if (sun.dayLength == 0.0) null
            else ModelEntity(sunRail(sun).mesh("rail", ARC + RAIL_REACH.toFloat()), paint.rail).also {
                table.addChild(it)
                it.shadows(casts = false, receives = false)
            }
    }

    /** While the day begins the light changes in steps that are [coarse]: the models are coming at the same time. */
    fun moveSun(direction: Vec, coarse: Boolean = false) {
        littleSun.show(direction, stand)
        beam.quaternion = lightTowards(direction)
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
            if (on == null || place == null || change.goes) Vec(-PLOT / 2 - EDGE, WOOD, -PLOT / 2 - EDGE).metres()
            else on.entity.position * (1 / SCALE) + perch!!.perch(place)
        val bed = garden.beds.firstOrNull { it.id == calling } ?: return
        if (held != null) return
        calling = null
        if (bed.id in happy) robin.visit(bed.corner(stand.eye * (1 / METRE_ON_TABLE)), 6f)
    }

    private var shown = -1f to -1f
    private val turns = InTurn(3)
    private var clearNow = 1f

    private fun shine(step: Float = 0.01f) {
        // Low sun shines through more air: it turns orange. It weakens less than a real one, because it only
        // grazes the lawn, and the shadows have to be read in the evening too.
        val height = sunNow.y.toFloat().coerceIn(0f, 1f)
        val clear = (height / 0.5f).coerceAtMost(1f).let { it * (2 - it) }
        // Each of these waits for the render thread, so only a change that shows is worth it.
        if (abs(clear - shown.first) < step && golden == shown.second) return
        val first = shown.first < 0
        shown = clear to golden
        clearNow = clear * (1 - 0.4f * golden)
        for (part in 0..2) turns.ask(part)
        // Then one of them in each frame. The first time there is nothing to look at yet.
        if (first) while (true) lightPart(turns.next() ?: break)
    }

    private fun lightPart(part: Int) {
        if (part == 1) return littleSun.colour(clearNow)
        Told.one()
        if (part == 2) return box.light(paint.showSun(clearNow))
        val (clear, golden) = shown
        Told.one()
        // A garden to celebrate has the light of the evening all day long.
        sunLamp.color = Color4(1f, 0.52f + (0.41f - 0.2f * golden) * clear, 0.22f + (0.60f - 0.36f * golden) * clear, 1f)
        sunLamp.intensity = SUNLIGHT * (0.65f + 0.35f * clear) * (1 + 0.2f * golden)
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

    /**
     * The lawn of the garden that is known as [name], with less or more of its shade. It lies there once that garden
     * stands: before that, nobody would know what casts it. Without [pictures] the last ones are right for it, too.
     */
    suspend fun showGround(pictures: List<Bitmap>, name: Any) {
        if (pictures.isNotEmpty()) {
            // Not to be cancelled, or nobody would close what was made.
            val next = notLost { pictures.map { TextureResource.create(it) } }.onEach { it.toGlobal() }
            if (closed) return next.forEach { it.close() }
            val old = shades
            shades = next
            old.forEach { if (it !== turfTexture) it.close() }
        }
        shadesFor = name
        shade()
    }

    /** Whether there is no [keepBare] yet. */
    val needsBare
        get() = bare == null && !closed

    /** The lawn as it is while nothing stands on it. */
    suspend fun keepBare(picture: Bitmap) {
        val next = notLost { TextureResource.create(picture) }
        if (!needsBare) return next.close()
        next.toGlobal()
        bare = next
        shade()
    }

    /** Lays down as much of the shade as there is of what casts it. */
    private fun shade() {
        if (change.goes) return (if (change.left > 0.5) whole else bare)?.let(::lay) ?: Unit
        // Until the first garden stands, a bare lawn is all there is to see.
        val stands = standsFor == shadesFor
        // What was there comes back.
        if (shades.isEmpty() || !stands && (standsFor != null || shades.size == 1)) return whole?.let(::lay) ?: Unit
        val grown = casters.minOfOrNull { it.grown.toDouble() } ?: 1.0
        val part = if (!stands) 0.0 else if (unboxing.has(Unboxed.STANDS)) grown else unboxing.shade(grown)
        val next = shades[(part * shades.lastIndex).toInt()]
        lay(next)
        if (!stands || next !== shades.last()) return
        val old = shades + listOfNotNull(whole)
        shades = emptyList()
        whole = next
        old.forEach { if (it !== next && it.valid) it.close() }
    }

    /**
     * The SDK closes a picture that is not global as soon as the lawn shows another one. These come back, the bare lawn with
     * every garden: so they are global, and closed here. A lawn with the wrong shade is still better than no game.
     */
    private fun lay(next: TextureResource) {
        if (next === turfTexture) return
        if (!next.valid) return Log.w(LOG, "a picture of the lawn is gone").let {}
        val old = turfTexture
        if (old == null) turf.setBaseColor(colour(0xFFFFFF))
        turf.setBaseColorTexture(next)
        turfTexture = next
        if (old != null && old !== whole && old !== bare && old !in shades && old.valid) old.close()
    }

    /** What moves by itself: leaves in the wind, plants that perk up, butterflies. */
    fun tick(seconds: Float) = meter.frame(pulled = sunHeld) { live(seconds) }

    private fun live(seconds: Float) {
        time += seconds
        turns.next()?.let(::lightPart)
        firstLook(seconds)
        followChange(seconds)
        toFeel.removeFirstOrNull()?.let(::feel)
        if (!swinging && turned != aimedTurn) {
            turned += (aimedTurn - turned) * (1 - exp(-seconds * 7.0))
            if (abs(aimedTurn - turned) < 0.05) turned = aimedTurn
            showTurn()
        }
        if (trial?.over() == true) trial = null
        lightLeaves()
        val wind = aboutX(0.5f * sin(time * 1.1f) + 0.25f * sin(time * 2.7f))
        for (it in things.values) {
            it.mover.tick(seconds, time)
            it.plants?.tick(seconds, time)
            it.crown?.quaternion = wind
        }
        marks.tick(seconds, time)
        pale.tick(time)
        littleSun.tick(time)
        pools.tick(seconds)
        for (it in signs) it.tick(seconds, stand, EASEL)
        for (it in butterflies) it.tick(seconds, time, visits, golden)
        petals.tick(goldenTime, golden)
        sendRobin()
        animals.tick(seconds)
        val idle = held == null && !sunHeld && !swinging && !building && golden == 0f
        if (quietComes != null && quiet.tick(null, idle, seconds.toDouble())) {
            quietComes?.complete(Unit)
            quietComes = null
        }
    }

    private var seen = false

    /** The lid, and what comes up from under it. */
    private fun firstLook(seconds: Float) {
        if (seen) return
        unboxing.tick(seconds.toDouble())
        box.show()
        // Under a lid that is still closed nothing can come up.
        showSod()
        if (change.comes) for (it in things.values) if (unboxing.clears(it.entity.position.x / SCALE.toDouble(), 0.8)) it.grow(seconds / rise)
        shade()
        seen = unboxing.has(Unboxed.STANDS) && things.values.all { it.grown == 1f }
        if (!seen) return
        air.enabled = true
        placeSigns()
    }

    /** The old garden sinks into the lawn, or the next one comes up from it. */
    private fun followChange(seconds: Float) {
        if (change.stands) return
        val gone = change.gone
        // The frame that brings the next one belongs to neither: a long one would swallow half of the way.
        change.tick(seconds.toDouble().coerceAtMost(LONGEST_STEP))
        if (!change.comes) things.values.forEach { it.draw(change.left.toFloat()) }
        // As long as a lid is over some of them, they come up as it opens.
        else if (seen) for (it in things.values) if (change.stands) it.standUp() else it.grow(seconds.coerceAtMost(LONGEST_STEP.toFloat()) / RISES.toFloat())
        shade()
        if (change.gone && !gone) changing?.done("the old garden has gone")
        if (!change.stands) return
        changing?.done("the garden stands")
        placeSigns()
    }

    private var closed = false

    /** Frees everything but the models, which the full-size garden shares. */
    fun close() {
        closed = true
        pale.close()
        (listOf(root) + built.values.map { it.entity }).forEach { if (it.valid) it.destroy(true) }
        // These were made to outlive the things they are on, and every new table makes its own.
        (littleSun.materials + turf).forEach { if (it.valid) it.close() }
        (shades + listOfNotNull(turfTexture, whole, bare)).distinct().forEach { if (it.valid) it.close() }
        pools.close()
        box.close()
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
    private suspend fun make(thing: Thing, place: Place, mood: Leaves?): Standing {
        val holder = Entity()
        val made = Standing(holder)
        suspend fun piece(name: String, slot: Entity = made.body, now: Boolean = true, dress: (Entity) -> Unit = {}) =
            Piece(name, slot, dress).let {
                // On the way back each copy has a moment of its own. Before the first garden nobody sees one that is longer.
                if (now && arriving) breathe()
                made.pieces += it
                if (now) put(it, made)
            }
        when (thing.kind) {
            Kind.HOUSE -> piece(place.house) { it.part("glass")?.paint(paint.window) }
            Kind.BED -> {
                piece("bed")
                val crop = thing.crop!!
                val leaning = Entity().also(made.body::addChild)
                val inner = Entity().also(leaning::addChild)
                // One more entity in between, so that growing does not undo the scale of the model.
                val looks = crop.looks.associateWith { Entity().also(inner::addChild) }
                val soil = SOIL * SCALE
                made.plants = Plants(looks, soil, Sway(leaning, inner, STILL_AIR, { 0.0 }, LEAF_LEANS, soil.toDouble()), seed = thing.id.hashCode() % 7f).apply { mood?.let(::startAs) }
                looks.forEach { (look, slot) -> piece(crop.modelOf(look), slot, now = mood == null || mood == look) }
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

    /** A brass plate with an N, screwed to the north side of the box. */
    private fun north(): Entity {
        val plate = Entity()
        plate.addChild(ModelEntity(kept("plate") { MeshResource.createCylinder(0.004f, 0.017f) }, paint.brass))
        for (x in listOf(-0.0055f, 0.0055f)) {
            plate.addChild(box(0.003f, 0.002f, 0.017f, paint.dark).at(x, 0.003f, 0f))
        }
        plate.addChild(box(0.003f, 0.002f, 0.0195f, paint.dark).at(0f, 0.003f, 0f).apply { quaternion = aboutY(33f) })
        plate.scale = Vector3(DRAWN, DRAWN, DRAWN)
        return plate.at(0f, (WOOD + 0.02f).toFloat() * SCALE, -PLOT_ON_TABLE / 2 - 0.022f * DRAWN)
    }
}

/** What every garden on the table has. Neither is used anywhere else, so neither has a twin. */
private const val BOX = "plot"
private val SHARED = listOf(BOX, "lawn")

/** Asks for all that an empty table shows first, best before anybody waits for it. Beds come as they [fares]. */
fun Models.startTable(things: List<Thing>, place: Place, fares: Map<String, Fares>) {
    start(SHARED + things.inOrder().flatMap { modelsOf(it, place, fares[it.id]?.look) }.map(::onTable))
}

/** How high the soil of a bed is, in garden metres: models/plants.py. */
private const val SOIL = 0.215f

/** On the table nothing leans but to the light. Where the headset cannot bend things, they turn by a part of it: see [Sway]. */
private val STILL_AIR = Wind(270.0, 0.0, 1.0)
private const val LEAF_LEANS = 4.0

/** The lawn before its picture is there. */
private const val FRESH = 0x6B7F42

/** The longest that anything waits for a table to come out of its light, in milliseconds. */
private const val LONGEST_ARRIVAL = 8000L

/** What has waited for that begins so long after what has the number before, in milliseconds. */
private const val APART = 500L

/** The longest that the next garden waits until the old one has gone, in milliseconds, and the most of a frame that counts, in seconds. */
private const val LONGEST_LEAVE = 1000L
private const val LONGEST_STEP = 0.05

/** The soil at the bottom of the box: how wide it is and where it lies, and how far under its place the lawn sets out. In metres of garden. */
private const val SOIL_WIDE = 10.1f
private const val SOIL_LIES = -0.12f
private const val SOD_SINKS = 0.35

/** The longest that everything else waits for the box, and the box for its lid and for its name, in milliseconds. */
private const val NO_BOX = 15_000L
private const val LID_COMES = 1500L
private const val NAME_COMES = 500L

/** The longest that a garden waits for its shade on the lawn, in milliseconds. */
private const val SHADE_COMES = 2000L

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
    val soil = matt(BlendingMode.OPAQUE, 0x4A3526)

    /** That of the sun's path: polished, and never lost against a wall. */
    val rail = matt(BlendingMode.OPAQUE, 0xD9A441, rough = 0.36f, metal = 0.55f)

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

    /** [clear] goes from 0 at sunrise and sunset to 1 when the sun is high. Tells how bright the lamps are. */
    fun showSun(clear: Float): Float {
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clear * 2.2f).coerceIn(0f, 1f)
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
        return lamps
    }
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

/** The sun's way across the sky as a thin rod: from sunrise to sunset, or a part of it that is so many times as [thick]. */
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

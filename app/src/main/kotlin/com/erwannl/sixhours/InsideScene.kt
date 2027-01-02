package com.erwannl.sixhours

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.HIS_THINGS_STAND
import sixhours.askingPlace
import sixhours.bearing
import sixhours.catUnder
import sixhours.litPart
import sixhours.looks
import sixhours.lookAt
import sixhours.BED_LARGER
import sixhours.BEFORE_HIS_WALL
import sixhours.BEES_SPARED
import sixhours.CONTROL_LARGER
import sixhours.CROWN_LEANS
import sixhours.DOTS_PER_METRE
import sixhours.DUSK_LARGE
import sixhours.EYES_IN_BED
import sixhours.EYE_HEIGHT
import sixhours.Dimming
import sixhours.EyeLevel
import sixhours.FLOCK_SPARED
import sixhours.GLIMMER
import sixhours.GRASS_LEANS
import sixhours.Fares
import sixhours.Garden
import sixhours.Growing
import sixhours.HEAD_AHEAD
import sixhours.Head
import sixhours.PageWalks
import sixhours.Walked
import sixhours.Kind
import sixhours.Landing
import sixhours.Led
import sixhours.MOST_SPARED
import sixhours.PLOT
import sixhours.Place
import sixhours.Pose
import sixhours.Prop
import sixhours.PropAt
import sixhours.QuietMoment
import sixhours.Solid
import sixhours.Spot
import sixhours.Stand
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.Walk
import sixhours.WORDS_IN_BED
import sixhours.WORDS_NEARER
import sixhours.WORDS_WIDE
import sixhours.Wind
import sixhours.cloudsOver
import sixhours.controlAt
import sixhours.controlLook
import sixhours.distance
import sixhours.facing
import sixhours.fingersOnStrip
import sixhours.fromSeed
import sixhours.inBed
import sixhours.leans
import sixhours.leavesRoom
import sixhours.pageHidesBed
import sixhours.signInHand
import sixhours.namePlaces
import sixhours.placeOf
import sixhours.signPlaces
import sixhours.firstGrass
import sixhours.landComes
import sixhours.meadowSpread
import sixhours.meadowWaiting
import sixhours.sitting
import sixhours.mistReach
import sixhours.pageHidesSign
import sixhours.sizeAfterWaiting
import sixhours.nods
import sixhours.softly
import sixhours.solids
import sixhours.spoiledBy
import sixhours.standing
import sixhours.tall
import sixhours.tallerFromBed
import sixhours.tippedTo
import sixhours.toMeeting
import sixhours.wordsPlace

/** The walls that catch a pinch are this far from the player, beyond everything in the garden. They cannot be seen. */
const val PINCH_AWAY = 14f

/** Butterflies are drawn for the table, where they are as big as a bed. Here one is four centimetres wide. */
private const val BUTTERFLY = 4f

/** The sign with the hour: how far away, how many times its size on the table, and how far above the sun in radians. */
private const val HOUR_AWAY = 8.0
private const val HOUR_SIZE = 8f
private const val HOUR_ABOVE = 0.1

/** How long a solved garden is celebrated here, in seconds. The sun stays where it is: it would sweep around the player. */
private const val PARTY = 9f

/** On the way back the garden follows a player who has walked in this last part of its growing, played backwards. */
private const val WALKS_BELOW = 0.5

/** Petals are drawn for the table too. */
private const val PETAL_SIZE = 6f

/** The mown path around the plot lies a little lower than the lawn. */
private val PATH = Vec(0.0, -0.02, 0.0)

/** How high the plants of a bed begin, in garden metres: models/plants.py. */
private const val SOIL_OF_BED = 0.215

/** How deep the soil under the plot is while the garden is still a model, in garden metres. */
internal const val SOIL_DEEP = 0.7f

/** So small is the land while it is hidden in there: see [InsideScene.meetLand]. */
internal const val IN_SOIL = 0.01f

/** So far the mist sinks while the country comes, in metres: there may be water lower than the meadow. */
private const val MIST_SINKS = 0.4f

/** The parts of the way from the small garden to the true one in which the sky appears. The land has its own: core Mist.kt. */
private val SKY_COMES = 0.0..0.38
private val LIGHTS_COME = 0.45..0.75

/**
 * The garden of the table at its true size, one metre for one metre. The player stands at the origin of
 * the stage, on the floor. The garden grows around them until it has that size. Then it only moves when they would
 * walk through something in it, or fly: see [walk].
 */
class InsideScene(garden: Garden, val place: Place, val spot: Spot, private val models: Models) {
    /** The garden as it stands, or as it stood before the thing in hand was taken. */
    var garden = garden
        private set

    /** The stage itself: the player's feet at the origin, what they first see towards -z. */
    val root = Entity()

    /** Everything with a place in the garden, in garden metres. */
    val land = Entity()
    val sky = SkyDome()

    /** What there is to read and to press. It comes when the garden has come to rest. */
    val pages = Entity()

    /** The page with the hour. It stays when the player sits in a bed, and the others go. */
    private val desk = Entity()

    /** The words of the tour, which stay in the place of a bed too. */
    private val words = Entity()

    /** Where the player is: at [spot], or in the place of the bed [seat]. */
    var view = spot
        private set
    private var seat: String? = null

    /**
     * What stands in the garden, in the measures of the table: things are lifted, lean and bounce here just as they
     * do there, only that all of it is as large as life.
     */
    val table = Entity()
    private class Standing(val entity: Entity) {
        val mover = Mover(entity, LOW_LIFT)

        /** The grass that hangs over the boards of a bed, and what grows at the foot of a shed. The lawn does not go up with them. */
        var tufts: Entity? = null
        var foot: Entity? = null

        fun onGround(on: Boolean) = listOfNotNull(tufts, foot).forEach { it.enabled = on }
        var plants: Plants? = null
        var crown: Entity? = null
        var crops: Entity? = null
    }

    /** One model of a thing, in [slot]. Its [file] is the twin from the table until the one with the fine pictures is here. */
    private class Piece(val name: String, val of: String, val slot: Entity, val dress: (Entity) -> Unit) {
        var file: String? = null
        var shown: Entity? = null
    }

    private val things = mutableMapOf<String, Standing>()

    /** Of all things, also of one that was still being made when this closed. */
    private val pieces = mutableListOf<Piece>()
    private var held: String? = null
    private val brass = matt(BlendingMode.OPAQUE, 0xE0A840, rough = 0.32f, metal = 0.6f).apply { setEmissiveColor(Color4(0.5f, 0.32f, 0.08f, 1f)) }
    private val red = shining(0xE2402C)
    private val marks = Marks(brass, red, brass)

    /** Where a hint wants its thing, without the plants: around the player there is no room for more triangles. */
    private val pale = PaleThing(table, plants = false)

    /** The page with the hour, and the sign of each bed by its id. */
    private var control = 0.0 to 0.0
    private val signs = mutableMapOf<String, Entity>()

    /** Paints the light on the lawn. There once the garden is furnished. */
    var painter: Greenkeeper? = null

    /** What a gardener leaves about, outside the plot: it comes with the meadow. */
    private val outside = Entity()

    /** The country around the plot, part by part. Next to a bed and a cupboard it would only be in the way. */
    private var country = listOf<Entity>()

    /** Those of them that are ground, and not what stands on it. */
    private var fields = listOf<Entity>()

    /** A model needs something to stand on. At true size it is under the ground. */
    private val earth = matt(BlendingMode.OPAQUE, 0x4A3526)
    private val block = box(2 * EDGING, SOIL_DEEP, 2 * EDGING, earth).at(0f, -SOIL_DEEP / 2 - 0.04f, 0f)

    /** Whether the garden stands still, at its true size. */
    var atRest = true
        private set

    /** What spreads around the garden until its country is there, from 0 to 1, and how far that had come before the garden grew. */
    private val meadow = MeadowLand(land)
    private var spread = 0.0
    private var spreadBefore = 0.0

    /** Only if the garden has to grow before even the meadow is there. */
    private val mist = MistLand(root)
    private var needsMist = false

    private fun showMeadow() {
        val there = if (country.isEmpty()) 0.0 else seen
        meadow.show(if (needsMist) 0.0 else spread, there)
        mist.show(if (needsMist && there < 1) mistReach(spread) else 0.0, land.position.y - 0.05f * land.scale.y - MIST_SINKS * there.toFloat())
    }

    /** Whether there is a meadow that can spread. */
    val hasMeadow
        get() = meadow.isHere

    /** The meadow spreads while the small garden waits for its country, for so many [seconds] by now. */
    fun waitInMeadow(seconds: Double) {
        spread = meadowWaiting(seconds)
        spreadBefore = spread
        showMeadow()
    }

    private val newcomers = Newcomers()
    private val farewell = Farewell(root)

    /** The light in which the small garden goes, on the way back. */
    fun glow(seconds: Double) = farewell.show(seconds, land.position)

    private val turf = matt(BlendingMode.OPAQUE)

    /** The light of a day, while a thing is in hand. */
    val pools = Pools(land, 1f, OVER_TRUE_GRASS, turf, DUSK_LARGE, GLIMMER)

    private val under = CarriedShadow(land)
    private val window = matt(BlendingMode.OPAQUE, 0x1B2A33, rough = 0.08f)
    private val body = matt(BlendingMode.OPAQUE, 0x1D1A17)
    private val wings = listOf(0xF5F1E4, 0xF08A2C, 0x5C9BE6).map { matt(BlendingMode.OPAQUE, it, rough = 0.7f) }
    private val flight = Entity()
    private val butterflies = ButterflyShape().let { shape -> List(7) { Butterfly(wings[it % wings.size], body, it, guest = it >= 2, shape) } }
    private val petalColours = listOf(0xFFF4F0, 0xF7B9C6, 0xF9D77A).map { matt(BlendingMode.OPAQUE, it, rough = 0.8f) }
    private val petals = Petals(petalColours)
    private var happy = listOf<Vector3>()
    private val animals = Animals(models, TRUE_SIZE)
    private val visitors = Visitors(models, place)
    private val breeze = Breeze(Wind.of(place.land), land)

    /** The happy beds: the robin drops in on them now and then. */
    private var blooming = listOf<Thing>()
    private var robinIs = Now.NOT_HERE
    private var wait = 0f
    private var lamps = -1f

    /** Told when the robin takes off from the grass before the player, and where. */
    var onTakeOff: (Vector3) -> Unit = {}
    private var time = 0f

    /** Where the sun stands, for the sounds: in its true direction, but near enough to be heard. */
    var sunNearby = Vector3.ZERO
        private set

    /** The hour, just above the sun while a hand moves it. In its direction, but not as far away: at the end of [hourArm], which turns with the sun. */
    private val hourSign = Entity().at(0f, 0f, -HOUR_AWAY.toFloat())
    private val hourArm = Entity().at(0f, EYE_HEIGHT.toFloat(), 0f)
    private var hourShown = false

    init {
        hourSign.shown(false)
        hourArm.addChild(hourSign)
        root.addChild(hourArm)
        root.addChild(land)
        root.addChild(pages)
        root.addChild(desk)
        root.addChild(words)
        land.addChild(outside)
        land.addChild(block.shadows(casts = false))
        table.scale = Vector3(1 / SCALE, 1 / SCALE, 1 / SCALE)
        table.addChild(marks.entity)
        // On the table they lie over the blades. The same height here would be that of a shin.
        marks.entity.position = Vector3(0f, -0.08f * SCALE, 0f)
        land.addChild(table)
        petals.entity.scale = Vector3(PETAL_SIZE, PETAL_SIZE, PETAL_SIZE)
        land.addChild(petals.entity)
        // The sky is centred on the player's eyes, so that the sun stands where the simulation says. It has its
        // true size at once, and never moves: something steady to hold on to while the garden grows.
        sky.entity.position = Vec(0.0, EYE_HEIGHT, 0.0).metres()
        sky.entity.quaternion = aboutY(spot.turn.toFloat())
        root.addChild(sky.entity)
        sky.veil.position = sky.entity.position
        root.addChild(sky.veil)
        sky.lightUp(land)
        cloudsOver(garden, place, spot).let { sky.placeClouds(it.turn, it.high, it.bright) }
        flight.scale = Vector3(BUTTERFLY, BUTTERFLY, BUTTERFLY)
        butterflies.forEach { flight.addChild(it.entity) }
        flight.shadows(casts = false, receives = false)
        land.addChild(flight)
        outside.addChild(animals.entity)
        land.addChild(visitors.entity)
        root.addChild(pinchRoom())
        // The table must not drop this house while it is wanted here.
        models.keep(place.house)
        models.keep(place.country)
        models.keep(place.border)
        models.keep(place.visitor)
        stand(spot.standing())
        block.enabled = false
    }

    private fun stand(pose: Pose) {
        val size = pose.scale.toFloat()
        land.position = pose.at.metres()
        land.scale = Vector3(size, size, size)
        // As the table does it: turned about its own vertical, then tipped.
        land.quaternion = aboutY(pose.faced.toFloat()) * aboutX(pose.tip.toFloat()) * aboutY(pose.turn.toFloat())
        sky.fitShadows(size)
    }

    var sunNow = Vec(0.0, 1.0, 0.0)
        private set

    private fun placeSunNearby() {
        val eyes = Vec(view.x, if (seat == null) EYE_HEIGHT else EYES_IN_BED, view.z)
        sunNearby = (eyes + sunNow * if (seat == null) 2.0 else 2 / BED_LARGER).metres()
    }

    val head = HeadWatch()
    private val steps = Walk()

    /** What keeps a player well whose garden moves: see core Comfort.kt. */
    private val level = EyeLevel(head.eyesBetween)
    private val led = Led()
    private val calm = Dimming()
    private val blinkers = Blinkers(root)

    /** Where the head was in this frame: the system is asked once. */
    private var headNow: Head? = null

    /** Whether the garden is on its way between small and large now. */
    private var growing = false
    private var size = 0.0

    /** How far the garden has gone along with the player over the floor, and how far it had before they took a bed's place. */
    private var gone = Vec(0.0, 0.0, 0.0)
    private var goneBefore: Vec? = null
    private var solids = listOf<Solid>()
    private var solidsOf: List<Any?> = listOf()

    /**
     * Nobody walks through a wall or a tree, sinks into the ground or flies. A headset cannot hold its player, so the
     * garden goes along as far as they would get into something, and it looks as if they had stopped. As long as they
     * walk where a person can, it stands still.
     */
    private fun walk(seconds: Float) {
        val now = head.now
        headNow = now
        val before = root.position
        now?.let { follow(it, seconds) }
        // Before that it is a seed that finds the player's height.
        val moved = if (atRest) (root.position - before).length() / seconds.coerceAtLeast(0.001f) else 0f
        val grows = if (growing && size > 0) abs(ln(land.scale.x / size)) / seconds.coerceAtLeast(0.001f) else 0.0
        size = land.scale.x.toDouble()
        blinkers.show(calm.tick(moved.toDouble(), grows, seconds.toDouble()), now?.let(::inRoot))
    }

    private fun follow(now: Head, seconds: Float) {
        val eyes = now.at
        // Decided once, while the garden is no larger than a seed: who sits then is raised to the eyes of who stands.
        // For the last scene that is before the land can be seen at all.
        if (!level.known) level.begin(eyes.y, mayRise = !growing && (!atRest || !land.selfEnabled))
        if (firstHead == null) firstHead = inRoot(now)
        eyesNow = inRoot(now)
        if (atRest && !indoors) {
            val larger = if (seat == null) 1.0 else BED_LARGER
            feelSolids()
            val here = Vec(view.x, 0.0, view.z)
            val wish = view.toGarden(Vec(eyes.x - gone.x, 0.0, eyes.z - gone.z) * (1 / larger)) + here
            val real = steps.follow(wish, solids, led.step(steps.standsIn(solids), seconds.toDouble()) / larger, seconds.toDouble())
            gone += view.around(wish - real + here) * larger
            // While something is in the hand, nothing else moves.
            val walks = pageWalks
            if (held == null && walks != null && walks.tick(inRoot(now), seconds.toDouble(), ::hidesNothing, ::hasRoom)) showDesk()
        }
        val next = Vec(gone.x, level.lift(eyes.y), gone.z).metres()
        if ((next - root.position).length() > 5e-4f) root.position = next
    }

    /** What stops the player now. The bed whose place they have does not: it would push them out of it. */
    private fun feelSolids() {
        val these = listOf(garden, around, held, seat)
        if (these == solidsOf) return
        solidsOf = these
        solids = garden.solids(around, setOf(held, seat), if (seat == null) 1.0 else BED_LARGER)
        if (spot == BEFORE_HIS_WALL) solids += HIS_THINGS_STAND.map { it.solid }
    }

    /** As the garden's own stage has it, which has gone along with the player. */
    private fun inRoot(now: Head) = now.copy(at = now.at - Vec(gone.x, level.lift(now.at.y), gone.z))

    /** Whether a page can be read at this place on the stage, or stands in a wall. */
    private fun hasRoom(at: Vec): Boolean {
        val there = view.toGarden(Vec(at.x, 0.0, at.z) * (if (seat == null) 1.0 else 1 / BED_LARGER)) + Vec(view.x, 0.0, view.z)
        return solids.none { it.out(there.x, there.z) != null }
    }

    /** Where the player's eyes are now, around their own place. None if the system does not tell. */
    val eyes get() = head.now?.takeIf { it.isTrue() }?.let { inRoot(it).at }

    /** Where the player's head is on the stage. Until the system tells: where it is on arrival. */
    private var eyesNow = Head(Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD), 0.0)

    /** The player's eyes in the garden, one metre being one metre, and the way they look. No eyes where they have no body: in the place of a bed, or on a seat. */
    fun eyesInGarden(): Pair<Vec?, Vec> {
        val at = eyesNow.at
        val eyes = view.toGarden(Vec(at.x, 0.0, at.z)) + Vec(view.x, at.y, view.z)
        return eyes.takeIf { seat == null && !indoors } to view.toGarden(eyesNow.toStage(Vec(0.0, 0.0, -1.0)))
    }

    /** Places on the stage, as in what the system tells of a hand, in the garden. None while nobody knows where the head is. */
    fun inGarden(places: List<Vec>): List<Vec>? {
        val high = level.lift((headNow ?: return null).at.y)
        return places.map { view.toGarden(Vec(it.x - gone.x, 0.0, it.z - gone.z)) + Vec(view.x, it.y - high, view.z) }
    }

    /** The head of a player who has a shadow in the garden now. */
    val headInGarden get() = headNow?.takeIf { atRest && seat == null && !indoors && sunNow.y > 0 }

    /** Hangs a small page upright before the player, where it hides no bed, no sign and not the strip. Says where, or null if there is no such place. */
    fun showUpright(panel: Entity): Vec? {
        val from = view.toGarden(Vec(eyesNow.at.x, 0.0, eyesNow.at.z))
        val at = garden.askingPlace(view.copy(x = view.x + from.x, z = view.z + from.z), eyesNow, signsAim.values, onStrip(0.0 to 0.0), ::hasRoom) ?: return null
        panel.face(at.metres(), 1f)
        panel.lookAt(at.metres(), eyesNow.at)
        return at
    }

    /** Whether the player looks more or less where a page hangs [at] a place on the stage, however high. */
    fun facesTo(at: Vec) = abs(eyesNow.lookAt(at).side) < FACES

    /** Whether the page would leave every bed and every sign in sight at this place on the stage. */
    private fun hidesNothing(at: Vec): Boolean {
        val eyes = eyesNow.at
        if (seat == null && !indoors && signsAim.values.any { pageHidesSign(at - eyes, it - eyes) }) return false
        val from = view.toGarden(Vec(eyes.x, 0.0, eyes.z) * (if (seat == null) 1.0 else 1 / BED_LARGER))
        val here = view.copy(x = view.x + from.x, z = view.z + from.z)
        return !garden.pageHidesBed(here, if (seat == null) EYE_HEIGHT else EYES_IN_BED, at - eyes, but = seat)
    }

    /** The page with the hour comes along with a player who walks. */
    private var pageWalks: PageWalks? = null

    private fun showDesk() {
        val walks = pageWalks ?: return
        desk.position = walks.feet.metres()
        desk.quaternion = aboutY(walks.turn.toFloat())
    }

    /** Where the head was when the garden came, and how far the player has walked since, on their way back. */
    private var firstHead: Head? = null
    private var walked: Walked? = null

    private fun Pose.walked(part: Double) = walked?.along(this, part) ?: this

    /** Whoever takes the place of a bed is right in it, wherever they had walked, and finds their own place again after it. */
    private fun takePlace(ofBed: Boolean) {
        steps.forget()
        if (ofBed && goneBefore == null) {
            goneBefore = gone
            head.now?.at?.let { gone = Vec(it.x, 0.0, it.z) }
        } else if (!ofBed) {
            goneBefore?.let { gone = it }
            goneBefore = null
        }
    }

    private var way: Growing? = null

    /**
     * Leaves its true size, for a way that begins or, if it goes [back], ends at a table turned by [tableTurn]. The
     * system opens that table before the player, wherever they have walked, so the small garden goes there too.
     */
    fun depart(tableTurn: Float, back: Boolean = false) {
        atRest = false
        pages.shown(false)
        showHour(false)
        // Whoever leaves has stood up before. If not, the way back begins in their own place all the same.
        if (seat != null) sitIn(null)
        if (back) walked = Walked.between(firstHead, head.now?.let(::inRoot))
        desk.shown(false)
        words.shown(false)
        showPath(false)
        way = Growing(garden, spot, tableTurn.toDouble())
        spreadBefore = 0.0
        needsMist = false
    }

    /** Small, in the player's room: [part] goes from 0, as it is on the table, to 1, upright. */
    fun straighten(part: Double) {
        stand((way?.straighten(part) ?: return).walked(1.0))
    }

    /** The same for the way in, while the table may still be there: the garden rises from it, and is small at first. */
    fun rise(part: Double) {
        val pose = way?.straighten(part) ?: return
        stand(pose.copy(scale = pose.scale * fromSeed(part)))
        // The first grass comes up at its feet before it stands: there is no moment in which nothing moves.
        spread = firstGrass(part)
        spreadBefore = spread
        showMeadow()
    }

    private var dwindled = 1.0

    /** The small garden waits for the table that takes its place, for so many [seconds] by now. */
    fun dwindle(seconds: Double) {
        val pose = (way?.straighten(0.0) ?: return).walked(1.0)
        dwindled = sizeAfterWaiting(seconds)
        stand(pose.copy(scale = pose.scale * dwindled))
    }

    /** The end of the way back, while the table comes: [part] goes from 0, as small as it is by now, to 1, gone, and [solid] back to 0. */
    fun vanish(part: Double, solid: Float) {
        val pose = (way?.straighten(0.0) ?: return).walked(1.0)
        if (!land.selfEnabled) return
        if (part >= 1) {
            land.enabled = false
            return
        }
        land.solid(solid)
        stand(pose.copy(scale = pose.scale * toMeeting(dwindled, part)))
    }

    /** [part] goes from 0, small, to 1, all around the player. */
    fun grow(part: Double) {
        // Only once it is small: a whole country that slides or turns makes one dizzy.
        growing = part > 0 && part < 1
        stand((way?.grow(part) ?: return).walked(1 - part / WALKS_BELOW))
        block.enabled = part < 0.9
        sky.appear(part.within(SKY_COMES), part.within(LIGHTS_COME))
        if (part > 0 && !meadow.isHere && country.isEmpty()) needsMist = true
        showCountry(landComes(part))
        spread = meadowSpread(spreadBefore, part)
        showMeadow()
    }

    /** From now on the garden stands still, and can be used. */
    fun arrive() {
        if (way != null) grow(1.0)
        way = null
        growing = false
        awaited = false
        Visit.onTheWay = false
        atRest = true
        // What was made while the garden was small is still felt as small, although it is drawn at true size.
        feelAgain()
        pages.shown(true)
        desk.shown(true)
        words.shown(true)
        showPath(true)
    }

    private fun feelAgain() {
        unfelt.clear()
        unfelt += things.keys
    }

    /** What cannot be pinched as large as it is by now. One of them in each frame: each takes the main thread a moment. */
    private val unfelt = ArrayDeque<String>()

    private fun feelNext() {
        val id = unfelt.removeFirstOrNull() ?: return
        garden.things.firstOrNull { it.id == id }?.let { things[id]?.entity?.canBePinched(it) }
    }

    /**
     * Puts the garden around somebody who sits in the place of [bed], three times larger, or with null around the
     * player's own place again. All at once: the sky must be closed.
     */
    fun sitIn(bed: Thing?) {
        val day = ready ?: return
        if (closed || !atRest && bed != null) return
        things[seat]?.crops?.enabled = true
        indoors = false
        inChair = false
        takePlace(bed != null)
        seat = bed?.id
        // The player would stand in their own leaves.
        things[seat]?.crops?.enabled = false
        view = if (bed == null) spot else garden.placeOf(bed, day)
        stand(if (bed == null) spot.standing() else view.inBed())
        // As high as the rules have them, or the sun would show over the eaves while the bed has none.
        val taller = if (bed == null) 1f else place.style.tallerFromBed.toFloat()
        things.forEach { (id, it) -> if (garden[id].kind == Kind.HOUSE) it.entity.scale = Vector3(SCALE, SCALE * taller, SCALE) }
        words.position = (if (bed == null) Vec(0.0, 0.0, 0.0) else WORDS_IN_BED).metres()
        val nearer = if (bed == null) 1f else WORDS_NEARER.toFloat()
        words.scale = Vector3(nearer, nearer, nearer)
        // Where it was on arrival. If that is too far away from the player's own place, it comes to them there.
        feelSolids()
        head.now?.let { eyesNow = inRoot(it) }
        pageWalks?.putBack(::hidesNothing, Head(Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD), 0.0).takeIf { bed == null }, ::hasRoom)
        showDesk()
        sky.entity.quaternion = aboutY(view.turn.toFloat())
        feelAgain()
        showHappy(happyIds)
        placeSunNearby()
    }

    /** Whether the player sits in the house, where nothing of the garden is in their way. For the last scene only. */
    private var indoors = false

    /** Whether that is the chair in the garden: the page with the hour and the path of the sun belong to it. */
    private var inChair = false

    /** Puts the garden around somebody who sits in the house and looks out as in [from], or stands there and only looks. [sitIn] with null brings them back. */
    fun sitIndoors(from: Spot, pose: Pose) {
        if (closed) return
        takePlace(true)
        indoors = true
        inChair = false
        view = from
        stand(pose)
        sky.entity.quaternion = aboutY(from.turn.toFloat())
        placeSunNearby()
    }

    /** Puts it around somebody who sits in the chair and looks out as in [from], with the page with the hour before them. */
    fun sitOnChair(from: Spot) {
        sitIndoors(from, from.sitting())
        inChair = true
        head.now?.let { eyesNow = inRoot(it) }
        pageWalks?.putBack(::hidesNothing, Head(Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD), 0.0), ::hasRoom)
        showDesk()
    }

    fun showHouse(on: Boolean) = things.forEach { (id, it) -> if (garden[id].kind == Kind.HOUSE) it.entity.enabled = on }

    /** Takes away what grows in the bed [id]. */
    fun clear(id: String) {
        things[id]?.crops?.enabled = false
    }

    /** Nothing to read, and no path of the sun, for as long as the sky is closed. In a bed only the page with the hour comes back. */
    fun showPages(on: Boolean) {
        if (closed || !atRest) return
        pages.shown(on && seat == null && !indoors)
        desk.shown(on && (!indoors || inChair))
        words.shown(on)
        showPath(on && (!indoors || inChair))
    }

    /** How much of the country has come out of the ground, and how much of it there would be if it was here in time. */
    private var seen = 1.0
    private var countryAim = 1.0

    /** One more part of the country, which has come as far as the rest of it. */
    private fun join(part: Entity) {
        country += part
        if (seen < 1) part.rises()
    }

    /** Land that comes when the player is there already does not pop up either: it grows around them, more slowly, once the headset knows it. */
    private var late = 1.0
    private var lateWaits = false

    /** Nothing of it is ever see-through: all grows out of the ground where it stands. A few dozen parts, and only while they move. */
    private fun showCountry(comes: Double) {
        countryAim = comes
        val next = comes * late
        if (next == seen) return
        val before = seen
        seen = next
        for (it in country) it.rises(before)
        outside.rises(before)
    }

    /** Only what has changed since so much was seen [before], if that is known. */
    private fun Entity.rises(before: Double? = null) = riseFromGround(seen, ground = this in fields, before)

    /** What only makes sense on a stage: the light all around. */
    fun enter(content: SpatialViewContent) {
        content.addEntity(root)
        entered = true
        head.follow()
        sky.fillShadows()
    }

    fun carryHour(panel: Entity) {
        hourSign.addChild(panel)
    }

    fun showHour(on: Boolean) {
        hourShown = on
        if (on) placeHour(sunNow)
        hourSign.shown(on, HOUR_SIZE)
    }

    private fun placeHour(direction: Vec) {
        val sun = spot.around(direction + Vec(spot.x, 0.0, spot.z))
        val up = (asin(sun.y.coerceIn(-1.0, 1.0)) + HOUR_ABOVE).coerceAtMost(1.45)
        val side = atan2(sun.x, -sun.z)
        // Its face to the player.
        hourArm.quaternion = aboutY(-Math.toDegrees(side).toFloat()) * aboutX(Math.toDegrees(up).toFloat())
    }

    /**
     * The garden itself, which is all that is seen as long as it is small. Everything waits for the render thread now
     * and then, so there is a breath between two things: the table is still on show.
     */
    suspend fun build() {
        land.addChild(ModelEntity(kept("ground") { groundMesh() }, turf).shadows(casts = false))
        for (thing in garden.things) {
            val standing = make(thing)
            standing.mover.jumpTo(thing)
            things[thing.id] = standing
            table.addChild(standing.entity)
            breathe()
        }
        breeze.place(garden.things)
    }

    var entered = false
        private set

    /** Whether the player is on the way in. What they cannot see yet and what takes long waits until they are there. */
    var awaited = false

    /** Whether all that is only seen at true size is there: see [bringLand]. */
    var landed = false

    /** The clouds and the soft light of the sky, once their pictures are there. */
    fun showSky() {
        if (closed) return
        sky.showClouds(softly = entered)
        if (entered) sky.fillShadows()
    }

    /** Nothing new comes into a world that grows: it would stumble before the player's eyes. */
    private suspend fun whileItRests() {
        while (growing && !closed) delay(50)
    }

    /** The meadow that spreads around the small garden, as soon as its model is loaded: it is what the garden waits in. */
    suspend fun addMeadow() {
        if (closed || atRest && entered || !models.has(listOf(MEADOW))) return
        val field = models.find(MEADOW) ?: return
        // Once the garden grows it is too late for that: it would pop up.
        meadow.lay(field) { !closed && !growing }
        field.destroy(true)
        if (!closed) showMeadow()
    }

    /** The field, the country and the border, whose models are loaded by now. They grow out of the ground together. */
    suspend fun addCountry() {
        whileItRests()
        if (closed) return
        // Each copy takes the main thread a moment. The grass that spreads meanwhile goes on after each.
        val field = models.make(MEADOW)
        breathe()
        val around = listOf(field, models.make(place.country))
        if (closed) return around.forEach { it.destroy(true) }
        for (it in around) {
            it.shadows(casts = false)
            // The wall is in both, so they turn together.
            if (place.land.turned(place.latitude)) it.quaternion = aboutY(180f)
            // Far things need no shadows, and must not cost any.
            FAR_AWAY.forEach { far -> it.findEntity(far)?.shadows(casts = false, receives = false) }
            it.enabled = false
            land.addChild(it)
        }
        hidePieces(around[0])
        country = COUNTRY.mapNotNull { name -> around.firstNotNullOfOrNull { it.part(name) } }
        fields = country.filter { it.getName() in FIELDS }
        breathe()
        if (closed) return
        plantBorder()
        if (closed) return
        around.forEach { it.enabled = true }
        // The garden has not waited for it. It comes softly then, out of the ground around the player.
        // Behind a closed sky, or in a garden that is not shown yet, nobody sees it come: then it is simply there.
        val behind = entered && (atRest || countryAim > 0) && land.selfEnabled && !sky.closed
        if (behind) late = 0.0
        // As it comes from the file, all of it is seen. Now it is as far as the rest.
        seen = 1.0
        showCountry(countryAim)
        if (!behind || indoors) return
        lateWaits = true
        try {
            whileItRests()
            // Here nobody can wait for a frame: so long two of them take.
            meetLand(late = true) { delay(TWO_FRAMES) }
        } finally {
            lateWaits = false
        }
    }

    /**
     * The headset is held up when it draws something for the first time, and without this all of the country would be drawn
     * for the first time in one frame, while it grows. So each part is there for two frames before that: tiny,
     * and inside the soil under the small garden, where nobody can see it. For who [enter]ed, before the garden grows.
     */
    suspend fun meetLand(late: Boolean = false, twoFrames: suspend () -> Unit = { repeat(2) { withFrameNanos {} } }) {
        val parts = country.filter { it.getName() in COUNTRY || it === borderPlants }
        for (part in parts) {
            if (closed || growing || atRest && !late || seen > 0 || !part.valid) return
            part.position = Vector3(0f, -SOIL_DEEP / 2 - 0.04f, 0f)
            part.scale = Vector3(IN_SOIL, IN_SOIL, IN_SOIL)
            part.enabled = true
            val start = SystemClock.elapsedRealtime()
            try {
                twoFrames()
            } finally {
                // It comes out of the ground from there as if nothing had been: [riseFromGround] puts it into its place.
                if (part.valid && seen == 0.0) part.enabled = false
            }
            Visit.steps.done("the headset knows ${part.getName()}, ${SystemClock.elapsedRealtime() - start} ms for two frames")
        }
    }

    private var borderPlants: Entity? = null

    /** The lawn blade by blade. */
    suspend fun addLawn(lawn: List<Blades>) {
        for (it in lawn) {
            whileItRests()
            if (closed) return
            val blades = ModelEntity(it.mesh().mine(), turf).apply { shadows(casts = false) }
            val lane = breeze.put(blades, GRASS_LEANS, it.at)
            if (!it.beyond) land.addChild(lane)
            // The wind has the height of a lane in its hands, so this is one more thing around it.
            if (it.beyond) join(Entity().apply { land.addChild(this); addChild(lane) })
            if (atRest && entered) newcomers.growUp(blades)
            breathe()
        }
    }

    /** What grows along the edges, and at the feet of things. */
    private suspend fun plantBorder() {
        // Nothing is waited for here: the country is half made.
        val plants = (if (models.has(listOf(place.border))) models.find(place.border) else null) ?: return
        val turned = place.land.turned(place.latitude)
        val greenery = Greenery(plants, breeze, turned)
        breathe()
        // The flowers at his wall would hide the feet of whoever is on it.
        val feet = if (spot == BEFORE_HIS_WALL) emptyList() else garden.things.mapNotNull { thing -> greenery.footOf(thing.kind)?.let { thing.id to it } }
        breathe()
        if (closed) return (feet.map { it.second } + plants).forEach { it.destroy(true) }
        // All of it in one frame: none of it stands about alone.
        land.addChild(plants)
        country += plants
        borderPlants = plants
        for ((id, foot) in feet) {
            things[id]?.let {
                it.entity.addChild(foot)
                it.foot = foot
            }
            country += foot
        }
    }

    /**
     * Fine pictures for whatever came in from the table with its small ones, one after the other and only while the
     * player is [calm]. Nobody sees the change, but the wall they walk up to gets its stones.
     */
    suspend fun sharpen(calm: () -> Boolean) {
        // The table goes just now, and gives back what it had.
        withTimeoutOrNull(MEMORY_COMES) { while (Memory.short) delay(500) }
        for (piece in pieces.toList()) {
            val twin = piece.file?.takeIf { it.isTwin } ?: continue
            models.fetch(listOf(piece.name))
            while (!closed && !calm()) delay(200)
            if (closed) return
            if (!models.has(listOf(piece.name))) continue
            val old = piece.shown
            put(piece)
            try {
                // Both for a moment, rather than none.
                withTimeoutOrNull(500) { repeat(2) { withFrameNanos {} } }
            } finally {
                if (old?.valid == true) old.destroy(true)
                models.release(twin)
                models.forget(twin)
            }
        }
    }

    /** The best model there is: whatever stands on the table is here at once, if only with small pictures. */
    private suspend fun put(piece: Piece) {
        val file = models.onTable(piece.name)
        val model = models.make(file)
        if (closed) return model.destroy(true).let {}
        piece.dress(model)
        piece.slot.addChild(model.shadowsOf(piece.name))
        if (file.isTwin) models.keep(file)
        piece.file = file
        piece.shown = model
    }

    /** The day the garden was made ready for, once everything but the guests is there. */
    var ready: Sun? = null

    /** Where the props go and the hedgehog walks, until [decorate] has put them there. */
    var guests: Pair<List<PropAt>, Pair<Vec, Vec>?>? = null
        set(value) {
            field = value
            if (value != null) around = value.first
        }

    /** Where the props are or will be: no sign may stand behind one. */
    var around = listOf<PropAt>()
        private set

    /**
     * What a gardener leaves about, and the animals. If they are not loaded yet, all this comes when the garden is
     * already on show. Whatever cannot be loaded is left out.
     */
    suspend fun decorate() {
        val (props, walk) = guests ?: return
        guests = null
        walk?.let { (from, to) -> animals.walkAlong(from + PATH, to + PATH) }
        props.firstOrNull { it.prop == Prop.BENCH }?.let { bench ->
            // On the cushion. It turns with the bench.
            val at = Stand(0.0, bench.turn).toRoom(Vec(-0.36, 0.53, 0.02))
            cushion = Vec(bench.x, 0.0, bench.z) + PATH + at
            catTurn = bench.turn.toFloat() + 15f
            animals.cat.sleepAt(cushion, catTurn)
        }
        // Nobody is seen before all of them are there.
        animals.entity.enabled = false
        animals.load(::breathe)
        if (closed) return
        animals.entity.enabled = true
        val late = atRest && entered
        if (late) newcomers.fadeIn(animals.entity)
        for (at in props) {
            breathe()
            if (closed) return
            val model = models.find(at.prop.model) ?: continue
            if (closed) return model.destroy(true).let {}
            model.part("glass")?.paint(window)
            model.position = (Vec(at.x, 0.0, at.z) + PATH).metres()
            model.quaternion = aboutY(at.turn.toFloat())
            outside.addChild(model.shadowsOf(at.prop.model))
            if (late) newcomers.fadeIn(model)
            this.props += at to model
        }
        if (closed) return
        // Things may have been moved while these were loading.
        clearProps()
    }

    /** Who comes by, the last of all to be loaded. */
    suspend fun invite() = visitors.load()

    /** Every date of this garden. A bench that gives way on one of them would come and go when the date is turned. */
    var dates = listOf<Sun>()

    private val props = mutableListOf<Pair<PropAt, Entity>>()
    private var cushion = Vec(0.0, 0.0, 0.0)
    private var catTurn = 0f

    /** Things were moved: a pergola that would now shade a bed gives way, since the rules do not know about it. */
    private fun clearProps() {
        val sun = ready ?: return
        val away = garden.spoiledBy(props.map { it.first }, sun, *dates.toTypedArray())
        for ((at, model) in props) {
            val here = at !in away
            if (model.selfEnabled == here) continue
            model.enabled = here
            // Whoever sleeps on the bench goes on sleeping, in the grass.
            if (at.prop == Prop.BENCH) animals.cat.sleepAt(if (here) cushion else Vec(cushion.x, 0.0, cushion.z), catTurn)
        }
    }

    /** Best is a perch at the height of the eyes, ahead of the player. The top of a tree is hidden by its own leaves. */
    private fun perch(): Vector3 {
        val best =
            garden.things
                .filter { it.kind != Kind.BED && it.id != held }
                .maxByOrNull {
                    val away = hypot(it.x - spot.x, it.z - spot.z).coerceAtLeast(0.1)
                    val ahead = ((it.x - spot.x) * spot.lookX + (it.z - spot.z) * spot.lookZ) / away
                    ahead * 1.5 + if (it.kind == Kind.FENCE || it.kind == Kind.SHED) 1.0 else if (it.kind == Kind.HOUSE) 0.5 else 0.0
                }
        // A garden without anything tall: on the bricks at its end.
        return best?.let { Vec(it.x, 0.0, it.z).metres() + it.perch(place) }
            ?: Vec(spot.lookX * (PLOT / 2), 0.05, spot.lookZ * (PLOT / 2)).metres()
    }

    /** Where the robin waits: on the grass before the player, a little to the left, where no leaves hide it. */
    private val greeting: Vector3? by lazy {
        listOf(-32.0, -44.0, -20.0, 30.0, 44.0)
            .map { Stand(0.0, -it).toRoom(Vec(spot.lookX, 0.0, spot.lookZ)) * 1.25 + Vec(spot.x, 0.02, spot.z) }
            .firstOrNull { at -> garden.things.all { it.distance(at.x, at.z) > 0.2 } }
            ?.metres()
    }

    /** It sits in the grass when the player opens their eyes, and flies off. Later it comes back for worms. */
    private fun leadRobin(seconds: Float) {
        val robin = animals.robin ?: return
        val at = greeting
        when (robinIs) {
            Now.NOT_HERE -> {
                robin.home = perch()
                if (!atRest && at != null) {
                    robin.sitAt(at, facing(spot.x - at.x, spot.z - at.z).toFloat())
                    robinIs = Now.WAITING
                } else {
                    // Too late for that: nothing may pop up before the player's eyes, so it comes flying.
                    robin.comeFrom(Vec(spot.x + spot.lookX * 30, 12.0, spot.z + spot.lookZ * 30).metres())
                    robinIs = Now.AT_HOME
                }
            }
            Now.WAITING -> {
                if (atRest) wait += seconds
                if (wait > 1.3f) {
                    at?.let(onTakeOff)
                    robin.goHome()
                    robinIs = Now.AT_HOME
                    wait = 0f
                }
            }
            Now.AT_HOME -> {
                wait += seconds
                if (wait > 26f && blooming.isNotEmpty()) {
                    wait = 0f
                    robin.visit(blooming.random().corner(Vec(spot.x, 0.0, spot.z)), 7f)
                }
            }
        }
    }

    private enum class Now { NOT_HERE, WAITING, AT_HOME }

    private suspend fun make(thing: Thing): Standing {
        val holder = Entity()
        val standing = Standing(holder)
        suspend fun add(name: String, slot: Entity = holder, dress: (Entity) -> Unit = {}) {
            val piece = Piece(name, thing.id, slot, dress)
            pieces += piece
            put(piece)
        }
        when (thing.kind) {
            Kind.HOUSE ->
                add(place.house) {
                    it.part("glass")?.paint(window)
                    // What climbs up the wall would hide who is on it.
                    if (spot == BEFORE_HIS_WALL) it.part("vine")?.enabled = false
                }
            Kind.BED -> {
                add("bed") {
                    standing.tufts = it.part("tufts")
                    if (held == thing.id) standing.tufts?.enabled = false
                }
                // One more entity in between, so that growing does not undo the scale of the model.
                val looks = thing.crop!!.looks.associateWith { look -> Entity().also { add(thing.crop!!.modelOf(look), it) } }
                val crops = Entity().also(holder::addChild)
                val inner = Entity().also(crops::addChild)
                looks.values.forEach(inner::addChild)
                breeze.carry(thing.id, crops, inner, thing.crop!!.leans, SOIL_OF_BED) { garden.things.firstOrNull { it.id == thing.id } }
                standing.crops = crops
                standing.plants = Plants(looks, SOIL_OF_BED.toFloat())
            }
            Kind.TREE -> add("tree") { standing.crown = it.findEntity("leaves") }
            else -> add(thing.kind.name.lowercase())
        }
        // Back to garden metres.
        holder.scale = Vector3(SCALE, SCALE, SCALE)
        holder.canBePinched(thing)
        // No glow under the player's look, as on the table: so close it turns the whole bed pale.
        return standing
    }

    /** What of the garden [entity] stands for, if it can be moved. */
    fun movableAt(entity: Entity): Thing? {
        val id = things.entries.firstOrNull { it.value.entity.id == entity.id }?.key ?: return null
        return garden.things.firstOrNull { it.id == id }?.takeIf { it.movable }
    }

    /** What [entity] stands for, if it cannot be moved. */
    private fun fixedAt(entity: Entity) = garden.things.firstOrNull { !it.movable && things[it.id]?.entity?.id == entity.id }

    /** Whoever taps on what stands fast, or is [guarded], sees that it was meant. Tells what it is, if it is such a thing. */
    fun nod(entity: Entity, guarded: Thing? = null): Thing? = (guarded ?: fixedAt(entity))?.also { things[it.id]?.mover?.nod(it.nods(NODS)) }

    /** The bed that [entity] stands for, if it is one. */
    fun bedAt(entity: Entity): Thing? = garden.beds.firstOrNull { things[it.id]?.entity?.id == entity.id }

    /** Shows the garden as the game has it now. */
    fun place(garden: Garden) {
        if (garden == this.garden) return
        this.garden = garden
        garden.things.forEach { things[it.id]?.mover?.goTo(it) }
        breeze.place(garden.things)
        if (held == null) settle()
    }

    /** All that waits until the hand is empty again. */
    private fun settle() {
        placeSigns()
        clearProps()
        showHappy(happyIds)
        showFares(fares)
        animals.robin?.home = perch()
        if (!atRest || seat != null) return
        feelSolids()
        pageWalks?.makeWay(eyesNow, ::hasRoom, ::hidesNothing)
    }

    /** The hand has [thing]. It hangs over the garden until [letGo]. */
    fun lift(thing: Thing) {
        held = thing.id
        animals.robin?.let {
            it.goHome()
            it.home = perch()
        }
        things[thing.id]?.mover?.hold()
        things[thing.id]?.onGround(false)
        marks.show(thing, null)
        under.under(thing)
        followSign(thing)
    }

    /** The hand is at ([x], [z]) and wants [landing]. The game has the thing [standing] there, or where it last fitted. */
    fun carry(x: Double, z: Double, landing: Landing, standing: Thing) {
        val thing = landing.thing
        marks.show(standing, thing.takeIf { !landing.free })
        faceMarks(thing)
        // It never hangs before the player's eyes, or they would be inside it.
        if (!thing.leavesRoom(spot)) return
        val roomX = PLOT / 2 - thing.halfX
        val roomZ = PLOT / 2 - thing.halfZ
        val at = thing.copy(x = x.coerceIn(-roomX, roomX), z = z.coerceIn(-roomZ, roomZ))
        things[thing.id]?.mover?.follow(at.x, at.z)
        followSign(at)
    }

    fun letGo() {
        marks.hide()
        carried = null
        under.hide()
        val id = held ?: return
        held = null
        things[id]?.onGround(true)
        garden.things.firstOrNull { it.id == id }?.let { things[id]?.mover?.letGo(it) }
        settle()
    }

    /** The thing turns, or shakes its head when there is no room for [landing]. */
    fun showTurnOf(id: String, landing: Landing) {
        val mover = things[id]?.mover ?: return
        if (landing.free) {
            mover.hop()
        } else {
            mover.shake()
            faceMarks(landing.thing)
            marks.refuseFor(0.9f, landing.thing)
        }
    }

    /** Shows where a hint wants [thing], or with null no longer. It waits until the player has arrived. */
    suspend fun showHint(thing: Thing?) {
        marks.hint(null)
        while (thing != null && !atRest) delay(200)
        marks.hint(thing)
        pale.show(thing)
    }

    private fun faceMarks(thing: Thing) = marks.face(aboutY(facing(spot.x - thing.x, spot.z - thing.z).toFloat()))

    /** From where the signs are read, around the player's own place, where each is and where it belongs. */
    private var reader = Vec(0.0, EYE_HEIGHT, 0.0)
    private val signsAt = mutableMapOf<String, Vec>()
    private val signsAim = mutableMapOf<String, Vec>()

    /** The bed in hand, where the hand has it. */
    private var carried: Thing? = null

    /**
     * The sign of a bed in hand goes with it, and never out of the player's sight. The others glide to their places, and
     * turn to a player who walks: from behind, their words would be mirrored.
     */
    private fun moveSigns(seconds: Float) {
        carried?.let { signsAim[it.id] = spot.signInHand(it, eyesNow) }
        val eyes = eyesNow.at
        val walked = hypot(eyes.x - reader.x, eyes.z - reader.z) >= 0.03
        if (walked) reader = Vec(eyes.x, EYE_HEIGHT, eyes.z)
        val pull = (1 - exp(-seconds * 10f)).toDouble()
        for ((id, aim) in signsAim) {
            val at = signsAt[id] ?: continue
            val left = aim - at
            val moves = left dot left > 0.0
            if (!moves && !walked) continue
            signsAt[id] = if ((left dot left) < 1e-6) aim else at + left * pull
            signs[id]?.hang(signsAt.getValue(id))
        }
    }

    fun carrySign(id: String, panel: Entity) {
        signs[id] = panel
        pages.addChild(panel)
        placeSigns()
    }

    private fun placeSigns() {
        val places = garden.signPlaces(spot, control, around)
        for ((id, at) in places) {
            signsAim[id] = at
            val sign = signs[id]
            if (sign == null || id in signsAt) continue
            signsAt[id] = at
            sign.hang(at)
        }
    }

    /** The hours of a bed in hand are what the player wants to see now. */
    private fun followSign(bed: Thing) {
        carried = bed.takeIf { it.crop != null }
    }

    /** Further signs are larger, to be read from here. */
    private fun Entity.hang(at: Vec) {
        face(at.metres(), (0.85 * hypot(at.x, at.z)).coerceIn(1.2, 6.5).toFloat())
        // Right under a sign there is no side to turn it to.
        if (hypot(at.x - reader.x, at.z - reader.z) > 0.4) lookAt(at.metres(), reader)
    }

    /** Where the names of those hang that take the light of a bed, around the player's feet, while the sun stands at [light]. */
    fun namePlaces(garden: Garden, thieves: List<String>, light: Vec) =
        garden.namePlaces(spot, control, garden.signPlaces(spot, control, around).values, thieves, light)

    /** The page with the hour stays within reach, as high as the waist. It comes before the signs. */
    fun carryControl(panel: Entity) {
        control = garden.controlLook(spot)
        panel.face(controlAt(control).metres(), CONTROL_LARGER.toFloat(), HEAD_AHEAD.toFloat())
        desk.addChild(panel)
        pageWalks = PageWalks(controlAt(control))
    }

    /** The words of the tour: low before the player and below the beds, with a level line. After the page with the hour. */
    fun carryCaption(panel: Entity) {
        val at = wordsPlace(control)
        panel.face(at.metres(), (WORDS_WIDE * DOTS_PER_METRE / 1000).toFloat())
        panel.components[TransformComponent::class.java]?.eulerAngles = EulerAngles(tippedTo(at, Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)).toFloat(), 0f, 0f)
        words.addChild(panel)
    }

    /** Where the hand of the tour presses a [button] of the page with the hour, wherever that page is by now. */
    fun onStrip(button: Pair<Double, Double>): Vec {
        val there = fingersOnStrip(control, button)
        return pageWalks?.let { it.feet + Stand(0.0, it.turn).toRoom(there) } ?: there
    }

    /** The sun's way across the sky. Made when the garden stands still: the way in does not wait for it. */
    var path: PathInSky? = null
        private set

    /** Not while the garden comes or goes, nor behind a closed sky. The path may be made just then. */
    private var pathOn = false

    private fun showPath(on: Boolean) {
        pathOn = on
        path?.on = on
    }

    /** The path of the sun is quiet for as long as nobody moves the sun. */
    var sunMoves = false
        set(value) {
            field = value
            path?.pulled = value
        }

    /** Whether a hand has the sun. Then the wind gives it some of its frames: see [Breeze]. */
    var sunHeld = false

    fun drawPath(sun: Sun) {
        val before = path
        if (closed || before?.day == sun.dayOfYear) return
        before?.vanish()
        path = (paths[sun.dayOfYear] ?: PathInSky(sky.entity, sun).also { paths[sun.dayOfYear] = it }).also { it.on = pathOn; it.pulled = sunMoves }
    }

    /** Makes the path of the garden's other date before anybody turns to it: made at that moment, it would hold up the sun. */
    fun drawOtherPaths() {
        if (closed) return
        for (sun in dates) if (sun.dayOfYear !in paths) paths[sun.dayOfYear] = PathInSky(sky.entity, sun)
    }

    /** One for each date that was looked at. */
    private val paths = mutableMapOf<Int, PathInSky>()

    /** Another date of the same garden, for a player who stands in it. The sun and its shadows follow the game, see [moveSun]; this is the rest. */
    fun turnTo(sun: Sun) {
        if (closed || ready == null) return
        ready = sun
        if (path != null) drawPath(sun)
        // What stands about already suits every date of the garden. While the sun glides there is no time to ask again.
        if (dates.none { it.dayOfYear == sun.dayOfYear }) clearProps()
    }

    private var party = 0f

    /** Everybody is happy: for a while, butterflies come from all over and petals drift down over the nearest bed. */
    fun celebrate() {
        party = PARTY
        val bed = garden.beds.minByOrNull { it.distance(spot.x, spot.z) } ?: return
        petals.entity.position = Vec(bed.x, 0.0, bed.z).metres()
    }

    private var happyIds = setOf<String>()

    private var fares = mapOf<String, Fares>()

    /** How the beds look. */
    fun showFares(all: Map<String, Fares>) {
        fares = all
        things.forEach { (id, it) -> all[id]?.let { fares -> it.plants?.feel(fares.look) } }
    }

    fun showHappy(ids: Set<String>) {
        happyIds = ids
        // Butterflies and bees would fly through the head of whoever sits in this one.
        blooming = garden.beds.filter { it.id in ids && it.id != seat }
        happy = blooming.map { Vec(it.x, 0.0, it.z).metres() * (1 / BUTTERFLY) }
        animals.showBlooming(blooming)
    }

    /** The bees keep away from a [bed] that lies in the shadow of a hand. */
    fun beesLeave(bed: String?) = animals.showBlooming(blooming.filter { it.id != bed })

    private var ground: TextureResource? = null
    private var fine: FineLawn? = null

    /** The coarse picture of the lawn, for a garden that is changing. */
    suspend fun showGround(bitmap: Bitmap) {
        val next = notLost { TextureResource.create(bitmap) }
        if (closed) return next.close()
        turf.setBaseColorTexture(next)
        leaveGround()
        ground = next
    }

    /** The fine one, which other visits show too. */
    fun showLawn(lawn: FineLawn) {
        if (closed || lawn === fine || !lawn.texture.valid) return
        lawn.show()
        turf.setBaseColorTexture(lawn.texture)
        leaveGround()
        fine = lawn
    }

    private fun leaveGround() {
        ground?.takeIf { it.valid }?.close()
        ground = null
        fine?.hide()
        fine = null
    }

    /** Where the sun is that the headset does not know of yet. A hand can move it more than once in a frame. */
    private var sunAhead: Vec? = null

    fun moveSun(direction: Vec) {
        stirred = true
        sunNow = direction
        placeSunNearby()
        animals.showSun(direction)
        // Before the stage is open there are no frames to wait for.
        if (entered) sunAhead = direction else showSun(direction)
    }

    private fun showSun(direction: Vec) {
        sky.moveSun(direction, atOnce = !entered)
        mist.moveSun(direction)
        if (hourShown) placeHour(direction)
        // Somebody turns the lamps on at the ends of the day.
        val lamps = (1 - clearness(direction) * 2.2f).coerceIn(0f, 1f)
        if (lamps == this.lamps || abs(lamps - this.lamps) < 0.02f && lamps in 0.01f..0.99f) return
        this.lamps = lamps
        Told.one()
        window.setEmissiveColor(Color4(1.0f * lamps, 0.62f * lamps, 0.25f * lamps, 1f))
    }

    private val quiet = QuietMoment()
    private var quietComes: CompletableDeferred<Unit>? = null

    /** Waits until the player does nothing and hardly moves their head, or until they have not done so for some seconds. */
    suspend fun quietMoment() = CompletableDeferred<Unit>().also { quietComes = it }.await()

    /** How strong the wind is where the player is, for the ear to hear what the eye sees. */
    fun gust() = breeze.strength(view.x, view.z)

    /** The cat leaves the bench and lives on the lawn of the [game]. In the scenes that tell a story he goes on sleeping. */
    fun keepCat(game: Game, sunHeld: Boolean) = animals.cat.live(game, eyesInGarden().first, stands = true, sunHeld)

    /** A tap at [place] on the stage may be meant for the cat. */
    fun strokeCat(place: Vec, purrs: (Vec) -> Unit): Boolean {
        val eye = eyesInGarden().first ?: return false
        val spot = view.toGarden(Vec(place.x, 0.0, place.z)) + Vec(view.x, place.y, view.z)
        return animals.cat.stroke({ at, large -> garden.catUnder(spot, eye, at, large) }, purrs)
    }

    /** Leaves in the wind, plants, butterflies and clouds. Never the player, nor the ground. */
    fun tick(seconds: Float) = meter.frame(pulled = sunMoves) { if (!apart) live(seconds) }

    private val meter = FrameMeter("stage", root)

    /** Whether all that comes after the player's arrival has come. */
    var settled = false

    /** Whether the sun has moved in this frame. */
    private var stirred = false
    private val sparing = Sparing(::casters).also { spareLives() }

    /** What of the garden throws no shadow any more from [step] on. */
    private fun casters(step: Int): List<Caster> {
        val here = pieces.mapNotNull { piece -> piece.shown?.let { model -> garden.things.firstOrNull { it.id == piece.of }?.let { Triple(piece.name, Vec(it.x, 0.0, it.z), model) } } }
        return (here + props.map { (at, model) -> Triple(at.prop.model, Vec(at.x, 0.0, at.z), model) }).flatMap { (name, at, model) ->
            NO_SHADOW.filter { it.file == name && it.from == step }.map { Caster(at, model, it.part) }
        }
    }

    /** From the second step on fewer bees and birds come by. */
    private fun spareLives() {
        if (Spared.step < MOST_SPARED) return
        animals.most = BEES_SPARED
        visitors.most = FLOCK_SPARED
    }

    /** A headset that is too slow for this garden, long after it has come and while nothing happens, is spared a little of it. */
    private fun spare(seconds: Float) {
        val calm = atRest && settled && !stirred && held == null && !sunMoves && seat == null && !indoors && party == 0f && !models.busy
        stirred = false
        val before = Spared.step
        eyesInGarden().let { (eyes, ahead) -> sparing.tick(seconds, calm, eyes ?: return, ahead) }
        if (Spared.step != before) spareLives()
    }

    private fun live(seconds: Float) {
        time += seconds
        sunAhead?.let {
            sunAhead = null
            showSun(it)
        }
        walk(seconds)
        if (late < 1 && !lateWaits) {
            late = (late + seconds / LATE).coerceAtMost(1.0)
            showCountry(countryAim)
            showMeadow()
        }
        newcomers.tick(seconds)
        if (atRest) feelNext()
        if (atRest && seat == null) moveSigns(seconds)
        breeze.tick(seconds, blows = atRest, inTurn = sunHeld && seat == null)
        for (thing in garden.things) {
            val it = things[thing.id] ?: continue
            it.mover.tick(seconds, time)
            it.plants?.apply {
                fares[thing.id]?.let { fares -> hold(bearing(fares, garden.litPart(thing, sunNow), sunNow)) }
                tick(seconds, time)
            }
            it.crown?.let { crown -> breeze.crown(CROWN_LEANS, thing)?.let { lean -> crown.quaternion = lean } }
        }
        held?.let { things[it] }?.let { under.follow(it.entity) }
        marks.tick(seconds, time)
        pale.tick(time)
        party = (party - seconds).coerceAtLeast(0f)
        // Guests come while there is a party, but fly from bed to bed like the others.
        butterflies.forEach { it.tick(seconds, time, happy, dance = if (party > 0f) 0.01f else 0f) }
        petals.tick(time, minOf(party, PARTY - party, 1f))
        leadRobin(seconds)
        animals.tick(seconds)
        greet(seconds)
        sky.tick(time, seconds)
        path?.tick(seconds)
        pools.tick(seconds)
        quietComes?.let {
            val idle = atRest && !stirred && held == null && !sunMoves && party == 0f && late >= 1
            if (quiet.tick(headNow, idle, seconds.toDouble())) {
                quietComes = null
                it.complete(Unit)
            }
        }
        spare(seconds)
    }

    /** Somebody may come by, where the player looks. Not while they hold a thing or lie in a bed. */
    private fun greet(seconds: Float) {
        val now = headNow?.let(::inRoot)
        val here = Vec(view.x, 0.0, view.z)
        val eyes = now?.let { view.toGarden(Vec(it.at.x, 0.0, it.at.z)) + here } ?: here
        val ahead = now?.let { view.toGarden(it.toStage(Vec(0.0, 0.0, -1.0))) } ?: Vec(spot.lookX, 0.0, spot.lookZ)
        visitors.tick(seconds, garden, Vec(eyes.x, EYE_HEIGHT, eyes.z), ahead, stands = atRest, may = seat == null && !indoors && held == null && sunNow.y > 0)
    }

    /** Made for this visit, and closed with it. Those of the models stay for the next. */
    private val made = mutableListOf<Resource>()

    private fun <T : Resource> T.mine() = also { made += it }

    /** Whether nobody wants it any more. */
    var closed = false
        private set

    /** Whether its models go already. */
    private var apart = false

    /** Nobody sees it any more: its models go one by one, so that [close] has little left to do. From here on nothing moves in it. */
    suspend fun takeApart() {
        apart = true
        val steps = Steps("the full-size garden goes")
        for (it in pieces.mapNotNull { it.shown } + props.map { it.second } + country) {
            breathe()
            if (closed) return
            if (it.valid) it.destroy(true)
        }
        steps.done("taken apart")
    }

    /** Leaves nothing of this visit behind: the next one makes its own. */
    fun close() {
        if (closed) return
        closed = true
        val steps = Steps("the full-size garden goes")
        head.leave()
        pale.close()
        if (root.valid) root.destroy(true)
        sky.close()
        blinkers.close()
        mist.close()
        farewell.close()
        paths.values.forEach { it.close() }
        pools.close()
        under.close()
        (made + turf + earth + window + body + wings + petalColours + brass + red).forEach { if (it.valid) it.close() }
        leaveGround()
        pieces.mapNotNull { it.file }.filter { it.isTwin }.forEach(models::release)
        models.names.filter { it.isTwin && models.has(listOf(it.model)) }.forEach(models::forget)
        models.release(place.house)
        models.release(place.country)
        models.release(place.border)
        models.release(place.visitor)
        steps.done("closed")
    }
}

/** So far to the side of where they look, in radians, the player still reads a page. */
private const val FACES = 0.6

/** How long the land takes to come out of the ground for a player who is there before it, in seconds. */
private const val LATE = 3f

/** In milliseconds. */
private const val TWO_FRAMES = 40L

/** How long fine pictures wait for memory, in milliseconds. Then they come one by one all the same. */
private const val MEMORY_COMES = 15_000L

/** From the middle of the plot to the outside of the bricks around it. */
internal const val EDGING = 5.12f

private val FAR_AWAY = listOf("hedges", "country")

/** What the meadow and the land beyond hold besides those bricks, which belong to the plot. */
internal val COUNTRY = listOf("country", "meadow", "wall", "tufts", "hedges")
private val FIELDS = listOf("country", "meadow")

/** Where this is in [range]: 0 before it and 1 after it, with soft ends. */
private fun Double.within(range: ClosedFloatingPointRange<Double>) =
    softly((this - range.start) / (range.endInclusive - range.start)).toFloat()

/** Lets a frame go by. A yield would not: Compose runs all that waits before it gives the thread back. */
internal suspend fun breathe() = delay(1)

/** The file of a prop in models/. */
val Prop.model
    get() = name.lowercase()

/** How far the ends of a thing that stands fast move when it is tapped, in metres: less than on the table, for a house is large here. */
private const val NODS = 0.03

/** Where a pinch can take this, in garden metres around its foot. */
/** What cannot be moved can be pinched too, and then moves the sun: a hand never reaches through a wall. */
private fun Entity.canBePinched(thing: Thing) {
    components.set(CollisionComponent(thing.shapes(), touch()))
    components.set(InteractableComponent())
}

/** For what carries a page of the interface. One that is not enabled when its stage opens never shows up again. */
internal fun Entity.shown(on: Boolean, size: Float = 1f) {
    val now = if (on) size else 0.0001f
    scale = Vector3(now, now, now)
}

private fun Thing.shapes(): List<ShapeResource> {
    fun box(w: Double, h: Double, d: Double, low: Double) =
        ShapeResource.createBox(Vec(w, h, d).metres()).offsetByTranslation(Vec(0.0, low + h / 2, 0.0).metres())
    // One can look and point past a trunk, under the leaves. The fence is thin: a hand gets some more to aim at.
    return if (kind == Kind.TREE) listOf(box(0.6, 2.4, 0.6, 0.0), box(2.4, 2.4, 2.4, 2.3))
    else listOf(box(kind.width, maxOf(kind.height, crop?.tall ?: 0.8, 0.8), maxOf(kind.depth, 0.5), 0.0))
}

/** Puts a panel at a place on the stage, its face to the player's eyes, which are [ahead] metres before the middle. */
internal fun Entity.face(at: Vector3, size: Float, ahead: Float = 0f) {
    components[TransformComponent::class.java]?.apply {
        position = at
        scaleVector = Vector3(size, size, size)
    }
    lookAt(at, Vec(0.0, EYE_HEIGHT, -ahead.toDouble()))
}

/** Turns a panel that hangs [at] a place on the stage to these [eyes]. */
internal fun Entity.lookAt(at: Vector3, eyes: Vec) {
    val x = eyes.x - at.x
    val z = eyes.z - at.z
    components[TransformComponent::class.java]?.eulerAngles =
        EulerAngles(Math.toDegrees(atan2(at.y - eyes.y, hypot(x, z))).toFloat(), Math.toDegrees(atan2(x, z)).toFloat(), 0f)
}

/** A room of invisible walls around the player: wherever a pinch points, it finds something to hold. */
private fun pinchRoom(): Entity {
    val size = PINCH_AWAY * 2
    fun wall(w: Float, h: Float, d: Float, x: Float, y: Float, z: Float) =
        ShapeResource.createBox(Vector3(w, h, d)).offsetByTranslation(Vector3(x, y, z))
    val walls =
        listOf(-1f, 1f).flatMap { side ->
            listOf(
                wall(0.1f, size, size, side * PINCH_AWAY, PINCH_AWAY, 0f),
                wall(size, size, 0.1f, 0f, PINCH_AWAY, side * PINCH_AWAY),
            )
        } +
            wall(size, 0.1f, size, 0f, -0.05f, 0f) +
            wall(size, 0.1f, size, 0f, size, 0f)
    return Entity().apply {
        components.set(CollisionComponent(walls, touch()))
        components.set(InteractableComponent())
    }
}

/** The lawn between the blades, with the top left of its picture in the north-west corner. V goes up. */
internal fun groundMesh(): MeshResource {
    val half = (PLOT / 2).toFloat()
    val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, z) -> Vector3(x * half, 0f, z * half) },
            triangleIndices = listOf(0, 3, 2, 0, 2, 1),
            normals = corners.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = corners.map { (x, z) -> Vector2((x + 1) / 2, (1 - z) / 2) },
        ),
        boxBetween(Vector3(-half, -0.01f, -half), Vector3(half, 0.01f, half)),
        "ground",
    )
}

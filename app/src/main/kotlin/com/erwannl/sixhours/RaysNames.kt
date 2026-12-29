package com.erwannl.sixhours

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import sixhours.EASEL_AT
import sixhours.EYE
import sixhours.Garden
import sixhours.Kind
import sixhours.LARGER
import sixhours.Plate
import sixhours.SUN_PATH
import sixhours.SUN_RADIUS
import sixhours.Stand
import sixhours.Thieves
import sixhours.Thing
import sixhours.VOLUME
import sixhours.Vec
import sixhours.clearOf
import sixhours.signHeight
import sixhours.signSpots

/** The size of a name in the room, in metres. */
const val NAME_WIDE = 0.200 * LARGER
// Three lines and a little more: a line that does not quite fit is left out, and the one before it ends in dots.
internal const val NAME_HIGH = 0.074 * LARGER

/** Where a name waits that nobody needs: behind the tray and under it, in nobody's way. */
private val AWAY = EASEL_AT + Vec(0.0, -0.20, -0.28) * LARGER

/** The highest a name may be, measured from the middle of the plot. */
private val CEILING = VOLUME.y / 2 - EASEL_AT.y - 0.015

private const val SMALLEST = 0.4f

/**
 * "The house takes / sunrise to 9:30." It knows what to say and where to go, and [hang] puts it there, with a size
 * from 0, not to be seen, to 1.
 * A panel must never be switched off, or it does not come back: an unused one is empty.
 */
class ThiefName(private val hang: (plate: Entity, at: Vec, size: Float) -> Unit) {
    var who by mutableStateOf("")
        private set

    var hours by mutableStateOf("")
        private set

    var shows by mutableStateOf(false)
        private set

    private var plate: Entity? = null
    private var now = Vec(0.0, 0.0, 0.0)
    private var aim = now
    private var size = 0f
    private var wanted = 0f

    fun carry(face: Entity, room: Entity) {
        plate = face
        room.addChild(face)
        draw()
    }

    fun say(thieves: Thieves, id: String, at: Vec) = say("The ${thieves.nameOf(id)} takes", thieves.told(id), at)

    fun say(who: String, hours: String, at: Vec) {
        this.who = who
        this.hours = hours
        aim = at
        if (size == 0f) now = at
        wanted = 1f
    }

    fun leave() {
        wanted = 0f
    }

    fun tick(seconds: Float) {
        if (size == wanted && now == aim) return
        val pull = 1 - exp(-seconds * 9f)
        size += (wanted - size) * pull
        if (abs(size - wanted) < 0.01f) size = wanted
        now += (aim - now) * pull.toDouble()
        if ((aim - now).let { it dot it } < 1e-8) now = aim
        draw()
    }

    private fun draw() {
        val shown = size > 0.05f
        if (shows != shown) shows = shown
        plate?.let { hang(it, now, if (shown) SMALLEST + (1 - SMALLEST) * size else 0f) }
    }
}

/** What a chosen thing takes, in one short line, and that the next tap turns it. */
internal fun chosenTakes(thing: Thing, thieves: Thieves?): String {
    val lost = thieves?.lost?.get(thing.id)
    val takes = if (lost == null) "no sun from a bed" else thieves.told(thing.id).takeIf { it.length in 1..ON_ONE_LINE } ?: "${oneDigit(lost)} h of sun"
    return if (thing.turns) "$takes\nTap again to turn" else takes
}

/** So many letters fit on one line of a name. */
private const val ON_ONE_LINE = 17

private fun hangOverTable(plate: Entity, at: Vec, size: Float) {
    val shown = size > 0f
    val grown = if (shown) size else SMALLEST
    plate.scale = Vector3(grown, grown, grown)
    plate.position = (if (shown) EASEL_AT + at else AWAY).metres()
    if (shown) plate.quaternion = facingEye(at)
}

/** The names of the thieves, each above the thing it is about, and none over another or over the sign of a bed. */
class ThiefNames(private val room: Entity) {
    val names = List(THIEVES) { ThiefName(::hangOverTable) }

    fun carry(name: ThiefName, face: Entity) = name.carry(face, room)

    /** The [chosen] thing has a name even if it takes nothing. */
    fun show(thieves: Thieves?, garden: Garden, stand: Stand, sun: Vec, chosen: Thing? = null) {
        val taken = mutableListOf<Plate>()
        val shown = listOfNotNull(chosen?.id) + thieves?.named.orEmpty().filter { it != chosen?.id }
        if (shown.isNotEmpty()) {
            val feet = garden.signSpots(stand)
            garden.beds.take(SIGNS).mapTo(taken) { bed ->
                val top = feet.getValue(bed.id) + Vec(0.0, signHeight(bed), 0.0)
                Plate(stand.toRoom(top * SCALE.toDouble()) + Vec(0.0, SIGN_WIDTH * 0.48, 0.002), SIGN_WIDTH / 2.0, SIGN_WIDTH / 2.0)
            }
            // The sun with its hour above it.
            taken += Plate(stand.toRoom(sun * SUN_PATH) + Vec(0.0, 0.025, 0.05) * LARGER, 0.055 * LARGER, SUN_RADIUS + 0.035 * LARGER)
        }
        names.forEachIndexed { i, name ->
            val id = shown.getOrNull(i)
            val thing = garden.things.firstOrNull { it.id == id }
            if (thing == null) {
                name.leave()
            } else {
                val place = Plate(above(thing, stand), NAME_WIDE / 2, NAME_HIGH / 2).clearOf(taken, EYE, CEILING)
                taken += place
                if (thing == chosen) name.say("The ${thing.kind.label.lowercase()} takes", chosenTakes(thing, thieves), place.middle)
                else if (thieves != null) name.say(thieves, thing.id, place.middle)
            }
        }
    }

    fun tick(seconds: Float) {
        for (it in names) it.tick(seconds)
    }

    private fun above(thing: Thing, stand: Stand): Vec {
        // The roofs of the models are higher than the walls that the rules know.
        val top = thing.kind.height + if (thing.kind == Kind.HOUSE) 0.9 else 0.3
        return stand.toRoom(Vec(thing.x, top, thing.z) * SCALE.toDouble()) + Vec(0.0, NAME_HIGH / 2 + 0.004, 0.0)
    }
}

private val Shade = ShadeInk

/** The face of a name. It keeps its size, so that the panel does too, and what is not used is clear. */
@Composable
fun ThiefFace(name: ThiefName, perMetre: Dp) {
    val shape = RoundedCornerShape(14.dp)
    // The words grow with the plate, or they are cut where a metre has fewer dots.
    val size = perMetre.value * DRAWN / 1360
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
        Box(Modifier.size(perMetre * NAME_WIDE.toFloat(), perMetre * NAME_HIGH.toFloat()), contentAlignment = Alignment.BottomCenter) {
            if (!name.shows) return@Box
            Column(
                Modifier.clip(shape).background(PaperLight).border(2.5.dp, Shade, shape).padding(horizontal = 12.dp * size, vertical = 3.dp * size),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Words(name.who, (25 * size).toInt(), color = Shade, weight = FontWeight.SemiBold, align = TextAlign.Center)
                // Two visits in one day are longer than one, and still have to fit.
                val long = name.hours.length > ON_ONE_LINE
                Words(name.hours, ((if (long) 21 else 25) * size).toInt(), weight = FontWeight.Bold, lines = if (long) 2 else 1, align = TextAlign.Center)
            }
        }
    }
}

package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import sixhours.EYE
import sixhours.Garden
import sixhours.METRE_ON_TABLE
import sixhours.SIGN
import sixhours.Stand
import sixhours.Thing
import sixhours.Vec
import sixhours.lookingAt
import sixhours.signHeight
import sixhours.signSpot
import sixhours.until

/** The most beds of one garden that get a sign. */
const val SIGNS = 6

/** The width of a sign in the room, in metres. */
const val SIGN_WIDTH = (SIGN * METRE_ON_TABLE).toFloat()

/**
 * An enamel plate on a wire beside a bed, upright and turned to where the player sits. The plate is the
 * panel itself, held the way the sun carries its hour: it is never switched off nor shrunk to nothing,
 * since a panel that starts like that does not come back. With nothing to say its face is empty.
 */
class BedSign(wire: Material, private val room: Entity, table: Entity) {
    /** The bed this sign speaks for, if any. */
    var bed by mutableStateOf<String?>(null)
        private set

    /** Whether the plate has a face to show. */
    var shows by mutableStateOf(false)
        private set

    private var plate: Entity? = null
    private val stem = ModelEntity(kept("stem") { MeshResource.createBox(Vector3(0.0022f * DRAWN, 1f, 0.0022f * DRAWN), 0f) }, wire)
    private var foot = Vector3.ZERO
    private var aim = Vector3.ZERO
    private var height = 0f
    private var size = 0f
    private var hidden = false

    /** The table turned, so the plate has to be put above its stem again. */
    var stale = true

    init {
        table.addChild(stem)
        stem.shadows(receives = false)
        stem.enabled = false
    }

    fun carry(face: Entity) {
        plate = face
        room.addChild(face)
        resize()
        stale = true
    }

    fun standBy(id: String?, garden: Garden, stand: Stand) {
        if (id == null) {
            bed = null
            return
        }
        val thing = garden[id]
        aim = garden.signSpot(thing, stand).onTable()
        height = (signHeight(thing) * SCALE).toFloat()
        // A sign that nobody sees does not have to walk there.
        if (id != bed || size < 0.02f) foot = aim
        bed = id
        stale = true
    }

    fun hide(hidden: Boolean) {
        this.hidden = hidden
    }

    fun tick(seconds: Float, stand: Stand, centre: Vector3) {
        val wanted = if (hidden || bed == null) 0f else 1f
        if (size != wanted) {
            size += (wanted - size) * (1 - exp(-seconds * 12f))
            if (abs(size - wanted) < 0.01f) size = wanted
            resize()
        }
        if (foot != aim) {
            foot += (aim - foot) * (1 - exp(-seconds * 9f))
            if ((aim - foot).length() < 1e-4f) foot = aim
            stale = true
        }
        if (!stale || size == 0f) return
        stale = false
        stem.position = Vector3(foot.x, height / 2, foot.z)
        stem.scale = Vector3(1f, height, 1f)
        val top = stand.toRoom(Vec(foot.x.toDouble(), height.toDouble(), foot.z.toDouble()))
        val middle = top + Vec(0.0, SIGN_WIDTH * 0.48, 0.002)
        plate?.position = centre + middle.metres()
        plate?.quaternion = facingEye(middle)
    }

    private fun resize() {
        shows = size > 0.05f
        stem.enabled = size > 0.5f
        val grown = SMALLEST + (1 - SMALLEST) * size
        plate?.scale = Vector3(grown, grown, grown)
    }
}

/** The size a plate starts from when it comes up. */
private const val SMALLEST = 0.4f

/** Turns a face that looks along +z, at [from] the middle of the plot, to the eye of the player. It stays upright. */
internal fun facingEye(from: Vec): Quat {
    val (yaw, pitch) = from.lookingAt(EYE)
    return aboutY(yaw.toFloat()) * aboutX(-pitch.toFloat())
}

private val Enamel = Color(0xFFFBF6E9)
private val Rim = Color(0xFF1F4B3A)
private val Print = Color(0xFF1D2B26)
private val Track = Color(0xFFDAD5C5)
private val Coming = Color(0xFFF3D9A0)
private val Sunny = Color(0xFFE79A16)
private val Wish = Color(0xFF4E9A46)
private val Thirsty = Color(0xFFB4532A)

/** The ring is read like a clock: all the way round is twelve hours of sun. */
private const val ROUND = 12f

/**
 * The face of a sign: the plant and one word for how it fares. For whoever [asks] about the bed it is a clock of light. The green band outside is what the plants ask for. The ring fills with the sun
 * they have had since the morning, and in pale what the rest of the day still brings.
 */
@Composable
fun SignFace(game: Game, sign: BedSign, width: Dp, asks: () -> Boolean = { true }, onPress: (String) -> Unit = {}) {
    val id = sign.bed
    val today by remember(id) {
        derivedStateOf { game.days.getValue(game.season).firstOrNull { it.first.id == id } }
    }
    // Without a bed the panel keeps its size and stays empty.
    Box(Modifier.size(width), contentAlignment = Alignment.Center) {
        val (bed, day) = today ?: return@Box
        val wish = bed.crop?.hours ?: return@Box
        if (!sign.shows) return@Box
        val happy = day.hours in wish
        val secret = game.uncounted
        val fares = if (secret) game.fares(bed) else null
        if (!asks()) return@Box QuietFace(bed, if (secret) fares else Mood.of(bed.crop!!, day.hours).takeUnless { game.placing }, unknown = secret && !game.placing, width) { onPress(bed.id) }
        Canvas(Modifier.fillMaxSize().clip(CircleShape).clickable(onClickLabel = "Show its light") { onPress(bed.id) }) {
            val w = size.width
            drawCircle(Rim)
            drawCircle(Enamel, w * 0.475f)
            arc(Wish, wish.start.toFloat(), wish.endInclusive.toFloat(), 0.435f, 0.045f)
            arc(Track, 0f, ROUND, 0.36f, 0.085f)
            // While something is carried its shadow is to be read. The number comes when it is let go.
            if (game.placing && !secret) return@Canvas
            // No numbers: only what it wishes for is known, and, after a day beside it, whether it got that.
            if (secret) return@Canvas if (fares == Mood.HAPPY) tick() else if (fares != null) droop() else Unit
            arc(Coming, 0f, day.hours.toFloat(), 0.36f, 0.085f)
            // Read while drawing: a sun on the move then only redraws, and lays out nothing.
            arc(Sunny, 0f, day.until(game.hourRead, game.sun).toFloat(), 0.36f, 0.085f)
            // Where the day ends up, to hold against the green band.
            arc(Print, day.hours.toFloat() - 0.07f, day.hours.toFloat() + 0.07f, 0.385f, 0.15f)
            if (happy) tick() else droop()
        }
        Text(
            if (fares != null) "" else if (secret) "?" else if (game.placing) NOT_NOW_SAID else "%.1f h".format(Locale.ROOT, day.hours),
            modifier = Modifier.offset(y = if (secret) 0.dp else width * 0.10f),
            color = Print,
            fontSize = (width.value * if (secret) 0.42f else 0.205f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** What a sign says unasked: which plant this is, and in one word how it fares, in green or in rust. Nothing of that while something is carried. */
@Composable
private fun QuietFace(bed: Thing, mood: Mood?, unknown: Boolean, width: Dp, onPress: () -> Unit) {
    Canvas(Modifier.fillMaxSize().clip(CircleShape).clickable(onClickLabel = "Show its light", onClick = onPress)) {
        drawCircle(Rim)
        drawCircle(Enamel, size.width * 0.475f)
        if (mood != null) drawCircle(if (mood == Mood.HAPPY) Wish else Thirsty, size.width * 0.435f, style = Stroke(size.width * 0.035f))
    }
    val said = mood?.words ?: if (unknown) "?" else ""
    Sketch(drawingOf(bed.crop!!), Modifier.offset(y = if (said.isEmpty()) 0.dp else width * -0.13f).size(width * if (said.isEmpty()) 0.56f else 0.44f))
    Text(
        said,
        modifier = Modifier.offset(y = width * 0.21f),
        color = if (mood == null) Print else if (mood == Mood.HAPPY) Wish else Thirsty,
        fontSize = (width.value * 0.155f).sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** Part of the ring, from noon on the clock face, between two numbers of hours. */
private fun DrawScope.arc(colour: Color, from: Float, to: Float, radius: Float, thick: Float) {
    val start = from.coerceIn(0f, ROUND)
    val sweep = (to.coerceIn(0f, ROUND) - start) * 360 / ROUND
    if (sweep <= 0f) return
    val r = size.width * radius
    drawArc(
        colour,
        startAngle = start * 360 / ROUND - 90,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(center.x - r, center.y - r),
        size = Size(2 * r, 2 * r),
        style = Stroke(size.width * thick),
    )
}

private fun DrawScope.tick() {
    val w = size.width
    val path = Path()
    path.moveTo(w * 0.40f, w * 0.38f)
    path.lineTo(w * 0.475f, w * 0.455f)
    path.lineTo(w * 0.61f, w * 0.29f)
    drawPath(path, Wish, style = Stroke(w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A stem that hangs over, with a leaf at its end. */
private fun DrawScope.droop() {
    val w = size.width
    val stem = Path()
    stem.moveTo(w * 0.44f, w * 0.475f)
    stem.cubicTo(w * 0.43f, w * 0.26f, w * 0.56f, w * 0.23f, w * 0.585f, w * 0.34f)
    drawPath(stem, Thirsty, style = Stroke(w * 0.03f, cap = StrokeCap.Round))
    val leaf = Path()
    leaf.moveTo(w * 0.585f, w * 0.32f)
    leaf.quadraticTo(w * 0.66f, w * 0.40f, w * 0.59f, w * 0.485f)
    leaf.quadraticTo(w * 0.52f, w * 0.41f, w * 0.585f, w * 0.32f)
    drawPath(leaf, Thirsty)
}

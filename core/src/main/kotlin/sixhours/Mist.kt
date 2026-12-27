package sixhours

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// How the land comes to a small garden that grows: first a meadow spreads around it, piece by piece, and then the
// country rises out of that, from its fields to its trees and hills. All of it is solid from the start: two see-through
// things hide each other. And all of it comes up where it belongs: nothing slides or flies towards the player.

/**
 * A piece of meadow: it lies ([x], [z]) from the middle of the garden, in garden metres, looks away from there by [turn]
 * degrees from east to north, and is one of those of [ring]. It begins to come up when so much of the meadow has spread.
 */
class GrassPiece(val ring: Int, val x: Double, val z: Double, val turn: Double, val starts: Double)

/** Half the width of the pieces in each ring: SPREADS in models/sky.py. */
val PIECES_HALF = listOf(3.2, 5.3, 8.7, 14.4, 23.8)

/** So many times half its width a piece lies from the middle, and so many of them make a ring without a gap. */
private const val AWAY = 2.0
private const val AROUND = 8

/** How long each piece takes, as a part of the whole. */
private const val TAKES = 0.34

/** Ring after ring, but never all of one at once: the edge of the meadow is ragged for as long as it spreads. */
val MEADOW_PIECES: List<GrassPiece> =
    PIECES_HALF.indices.flatMap { ring ->
        (0 until AROUND).map { i ->
            // Each ring lies before the gaps of the last one.
            val a = 2 * PI * (i + ring % 2 * 0.5) / AROUND
            val far = PIECES_HALF[ring] * AWAY
            val late = (i * 5 + ring * 3) % AROUND / (AROUND - 1.0)
            GrassPiece(ring, cos(a) * far, -sin(a) * far, Math.toDegrees(a), (1 - TAKES) * (ring + 0.6 * late) / (PIECES_HALF.size - 0.4))
        }
    }

/** How large the piece is by now, from 0, not there, to 1, when [spread] of the meadow has come. */
fun GrassPiece.size(spread: Double) = softly((spread - starts) / TAKES)

/** How far out its middle is by then, as a part of the whole way: it grows out of the ring before it, and is never an island. */
fun outFor(size: Double) = 1 - 0.36 * (1 - size)

/** While the garden grows by this part of the way, its meadow spreads around it. The sky is whole a moment later. */
private const val SPREAD_BY = 0.42

/** How far a meadow has spread that had come this far [before] the garden grew by this [part]. */
fun meadowSpread(before: Double, part: Double) = before + (1 - before) * (part / SPREAD_BY).coerceIn(0.0, 1.0)

/** The garden is not quite upright yet when the first grass comes up at its feet: from this part of the way on, and so much of it. */
private const val FIRST_GRASS = 0.55
private const val AT_ONCE = 0.14

/** The same while the garden rises from the table by this [part]. */
fun firstGrass(part: Double) = AT_ONCE * ((part - FIRST_GRASS) / (1 - FIRST_GRASS)).coerceIn(0.0, 1.0)

/** The same for a small garden that has waited for its country for so many [seconds]: slower and slower, but it never stands still. */
fun meadowWaiting(seconds: Double) = 0.85 - (0.85 - AT_ONCE) * 0.5.pow(seconds / 1.4)

/** The country comes while the garden grows from the one to the other part of the way. */
private val LAND_COMES = 0.28..0.80

/** How much of the country has come by then, from 0 to 1. */
fun landComes(part: Double) = ((part - LAND_COMES.start) / (LAND_COMES.endInclusive - LAND_COMES.start)).coerceIn(0.0, 1.0)

/** Nothing is ever quite flat: a shape without any height has no light either. */
private const val FLAT = 0.02

/** How high fields and hills are by then, as a part of their true height, and how deep all of the land still lies under the meadow, in garden metres. */
fun groundHigh(comes: Double) = FLAT + (1 - FLAT) * softly(comes / 0.85)

fun landLow(comes: Double) = 0.25 * (1 - softly(comes / 0.45))

/** Trees, walls and flowers come a little after the ground that they stand on. */
fun plantsHigh(comes: Double) = FLAT + (1 - FLAT) * softly((comes - 0.14) / 0.86)

/** How far the meadow that has spread goes down again under the country, in garden metres: below the deepest water. */
fun meadowSinks(comes: Double) = 2.2 * softly((comes - 0.2) / 0.8)

// If even the meadow is not there in time, a mist lies around the garden, from which some land can be guessed.

/** How far from the player the rings of the mist are, in metres of the room. The sky is behind the last. */
val MIST_RINGS = listOf(0.0, 0.8, 2.0, 4.0, 7.5, 14.0, 26.0, 48.0, 95.0)

private val MEADOW_NEAR = Tint(0.44, 0.55, 0.27)
private val MEADOW_FAR = Tint(0.60, 0.72, 0.52)
private val PALE = Tint(0.74, 0.84, 0.74)

/** Its colour on ring [far], from 0, at the player's feet, to 1, and [around], from 0 to 1. Meadows and hedges can be guessed. While it spreads all of it is near, so only its rim is pale. */
fun mistColour(far: Double, around: Double): Tint {
    val a = 2 * PI * around
    // Bands that never close to a ring: whoever turns sees another land.
    val bands = 0.5 * sin(far * 31 + 2.2 * sin(a * 2 + 0.7)) + 0.3 * sin(far * 57 + 1.9 * sin(a * 3)) + 0.2 * sin(a * 5 + far * 9)
    val land = MEADOW_NEAR.to(MEADOW_FAR, softly(far / 0.75)) * (1 + 0.13 * bands * softly(far / 0.3))
    return land.to(PALE, softly((far - 0.88) / 0.12))
}

/** What the hour makes of it, to be multiplied with its colour. */
fun mistLight(sun: Vec) = Tint(1.12, 0.80, 0.70).to(Tint(1.0, 1.0, 1.0), daylight(sun))

/** From nothing to a patch as wide as the small garden, and then to the horizon, as parts of its size. */
private const val PATCH = 0.004

/** How far the mist reaches when it has [spread] from 0, not there, to 1, the horizon: from under the garden, always by the same part of itself. */
fun mistReach(spread: Double) = if (spread <= 0.0) 0.0 else PATCH.pow(1 - softly(spread))

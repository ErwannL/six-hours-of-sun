package sixhours

import kotlin.math.cos
import kotlin.math.sin

/** The size of a letter that lies open beside the garden, in metres. Folded it is half as high, and much smaller. */
const val LETTER_WIDE = 0.66
const val LETTER_HIGH = 0.556
private const val FOLDED = 0.36

/** Where its fold is in the volume: folded, on its two feet before the tray, and open, where the page beside the garden is. */
private val STANDS = Vec(0.42, -0.475, 0.25)
private val OPENS = Vec(0.62, 0.1, 0.2)

/** Where the few words of the first lesson are, below the open letter, and how high they are, in metres. */
val NOTE_AT = Vec(0.63, -0.345, 0.17)
const val NOTE_HIGH = 0.262

/** How far the two halves of a folded letter stand apart from upright, in degrees. */
private const val FEET = 17.0

/** The words come once the paper lies nearly flat. */
private const val INK_FROM = 0.8

/**
 * A sheet folded once across, like a tent: its fold is [at] a place in the volume. The [front] half hangs down from the
 * fold, the [back] half behind it, and goes up over it until both lie flat. Angles in degrees from hanging, to the back.
 */
data class LetterPose(val at: Vec, val size: Double, val front: Double, val back: Double, val ink: Double) {
    /** The lower edge of a half, [side] of its middle from -1 to 1, as the volume has it. */
    fun edge(half: Double, side: Double): Vec {
        val a = Math.toRadians(half)
        val flat = Vec(side * LETTER_WIDE / 2, -cos(a) * LETTER_HIGH / 2, -sin(a) * LETTER_HIGH / 2) * size
        val pitch = Math.toRadians(PANEL_PITCH)
        val nodded = Vec(flat.x, flat.y * cos(pitch) - flat.z * sin(pitch), flat.y * sin(pitch) + flat.z * cos(pitch))
        return at + Stand(0.0, PANEL_YAW).toRoom(nodded)
    }
}

/** [part] goes from 0, folded beside the garden, to 1, open before the player. */
fun letterAt(part: Double): LetterPose {
    val on = likeAHand(part)
    val opens = likeAHand((part - 0.25) / 0.75)
    return LetterPose(
        STANDS + (OPENS - STANDS) * on,
        FOLDED + (1 - FOLDED) * on,
        front = FEET * (opens - 1),
        back = FEET + (180 - FEET) * opens,
        ink = ((part - INK_FROM) / (1 - INK_FROM)).coerceIn(0.0, 1.0),
    )
}

/** So many letters fit on it in large writing. */
private const val PASSAGE = 185

/** What is read at once of this letter: whole sentences, as many as can be written large. Nothing is left out or changed. */
val Letter.passages: List<String>
    get() = sheets.flatMap { sheet ->
        val found = mutableListOf<String>()
        for (sentence in sheet.split(Regex("(?<=[.?!]\"?) (?=[\"A-Z])"))) {
            val last = found.lastOrNull()
            if (last != null && last.length + 1 + sentence.length <= PASSAGE) found[found.lastIndex] = "$last $sentence" else found += sentence
        }
        found
    }

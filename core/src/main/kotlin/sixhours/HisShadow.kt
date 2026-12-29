package sixhours

import kotlin.math.abs

/**
 * After the last scene: his things stand behind the house, and nobody is there. At one hour of a day in November their
 * true shadows join on the wall and are a man who waters, and at another a woman on a chair. Where each thing stands is
 * worked out in models/heap.py, which has the same place, day and hours.
 */
enum class OnHisWall(val hour: Double, val found: String) {
    HE(8.75, "He is here at a quarter to nine."),
    SHE(15.25, "She is here at a quarter past three."),
}

const val HIS_THINGS_WAIT = "Everything he used is still there. Find the hour."

/** The house stands with its end to the south. A garden like the player's own, so it needs no level. */
val HIS_WALL = OwnGarden(43.1, 329, Garden(listOf(Thing("house", Kind.HOUSE, 0.0, -2.0, turned = true))))

/** Where that wall is, and the foot of its middle: the things stand around it. */
val FOOT_OF_WALL = Vec(0.0, 0.0, 1.0)

/** Where the player stands: before the things, with the sun behind them. */
val BEFORE_HIS_WALL = Spot(0.0, 4.85, 0.0, -1.0)

/**
 * Where his things stand, to the right of the wall those of the one and to the left those of the other, with the way
 * between them free. Most of them are as high as a head, so nobody walks through them.
 */
val HIS_THINGS_STAND = listOf(Block(0.72, 1.62, 1.90, 3.00), Block(-2.10, -0.85, 1.80, 3.20))

/** From one side to the other along x, and along z. */
data class Block(val west: Double, val east: Double, val north: Double, val south: Double) {
    /** With the room a head needs before what is so high. */
    val solid = Solid((west + east) / 2, (north + south) / 2, (east - west) / 2 + HEAD_ROOM, (south - north) / 2 + HEAD_ROOM)
}

/** The day begins here with an hour at which there is nobody. */
const val NOBODYS_HOUR = 12.0

/** The square that the shadows cover, in metres: all that stands here, and no more, so that they are as fine as they can be. */
const val HIS_LAMP = 12.0

/** Where the shadow of [p] falls on the wall when the sun is in the direction [way]: how far to the east of its middle, and how high. */
fun onHisWall(p: Vec, way: Vec): Pair<Double, Double> {
    val far = (p.z - FOOT_OF_WALL.z) / way.z
    return p.x - way.x * far to p.y - way.y * far
}

/** The place on the wall that [p] hides from somebody whose eyes are at [eyes], as [onHisWall] has it. */
fun hiddenOnHisWall(p: Vec, eyes: Vec) = onHisWall(p, eyes - p)

/** So many hours beside the right one count as found: the sun does the rest. In this time a shadow moves by a hand. */
const val NEARLY = 0.12

/** So long the sun has to be held there, in seconds. */
const val HELD = 1.0

/** Watches the hour, and says who has been found. */
class FindTheHour {
    /** Who is on the wall now, if their hour was held. */
    var here: OnHisWall? = null
        private set
    private var near: OnHisWall? = null
    private var held = 0.0

    /** Once for each time that somebody is found, and null otherwise. */
    fun tick(hour: Double, seconds: Double): OnHisWall? {
        val now = OnHisWall.entries.find { abs(hour - it.hour) <= NEARLY }
        if (now != near) {
            near = now
            held = 0.0
            here = null
        }
        if (now == null || here != null) return null
        held += seconds
        if (held < HELD) return null
        here = now
        return now
    }
}

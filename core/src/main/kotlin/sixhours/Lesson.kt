package sixhours

/** The parts of the first lesson. What the ghost hand shows, the player then does. */
enum class LessonPart {
    /** The garden is still coming, and there is a letter to read. */
    WAITS,
    SHOWS_SUN,
    SUN_IS_YOURS,
    SHOWS_BED,
    BED_IS_YOURS,

    /** From now on the page stands beside the garden. */
    OVER,
}

/** What the lesson has to know of the garden. [busy] is a hand that holds something. */
data class LessonLook(val ready: Boolean, val sunMoved: Boolean, val bedMoved: Boolean, val happy: Boolean, val busy: Boolean)

/** The first lesson, before there is any page: whose turn it is, and when it is over. Times are in seconds. */
class Lesson {
    var part = LessonPart.WAITS
        private set

    /** For how long this part goes on. While it is the player's turn: for how long they have done nothing. */
    var seconds = 0.0
        private set

    private var waited = 0.0
    private var sunMoved = false
    private var held = false

    val shows
        get() = part == LessonPart.SHOWS_SUN || part == LessonPart.SHOWS_BED

    /**
     * The player has the turn, and has never held anything, for a while now. A hand finds nothing to take
     * when the table is too far away, and nobody would guess that pointing is enough.
     */
    val lost
        get() = !held && seconds >= LOST && (part == LessonPart.SUN_IS_YOURS || part == LessonPart.BED_IS_YOURS)

    fun tick(passed: Double, look: LessonLook) {
        if (look.busy) held = true
        sunMoved = look.sunMoved
        seconds += passed
        when (part) {
            LessonPart.WAITS -> {
                waited += passed
                if (!look.ready) seconds = 0.0
                if (seconds >= READS) turnTo(if (sunMoved) LessonPart.SHOWS_BED else LessonPart.SHOWS_SUN)
                // A garden that does not come must not keep the page away.
                else if (waited >= LONGEST_WAIT) end()
            }
            LessonPart.SHOWS_SUN -> if (seconds >= GHOST_TAKES) turnTo(LessonPart.SUN_IS_YOURS)
            LessonPart.SHOWS_BED -> if (seconds >= TO_MORNING + GHOST_TAKES) turnTo(LessonPart.BED_IS_YOURS)
            LessonPart.SUN_IS_YOURS,
            LessonPart.BED_IS_YOURS -> {
                if (look.busy) seconds = 0.0
                when {
                    look.happy && !look.busy -> end()
                    // Whoever has moved a bed needs nobody to show how.
                    look.bedMoved -> if (part != LessonPart.BED_IS_YOURS) turnTo(LessonPart.BED_IS_YOURS)
                    part == LessonPart.SUN_IS_YOURS && sunMoved && seconds >= PAUSE -> turnTo(LessonPart.SHOWS_BED)
                }
                if (seconds >= PATIENCE) end()
            }
            LessonPart.OVER -> {}
        }
    }

    /** The player does something, and has the turn at once. */
    fun touched() {
        when (part) {
            LessonPart.WAITS -> turnTo(if (sunMoved) LessonPart.BED_IS_YOURS else LessonPart.SUN_IS_YOURS)
            LessonPart.SHOWS_SUN -> turnTo(LessonPart.SUN_IS_YOURS)
            LessonPart.SHOWS_BED -> turnTo(LessonPart.BED_IS_YOURS)
            LessonPart.SUN_IS_YOURS,
            LessonPart.BED_IS_YOURS -> seconds = 0.0
            LessonPart.OVER -> {}
        }
    }

    fun end() = turnTo(LessonPart.OVER)

    private fun turnTo(next: LessonPart) {
        part = next
        seconds = 0.0
    }
}

/** Time to read the letter once the garden stands. The first morning gave some more. */
private const val READS = 2.5
private const val LONGEST_WAIT = 45.0

/** After the player let go of the sun, before the hand comes back. */
private const val PAUSE = 1.2

/** Nothing ever taken for so long: then the words say how. There is time left to read them and to try. */
const val LOST = 7.0

/** Nothing done for so long: then the page may help. */
const val PATIENCE = 20.0

/** Before the bed is shown the sun goes to an hour at which its two places differ most. */
const val TO_MORNING = 1.3

// Slow enough to be followed while it shows something, and quick when it only tidies up: the player waits for their turn.
private const val COMES = 0.8
private const val TAKES = 0.3
private const val GOES = 2.4
private const val STAYS = 1.5
private const val RETURNS = 1.4
private const val LETS_GO = 0.3
private const val LEAVES = 0.4

/** How long the ghost hand takes to show one thing, from coming to being gone. */
const val GHOST_TAKES = COMES + TAKES + GOES + STAYS + RETURNS + LETS_GO + LEAVES

/** The ghost hand at one moment: how much of it is [there], whether it [holds] something, and which part of the [way] that is. */
data class Ghost(val there: Double, val holds: Boolean, val way: Double)

/** It comes, takes something, brings it there, gives time to look, brings it back and goes. At the end all is as before. */
fun ghostAt(seconds: Double): Ghost {
    fun part(from: Double, takes: Double) = ((seconds - from) / takes).coerceIn(0.0, 1.0)
    val taken = COMES + TAKES
    val back = taken + GOES + STAYS
    val put = back + RETURNS
    return Ghost(
        there = likeAHand(part(0.0, COMES)) - likeAHand(part(put + LETS_GO, LEAVES)),
        // Fingers close before it moves, and open after.
        holds = seconds >= COMES + TAKES / 2 && seconds < put + LETS_GO / 2,
        way = part(taken, GOES) - part(back, RETURNS),
    )
}

/** What it does with the sun: back to the early morning, the only time when light reaches the bed behind the house. */
val GHOST_SUN = TourAct.DrawSun(6.5)

/** The hour at which it carries the bed: all shade behind the house, and all light where the bed is brought. */
val GHOST_MORNING = TourAct.DrawSun(9.0)

/** Where the finger tips are, in the volume, when they hold the sun that stands at [direction]: on its lower left. */
fun fingersOnSun(direction: Vec, stand: Stand) =
    wholeHand(EASEL_AT + stand.toRoom(direction * SUN_PATH) + Vec(-0.6, -0.6, 0.75) * SUN_RADIUS)

/** The same for a bed at ([x], [z]): on the leaves, and before them. */
fun fingersOnBed(x: Double, z: Double, stand: Stand) =
    wholeHand(EASEL_AT + stand.toRoom(Vec(x, 1.15, z) * METRE_ON_TABLE) + Vec(0.005, 0.0, 0.09))

/** A low sun may be so near the side or the floor of the volume that this would cut the hand. */
private fun wholeHand(tips: Vec) = tips.copy(x = maxOf(tips.x, -VOLUME.x / 2 + 0.14), y = maxOf(tips.y, -VOLUME.y / 2 + 0.147))

/** How far the hand reaches from its finger tips, in metres: the lowest and the highest corner of models/hand.py. */
val HAND_FROM = Vec(-0.125, -0.135, -0.03)
val HAND_TO = Vec(0.035, 0.085, 0.03)

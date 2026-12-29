package sixhours

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The tour waits this long for something that does not come, in seconds that were seen. Then it ends: it never goes on without. */
const val TOUR_GIVES_UP = 60.0

/**
 * Where the tour is. The time of a step only runs while what it shows is there, so slow loading makes the tour longer and
 * never leaves anything out. Whoever drives it counts only frames that were seen: a pause of the app is no time at all.
 */
class TourClock(private val steps: List<TourStep> = TOUR) {
    /** The number of the step. */
    var at = 0
        private set

    /** How much of that step was seen, in seconds. */
    var seconds = 0.0
        private set
    private var waited = 0.0

    /** Nothing follows any more: the tour has come to its end, was stopped, or has waited in vain. */
    var over = false
        private set

    val step
        get() = steps[at]

    /** Whether this step was on show for as long as it takes. */
    val done
        get() = seconds >= step.seconds

    /** What the guiding hand does now. */
    val hand
        get() = steps.handAt(at, seconds)

    fun tick(passed: Double, ready: Boolean = true) {
        if (over) return
        if (ready) {
            seconds += passed
            waited = 0.0
        } else {
            waited += passed
            if (waited >= TOUR_GIVES_UP) stop()
        }
    }

    fun next() {
        if (at < steps.lastIndex) goTo(at + 1) else stop()
    }

    /** On to a later step: only for a full-size garden that the system does not open. */
    fun goTo(step: Int) {
        if (over || step <= at) return
        at = step
        seconds = 0.0
        waited = 0.0
    }

    fun stop() {
        over = true
    }
}

// ---------------------------------------------------------------- the guiding hand

private const val COMES = 0.8
private const val TAKES = 0.3
private const val LETS_GO = 0.25
private const val LEAVES = 0.45

/** How long the fingers stay closed for a tap. */
private const val TAP = 0.3

/** How long the hand goes along with the sun in the place of a bed. The roof takes it meanwhile. */
private const val WITH_SUN = 2.4

/** When the finger touches what this step is about, or none if it only looks, or carries something. */
val TourStep.touch: Double?
    get() =
        when (act) {
            // The answer to this one needs the time after it.
            is TourAct.Ask -> COMES + TAKES
            TourAct.StepIn, is TourAct.SitDown, TourAct.StandUp -> seconds - TAP - LEAVES
            else -> null
        }

private val TourStep.pulls
    get() = act is TourAct.DrawSun || act is TourAct.Carry

/**
 * The hand of the tour in step [i], after so many [seconds] of it: what it does is always done by this hand. It comes
 * before the thing moves and goes after that, and keeps the sun in its fingers from one step to the next.
 */
fun List<TourStep>.handAt(i: Int, seconds: Double): Ghost? {
    val step = this[i]
    fun part(from: Double, takes: Double) = likeAHand((seconds - from) / takes)
    val touch = step.touch
    return when {
        step.pulls -> {
            val had = getOrNull(i - 1)?.act.let { it is TourAct.DrawSun && step.act is TourAct.DrawSun }
            val keeps = getOrNull(i + 1)?.act.let { it is TourAct.DrawSun && step.act is TourAct.DrawSun }
            val starts = if (had) 0.0 else COMES + TAKES
            val ends = step.seconds - if (keeps) 0.0 else LETS_GO + LEAVES
            Ghost(
                there = (if (had) 1.0 else part(0.0, COMES)) - if (keeps) 0.0 else part(step.seconds - LEAVES, LEAVES),
                holds = (had || seconds >= COMES + TAKES / 2) && (keeps || seconds < ends + LETS_GO / 2),
                way = ((seconds - starts) / (ends - starts)).coerceIn(0.0, 1.0),
            )
        }
        touch != null ->
            Ghost(part(touch - TAKES - COMES, COMES) - part(touch + TAP, LEAVES), holds = seconds >= touch && seconds < touch + TAP, way = 0.0)
        step.act == TourAct.WatchTheDay -> Ghost(part(0.0, LEAVES) - part(WITH_SUN, LEAVES), holds = seconds >= LEAVES && seconds < WITH_SUN, way = 0.0)
        else -> null
    }
}

// ---------------------------------------------------------------- where its fingers are

/** The buttons that it presses, from the middle of their page to the right and up, in dots: on the strip, and beside the table. */
val SEE_IT_AS = 0.0 to -36.0
val STAND_UP = -41.0 to -114.0
private val STEP_IN = 0.0 to -158.0

/** The hand of the tour keeps so far before a page, in metres. */
private const val BEFORE_PAGE = 0.03

/** In the volume: on the button beside the table that leads into the garden. */
fun fingersOnPanel(): Vec {
    val pitch = Math.toRadians(PANEL_PITCH)
    val (x, y) = STEP_IN.first * PANEL_LARGER / DOTS_PER_METRE to STEP_IN.second * PANEL_LARGER / DOTS_PER_METRE
    return PANEL_AT + Stand(0.0, PANEL_YAW).toRoom(Vec(x, y * cos(pitch) - BEFORE_PAGE * sin(pitch), y * sin(pitch) + BEFORE_PAGE * cos(pitch)))
}

/** Around the player's feet in the full-size garden: on a [button] of the strip that is seen at [control]. */
fun fingersOnStrip(control: Pair<Double, Double>, button: Pair<Double, Double>): Vec {
    val page = controlAt(control)
    val eyes = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)
    val out = (eyes - page).unit()
    val right = Vec(0.0, 1.0, 0.0).cross(out).unit()
    val dots = CONTROL_LARGER / DOTS_PER_METRE
    return page + right * (button.first * dots) + out.cross(right) * (button.second * dots) + out * BEFORE_PAGE
}

/** There: on the sun that is seen in this [direction], as far away as an arm reaches, and a little below it. */
fun fingersOnSky(direction: Vec) = Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD) + direction * 0.62 + Vec(-0.012, -0.018, 0.0)

// ---------------------------------------------------------------- the last picture

/** From here his morning is seen: behind the house, but further off than in the last scene, with the whole wall in view. */
val FROM_AFAR = (0.55 to 4.4).let { (x, z) -> Spot(-1.3, -3.4, x / hypot(x, z), z / hypot(x, z)) }

/** He is on his way already when the sky opens. Then he bends over his tomatoes, for as long as anybody looks: so he is known best, with his hat and his can. */
private const val HE_COMES = 4.6
private const val HE_WATERS = 5.0
private const val HE_STAYS = 5.48

/** From then on the sun goes so many hours in a second: hardly at all. */
private const val LINGERS = 0.045

/** The hour of that morning after so many [seconds]: he walks as in the last scene, and the time nearly stops while he waters. */
fun hisHour(seconds: Double): Double {
    val walked = HE_COMES + pace(0, HE_COMES) * seconds
    val left = (walked - HE_WATERS) / pace(0, HE_COMES)
    return if (left <= 0) walked else (HE_WATERS + LINGERS * left).coerceAtMost(HE_STAYS)
}

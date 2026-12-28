package sixhours

import kotlin.math.sqrt

/**
 * Whether what a hand does is a tap or a drag. No hand is still: one that pinches trembles by a millimetre or two all the
 * time. So it counts how far the hand gets from where it began, and not the way it makes. Once it was further away than
 * [trembles], in metres, it is a drag, also if it comes back.
 */
class TapOrDrag(private val trembles: Double) {
    private var from = Vec(0.0, 0.0, 0.0)

    /** The furthest it ever was from where it began, in metres. */
    var farthest = 0.0
        private set

    var isDrag = false
        private set

    fun begin() {
        from = Vec(0.0, 0.0, 0.0)
        farthest = 0.0
        isDrag = false
    }

    /** One [step] more. What is pointed at from afar goes so many times [larger] a way than the hand, and so does its tremble. */
    fun add(step: Vec, larger: Double = 1.0) {
        from += step
        val far = sqrt(from dot from)
        farthest = maxOf(farthest, far)
        if (far > trembles * maxOf(larger, 1.0)) isDrag = true
    }
}

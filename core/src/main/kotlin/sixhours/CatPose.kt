package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Which of the bodies shows that models/cat.py makes. */
enum class CatBody { STAND, SIT, LIE, CURL }

/** A turn in degrees: about the vertical, then up and down (the nose goes down), then over one shoulder. */
data class Turned(val yaw: Double = 0.0, val pitch: Double = 0.0, val roll: Double = 0.0) {
    fun towards(o: Turned, part: Double) = Turned(mixed(yaw, o.yaw, part), mixed(pitch, o.pitch, part), mixed(roll, o.roll, part))
}

/**
 * How the cat holds himself, in his own metres: he looks along +z, his left is +x, and his origin is on the ground under
 * his middle. The numbers go from one pose to the next without a jump. The bodies change at once: see [OldCat.swap].
 */
data class CatPose(
    val body: CatBody,
    /** Where his [neck] ends and the head begins, and how the head is turned there. */
    val neck: Vec,
    val head: Turned = Turned(),
    /** Where the tail begins, and how each of its three pieces is turned from the one before. */
    val rump: Vec = Vec(0.0, 0.235, -0.185),
    val tail: List<Turned> = List(3) { Turned() },
    /** How far each leg swings back: front left, front right, back left, back right. Only a cat that stands has any. */
    val legs: List<Double> = listOf(0.0, 0.0, 0.0, 0.0),
    /** How far the whole of him is off the ground, and turned. */
    val up: Double = 0.0,
    val trunk: Turned = Turned(),
    /** How long the hind legs are made, to keep their paws on the ground when he bows. */
    val reach: Double = 1.0,
    val awake: Boolean = true,
) {
    fun towards(o: CatPose, part: Double) =
        CatPose(
            o.body,
            neck + (o.neck - neck) * part,
            head.towards(o.head, part),
            rump + (o.rump - rump) * part,
            tail.zip(o.tail) { a, b -> a.towards(b, part) },
            legs.zip(o.legs) { a, b -> mixed(a, b, part) },
            mixed(up, o.up, part),
            trunk.towards(o.trunk, part),
            mixed(reach, o.reach, part),
            o.awake,
        )

    companion object {
        /** Where the legs are fixed, in the order of [legs]. */
        val HIPS = listOf(Vec(0.040, 0.19, 0.135), Vec(-0.040, 0.19, 0.135), Vec(0.042, 0.19, -0.125), Vec(-0.042, 0.19, -0.125))

        /** How long each piece of the tail is, in metres. */
        const val TAIL_PIECE = 0.105

        /** How far he comes with one full turn of his steps, in metres. */
        const val STRIDE = 0.46

        private val STANDS = Vec(0.0, 0.262, 0.215)

        /** At the [step] of his walk, which goes from 0 to 1 and starts again. */
        fun walk(step: Double): CatPose {
            fun swing(at: Double) = 24 * sin(2 * Math.PI * (step + at))
            return CatPose(
                CatBody.STAND,
                STANDS,
                // The head stays level while the shoulders go up and down.
                Turned(pitch = 6 + 2 * sin(4 * Math.PI * step), yaw = 3 * sin(2 * Math.PI * step)),
                tail = listOf(Turned(yaw = 7 * sin(2 * Math.PI * step), pitch = 32.0), Turned(yaw = 9 * sin(2 * Math.PI * step - 0.8), pitch = 26.0), Turned(yaw = 10 * sin(2 * Math.PI * step - 1.6), pitch = -34.0)),
                legs = listOf(swing(0.0), swing(0.5), swing(0.75), swing(0.25)),
                up = 0.006 * abs(cos(2 * Math.PI * step)) - 0.012,
                trunk = Turned(roll = 2.0 * sin(2 * Math.PI * step)),
            )
        }

        /** Bows with his chest on the ground, as long as he can get. */
        val STRETCH =
            CatPose(
                CatBody.STAND,
                STANDS,
                Turned(pitch = -42.0),
                tail = listOf(Turned(pitch = 58.0), Turned(pitch = 24.0), Turned(pitch = -26.0)),
                legs = listOf(-78.0, -72.0, -14.0, -14.0),
                up = -0.012,
                trunk = Turned(pitch = 19.0),
                reach = 1.18,
                awake = false,
            )

        val SIT =
            CatPose(
                CatBody.SIT,
                Vec(0.0, 0.305, 0.060),
                Turned(pitch = 4.0),
                rump = Vec(0.0, 0.028, -0.150),
                tail = listOf(Turned(yaw = 50.0), Turned(yaw = 60.0), Turned(yaw = 50.0)),
            )

        /** On his side in the sun, as long as he can make himself. */
        val LIE =
            CatPose(
                CatBody.LIE,
                Vec(0.010, 0.072, 0.240),
                Turned(yaw = 34.0, pitch = 16.0, roll = -52.0),
                rump = Vec(0.0, 0.045, -0.200),
                tail = listOf(Turned(yaw = 25.0, pitch = -4.0), Turned(yaw = 35.0), Turned(yaw = 30.0)),
                awake = false,
            )

        /** The same with his head up. */
        val LIE_AWAKE = LIE.copy(neck = Vec(0.010, 0.092, 0.232), head = Turned(yaw = 40.0, pitch = -6.0, roll = -12.0), awake = true)

        /** In a ring in the shade, with his tail round him. That tail is a part of the body, and the other one hides in it. */
        val CURL = CatPose(CatBody.CURL, Vec(0.060, 0.062, 0.105), Turned(yaw = -28.0, pitch = 20.0, roll = 8.0), rump = Vec(-0.12, 0.06, -0.06), awake = false)
        val CURL_AWAKE = CURL.copy(neck = Vec(0.060, 0.080, 0.105), head = Turned(yaw = -14.0, pitch = -4.0, roll = 0.0), awake = true)
    }
}

internal fun mixed(a: Double, b: Double, part: Double) = a + (b - a) * part

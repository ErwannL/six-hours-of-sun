package com.erwannl.sixhours

import android.os.Build
import android.util.Log
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import sixhours.EYES_BETWEEN
import sixhours.EYES_OF_A_MOUSE
import sixhours.Head
import sixhours.Vec

/** Where the player's head is on the stage, in metres. The system only tells while a stage is open. */
class HeadWatch {
    private var provider: HMDTrackingProvider? = null
    private var told = false
    private var turn = 0.0

    fun follow() {
        if (provider != null) return
        provider =
            try {
                HMDTrackingProvider().also { Log.i(TAG, "the head: ${it.supportState}, ${it.start()}") }
            } catch (e: Exception) {
                Log.w(TAG, "nobody knows where the player's head is", e)
                null
            } catch (e: LinkageError) {
                Log.w(TAG, "this system cannot tell where the player's head is", e)
                null
            }
    }

    /** Between which heights this player can have their eyes. In the emulator a mouse moves the head, and nobody crouches. */
    val eyesBetween = if (inEmulator) EYES_OF_A_MOUSE else EYES_BETWEEN

    /** Where the player looks on the floor of the stage. */
    val ahead get() = now.let { it ?: STRAIGHT }.toStage(Vec(0.0, 0.0, -1.0))

    /**
     * A movement of a hand that pinches from afar, on the stage. A headset sees the real hand there. The emulator moves
     * a hand that always hangs before the first look, wherever the head turns: right is then right on the screen.
     */
    fun pinched(step: Vec) = if (inEmulator) now?.toStage(step) ?: step else step

    /** None as long as the system does not know. */
    val now: Head?
        get() {
            val pose =
                try {
                    provider?.latestData?.hmdPose
                } catch (e: RuntimeException) {
                    Log.w(TAG, "the player's head is lost", e)
                    leave()
                    null
                } ?: return null
            val place = pose.position
            val at = Vec(place.x.toDouble(), place.y.toDouble(), place.z.toDouble())
            // Exactly in the middle of the floor: a place that nobody has filled in yet.
            if (at == Vec(0.0, 0.0, 0.0) || !at.x.isFinite() || !at.y.isFinite() || !at.z.isFinite()) return null
            // Where straight ahead is, on the floor. Whoever looks straight up or down has turned nowhere.
            val q = pose.rotation
            val x = -2.0 * (q.x * q.z + q.w * q.y)
            val z = -1.0 + 2.0 * (q.x * q.x + q.y * q.y)
            if (hypot(x, z) > 0.2) turn = Math.toDegrees(atan2(-x, -z))
            if (!told) Log.i(TAG, "the head is first seen at $at, turned by $turn")
            told = true
            val up = Math.toDegrees(asin((2.0 * (q.w * q.x - q.y * q.z)).coerceIn(-1.0, 1.0)))
            return Head(at, turn, up)
        }

    fun leave() {
        val last = provider ?: return
        provider = null
        try {
            last.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "the head is still followed", e)
        }
    }
}

private val STRAIGHT = Head(Vec(0.0, 0.0, 0.0), 0.0)

private val inEmulator =
    listOf(Build.HARDWARE, Build.PRODUCT, Build.MODEL, Build.FINGERPRINT, Build.DEVICE).any { name ->
        listOf("ranchu", "goldfish", "emulator", "emu64", "sdk_").any { it in name.lowercase() }
    }.also { Log.i(TAG, "eyes of ${if (it) "the emulator" else "a headset"}: ${Build.HARDWARE}, ${Build.PRODUCT}, ${Build.MODEL}") }

private const val TAG = "SixHours"

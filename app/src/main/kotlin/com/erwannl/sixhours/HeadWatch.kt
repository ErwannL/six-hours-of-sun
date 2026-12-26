package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.atan2
import kotlin.math.hypot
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
            return Head(at, turn)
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

private const val TAG = "SixHours"

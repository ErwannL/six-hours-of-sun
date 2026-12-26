package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import sixhours.Vec

/** Where the player's head is on the stage, in metres. The system only tells while a stage is open. */
class Head {
    private var provider: HMDTrackingProvider? = null
    private var told = false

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
    val at: Vec?
        get() {
            val place =
                try {
                    provider?.latestData?.hmdPose?.position
                } catch (e: RuntimeException) {
                    Log.w(TAG, "the player's head is lost", e)
                    leave()
                    null
                } ?: return null
            val at = Vec(place.x.toDouble(), place.y.toDouble(), place.z.toDouble())
            // Exactly in the middle of the floor: a place that nobody has filled in yet.
            if (at == Vec(0.0, 0.0, 0.0) || !at.x.isFinite() || !at.y.isFinite() || !at.z.isFinite()) return null
            if (!told) Log.i(TAG, "the head is first seen at $at")
            told = true
            return at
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

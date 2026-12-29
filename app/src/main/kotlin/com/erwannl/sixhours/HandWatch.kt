package com.erwannl.sixhours

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import sixhours.HAND_POINTS
import sixhours.Vec

/** Without it the system tells nothing about the hands. It asks the player itself, once the game has asked for it. */
private const val HANDS = "com.picovr.permission.HAND_TRACKING"

/** How often this looks whether the player has said yes, in seconds. */
private const val LOOKS_AGAIN = 1.0

/** The system tells of a hand many times a second. After so long without a word, or with the same one again and again, nobody sees it. */
private const val SILENT = 0.4
private const val FROZEN = 3.0

/** The joints that the shadow needs, in the order of core OwnHands.kt. */
private val JOINTS =
    listOf(
        HandJoint.Index.WRIST,
        HandJoint.Index.THUMB_METACARPAL, HandJoint.Index.THUMB_PROXIMAL, HandJoint.Index.THUMB_TIP,
        HandJoint.Index.INDEX_PROXIMAL, HandJoint.Index.INDEX_INTERMEDIATE, HandJoint.Index.INDEX_TIP,
        HandJoint.Index.MIDDLE_PROXIMAL, HandJoint.Index.MIDDLE_INTERMEDIATE, HandJoint.Index.MIDDLE_TIP,
        HandJoint.Index.RING_PROXIMAL, HandJoint.Index.RING_INTERMEDIATE, HandJoint.Index.RING_TIP,
        HandJoint.Index.LITTLE_PROXIMAL, HandJoint.Index.LITTLE_INTERMEDIATE, HandJoint.Index.LITTLE_TIP,
    )

/**
 * Where the player's bare hands are on the stage, in metres. Nothing at all without the player's leave, on a system that
 * cannot tell, and while they hold controllers.
 */
class HandWatch(private val context: Context) {
    private var provider: HandTrackingProvider? = null
    private var lost = false
    private var wait = 0.0
    private var told: HandTrackingData? = null
    private var silent = 0.0
    private var seen = false

    /** One hand: its joints as they were told last, and for how long they have been exactly the same. */
    private class Told {
        var points: List<Vec>? = null
        var same = 0.0
    }

    private val hands = List(2) { Told() }
    val left get() = hands[0].now
    val right get() = hands[1].now

    private val Told.now get() = points.takeIf { silent < SILENT && same < FROZEN }

    val allowed
        get() =
            try {
                context.checkSelfPermission(HANDS) == PackageManager.PERMISSION_GRANTED
            } catch (e: RuntimeException) {
                false
            }

    /** Whether this system has hands to ask for at all. */
    val exists
        get() =
            try {
                context.packageManager.getPermissionInfo(HANDS, 0) != null
            } catch (e: PackageManager.NameNotFoundException) {
                false
            } catch (e: RuntimeException) {
                false
            }

    /** Lets the system ask the player. Their answer is seen by [tick]. */
    fun ask(activity: Activity) =
        try {
            activity.requestPermissions(arrayOf(HANDS), 1)
        } catch (e: RuntimeException) {
            Log.w(TAG, "nobody can be asked about their hands", e)
        }

    /** Before the player's leave nothing is made: what was made without it stays without it. */
    private fun follow(seconds: Double) {
        wait -= seconds
        if (wait > 0) return
        wait = LOOKS_AGAIN
        if (!allowed) return
        try {
            provider = HandTrackingProvider().also { Log.i(TAG, "the hands: ${it.supportState}, ${it.start()}") }
        } catch (e: Exception) {
            Log.w(TAG, "nobody knows where the player's hands are", e)
            lost = true
        } catch (e: LinkageError) {
            Log.w(TAG, "this system cannot tell where the player's hands are", e)
            lost = true
        }
    }

    fun tick(seconds: Double) {
        if (lost) return
        val from = provider ?: return follow(seconds)
        silent += seconds
        hands.forEach { it.same += seconds }
        try {
            val now = from.latestData
            if (now === told) return
            told = now
            silent = 0.0
            take(hands[0], now.left)
            take(hands[1], now.right)
        } catch (e: RuntimeException) {
            Log.w(TAG, "the player's hands are lost", e)
            leave()
        }
    }

    private fun take(hand: Told, pose: HandPose?) {
        val next = pose?.points()
        if (next == hand.points) return
        hand.points = next
        hand.same = 0.0
        if (next != null && !seen) Log.i(TAG, "a hand is first seen, its wrist at ${next[0]}")
        if (next != null) seen = true
    }

    private fun HandPose.points(): List<Vec>? {
        val found = arrayOfNulls<Vec>(HAND_POINTS)
        for (joint in handJoints) {
            val i = JOINTS.indexOf(joint.index)
            if (i >= 0) found[i] = joint.position.let { Vec(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }
        }
        // The wrist in the middle of the floor is a place that nobody has filled in.
        return found.filterNotNull().takeIf { it.size == HAND_POINTS && it[0] != Vec(0.0, 0.0, 0.0) }
    }

    fun leave() {
        lost = true
        hands.forEach { it.points = null }
        val last = provider ?: return
        provider = null
        try {
            last.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "the hands are still followed", e)
        }
    }
}

private const val TAG = "SixHours"

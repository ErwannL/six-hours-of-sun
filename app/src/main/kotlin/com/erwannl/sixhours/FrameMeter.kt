package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import java.util.Locale
import sixhours.FrameCount
import sixhours.PullCount

/**
 * Counts the frames of the table or the stage while [on], and writes them to the log every ten seconds:
 * how many a second, the longest one, how long our own part of a frame takes on the main thread, and how much
 * there is to draw. After each pull of the sun it writes how fast that was, and how fast the frames were before it. These
 * are the frames of the app. The headset may show its last picture again in between.
 */
class FrameMeter(private val where: String, private val root: Entity) {
    private var since = 0L
    private var last = 0L
    private var frames = 0
    private var longest = 0L
    private var ours = 0L

    /** Our part of the frame before this one: the gap between two frames is what the first of them took. */
    private var before = 0L
    private var longestOurs = 0L

    private val pulls = PullCount()
    private var told = 0

    /** Does the [work] of one frame, and writes down how long it took. The sun is on its way in it if it is [pulled]. */
    inline fun frame(pulled: Boolean, work: () -> Unit) {
        val start = if (on) System.nanoTime() else 0L
        work()
        if (on) done(start, System.nanoTime(), pulled)
    }

    @PublishedApi
    internal fun done(start: Long, end: Long, pulled: Boolean) {
        val gap = start - last
        last = start
        val calls = Told.count - told
        told = Told.count
        // The first frame, and the first after the app was put away: that was no slow frame.
        if (since == 0L || gap > PAUSE) return begin(start)
        frames++
        pulls.frame(gap / 1e9, pulled, calls)?.let { (rest, pull) -> Log.i(LOG, "the sun was pulled, $where: ${pull.words()}. At rest before that: ${rest.words()}") }
        if (gap > LONG) Log.i(LOG, "a long frame, $where: ${gap / 1_000_000} ms, of them ours ${before / 1_000_000} ms, after \"$lastStep\"")
        before = end - start
        longest = maxOf(longest, gap)
        longestOfAll = maxOf(longestOfAll, gap)
        ours += end - start
        longestOurs = maxOf(longestOurs, end - start)
        // To count takes longer than a frame, so never while the garden comes or the sun is pulled.
        if (start - since < EVERY || Visit.onTheWay || pulled) return
        val rate = frames * 1e9 / (start - since)
        val seen = root.family().filter { it.enabledInHierarchy }
        val drawn = seen.count { it.components[ModelComponent::class.java] != null }
        Log.i(
            LOG,
            "frames, $where: %.1f a second, longest %d ms, our part %.1f ms, at most %d ms, %d entities on, %d of them meshes"
                .format(Locale.ROOT, rate, longest / 1_000_000, ours / 1e6 / frames, longestOurs / 1_000_000, seen.size, drawn),
        )
        // Counting is slow. It belongs to no frame.
        since = 0L
    }

    private fun FrameCount.words() =
        "%.1f a second for %.1f s, longest %d ms, %d late, %.0f calls each".format(Locale.ROOT, rate, seconds, (longest * 1000).toInt(), late, callsEach)

    private fun begin(start: Long) {
        since = start
        frames = 0
        longest = 0L
        ours = 0L
        longestOurs = 0L
    }

    companion object {
        /** For whoever measures. Set once, when the app starts. */
        var on = false

        /** The last thing that was done, for the log: see [Steps]. A long frame has its reason near it. */
        var lastStep = ""

        /** The longest frame of the table and the stage since somebody asked, in nanoseconds. */
        private var longestOfAll = 0L

        /** The same in milliseconds. From now on the next one is looked for. */
        fun takeLongest() = (longestOfAll / 1_000_000).also { longestOfAll = 0L }

        private const val EVERY = 10_000_000_000L
        private const val LONG = 100_000_000L
        private const val PAUSE = 5_000_000_000L
    }
}

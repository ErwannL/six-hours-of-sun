package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import java.util.Locale

/**
 * Counts the frames of the table or the stage in a debug build, and writes them to the log every ten seconds:
 * how many a second, the longest one, how long our own part of a frame takes on the main thread, and how much
 * there is to draw. These are the frames of the app. The headset may show its last picture again in between.
 */
class FrameMeter(private val where: String, private val root: Entity) {
    private var since = 0L
    private var last = 0L
    private var frames = 0
    private var longest = 0L
    private var ours = 0L
    private var longestOurs = 0L

    /** Does the [work] of one frame, and writes down how long it took. */
    inline fun frame(work: () -> Unit) {
        val start = if (on) System.nanoTime() else 0L
        work()
        if (on) done(start, System.nanoTime())
    }

    @PublishedApi
    internal fun done(start: Long, end: Long) {
        val gap = start - last
        last = start
        // The first frame, and the first after the app was put away: that was no slow frame.
        if (since == 0L || gap > PAUSE) return begin(start)
        frames++
        longest = maxOf(longest, gap)
        ours += end - start
        longestOurs = maxOf(longestOurs, end - start)
        if (start - since < EVERY) return
        val rate = frames * 1e9 / (start - since)
        val seen = root.family().filter { it.enabledInHierarchy }
        val drawn = seen.count { it.components[ModelComponent::class.java] != null }
        Log.i(
            "SixHours",
            "frames, $where: %.1f a second, longest %d ms, our part %.1f ms, at most %d ms, %d entities on, %d of them meshes"
                .format(Locale.ROOT, rate, longest / 1_000_000, ours / 1e6 / frames, longestOurs / 1_000_000, seen.size, drawn),
        )
        // Counting is slow. It belongs to no frame.
        since = 0L
    }

    private fun begin(start: Long) {
        since = start
        frames = 0
        longest = 0L
        ours = 0L
        longestOurs = 0L
    }

    companion object {
        /** Only for a build that can be debugged. Set once, when the app starts. */
        var on = false

        private const val EVERY = 10_000_000_000L
        private const val PAUSE = 5_000_000_000L
    }
}

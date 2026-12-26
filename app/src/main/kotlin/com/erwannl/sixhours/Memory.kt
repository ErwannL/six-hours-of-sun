package com.erwannl.sixhours

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * How much memory the headset has left. When there is none, Android closes the app without a word, most likely right
 * after the headset was switched on. So what nobody has asked for yet waits while memory is [short].
 */
object Memory {
    private var manager: ActivityManager? = null
    private var last = false

    fun watch(context: Context) {
        manager = context.getSystemService(ActivityManager::class.java)
    }

    val short: Boolean
        get() {
            val now = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(now) ?: return false
            val (swap, free) = swap()
            val short = now.lowMemory || isShort(now.availMem, now.threshold) || isSwapShort(swap, free)
            if (short != last) {
                val state = if (short) "short" else "there again"
                Log.i("SixHours", "memory is $state: ${now.availMem.mega} MB free, Android closes apps at ${now.threshold.mega} MB; ${free / 1000} of ${swap / 1000} MB of swap free")
            }
            last = short
            return short
        }

    /**
     * Whether the headset was switched on just now. Everything else starts then too, and until this app is on show it
     * is among the first that Android closes, even if there still was memory a few seconds before.
     */
    val justStarted
        get() = isJustStarted(SystemClock.elapsedRealtime())
}

/** The emulator is ready after half a minute, and its memory is at its shortest in the half minute after that. */
internal fun isJustStarted(sinceStart: Long) = sinceStart < 75_000

/** All the swap there is and how much of it is free, in kilobytes. Nothing, if the system does not tell. */
private fun swap(): Pair<Long, Long> =
    try {
        swapIn(File("/proc/meminfo").readLines())
    } catch (e: IOException) {
        0L to 0L
    }

internal fun swapIn(lines: List<String>): Pair<Long, Long> {
    fun of(name: String) = lines.firstOrNull { it.startsWith("$name:") }?.filter(Char::isDigit)?.toLongOrNull() ?: 0L
    return of("SwapTotal") to of("SwapFree")
}

/**
 * Android starts to close apps when less than a tenth of the swap is free, however much memory it says is available.
 * In the emulator that is so for the first minute after it was started.
 */
internal fun isSwapShort(all: Long, free: Long) = all > 0 && free * 5 < all

private val Long.mega
    get() = this / 1_000_000

/** Room for the largest model with all its pictures while they are being unpacked, in bytes. */
internal const val ONE_MORE_MODEL = 96_000_000L

/** Whether one more model could bring the [free] memory down to the [threshold] at which Android closes apps. */
internal fun isShort(free: Long, threshold: Long) = free < threshold + ONE_MORE_MODEL

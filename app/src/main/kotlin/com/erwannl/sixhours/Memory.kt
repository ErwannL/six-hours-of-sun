package com.erwannl.sixhours

import android.app.ActivityManager
import android.content.Context
import android.util.Log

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
            val short = now.lowMemory || isShort(now.availMem, now.threshold)
            if (short != last) Log.i("SixHours", "memory is ${if (short) "short" else "there again"}: ${now.availMem.mega} MB free, Android closes apps at ${now.threshold.mega} MB")
            last = short
            return short
        }
}

private val Long.mega
    get() = this / 1_000_000

/** Room for the largest model with all its pictures while they are being unpacked, in bytes. */
internal const val ONE_MORE_MODEL = 96_000_000L

/** Whether one more model could bring the [free] memory down to the [threshold] at which Android closes apps. */
internal fun isShort(free: Long, threshold: Long) = free < threshold + ONE_MORE_MODEL

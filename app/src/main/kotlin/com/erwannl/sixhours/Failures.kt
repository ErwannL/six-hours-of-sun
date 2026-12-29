package com.erwannl.sixhours

import android.util.Log
import kotlinx.coroutines.CancellationException

/** Everything the app writes to the log: adb logcat -s SixHours */
internal const val LOG = "SixHours"

/**
 * Does [work] that the app can live without. If it fails, the log says what is [missing] and the player goes on.
 * Whoever is told to stop still stops: that is no failure.
 */
internal inline fun orElseMissing(missing: String, work: () -> Unit) {
    try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(LOG, missing, e)
    }
}

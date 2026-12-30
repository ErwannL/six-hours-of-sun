package com.erwannl.sixhours

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether the player is with the app. The table and each stage have an activity of their own, and one of them may well rest
 * while another is in use: only all of them together tell.
 */
object AppSeen : Application.ActivityLifecycleCallbacks {
    private val parts by lazy { PartsSeen<Activity>(MainScope()) }

    val hidden
        get() = parts.hidden

    val paused
        get() = parts.paused

    fun watch(app: Application) = app.registerActivityLifecycleCallbacks(this)

    /** The player has a hand on the garden: so it is seen, whatever the system said last. */
    fun touched() = parts.touched()

    override fun onActivityStarted(activity: Activity) = parts.started(activity)

    override fun onActivityResumed(activity: Activity) = parts.resumed(activity)

    override fun onActivityPaused(activity: Activity) = parts.paused(activity)

    override fun onActivityStopped(activity: Activity) = parts.stopped(activity)

    override fun onActivityDestroyed(activity: Activity) = parts.gone(activity)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}

/** What the system tells of all parts of an app together. It knows nothing of the headset, so that tests can play the system. */
class PartsSeen<T>(private val scope: CoroutineScope, private val between: Long = BETWEEN) {
    /** None of it is on show. */
    var hidden by mutableStateOf(false)
        private set

    /** None of it is in use, for longer than it takes to go from one part of it to the next. */
    var paused by mutableStateOf(false)
        private set

    private val shown = mutableSetOf<T>()
    private val used = mutableSetOf<T>()
    private var pausing: Job? = null

    /** A part that comes back is seen, even if another one gets the focus and this one never does. */
    fun started(part: T) {
        shown += part
        hidden = false
        seen()
    }

    fun resumed(part: T) {
        used += part
        seen()
    }

    private fun seen() {
        pausing?.cancel()
        paused = false
    }

    fun touched() {
        if (hidden) hidden = false
        if (paused) paused = false
    }

    fun paused(part: T) {
        used -= part
        if (used.isNotEmpty()) return
        pausing?.cancel()
        pausing = scope.launch {
            delay(between)
            paused = true
        }
    }

    fun stopped(part: T) {
        shown -= part
        hidden = shown.isEmpty()
    }

    /** One that the system destroys without a word before counts no longer. */
    fun gone(part: T) {
        if (part in used) paused(part)
        if (part in shown) stopped(part)
    }
}

/** In milliseconds. */
private const val BETWEEN = 400L

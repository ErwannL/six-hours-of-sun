package com.erwannl.sixhours

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether the player is with the app. The table and each stage have an activity of their own, and one of them may well rest
 * while another is in use: only all of them together tell.
 */
object AppSeen : Application.ActivityLifecycleCallbacks {
    /** None of it is on show. */
    var hidden by mutableStateOf(false)
        private set

    /** None of it is in use, for longer than it takes to go from one part of it to the next. */
    var paused by mutableStateOf(false)
        private set

    private val shown = mutableSetOf<Activity>()
    private val used = mutableSetOf<Activity>()
    private val scope = MainScope()
    private var pausing: Job? = null

    fun watch(app: Application) = app.registerActivityLifecycleCallbacks(this)

    override fun onActivityStarted(activity: Activity) {
        shown += activity
        hidden = false
    }

    override fun onActivityResumed(activity: Activity) {
        used += activity
        pausing?.cancel()
        paused = false
    }

    override fun onActivityPaused(activity: Activity) {
        used -= activity
        if (used.isNotEmpty()) return
        pausing?.cancel()
        pausing = scope.launch {
            delay(BETWEEN)
            paused = true
        }
    }

    override fun onActivityStopped(activity: Activity) {
        shown -= activity
        hidden = shown.isEmpty()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    override fun onActivityDestroyed(activity: Activity) {}
}

/** In milliseconds. */
private const val BETWEEN = 400L

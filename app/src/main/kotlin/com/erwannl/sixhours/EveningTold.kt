package com.erwannl.sixhours

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What the table tells the stage of the evening, frame by frame, and what it hears back. After the app was opened once more
 * there can be two tables for a while, and the old one may go long after the new one has begun: only the last to begin counts.
 */
class EveningTold(private val clock: () -> Long = System::nanoTime) {
    private var by: Any? by mutableStateOf(null)

    /** Whether there is a table that brings the evening: see [roomTakesHour]. */
    val ready
        get() = by != null

    /** The evening in the room, from 0 to 1, and how much of its look is [left] while it goes out. */
    var evening = 0.0
        private set
    var left = 1.0
        private set

    /** So much evening is wanted that no stage should wait for a quiet moment. */
    var near = false
        private set
    var dusky by mutableStateOf(false)
        private set

    private var at: Long? = null
    private var still = 0.0

    /** Whether the table still says so. One that the system has put away gets no frames: nobody may be left in its dusk. */
    val heard
        get() = at.let { it != null && clock() - it < SILENT * 1_000_000 }

    fun begins(table: Any) {
        by = table
        nothing()
    }

    /** The sun says how much evening there should be, [aim], and so much there is [now]. */
    fun says(table: Any, aim: Double, now: Double, left: Double) {
        if (by !== table) return
        at = clock()
        near = aim > NEAR
        evening = now
        this.left = left
        dusky = now > 0
    }

    fun ends(table: Any) {
        if (by !== table) return
        by = null
        nothing()
    }

    private fun nothing() {
        at = null
        near = false
        evening = 0.0
        left = 1.0
        dusky = false
        still = 0.0
    }

    /** The stage has had a frame. */
    fun drawn() {
        still = 0.0
    }

    /** One frame of the table. True if the stage that is [wanted] has had none for too long, while the table had many. */
    fun stands(seconds: Double, wanted: Boolean): Boolean {
        still = if (wanted) still + seconds else 0.0
        return still > STANDS_STILL
    }
}

/** For so long the table may say nothing before the dusk goes, in milliseconds. A long frame is no silence. */
private const val SILENT = 700L

/** For so long the stage may have no frame while the table has its own, in seconds. */
private const val STANDS_STILL = 1.0

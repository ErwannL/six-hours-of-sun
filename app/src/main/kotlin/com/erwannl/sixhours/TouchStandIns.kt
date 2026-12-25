package com.erwannl.sixhours

// Stand-in for what the Game class gets on another branch. Delete this file when the two are merged:
// the member of Game then answers the same call.

/** A move worth trying: put [thingId] at ([x], [z]), turned or not. */
data class Hint(val thingId: String, val x: Double, val z: Double, val turned: Boolean)

val Game.hint: Hint?
    get() = null

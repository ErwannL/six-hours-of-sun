package com.erwannl.sixhours

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import sixhours.Garden
import sixhours.Kind
import sixhours.Thing
import sixhours.distance

/** How dark it gets where a thing meets the grass, and from how far that is seen, in metres. */
private const val DARKEST = 0.55
private const val HIGH_WALL = 0.55
private const val LOW_WALL = 0.24
private const val TRUNK = 0.17

/** So much lighter, darker or yellower some patches of the lawn are. The light of the day makes far more of a difference. */
private const val PATCHY = 0.05

/**
 * How much of the sky a spot misses because something stands right beside it: 0 on the open lawn, [DARKEST] at a wall.
 * The sun has no part in it. Without it a house looks as if somebody had put it down for a moment. Beds have none: the
 * lawn is not painted again when one is moved, and a dark patch would stay where it was.
 */
fun Garden.nook(x: Double, z: Double): Double {
    var light = 1.0
    for (it in casting) light *= 1 - it.nook(x, z)
    return 1 - light
}

private fun Thing.nook(x: Double, z: Double): Double {
    val far = if (kind == Kind.TREE) hypot(x - this.x, z - this.z) - TRUNK else distance(x, z)
    val reach = if (kind == Kind.HOUSE || kind == Kind.SHED) HIGH_WALL else LOW_WALL
    if (far >= reach) return 0.0
    val near = 1 - far.coerceAtLeast(0.0) / reach
    return DARKEST * near * near
}

/** Clover makes a lawn darker here, and moss and dry spots lighter there: from -[PATCHY] to [PATCHY]. */
fun patch(x: Double, z: Double): Double {
    val a = sin(x * 1.9 + 1.7 * sin(z * 1.3 + 0.6)) * cos(z * 2.3 + 1.4 * sin(x * 1.1))
    val b = sin(x * 5.3 + 2.1 * sin(z * 4.1)) * cos(z * 6.1 + 1.9 * sin(x * 3.7 + 1.0))
    return PATCHY * (0.65 * a + 0.35 * b)
}

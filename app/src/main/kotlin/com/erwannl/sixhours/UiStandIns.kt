package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan
import sixhours.Crop
import sixhours.JUNE
import sixhours.Kind
import sixhours.Level
import sixhours.Sun

// Stand-ins for what Game and Level get on another branch. Delete this file when the two are merged:
// their members then answer the same calls.

/** A move worth trying: put [thingId] at ([x], [z]), turned or not. */
data class Hint(val thingId: String, val x: Double, val z: Double, val turned: Boolean)

val Game.hint: Hint?
    get() = null

suspend fun Game.hint() {}

fun Game.clearHint() {}

val Game.moves: Int
    get() = 0

/** From 0, not solved yet, to 3. */
fun Game.stars(level: Int): Int = if (level < levelIndex || (level == levelIndex && solved)) 3 else 0

/** The fewest moves the level was solved in. */
fun Game.best(level: Int): Int? = null

fun Game.unlocked(level: Int): Boolean = level <= levelIndex + 1

/**
 * Something true about the sun in this garden, true enough to check on the table. The numbers come from
 * the same sun as the game's, so a garden with another place or date gets its own.
 */
val Level.fact: String
    get() {
        val level = this
        val city = level.place.label.substringBefore(",")
        val season = level.seasons.first()
        val sun = Sun(level.place.latitude, season.dayOfYear)
        val noon = noonHeight(sun)
        fun degrees(angle: Double) = "${Math.toDegrees(angle).roundToInt()}°"
        val equinox = abs(sun.dayLength - 12) < 0.15
        val fern = level.garden.beds.any { it.crop == Crop.FERN }
        return when {
            level.seasons.size > 1 -> {
                val last = Sun(level.place.latitude, level.seasons.last().dayOfYear)
                "From ${season.label} to ${level.seasons.last().label}, the noon sun over $city goes from ${degrees(noon)} to " +
                    "${degrees(noonHeight(last))} high, and the day from ${oneDigit(sun.dayLength)} to ${oneDigit(last.dayLength)} hours."
            }
            level.place.latitude < -24 ->
                "South of the tropics the noon sun stands in the north. In $city, a sunny wall is one that faces north."
            equinox && level.place.latitude > 50 -> {
                val june = noonHeight(Sun(level.place.latitude, JUNE.dayOfYear))
                "On ${season.label} the sun over $city reaches only ${degrees(noon)} at noon. In June it climbs to ${degrees(june)}. " +
                    "A shadow is ${oneDigit(tan(june) / tan(noon))} times longer now."
            }
            equinox && fern ->
                "Around ${season.label} the sun rises due east and sets due west, wherever you live, and day and night are almost equal."
            else -> {
                val tallest = level.garden.things.filter { it.kind != Kind.BED && it.kind != Kind.TREE }.maxByOrNull { it.kind.height }
                val height = tallest?.kind?.height ?: 1.0
                val name = tallest?.kind?.label?.lowercase() ?: "post"
                val shadow = oneDigit(height / tan(noon))
                "On ${season.label} the sun over $city stands ${degrees(noon)} high at noon. " +
                    "The ${oneDigit(height)} m $name then throws a shadow of $shadow m, its shortest of the day."
            }
        }
    }

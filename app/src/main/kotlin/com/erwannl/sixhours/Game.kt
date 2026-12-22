package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sixhours.BedDay
import sixhours.Garden
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Season
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec

/** What the player sees and can change. The garden's rules live in the core module. */
class Game {
    var levelIndex by mutableIntStateOf(0)
        private set

    val level by derivedStateOf { LEVELS[levelIndex] }

    var season: Season by mutableStateOf(LEVELS[0].seasons[0])

    var garden by mutableStateOf(LEVELS[0].garden)
        private set

    /** Solar time, always between sunrise and sunset. */
    var hour by mutableDoubleStateOf(10.0)
        private set

    /** How far the table is turned, in degrees. It always grows, so the table keeps its direction. */
    var tableTurn by mutableFloatStateOf(seenFrom(LEVELS[0].garden))
        private set

    val sun by derivedStateOf { Sun(level.place.latitude, season.dayOfYear) }

    /** Each bed's day, on every date that counts. */
    val days: Map<Season, List<Pair<Thing, BedDay>>> by derivedStateOf {
        level.seasons.associateWith { season ->
            val sun = Sun(level.place.latitude, season.dayOfYear)
            garden.beds.map { it to BedDay(garden, it, sun) }
        }
    }

    val solved by derivedStateOf {
        days.values.flatten().all { (bed, day) -> day.hours in bed.crop!!.hours }
    }

    val isLast by derivedStateOf { levelIndex == LEVELS.lastIndex }

    fun open(index: Int) {
        levelIndex = index
        tableTurn = seenFrom(level.garden)
        season = level.seasons[0]
        restart()
    }

    fun restart() {
        garden = level.garden
        showHour(10.0)
    }

    fun showHour(value: Double) {
        hour = value.coerceIn(sun.sunrise, sun.sunset)
    }

    fun show(season: Season) {
        this.season = season
        showHour(hour)
    }

    fun turnTable() {
        tableTurn += 90f
    }

    fun dragSun(towards: Vec) = showHour(sun.hourNearest(towards))

    fun move(id: String, x: Double, z: Double) {
        garden = garden.move(id, x, z)
    }

    fun turn(id: String) {
        garden = garden.turn(id)
    }
}

/** Puts the house at the back of the table, so that it never hides the beds behind it. */
private fun seenFrom(garden: Garden): Float {
    val house = garden.things.firstOrNull { it.kind == Kind.HOUSE } ?: return 0f
    return if (house.z > 0) 150f else -30f
}

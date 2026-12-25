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
import sixhours.History
import sixhours.Level
import sixhours.LEVELS
import sixhours.Season
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec
import sixhours.bestTurn
import sixhours.restore
import sixhours.save

/** What the player sees and can change. The garden's rules live in the core module. */
class Game {
    var levelIndex by mutableIntStateOf(0)
        private set

    val level by derivedStateOf { LEVELS[levelIndex] }

    var season: Season by mutableStateOf(LEVELS[0].seasons[0])

    private var history by mutableStateOf(History(LEVELS[0].garden))

    val garden
        get() = history.garden

    val canUndo
        get() = history.canUndo

    /** Solar time, always between sunrise and sunset. */
    var hour by mutableDoubleStateOf(10.0)
        private set

    /** How far the table is turned, in degrees. It always grows, so the table keeps its direction. */
    var tableTurn by mutableFloatStateOf(bestTurn(LEVELS[0]))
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

    /** The beds that are happy, on each date. */
    val happy by derivedStateOf {
        days.flatMap { (season, beds) ->
                beds.filter { (bed, day) -> day.hours in bed.crop!!.hours }.map { season to it.first.id }
            }
            .toSet()
    }

    /** The beds that are happy on the date on show. */
    val happyNow by derivedStateOf {
        happy.filter { it.first == season }.map { it.second }.toSet()
    }

    /** Whether the player has a thing in hand, and wants to know where the light is. */
    var placing by mutableStateOf(false)
        private set

    var soundOn by mutableStateOf(true)

    val isLast by derivedStateOf { levelIndex == LEVELS.lastIndex }

    /** Opens a level, with its things where [garden] has them. */
    fun open(index: Int, garden: Garden = LEVELS[index].garden) {
        levelIndex = index
        tableTurn = bestTurn(level)
        season = level.seasons[0]
        history = History(garden)
        showHour(10.0)
    }

    fun saved() = save(level, garden)

    /** Goes back to the garden that was [saved], or to the first one. */
    fun resume(text: String?) {
        val (level, garden) = text?.let(::restore) ?: return open(0)
        open(LEVELS.indexOf(level), garden)
    }

    fun restart() {
        history = history.change(level.garden)
        showHour(10.0)
    }

    fun undo() {
        history = history.undo()
    }

    /** Everything that moves between [grab] and [release] is taken back in one go. */
    fun grab(placing: Boolean) {
        this.placing = placing
        history = history.grab()
    }

    fun release() {
        placing = false
        history = history.release()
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

    /** For a hand that turns the table by its edge. */
    fun turnTableTo(degrees: Float) {
        tableTurn = degrees
    }

    /** [hand] and [eye] are measured from the middle of the plot, in lengths of the sun's path. */
    fun dragSun(hand: Vec, eye: Vec) = showHour(sun.follow(hand, hour, eye))

    fun move(id: String, x: Double, z: Double) {
        history = history.change(garden.move(id, x, z))
    }

    fun turn(id: String) {
        history = history.change(garden.turn(id))
    }
}

private fun bestTurn(level: Level) = level.garden.bestTurn(TIP, level.place.latitude).toFloat()

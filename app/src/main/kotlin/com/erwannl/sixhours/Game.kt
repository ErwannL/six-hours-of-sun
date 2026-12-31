package com.erwannl.sixhours

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import sixhours.BedDay
import sixhours.Crop
import sixhours.DayCount
import sixhours.Fares
import sixhours.Garden
import sixhours.Heard
import sixhours.Hint
import sixhours.History
import sixhours.Kind
import sixhours.Leaves
import sixhours.LATITUDES
import sixhours.LAST_LETTER
import sixhours.LEVELS
import sixhours.Letter
import sixhours.Level
import sixhours.MOST_THINGS
import sixhours.OwnGarden
import sixhours.Place
import sixhours.Progress
import sixhours.OnHisWall
import sixhours.Season
import sixhours.Solver
import sixhours.Sun
import sixhours.Thing
import sixhours.ToRead
import sixhours.Vec
import sixhours.add
import sixhours.bestTurn
import sixhours.fares
import sixhours.found
import sixhours.has
import sixhours.Landing
import sixhours.Spot
import sixhours.landing
import sixhours.leastMoves
import sixhours.leavesRoom
import sixhours.leavesSeat
import sixhours.letterOf
import sixhours.remove
import sixhours.restore
import sixhours.save
import sixhours.scoreOf
import sixhours.seatShaded
import sixhours.turning

/** Comes after the last level: the garden the player makes. */
private val OWN = LEVELS.size

/** Words that [Game.progress] writes about the days in a garden without numbers: that the hints told, and, in an older version, that all is known. */
private const val TOLD = "told"
private const val SEEN = "true"

/** How low a bed hangs that does not tell how much it misses: see [Game.faresNow]. */
private const val UNKNOWN = 0.4

/** What the player sees and can change. The garden's rules live in the core module. */
class Game {
    var levelIndex by mutableIntStateOf(0)
        private set

    /** Whether the player's own garden is open, the one without a goal. */
    val own
        get() = levelIndex == OWN

    /** Where and when the player's own garden is, and what stood in it when it was left. */
    private var mine by mutableStateOf(OwnGarden())

    private var done by mutableStateOf(Progress())

    val level: Level by derivedStateOf { if (own) mine.level else LEVELS[levelIndex] }

    var season: Season by mutableStateOf(LEVELS[0].seasons[0])

    private var history by mutableStateOf(History(LEVELS[0].garden))

    val garden
        get() = history.garden

    val canUndo
        get() = history.canUndo

    /** What [undo] would give, if there is something to take back. */
    val previous
        get() = history.previous

    /** The changes made since the garden was opened or put back, less those taken back. */
    val moves
        get() = history.moves

    /** Something worth doing, if the player asked and has not done it yet. */
    var hint: Hint? by mutableStateOf(null)
        private set

    /** Whether the player asked again, for the place too. Until then the hint only says what is wrong. */
    var placeShown by mutableStateOf(false)
        private set

    private var solver: Pair<Level, Solver>? = null
    private val thinking = Mutex()

    /** Solar time, always between sunrise and sunset. Where the sun never sets it goes round the clock. */
    var hour by mutableDoubleStateOf(10.0)
        private set

    /** The same for what is read: words and pages are drawn again some times a second while the sun moves, and not in every frame. See [readHour]. */
    var hourRead by mutableDoubleStateOf(10.0)
        private set

    /** And for the pages, which stand still for as long as they have stepped aside and nobody sees them. */
    var hourOnPage by mutableDoubleStateOf(10.0)
        private set

    private val onSun = ToRead(1 / 12.0)
    private val onPage = ToRead(1 / 30.0)

    /** For whoever has frames, in each of them. The [pages] can be seen, or not. */
    fun readHour(seconds: Double, pages: Boolean) {
        onSun.tick(hour, hourRead, seconds)?.let { hourRead = it }
        if (pages) onPage.tick(hour, hourOnPage, seconds)?.let { hourOnPage = it }
    }

    /** Whether the sun has just set. Where it never does there is no evening. */
    val evening
        get() = !sun.neverSets && hour > sun.sunset - 0.01

    /** How far the table is turned, in degrees. It always grows, so the table keeps its direction. */
    var tableTurn by mutableFloatStateOf(LEVELS[0].garden.bestTurn(TIP, LEVELS[0].place.latitude).toFloat())
        private set

    val sun by derivedStateOf { Sun(level.place.latitude, season.dayOfYear) }

    /** Each bed's day, on every date that counts. */
    val days: Map<Season, List<Pair<Thing, BedDay>>> by derivedStateOf { daysOf(garden) }

    private fun daysOf(garden: Garden) = level.seasons.associateWith { dayOf(garden, it) }

    private fun dayOf(garden: Garden, season: Season): List<Pair<Thing, BedDay>> {
        val sun = Sun(level.place.latitude, season.dayOfYear)
        return garden.beds.map { it to BedDay(garden, it, sun) }
    }

    /**
     * Each bed's day on the date on show. That may be one that does not count here: the last scene shows the first garden in
     * her summer. So whoever wants the day on show asks this, and not [days].
     */
    val daysNow: List<Pair<Thing, BedDay>> by derivedStateOf { days[season] ?: dayOf(garden, season) }

    /** In a garden without numbers: the days that the player has spent with its beds. */
    var dayCount by mutableStateOf(DayCount())
        private set

    /** What [restart] put away of them, and the garden that they belong to, for whoever takes that back. */
    private var putAway: Pair<Garden, DayCount>? = null

    /** Whether this is a garden without numbers that is not solved: nobody may say how many hours the beds get. */
    val uncounted by derivedStateOf { level.byEye && !(dayCount.knows(garden) && allHappy) }

    private val allHappy by derivedStateOf { days.values.flatten().all { (bed, day) -> day.hours in bed.crop!!.hours } }

    /** What a day with [bed] has shown, where it stands now. Null as long as there was none. */
    fun fares(bed: Thing): Mood? =
        daysNow.firstOrNull { it.first == bed && dayCount.knows(bed) }?.let { (_, day) -> Mood.of(bed.crop!!, day.hours) }

    /** The bed that still waits for the player's day, if this is a garden that asks for one. */
    val bedToLive: Thing?
        get() = if (level.byEye) garden.beds.firstOrNull { !dayCount.knows(it) } else null

    /** The sun has set on a player in the place of the bed [id]: now they know how it fares. False if they did before. */
    fun dayLived(id: String): Boolean {
        val bed = garden.beds.firstOrNull { it.id == id } ?: return false
        if (!level.byEye || dayCount.knows(bed)) return false
        dayCount = dayCount.passed(bed, isHappy(bed), level.garden)
        onlyShadows = false
        settle()
        return true
    }

    private fun isHappy(bed: Thing) = days.values.flatten().filter { it.first == bed }.all { (_, day) -> day.hours in bed.crop!!.hours }

    /** The whole day has gone by on the table. It tells nothing there, unless the hints have already said that all is well. */
    fun dayAtTable() {
        if (!uncounted || placing) return
        if (!nothingToMove) return let { onlyShadows = true }
        dayCount = DayCount(dayCount.wrong, dayCount.lived + garden.beds.associateWith(::isHappy), told = true)
        settle()
    }

    /** Whether the page has to say that a day at the table shows only shadows here. Until the next change. */
    var onlyShadows by mutableStateOf(false)
        private set

    /** Whether somebody guards the thing [id] at this hour: it cannot be moved now. */
    fun guarded(id: String?) = level.nap?.guards(id, hour) == true

    /** Whether the player has shade at noon on their own chair, or does not ask for it. */
    val seatShaded by derivedStateOf { level.seatShaded(garden) }

    /** Never while a thing is in hand: brushing past a good spot is not solving. One's own garden has no goal. */
    val solved by derivedStateOf {
        !own && !placing && !uncounted && seatShaded && allHappy
    }

    /** The beds that look happy, on each date. Without numbers they too show only what the player knows, and until then look as they did last. */
    val happy by derivedStateOf {
        if (level.byEye) garden.beds.filter(dayCount::looks).map { season to it.id }.toSet()
        else days.flatMap { (season, beds) ->
                beds.filter { (bed, day) -> day.hours in bed.crop!!.hours }.map { season to it.first.id }
            }
            .toSet()
    }

    /** What each bed looks like on the date on show. Without numbers it tells no more than the player knows. */
    val faresNow: Map<String, Fares> by derivedStateOf {
        daysNow.associate { (bed, day) ->
            bed.id to
                if (!level.byEye) bed.crop!!.fares(day.hours)
                else if (dayCount.looks(bed)) Fares(Leaves.WELL)
                else Fares(if (fares(bed) == Mood.TOO_MUCH) Leaves.DRY else Leaves.PALE, UNKNOWN)
        }
    }

    /** The beds that are happy on the date on show. */
    val happyNow by derivedStateOf {
        if (level.byEye) happy.filter { it.first == season }.map { it.second }.toSet()
        else daysNow.filter { (bed, day) -> day.hours in bed.crop!!.hours }.map { it.first.id }.toSet()
    }

    /** Whether the player has a thing in hand, and wants to know where the light is. */
    var placing by mutableStateOf(false)
        private set

    /** What that is. */
    var carried: String? = null
        private set

    /** Whether the player has anything in hand: a thing, the sun or the edge of the table. */
    var holding by mutableStateOf(false)
        private set

    /** The bed in hand, if it is one. */
    var heldBed by mutableStateOf<String?>(null)
        private set

    var heard by mutableStateOf(Heard.EVERYTHING)

    /** Whether the player has ever been in the place of a bed. Until then a solved garden offers it: see [bedToOffer]. */
    var satInBed by mutableStateOf(false)

    /** Whether the player has ever turned the table. Until then the page says how, in the first two gardens. */
    var turnedTable by mutableStateOf(false)

    /** The bed whose place the page offers when all are happy, once. With two dates there is no room for it. */
    val bedToOffer: Thing?
        get() = if (satInBed || touring || own || !solved || level.seasons.size > 1 || sun.dayLength == 0.0) null else garden.beds.firstOrNull { it.crop != null }

    /** The letter that came with the garden. The player's own garden has none on its page. */
    val letter: Letter?
        get() = if (own) null else letterOf(level)

    /** Whether that letter lies open beside the garden. */
    var reading by mutableStateOf(false)
        private set

    /** The letters the player can read again, in the order of the story. */
    val found: List<Letter> by derivedStateOf { done.found }

    /** Whether every garden is solved and the player does not know yet what comes after. */
    val lastLetterWaits by derivedStateOf { done.has(LAST_LETTER) && LAST_LETTER.garden !in done.letters }

    /** Whether her answer lies open there. */
    var answering by mutableStateOf(false)
        private set

    /** The garden was solved just now, and she writes back. */
    fun answerComes() {
        // On a short visit the page says what is next, and no letter lies over it.
        answering = solved && letter != null && !visiting
    }

    fun openLetter() {
        reading = letter != null
    }

    /** Going on with the garden puts the letter away too, so that it never has to be dismissed. */
    fun putLetterAway() {
        answering = false
        if (!reading) return
        reading = false
        letter?.let(::read)
    }

    fun read(letter: Letter) {
        done = done.read(letter)
    }

    /** A letter opens its garden, but only until it has been read. */
    private fun letterArrives() {
        answering = false
        // Of all the gardens of the tour, only the first gives the time to read: see [openLetter].
        reading = !solved && !touring && letter?.let { it.garden !in done.letters } ?: false
    }

    val isLast by derivedStateOf { levelIndex >= LEVELS.lastIndex }

    /** Opens a level, with its things where [garden] has them. */
    fun open(index: Int, garden: Garden = LEVELS[index].garden) {
        keepOwn()
        show(index, garden)
        done = done.opened(level)
    }

    /** Opens the player's own garden as it was left. */
    fun openOwn() {
        keepOwn()
        show(OWN, mine.garden)
    }

    private fun show(index: Int, garden: Garden) {
        levelIndex = index
        dropped()
        clearHint()
        solver = null
        dayCount = DayCount()
        putAway = null
        onlyShadows = false
        season = level.seasons[0]
        history = History(garden, if (own) 0 else level.leastMoves(garden))
        // The nearest of all the turns that look the same, or the table spins to unwind.
        val best = garden.bestTurn(TIP, level.place.latitude).toFloat()
        tableTurn = best + 360 * ((tableTurn - best) / 360).roundToInt()
        showHour(10.0)
        letterArrives()
    }

    /** All that is the player's and that the tour would change. */
    private class Kept(
        val levelIndex: Int,
        val mine: OwnGarden,
        val done: Progress,
        val season: Season,
        val history: History,
        val dayCount: DayCount,
        val putAway: Pair<Garden, DayCount>?,
        val hint: Hint?,
        val placeShown: Boolean,
        val reading: Boolean,
        val answering: Boolean,
        val hour: Double,
        val tableTurn: Float,
        val saved: String,
        val progress: String,
        val byHand: Boolean,
    )

    /** The player's game, while the tour plays with this one. */
    private var kept: Kept? by mutableStateOf(null)

    val touring
        get() = kept != null

    /** Whether it is the player who plays meanwhile: see [ShortVisit]. */
    val visiting
        get() = kept?.byHand == true

    /** The player's own garden, while a tour or a visit has another one on show. */
    val waiting: Pair<Garden, Place>?
        get() = kept?.run { history.garden to (if (levelIndex == OWN) mine.level else LEVELS[levelIndex]).place }

    /** Where the father's chair was given its shade, if it was. See FathersChair.kt. */
    val chairPlace: Pair<Double, Double>?
        get() = done.chair

    /** Who was found on the wall behind the house. See ShadowGarden.kt. */
    val shadowsFound
        get() = done.shadows

    fun shadowFound(who: OnHisWall) {
        done = done.copy(shadows = done.shadows + who)
    }

    /** Where it was left without, in which garden. This is not written down. */
    var chairLeft: Pair<Garden, Pair<Double, Double>>? = null

    fun chairStands(at: Pair<Double, Double>) {
        done = done.copy(chair = at)
    }

    /** The number of the garden on show, for whoever watches it change. The tour's gardens are not the player's. */
    val page
        get() = if (touring) -1 - levelIndex else levelIndex

    /** Puts the player's game aside, for a tour or, [byHand], for a short visit. Whatever happens until [endTour] leaves no trace, not even in [saved] and [progress]. */
    fun startTour(byHand: Boolean = false) {
        if (touring) return
        // Something in hand is put down first, as when the table closes.
        if (inHand != null) release()
        kept = Kept(levelIndex, mine, done, season, history, dayCount, putAway, hint, placeShown, reading, answering, hour, tableTurn, saved(), progress(), byHand)
        // It waits with the rest of the player's game.
        putLetterAway()
    }

    fun endTour() {
        val before = kept ?: return
        kept = null
        dropped()
        solver = null
        levelIndex = before.levelIndex
        mine = before.mine
        done = before.done
        season = before.season
        history = before.history
        dayCount = before.dayCount
        putAway = before.putAway
        hint = before.hint
        placeShown = before.placeShown
        reading = before.reading
        answering = before.answering
        hour = before.hour
        tableTurn = before.tableTurn
    }

    private fun keepOwn() {
        if (own) mine = mine.copy(garden = garden)
    }

    fun saved(): String = kept?.saved ?: if (own) mine.copy(garden = garden).save() else save(level, garden)

    /** Goes back to the garden that was [saved], or to the first one. */
    fun resume(text: String?) {
        val left = text?.let(OwnGarden::restore)
        if (left != null) {
            mine = left
            show(OWN, left.garden)
            return
        }
        val (level, garden) = text?.let(::restore) ?: return open(0)
        open(LEVELS.indexOf(level), garden)
        recount()
    }

    /** What the player has done so far, as text to keep next to what [saved] gives. */
    fun progress(): String =
        kept?.progress ?: done.copy(
                playing = if (own) null else level.title to moves,
                // Always, where there are no numbers: only an older version left them out, see [recount].
                days = if (level.byEye) dayCount.wrong to garden.beds.filter(dayCount::knows).map { it.id } + listOfNotNull(TOLD.takeIf { dayCount.told }) else null,
                // One that was never opened is not worth writing down.
                own = (if (own) mine.copy(garden = garden) else mine).takeIf { it != OwnGarden() },
            )
            .save()

    /** Takes up what [progress] wrote. Works before [resume] and after it. */
    fun resumeProgress(text: String?) {
        val before = Progress.restore(text)
        // What has been solved or opened since is kept.
        val open = LEVELS.getOrNull(levelIndex)
        done = if (open == null) before else before.opened(open)
        if (!own) before.own?.let { mine = it }
        recount()
    }

    /** A garden that was left half done goes on with the moves it had. */
    private fun recount() {
        val (title, moves) = done.playing ?: (level.title to 0)
        if (title == level.title && garden != level.garden && !canUndo) history = History(garden, maxOf(moves, this.moves))
        if (level.byEye && dayCount == DayCount()) {
            val (wrong, words) = done.days?.takeIf { title == level.title } ?: (0 to emptyList())
            // Solved in an older version, which hid nothing: it stays solved, with its stars.
            val before = done.days == null && best(levelIndex) != null && level.solvedBy(garden)
            // One version wrote how many days went by, right ones too, and whether it had shown this very garden.
            val seen = SEEN in words
            val known = garden.beds.filter { seen || before || it.id in words }
            dayCount = DayCount(if (seen && level.solvedBy(garden)) maxOf(wrong - 1, 0) else wrong, known.associateWith(::isHappy), told = before || TOLD in words)
        }
        // Solved in an older version, which wrote nothing down.
        if (best(levelIndex) == null) settle()
        letterArrives()
    }

    /** From 0, not solved yet, to 3. */
    fun stars(level: Int): Int = LEVELS.getOrNull(level)?.let(done::stars) ?: 0

    /** The fewest moves the level was solved in. */
    fun best(level: Int): Int? = LEVELS.getOrNull(level)?.let { done.best[it.title] }

    fun unlocked(level: Int): Boolean = LEVELS.getOrNull(level)?.let { done.unlocked(it) } ?: false

    /** Works out what to move next and shows it as [hint]. Takes a moment, but not on this thread. */
    suspend fun hint() {
        if (own || solved) return
        putLetterAway()
        val level = level
        val garden = garden
        val found =
            thinking.withLock {
                val known = solver?.takeIf { it.first == level } ?: (level to Solver(level))
                withContext(Dispatchers.Default) { known.second.hint(garden) }.also { if (this.level == level) solver = known }
            }
        // The player may have gone on in the meantime.
        if (this.level == level && this.garden == garden) {
            hintIs(found)
            fineAsIs = garden.takeIf { found == null && level.solvedBy(it) }
        }
    }

    /** The garden in which a hint had nothing to move. */
    private var fineAsIs by mutableStateOf<Garden?>(null)

    /** Whether the player asked for a hint, and only the days have still to pass. */
    val nothingToMove
        get() = uncounted && fineAsIs == garden

    /** The thing of the hint as it would stand in its new place, once the player asked for that. */
    val hintPlace: Thing?
        get() = hint?.takeIf { placeShown }?.let { hint -> garden.things.firstOrNull { it.id == hint.thingId }?.copy(x = hint.x, z = hint.z, turned = hint.turned) }

    /** The same for a player who stands in the garden at [spot]. Not where they stand themselves: there it could not be put. */
    fun hintPlace(spot: Spot) = hintPlace?.takeIf { it.leavesRoom(spot) }

    fun clearHint() = hintIs(null)

    fun showPlace() {
        placeShown = hint != null
    }

    private fun hintIs(found: Hint?) {
        placeShown = false
        hint = found
    }

    fun restart() {
        dropped()
        if (level.byEye && dayCount != DayCount()) putAway = garden to dayCount
        dayCount = DayCount()
        changed { it.restart(level.garden) }
        showHour(10.0)
    }

    fun undo() {
        dropped()
        changed { it.undo() }
        // Taken back as far as before the reset: the days that had passed count again.
        putAway?.takeIf { it.first == garden && moves > 0 }?.let {
            dayCount = it.second
            putAway = null
        }
    }

    /** The garden changes under the hand, which then has nothing left to move. */
    private fun dropped() {
        placing = false
        holding = false
        heldBed = null
        inHand = null
    }

    /** A change by hand: a hint may have been followed, and the garden may be solved. */
    private fun changed(change: (History) -> History) {
        putLetterAway()
        val before = garden
        onlyShadows = false
        dayCount = dayCount.lookedAt(garden)
        history = change(history)
        forgetHint(before)
        settle()
    }

    private fun forgetHint(before: Garden) {
        if (garden != before && hint?.stillHelps(before, garden) == false) clearHint()
    }

    /** Writes down a garden that is solved, which it can only be with empty hands. A hint may have wanted its thing somewhere else. */
    private fun settle() {
        if (!solved) return
        clearHint()
        done = done.solvedIn(level, if (level.byEye) level.scoreOf(dayCount) else moves)
    }

    /** Whether there is room on the list for one more thing in the player's own garden. */
    val canAdd
        get() = own && garden.things.size < MOST_THINGS

    /** Moves the player's own garden north (up to 80) or south (down to -80). */
    fun setLatitude(degrees: Double) {
        if (!own) return
        mine = mine.copy(latitude = degrees.coerceIn(LATITUDES))
        showHour(hour)
    }

    /** Picks the day in the player's own garden, from 1 to 365. */
    fun setDay(dayOfYear: Int) {
        if (!own) return
        mine = mine.copy(dayOfYear = dayOfYear.coerceIn(1, 365))
        season = level.seasons[0]
        showHour(hour)
    }

    /** Puts one more thing in the player's own garden, and says whether there was room. A bed is planted with [crop]. */
    fun add(kind: Kind, crop: Crop? = null): Boolean {
        val more = (if (own) garden.add(kind, crop) else null) ?: return false
        changed { it.change(more) }
        return true
    }

    /** Takes a thing out of the player's own garden. */
    fun remove(id: String) {
        if (own) changed { it.change(garden.remove(id)) }
    }

    /** The garden as it was when something was picked up. */
    private var inHand: Garden? = null

    /** Everything that moves between [grab] and [release] is taken back in one go. [id] is the thing in hand. */
    fun grab(placing: Boolean, id: String? = null) {
        if (placing && guarded(id)) return
        if (placing) onlyShadows = false
        dayCount = dayCount.lookedAt(garden)
        this.placing = placing
        carried = id
        holding = true
        heldBed = garden.beds.firstOrNull { it.id == id }?.id
        // Nobody has to read to the end: the letter folds by itself, and can be opened again.
        putLetterAway()
        inHand = garden
        history = history.grab()
    }

    fun release() {
        placing = false
        holding = false
        heldBed = null
        history = history.release()
        // A release without a grab happens when a drag is cancelled twice.
        inHand?.let { before ->
            forgetHint(before)
            // The bed stands well now, if not where the hint had it: then the others are next.
            hint?.let { garden.things.find { thing -> thing.id == it.thingId } }?.takeIf { it.kind == Kind.BED && it != before[it.id] && !uncounted && isHappy(it) }?.let { clearHint() }
        }
        inHand = null
        settle()
    }

    fun showHour(value: Double) {
        hour = sun.within(value)
    }

    fun show(season: Season) {
        this.season = season
        showHour(hour)
    }

    /** For a hand that turns the table by its edge. */
    fun turnTableTo(degrees: Float) {
        tableTurn = degrees
    }

    /** [hand] and [eye] are measured from the middle of the plot, in lengths of the sun's path. */
    fun dragSun(hand: Vec, eye: Vec) = showHour(sun.follow(hand, hour, eye))

    /** For a player who stands in the garden, looks towards [sight] and moves a hand by [step], in lengths of the way to the sun. */
    fun pushSun(step: Vec, sight: Vec, first: Vec) = showHour(sun.push(hour, step, sight, first))

    fun move(id: String, x: Double, z: Double) {
        if (inHand == null) return
        history = history.change(besideSeat(id, garden.move(id, x, z)))
    }

    fun turn(id: String) {
        if (guarded(id)) return
        changed { it.change(besideSeat(id, garden.turn(id))) }
    }

    /**
     * What [move] and [turn] would do, also when they refuse: nothing may stand on the player's chair, nor on the player
     * who stands in the garden at [spot].
     */
    fun landing(id: String, x: Double, z: Double, spot: Spot? = null) = garden.landing(id, x, z).besideSeat(spot)

    fun turning(id: String, spot: Spot? = null) = garden.turning(id).besideSeat(spot)

    private fun Landing.besideSeat(spot: Spot?) = copy(free = free && level.leavesSeat(thing) && (spot == null || thing.leavesRoom(spot)))

    private fun besideSeat(id: String, next: Garden) = if (next === garden || level.leavesSeat(next[id])) next else garden
}

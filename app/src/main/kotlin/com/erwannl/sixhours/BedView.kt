package com.erwannl.sixhours

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import sixhours.CHAIR
import sixhours.CHAIR_HOUR
import sixhours.Thing
import sixhours.Vec
import sixhours.eyesIn
import sixhours.onlyLeavesLit
import sixhours.onlySoilLit
import sixhours.seenFrom
import sixhours.until
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How long the light through the leaves takes to cover everything, and to open again, in seconds. All in all it is a blink. */
private const val COVER = 0.24
private const val OPEN = 0.36

/** How long a day lasts for a bed, in seconds. Only the sun and the shadows move. */
const val DAY_OF_A_BED = 12.0

/**
 * Gives the player the place of a bed, three times smaller than they are, and their own place again. Nobody is ever
 * moved: light through leaves passes before their eyes for a moment, and behind it the garden is another size.
 *
 * What the player wants can change at any time. [follow] always gets there, one covered sky after the other.
 */
class BedView(private val game: Game, private val scene: InsideScene, private val thieves: InsideThieves, private val chair: ChairInside) {
    /** The bed whose place the player wants, or none. */
    private var wanted by mutableStateOf<String?>(null)

    /** The bed whose place they have. */
    var bed by mutableStateOf<String?>(null)
        private set

    private var changing by mutableStateOf(false)

    /** Whether the sky is open, and stays open. */
    val still
        get() = !changing && wanted == bed

    /** The hour in the garden when the player left their own place, and the page it was on. */
    private var before: Pair<Int, Double>? = null

    fun sitDown(id: String) {
        if (still && bed == null) wanted = id
    }

    fun standUp() {
        wanted = null
    }

    /** Follows the player's wishes until the garden closes. [onSeated] comes when the sky is open over the bed. */
    suspend fun follow(onSeated: () -> Unit) {
        snapshotFlow { wanted }
            .collect { next ->
                if (next == bed) return@collect
                changing = true
                try {
                    // The best place in it takes a moment to find, and it is remembered.
                    val garden = game.garden
                    val sun = game.sun
                    garden.beds.firstOrNull { it.id == next }?.let { withContext(Dispatchers.Default) { garden.eyesIn(it, sun) } }
                    scene.behindLeaves(game.sun.direction(game.hour), game.sun.direction(hourAt(next))) { change() }
                } finally {
                    changing = false
                }
                if (bed != null && still) onSeated()
            }
    }

    /** Behind the closed sky. Whoever has changed their mind meanwhile stays where they are. */
    private fun change() {
        val place = chair.at?.takeIf { wanted == CHAIR && bed == null && chair.open }
        chair.seated = place != null
        if (place != null) {
            scene.sitOnChair(place.view)
            thieves.seated = CHAIR
            bed = CHAIR
            // It stays four when they stand up: then they see the shadows of that hour.
            return game.showHour(CHAIR_HOUR)
        }
        val next = wanted?.let { id -> game.garden.beds.firstOrNull { it.id == id } }
        if (next == null) wanted = null
        if (next != null && bed == null) before = game.page to game.hour
        scene.sitIn(next)
        thieves.seated = next?.id
        bed = next?.id
        if (next != null && !game.touring) game.satInBed = true
        // The day begins with the sunrise. Back in the garden it is as late as it was.
        // Not if the garden went away meanwhile: see [giveBackHour].
        if (before != null) game.showHour(hourAt(next?.id))
        if (next == null) before = null
    }

    /** What hour it will be in the place of the bed [id], or back in the player's own. */
    private fun hourAt(id: String?) = if (id == CHAIR) CHAIR_HOUR else if (id != null) game.sun.sunrise else before?.takeIf { it.first == game.page }?.second ?: game.hour

    /** The garden goes away while the player sits in a bed: the table shows the hour they had, not one of the bed's day. */
    fun giveBackHour() {
        before?.takeIf { it.first == game.page }?.let { game.showHour(it.second) }
        before = null
    }
}

/** Light through leaves passes before the player's eyes, and behind it [change] happens. The sun goes [from] where it stands [to] another place. */
suspend fun InsideScene.behindLeaves(from: Vec, to: Vec, change: suspend () -> Unit) {
    try {
        // Before anything is covered, all that takes long: the leaves in the light of the clearer hour, and the sky to come.
        val (leaves, air) = notLost { LeafVeil.paint(listOf(from, to).maxBy { it.y }) to SkyDome.paintAir(to) }
        sky.wearLeaves(leaves)
        showPages(false)
        animate(COVER) { sky.cover(it.toFloat(), withLeaves = true) }
        change()
        sky.showAir(air, to)
        // What is another size now is drawn once before it is seen.
        repeat(2) { withFrameNanos {} }
        showPages(true)
        animate(OPEN) { sky.cover(1 - it.toFloat()) }
    } finally {
        // Whatever happened, nobody is left without a garden.
        sky.cover(0f)
        showPages(true)
    }
}

/** What the page says to somebody in the place of [bed]: who takes the sun now, and how much there was so far. */
@Composable
fun BedsOwnWords(game: Game, bed: Thing) {
    val crop = bed.crop ?: return
    val day = game.days[game.season]?.firstOrNull { it.first.id == bed.id }?.second ?: return
    val sun = game.sun
    val seen = remember(day) { game.garden.seenFrom(bed, sun) }
    val thief by remember(day) { derivedStateOf { seen.firstOrNull { game.hour < it.to }?.thief?.let(day.thieves::nameOf) } }
    val skims by remember(day) { derivedStateOf { game.garden.onlyLeavesLit(bed, sun, game.hour) } }
    val still by remember(day) { derivedStateOf { game.garden.onlySoilLit(bed, sun, game.hour) } }
    val over by remember(day) { derivedStateOf { !sun.neverSets && game.hour > sun.sunset - 0.01 } }
    val soFar by remember(day) { derivedStateOf { oneDigit(day.until(game.hour, sun)) } }
    val mood = Mood.of(crop, day.hours)
    Words(
        if (over) "The day is over" else if (still) "Half of the bed has sun" else thief?.let { "The $it takes the sun" } ?: if (skims) "Only the leaves have sun" else "In the sun",
        22,
        color = if (!over && (still || thief == null && !skims)) BrassInk else ShadeInk,
        weight = FontWeight.Bold,
        lines = 2,
        align = TextAlign.Center,
    )
    // Whoever sits here sees for themselves how much it is, and in the evening the plants say whether they liked it.
    if (game.level.byEye) return game.fares(bed)?.takeIf { over }?.let { EveningInBed(game, it) } ?: Words("They want ${crop.wish}".takeIf { crop.many } ?: "It wants ${crop.wish}", 21, color = InkSoft, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center)
    Words("$soFar of ${oneDigit(day.hours)} h", 22, color = mood.color, weight = FontWeight.Bold)
    MoodWords(mood, 22)
}

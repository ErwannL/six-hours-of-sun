package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sixhours.Crop
import sixhours.Thing
import sixhours.invitation
import sixhours.onlyLeavesLit
import sixhours.seenFrom
import sixhours.until

/** How long the sky takes to cover everything, the hour to run to where it goes, and the sky to open again, in seconds. */
private const val COVER = 0.35
private const val RUN = 0.45
private const val OPEN = 0.55

/** How long a day lasts for a bed, in seconds. Only the sun and the shadows move. */
const val DAY_OF_A_BED = 12.0

/**
 * Gives the player the place of a bed, three times smaller than they are, and their own place again. Nobody is ever
 * moved: the sky closes over everything for a moment, and when it opens the garden is another size.
 *
 * What the player wants can change at any time. [follow] always gets there, one covered sky after the other.
 */
class BedView(private val game: Game, private val scene: InsideScene, private val thieves: InsideThieves) {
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
                scene.showPages(false)
                try {
                    animate(COVER) { scene.sky.cover(it.toFloat()) }
                    change()
                    // What is another size now is drawn once before it is seen.
                    repeat(2) { withFrameNanos {} }
                    scene.showPages(true)
                    animate(OPEN) { scene.sky.cover(1 - it.toFloat()) }
                } finally {
                    // Whatever happened, nobody is left without a garden.
                    scene.sky.cover(0f)
                    scene.showPages(true)
                    changing = false
                }
                if (bed != null && still) onSeated()
            }
    }

    /** Behind the closed sky. Whoever has changed their mind meanwhile stays where they are. */
    private suspend fun change() {
        val next = wanted?.let { id -> game.garden.beds.firstOrNull { it.id == id } }
        if (next == null) wanted = null
        if (next != null && bed == null) before = game.page to game.hour
        scene.sitIn(next)
        thieves.seated = next?.id
        bed = next?.id
        // The day begins with the sunrise. Back in the garden it is as late as it was.
        val hour = if (next != null) game.sun.sunrise else before?.takeIf { it.first == game.page }?.second ?: return
        val from = game.hour
        // Not if the garden went away meanwhile: see [giveBackHour].
        animate(RUN) { if (before != null) game.showHour(from + (hour - from) * it) }
        if (next == null) before = null
    }

    /** The garden goes away while the player sits in a bed: the table shows the hour they had, not one of the bed's day. */
    fun giveBackHour() {
        before?.takeIf { it.first == game.page }?.let { game.showHour(it.second) }
        before = null
    }
}

/** The way there, on the page with the hour. It names what grows in the bed. */
@Composable
fun SeeItAs(crop: Crop, enabled: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.fillMaxWidth().height(46.dp).press(crop.invitation, edge = Leaf, edgeWidth = 2.dp, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Words(crop.invitation, 20, color = Leaf, weight = FontWeight.Bold)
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
    val over by remember(day) { derivedStateOf { !sun.neverSets && game.hour > sun.sunset - 0.01 } }
    val soFar by remember(day) { derivedStateOf { oneDigit(day.until(game.hour, sun)) } }
    val mood = Mood.of(crop, day.hours)
    Words("As the ${crop.label.lowercase()} see${if (crop.label.endsWith("s")) "" else "s"} it", 24, weight = FontWeight.Bold, book = true)
    Words(
        if (over) "The day is over" else thief?.let { "The $it takes the sun" } ?: if (skims) "Only the leaves have sun" else "In the sun",
        26,
        color = if (!over && thief == null && !skims) BrassInk else ShadeInk,
        weight = FontWeight.Bold,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Words("$soFar of ${oneDigit(day.hours)} h", 22, color = mood.color, weight = FontWeight.Bold)
        MoodWords(mood, 22)
    }
}

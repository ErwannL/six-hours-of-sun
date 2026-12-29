package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import sixhours.SEAT_HOUR
import sixhours.Spot
import sixhours.chair
import sixhours.facing
import sixhours.leavesRoom

/*
 * The garden in which the player wants something too: shade on their own head at noon. On the table a chair says where that
 * is. At full size they stand before that chair, and only have to pull the sun up and look. The rule is in Seat.kt in core.
 */

private const val CHAIR_MODEL = "chair"

/** The things of a garden are there first, in milliseconds. */
private const val AFTER_THINGS = 900L

/** So near to noon the strip says how the player fares, in hours. */
private const val NEAR_NOON = 0.5

/** The part of the day that counts, for the ruler on the page. */
internal val NOON = SEAT_HOUR - 0.2..SEAT_HOUR + 0.2

/** The chair of the player, whose place is [spot], for a ground that is [metre] times as large as a garden in metres. */
private suspend fun chairOf(spot: Spot, metre: Float): Entity? =
    Visit.models.find(CHAIR_MODEL)?.shadows()?.also {
        // That is his, and this is not his chair.
        it.part("hat")?.enabled = false
        it.position = spot.chair.metres() * metre
        it.quaternion = aboutY(facing(spot.lookX, spot.lookZ).toFloat())
        it.scale = Vector3(metre, metre, metre)
    }

/** Puts it on the table, where [ground] is measured in garden metres times [metre], in the garden that has one. */
suspend fun chairOnTable(game: Game, ground: Entity, metre: Float) {
    var chair: Entity? = null
    // An older version could leave something standing there. Then it waits until that is gone.
    snapshotFlow { game.level.seat?.takeIf { seat -> game.garden.things.all { it.leavesRoom(seat) } } }
        .collectLatest { seat ->
            chair?.takeIf { it.valid }?.enabled = false
            if (seat == null) return@collectLatest
            delay(AFTER_THINGS)
            val it = chair?.takeIf { it.valid } ?: chairOf(seat, metre) ?: return@collectLatest
            chair = it
            if (!ground.valid) return@collectLatest it.destroy(true).let {}
            ground.addChild(it)
            it.enabled = true
        }
}

/** Puts it behind the player who is about to stand in [scene], while that is still small. */
suspend fun chairBehindPlayer(game: Game, scene: InsideScene) {
    val seat = game.level.seat?.takeIf { it == scene.spot } ?: return
    val chair = chairOf(seat, 1f) ?: return
    if (scene.closed) return chair.destroy(true).let {}
    scene.land.addChild(chair)
}

/** What the player wants, among the cards of the beds. It is not known how they fare while something is in hand. */
@Composable
fun SeatCard(shaded: Boolean?, modifier: Modifier) =
    Row(
        modifier.fillMaxWidth().bedCard(shaded == true).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(84.dp), contentAlignment = Alignment.Center) { Sketch(CHAIR_DRAWN, Modifier.size(50.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Words("You, in your chair", 24, weight = FontWeight.Bold, book = true)
            Words("ask for shade at noon", 22, color = InkSoft)
        }
        if (shaded == null) Words(NOT_NOW_SAID, 28, color = InkSoft, weight = FontWeight.Bold)
        else Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Sketch(if (shaded) CHECK else SUN, Modifier.size(24.dp), if (shaded) Leaf else Rust)
            Words(if (shaded) "in the shade" else "in the sun", 22, color = if (shaded) Leaf else Rust, weight = FontWeight.Bold)
        }
    }

/** What the strip says to whoever stands at their own chair, in two short lines. Nothing once that is settled, but at noon. */
internal fun seatOnStrip(shaded: Boolean, hour: Double): String? {
    val noon = abs(hour - SEAT_HOUR) <= NEAR_NOON
    return when {
        shaded -> if (noon) "Noon, and you are in the shade" else null
        noon -> "The noon sun is right above you"
        else -> "You want shade here at noon too"
    }
}

private val CHAIR_DRAWN =
    Drawing(
        64f,
        Mark("M18 8V58M42 8V36M46 38V58M22 40V58", BrassInk, 4f),
        Mark("M18 14H42M18 22H42M18 30H42", Brass, 4f),
        Mark("M16 36H44L49 42H16Z", SunGold, null),
        Mark("M16 36H44L49 42H16Z", Ink, 1.6f),
    )

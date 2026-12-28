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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import sixhours.Crop
import sixhours.Nap
import sixhours.Sun
import sixhours.Thing

/*
 * The two gardens with a rule of their own: one where somebody has to sleep first, and one without numbers.
 * The rules are in Rules.kt in core, and [Game.guarded] and [Game.uncounted] say when they hold.
 */

/** The brief, which is the rule in a garden that has one. While he sleeps it says that this is the moment. */
@Composable
fun Brief(game: Game, modifier: Modifier) {
    val nap = game.level.nap
    val sleeps by remember(nap) { derivedStateOf { nap != null && game.hour in nap.hours } }
    if (nap != null && sleeps && !game.solved) Words("He sleeps. Move the ${nap.thing} now, before ${nap.until}.", 22, modifier, color = Leaf, weight = FontWeight.Bold, lines = 3)
    else Words(game.level.brief, 22, modifier, weight = if (nap != null || game.level.byEye) FontWeight.SemiBold else FontWeight.Medium, lines = 3)
}

/** What a hint has to add about the hour, if its thing is guarded now. */
fun Game.whenToMove(id: String) = if (guarded(id)) " " + level.nap!!.refusal else ""

/** What the rule of the garden asks for next, in two short lines, for the strip at full size. */
internal fun ruleOnStrip(nap: Nap?, hour: Double, uncounted: Boolean, lost: Boolean = false): String? =
    when {
        lost -> "A bed moved. Play the day again"
        uncounted -> "Read the shadows, then press Play"
        nap == null -> null
        hour < nap.hours.start -> "He is awake. Pull the sun to ${nap.from}"
        hour > nap.hours.endInclusive -> "He is awake. Pull the sun to ${nap.until}"
        else -> "He sleeps. Move the ${nap.thing} now"
    }

/** How right the first look was. */
internal fun rightDay(days: Int) = if (days == 1) "Right on the first day" else "Right on day $days"

/** A bed that nobody has counted yet: what it asks for, and a question. */
@Composable
fun UncountedCard(crop: Crop, modifier: Modifier) =
    Row(
        modifier.fillMaxWidth().card(edge = Brass.copy(alpha = 0.6f)).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(68.dp), contentAlignment = Alignment.Center) { Sketch(drawingOf(crop), Modifier.size(60.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Words(crop.label, 26, weight = FontWeight.Bold, book = true)
            Words("ask for ${crop.wish}", 22, color = InkSoft)
        }
        Words("? h", 34, color = BrassInk, weight = FontWeight.Bold)
    }

/** The part of the sun's path where he sleeps: thicker than the rest, and bright. Null without a [nap]. */
internal fun napOnPath(sun: Sun, nap: Nap?, paint: Material): Entity? =
    nap?.let { ModelEntity(pathMesh(sun, it.hours.start, it.hours.endInclusive, steps = 12, thick = 3f), paint).shadows(casts = false, receives = false) }

/** When he falls asleep, the thing he guards comes loose: it calls out, until it was moved or he wakes up. */
suspend fun showNap(game: Game, scene: Scene, sounds: Sounds) =
    snapshotFlow {
            val nap = game.level.nap?.takeIf { !game.touring && game.hour in it.hours }
            nap?.thing?.takeIf { !game.placing && standsAsFound(it, game) }
        }
        .collect { id ->
            if (id != null) sounds.play(Sound.PICK, scene.placeOf(id))
            scene.showLoose(id)
        }

private fun standsAsFound(id: String, game: Game): Boolean {
    fun List<Thing>.the() = firstOrNull { it.id == id }
    return game.garden.things.the() == game.level.garden.things.the()
}

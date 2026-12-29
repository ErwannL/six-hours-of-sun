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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import sixhours.Crop
import sixhours.DayCount
import sixhours.GARDENER
import sixhours.Nap
import sixhours.Sun
import sixhours.Thing
import sixhours.taste

/*
 * The two gardens with a rule of their own: one where somebody has to sleep first, and one that only tells whoever sits in it.
 * The rules are in Rules.kt in core, and [Game.guarded] and [Game.uncounted] say when they hold.
 */

/** The brief, which is the rule in a garden that has one. While he sleeps it says that this is the moment. */
@Composable
fun Brief(game: Game, modifier: Modifier) {
    val nap = game.level.nap
    val sleeps by remember(nap) { derivedStateOf { nap != null && game.hour in nap.hours } }
    if (nap != null && sleeps && !game.solved) Sentence("He sleeps. Move the ${nap.thing} now, before ${nap.until}.", modifier, color = Leaf, weight = FontWeight.Bold)
    else Sentence(game.level.brief, modifier, weight = if (nap != null || game.level.byEye) FontWeight.SemiBold else FontWeight.Medium, lines = game.fewLines)
}

/** What a hint has to add about the hour, if its thing is guarded now. */
fun Game.whenToMove(id: String) = if (guarded(id)) " " + level.nap!!.refusal else ""

/** What the rule of the garden asks for next, in two short lines, for the strip at full size. */
internal fun ruleOnStrip(nap: Nap?, hour: Double): String? =
    when {
        nap == null -> null
        hour < nap.hours.start -> "He is awake. Pull the sun to ${nap.from}"
        hour > nap.hours.endInclusive -> "He is awake. Pull the sun to ${nap.until}"
        else -> "He sleeps. Move the ${nap.thing} now"
    }

/**
 * The same in a garden without numbers: the bed that was wrong wants another place, and the one that nobody knows wants company.
 * Null in the others, and once it is solved.
 */
internal fun Game.dayOnStrip(): String? {
    if (!uncounted) return null
    garden.beds.firstOrNull { fares(it).let { mood -> mood != null && mood != Mood.HAPPY } }?.crop?.let { return "The ${it.label.lowercase()} ${if (it.many) "want" else "wants"} another place" }
    return bedToLive?.crop?.let { "Spend a day with the ${it.label.lowercase()}" }
}

/** What the page says in such a garden after a day at the table, and when a hint has found nothing left to move. */
internal const val ONLY_SHADOWS = "From here you see only shadows. Sit in a bed for a day, or ask for hints."
internal const val ALL_IN_PLACE = "All is in place. Sit in each bed for more stars, or press Play for one."

/** What to do about a wrong place: the good ones may lie behind the house, and only the table shows the whole garden. */
internal const val MOVE_IT = "Move it at the table, and return"

/** What a day in the place of a bed has shown, in few words. */
internal val Mood.here
    get() =
        when (this) {
            Mood.HAPPY -> "Happy here"
            Mood.TOO_LITTLE -> "Too little sun"
            Mood.TOO_MUCH -> "Too much sun"
        }

/** How the player got there. Nothing if it was the hints, or an older version. */
internal fun DayCount.inWords() =
    when {
        told -> null
        wrong == 0 -> "Right the first time"
        else -> "After $wrong wrong ${if (wrong == 1) "day" else "days"}"
    }

/** All that is said to somebody in the place of a bed there, once the sun has set: how it was, and what comes next. */
@Composable
internal fun EveningInBed(game: Game, mood: Mood) {
    Words(mood.here, 24, color = mood.color, weight = FontWeight.Bold)
    val next = if (game.solved) "All happy! $GARDENER has written" else if (mood == Mood.HAPPY) game.dayOnStrip() else MOVE_IT
    next?.let { Words(it, 21, color = InkSoft, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center) }
}

/** A bed without a number: what it asks for, in figures only when it is [asked], and the way into its place, or what the player has learned there. */
@Composable
fun UncountedCard(crop: Crop, fares: Mood?, modifier: Modifier, asked: Boolean, onSit: () -> Unit) =
    Row(
        modifier.fillMaxWidth().bedCard(happy = fares == Mood.HAPPY).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(68.dp), contentAlignment = Alignment.Center) { Sketch(drawingOf(crop), Modifier.size(60.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Words(crop.label, 26, weight = FontWeight.Bold, book = true)
            Words(if (asked) crop.wants else crop.taste, 22, color = InkSoft)
        }
        if (fares == null) WayOn("Sit here", drawing = SUN, quiet = true, onClick = onSit)
        else {
            Sketch(fares.drawing, Modifier.size(26.dp), fares.color)
            Words(fares.here, 24, color = fares.color, weight = FontWeight.Bold)
        }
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

package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import sixhours.CHAIR_ASKS
import sixhours.CHAIR_GARDEN
import sixhours.CHAIR_HOUR
import sixhours.CHAIR_THANKS
import sixhours.FromChair
import sixhours.Seen

/** The strip for whoever sits in his chair: what the sun does, and the way back. */
@Composable
fun ChairControl(game: Game, chair: ChairInside, playing: Boolean, onPlay: () -> Unit, onStandUp: () -> Unit, onBack: () -> Unit) =
    Strip {
        Column(Modifier.fillMaxWidth().height(136.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (chair.thanked) return@Column Handwriting(CHAIR_THANKS, 24, Modifier.fillMaxWidth().height(136.dp))
            val look by remember(chair) { derivedStateOf { chair.look } }
            val four by remember(chair) { derivedStateOf { abs(game.hour - CHAIR_HOUR) < 0.05 } }
            val seen = look ?: return@Column
            val hidden = seen.sun == Seen.HIDDEN || seen.sun == Seen.DOWN
            Words(seen.words, 21, color = if (hidden) ShadeInk else BrassInk, weight = FontWeight.Bold, lines = 3, align = TextAlign.Center)
            seen.more(four)?.let { Words(it, 19, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center) }
        }
        PlayHour(game, playing, onPlay, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Tool(MORE, "Stand up", Modifier.weight(1.35f), primary = true, onClick = onStandUp)
            Tool(BACK, "Table", Modifier.weight(1f), onClick = onBack)
        }
    }

/** What else there is to say about that, at [four] or at another hour. */
internal fun FromChair.more(four: Boolean): String? =
    when {
        !four -> "He sits here at four"
        sun == Seen.CLEAR -> "He says it is not"
        sun == Seen.OVER -> "Go nearer to it"
        sun == Seen.UNDER -> "The leaves are too high"
        sun == Seen.PAST -> "Almost"
        else -> null
    }

/** The way into his chair. */
@Composable
internal fun SitInChair(onClick: () -> Unit) = WayToSeat("Sit in his chair", "Sit in\nhis chair", enabled = true, onClick = onClick)

/** What she writes about his chair on the page of its garden, or none. */
fun chairNote(game: Game): String? = if (game.touring || game.letter?.garden != CHAIR_GARDEN) null else if (game.chairPlace != null) CHAIR_THANKS else CHAIR_ASKS

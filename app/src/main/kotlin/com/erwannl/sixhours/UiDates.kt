package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sixhours.Season

/** How high the lines of the strip are, from the top, in dots. It never grows, so a line with the dates takes its room from the others. */
internal class StripLines(val words: Int, val dates: Int, val hour: Int, val seat: Int, val back: Int, val gap: Int) {
    val all = listOf(words, dates, hour, seat, back).filter { it > 0 }.let { it.sum() + gap * (it.size - 1) }
}

internal val ONE_DATE = StripLines(words = 60, dates = 0, hour = 76, seat = 76, back = 72, gap = 8)

/** Whatever is pressed is at least 2.5 degrees high: 58 dots, from where the strip hangs. */
internal val TWO_DATES = StripLines(words = 52, dates = 58, hour = 58, seat = 58, back = 58, gap = 6)

/** The dates of a garden that has two, side by side on the strip. Each is a button and says whether all beds are happy then, as beside the table. */
@Composable
internal fun StripDates(game: Game, high: Int, onDate: (Season) -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for (season in game.level.seasons) {
            val shown = season == game.season
            val ink = if (shown) PaperLight else Ink
            val happy = game.happy.count { it.first == season } == game.garden.beds.size && !game.placing
            Column(
                Modifier.weight(1f).height(high.dp)
                    .press("${season.label}, ${if (happy) "happy" else "not yet"}", paper = if (shown) Ink else PaperLight) { onDate(season) },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Words(shortDate(season), 21, color = ink, weight = FontWeight.Bold)
                Sketch(if (happy) CHECK else NOT_YET, Modifier.size(20.dp), ink)
            }
        }
    }

/** "21 September" does not fit twice. */
internal fun shortDate(season: Season) =
    season.label.split(' ').let { (day, month) -> "$day ${if (month.length <= 5) month else month.take(3)}" }

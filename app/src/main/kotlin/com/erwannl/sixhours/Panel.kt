package com.erwannl.sixhours

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import sixhours.BedDay
import sixhours.LEVELS
import sixhours.Thing

private val Night = Color(0xFF16302F)
private val Paper = Color(0xFFF6EFE0)
private val Dim = Color(0xFFD3DCD2)
private val Straw = Color(0xFFF0B541)
private val Good = Color(0xFF9CCB5A)
private const val DAY_IN_SECONDS = 9.0

@Composable
fun Panel(game: Game, onStepInside: (() -> Unit)? = null) {
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val sun = game.sun
        val start = withFrameNanos { it }
        do {
            val part = (withFrameNanos { it } - start) / 1e9 / DAY_IN_SECONDS
            game.showHour(sun.sunrise + sun.dayLength * part)
        } while (part < 1 && game.sun === sun)
        playing = false
    }

    Column(
        modifier =
            Modifier.width(620.dp).clip(RoundedCornerShape(28.dp)).background(Night).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${game.levelIndex + 1} of ${LEVELS.size}  ${game.level.place.label}", color = Dim, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            Text("${clock(game.hour)} by the sun", color = Straw, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        }
        Text(game.level.title, color = Paper, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            if (game.solved) solvedLine(game) else game.level.brief,
            color = if (game.solved) Good else Paper,
            fontSize = 23.sp,
            lineHeight = 30.sp,
        )

        game.days.getValue(game.season).forEach { (bed, day) -> BedRow(bed, day) }

        if (game.level.seasons.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                game.level.seasons.forEach { season ->
                    val happy = game.level.happyOn(game.garden, season)
                    Button(onClick = { game.show(season) }) {
                        Text(
                            season.label + if (happy) ": happy" else ": not yet",
                            color = if (season == game.season) Straw else Paper,
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { playing = !playing }) { Text(if (playing) "Stop" else "Play the day") }
            Button(onClick = { game.undo() }, enabled = game.canUndo) { Text("Undo") }
            // A solved garden needs the room for the way on, and can still be undone.
            if (!game.solved) Button(onClick = { game.restart() }) { Text("Put it back") }
            Button(onClick = { game.turnTable() }) { Text("Turn the table") }
            if (game.solved) {
                Button(onClick = { game.open(if (game.isLast) 0 else game.levelIndex + 1) }) {
                    Text(if (game.isLast) "Start again" else "Next garden")
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Drag the sun, or slide on the lawn. Drag what you can move: the ground shows the day's light. Tap to turn it. N is north.",
                modifier = Modifier.weight(1f),
                color = Dim,
                fontSize = 21.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 27.sp,
            )
            Button(onClick = { game.soundOn = !game.soundOn }) {
                Text(if (game.soundOn) "Sound: on" else "Sound: off")
            }
            onStepInside?.let { Button(onClick = it) { Text("Step inside") } }
        }
    }
}

/** The hour, carried by the sun itself. */
@Composable
fun HourSign(game: Game) =
    Text(
        clock(game.hour),
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Night).padding(horizontal = 16.dp, vertical = 6.dp),
        color = Straw,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
    )

@Composable
private fun BedRow(bed: Thing, day: BedDay) {
    val crop = bed.crop ?: return
    val happy = day.hours in crop.hours
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${crop.label}: ${crop.wish}", color = Paper, fontSize = 23.sp)
            Text(
                "%.1f h".format(day.hours) + if (happy) ", happy" else ", not happy",
                color = if (happy) Good else Straw,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        // One bar for each hour of the day: its height is the share of the bed in the sun.
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            day.byHour.forEach { share ->
                Box(
                    Modifier.weight(1f)
                        .height((3 + 19 * share).dp)
                        .background(if (share > 0) Straw else Color(0xFF2C4A48))
                )
            }
        }
    }
}

private fun solvedLine(game: Game) =
    if (game.isLast) "Everybody is happy, in every garden. Now go and look at yours."
    else "Everybody is happy. On to the next garden."

private fun clock(hour: Double): String {
    val minutes = (hour * 60).toInt()
    return "%d:%02d".format(minutes / 60, minutes % 60)
}

package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sixhours.LAST_LETTER
import sixhours.LEVELS

private const val ACROSS = 3
private const val ON_A_PAGE = 6

/** The contents page: every garden with its place and its stars, and below them always the player's own and the last scene. */
@Composable
fun Picker(game: Game, opening: Boolean = false, onTour: (() -> Unit)? = null, onVisit: (() -> Unit)? = null, onLetters: () -> Unit, onClose: () -> Unit) {
    val pages = (LEVELS.size + ON_A_PAGE - 1) / ON_A_PAGE
    var page by remember { mutableIntStateOf((game.levelIndex / ON_A_PAGE).coerceAtMost(pages - 1)) }
    Row(
        Modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Words("Gardens", 34, weight = FontWeight.Bold, book = true)
            Words("${LEVELS.indices.sumOf { game.stars(it) }} of ${LEVELS.size * 3} stars", 22, color = InkSoft)
        }
        onTour?.let { Tool(PLAY, "Tour", Modifier.width(84.dp), onClick = it) }
        Tool(MAIL, "Letters", Modifier.width(84.dp), enabled = game.found.isNotEmpty(), onClick = onLetters)
        // One button for both ways: with two of them the title and the stars are cut short.
        val last = page == pages - 1
        if (pages > 1) Tool(if (last) BACK else NEXT, if (last) "Back" else "Next", Modifier.width(84.dp)) { page = if (last) 0 else page + 1 }
        Tool(CLOSE, "Close", Modifier.width(84.dp), onClick = onClose)
    }
    LEVELS.indices.drop(page * ON_A_PAGE).take(ON_A_PAGE).chunked(ACROSS).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { index ->
                GardenCard(game, index, Modifier.weight(1f)) {
                    // The garden on the table stays as the player left it.
                    if (index != game.levelIndex) game.open(index)
                    onClose()
                }
            }
            // A short last row keeps its cards as wide as the others.
            repeat(ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OwnCard(here = game.own, Modifier.weight(1f)) {
            if (!game.own) game.openOwn()
            onClose()
        }
        // Whoever has read them all needs no short visit, and there is no room for a third one.
        if (LAST_LETTER in game.found) EndingCards(game, Modifier.weight(1f), enabled = !opening, onClose)
        else Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            WayOn(SHORT_VISIT, Modifier.fillMaxWidth(), quiet = true) { onVisit?.invoke() }
            LastSceneCard(knows = false, Modifier.fillMaxWidth(), enabled = !opening) {
                // The page says that it is on its way. It leaves the garden on the table as it is.
                Visit.lookOut()
                onClose()
            }
        }
    }
}

@Composable
private fun GardenCard(game: Game, index: Int, modifier: Modifier, onOpen: () -> Unit) {
    val level = LEVELS[index]
    val open = game.unlocked(index) || index == game.levelIndex
    val here = index == game.levelIndex
    val letter = game.found.any { it.garden == level.title }
    Column(
        modifier
            .height(158.dp)
            .press(
                "Garden ${index + 1}, ${level.title}, " + if (open) "${game.stars(index)} stars" + (if (letter) ", letter found" else "") else "locked",
                paper = if (open) PaperLight else PaperDeep,
                edge = if (here) Leaf else Brass,
                edgeWidth = if (here) 4.dp else 1.dp,
                enabled = open,
                onClick = onOpen,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words("${index + 1}", 34, Modifier.weight(1f), color = BrassInk, weight = FontWeight.Bold, book = true)
            if (open) Stars(game.stars(index), 26.dp) else Sketch(LOCK, Modifier.size(32.dp), InkSoft)
        }
        Words(level.title, 22, weight = FontWeight.Bold, lines = 2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words(
                if (!open) "Locked" else if (here) "You are here" else level.place.label.substringBefore(","),
                22,
                Modifier.weight(1f),
                color = if (here) Leaf else InkSoft,
                weight = if (here) FontWeight.Bold else FontWeight.Medium,
            )
            if (letter) Sketch(MAIL, Modifier.size(24.dp), BrassInk)
        }
    }
}

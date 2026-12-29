package com.erwannl.sixhours

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sixhours.OnHisWall

/** Once the last letter is read there are two ways on: the last scene, and what still stands behind the house. */
@Composable
fun EndingCards(game: Game, modifier: Modifier, enabled: Boolean, onClose: () -> Unit) =
    Column(modifier.height(LAST_CARDS), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EndingCard("The last scene", "At the window.", enabled) {
            Visit.lookOut()
            onClose()
        }
        val found = game.shadowsFound.size
        EndingCard("His things", if (found == 0) "Behind the house." else "$found of ${OnHisWall.entries.size} found.", enabled) {
            Visit.lookBehind()
            onClose()
        }
    }

@Composable
private fun ColumnScope.EndingCard(name: String, words: String, enabled: Boolean, onOpen: () -> Unit) =
    Column(
        Modifier.weight(1f)
            .fillMaxWidth()
            .alpha(if (enabled) 1f else NOT_NOW)
            .press("$name. $words", paper = PaperLight, edge = Brass, edgeWidth = 2.dp, enabled = enabled, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Words(name, 26, weight = FontWeight.Bold, book = true)
        Words(words, 22, color = InkSoft)
    }

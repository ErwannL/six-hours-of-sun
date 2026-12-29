package com.erwannl.sixhours

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sixhours.FULL_SUN

/** The key has a number at every so many hours of sun. */
private const val LINE_EVERY = 3

/**
 * What the colours of the lawn mean while something is in hand. More sun is always lighter, also for eyes
 * that see no colour. It takes the place of buttons nobody can press just then.
 */
@Composable
fun LightLegend(modifier: Modifier = Modifier) =
    Row(
        modifier.fillMaxWidth().height(76.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Sketch(LESS, Modifier.size(22.dp), InkSoft)
            Words("less sun", 22, weight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val lines = (LINE_EVERY until FULL_SUN.toInt() step LINE_EVERY).toList()
            Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                val round = CornerRadius(6.dp.toPx())
                drawRoundRect(Brush.horizontalGradient(SUN_SCALE.map { Color(0xFF000000 or it.toLong()) }), cornerRadius = round)
                for (hours in lines) {
                    val x = size.width * (hours / FULL_SUN).toFloat()
                    // A small notch, as on a ruler: the lawn has no lines either.
                    drawLine(PaperLight, Offset(x, size.height * 0.62f), Offset(x, size.height), 2.dp.toPx())
                }
                drawRoundRect(BrassInk, cornerRadius = round, style = Stroke(1.dp.toPx()))
            }
            // Each number is centred under its line.
            Row(Modifier.fillMaxWidth()) {
                val half = LINE_EVERY / 2f
                Box(Modifier.weight(half))
                for (hours in lines) {
                    Box(Modifier.weight(LINE_EVERY.toFloat()), contentAlignment = Alignment.Center) { Words("$hours h", 22, color = InkSoft) }
                }
                val rest = FULL_SUN.toFloat() - lines.last() - half
                if (rest > 0) Box(Modifier.weight(rest))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Words("more sun", 22, weight = FontWeight.SemiBold)
            Sketch(SUN, Modifier.size(28.dp), BrassInk)
        }
    }

package com.erwannl.sixhours

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest
import sixhours.StepAside
import sixhours.TOO_FAINT

/** What there is to read, and how much of it is seen: it goes away while the player holds something. */
class Aside(out: Boolean) {
    private val step = StepAside(out)
    var seen by mutableFloatStateOf(step.seen.toFloat())
        private set

    /** The bed that it is about, whose sign stays. With none, all signs do. */
    private var about by mutableStateOf<String?>(null)

    /** How much of the sign of [bed] is seen. */
    fun seen(bed: String?) = if (about == null || about == bed) 1f else seen

    /** Whether the sign of [bed] is one of those that go. */
    fun hides(bed: String) = about != null && about != bed

    val gone
        get() = seen < TOO_FAINT

    suspend fun go(out: Boolean, about: String?) {
        if (out) this.about = about
        var last = withFrameNanos { it }
        while (!step.rests(out)) {
            val now = withFrameNanos { it }
            step.tick(((now - last) / 1e9).coerceAtMost(0.1), out)
            seen = step.seen.toFloat()
            last = now
        }
        if (!out) this.about = null
    }
}

/** What steps aside while [out] is true. [about] is asked for the bed whose sign stays. Both may only read what Compose watches. */
@Composable
fun rememberAside(about: () -> String? = { null }, out: () -> Boolean): Aside {
    val aside = remember { Aside(out()) }
    LaunchedEffect(Unit) { snapshotFlow(out).collectLatest { aside.go(it, about()) } }
    return aside
}

/** Shows as much of this as is [seen]. The panel itself stays: one that is switched off would not come back. */
fun Modifier.fades(seen: () -> Float) = graphicsLayer { alpha = seen() }.onAnyTouch(blocked = { seen() < TOO_FAINT }) {}

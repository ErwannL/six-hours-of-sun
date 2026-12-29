package com.erwannl.sixhours

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import sixhours.ARM_PIECES
import sixhours.ArmPiece
import sixhours.Felt
import sixhours.Figure
import sixhours.HandThief
import sixhours.OwnArm
import sixhours.Vec
import sixhours.bedUnderHand

/** What an arm that moves is made of: models/player.py. */
internal const val ARM_PIECE = "arm"

/** One arm of the player's shadow. [hangs] is the one of the body, which goes as long as the real hand is seen. */
private class ArmShown(left: Boolean, private val hangs: Entity, private val land: Entity) {
    val arm = OwnArm(left)
    private var pieces = listOf<Entity>()
    private var moves = false

    /** So many copies of one piece. They are there from the moment on when a hand can be seen, and show nothing. */
    fun add(all: List<Entity>) {
        pieces = all
        for (it in all) {
            it.enabled = false
            land.addChild(it)
        }
    }

    fun tick(figure: Figure?, seen: List<Vec>?, seconds: Double) {
        if (pieces.isEmpty()) return
        val now = arm.tick(figure, seen, seconds)
        now?.forEachIndexed { i, it -> pieces[i].put(it) }
        if (moves == (now != null)) return
        moves = now != null
        for (it in pieces) it.enabled = moves
        hangs.enabled = !moves
    }

    private fun Entity.put(piece: ArmPiece) {
        position = piece.at.metres()
        quaternion = piece.turned.let { (x, y, z, w) -> Quat(x.toFloat(), y.toFloat(), z.toFloat(), w.toFloat()) }
        scale = Vector3(piece.wide.toFloat(), piece.long.toFloat(), piece.deep.toFloat())
    }
}

/**
 * The hands of the player's shadow in the full-size garden: they do what the real ones do, wherever the headset sees them.
 * Held between the sun and a bed, a hand is one more thief of its light. The rules know nothing of it.
 */
class PlayersHands(context: Context, private val activity: Activity?, private val scene: InsideScene) {
    private val watch = HandWatch(context)
    private var arms = listOf<ArmShown>()
    private var made = false
    private val thief = HandThief()

    /** The bed whose light a hand takes now. */
    var bed by mutableStateOf<String?>(null)
        private set

    private val memory = context.getSharedPreferences("hands of the shadow", Context.MODE_PRIVATE)

    /** Whether the player has been in a full-size garden of their own game before. The first time there is enough else to see. */
    private val knowsPlace = memory.getBoolean(WAS_HERE, false).also { if (!it && !Visit.game.touring) memory.edit().putBoolean(WAS_HERE, true).apply() }

    /** Whether the player may be asked once whether the headset may follow their hands. */
    var mayAsk by mutableStateOf(knowsPlace && !Visit.game.touring && activity != null && !watch.allowed && !memory.getBoolean(ASKED, false) && watch.exists)
        private set

    /** The body has come, with its two arms as parts of their own. */
    fun join(left: Entity, right: Entity) {
        arms = listOf(ArmShown(true, left, scene.land), ArmShown(false, right, scene.land))
    }

    /** Nothing of this is made for a player whose hands are never seen. */
    private fun make() {
        made = true
        Visit.later {
            // One in each frame: nobody waits for them, and the garden must not stumble.
            val pieces = List(arms.size * ARM_PIECES) { breathe().let { Visit.models.find(ARM_PIECE) } }.filterNotNull()
            if (scene.closed || pieces.size < arms.size * ARM_PIECES || !pieces.all { it.throwsOnlyShadow() }) return@later pieces.forEach { it.destroy(true) }
            pieces.chunked(ARM_PIECES).zip(arms) { its, arm -> arm.add(its) }
        }
    }

    fun tick(figure: Figure?, seconds: Double) {
        if (arms.isEmpty()) return
        watch.tick(seconds)
        val seen = listOf(watch.left, watch.right).map { hand -> hand?.let(scene::inGarden) }
        if (!made && seen.any { it != null }) make()
        arms.forEachIndexed { i, it -> it.tick(figure, seen[i], seconds) }
    }

    /** What a hand held before the sun does to a bed, as long as the player is [free]: nothing in the other hand, and nothing to read. */
    fun steal(free: Boolean, seconds: Double, sounds: Sounds) {
        val palms = if (free && scene.atRest) arms.mapNotNull { it.arm.palm } else emptyList()
        val eyes = if (palms.isEmpty()) null else scene.eyesInGarden().first
        val under = eyes?.let { palms.firstNotNullOfOrNull { palm -> scene.garden.bedUnderHand(palm, eyes, scene.sunNow) } }
        val before = bed
        if (!thief.tick(under?.id, seconds)) return
        bed = thief.bed
        sounds.underHand = bed != null
        scene.beesLeave(bed)
        val at = scene.garden.beds.firstOrNull { it.id == bed || it.id == before } ?: return
        // As under every other shadow: a cool breath of air, and a warm note when the light is back.
        sounds.feel(if (bed != null) Felt.COOL else Felt.WARM, Vec(at.x, LEAVES, at.z).metres())
    }

    fun close() = watch.leave()

    // The question, on a small page that stands upright before the player. It comes once they have looked down at their shadow.

    private var page: Entity? = null
    private var looks = 0.0
    private var asked: Vec? = null

    fun carry(panel: Entity) {
        page = panel
        panel.shown(false)
        scene.pages.addChild(panel)
    }

    /** As long as the player is [free], sees their shadow and looks down at it. The page stays until they have turned away from it for a while. */
    fun offer(free: Boolean, seconds: Double) {
        val panel = page ?: return
        if (!mayAsk) return
        val head = scene.headInGarden
        val at = asked
        if (at == null) {
            looks = if (free && head != null && head.up < LOOKS_DOWN) looks + seconds else 0.0
            if (looks < LOOKS_FOR) return
            asked = scene.showUpright(panel)
            looks = 0.0
        } else {
            looks = if (free && scene.facesTo(at)) 0.0 else looks + seconds
            if (looks < STAYS) return
            panel.shown(false)
            asked = null
            looks = 0.0
        }
    }

    fun answer(yes: Boolean) {
        memory.edit().putBoolean(ASKED, true).apply()
        mayAsk = false
        page?.shown(false)
        if (yes) activity?.let(watch::ask)
    }
}

private const val ASKED = "asked"
private const val WAS_HERE = "was here"

/** How low somebody looks who looks at their own shadow, in degrees, and for how long, in seconds. */
private const val LOOKS_DOWN = -32.0
private const val LOOKS_FOR = 0.8

/** The page goes when they have looked elsewhere for so long, in seconds. */
private const val STAYS = 5.0

/** Where the sound of a shadow over a bed comes from, in metres over the ground. */
private const val LEAVES = 0.6

/** What the strip says while a hand is over a bed, and where to look for the player's own shadow until they were asked. */
internal const val HAND_STEALS = "Your hand is a sun thief too"
internal const val LOOK_DOWN = "Look down: there is your shadow"

@Composable
internal fun HandsQuestion(onAnswer: (Boolean) -> Unit) =
    Column(
        Modifier.width(340.dp).page(rules = 1).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Sentence("Your shadow could lift its hands with you", Modifier.fillMaxWidth(), weight = FontWeight.Bold, lines = 2, largest = 26, align = TextAlign.Center)
        Sentence("If you say yes, the headset asks whether this game may follow them.", Modifier.fillMaxWidth(), color = InkSoft, lines = 3, largest = 22, smallest = 20, align = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            WayOn("Yes", Modifier.weight(1f)) { onAnswer(true) }
            WayOn("No", Modifier.weight(1f), drawing = BACK, quiet = true) { onAnswer(false) }
        }
    }

package sixhours

import kotlin.math.cos
import kotlin.math.sin

/**
 * How the garden stands in front of the player: turned by [turn] degrees about its own vertical, then
 * tipped towards the player by [tip] degrees.
 */
data class Stand(val tip: Double, val turn: Double) {
    private val sinTip = sin(Math.toRadians(tip))
    private val cosTip = cos(Math.toRadians(tip))
    private val sinTurn = sin(Math.toRadians(turn))
    private val cosTurn = cos(Math.toRadians(turn))

    /** A direction in the garden, as the player sees it. */
    fun toRoom(v: Vec): Vec {
        val x = v.x * cosTurn + v.z * sinTurn
        val z = -v.x * sinTurn + v.z * cosTurn
        return Vec(x, v.y * cosTip - z * sinTip, v.y * sinTip + z * cosTip)
    }

    /** A movement of the player's hand, as seen from the garden. */
    fun toGarden(v: Vec): Vec {
        val y = v.y * cosTip + v.z * sinTip
        val z = -v.y * sinTip + v.z * cosTip
        return Vec(v.x * cosTurn - z * sinTurn, y, v.x * sinTurn + z * cosTurn)
    }
}

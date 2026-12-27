package sixhours

/**
 * Whether the system stretches the way of a hand that pinches from afar. The emulator's does: what is pointed at goes as
 * far as the hand seems to sweep over it, many times its own way. Nobody has seen a headset's yet, so the hand is watched.
 */
class Stretched {
    private var told = 0.0
    private var gone = 0.0

    /** The system told of [step], while the hand itself went [hand], in metres. None if that is not known. */
    fun add(step: Double, hand: Double?) {
        if (hand == null) return
        told += step
        gone += hand
    }

    /** As long as nothing speaks against it. A tremble says nothing. */
    val isSo get() = gone < 0.005 || told > gone * 1.8
}

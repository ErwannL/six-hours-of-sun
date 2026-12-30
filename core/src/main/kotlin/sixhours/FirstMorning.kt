package sixhours

/** How long the first morning takes, in seconds, while a garden is still on its way: and once that stands, so many times less. */
private const val DAWN = 5.0
private const val HURRIES = 2.5

/** The sun climbs its rail while the first garden comes. It passes the time, and nobody shall wait for it. */
class FirstMorning(private val sun: Sun, private val aim: Double) {
    private var part = 0.0
    private var pace = 1.0

    val over
        get() = part >= 1

    /** Where the sun is by now. */
    val hour
        get() = if (over) aim else sun.sunrise + (aim - sun.sunrise) * softly(part)

    /** So many [seconds] later. Once the garden [stands] it gets faster, without a jerk. */
    fun tick(seconds: Double, stands: Boolean) {
        if (stands) pace = (pace + seconds * 4).coerceAtMost(HURRIES)
        part += seconds * pace / DAWN
    }
}

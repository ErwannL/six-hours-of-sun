package sixhours

/** What a player wants to hear. One button goes through all of it: some want the birds, but not the music. */
enum class Heard(val label: String, val sounds: Boolean, val music: Boolean) {
    EVERYTHING("Music and garden", sounds = true, music = true),
    GARDEN("Garden only", sounds = true, music = false),
    NOTHING("Muted", sounds = false, music = false);

    val next: Heard
        get() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** What was [saved]. Older versions of the game only knew whether there was [any] sound. */
        fun of(saved: String?, any: Boolean): Heard = entries.find { it.name == saved } ?: if (any) EVERYTHING else NOTHING
    }
}

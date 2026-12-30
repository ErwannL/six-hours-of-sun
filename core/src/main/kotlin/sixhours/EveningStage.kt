package sixhours

/**
 * Who carries the dusk in the player's room. Only a stage can tint all of it, there is only one at a time, and the full-size
 * garden needs that. The system may refuse one, or close it. Then the bowl in the volume does it, and nobody asks again.
 */
enum class EveningStage {
    /** Nobody yet. */
    NONE,

    /** A stage was asked for, and has not come. */
    ASKED,

    /** The dusk is all around. */
    OPEN,

    /** The stage has to go, whether it is there or still on its way. */
    GOES,

    /** The bowl behind the garden, until the app is opened again. */
    BOWL;

    /** Whether it is known who shows an evening that comes now. */
    val decided
        get() = this == OPEN || this == BOWL

    /** Whether nothing of a stage is left that the garden would have to wait for. */
    val clear
        get() = this == NONE || this == BOWL

    fun after(event: StageEvent): EveningStage =
        when (event) {
            StageEvent.ASK -> if (this == NONE) ASKED else this
            // One that comes when nobody wants it any more has to go.
            StageEvent.CAME -> if (this == ASKED) OPEN else this
            StageEvent.LEAVE -> if (this == ASKED || this == OPEN) GOES else this
            StageEvent.WENT -> if (this == GOES) NONE else this
            StageEvent.FAILED -> BOWL
            StageEvent.AFRESH -> if (this == BOWL) NONE else this
        }
}

enum class StageEvent {
    ASK,

    /** It has had its first frame. */
    CAME,

    /** The garden needs the stage, or there is nobody left to see the evening. */
    LEAVE,

    /** It went because it had to, or together with the whole app. */
    WENT,

    /** Not allowed, never seen, closed by the system, or not to be got rid of. */
    FAILED,

    /** The player opens the app again. */
    AFRESH,
}

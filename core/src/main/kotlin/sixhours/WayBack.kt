package sixhours

// Between the garden around the player and the one on the table. No part of the SDK tells where the system has put the
// table, and it may well be somewhere else than where the small garden waits. So no table is ever seen that is
// much smaller than it is: the small garden melts into a soft light while the table, nearly full size, comes out of nothing.
// If both are in the same place, as they are for a player who keeps still, one turns into the other.

/** The size at which they meet, as a part of their size on the table. */
const val MEETS_AT = 0.8

/** The size of the table that comes, for the [part] of its way from 0 to 1. */
fun fromMeeting(part: Double) = MEETS_AT + (1 - MEETS_AT) * softly(part)

/** The size of the small garden that goes, which is [from] when it sets out. */
fun toMeeting(from: Double, part: Double) = from + (MEETS_AT - from) * softly(part)

/** How long each takes to come or to go, and how long after the garden the table sets out, in seconds. */
const val MELTS = 0.5
const val TABLE_FOLLOWS = 0.08

/** How long the light and the petals stay after that, in seconds. */
const val AFTERGLOW = 0.7

/** How solid the small garden still is, so many [seconds] after it began to go. */
fun gardenLeft(seconds: Double) = 1 - softly((seconds - 0.1) / (MELTS - 0.1))

/** How solid the table is, so many [seconds] after it began to come. */
fun tableThere(seconds: Double) = softly(seconds / (MELTS - 0.1))

/** The light in which the small garden goes: it swells as that melts, and is the last of it that is seen. */
fun farewell(seconds: Double) = softly(seconds / 0.35) * (1 - softly((seconds - 0.45) / (MELTS + AFTERGLOW - 0.45)))

/** How golden the table is that has just come, with petals over it, from 0 to 1. */
fun welcome(seconds: Double) = 0.75 * softly(seconds / 0.4) * (1 - softly((seconds - 1.0) / 1.6))

/** How long that lasts, in seconds. */
const val WELCOMES = 2.6

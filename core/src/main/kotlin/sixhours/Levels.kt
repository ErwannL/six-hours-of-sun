package sixhours

import kotlin.math.abs

data class Season(val label: String, val dayOfYear: Int)

val APRIL = Season("1 April", 91)
val JUNE = Season("21 June", 172)
val SEPTEMBER = Season("21 September", 264)
val DECEMBER = Season("21 December", 355)

/** The three houses there are models for, each built the way of the town it is named after. */
enum class Style {
    TOULON,
    EDINBURGH,
    MELBOURNE;

    companion object {
        /**
         * The house that would look at home at [latitude]: a verandah in the south and in the tropics,
         * dark stone where the winters are long, and pale walls in between.
         */
        fun at(latitude: Double) =
            when {
                latitude < COLD_SOUTH -> EDINBURGH
                latitude < 25 -> MELBOURNE
                latitude < 50 -> TOULON
                else -> EDINBURGH
            }
    }
}

/** South of this the summers are as cool as in Scotland. */
private const val COLD_SOUTH = -50.0

/** The country around a garden at full size: one for each of the places the gardens are in. */
enum class Land(private val north: Boolean) {
    TOULON(true),
    EDINBURGH(true),
    TROMSO(true),
    QUITO(false),
    RIO(false),
    MELBOURNE(false);

    /**
     * Whether it is turned about at [latitude]. High hills stand only where its sun is never low. On the other half
     * of the earth that is the other side. On the equator both are alike.
     */
    fun turned(latitude: Double) = abs(latitude) >= TROPICS && north != latitude > 0

    companion object {
        private const val TROPICS = 10

        /** What the country looks like at [latitude]. Far south it is again much as it is far north. */
        fun at(latitude: Double) =
            when {
                abs(latitude) < TROPICS -> QUITO
                abs(latitude) < 25 -> RIO
                latitude in COLD_SOUTH..0.0 -> MELBOURNE
                abs(latitude) < 50 -> TOULON
                abs(latitude) < 62 -> EDINBURGH
                else -> TROMSO
            }
    }
}

data class Place(val label: String, val latitude: Double, val style: Style = Style.at(latitude)) {
    val land = Land.at(latitude)
}

/** A garden to fix. Every bed must be happy on every one of [seasons]. */
data class Level(
    val title: String,
    val brief: String,
    val place: Place,
    val seasons: List<Season>,
    val garden: Garden,
    /** The fewest moves that solve it, as the solver found out. */
    val par: Int = 1,
    /** One true thing about the sun that this garden has just shown, for when it is solved. */
    val fact: String = "",
    /** Somebody guards one of the things, and sleeps only for a while. The brief says so. */
    val nap: Nap? = null,
    /** The hours of the beds are only told once the day has passed: see [DayCount]. The brief says so. */
    val byEye: Boolean = false,
    /** Where the player has a chair, and wants shade at noon: see Seat.kt. The brief says so. */
    val seat: Spot? = null,
) {
    /** The noon sun on each date, for whoever sits there. */
    internal val noons by lazy { seasons.map { Sun(place.latitude, it.dayOfYear).direction(SEAT_HOUR) } }

    /** Solving it in this many moves is still worth a second star. */
    val good = maxOf(par + 2, par * 2)

    fun starsFor(moves: Int) = if (moves <= par) 3 else if (moves <= good) 2 else 1

    fun solvedBy(garden: Garden) = seatShaded(garden) && seasons.all { happyOn(garden, it) }

    fun happyOn(garden: Garden, season: Season): Boolean {
        val sun = Sun(place.latitude, season.dayOfYear)
        return garden.beds.all { bed -> BedDay(garden, bed, sun).hours in bed.crop!!.hours }
    }
}

private val TOULON = Place("Toulon, 43° N", 43.1)
private val EDINBURGH = Place("Edinburgh, 56° N", 55.9)
private val MELBOURNE = Place("Melbourne, 38° S", -37.8)
private val QUITO = Place("Quito, on the equator", -0.2)
private val RIO = Place("Rio, 23° S", -22.9)
private val TROMSO = Place("Tromsø, 70° N", 69.6)

/** The places of the gardens, from south to north. */
val LANDMARKS = listOf(MELBOURNE, RIO, QUITO, TOULON, EDINBURGH, TROMSO)

private fun house(x: Double, z: Double) = Thing("house", Kind.HOUSE, x, z)

private fun shed(x: Double, z: Double, turned: Boolean = false, movable: Boolean = true) =
    Thing("shed", Kind.SHED, x, z, turned, movable)

private fun tree(x: Double, z: Double, movable: Boolean = true) = Thing("tree", Kind.TREE, x, z, movable = movable)

private fun fence(x: Double, z: Double) = Thing("fence", Kind.FENCE, x, z, movable = true)

private fun bed(crop: Crop, x: Double, z: Double, movable: Boolean, turned: Boolean = false, id: String = crop.name.lowercase()) =
    Thing(id, Kind.BED, x, z, turned, movable, crop)

/**
 * The gardens, in the order in which they are played. The places were found with [Solver]: from one
 * garden to the next, fewer and fewer of all the ways to arrange it make everybody happy.
 */
val LEVELS =
    listOf(
        Level(
            title = "Behind the house",
            brief = "The tomatoes were planted where there was room, not where there was light. Move the bed.",
            place = TOULON,
            seasons = listOf(APRIL),
            garden =
                Garden(
                    listOf(
                        house(-1.0, 2.25),
                        bed(Crop.TOMATO, -1.5, 0.5, true),
                        shed(-3.5, 0.0, turned = true, movable = false),
                        tree(0.5, -3.5, movable = false),
                    )
                ),
            par = 1,
            fact = "At noon the sun over Toulon is always in the south. The north side of a house is its shady side, all year.",
        ),
        Level(
            title = "North of here",
            brief = "Edinburgh in September. The sun is low and every shadow is long.",
            place = EDINBURGH,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        house(-1.5, 3.0),
                        // In the sun but for the fence, which is low, and here that is enough.
                        bed(Crop.TOMATO, -2.0, -2.0, true),
                        bed(Crop.FERN, 3.5, -1.5, true),
                        tree(3.0, 0.5, movable = false),
                        fence(-2.0, -1.0),
                    )
                ),
            par = 2,
            fact = "In late September the sun over Edinburgh climbs to 34 degrees and no higher. Even at noon, your shadow is longer than you are.",
        ),
        Level(
            title = "The shed in the way",
            brief = "Both beds stay. The shed only moves while Odile's father sleeps, from 13:00 to 15:00.",
            place = TOULON,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        house(1.0, 3.25),
                        bed(Crop.TOMATO, 0.5, -1.5, false, turned = true),
                        bed(Crop.LETTUCE, 1.0, -3.0, false),
                        shed(-1.0, -0.5, turned = true),
                        tree(2.0, -3.5),
                    )
                ),
            par = 2,
            fact = "Shade is a visitor. It comes from the west in the morning, and by evening it has crossed over to the east.",
            nap = AFTER_LUNCH,
        ),
        Level(
            title = "Upside down",
            brief = "Melbourne in April, which is autumn there. Find the sun before you move anything.",
            place = MELBOURNE,
            seasons = listOf(APRIL),
            garden =
                Garden(
                    listOf(
                        house(-1.5, -1.25),
                        // On the very spot that the ferns need.
                        bed(Crop.TOMATO, 0.5, 1.0, true),
                        bed(Crop.FERN, 2.0, -3.0, true),
                        shed(-1.5, 1.0, movable = false),
                        tree(1.5, 3.5, movable = false),
                    )
                ),
            par = 2,
            fact = "In Melbourne the noon sun stands in the north. Turn to face it and it crosses the sky from right to left.",
        ),
        Level(
            title = "Company for the ferns",
            brief = "Tomatoes want the sun and ferns want none of it. Neither bed moves. Everything else does.",
            place = TOULON,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        bed(Crop.FERN, 0.5, -2.5, false, turned = true),
                        bed(Crop.TOMATO, 0.0, 0.5, false),
                        tree(1.0, 2.0),
                        shed(2.5, -4.0, turned = true),
                        fence(-0.5, 3.0),
                    )
                ),
            par = 2,
            fact = "Around 21 September day and night are equally long, twelve hours or so, wherever on earth your garden is.",
        ),
        Level(
            title = "Spring and summer",
            brief = "Lettuce from April to June: never too little light, never too much. Check both dates.",
            place = TOULON,
            seasons = listOf(APRIL, JUNE),
            garden =
                Garden(
                    listOf(
                        house(-1.25, 3.25),
                        bed(Crop.LETTUCE, -0.5, 0.0, true),
                        shed(-4.0, -4.0),
                        tree(3.0, -2.5),
                    )
                ),
            par = 2,
            fact = "From 1 April to 21 June the day in Toulon grows by more than two and a half hours. The lettuce notices before you do.",
        ),
        Level(
            title = "The shortest day",
            brief = "No numbers here. Read the shadows, then press Play. The beds tell when the day is over.",
            place = TOULON,
            seasons = listOf(DECEMBER),
            garden =
                Garden(
                    listOf(
                        house(-1.25, 3.0),
                        bed(Crop.TOMATO, -1.5, 1.0, true),
                        bed(Crop.MINT, 0.0, -0.5, true, turned = true),
                        shed(4.0, 3.0, movable = false),
                        tree(1.0, -3.0, movable = false),
                    )
                ),
            par = 2,
            fact = "On 21 December in Toulon a shadow at noon is more than twice as long as the thing that throws it. In winter, light is found south of the house or not at all.",
            byEye = true,
        ),
        Level(
            title = "One tree, two beds",
            brief = "Two beds of lettuce are burning. There is one tree, and its shadow has all day.",
            place = TOULON,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        house(1.75, -3.25),
                        bed(Crop.LETTUCE, -3.0, -3.5, false),
                        bed(Crop.LETTUCE, 4.0, -1.5, false, id = "lettuce-2"),
                        tree(3.0, -0.5),
                        shed(1.5, 2.5),
                    )
                ),
            par = 2,
            fact = "Every shadow points west in the morning and east in the evening. A tree between two beds can serve them both in one day.",
        ),
        Level(
            title = "No shade at noon",
            brief = "The ferns want shade, and so do you: at noon, in your chair. No wall helps then.",
            place = RIO,
            seasons = listOf(DECEMBER),
            garden =
                Garden(
                    listOf(
                        bed(Crop.FERN, -1.5, -1.0, false, turned = true),
                        bed(Crop.SUNFLOWER, -1.0, -4.0, false),
                        tree(0.0, 0.5),
                        shed(2.0, 3.5),
                        fence(1.0, 1.0),
                    )
                ),
            par = 2,
            fact = "On 21 December the noon sun is within a degree of straight above Rio. A wall loses its shadow then. A tree keeps it, right under itself.",
            // Beside the ferns, and looking at them. The sunflowers are on the right.
            seat = Spot(0.75, -1.0, -1.0, 0.0, underLeaves = true),
        ),
        Level(
            title = "Both sides of the house",
            brief = "The ferns are fine in December and burn in June. On the equator, shade changes sides.",
            place = QUITO,
            seasons = listOf(JUNE, DECEMBER),
            garden =
                Garden(
                    listOf(
                        house(0.5, -0.5),
                        bed(Crop.FERN, 0.5, -3.0, true, turned = true),
                        bed(Crop.TOMATO, 1.0, 4.5, false),
                        tree(-2.0, -3.5, movable = false),
                        fence(-2.0, 4.5),
                    )
                ),
            par = 2,
            fact = "In Quito the noon sun stands in the north from March to September and in the south for the rest of the year. The day lasts twelve hours whatever it does.",
        ),
        Level(
            title = "The sun that never sets",
            brief = "The sun looks behind everything sooner or later. The ferns ask for one dark corner.",
            place = TROMSO,
            seasons = listOf(JUNE),
            garden =
                Garden(
                    listOf(
                        house(0.25, -2.25),
                        bed(Crop.FERN, 2.5, -4.0, true),
                        shed(-2.0, 1.0, turned = true),
                        fence(2.0, 2.0),
                        tree(0.5, 3.5, movable = false),
                    )
                ),
            par = 2,
            fact = "From late May to late July the sun over Tromsø does not set. At midnight it stands due north, and shines on the walls nobody thought to shade.",
        ),
        Level(
            title = "Home for the winter",
            brief = "Three beds, three wishes, two seasons. You know the sun by now.",
            place = TOULON,
            seasons = listOf(SEPTEMBER, DECEMBER),
            garden =
                Garden(
                    listOf(
                        house(-0.75, 3.5),
                        bed(Crop.STRAWBERRY, 3.0, -2.5, true),
                        bed(Crop.LETTUCE, -3.0, -0.5, true),
                        bed(Crop.FERN, 3.0, -4.0, true, turned = true),
                        tree(-1.5, -1.0),
                        shed(-3.0, -3.0),
                    )
                ),
            par = 3,
            fact = "From one solstice to the other the noon sun moves by 47 degrees, over Toulon as over Edinburgh and Melbourne. Every garden is really two.",
        ),
    )

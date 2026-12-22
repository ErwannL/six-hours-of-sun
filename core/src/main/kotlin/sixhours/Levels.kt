package sixhours

data class Season(val label: String, val dayOfYear: Int)

val APRIL = Season("1 April", 91)
val JUNE = Season("21 June", 172)
val SEPTEMBER = Season("21 September", 264)

data class Place(val label: String, val latitude: Double)

/** A garden to fix. Every bed must be happy on every one of [seasons]. */
data class Level(
    val title: String,
    val brief: String,
    val place: Place,
    val seasons: List<Season>,
    val garden: Garden,
) {
    fun solvedBy(garden: Garden) = seasons.all { happyOn(garden, it) }

    fun happyOn(garden: Garden, season: Season): Boolean {
        val sun = Sun(place.latitude, season.dayOfYear)
        return garden.beds.all { bed -> BedDay(garden, bed, sun).hours in bed.crop!!.hours }
    }
}

private val TOULON = Place("Toulon, 43° N", 43.1)
private val EDINBURGH = Place("Edinburgh, 56° N", 55.9)
private val MELBOURNE = Place("Melbourne, 38° S", -37.8)

private fun house(x: Double, z: Double) = Thing("house", Kind.HOUSE, x, z)

private fun bed(crop: Crop, x: Double, z: Double, movable: Boolean) =
    Thing(crop.name.lowercase(), Kind.BED, x, z, movable = movable, crop = crop)

val LEVELS =
    listOf(
        Level(
            title = "Behind the house",
            brief = "The tomatoes were planted where there was room, not where there was light. Move the bed.",
            place = TOULON,
            seasons = listOf(APRIL),
            garden = Garden(listOf(house(0.0, 1.0), bed(Crop.TOMATO, 0.0, -1.75, true))),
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
                        bed(Crop.TOMATO, -2.0, -1.0, true),
                        bed(Crop.FERN, 2.5, -2.0, true),
                        Thing("tree", Kind.TREE, 3.0, 0.5),
                        Thing("fence", Kind.FENCE, -2.0, -4.0, movable = true),
                    )
                ),
        ),
        Level(
            title = "The shed in the way",
            brief = "Both beds are dug and they stay. The lettuce burns in full sun, the tomatoes need it.",
            place = TOULON,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        house(-2.0, -3.75),
                        bed(Crop.TOMATO, 1.0, 0.0, false),
                        bed(Crop.LETTUCE, 3.5, -1.0, false),
                        Thing("shed", Kind.SHED, 1.0, 1.5, movable = true),
                        Thing("tree", Kind.TREE, -3.0, 2.0),
                    )
                ),
        ),
        Level(
            title = "Upside down",
            brief = "Melbourne in April, which is autumn there. Find the sun before you move anything.",
            place = MELBOURNE,
            seasons = listOf(APRIL),
            garden =
                Garden(
                    listOf(
                        house(0.0, -1.0),
                        bed(Crop.TOMATO, 0.0, 1.5, true),
                        bed(Crop.FERN, 0.0, -3.5, true),
                        Thing("shed", Kind.SHED, 3.5, 3.5, movable = true),
                    )
                ),
        ),
        Level(
            title = "Company for the ferns",
            brief = "Tomatoes want the sun and ferns want none of it. Neither bed moves. Everything else does.",
            place = TOULON,
            seasons = listOf(SEPTEMBER),
            garden =
                Garden(
                    listOf(
                        bed(Crop.FERN, -1.0, -0.5, false),
                        bed(Crop.TOMATO, 2.75, -0.5, false),
                        Thing("tree", Kind.TREE, -1.0, 1.0, movable = true),
                        Thing("shed", Kind.SHED, 3.0, 1.5, movable = true),
                        Thing("fence", Kind.FENCE, 0.0, 4.0, movable = true),
                    )
                ),
        ),
        Level(
            title = "Spring and summer",
            brief = "Lettuce from April to June: never too little light, never too much. Check both dates.",
            place = TOULON,
            seasons = listOf(APRIL, JUNE),
            garden =
                Garden(
                    listOf(
                        house(0.0, 3.5),
                        bed(Crop.LETTUCE, 0.0, 0.0, true),
                        Thing("shed", Kind.SHED, -3.0, -1.0, movable = true),
                    )
                ),
        ),
    )

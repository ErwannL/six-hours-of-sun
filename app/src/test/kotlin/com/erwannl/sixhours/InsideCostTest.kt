package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertTrue
import sixhours.ARM_PIECES
import sixhours.Kind
import sixhours.looks
import sixhours.LEVELS
import sixhours.arrival
import sixhours.Flight
import sixhours.Sun
import sixhours.Wind
import sixhours.propsAround

/** What one look around the full-size garden costs. A headset draws it twice, 72 times a second. */
class InsideCostTest {
    private val known = mutableMapOf<String, Int>()

    private fun triangles(name: String) = known.getOrPut(name) { ModelFile(name).triangles }

    @Test
    fun `the full-size garden stays under 252,000 triangles, with the pale shape of a hint`() {
        for (level in LEVELS) {
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val grass = lawnModels(level.garden, spot, Wind.of(level.place.land)).sumOf { it.model.triangleIndices.size / 3 }
            val things =
                level.garden.things.sumOf {
                    when (it.kind) {
                        Kind.HOUSE -> triangles(level.place.house)
                        // The heaviest of its moods.
                        Kind.BED -> triangles("bed") + it.crop!!.looks.maxOf { look -> triangles(it.crop!!.modelOf(look)) }
                        else -> triangles(it.kind.name.lowercase())
                    }
                }
            val props = level.garden.propsAround(spot, Sun(level.place.latitude, level.seasons[0].dayOfYear)).sumOf { triangles(it.prop.name.lowercase()) }
            // The father's chair comes with the answer of one garden, and is reckoned everywhere.
            val chair = triangles("chair")
            // Never drawn itself, but it throws a shadow. Its arms hang, or others move in their place.
            val arms = ModelFile(PLAYER).parts.filter { it.name.startsWith("arm_") }.sumOf { it.triangles }
            val player = triangles(PLAYER) - arms + maxOf(arms, 2 * ARM_PIECES * triangles(ARM_PIECE))
            val animals = triangles("robin") + 3 * triangles("bee") + ModelFile("cat").shownOfCat().sumOf { it.triangles } + triangles("hedgehog")
            // The meadow that spreads while the garden grows is gone when all the rest is there.
            val around = ModelFile(MEADOW).atRest + triangles(level.place.country)
            // Of what grows at the feet of things only that is shown which has one.
            val feet = ModelFile(level.place.border).parts.filter { it.name.startsWith("foot_") && level.garden.things.none { t -> it.name == "foot_" + t.kind.name.lowercase() } }.sumOf { it.triangles }
            val visitors = triangles(level.place.visitor) * Flight.count(level.place.land)
            val border = triangles(level.place.border) - feet
            val pale = level.garden.things.filter { it.movable }.maxOf { palePartsOf(it, plants = false) { name -> ModelFile(name) }.sumOf { part -> part.triangles } }
            // Two domes of 48 by 24 squares, the sun, and its path.
            val sky = 2 * 48 * 24 * 2 + 1500 + 1100
            val all = grass + things + props + chair + player + animals + around + border + visitors + sky + pale
            println("${level.title}: $all = grass $grass, things $things, props $props, animals $animals, field and land $around, plants $border, visitors $visitors, sky $sky, hint $pale")
            assertTrue(all < 252_000, "${level.title}: $all")
        }
    }
}

package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertTrue
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Sun
import sixhours.propsAround
import sixhours.standingSpot

/** What one look around the full-size garden costs. A headset draws it twice, 72 times a second. */
class InsideCostTest {
    private val known = mutableMapOf<String, Int>()

    private fun triangles(name: String) = known.getOrPut(name) { ModelFile(name).triangles }

    @Test
    fun `the full-size garden stays under 220,000 triangles`() {
        for (level in LEVELS) {
            val spot = level.garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val grass = lawnModels(level.garden, spot).sumOf { it.first.triangleIndices.size / 3 }
            val things =
                level.garden.things.sumOf {
                    when (it.kind) {
                        Kind.HOUSE -> triangles(level.place.house)
                        // The heavier of the two: a bed in bloom.
                        Kind.BED -> triangles("bed") + maxOf(triangles(it.crop!!.model), triangles("${it.crop!!.model}_sad"))
                        else -> triangles(it.kind.name.lowercase())
                    }
                }
            val props = level.garden.propsAround(spot, Sun(level.place.latitude, level.seasons[0].dayOfYear)).sumOf { triangles(it.prop.name.lowercase()) }
            // The father's chair comes with the answer of one garden, and is reckoned everywhere.
            val chair = triangles("chair")
            val animals = triangles("robin") + 3 * triangles("bee") + triangles("cat") + triangles("hedgehog")
            val around = triangles(MEADOW) + triangles(level.place.country)
            // Two domes of 48 by 24 squares, the sun, and its path.
            val sky = 2 * 48 * 24 * 2 + 1500 + 1100
            val all = grass + things + props + chair + animals + around + sky
            println("${level.title}: $all = grass $grass, things $things, props $props, animals $animals, field and land $around, sky $sky")
            assertTrue(all < 220_000, "${level.title}: $all")
        }
    }
}

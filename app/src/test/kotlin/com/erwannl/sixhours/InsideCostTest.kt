package com.erwannl.sixhours

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertTrue
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Sun
import sixhours.propsAround
import sixhours.standingSpot

/** What one look around the full-size garden costs. A headset draws it twice, 72 times a second. */
class InsideCostTest {
    private val models = File("src/main/assets/models")

    /** Read from the header of the file: every mesh in it, by the count of its indices. */
    private fun triangles(name: String): Int {
        val raw = File(models, "$name.glb").readBytes()
        val header = String(raw, 20, ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).getInt(12))
        val counts = Regex("\\{[^{}]*\\}").findAll(header.substringAfter("\"accessors\"")).map { it.value }.toList()
        return Regex("\"indices\"\\s*:\\s*(\\d+)").findAll(header).sumOf { found ->
            Regex("\"count\"\\s*:\\s*(\\d+)").find(counts[found.groupValues[1].toInt()])!!.groupValues[1].toInt() / 3
        }
    }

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
            val animals = triangles("robin") + 3 * triangles("bee") + triangles("cat") + triangles("hedgehog")
            // Two domes of 48 by 24 squares, and the little sun.
            val sky = 2 * 48 * 24 * 2 + 1500
            val all = grass + things + props + animals + triangles("meadow") + sky
            println("${level.title}: $all = grass $grass, things $things, props $props, animals $animals, meadow ${triangles("meadow")}, sky $sky")
            assertTrue(all < 220_000, "${level.title}: $all")
        }
    }
}

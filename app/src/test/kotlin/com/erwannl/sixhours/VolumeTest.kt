package com.erwannl.sixhours

import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.DOTS_PER_METRE
import sixhours.EASEL_AT
import sixhours.EYE
import sixhours.HAND_FROM
import sixhours.HAND_TO
import sixhours.INTO_THE_LIGHT
import sixhours.LARGER
import sixhours.LEVELS
import sixhours.METRE_ON_TABLE
import sixhours.SUN_PATH
import sixhours.SUN_RADIUS
import sixhours.Stand
import sixhours.Sun
import sixhours.TIPPED
import sixhours.VOLUME
import sixhours.Vec
import sixhours.bestTurn
import sixhours.fingersOnBed
import sixhours.fingersOnSun
import sixhours.lookingAt
import sixhours.roomAround

class VolumeTest {
    private val turns = (0 until 360 step 3).map { Stand(TIPPED, it.toDouble()) }

    /** Whether something flat of this size, face to the player, lies in the volume with its middle at [at]. */
    private fun whole(at: Vec, halfX: Double, halfY: Double) =
        listOf(-1, 1).all { x -> listOf(-1, 1).all { y -> roomAround(at + Vec(x * halfX, y * halfY, 0.0)) > 0 } }

    @Test
    fun `the manifest asks for the same volume as the app`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val size = Regex("defaultsize\" android:value=\"([^\"]+)\"").find(manifest)!!.groupValues[1]
        assertEquals(listOf(VOLUME.x, VOLUME.y, VOLUME.z), size.split("x").map { it.toDouble() })
        // What the system allows, from its own log: 640 to 5400 pixels, at two pixels to a dot.
        for (side in listOf(VOLUME.x, VOLUME.y, VOLUME.z)) assertTrue(side * DOTS_PER_METRE * 2 in 640.0..5400.0)
    }

    @Test
    fun `the hour is never cut, wherever the sun carries it`() {
        // "10:00" with its little sun is about 136 dots wide and 46 high.
        val halfX = 136 / DOTS_PER_METRE * LARGER / 2
        val halfY = 46 / DOTS_PER_METRE * LARGER / 2
        for (stand in turns) for (latitude in listOf(-80.0, -37.8, 0.0, 43.1, 69.6, 80.0)) for (day in listOf(91, 172, 264, 355)) {
            val sun = Sun(latitude, day)
            if (sun.dayLength == 0.0) continue
            for (i in 0..48) {
                val at = EASEL_AT + stand.toRoom(sun.direction(sun.sunrise + sun.dayLength * i / 48) * SUN_PATH)
                val sign = at + Vec(0.0, SUN_RADIUS * 1.15 + 0.034 * LARGER, 0.05 * LARGER)
                assertTrue(whole(sign, halfX, halfY), "$latitude on day $day, turned ${stand.turn}: $sign")
            }
        }
    }

    @Test
    fun `the hand of light is whole, wherever it goes`() {
        val level = LEVELS[0]
        val stand = Stand(TIPPED, level.garden.bestTurn(TIPPED, level.place.latitude))
        val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
        val bed = level.garden[INTO_THE_LIGHT.id]
        // The player may have turned the table, and pulled the sun anywhere.
        val tips =
            (0..100).flatMap { i -> (turns + stand).map { fingersOnSun(sun.direction(sun.sunrise + sun.dayLength * i / 100), it) } } +
                (0..100).flatMap { i -> (turns + stand).map { INTO_THE_LIGHT.at(bed, i / 100.0).let { (x, z) -> fingersOnBed(x, z, it) } } }
        for (tip in tips) {
            val (yaw, pitch) = (tip - EASEL_AT).lookingAt(EYE).let { (a, b) -> Math.toRadians(a) to Math.toRadians(-b) }
            for (x in listOf(HAND_FROM.x, HAND_TO.x)) for (y in listOf(HAND_FROM.y, HAND_TO.y)) for (z in listOf(HAND_FROM.z, HAND_TO.z)) {
                // Nodded first, then turned, as the app does it.
                val up = y * cos(pitch) - z * sin(pitch)
                val on = y * sin(pitch) + z * cos(pitch)
                val corner = tip + Vec(x * cos(yaw) + on * sin(yaw), up, -x * sin(yaw) + on * cos(yaw))
                assertTrue(roomAround(corner) > 0, "$tip: $corner")
            }
        }
    }

    @Test
    fun `the words of the tour are whole`() {
        val half = CAPTION_WIDE / 2.0
        val yaw = Math.toRadians(CAPTION_YAW.toDouble())
        for (side in listOf(-1, 1)) {
            val end = CAPTION_AT + Vec(side * half * cos(yaw), 0.0, -side * half * sin(yaw))
            assertTrue(whole(end, 0.0, half * CAPTION_HIGH), "$end")
        }
    }

    @Test
    fun `the name of a thief is never cut at the sides`() {
        // The smallest thing that can stand in a corner is a shed, turned either way.
        for (stand in turns) for (x in listOf(-4.0, 4.0)) for (z in listOf(-4.25, 4.25)) for ((a, b) in listOf(x to z, z to x)) {
            val at = EASEL_AT + stand.toRoom(Vec(a, 2.7, b) * METRE_ON_TABLE)
            assertTrue(abs(at.x) + NAME_WIDE / 2 < VOLUME.x / 2, "turned ${stand.turn}: $at")
        }
    }
}

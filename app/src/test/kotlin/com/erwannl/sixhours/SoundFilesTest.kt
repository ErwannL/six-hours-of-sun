package com.erwannl.sixhours

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.FELT_GAP
import sixhours.LEVELS
import sixhours.Sun
import sixhours.Voice

/** Nobody hears the sounds here, so they are measured. */
class SoundFilesTest {
    private class Recording(val samples: List<Float>, val rate: Int) {
        val seconds = samples.size.toDouble() / rate
        val rms = sqrt(samples.sumOf { (it * it).toDouble() } / samples.size)
    }

    private fun recording(name: String): Recording {
        val data = ByteBuffer.wrap(File("src/main/assets/audio/$name.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        // The files are written by our own script: 44 bytes of header, then one channel of 16 bits.
        return Recording(List((data.capacity() - 44) / 2) { data.getShort(44 + 2 * it) / 32767f }, data.getInt(24))
    }

    @Test
    fun `the shadow and the light are quieter than the music and do not click`() {
        val music = listOf("dawn", "noon", "dusk").minOf { recording(it).rms }
        for (name in listOf("cool", "warm")) {
            val sound = recording(name)
            assertTrue(sound.rms < music * 0.6, "$name: ${sound.rms} against $music")
            assertTrue(sound.samples.maxOf { abs(it) } < 0.12f, name)
            assertEquals(0f, (sound.samples.take(16) + sound.samples.takeLast(16)).maxOf { abs(it) }, 0.0002f, name)
            // It is over before the next one of its kind can come, which would cut it off.
            assertTrue(sound.seconds * 1000 < FELT_GAP, name)
        }
    }

    @Test
    fun `every sound of the garden has its file`() {
        for (sound in Sound.entries - Sound.PICK - Sound.PUT) assertTrue(recording(sound.name.lowercase()).seconds > 0.3, sound.name)
    }

    private val score = listOf("dawn", "noon", "dusk", "company", "full")

    @Test
    fun `whoever goes on without an end has no seam, and whoever rests ends in silence`() {
        for (voice in Voice.entries) {
            val sound = recording(voice.file)
            if (voice.rests == null) {
                val steps = sound.samples.zipWithNext { a, b -> abs(a - b) }
                assertTrue(abs(sound.samples.first() - sound.samples.last()) <= steps.max(), voice.name)
            } else {
                assertEquals(voice.seconds, sound.seconds, 0.05, voice.name)
                assertEquals(0f, (sound.samples.take(4) + sound.samples.takeLast(16)).maxOf { abs(it) }, 0.0005f, voice.name)
            }
        }
    }

    @Test
    fun `nothing is cut off at the top when a garden is solved, whoever sings and at any hour`() {
        val rate = 24000
        val files = mutableMapOf<String, Recording>()
        for (level in LEVELS) for (season in level.seasons) for (part in listOf(0.0, 0.25, 0.5, 0.95)) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val hour = sun.sunrise + sun.dayLength * part
            val life = Voice.on(level.place.land, sun).associate { it.file to it.loudness(level.place.land, sun, hour) }
            // The dawn stem and the noon stem at once are more than is ever heard.
            val mix = life + listOf("dawn", "noon", "company", "full", "solved", "happy", "put_wood0").associateWith { 1.0 }
            val sum = FloatArray(5 * rate)
            mix.entries.forEachIndexed { n, (name, loud) ->
                val sound = files.getOrPut(name) { recording(name) }
                val once = name in listOf("solved", "happy", "put_wood0") || Voice.entries.any { it.file == name && it.rests != null }
                // Loops are met anywhere, and what is played begins now.
                val start = if (once) 0 else n * 7919 % sound.samples.size
                for (k in sum.indices) {
                    val at = start + (k.toLong() * sound.rate / rate).toInt()
                    if (once && at >= sound.samples.size) break
                    sum[k] += (sound.samples[at % sound.samples.size] * loud).toFloat()
                }
            }
            assertTrue(sum.maxOf { abs(it) } < 0.9f, "${level.title}, $hour h: ${sum.maxOf { abs(it) }}")
        }
    }

    @Test
    fun `noon is quieter than dawn unless the cicadas sing`() {
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val land = level.place.land
            fun power(hour: Double) = Voice.on(land, sun).filter { it != Voice.WIND }.sumOf { voice -> (voice.loudness(land, sun, hour) * recording(voice.file).rms).let { it * it } }
            val dawn = power(if (sun.neverSets) 4.0 else sun.sunrise + 0.5)
            if (Voice.CICADAS.loudness(land, sun, 12.0) < 0.1) assertTrue(power(12.0) < dawn / 1.3, "${level.title}: $dawn, then ${power(12.0)}")
        }
    }

    @Test
    fun `the last scene ends more quietly than a puzzle, and longer`() {
        val (seen, solved) = recording("seen") to recording("solved")
        assertTrue(seen.rms < solved.rms && seen.seconds > solved.seconds)
    }
}

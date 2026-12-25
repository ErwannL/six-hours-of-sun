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
}

package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class AheadTest {
    @Test
    fun `whoever comes while it is made gets the same, once`() = runBlocking {
        val ahead = Ahead<String, Int>()
        assertNull(ahead.take("lawn"))
        var made = 0
        val making = async { ahead.make("lawn") { delay(20); ++made } }
        yield()
        assertEquals(1, ahead.take("lawn"))
        assertNull(ahead.take("lawn"))
        making.await()
        assertEquals(1, made)
    }

    @Test
    fun `nobody gets what was made for something else, or waits for what failed`() = runBlocking {
        val ahead = Ahead<String, Int>()
        ahead.make("one garden") { 1 }
        assertNull(ahead.take("another"))
        runCatching { ahead.make("lawn") { error("no picture") } }
        assertNull(ahead.take("lawn"))
    }
}

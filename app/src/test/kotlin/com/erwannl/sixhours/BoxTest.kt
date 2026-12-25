package com.erwannl.sixhours

import com.pico.spatial.core.math.Vector3
import kotlin.test.Test
import kotlin.test.assertEquals

class BoxTest {
    @Test
    fun `a box reaches from its lowest to its highest corner`() {
        val box = boxBetween(Vector3(-5f, 0f, 1f), Vector3(5f, 0.5f, 4f))
        assertEquals(Vector3(-5f, 0f, 1f), box.min)
        assertEquals(Vector3(5f, 0.5f, 4f), box.max)
    }
}

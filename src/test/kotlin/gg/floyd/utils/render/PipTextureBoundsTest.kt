package gg.floyd.utils.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PipTextureBoundsTest {
    @Test fun `ordinary scaled panels keep their exact resolution`() {
        assertEquals(600 to 120, PipTextureBounds.dimensions(10, 20, 210, 60, 3, 16384))
    }
    @Test fun `camera plane sized panel cannot exceed the driver limit`() {
        assertNull(PipTextureBounds.dimensions(0, 0, 100000, 100, 3, 16384))
        assertNull(PipTextureBounds.dimensions(0, 0, 2000, 100, 3, 4096))
    }
    @Test fun `overflow and enormous area are rejected before allocation`() {
        assertNull(PipTextureBounds.dimensions(Int.MIN_VALUE, 0, Int.MAX_VALUE, 10, 4, 16384))
        assertNull(PipTextureBounds.dimensions(0, 0, 8192, 8192, 1, 16384))
        assertNull(PipTextureBounds.dimensions(0, 0, 10, 10, 0, 16384))
    }
}

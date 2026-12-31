package gg.floyd.features.impl.cosmetic

import com.google.gson.Gson
import java.util.Base64
import kotlin.test.*

class SharedPixelsTest {
    @Test fun animationAndBounds() {
        val bytes = Base64.getDecoder().decode(CapePixels.encode(2, 1, intArrayOf(70, 100)) { frame, x, _ ->
            if (x == 0) 0x00123456 else 0xff123456.toInt() + frame
        })
        val decoded = CapePixels.decode(bytes)
        assertContentEquals(intArrayOf(70, 100), decoded.delays)
        assertContentEquals(intArrayOf(0, 0xff123457.toInt()), decoded.pixels[1])
        assertFailsWith<IllegalArgumentException> { CapePixels.decode(bytes.copyOf(bytes.size - 1)) }
        val big = Base64.getDecoder().decode(CapePixels.encode(1000, 2000, IntArray(128) { 20 }) { _, _, _ -> -1 })
        assertTrue(big.size <= CapePixels.MAX_BYTES)
        assertEquals(2560, CapePixels.decode(big).delays.sum())
    }

    @Test fun appearanceCompatibility() {
        val old = Gson().fromJson("{}" , SharedAppearance::class.java).sanitized()
        assertFalse(old.chinaHat.enabled)
        val next = old.copy(model = SharedModelAppearance(true, "Low Poly Tung"),
            cape = SharedCapeAppearance(true, "a".repeat(64)), cone = SharedConeAppearance(true),
            chinaHat = SharedChinaHat(true, angles = 125, position = Float.NaN)).sanitized()
        assertEquals("Low Poly Tung", next.model.id)
        assertEquals(90, next.chinaHat.angles)
        assertEquals(.1f, next.chinaHat.position)
        assertFalse(next.cone.enabled)
        assertEquals("a".repeat(64), next.cape.id)
    }
}

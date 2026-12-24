package gg.floyd.features.impl.cosmetic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SelectionResolutionCacheTest {
    private class Shown(val aspect: Float)

    private val fallback = Shown(CapeAspect.FALLBACK)

    @Test
    fun `an unreadable file is opened once however often the state is read`() {
        val cache = SelectionResolutionCache<Shown>()
        var opens = 0

        val reads = List(6) { cache.get("broken.gif", fallback) { opens++; error("corrupt gif") } }

        assertEquals(1, opens)
        assertEquals(6, reads.count { it === fallback })
    }

    @Test
    fun `a failed read reports the fallback aspect rather than the previous cape's`() {
        val cache = SelectionResolutionCache<Shown>()
        val tall = cache.get("tall.png", fallback) { Shown(CapeAspect.of(16, 32)) }
        val wide = cache.get("wide.png", fallback) { Shown(CapeAspect.of(64, 16)) }
        val broken = cache.get("broken.gif", fallback) { error("corrupt gif") }

        assertEquals(0.5f, tall.aspect)
        assertEquals(4.0f, wide.aspect)
        assertSame(fallback, broken)
        assertEquals(2.0f, broken.aspect)
    }

    @Test
    fun `changing the selection or reloading resolves again`() {
        val cache = SelectionResolutionCache<Shown>()
        var opens = 0
        fun read(selected: String) = cache.get(selected, fallback) { opens++; error("corrupt") }

        read("a.gif"); read("a.gif")
        assertEquals(1, opens)
        read("b.gif"); read("b.gif")
        assertEquals(2, opens)
        cache.reload()
        read("b.gif")
        assertEquals(3, opens)
    }

    @Test
    fun `a degenerate image size gets the fallback aspect`() {
        assertEquals(CapeAspect.FALLBACK, CapeAspect.of(0, 0))
        assertEquals(CapeAspect.FALLBACK, CapeAspect.of(10, 0))
        assertEquals(2.5f, CapeAspect.of(10, 4))
    }
}

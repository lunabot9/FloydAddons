package gg.floyd.features.impl.cosmetic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CosmeticSelectionTest {
    private val missing = "not-available.png"

    /** Mirrors how cape, cone hat and skin resolve a texture: the saved string is only read. */
    private fun resolve(saved: String, available: List<String>): Pair<String?, String> {
        val display = CosmeticSelection.displayFile(saved, available)
        return display to saved
    }

    @Test
    fun `missing cape selection displays first file but stays as saved`() {
        val (display, saved) = resolve(missing, listOf("animated.gif", "default_cape.png"))
        assertEquals("animated.gif", display)
        assertEquals(missing, saved)
    }

    @Test
    fun `missing cone hat selection displays first file but stays as saved`() {
        val (display, saved) = resolve(missing, listOf("Floyd.png", "other.png"))
        assertEquals("Floyd.png", display)
        assertEquals(missing, saved)
    }

    @Test
    fun `missing skin selection displays first file but stays as saved`() {
        val (display, saved) = resolve(missing, listOf("george-floyd.png"))
        assertEquals("george-floyd.png", display)
        assertEquals(missing, saved)
    }

    @Test
    fun `present selection wins over earlier files`() {
        assertEquals("b.png", CosmeticSelection.displayFile("b.png", listOf("a.png", "b.png")))
        assertEquals("B.png", CosmeticSelection.displayFile("b.PNG", listOf("a.png", "B.png")))
    }

    @Test
    fun `blank selection displays first file and no files displays nothing`() {
        assertEquals("a.png", CosmeticSelection.displayFile("", listOf("a.png", "b.png")))
        assertNull(CosmeticSelection.displayFile(missing, emptyList()))
    }
}

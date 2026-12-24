package gg.floyd.clickgui

import gg.floyd.features.Category
import gg.floyd.features.ModuleCatalog
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FloydSidebarLayoutTest {
    private val categories = Category.active(ModuleCatalog.modules).map { it.name }
    private val categoryCount = categories.size

    /** Windows in pixels at a base density, from 854x480 up to 4K at 200%. */
    private val screens = listOf(
        Triple(854, 480, 1f), Triple(1280, 720, 1f), Triple(1366, 768, 1f), Triple(1920, 1080, 1f),
        Triple(1920, 1080, 1.25f), Triple(2560, 1440, 1.5f), Triple(3840, 2160, 2f),
    )

    /** Compose's sizes at [density]: every dp size and gap rounded to whole pixels on its own. */
    private class ComposeLayout(private val density: Float) {
        private fun px(dp: Float) = (dp * density).roundToInt()

        val categoryTop = px(FloydSidebarLayout.HEADER_HEIGHT) + px(FloydSidebarLayout.SECTION_GAP)
        val viewport = px(FloydSidebarLayout.CATEGORY_VIEWPORT_HEIGHT)

        /** Top and bottom of each category row inside the scrolling list, as Arrangement.spacedBy places them. */
        fun rows(count: Int): List<IntRange> {
            var top = 0
            return List(count) {
                val row = top until top + px(FloydSidebarLayout.ROW_HEIGHT)
                top = row.last + 1 + px(FloydSidebarLayout.ROW_GAP)
                row
            }
        }
    }

    @Test
    fun `at 1280x720 and density 1 the revealed Agent row is drawn whole under its highlight`() {
        val density = FloydSidebarLayout.shellScale(1280, 720, 1f)
        val px = FloydSidebarLayout.Pixels(density)
        val compose = ComposeLayout(density)
        val agent = categories.indexOf("Agent")
        val row = compose.rows(categoryCount)[agent]

        val scroll = px.revealScroll(agent, 0, categoryCount)

        // Scrolling by the dp pitch stopped at 65px, 3px short, with the highlight 3px above the row.
        assertEquals(68, scroll)
        assertEquals(0, (row.last + 1 - scroll - compose.viewport).coerceAtLeast(0), "px of Agent clipped below the list")
        assertEquals(0, px.categoryHighlightTop(agent, scroll) - (compose.categoryTop + row.first - scroll), "highlight offset from the row")
    }

    @Test
    fun `every category reveals whole under its highlight at every window size and density`() {
        for ((width, height, baseDensity) in screens) {
            val density = baseDensity * FloydSidebarLayout.shellScale(width, height, baseDensity)
            val px = FloydSidebarLayout.Pixels(density)
            val compose = ComposeLayout(density)
            val rows = compose.rows(categoryCount)
            val label = "${width}x$height at $baseDensity"
            assertEquals(rows.last().last + 1 - compose.viewport, px.maxScroll(categoryCount), "$label max scroll")
            var scroll = 0
            for (index in rows.indices + rows.indices.reversed()) {
                scroll = px.revealScroll(index, scroll, categoryCount)
                val rowTop = rows[index].first - scroll
                val rowBottom = rows[index].last + 1 - scroll

                assertTrue(scroll in 0..px.maxScroll(categoryCount), "$label row $index scroll $scroll")
                assertTrue(rowTop >= 0 && rowBottom <= compose.viewport, "$label row $index drawn at $rowTop..$rowBottom of ${compose.viewport}")
                assertEquals(compose.categoryTop + rowTop, px.categoryHighlightTop(index, scroll), "$label row $index highlight")
            }
        }
    }

    @Test
    fun `ten categories scroll while a short list stays put`() {
        val px = FloydSidebarLayout.Pixels(1f)

        assertEquals(10, categoryCount)
        assertTrue(px.maxScroll(categoryCount) > 0)
        assertEquals(px.viewport, px.listHeight(categoryCount) - px.maxScroll(categoryCount))
        assertEquals(0, px.maxScroll(6))
    }

    @Test
    fun `a visible row is not scrolled when it is selected`() {
        val px = FloydSidebarLayout.Pixels(1f)
        val scroll = px.maxScroll(categoryCount)

        assertEquals(scroll, px.revealScroll(categoryCount - 2, scroll, categoryCount))
    }

    @Test
    fun `the category highlight stays inside the list and the Theme Editor highlight reaches the footer`() {
        for ((width, height, baseDensity) in screens) {
            val px = FloydSidebarLayout.Pixels(baseDensity * FloydSidebarLayout.shellScale(width, height, baseDensity))
            val list = px.highlightBand(themeEditorOpen = false)
            val withEditor = px.highlightBand(themeEditorOpen = true)
            val themeEditor = px.themeEditorTop..(px.themeEditorTop + px.row)

            assertEquals(px.categoryTop, list.first)
            assertEquals(px.categoryTop + px.viewport, list.last)
            assertTrue(themeEditor.first > list.last, "${width}x$height Theme Editor overlaps the list")
            assertTrue(themeEditor.first >= withEditor.first && themeEditor.last <= withEditor.last, "${width}x$height Theme Editor outside its band")
        }
    }
}

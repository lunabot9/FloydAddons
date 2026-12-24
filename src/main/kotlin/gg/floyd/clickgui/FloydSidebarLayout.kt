package gg.floyd.clickgui

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Geometry of the settings screen's sidebar, measured from the top of its padded content.
 *
 * The wordmark header and the Edit HUD / Theme Editor footer always keep their space. The category
 * list between them gets the height that is left and scrolls when the categories need more: ten
 * categories do in the [SHELL_HEIGHT] shell, which previously pushed the footer out of the sidebar.
 *
 * Sizes are declared in dp, but Compose rounds each size and gap to whole pixels on its own, so a
 * position is a sum of rounded parts, not a rounded sum. [Pixels] adds them up the same way for the
 * auto-reveal scroll and the selection highlight, which then land on the drawn rows to the pixel.
 */
internal object FloydSidebarLayout {
    const val SHELL_WIDTH = 1391f
    const val SHELL_HEIGHT = 700f
    const val VERTICAL_PADDING = 28f
    const val HEADER_HEIGHT = 72f
    const val SECTION_GAP = 16f
    const val ROW_HEIGHT = 42f
    const val ROW_GAP = 8f
    const val FOOTER_DIVIDER = 1f
    const val FOOTER_GAP = 8f
    const val FOOTER_HEIGHT = 122f

    const val CONTENT_HEIGHT = SHELL_HEIGHT - 2 * VERTICAL_PADDING
    const val CATEGORY_VIEWPORT_HEIGHT = CONTENT_HEIGHT - HEADER_HEIGHT - FOOTER_HEIGHT - 2 * SECTION_GAP

    /** How far the shell is scaled to fit a [windowWidth] x [windowHeight] pixel window at [density]. */
    fun shellScale(windowWidth: Int, windowHeight: Int, density: Float): Float =
        minOf(windowWidth * .95f / (SHELL_WIDTH * density), windowHeight * .95f / (SHELL_HEIGHT * density), 1.0714286f)
            .coerceAtLeast(.25f)

    /** The sidebar in whole pixels at [density], each dp size rounded the way Compose's `Dp.roundToPx` does. */
    class Pixels(density: Float) {
        private val px = { dp: Float -> (dp * density).roundToInt() }

        val row = px(ROW_HEIGHT)
        val pitch = row + px(ROW_GAP)
        val viewport = px(CATEGORY_VIEWPORT_HEIGHT)
        val categoryTop = px(HEADER_HEIGHT) + px(SECTION_GAP)
        val themeEditorTop = categoryTop + viewport + px(SECTION_GAP) + px(FOOTER_DIVIDER) + px(FOOTER_GAP) + row + px(FOOTER_GAP)
        val contentHeight = px(SHELL_HEIGHT) - 2 * px(VERTICAL_PADDING)

        /** Height of [categoryCount] rows with the gaps between them. */
        fun listHeight(categoryCount: Int): Int =
            if (categoryCount <= 0) 0 else categoryCount * pitch - (pitch - row)

        fun maxScroll(categoryCount: Int): Int = max(0, listHeight(categoryCount) - viewport)

        /** The scroll offset nearest to [scroll] that shows row [index] whole. */
        fun revealScroll(index: Int, scroll: Int, categoryCount: Int): Int {
            val top = index * pitch
            val bottom = top + row
            val wanted = when {
                top < scroll -> top
                bottom > scroll + viewport -> bottom - viewport
                else -> scroll
            }
            return wanted.coerceIn(0, maxScroll(categoryCount))
        }

        /** Top of the selection highlight on category row [index] with the list scrolled by [scroll]. */
        fun categoryHighlightTop(index: Int, scroll: Int): Int = categoryTop + index * pitch - scroll

        /**
         * Band the selection highlight is drawn in: the category list, so a row scrolled out of it loses
         * its highlight, extended down to the footer while the Theme Editor is selected.
         */
        fun highlightBand(themeEditorOpen: Boolean): IntRange =
            categoryTop..(if (themeEditorOpen) contentHeight else categoryTop + viewport)
    }
}

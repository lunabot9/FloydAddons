package gg.floyd.clickgui

/**
 * Repairs a saved panel layout one panel at a time, for the panel Click GUI and the legacy module
 * browser. [keep] accepts a saved panel whose reachable part lies inside the viewport and whose header
 * does not collide with the header of a panel accepted before it. [place] puts every other panel at
 * its preferred spot pulled back inside the viewport, or, when that collides, at the first free spot
 * in reading order; it reports null when no header-clear spot is left, and the caller repacks.
 *
 * A panel's reachable part ("reach") is its header, plus whatever an expanded panel must keep on
 * screen to show its rows. Bodies may run past the bottom edge (panels scroll their content) and may
 * cover each other, as they do when a user expands a panel; only headers must stay inside and apart,
 * so every panel can always be dragged, collapsed and scrolled.
 */
internal class PanelArrangement(
    private val viewportWidth: Float,
    private val viewportHeight: Float,
    private val headerHeight: Float,
    private val left: Float,
    private val top: Float,
    private val gap: Float,
) {
    private class Box(val x: Float, val y: Float, val width: Float, val height: Float) {
        val right: Float get() = x + width
        val bottom: Float get() = y + height
        fun overlaps(other: Box): Boolean = x < other.right && other.x < right && y < other.bottom && other.y < bottom
    }

    private val occupied = mutableListOf<Box>()

    fun inside(x: Float, y: Float, width: Float, reach: Float = headerHeight): Boolean =
        x >= 0f && y >= 0f && x + width <= viewportWidth && y + reach <= viewportHeight

    /** Accepts a saved panel as it is when its [reach] is inside and its header is clear of every accepted header. */
    fun keep(x: Float, y: Float, width: Float, height: Float, reach: Float = headerHeight): Boolean {
        val header = Box(x, y, width, headerHeight)
        if (!inside(x, y, width, reach) || occupied.any { it.header().overlaps(header) }) return false
        occupied += Box(x, y, width, height)
        return true
    }

    /** Places a panel as close to its preferred spot as the free space allows and returns its top-left, or null when no spot keeps its header clear of the other headers. */
    fun place(preferredX: Float, preferredY: Float, width: Float, height: Float, reach: Float = headerHeight): Pair<Float, Float>? {
        val x = preferredX.coerceIn(0f, (viewportWidth - width).coerceAtLeast(0f))
        val y = preferredY.coerceIn(0f, (viewportHeight - reach).coerceAtLeast(0f))
        // Prefer room for the whole panel; failing that, its reach clear of every body; failing that, a
        // header clear of every other header. Failing even that the panel is not placed: the caller repacks.
        val spot = freeSpot(x, y, width, height, reach) { it }
            ?: freeSpot(x, y, width, reach, reach) { it }
            ?: freeSpot(x, y, width, headerHeight, reach) { it.header() }
            ?: return null
        occupied += Box(spot.first, spot.second, width, height)
        return spot
    }

    private fun Box.header(): Box = Box(x, y, width, headerHeight)

    /**
     * A spot where a [width] x [height] box is inside the viewport and clear of every occupied box as
     * [against] sees it, or null when there is none. Spaced spots come first: the margins, the panel
     * columns and the gap past each obstacle. Then any spot at all: a free box slides left and up until
     * it meets the viewport's edge, a margin, or an obstacle's right or bottom edge, so those
     * coordinates cover every free spot there is.
     */
    private fun freeSpot(preferredX: Float, preferredY: Float, width: Float, height: Float, reach: Float, against: (Box) -> Box): Pair<Float, Float>? {
        if (isFree(preferredX, preferredY, width, height, reach, against)) return preferredX to preferredY
        val obstacles = occupied.map(against)
        val spacedXs = buildList {
            add(left)
            add(preferredX)
            var column = left
            while (column + width <= viewportWidth) {
                add(column)
                column += width + gap
            }
            obstacles.forEach { add(it.right + gap) }
        }
        val spacedYs = buildList {
            add(top)
            add(preferredY)
            occupied.forEach {
                add(it.y)
                add(it.y + headerHeight + gap)
            }
            obstacles.forEach { add(it.bottom + gap) }
        }
        return firstFree(spacedXs, spacedYs, width, height, reach, against)
            ?: firstFree(listOf(0f, left) + obstacles.map { it.right }, listOf(0f, top) + obstacles.map { it.bottom }, width, height, reach, against)
    }

    /** The first free spot among [xs] x [ys] in reading order, rows above the [top] margin last. */
    private fun firstFree(xs: List<Float>, ys: List<Float>, width: Float, height: Float, reach: Float, against: (Box) -> Box): Pair<Float, Float>? {
        val columns = xs.filter { it >= 0f && it + width <= viewportWidth }.distinct().sorted()
        val rows = ys.filter { it >= 0f && it + reach <= viewportHeight }.distinct().sortedWith(compareBy({ it < top }, { it }))
        for (y in rows) for (x in columns) if (isFree(x, y, width, height, reach, against)) return x to y
        return null
    }

    private fun isFree(x: Float, y: Float, width: Float, height: Float, reach: Float, against: (Box) -> Box): Boolean {
        val box = Box(x, y, width, height)
        return inside(x, y, width, reach) && occupied.none { against(it).overlaps(box) }
    }
}

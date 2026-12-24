package gg.floyd.clickgui

import kotlin.math.max
import kotlin.math.min

/**
 * Where the legacy module browser's category panels go. Kept apart from [LegacyFloydClickGUI] so the
 * layout can be checked without a running client.
 */
internal object LegacyModuleBrowserLayout {
    const val HEADER_HEIGHT = 24
    const val ROW_HEIGHT = 20
    const val TOP = 30
    const val MARGIN = 10
    const val MAX_CONTENT_HEIGHT = 240

    /** A category panel's [width] and the height of all its rows ([contentHeight]). */
    data class PanelSize(val width: Int, val contentHeight: Int)

    data class Placement(val x: Int, val y: Int, val collapsed: Boolean)

    /**
     * Rows shown under a panel's header: capped at [MAX_CONTENT_HEIGHT] and cut at the viewport's
     * bottom edge, so scrolling inside the panel reaches every row of any panel whose header is visible.
     */
    fun visibleContentHeight(contentHeight: Int, y: Int, viewportHeight: Int): Int =
        min(min(contentHeight, MAX_CONTENT_HEIGHT), max(0, viewportHeight - y - HEADER_HEIGHT))

    /** The height a panel draws at: its header, plus the rows [visibleContentHeight] shows while it is expanded. */
    fun drawnHeight(placement: Placement, contentHeight: Int, viewportHeight: Int): Int =
        HEADER_HEIGHT + if (placement.collapsed) 0 else visibleContentHeight(contentHeight, placement.y, viewportHeight)

    /**
     * How much of a panel must stay inside the viewport: its header, plus one whole row while it is
     * expanded, so scrolling the panel can bring every row into view.
     */
    private fun reach(size: PanelSize, collapsed: Boolean): Int =
        HEADER_HEIGHT + if (collapsed) 0 else min(size.contentHeight, ROW_HEIGHT)

    /**
     * The panel a click or wheel event at ([x], [y]) belongs to. Panels draw in [panels] order, each
     * over the ones before it, so the panel on top is the last one whose drawn area holds the point.
     */
    fun <K> panelAt(panels: Map<K, Placement>, sizes: Map<K, PanelSize>, viewportHeight: Int, x: Double, y: Double): K? =
        panels.keys.lastOrNull { key ->
            val placement = panels.getValue(key)
            val size = sizes.getValue(key)
            x >= placement.x && x <= placement.x + size.width &&
                y >= placement.y && y <= placement.y + drawnHeight(placement, size.contentHeight, viewportHeight)
        }

    /**
     * The one coordinate a click is resolved at: the first of [points] that lands on a panel's drawn
     * area or satisfies [onChrome], else the first point. Picking it before looking at headers or rows
     * means every later hit test runs on the topmost panel at that coordinate, never on a covered
     * panel that another candidate coordinate happens to reach.
     */
    fun <K> clickPoint(
        points: List<Pair<Double, Double>>,
        panels: Map<K, Placement>,
        sizes: Map<K, PanelSize>,
        viewportHeight: Int,
        onChrome: (Pair<Double, Double>) -> Boolean = { false },
    ): Pair<Double, Double> =
        points.firstOrNull { onChrome(it) || panelAt(panels, sizes, viewportHeight, it.first, it.second) != null } ?: points.first()

    /**
     * [layout] with panel [name] collapsed or expanded. Expanding refits the layout like [repair]
     * does, so the panel keeps a row on screen at once instead of waiting for the viewport to change.
     */
    fun toggleCollapsed(
        layout: Map<String, Placement>,
        name: String,
        sizes: Map<String, PanelSize>,
        viewportWidth: Int,
        viewportHeight: Int,
    ): Map<String, Placement> {
        val toggled = layout + (name to layout.getValue(name).let { it.copy(collapsed = !it.collapsed) })
        return if (toggled.getValue(name).collapsed) toggled else repair(toggled, sizes, viewportWidth, viewportHeight)
    }

    /**
     * Panels flow left to right in [sizes] order and wrap into rows. They open expanded while every
     * panel shows its header and a row inside the viewport's height; otherwise they start collapsed, in
     * rows packed closer when even header-only rows would not fit (854x480 at GUI scale 2 leaves 427x240).
     */
    fun defaults(sizes: Map<String, PanelSize>, viewportWidth: Int, viewportHeight: Int): Map<String, Placement> {
        val expanded = flow(sizes, viewportWidth, collapsed = false)
        if (expanded.all { (name, placement) -> placement.y + reach(sizes.getValue(name), collapsed = false) <= viewportHeight }) return expanded
        val collapsed = flow(sizes, viewportWidth, collapsed = true)
        val rows = collapsed.values.map { it.y }.distinct()
        if (rows.size < 2 || rows.last() + HEADER_HEIGHT <= viewportHeight) return collapsed
        val pitch = max(0, (viewportHeight - HEADER_HEIGHT - TOP) / (rows.size - 1))
        return collapsed.mapValuesTo(linkedMapOf()) { (_, placement) -> placement.copy(y = TOP + rows.indexOf(placement.y) * pitch) }
    }

    /**
     * The placements the panel file [file] holds for the panels in [names]: it maps a panel's name, or
     * the upper-case form older builds wrote, to x, y and a collapsed flag (non-zero when collapsed).
     * Only panels the file holds are returned. One it lacks, a category added since it was written, is
     * left for [repair] to place around them: a spot made up for it could take a saved panel's place
     * and push that panel aside. Null when the file holds none, so the panels take the [defaults].
     */
    fun saved(file: Map<String, List<Int>>, names: Iterable<String>): Map<String, Placement>? {
        val saved = linkedMapOf<String, Placement>()
        for (name in names) {
            val raw = (file[name] ?: file[name.uppercase()])?.takeIf { it.size >= 3 } ?: continue
            saved[name] = Placement(raw[0], raw[1], raw[2] != 0)
        }
        return saved.takeIf { it.isNotEmpty() }
    }

    /**
     * The layout for a viewport: [defaults] while the user has never arranged the panels ([saved] is
     * null), so they follow every resize; otherwise the user's [saved] layout, [repair]ed to fit.
     */
    fun fit(saved: Map<String, Placement>?, sizes: Map<String, PanelSize>, viewportWidth: Int, viewportHeight: Int): Map<String, Placement> =
        if (saved == null) defaults(sizes, viewportWidth, viewportHeight) else repair(saved, sizes, viewportWidth, viewportHeight)

    /**
     * Fits [saved] panels into the viewport one at a time: a panel keeps its position and collapse
     * state while its header (and, expanded, a row) is inside and its header is clear of the other
     * headers. Missing, unreachable and colliding panels move to their default spot pulled inside the
     * viewport, or the first free one. When some panel has no header-clear spot left, every panel is
     * repacked into the [defaults] grid instead of letting headers overlap.
     */
    fun repair(
        saved: Map<String, Placement>,
        sizes: Map<String, PanelSize>,
        viewportWidth: Int,
        viewportHeight: Int,
    ): Map<String, Placement> {
        val defaults = defaults(sizes, viewportWidth, viewportHeight)
        val arrangement = PanelArrangement(
            viewportWidth.toFloat(), viewportHeight.toFloat(), HEADER_HEIGHT.toFloat(),
            MARGIN.toFloat(), TOP.toFloat(), MARGIN.toFloat(),
        )
        fun height(size: PanelSize, collapsed: Boolean): Float =
            (HEADER_HEIGHT + if (collapsed) 0 else min(size.contentHeight, MAX_CONTENT_HEIGHT)).toFloat()

        val kept = sizes.filter { (name, size) ->
            val placement = saved[name] ?: return@filter false
            arrangement.keep(
                placement.x.toFloat(), placement.y.toFloat(), size.width.toFloat(),
                height(size, placement.collapsed), reach(size, placement.collapsed).toFloat(),
            )
        }.keys
        return sizes.mapValuesTo(linkedMapOf()) { (name, size) ->
            if (name in kept) return@mapValuesTo saved.getValue(name)
            val preferred = saved[name] ?: defaults.getValue(name)
            val (x, y) = arrangement.place(
                preferred.x.toFloat(), preferred.y.toFloat(), size.width.toFloat(),
                height(size, preferred.collapsed), reach(size, preferred.collapsed).toFloat(),
            ) ?: return repack(saved, sizes, defaults, viewportHeight)
            Placement(x.toInt(), y.toInt(), preferred.collapsed)
        }
    }

    /** The [defaults] grid, with the panels [saved] expanded kept open wherever a row of them still fits. */
    private fun repack(
        saved: Map<String, Placement>,
        sizes: Map<String, PanelSize>,
        defaults: Map<String, Placement>,
        viewportHeight: Int,
    ): Map<String, Placement> =
        defaults.mapValuesTo(linkedMapOf()) { (name, placement) ->
            val keepsOpen = saved[name]?.collapsed == false && placement.y + reach(sizes.getValue(name), collapsed = false) <= viewportHeight
            if (keepsOpen) placement.copy(collapsed = false) else placement
        }

    private fun flow(sizes: Map<String, PanelSize>, viewportWidth: Int, collapsed: Boolean): Map<String, Placement> {
        var x = MARGIN
        var y = TOP
        var rowHeight = 0
        val placements = linkedMapOf<String, Placement>()
        for ((name, size) in sizes) {
            if (x > MARGIN && x + size.width > viewportWidth - MARGIN) {
                x = MARGIN
                y += rowHeight + MARGIN
                rowHeight = 0
            }
            placements[name] = Placement(x.coerceIn(0, max(0, viewportWidth - size.width)), y, collapsed)
            rowHeight = max(rowHeight, HEADER_HEIGHT + if (collapsed) 0 else min(size.contentHeight, MAX_CONTENT_HEIGHT))
            x += size.width + MARGIN
        }
        return placements
    }
}

package gg.floyd.clickgui

import gg.floyd.clickgui.LegacyModuleBrowserLayout.PanelSize
import gg.floyd.clickgui.LegacyModuleBrowserLayout.Placement
import gg.floyd.features.Category
import gg.floyd.features.ModuleCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegacyModuleBrowserLayoutTest {
    /** One panel per active category, about as wide as the browser draws them, 20px per listed module. */
    private val sizes: Map<String, PanelSize> = Category.active(ModuleCatalog.modules).associateTo(linkedMapOf()) { category ->
        val modules = ModuleCatalog.modules.filter { it.category === category && it.visibleInGui }
        category.name to PanelSize(width = 100 + 4 * (modules.maxOf { it.name.length } - 10).coerceAtLeast(0), contentHeight = modules.size * 20)
    }

    /** The same panels at about the widths the browser measures with Minecraft's stock font. */
    private val stockSizes: Map<String, PanelSize> = sizes.mapValuesTo(linkedMapOf()) { (name, size) ->
        val width = mapOf(
            "Render" to 145, "HUD" to 135, "Theme" to 116, "Hiders" to 156, "Cosmetic" to 118,
            "Camera" to 100, "PvP" to 116, "QoL" to 116, "Misc" to 146, "Agent" to 100,
        ).getValue(name)
        size.copy(width = width)
    }

    @Test
    fun `an 854x480 window at GUI scale 2 shows every panel header`() {
        val layout = LegacyModuleBrowserLayout.defaults(sizes, 427, 240)

        assertEquals(sizes.keys, layout.keys)
        assertHeadersReachable(layout, 427, 240)
        assertHeadersApart(layout)
    }

    @Test
    fun `a large window opens every panel expanded without overlap`() {
        val layout = LegacyModuleBrowserLayout.defaults(sizes, 1920, 1080)

        assertFalse(layout.values.any { it.collapsed })
        assertHeadersReachable(layout, 1920, 1080)
        val names = layout.keys.toList()
        for (i in names.indices) for (j in i + 1 until names.size) {
            val a = layout.getValue(names[i])
            val b = layout.getValue(names[j])
            val separatedX = a.x + sizes.getValue(names[i]).width <= b.x || b.x + sizes.getValue(names[j]).width <= a.x
            val separatedY = a.y + bodyHeight(names[i]) <= b.y || b.y + bodyHeight(names[j]) <= a.y
            assertTrue(separatedX || separatedY, "${names[i]} overlaps ${names[j]}")
        }
    }

    @Test
    fun `a saved layout missing one panel keeps every other panel`() {
        val arranged = userArrangement()
        val saved = arranged.filterKeys { it != "Agent" }

        val repaired = LegacyModuleBrowserLayout.repair(saved, sizes, 1920, 1080)

        assertEquals(saved, repaired.filterKeys { it != "Agent" })
        assertHeadersReachable(repaired, 1920, 1080)
        assertHeadersApart(repaired)
    }

    /**
     * A panel file from before HUD, Theme, PvP and Agent existed, with Hiders dragged to the top-left
     * corner: the new panels go around the saved ones instead of taking Hiders' spot.
     */
    @Test
    fun `a panel file written before a category existed keeps every panel it holds`() {
        val file = mapOf(
            "Hiders" to listOf(6, 30, 0),
            "Render" to listOf(300, 30, 0),
            "Cosmetic" to listOf(600, 30, 1),
            "Camera" to listOf(900, 30, 0),
            // Older builds wrote upper-case names.
            "QOL" to listOf(1200, 30, 0),
            "Misc" to listOf(1500, 30, 0),
            // A category since removed.
            "Player" to listOf(6, 400, 0),
        )

        val layout = LegacyModuleBrowserLayout.fit(LegacyModuleBrowserLayout.saved(file, sizes.keys), sizes, 1920, 1080)

        val restored = mapOf(
            "Render" to Placement(300, 30, collapsed = false),
            "Hiders" to Placement(6, 30, collapsed = false),
            "Cosmetic" to Placement(600, 30, collapsed = true),
            "Camera" to Placement(900, 30, collapsed = false),
            "QoL" to Placement(1200, 30, collapsed = false),
            "Misc" to Placement(1500, 30, collapsed = false),
        )
        assertEquals(restored, layout.filterKeys { it in restored })
        assertHeadersReachable(layout, 1920, 1080)
        assertHeadersApart(layout)
    }

    @Test
    fun `a panel saved below a short window comes back on its own`() {
        val saved = LegacyModuleBrowserLayout.defaults(sizes, 427, 240).toMutableMap()
        saved["Agent"] = saved.getValue("Agent").copy(y = 304)

        val repaired = LegacyModuleBrowserLayout.repair(saved, sizes, 427, 240)

        assertEquals(saved.filterKeys { it != "Agent" }, repaired.filterKeys { it != "Agent" })
        assertHeadersReachable(repaired, 427, 240)
        assertHeadersApart(repaired)
    }

    @Test
    fun `untouched panels follow the window when it is resized`() {
        for ((width, height) in listOf(1920 to 1080, 427 to 240, 854 to 480, 1920 to 1080)) {
            val layout = LegacyModuleBrowserLayout.fit(null, sizes, width, height)

            assertEquals(LegacyModuleBrowserLayout.defaults(sizes, width, height), layout, "${width}x$height")
            assertHeadersReachable(layout, width, height)
        }
    }

    @Test
    fun `an arranged layout shrinks into a small window and is kept in a large one`() {
        val arranged = userArrangement()

        val small = LegacyModuleBrowserLayout.fit(arranged, sizes, 427, 240)
        assertHeadersReachable(small, 427, 240)
        assertHeadersApart(small)

        assertEquals(arranged, LegacyModuleBrowserLayout.fit(arranged, sizes, 1920, 1080))
    }

    @Test
    fun `panel rows stop at the window's bottom edge so scrolling reaches every row`() {
        assertEquals(100, LegacyModuleBrowserLayout.visibleContentHeight(100, 30, 1080))
        assertEquals(LegacyModuleBrowserLayout.MAX_CONTENT_HEIGHT, LegacyModuleBrowserLayout.visibleContentHeight(500, 30, 1080))
        assertEquals(240 - 150 - LegacyModuleBrowserLayout.HEADER_HEIGHT, LegacyModuleBrowserLayout.visibleContentHeight(280, 150, 240))
        assertEquals(0, LegacyModuleBrowserLayout.visibleContentHeight(280, 230, 240))
    }

    @Test
    fun `an expanded panel repaired up from below an 854x480 window keeps a row on screen`() {
        val saved = LegacyModuleBrowserLayout.defaults(sizes, 427, 240).toMutableMap()
        saved["Hiders"] = Placement(10, 460, collapsed = false)

        val repaired = LegacyModuleBrowserLayout.repair(saved, sizes, 427, 240)

        val hiders = repaired.getValue("Hiders")
        assertFalse(hiders.collapsed)
        val rows = LegacyModuleBrowserLayout.visibleContentHeight(sizes.getValue("Hiders").contentHeight, hiders.y, 240)
        assertTrue(rows >= LegacyModuleBrowserLayout.ROW_HEIGHT, "Hiders at y=${hiders.y} shows ${rows}px of rows")
        assertEquals(saved.filterKeys { it != "Hiders" }, repaired.filterKeys { it != "Hiders" })
        assertHeadersReachable(repaired, 427, 240)
        assertHeadersApart(repaired)
    }

    @Test
    fun `collapsed panels saved across an 854x480 window are repaired without a collision`() {
        val saved = sizes.keys.zip(
            listOf(125 to 115, 115 to 210, 155 to 30, 10 to 460, 300 to 210, 195 to 75, 95 to 165, 0 to 120, 260 to 155, 65 to 80),
        ).associateTo(linkedMapOf()) { (name, spot) -> name to Placement(spot.first, spot.second, collapsed = true) }

        // Stock-font widths leave Hiders a single free spot on the top row, beside Theme.
        for (panelSizes in listOf(sizes, stockSizes)) {
            val repaired = LegacyModuleBrowserLayout.repair(saved, panelSizes, 427, 240)

            assertEquals(saved.filterKeys { it != "Hiders" }, repaired.filterKeys { it != "Hiders" })
            assertHeadersReachable(repaired, 427, 240, panelSizes)
            assertHeadersApart(repaired, panelSizes)
        }
    }

    @Test
    fun `an expanded panel saved off-screen among compact collapsed headers repacks without overlapping headers`() {
        // A compact 427x240 layout in which the stock-width Hiders panel has no header-clear slot left.
        val saved = linkedMapOf(
            "Render" to Placement(141, 20, collapsed = true),
            "HUD" to Placement(146, 65, collapsed = true),
            "Cosmetic" to Placement(100, 110, collapsed = true),
            "PvP" to Placement(264, 110, collapsed = true),
            "Misc" to Placement(140, 155, collapsed = true),
            "Theme" to Placement(80, 200, collapsed = true),
            "Camera" to Placement(245, 200, collapsed = true),
            "Hiders" to Placement(140, 460, collapsed = false),
        )

        val repaired = LegacyModuleBrowserLayout.repair(saved, stockSizes, 427, 240)

        assertHeadersReachable(repaired, 427, 240, stockSizes)
        assertHeadersApart(repaired, stockSizes)
        val hiders = repaired.getValue("Hiders")
        assertFalse(hiders.collapsed)
        val rows = LegacyModuleBrowserLayout.visibleContentHeight(stockSizes.getValue("Hiders").contentHeight, hiders.y, 240)
        assertTrue(rows >= LegacyModuleBrowserLayout.ROW_HEIGHT, "Hiders at y=${hiders.y} shows ${rows}px of rows")
    }

    @Test
    fun `expanding a collapsed panel at the bottom edge refits it to show a row at once`() {
        val others = stockSizes.keys.filter { it != "Agent" }
        val layout = LinkedHashMap<String, Placement>()
        others.forEachIndexed { index, name -> layout[name] = Placement(10 + (index % 2) * 160, 30 + (index / 2) * 40, collapsed = true) }
        layout["Agent"] = Placement(317, 216, collapsed = true)
        assertHeadersApart(layout, stockSizes)

        val expanded = LegacyModuleBrowserLayout.toggleCollapsed(layout, "Agent", stockSizes, 427, 240)

        val agent = expanded.getValue("Agent")
        assertFalse(agent.collapsed)
        val rows = LegacyModuleBrowserLayout.visibleContentHeight(stockSizes.getValue("Agent").contentHeight, agent.y, 240)
        assertTrue(rows >= LegacyModuleBrowserLayout.ROW_HEIGHT, "Agent at y=${agent.y} shows ${rows}px of rows")
        assertEquals(layout.filterKeys { it != "Agent" }, expanded.filterKeys { it != "Agent" })
        assertHeadersReachable(expanded, 427, 240, stockSizes)
        assertHeadersApart(expanded, stockSizes)
        // Collapsing it again leaves the layout alone.
        assertEquals(expanded.getValue("Agent").copy(collapsed = true), LegacyModuleBrowserLayout.toggleCollapsed(expanded, "Agent", stockSizes, 427, 240).getValue("Agent"))
    }

    @Test
    fun `at GUI scale 2 a click resolves at the coordinate on the topmost panel, not at one reaching a covered header`() {
        val panels = linkedMapOf("Render" to Placement(10, 45, collapsed = false), "HUD" to Placement(20, 80, collapsed = false))
        val hudHit = 80.0 to 120.0
        val renderHeaderHit = 40.0 to 60.0

        assertEquals("HUD", LegacyModuleBrowserLayout.panelAt(panels, stockSizes, 240, hudHit.first, hudHit.second))
        assertEquals("Render", LegacyModuleBrowserLayout.panelAt(panels, stockSizes, 240, renderHeaderHit.first, renderHeaderHit.second))

        val point = LegacyModuleBrowserLayout.clickPoint(listOf(hudHit, renderHeaderHit), panels, stockSizes, 240)

        assertEquals(hudHit, point)
        // The click is a row of HUD, below its header: no header is under the resolved coordinate.
        assertTrue(point.second > panels.getValue("HUD").y + LegacyModuleBrowserLayout.HEADER_HEIGHT)
        // A candidate on no panel never wins over one that is on a panel.
        assertEquals(hudHit, LegacyModuleBrowserLayout.clickPoint(listOf(420.0 to 2.0, hudHit), panels, stockSizes, 240))
        assertEquals(420.0 to 2.0, LegacyModuleBrowserLayout.clickPoint(listOf(420.0 to 2.0, 425.0 to 3.0), panels, stockSizes, 240))
    }

    @Test
    fun `a click where two panels overlap goes to the panel drawn on top`() {
        // Panels draw in category order, so HUD covers the expanded Render panel where they overlap.
        val panels = linkedMapOf("Render" to Placement(10, 30, collapsed = false), "HUD" to Placement(10, 80, collapsed = false))

        assertEquals("HUD", LegacyModuleBrowserLayout.panelAt(panels, sizes, 1080, 20.0, 115.0))
        assertEquals("Render", LegacyModuleBrowserLayout.panelAt(panels, sizes, 1080, 20.0, 40.0))
        assertEquals(null, LegacyModuleBrowserLayout.panelAt(panels, sizes, 1080, 500.0, 115.0))
        // A collapsed HUD panel is only its header: below it the click reaches Render's rows again.
        val collapsedHud = panels + ("HUD" to Placement(10, 80, collapsed = true))
        assertEquals("Render", LegacyModuleBrowserLayout.panelAt(collapsedHud, sizes, 1080, 20.0, 115.0))
    }

    /** Panels the user spread over two rows of a 1920x1080 window. */
    private fun userArrangement(): Map<String, Placement> =
        sizes.keys.withIndex().associateTo(linkedMapOf()) { (index, name) ->
            name to Placement(x = 60 + (index % 5) * 330, y = if (index < 5) 60 else 560, collapsed = index == 3)
        }

    private fun bodyHeight(name: String): Int =
        LegacyModuleBrowserLayout.HEADER_HEIGHT + minOf(sizes.getValue(name).contentHeight, LegacyModuleBrowserLayout.MAX_CONTENT_HEIGHT)

    private fun assertHeadersReachable(layout: Map<String, Placement>, width: Int, height: Int, panelSizes: Map<String, PanelSize> = sizes) {
        assertEquals(panelSizes.keys, layout.keys)
        for ((name, placement) in layout) {
            val panelWidth = panelSizes.getValue(name).width
            assertTrue(placement.x >= 0 && placement.x + panelWidth <= width, "$name x=${placement.x} outside width $width")
            assertTrue(
                placement.y >= 0 && placement.y + LegacyModuleBrowserLayout.HEADER_HEIGHT <= height,
                "$name y=${placement.y} outside height $height",
            )
        }
    }

    private fun assertHeadersApart(layout: Map<String, Placement>, panelSizes: Map<String, PanelSize> = sizes) {
        val names = layout.keys.toList()
        for (i in names.indices) for (j in i + 1 until names.size) {
            val a = layout.getValue(names[i])
            val b = layout.getValue(names[j])
            val separatedX = a.x + panelSizes.getValue(names[i]).width <= b.x || b.x + panelSizes.getValue(names[j]).width <= a.x
            val separatedY = a.y + LegacyModuleBrowserLayout.HEADER_HEIGHT <= b.y || b.y + LegacyModuleBrowserLayout.HEADER_HEIGHT <= a.y
            assertTrue(separatedX || separatedY, "${names[i]} header at $a overlaps ${names[j]} header at $b")
        }
    }
}

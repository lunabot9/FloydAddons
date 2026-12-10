package gg.floyd.features.impl.render

import gg.floyd.clickgui.Panel
import gg.floyd.features.Category
import gg.floyd.features.ModuleCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClickGUIPanelLayoutTest {
    /** The active categories in display order with how many modules each panel lists. */
    private val counts: Map<Category, Int> = Category.active(ModuleCatalog.modules).associateWithTo(linkedMapOf()) { category ->
        ModuleCatalog.modules.count { it.category === category && it.visibleInGui }
    }

    private val names = counts.keys.map { it.name }

    /** Windows in GUI pixels, from 854x480 at GUI scale 2 up to 4K at GUI scale 1. */
    private val viewports = listOf(
        427f to 240f, 854f to 480f, 1100f to 619f, 1280f to 720f, 1536f to 864f,
        1708f to 961f, 1920f to 1080f, 2560f to 1440f, 3840f to 2160f,
    )

    @Test
    fun `every category gets a panel`() {
        assertEquals(10, counts.size)
        assertEquals(names, ClickGUIModule.defaultPanelLayout(counts, 1920f, 1080f).keys.toList())
    }

    @Test
    fun `default panels stay inside the window and never overlap at any size`() {
        for ((width, height) in viewports) {
            val layout = ClickGUIModule.defaultPanelLayout(counts, width, height)

            assertEquals(names.toSet(), layout.keys, "${width}x$height")
            assertHeadersReachable(layout, width, height)
            assertNoOverlap(layout, "${width}x$height")
        }
    }

    @Test
    fun `wide windows spread every panel across one row`() {
        val layout = ClickGUIModule.defaultPanelLayout(counts, 1920f, 1080f)

        assertEquals(1, layout.values.map { it.y }.distinct().size)
        assertTrue(layout.values.all { it.extended })
    }

    @Test
    fun `narrow windows wrap to extra rows instead of squeezing panels together`() {
        val layout = ClickGUIModule.defaultPanelLayout(counts, 854f, 480f)

        assertTrue(layout.values.map { it.y }.distinct().size > 1)
        assertTrue(layout.values.all { it.extended })
    }

    @Test
    fun `an 854x480 window at GUI scale 2 shows every panel header`() {
        val layout = ClickGUIModule.defaultPanelLayout(counts, 427f, 240f)

        assertHeadersReachable(layout, 427f, 240f)
        assertNoOverlap(layout, "427x240")
    }

    @Test
    fun `layout saved before the HUD Theme and PvP panels existed is rebuilt`() {
        val saved = linkedMapOf(
            "Render" to ClickGUIModule.PanelData(40f, 10f, true),
            "Hiders" to ClickGUIModule.PanelData(304f, 10f, true),
            "Cosmetic" to ClickGUIModule.PanelData(582f, 10f, true),
            "Camera" to ClickGUIModule.PanelData(866f, 10f, true),
            "Misc" to ClickGUIModule.PanelData(1130f, 10f, true),
            "QoL" to ClickGUIModule.PanelData(1394f, 10f, true),
            "Player" to ClickGUIModule.PanelData(8f, 332f, true),
        )
        val kept = saved.filterKeys { it != "Player" }.mapValues { it.value.copy() }

        ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

        assertNull(saved["Player"])
        assertEquals(names.toSet(), saved.keys)
        assertEquals(kept, saved.filterKeys { it in kept })
        assertHeadersReachable(saved, 1920f, 1080f)
        assertNoOverlap(saved, "1920x1080")
    }

    @Test
    fun `an arrangement the user dragged is kept across loads`() {
        val arranged = names.withIndex().associateTo(linkedMapOf()) { (index, name) ->
            name to ClickGUIModule.PanelData(x = 1700f - index * 150f, y = 60f, extended = index % 2 == 0)
        }
        val saved = copyOf(arranged)

        ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

        assertEquals(arranged, saved)
    }

    @Test
    fun `a five by two grid arranged on a 1920x1080 window is kept`() {
        val grid = fiveByTwoGrid()
        val saved = copyOf(grid)

        ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

        assertEquals(grid, saved)
    }

    @Test
    fun `a saved layout missing only the Agent panel keeps every other panel`() {
        val grid = fiveByTwoGrid()
        val saved = copyOf(grid)
        saved.remove("Agent")

        ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

        assertEquals(grid.filterKeys { it != "Agent" }, saved.filterKeys { it != "Agent" })
        assertHeadersReachable(saved, 1920f, 1080f)
        assertHeadersApart(saved)
    }

    @Test
    fun `a panel saved far above or below the window comes back on its own`() {
        for (strandedY in listOf(-999f, 99999f)) {
            val grid = fiveByTwoGrid()
            val saved = copyOf(grid)
            saved.getValue("Agent").y = strandedY

            ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

            assertEquals(grid.filterKeys { it != "Agent" }, saved.filterKeys { it != "Agent" }, "y=$strandedY")
            assertHeadersReachable(saved, 1920f, 1080f)
            assertHeadersApart(saved)
        }
    }

    @Test
    fun `a panel pushed outside the window moves back without moving the others`() {
        val arranged = names.withIndex().associateTo(linkedMapOf()) { (index, name) ->
            name to ClickGUIModule.PanelData(x = 1700f - index * 150f, y = 60f, extended = true)
        }
        val saved = copyOf(arranged)
        saved.getValue("PvP").x = 5000f

        ClickGUIModule.ensurePanelPositionsFit(saved, counts, 1920f, 1080f)

        assertEquals(arranged.filterKeys { it != "PvP" }, saved.filterKeys { it != "PvP" })
        assertHeadersReachable(saved, 1920f, 1080f)
        assertHeadersApart(saved)
    }

    @Test
    fun `a layout left as generated follows the window when it is resized`() {
        val panels = copyOf(ClickGUIModule.defaultPanelLayout(counts, 1920f, 1080f))

        for ((width, height) in listOf(427f to 240f, 1280f to 720f, 854f to 480f, 1920f to 1080f, 2560f to 1440f)) {
            ClickGUIModule.ensurePanelPositionsFit(panels, counts, width, height)

            assertEquals(ClickGUIModule.defaultPanelLayout(counts, width, height), panels, "${width}x$height")
        }
    }

    @Test
    fun `the collapsed grid a short window generated reopens expanded in a tall one`() {
        val panels = copyOf(ClickGUIModule.defaultPanelLayout(counts, 427f, 240f))
        assertFalse(panels.values.any { it.extended })

        ClickGUIModule.ensurePanelPositionsFit(panels, counts, 1920f, 1080f)

        assertTrue(panels.values.all { it.extended })
    }

    @Test
    fun `collapsing one generated panel makes the layout the user's`() {
        val panels = copyOf(ClickGUIModule.defaultPanelLayout(counts, 1280f, 720f))
        panels.getValue("Render").extended = false
        val arranged = copyOf(panels)

        ClickGUIModule.ensurePanelPositionsFit(panels, counts, 1920f, 1080f)

        assertEquals(arranged, panels)
    }

    /** Two rows of five expanded panels, the way a user lays them out on a 1920x1080 window. */
    private fun fiveByTwoGrid(): Map<String, ClickGUIModule.PanelData> =
        names.withIndex().associateTo(linkedMapOf()) { (index, name) ->
            name to ClickGUIModule.PanelData(x = 200f + (index % 5) * 300f, y = if (index < 5) 40f else 560f, extended = true)
        }

    private fun copyOf(layout: Map<String, ClickGUIModule.PanelData>): MutableMap<String, ClickGUIModule.PanelData> =
        layout.mapValuesTo(linkedMapOf()) { it.value.copy() }

    private fun assertHeadersReachable(layout: Map<String, ClickGUIModule.PanelData>, width: Float, height: Float) {
        for ((name, panel) in layout) {
            assertTrue(panel.x >= 0f && panel.x + Panel.WIDTH <= width, "$name x=${panel.x} outside width $width")
            assertTrue(panel.y >= 0f && panel.y + Panel.HEADER_HEIGHT <= height, "$name y=${panel.y} outside height $height")
        }
    }

    private fun assertHeadersApart(layout: Map<String, ClickGUIModule.PanelData>) =
        assertNoOverlap(layout, "headers") { Panel.HEADER_HEIGHT }

    private fun assertNoOverlap(
        layout: Map<String, ClickGUIModule.PanelData>,
        label: String,
        heightOf: (String) -> Float = { name ->
            if (layout.getValue(name).extended) ClickGUIModule.estimatedPanelHeight(counts.entries.first { it.key.name == name }.value)
            else Panel.HEADER_HEIGHT + Panel.FOOTER_HEIGHT
        },
    ) {
        val panelNames = layout.keys.toList()
        for (i in panelNames.indices) for (j in i + 1 until panelNames.size) {
            val a = layout.getValue(panelNames[i])
            val b = layout.getValue(panelNames[j])
            val separatedX = a.x + Panel.WIDTH <= b.x || b.x + Panel.WIDTH <= a.x
            val separatedY = a.y + heightOf(panelNames[i]) <= b.y || b.y + heightOf(panelNames[j]) <= a.y
            assertTrue(separatedX || separatedY, "${panelNames[i]} overlaps ${panelNames[j]} ($label)")
        }
    }
}

package gg.floyd.features.impl.render

import gg.floyd.clickgui.ClickGUI
import gg.floyd.clickgui.Panel
import gg.floyd.clickgui.PanelArrangement
import gg.floyd.clickgui.settings.AlwaysActive
import gg.floyd.clickgui.settings.impl.*
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.ModuleManager
import gg.floyd.utils.ChromaCache
import gg.floyd.utils.Color
import gg.floyd.utils.Color.Companion.brighter
import gg.floyd.utils.render.HudPanel
import org.lwjgl.glfw.GLFW
import kotlin.math.max
import kotlin.math.round

@AlwaysActive
object ClickGUIModule : Module(
    name = "Click GUI",
    category = Category.THEME,
    description = "Allows you to customize the UI."
) {
    private const val BOOTSTRAP_SCREEN_WIDTH = 1920f
    private const val BOOTSTRAP_SCREEN_HEIGHT = 1080f
    private const val BOOTSTRAP_DEVICE_PIXEL_RATIO = 1f
    private const val POSITION_MATCH_TOLERANCE = 0.5f

    val enableNotification by BooleanSetting("Chat notifications", true, desc = "Sends a message when you toggle a module with a keybind")
    val clickGUIColor by ColorSetting("Color", Color(50, 150, 220).also { it.chroma = true }, desc = "The color of the Click GUI — toggle chroma/fade inside the picker.")

    val roundedPanelBottom by BooleanSetting("Rounded Panel Bottoms", true, desc = "Whether to extend panels to make them rounded at the bottom.")
    private val openGuiKey by KeybindSetting("Open GUI Key", GLFW.GLFW_KEY_RIGHT_SHIFT, desc = "Opens the secondary panel Click GUI.").onPress {
        openConfiguredGui()
    }
    private var oneConfigKeysMigrated by BooleanSetting("OneConfig Menu Keys Migrated", false, desc = "Menu key migration marker.").hide()

    fun migrateMenuKeys() {
        if (oneConfigKeysMigrated) return
        val primary = LegacyClickGUIModule.settings["Keybind"] as? KeybindSetting
        val secondary = settings["Open GUI Key"] as? KeybindSetting
        if (primary?.value?.value == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            primary.value = com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_N)
        }
        if (secondary?.value?.value == GLFW.GLFW_KEY_N) {
            secondary.value = com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_RIGHT_SHIFT)
        }
        oneConfigKeysMigrated = true
    }

    override fun onKeybind() {
        toggle()
    }

    override fun onEnable() {
        openConfiguredGui()
        super.onEnable()
        toggle()
    }

    val panelSetting by MapSetting("Panel Settings", mutableMapOf<String, PanelData>())
    data class PanelData(var x: Float = 10f, var y: Float = 10f, var extended: Boolean = true)

    fun state(): Map<String, Any?> = mapOf(
        "search" to gg.floyd.clickgui.SearchBar.state(),
        "enabled" to enabled,
        "chatNotifications" to enableNotification,
        "color" to "#${clickGUIColor.hex()}",
        "chroma" to clickGUIColor.chroma,
        "roundedPanelBottoms" to roundedPanelBottom,
        "panelCount" to panelSetting.size,
        "panels" to panelSetting.mapValues { (_, panel) ->
            mapOf(
                "x" to panel.x,
                "y" to panel.y,
                "extended" to panel.extended
            )
        }
    )

    fun ensurePanelPositionsFit() {
        ensurePanelPositionsFit(panelSetting, activeModuleCounts(), currentAvailableWidth(), currentAvailableHeight())
    }

    /**
     * Repairs [panels] for [moduleCounts] (the active categories, in display order, with how many
     * modules each lists) in an [availableWidth] x [availableHeight] viewport.
     *
     * A layout this function generated and the user never changed follows the window: it is rebuilt
     * as the default for the current size. Any other layout is the user's and is repaired one panel
     * at a time: a panel keeps its position and collapse state while its header is inside the
     * viewport and clear of the other headers; only missing, unreachable or colliding panels move.
     * When one of them has no header-clear spot left, every panel is repacked into the default layout.
     */
    internal fun ensurePanelPositionsFit(
        panels: MutableMap<String, PanelData>,
        moduleCounts: Map<Category, Int>,
        availableWidth: Float,
        availableHeight: Float,
    ) {
        val names = moduleCounts.keys.map { it.name }
        // A category that no longer exists (the old "Player" panel) leaves a stale entry behind.
        panels.keys.retainAll(names.toSet())
        val defaults = defaultPanelLayout(moduleCounts, availableWidth, availableHeight)
        if (isGeneratedLayout(panels, moduleCounts)) {
            applyPanelLayout(panels, defaults)
            return
        }
        val heights = moduleCounts.entries.associate { (category, moduleCount) -> category.name to estimatedPanelHeight(moduleCount) }
        fun heightOf(name: String, panel: PanelData): Float = if (panel.extended) heights.getValue(name) else COLLAPSED_PANEL_HEIGHT
        val arrangement = PanelArrangement(availableWidth, availableHeight, Panel.HEADER_HEIGHT, WRAPPED_LEFT, LAYOUT_TOP, PANEL_GAP)
        val misplaced = names.filter { name ->
            val panel = panels[name]
            panel == null || !arrangement.keep(panel.x, panel.y, Panel.WIDTH, heightOf(name, panel))
        }
        for (name in misplaced) {
            val panel = panels.getOrPut(name) { defaults.getValue(name).copy() }
            // No header-clear spot left for this panel: repack every panel into the default layout.
            val (x, y) = arrangement.place(panel.x, panel.y, Panel.WIDTH, heightOf(name, panel)) ?: run {
                applyPanelLayout(panels, defaults)
                return
            }
            panel.x = x
            panel.y = y
        }
    }

    fun resetPositions() {
        applyPanelLayout(panelSetting, defaultPanelLayout())
    }

    internal fun applyPanelLayout(
        target: MutableMap<String, PanelData>,
        layout: Map<String, PanelData>,
    ) {
        layout.forEach { (categoryName, panelLayout) ->
            val setting = target.getOrPut(categoryName) { PanelData() }
            setting.x = panelLayout.x
            setting.y = panelLayout.y
            setting.extended = panelLayout.extended
        }
    }

    fun defaultPanelLayout(): Map<String, PanelData> =
        defaultPanelLayout(activeModuleCounts(), currentAvailableWidth(), currentAvailableHeight())

    /**
     * One evenly spread row when every panel fits across the window. Otherwise rows that wrap, with
     * every panel expanded while all headers still fit the window's height, else collapsed (and the
     * rows packed closer if needed) so a short window, such as 854x480 at GUI scale 2 (427x240),
     * still shows every header.
     */
    internal fun defaultPanelLayout(
        moduleCounts: Map<Category, Int>,
        availableWidth: Float,
        availableHeight: Float,
    ): Map<String, PanelData> {
        singleRowPanelLayout(moduleCounts.keys.toList(), availableWidth)?.let { return it }
        val expanded = wrappedPanelLayout(moduleCounts, availableWidth)
        if (expanded.values.all { it.y + Panel.HEADER_HEIGHT <= availableHeight }) return expanded
        val collapsed = wrappedPanelLayoutData(moduleCounts.keys.map { it.name to 0f }, availableWidth, defaultExpanded = false)
        val rows = collapsed.values.map { it.y }.distinct()
        if (rows.size < 2 || rows.last() + Panel.HEADER_HEIGHT <= availableHeight) return collapsed
        val pitch = ((availableHeight - Panel.HEADER_HEIGHT - LAYOUT_TOP) / (rows.size - 1)).coerceAtLeast(0f)
        return collapsed.mapValuesTo(linkedMapOf()) { (_, panel) -> panel.copy(y = LAYOUT_TOP + rows.indexOf(panel.y) * pitch) }
    }

    /** Active categories (those listing a GUI-visible module) with how many modules each lists. */
    private fun activeModuleCounts(): Map<Category, Int> =
        ModuleManager.activeCategories().associateWithTo(linkedMapOf()) { category ->
            ModuleManager.modulesByCategory[category].orEmpty().count { it.visibleInGui }
        }

    /**
     * Every panel on one row, spread across the window up to [SINGLE_ROW_MAX_PITCH]; null when the
     * panels would be closer than a panel width plus [PANEL_GAP] and the layout has to wrap instead.
     */
    private fun singleRowPanelLayout(categories: List<Category>, availableWidth: Float): Map<String, PanelData>? {
        if (categories.isEmpty()) return emptyMap()
        val pitch = if (categories.size == 1) {
            SINGLE_ROW_MAX_PITCH
        } else {
            ((availableWidth - 2f * SINGLE_ROW_LEFT - Panel.WIDTH) / (categories.size - 1)).coerceAtMost(SINGLE_ROW_MAX_PITCH)
        }
        if (pitch < Panel.WIDTH + PANEL_GAP) return null
        val layout = linkedMapOf<String, PanelData>()
        categories.forEachIndexed { index, category ->
            layout[category.name] = PanelData(x = SINGLE_ROW_LEFT + index * pitch, y = LAYOUT_TOP, extended = true)
        }
        return layout
    }

    internal fun centeredPanelLayout(layout: Map<String, PanelData>, availableWidth: Float): Map<String, PanelData> {
        if (layout.isEmpty()) return layout
        val minX = layout.minOf { it.value.x }
        val maxRight = layout.maxOf { it.value.x + Panel.WIDTH }
        val occupiedWidth = maxRight - minX
        val offset = (availableWidth - occupiedWidth) / 2f - minX
        return layout.mapValuesTo(linkedMapOf()) { (_, panel) -> panel.copy(x = panel.x + offset) }
    }

    private fun wrappedPanelLayout(moduleCounts: Map<Category, Int>, availableWidth: Float): Map<String, PanelData> {
        return wrappedPanelLayoutData(
            panels = moduleCounts.map { (category, moduleCount) -> category.name to estimatedPanelHeight(moduleCount) },
            availableWidth = availableWidth,
        )
    }

    internal fun wrappedPanelLayoutData(
        panels: List<Pair<String, Float>>,
        availableWidth: Float,
        defaultExpanded: Boolean = true,
    ): Map<String, PanelData> {
        var x = WRAPPED_LEFT
        var y = LAYOUT_TOP
        var rowMaxHeight = 0f
        val layout = linkedMapOf<String, PanelData>()
        panels.forEach { (categoryName, estimatedHeight) ->
            // Wrap to a new row when the panel would extend past the right edge, so no panel is ever
            // pushed off-screen regardless of window width or how many categories exist.
            if (x > WRAPPED_LEFT && x + Panel.WIDTH > availableWidth) {
                x = WRAPPED_LEFT
                y += rowMaxHeight + ROW_GAP
                rowMaxHeight = 0f
            }
            layout[categoryName] = PanelData(x = x, y = y, extended = defaultExpanded)
            rowMaxHeight = max(rowMaxHeight, if (defaultExpanded) estimatedHeight else COLLAPSED_PANEL_HEIGHT)
            x += Panel.WIDTH + PANEL_GAP
        }
        return layout
    }

    /**
     * True when [panels] is exactly a layout [defaultPanelLayout] produces for some window: the
     * evenly spread row, the expanded wrapped grid with its content-based row spacing, or a grid of
     * collapsed panels at most a header row apart. Dragging a panel, or expanding or collapsing one,
     * breaks the pattern and makes the layout the user's.
     */
    private fun isGeneratedLayout(panels: Map<String, PanelData>, moduleCounts: Map<Category, Int>): Boolean {
        val ordered = moduleCounts.keys.map { panels[it.name] ?: return false }
        if (ordered.isEmpty()) return false
        if (isSpreadRow(ordered)) return true
        val heights = moduleCounts.map { (category, moduleCount) -> category.name to estimatedPanelHeight(moduleCount) }
        return (1..ordered.size).any { columns ->
            val expanded = wrappedPanelLayoutData(heights, WRAPPED_LEFT + columns * (Panel.WIDTH + PANEL_GAP)).values
            ordered.zip(expanded).all { (panel, generated) -> panel.extended && near(panel.x, generated.x) && near(panel.y, generated.y) } ||
                isCollapsedGrid(ordered, columns)
        }
    }

    private fun isSpreadRow(panels: List<PanelData>): Boolean {
        if (panels.any { !it.extended || !near(it.y, LAYOUT_TOP) } || !near(panels.first().x, SINGLE_ROW_LEFT)) return false
        if (panels.size == 1) return true
        val pitch = panels[1].x - panels[0].x
        return pitch >= Panel.WIDTH + PANEL_GAP - POSITION_MATCH_TOLERANCE &&
            panels.withIndex().all { (index, panel) -> near(panel.x, SINGLE_ROW_LEFT + index * pitch) }
    }

    private fun isCollapsedGrid(panels: List<PanelData>, columns: Int): Boolean {
        if (panels.any { it.extended }) return false
        val rows = panels.chunked(columns)
        val pitch = if (rows.size > 1) rows[1].first().y - rows[0].first().y else 0f
        if (pitch < 0f || pitch > COLLAPSED_PANEL_HEIGHT + ROW_GAP + POSITION_MATCH_TOLERANCE) return false
        return rows.withIndex().all { (row, members) ->
            members.withIndex().all { (column, panel) ->
                near(panel.x, WRAPPED_LEFT + column * (Panel.WIDTH + PANEL_GAP)) && near(panel.y, LAYOUT_TOP + row * pitch)
            }
        }
    }

    private fun near(actual: Float, expected: Float): Boolean = kotlin.math.abs(actual - expected) <= POSITION_MATCH_TOLERANCE

    /** Rough extended-panel height (header + one row per module) used for default row-wrapping spacing. */
    internal fun estimatedPanelHeight(moduleCount: Int): Float =
        Panel.HEADER_HEIGHT + 3f + moduleCount * MODULE_ROW_HEIGHT + Panel.FOOTER_HEIGHT

    private const val MODULE_ROW_HEIGHT = 15f
    private const val COLLAPSED_PANEL_HEIGHT = Panel.HEADER_HEIGHT + Panel.FOOTER_HEIGHT
    private const val PANEL_GAP = 8f
    private const val ROW_GAP = 12f
    private const val WRAPPED_LEFT = 8f
    private const val LAYOUT_TOP = 10f
    private const val SINGLE_ROW_LEFT = 40f
    private const val SINGLE_ROW_MAX_PITCH = 264f

    /**
     * The Click GUI accent color, honoring EVERY picker mode at [offset]: chroma cycles (the
     * memoized [ChromaCache] computes the rainbow hue at most once per frame per [offset]), fade
     * blends base↔fadeColor on the same 2500ms sine every other Floyd surface uses
     * ([HudPanel.fadeProgress]), otherwise the static color. Fade used to be dropped here (only
     * [Color.rgba]'s phase-0 fade leaked through the else-branch), so offset consumers like the
     * title letters never followed the picker's fade mode. Chroma/fade live in the picker, so
     * there is no separate "GUI Chroma" toggle.
     */
    fun guiAccentColor(offset: Float = 0f): Int = when {
        clickGUIColor.chroma -> 0xFF000000.toInt() or ChromaCache.rgbFor(offset)
        clickGUIColor.fade -> HudPanel.blendColors(
            clickGUIColor.baseRgba,
            clickGUIColor.fadeColor.baseRgba,
            HudPanel.fadeProgress(offset)
        )
        else -> clickGUIColor.rgba
    }

    /** Brightens the color already resolved for this frame without falling back to its base hue. */
    internal fun hoveredAccentColor(displayedAccent: Int): Int = Color(displayedAccent).brighter().rgba

    fun openConfiguredGui() {
        mc.setScreen(ClickGUI)
    }

    private fun currentAvailableWidth(): Float {
        val guiWidth = currentGuiWidth()
        val scale = getStandardGuiScale().coerceAtLeast(0.0001f)
        return guiWidth / scale
    }

    private fun currentAvailableHeight(): Float = currentGuiHeight() / getStandardGuiScale().coerceAtLeast(0.0001f)

    fun getStandardGuiScale(): Float {
        val screenWidth = currentScreenWidth()
        val screenHeight = currentScreenHeight()
        val devicePixelRatio = currentDevicePixelRatio(screenWidth)
        return standardGuiScaleFor(screenWidth, screenHeight, devicePixelRatio)
    }

    fun getClickGuiRenderScale(): Float = getStandardGuiScale() * mc.window.guiScale.toFloat()

    private fun currentScreenWidth(): Float =
        runCatching { mc.window.screenWidth.toFloat() }
            .getOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?: BOOTSTRAP_SCREEN_WIDTH

    private fun currentScreenHeight(): Float =
        runCatching { mc.window.screenHeight.toFloat() }
            .getOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?: BOOTSTRAP_SCREEN_HEIGHT

    private fun currentGuiWidth(): Float =
        runCatching { mc.window.guiScaledWidth.toFloat() }
            .getOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?: BOOTSTRAP_SCREEN_WIDTH

    private fun currentGuiHeight(): Float =
        runCatching { mc.window.guiScaledHeight.toFloat() }
            .getOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?: BOOTSTRAP_SCREEN_HEIGHT

    private fun currentDevicePixelRatio(screenWidth: Float): Float {
        val windowWidth = runCatching { mc.window.width.toFloat() }
            .getOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?: return BOOTSTRAP_DEVICE_PIXEL_RATIO
        return (windowWidth / screenWidth)
            .takeUnless { !it.isFinite() || it <= 0f }
            ?: BOOTSTRAP_DEVICE_PIXEL_RATIO
    }

    internal fun standardGuiScaleFor(screenWidth: Float, screenHeight: Float, devicePixelRatio: Float): Float {
        // screenWidth/screenHeight are already logical window points, so HiDPI displays should not
        // be penalized a second time by dividing through the device-pixel ratio.
        val verticalScale = screenHeight / BOOTSTRAP_SCREEN_HEIGHT
        val horizontalScale = screenWidth / BOOTSTRAP_SCREEN_WIDTH
        return round(minOf(verticalScale, horizontalScale).coerceIn(1f, 1.5f) * 10f) / 10f
    }

    internal fun availableWidthForLayout(screenWidth: Float, screenHeight: Float, devicePixelRatio: Float): Float =
        screenWidth / standardGuiScaleFor(screenWidth, screenHeight, devicePixelRatio)
}

package gg.floyd.features.impl.render

import gg.floyd.clickgui.ClickGUI
import gg.floyd.clickgui.Panel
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
    description = "Allows you to customize the UI."
) {
    private const val BOOTSTRAP_SCREEN_WIDTH = 1920f
    private const val BOOTSTRAP_SCREEN_HEIGHT = 1080f
    private const val BOOTSTRAP_DEVICE_PIXEL_RATIO = 1f
    private const val SCREENSHOT_LAYOUT_TOP = 10f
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
        migrateLegacyPanelNames()
        val activeCategories = activeCategories()
        val removedPlayerPanel = Category.PLAYER !in activeCategories && panelSetting.remove(Category.PLAYER.name) != null
        val availableWidth = currentAvailableWidth()
        val wrappedFallbackLayout = wrappedPanelLayout(activeCategories, availableWidth)
        // Older defaults deliberately collapsed every panel, with header-only row spacing.
        // Recognize that layout before reopening it so existing installs gain the expanded defaults.
        val collapsedFallbackLayout = wrappedPanelLayoutData(
            panels = activeCategories.map { it.name to estimatedPanelHeight(it) },
            availableWidth = availableWidth,
            defaultExpanded = false,
        )
        val distinctRows = activeCategories
            .mapNotNull { category -> panelSetting[category.name]?.y }
            .distinct()
        val hasMissing = activeCategories.any { panelSetting[it.name] == null }
        // Any panel whose right edge falls past the window means the layout no longer fits (e.g. the
        // window shrank, or categories changed) — re-flow. Wrapped rows (y > 10) are NOT a trigger;
        // they are a valid multi-row layout and may also be the user's own dragged arrangement.
        val hasOffscreen = activeCategories.any { category ->
            panelSetting[category.name]?.let { it.x < 0f || it.x + Panel.WIDTH > availableWidth } ?: true
        }
        val usesWrappedFallback = activeCategories.all { category ->
            val current = panelSetting[category.name] ?: return@all false
            val wrapped = wrappedFallbackLayout[category.name] ?: return@all false
            positionsMatch(current, wrapped)
        }
        val usesLegacyWrappedRows = distinctRows.size > 1 && activeCategories.all { category ->
            val current = panelSetting[category.name] ?: return@all false
            alignsToWrappedColumn(current.x)
        }
        val shouldResetStaleWrappedRows = shouldResetStaleWrappedRows(
            currentRows = distinctRows,
            compactRows = wrappedFallbackLayout.values.map { it.y },
            usesLegacyWrappedColumns = usesLegacyWrappedRows,
        )
        val usesCollapsedWrappedFallback = activeCategories.all { category ->
            val current = panelSetting[category.name] ?: return@all false
            val collapsed = collapsedFallbackLayout[category.name] ?: return@all false
            positionsMatch(current, collapsed)
        }
        val shouldExpandCollapsedWrappedFallback = shouldResetCollapsedWrappedFallback(
            usesWrappedFallback = usesCollapsedWrappedFallback,
            currentExpanded = activeCategories.mapNotNull { category -> panelSetting[category.name]?.extended },
            expectedExpanded = activeCategories.mapNotNull { category -> wrappedFallbackLayout[category.name]?.extended },
        )
        val hasStackedDefaults = activeCategories
            .mapNotNull { category -> panelSetting[category.name]?.let { category.name to it } }
            .groupBy { (_, panel) -> panel.x to panel.y }
            .values
            .any { entries -> entries.size > 1 }
        val screenshotFits = screenshotPanelLayout(activeCategories, availableWidth).values
            .all { it.x >= 0f && it.x + Panel.WIDTH <= availableWidth }
        if (removedPlayerPanel || hasMissing || hasOffscreen || hasStackedDefaults ||
            (screenshotFits && (usesWrappedFallback || usesLegacyWrappedRows)) ||
            shouldResetStaleWrappedRows || shouldExpandCollapsedWrappedFallback
        ) resetPositions()
    }

    private fun migrateLegacyPanelNames() {
        val legacyPvP = panelSetting.remove("PvP") ?: return
        panelSetting.putIfAbsent(Category.PVP.name, legacyPvP)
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

    fun defaultPanelLayout(): Map<String, PanelData> {
        val activeCategories = activeCategories()
        val availableWidth = currentAvailableWidth()
        val screenshot = screenshotPanelLayout(activeCategories, availableWidth)
        return if (screenshot.values.all { it.x >= 0f && it.x + Panel.WIDTH <= availableWidth }) {
            screenshot
        } else {
            wrappedPanelLayout(activeCategories, availableWidth)
        }
    }

    private fun activeCategories(): List<Category> =
        Category.categories.values.filter { ModuleManager.modulesByCategory[it].orEmpty().isNotEmpty() }

    private fun screenshotPanelLayout(activeCategories: List<Category>, availableWidth: Float): Map<String, PanelData> {
        val template = linkedMapOf(
            Category.RENDER.name to PanelData(x = 40f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
            Category.HIDERS.name to PanelData(x = 304f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
            Category.COSMETIC.name to PanelData(x = 582f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
            Category.CAMERA.name to PanelData(x = 866f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
            Category.MISC.name to PanelData(x = 1130f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
            Category.PVP.name to PanelData(x = 1394f, y = SCREENSHOT_LAYOUT_TOP, extended = true),
        )
        val ordered = listOf(
            Category.RENDER,
            Category.HIDERS,
            Category.COSMETIC,
            Category.CAMERA,
            Category.MISC,
            Category.PVP,
        ).filter { it in activeCategories }
        val layout = linkedMapOf<String, PanelData>()
        ordered.forEach { category ->
            layout[category.name] = template[category.name]?.copy() ?: PanelData(8f, SCREENSHOT_LAYOUT_TOP, true)
        }
        activeCategories.filter { it !in ordered }.forEachIndexed { index, category ->
            layout[category.name] = PanelData(
                x = 40f + (ordered.size + index) * (Panel.WIDTH + 8f),
                y = SCREENSHOT_LAYOUT_TOP,
                extended = true
            )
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

    private fun wrappedPanelLayout(activeCategories: List<Category>, availableWidth: Float): Map<String, PanelData> {
        return wrappedPanelLayoutData(
            panels = activeCategories.map { category -> category.name to estimatedPanelHeight(category) },
            availableWidth = availableWidth,
        )
    }

    internal fun wrappedPanelLayoutData(
        panels: List<Pair<String, Float>>,
        availableWidth: Float,
        defaultExpanded: Boolean = true,
    ): Map<String, PanelData> {
        val gap = 8f
        val rowGap = 12f
        val startX = 8f
        var x = startX
        var y = 10f
        var rowMaxHeight = 0f
        val layout = linkedMapOf<String, PanelData>()
        panels.forEach { (categoryName, estimatedHeight) ->
            // Wrap to a new row when the panel would extend past the right edge, so no panel is ever
            // pushed off-screen regardless of window width or how many categories exist.
            if (x > startX && x + Panel.WIDTH > availableWidth) {
                x = startX
                y += rowMaxHeight + rowGap
                rowMaxHeight = 0f
            }
            layout[categoryName] = PanelData(x = x, y = y, extended = defaultExpanded)
            val panelHeight = if (defaultExpanded) {
                estimatedHeight
            } else {
                Panel.HEADER_HEIGHT + Panel.FOOTER_HEIGHT
            }
            rowMaxHeight = max(rowMaxHeight, panelHeight)
            x += Panel.WIDTH + gap
        }
        return layout
    }

    private fun positionsMatch(current: PanelData, expected: PanelData): Boolean =
        kotlin.math.abs(current.x - expected.x) <= POSITION_MATCH_TOLERANCE &&
            kotlin.math.abs(current.y - expected.y) <= POSITION_MATCH_TOLERANCE

    internal fun shouldResetStaleWrappedRows(
        currentRows: Collection<Float>,
        compactRows: Collection<Float>,
        usesLegacyWrappedColumns: Boolean,
    ): Boolean = usesLegacyWrappedColumns &&
        currentRows.distinct().size > 1 &&
        compactRows.distinct().size <= 1

    internal fun shouldResetCollapsedWrappedFallback(
        usesWrappedFallback: Boolean,
        currentExpanded: Collection<Boolean>,
        expectedExpanded: Collection<Boolean>,
    ): Boolean = usesWrappedFallback &&
        currentExpanded.isNotEmpty() &&
        currentExpanded.none { it } &&
        expectedExpanded.isNotEmpty() &&
        expectedExpanded.all { it }

    private fun alignsToWrappedColumn(x: Float): Boolean {
        val columnStep = Panel.WIDTH + 8f
        val columnIndex = (x - 8f) / columnStep
        return kotlin.math.abs(columnIndex - round(columnIndex)) <= POSITION_MATCH_TOLERANCE / columnStep
    }

    /** Rough extended-panel height (header + one row per module) used for default row-wrapping spacing. */
    private fun estimatedPanelHeight(category: Category): Float {
        val moduleCount = ModuleManager.modulesByCategory[category]?.size ?: 0
        return Panel.HEADER_HEIGHT + 3f + moduleCount * MODULE_ROW_HEIGHT + Panel.FOOTER_HEIGHT
    }

    private const val MODULE_ROW_HEIGHT = 15f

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

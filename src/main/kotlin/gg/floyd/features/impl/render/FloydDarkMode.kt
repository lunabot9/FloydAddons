package gg.floyd.features.impl.render

import gg.floyd.FloydAddonsMod
import gg.floyd.clickgui.HudManager
import gg.floyd.clickgui.settings.impl.NumberSetting
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.utils.perf.FloydPerf
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Overlay
import net.minecraft.client.gui.screens.Screen
import net.minecraft.resources.Identifier
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * Tints the finished in-game frame: the world, the vanilla HUD, every Floyd HUD panel with its text, and the
 * F3 and autosave overlays while no screen or overlay is open. Open screens (inventories, chat input, menus), their
 * tooltips and toasts draw above the tint unchanged.
 */
object FloydDarkMode : Module(
    name = "Dark Mode",
    category = Category.RENDER,
    description = "Tints the final screen darker.",
    toggled = false,
) {
    val darkness by NumberSetting(
        "Darkness",
        45f,
        0f,
        80f,
        1f,
        desc = "How strongly the screen is darkened.",
        unit = "%"
    )

    /**
     * The tint is attached after this vanilla HUD element, the last one extracted before screens. Floyd's
     * HUD layer, the held-item name, sidebar, action bar, title and chat all extract earlier. Subtitles and
     * elements added last run after an open inventory-style screen, so the tint must stay ahead of them.
     */
    val HUD_ANCHOR: Identifier = VanillaHudElements.PLAYER_LIST

    val HUD_TINT_LAYER: Identifier = Identifier.fromNamespaceAndPath(FloydAddonsMod.MOD_ID, "dark_mode")

    /**
     * The extractor whose autosave indicator / F3 overlay was already drawn under its tint, so only that
     * extractor's late vanilla call is skipped. Compared by identity: a frame that never reaches its late
     * call (or throws) cannot cancel the next frame's draw, which uses a fresh extractor.
     */
    @PublishedApi
    internal var suppressedSavingExtractor: WeakReference<GuiGraphics>? = null

    @PublishedApi
    internal var suppressedDebugExtractor: WeakReference<GuiGraphics>? = null

    fun registerHudTint() {
        HudElementRegistry.attachElementAfter(HUD_ANCHOR, HUD_TINT_LAYER) { graphics, deltaTracker ->
            if (mc.screen != HudManager) FloydPerf.section("HudLayer.darkMode") {
                //? if >=26.2 {
                /*val hud = mc.gui.hud
                *///?} else {
                val hud = mc.gui
                //?}
                //? if >=26.2 {
                /*val overlay = mc.gui.overlay()
                *///?} else {
                val overlay = mc.overlay
                //?}
                renderHudTint(
                    graphics,
                    screen = mc.screen,
                    overlay = overlay,
                    drawSavingIndicator = { hud.extractSavingIndicator(graphics, deltaTracker) },
                    drawDebugOverlay = { hud.extractDebugOverlay(graphics) },
                )
            }
        }
    }

    /**
     * Vanilla extracts the autosave indicator and the F3 overlay after the HUD and any screen, so a tint
     * placed with the HUD would leave them at full brightness. With no screen and no overlay (the resource
     * reload loading overlay covers the HUD without being a screen) they are drawn here, under the one tint,
     * and their late vanilla calls are skipped for this extractor ([skipLateSavingIndicator],
     * [skipLateDebugOverlay]). Otherwise they stay on top, like the screen or overlay itself.
     */
    inline fun renderHudTint(
        guiGraphics: GuiGraphics,
        screen: Screen?,
        overlay: Overlay?,
        drawSavingIndicator: () -> Unit,
        drawDebugOverlay: () -> Unit,
    ) {
        if (!enabled) return
        val color = overlayColor(darkness)
        if ((color ushr 24) == 0) return
        if (screen == null && overlay == null) {
            // Disarmed first so the mixin lets this draw through; armed for this extractor only once it
            // succeeded, so a throwing draw leaves nothing armed.
            suppressedSavingExtractor = null
            drawSavingIndicator()
            suppressedSavingExtractor = WeakReference(guiGraphics)
            suppressedDebugExtractor = null
            drawDebugOverlay()
            suppressedDebugExtractor = WeakReference(guiGraphics)
        }
        // A fresh stratum keeps the fill above every node extracted earlier this frame. Within a shared
        // node Minecraft draws text glyphs after fills, which would leave that text untinted.
        guiGraphics.nextStratum()
        guiGraphics.fill(0, 0, guiGraphics.guiWidth(), guiGraphics.guiHeight(), color)
    }

    @JvmStatic
    fun skipLateSavingIndicator(extractor: GuiGraphics): Boolean {
        if (suppressedSavingExtractor?.get() !== extractor) return false
        suppressedSavingExtractor = null
        return true
    }

    @JvmStatic
    fun skipLateDebugOverlay(extractor: GuiGraphics): Boolean {
        if (suppressedDebugExtractor?.get() !== extractor) return false
        suppressedDebugExtractor = null
        return true
    }

    @PublishedApi
    internal fun overlayColor(percent: Float): Int {
        val alpha = ((percent.coerceIn(0f, 100f) / 100f) * 255f).roundToInt().coerceIn(0, 255)
        return alpha shl 24
    }
}

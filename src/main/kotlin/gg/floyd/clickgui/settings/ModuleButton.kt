package gg.floyd.clickgui.settings

import gg.floyd.clickgui.ClickGUI
import gg.floyd.clickgui.Panel
import gg.floyd.features.Module
import gg.floyd.utils.Color
import gg.floyd.utils.Color.Companion.brighter
import gg.floyd.utils.Colors
import gg.floyd.utils.ui.HoverHandler
import gg.floyd.utils.ui.animations.ColorAnimation
import gg.floyd.utils.ui.animations.EaseInOutAnimation
import gg.floyd.utils.ui.rendering.NVGRenderer
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.MouseButtonEvent
import kotlin.math.floor

/**
 * Renders all the modules.
 *
 * @author Stivais, Aton
 *
 * see [RenderableSetting]
 */
class ModuleButton(val module: Module, val panel: Panel) {
    private companion object {
        const val MODULE_TEXT_SIZE = 9.5f
    }

    val representableSettings = module.settings.values.filterIsInstance<RenderableSetting<*>>()
    private val colorAnim = ColorAnimation(150)

    private val color: Color
        get() =
            colorAnim.get(Color(ClickGUI.accent()), Color(ClickGUI.bodyBackground()), module.enabled).brighter(1 + hover.percent() / 700f)

    private val hoverHandler = HoverHandler(750)
    private val extendAnim = EaseInOutAnimation(250)
    private val hover = HoverHandler(250)
    private var lastX = 0f
    private var lastY = 0f
    var extended = false

    fun draw(x: Float, y: Float, mouseX: Float, mouseY: Float, lastModule: Boolean = false): Float {
        lastX = x
        lastY = y
        hoverHandler.handle(x, y, Panel.WIDTH, Panel.HEIGHT - 1, true)
        hover.handle(x, y, Panel.WIDTH, Panel.HEIGHT - 1, true)
        NVGRenderer.rect(x, y, Panel.WIDTH, Panel.HEIGHT, color.rgba)
        NVGRenderer.textCentered(
            module.name,
            x,
            y,
            Panel.WIDTH,
            Panel.HEIGHT,
            MODULE_TEXT_SIZE,
            Colors.WHITE.rgba,
            NVGRenderer.defaultFont,
            NVGRenderer.textWidth(module.name, MODULE_TEXT_SIZE, NVGRenderer.defaultFont)
        )

        if (representableSettings.isEmpty()) return Panel.HEIGHT

        val totalHeight = Panel.HEIGHT + floor(extendAnim.get(0f, getSettingHeight(), !extended))
        var drawY = Panel.HEIGHT

        if (extendAnim.isAnimating()) NVGRenderer.pushScissor(x, y, Panel.WIDTH, totalHeight)

        if (extendAnim.isAnimating() || extended) {
            for (setting in representableSettings) {
                if (setting.isVisible) drawY += setting.render(x, y + drawY, mouseX, mouseY)
            }
        }

        if (extendAnim.isAnimating()) NVGRenderer.popScissor()
        return totalHeight
    }

    fun mouseClicked(mouseX: Float, mouseY: Float, click: MouseButtonEvent): Boolean {
        if (mouseX in lastX..(lastX + Panel.WIDTH) && mouseY in lastY..(lastY + Panel.HEIGHT)) {
            if (click.button() == 0) {
                colorAnim.start()
                module.toggleFromGui()
                return true
            } else if (click.button() == 1) {
                if (module.settings.isNotEmpty()) {
                    extendAnim.start()
                    extended = !extended
                }
                return true
            }
        } else if (extended) {
            for (setting in representableSettings) {
                if (setting.isVisible && setting.mouseClicked(mouseX, mouseY, click)) return true
            }
        }
        return false
    }

    fun mouseReleased(click: MouseButtonEvent) {
        if (!extended) return
        for (setting in representableSettings) {
            if (setting.isVisible) setting.mouseReleased(click)
        }
    }

    fun mouseScrolled(amount: Int): Boolean {
        if (!extended) return false
        for (setting in representableSettings) {
            if (setting.isVisible && setting.mouseScrolled(amount)) return true
        }
        return false
    }

    fun keyTyped(input: CharacterEvent): Boolean {
        if (!extended) return false
        for (setting in representableSettings) {
            if (setting.isVisible && setting.keyTyped(input)) return true
        }
        return false
    }

    fun keyPressed(input: net.minecraft.client.input.KeyEvent): Boolean {
        if (!extended) return false
        for (setting in representableSettings) {
            if (setting.isVisible && setting.keyPressed(input)) return true
        }
        return false
    }

    /**
     * Conservative height used for coarse render-target bounds: closed buttons are one row, while
     * open/animating buttons reserve their full setting stack so the PIP slot can be shrunk
     * without clipping expanded editors.
     */
    fun predictedHeight(): Float =
        if (extended || extendAnim.isAnimating()) Panel.HEIGHT + getSettingHeight() else Panel.HEIGHT

    private fun getSettingHeight(): Float {
        // Manual loop: this runs per extended button per frame, and filter+sumOf allocated an
        // intermediate list + boxed Doubles each call.
        var height = 0f
        for (setting in representableSettings) {
            if (setting.isVisible) height += setting.getHeight()
        }
        return height
    }

}

package gg.floyd.features.impl.render

import gg.floyd.clickgui.HudSizeRegistry
import gg.floyd.clickgui.settings.impl.*
import gg.floyd.events.ChatPacketEvent
import gg.floyd.events.TickEvent
import gg.floyd.events.core.on
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.utils.font.ClickGuiFont
import gg.floyd.utils.render.HudPanel
import gg.floyd.utils.ui.rendering.NVGPIPRenderer
import gg.floyd.utils.ui.rendering.NVGRenderer
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.drawString
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.util.Locale
import java.util.Optional

object FloydGemstoneTracker : Module(
    name = "Gemstone Tracker", category = Category.HUD,
    description = "Gemstone coins/hr and gems/hr with a session that survives server swaps.",
) {
    private val quality by SelectorSetting("Gemstone Quality", "Fine", GemstoneSession.qualities,
        desc = "Convert mined rough and Pristine drops to this quality for prices and gems/hr.")
    private val npcOnly by BooleanSetting("Use NPC Price", false,
        desc = "Use NPC value only. Off uses the higher of Bazaar instant-sell and NPC value.")
    private val timeoutSetting = registerSetting(NumberSetting("Reset After Idle", 60, 5, 1800, 5, minutesSeconds = true,
        desc = "Idle time in minutes:seconds before resetting or pausing. Server swaps do not reset the session."))
    private val timeout by timeoutSetting
    private val pauseWhenIdle by BooleanSetting("Pause When Idle", false,
        desc = "Pause at the idle limit. After 5 minutes paused, the HUD hides until mining resumes. Totals are kept. Off resets the session.")
    private val reset by ActionSetting("Reset Session", desc = "Clear the current mining session and hide the HUD.") { session.reset() }
    private val session = GemstoneSession()
    private val target = FloydPanelStyle.PanelTarget.GEMSTONE_TRACKER
    private val hud by HUD(name, "Move and resize the gemstone mining tracker.", false, 24, 240, 2f) { drawTracker(it) }
    private fun now() = System.nanoTime() / 1_000_000

    init {
        HudSizeRegistry.register(name) { layout(true).let { it.width to it.height } }
        on<ChatPacketEvent> {
            val message = component.copy()
            mc.execute { if (enabled && allowed()) accept(message) }
        }
        on<TickEvent.ClientEnd> {
            val time = now()
            session.expire(time, timeout * 1000L, pauseWhenIdle)
            if (!npcOnly && session.showHud(time)) GemstonePrices.refresh(time)
        }
        // Deliberately no WorldEvent reset: loading screens and server swaps keep the ledger.
    }

    private fun allowed(): Boolean {
        val host = mc.currentServer?.ip?.substringBefore(':')?.lowercase(Locale.ROOT).orEmpty()
        return host == "hypixel.net" || host.endsWith(".hypixel.net") ||
            (FabricLoader.getInstance().isDevelopmentEnvironment && mc.singleplayerServer != null)
    }

    private fun accept(component: Component) {
        val details = linkedSetOf<String>()
        component.visit({ style, _ ->
            (style.hoverEvent as? HoverEvent.ShowText)?.value()?.string?.let { details += it }
            Optional.empty<Unit>()
        }, Style.EMPTY)
        session.chat(component.string, details, now(), timeout * 1000L, pauseWhenIdle)
    }

    internal fun previewPauseBoundary(resume: Boolean) {
        check(FabricLoader.getInstance().isDevelopmentEnvironment && mc.singleplayerServer != null && enabled && pauseWhenIdle)
        val idle = timeout * 1000L
        if (!resume) session.reset()
        val mined = if (resume) now() else now() - idle - 297_000L
        session.chat("PRISTINE! You found Flawed Peridot Gemstone x20!", emptyList(), mined, idle, true)
    }

    override fun onDisable() { super.onDisable(); session.reset() }

    private data class Layout(val rows: List<Pair<String, String>>, val width: Int, val height: Int, val pad: Int)
    private fun layout(example: Boolean): Layout {
        val time = now()
        session.expire(time, timeout * 1000L, pauseWhenIdle)
        if (!example && !session.showHud(time)) return Layout(emptyList(), 0, 0, 0)
        val preview = session.startedMs == null
        val seconds = if (preview) 120.0 else session.elapsedSeconds(time)
        val coins = if (preview) 1_280_000.0 else session.coins(quality) { gem, q -> GemstonePrices.price(gem, q, npcOnly, time) }
        val gems = if (preview) 33.33 else session.gems(quality)
        val gem = session.lastGemstone ?: "Peridot"
        val price = GemstonePrices.price(gem, quality, npcOnly, time)
        val rows = listOf("${GemstoneSession.qualities[quality]} $gem" to "${short(price)} coins each",
            "Coins / hr" to short(coins / seconds * 3600),
            "${GemstoneSession.qualities[quality]} gems / hr" to short(gems / seconds * 3600),
            "Coins mined" to short(coins),
            "Session" to ("%d:%02d".format(Locale.US, seconds.toInt() / 60, seconds.toInt() % 60) + if (session.paused) " (Paused)" else ""),
            "Pricing" to if (npcOnly) "NPC" else if (GemstonePrices.hasBazaar(time)) "Bazaar / NPC" else "NPC (Bazaar unavailable)")
        val font = ClickGuiFont.font
        val pad = maxOf(6, FloydPanelStyle.paddingFor(target))
        val width = maxOf(font.width(name), rows.maxOf { font.width(it.first) + 20 + font.width(it.second) }) + pad * 2
        return Layout(rows, width, pad * 2 + 18 + rows.size * 14, pad)
    }

    private fun GuiGraphics.drawTracker(example: Boolean): Pair<Int, Int> {
        val layout = layout(example)
        if (layout.width == 0) return 0 to 0
        val multiplier = mc.window.guiScale.toFloat() / NVGRenderer.devicePixelRatio()
        NVGPIPRenderer.draw(this, 0, 0, layout.width, layout.height, multiplier,
            localCoordinates = true, backdropBlur = HudPanel.nvgBlur(layout.width, layout.height, target),
            outerPadding = if (FloydPanelStyle.borderWidthFor(target) <= 0) 8 else 0) {
            HudPanel.drawNvgPanel(layout.width, layout.height, target, HudPanel.panelBorderColors(target, hud.x, hud.y))
        }
        val font = ClickGuiFont.font
        drawString(font, name, layout.pad, layout.pad, 0xFFE7EEF5.toInt(), false)
        layout.rows.forEachIndexed { index, (label, value) ->
            val y = layout.pad + 18 + index * 14
            drawString(font, label, layout.pad, y, 0xFFB7C5D4.toInt(), false)
            drawString(font, value, layout.width - layout.pad - font.width(value), y,
                if (index == 1) 0xFF9DDFEF.toInt() else 0xFFE7EEF5.toInt(), false)
        }
        return layout.width to layout.height
    }

    private fun short(value: Double): String {
        val (divisor, suffix) = when { value >= 1e9 -> 1e9 to "B"; value >= 1e6 -> 1e6 to "M"; value >= 1e3 -> 1e3 to "k"; else -> 1.0 to "" }
        return String.format(Locale.US, "%.2f", value / divisor).trimEnd('0').trimEnd('.') + suffix
    }

    fun state(): Map<String, Any?> {
        val time = now(); session.expire(time, timeout * 1000L, pauseWhenIdle)
        val elapsed = session.elapsedSeconds(time)
        val coins = session.coins(quality) { gem, q -> GemstonePrices.price(gem, q, npcOnly, time) }
        return mapOf("enabled" to enabled, "active" to (session.startedMs != null),
            "visible" to (enabled && hud.enabled && session.showHud(time) && mc.level != null && !mc.options.hideGui),
            "roughCounts" to session.roughCounts.toMap(), "coins" to coins,
            "coinsPerHour" to if (elapsed > 0) coins / elapsed * 3600 else 0.0,
            "gemsPerHour" to if (elapsed > 0) session.gems(quality) / elapsed * 3600 else 0.0,
            "elapsedSeconds" to elapsed, "quality" to GemstoneSession.qualities[quality], "timeoutSeconds" to timeout,
            "timeoutDisplay" to timeoutSetting.formattedValue(),
            "pauseWhenIdle" to pauseWhenIdle, "paused" to session.paused,
            "x" to hud.renderedX, "y" to hud.renderedY, "width" to hud.width, "height" to hud.height)
    }
}

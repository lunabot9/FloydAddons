package gg.floyd.features.impl.render

import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.LoadingOverlay
import net.minecraft.client.gui.screens.Overlay
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.state.gui.GuiRenderState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode

class FloydDarkModeTest {
    @Test
    fun `overlay alpha follows the darkness percentage`() {
        assertEquals(0, FloydDarkMode.overlayColor(0f))
        assertEquals(0x73000000, FloydDarkMode.overlayColor(45f))
        assertEquals(0xFF000000.toInt(), FloydDarkMode.overlayColor(100f))
        assertEquals(0xFF000000.toInt(), FloydDarkMode.overlayColor(175f))
    }

    @RepeatedTest(2)
    fun `hud tint layer is registered after the player list and not before it`() {
        val root = HudElementRegistryImpl.ROOT_ELEMENTS.getValue(VanillaHudElements.PLAYER_LIST)
        val original = root.layers().toList()
        try {
            FloydDarkMode.registerHudTint()
            val layerIds = root.layers().map { it.id() }
            assertTrue(FloydDarkMode.HUD_TINT_LAYER in layerIds, "Dark Mode layer is registered: $layerIds")
            assertTrue(
                layerIds.indexOf(FloydDarkMode.HUD_TINT_LAYER) > layerIds.indexOf(VanillaHudElements.PLAYER_LIST),
                "Dark Mode layer must come after the player list: $layerIds",
            )
        } finally {
            // Fabric's registry is JVM-global and rejects a second registration; leave it as found.
            root.layers().apply {
                clear()
                addAll(original)
            }
        }
    }

    @Test
    fun `hud tint follows every text-bearing hud layer and precedes deferred subtitles`() {
        val order = vanillaHudExtractOrder()
        val tint = order.indexOf(FABRIC_ELEMENT_CALLS.getValue(FloydDarkMode.HUD_ANCHOR.path))
        // Floyd's HUD panels attach before SLEEP; the held-item name belongs to the hotbar decorations.
        val covered = listOf(
            "extractHotbarAndDecorations", "extractSleepOverlay", "extractScoreboardSidebar",
            "extractOverlayMessage", "extractTitle", "extractChat",
        )
        for (layer in covered) {
            assertTrue(order.indexOf(layer) in 0 until tint, "$layer must extract before the Dark Mode tint: $order")
        }
        assertTrue(order.indexOf("extractSubtitleOverlay") > tint, "Subtitles are deferred past screens: $order")
    }

    @Test
    fun `vanilla extracts the autosave indicator and F3 overlay after the hud and the open screen`() {
        assertEquals(
            listOf("hud", "extractRenderStateWithTooltipAndSubtitles", "extractSavingIndicator", "extractDebugOverlay"),
            vanillaFrameExtractOrder(),
        )
    }

    @Test
    fun `tint opens a fresh stratum before filling the whole screen`() = withDarkMode {
        renderTint(RecordingGraphics.allocate(), screen = open<PauseScreen>())
        assertEquals(listOf("stratum", "fill 0,0,320,240 ${FloydDarkMode.overlayColor(FloydDarkMode.darkness)}"), events)
    }

    @Test
    fun `with no screen the autosave indicator and F3 overlay draw under the one tint`() = withDarkMode {
        val frame = RecordingGraphics.allocate()
        renderTint(frame)
        assertEquals(
            listOf("saving", "debug", "stratum", "fill 0,0,320,240 ${FloydDarkMode.overlayColor(FloydDarkMode.darkness)}"),
            events,
        )
        // Their late vanilla calls are cancelled once each, so nothing bright lands above the tint.
        assertTrue(FloydDarkMode.skipLateSavingIndicator(frame))
        assertTrue(FloydDarkMode.skipLateDebugOverlay(frame))
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frame))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frame))
    }

    @Test
    fun `with a screen open the late overlays stay above the screen and are not skipped`() = withDarkMode {
        val frame = RecordingGraphics.allocate()
        renderTint(frame, screen = open<PauseScreen>())
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frame))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frame))
    }

    @Test
    fun `an active loading overlay without a screen keeps F3 and autosave on top and not skipped`() = withDarkMode {
        // F3+T reload: Minecraft sets an overlay and opens no screen, and the overlay would cover an early draw.
        val frame = RecordingGraphics.allocate()
        renderTint(frame, overlay = open<LoadingOverlay>())
        assertEquals(listOf("stratum", "fill 0,0,320,240 ${FloydDarkMode.overlayColor(FloydDarkMode.darkness)}"), events)
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frame))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frame))
    }

    @Test
    fun `a frame that skips its late F3 call does not cancel the next frame's F3 overlay`() = withDarkMode {
        val frameA = RecordingGraphics.allocate()
        renderTint(frameA)
        assertTrue(FloydDarkMode.skipLateSavingIndicator(frameA))
        // frameA never reaches its late extractDebugOverlay call.
        val frameB = RecordingGraphics.allocate()
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frameB))
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frameB))
    }

    @Test
    fun `a throwing early F3 draw leaves the next frame's autosave indicator and F3 overlay uncancelled`() = withDarkMode {
        val frameA = RecordingGraphics.allocate()
        assertThrows(IllegalStateException::class.java) {
            FloydDarkMode.renderHudTint(
                frameA, screen = null, overlay = null,
                drawSavingIndicator = ::recordSaving,
                drawDebugOverlay = { error("F3 failed") },
            )
        }
        // Even once Dark Mode is turned off, nothing armed by frameA may touch frameB.
        FloydDarkMode.toggle(false)
        assertFalse(FloydDarkMode.enabled)
        val frameB = RecordingGraphics.allocate()
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frameB))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frameB))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frameA))
    }

    @Test
    fun `a disabled Dark Mode neither tints nor takes over the late overlays`() {
        events.clear()
        assertFalse(FloydDarkMode.enabled)
        val frame = RecordingGraphics.allocate()
        renderTint(frame)
        assertEquals(emptyList<String>(), events)
        assertFalse(FloydDarkMode.skipLateSavingIndicator(frame))
        assertFalse(FloydDarkMode.skipLateDebugOverlay(frame))
    }

    private fun renderTint(frame: GuiGraphicsExtractor, screen: Screen? = null, overlay: Overlay? = null) =
        FloydDarkMode.renderHudTint(frame, screen, overlay, ::recordSaving, ::recordDebug)

    private fun withDarkMode(block: () -> Unit) {
        events.clear()
        FloydDarkMode.toggle(false)
        try {
            block()
        } finally {
            if (FloydDarkMode.enabled) FloydDarkMode.toggle(false)
            FloydDarkMode.suppressedSavingExtractor = null
            FloydDarkMode.suppressedDebugExtractor = null
        }
    }

    private fun recordSaving() {
        events += "saving"
    }

    private fun recordDebug() {
        events += "debug"
    }

    /** `this.extract*` call order in the vanilla HUD's extractRenderState (Gui before 26.2, Hud after). */
    private fun vanillaHudExtractOrder(): List<String> {
        val hud = loadClass("net/minecraft/client/gui/Hud") ?: loadClass("net/minecraft/client/gui/Gui")!!
        val extract = hud.methods.single {
            it.name == "extractRenderState" &&
                it.desc == "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"
        }
        return extract.instructions.filterIsInstance<MethodInsnNode>().filter { it.owner == hud.name }.map { it.name }
    }

    /**
     * Call order of the vanilla frame extraction: Gui.extractRenderState(DeltaTracker, boolean, boolean) from 26.2,
     * GameRenderer.extractGui before it. It runs the HUD, then the screen, then these late overlays.
     */
    private fun vanillaFrameExtractOrder(): List<String> {
        val frame = listOf(
            "net/minecraft/client/gui/Gui" to "extractRenderState",
            "net/minecraft/client/renderer/GameRenderer" to "extractGui",
        ).firstNotNullOf { (owner, name) ->
            loadClass(owner)?.methods?.firstOrNull { it.name == name && it.desc == "(Lnet/minecraft/client/DeltaTracker;ZZ)V" }
        }
        val hudClasses = setOf("net/minecraft/client/gui/Hud", "net/minecraft/client/gui/Gui")
        return frame.instructions.filterIsInstance<MethodInsnNode>().mapNotNull {
            when {
                it.name == "extractRenderState" && it.owner in hudClasses -> "hud"
                it.name in LATE_CALLS -> it.name
                else -> null
            }
        }
    }

    private fun loadClass(name: String): ClassNode? =
        javaClass.getResourceAsStream("/$name.class")?.use {
            ClassNode().also { node -> ClassReader(it).accept(node, ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES) }
        }

    /** A stand-in whose constructor never runs: it records the only two calls the tint makes. */
    private class RecordingGraphics : GuiGraphicsExtractor(absent<Minecraft>(), absent<GuiRenderState>(), 0, 0) {
        override fun guiWidth() = 320

        override fun guiHeight() = 240

        override fun nextStratum() {
            events += "stratum"
        }

        override fun fill(minX: Int, minY: Int, maxX: Int, maxY: Int, color: Int) {
            events += "fill $minX,$minY,$maxX,$maxY $color"
        }

        companion object {
            fun allocate(): GuiGraphicsExtractor = allocateWithoutConstructor(RecordingGraphics::class.java)
        }
    }

    private companion object {
        val events = ArrayList<String>()
        val LATE_CALLS = setOf("extractRenderStateWithTooltipAndSubtitles", "extractSavingIndicator", "extractDebugOverlay")

        /** Fabric vanilla HUD element path -> the vanilla call it wraps. */
        val FABRIC_ELEMENT_CALLS = mapOf(
            "sleep" to "extractSleepOverlay",
            "scoreboard" to "extractScoreboardSidebar",
            "overlay_message" to "extractOverlayMessage",
            "title_and_subtitle" to "extractTitle",
            "chat" to "extractChat",
            "player_list" to "extractTabList",
            "subtitles" to "extractSubtitleOverlay",
        )
    }
}

/** A vanilla instance whose constructor never runs; the tint only tests it for presence. */
private inline fun <reified T : Any> open(): T = allocateWithoutConstructor(T::class.java)

private fun <T : Any> allocateWithoutConstructor(type: Class<T>): T {
    val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    return type.cast(unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type))
}

@Suppress("UNCHECKED_CAST")
private fun <T> absent(): T = null as T

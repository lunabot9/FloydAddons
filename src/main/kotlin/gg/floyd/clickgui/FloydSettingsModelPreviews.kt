package gg.floyd.clickgui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import gg.floyd.FloydAddonsMod.mc
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.render.pip.GuiEntityRenderer
import net.minecraft.client.renderer.state.gui.GuiRenderState
import gg.floyd.mixin.accessors.GameRendererFogAccessor
import net.minecraft.client.renderer.fog.FogRenderer
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.player.RemotePlayer
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.min

@Composable internal fun FloydModelIcon(id: String, mob: Boolean) = NativePreview(if (mob) "mob" else "block", id, Modifier.size(28.dp))
@Composable internal fun FloydConeModelPreview() = NativePreview("cone", "cone", Modifier.size(250.dp, 210.dp))
@Composable internal fun FloydEspModelPreview(modifier: Modifier) = NativePreview("esp", "player", modifier)
@Composable internal fun FloydMobEspModelPreview(modifier: Modifier) = NativePreview("mobesp", "minecraft:zombie", modifier)
@Composable private fun NativePreview(kind: String, id: String, modifier: Modifier) {
    val key = remember(kind, id) { Any() }
    DisposableEffect(key) { onDispose { FloydSettingsModelPreviews.remove(key) } }
    Box(modifier.onGloballyPositioned { FloydSettingsModelPreviews.place(key, kind, id, it.boundsInWindow()) })
}

/** Submit native items/entities after Compose, at its clipped on-screen coordinates. */
object FloydSettingsModelPreviews {
    private data class Preview(val kind: String, val id: String, val bounds: Rect)
    private val previews = linkedMapOf<Any, Preview>()
    private val mobs = hashMapOf<String, LivingEntity?>()
    private var cachedLevel: Any? = null
    private var conePlayer: RemotePlayer? = null
    private var espPlayer: RemotePlayer? = null
    private var renderingEsp = false
    private var renderingMobEsp = false
    private var espBlits = 0L
    private var espTextureSize = ""
    private var lastRendered = emptyList<String>()
    private val guiState = GuiRenderState()
    private var guiRenderer: GuiRenderer? = null
    internal fun place(key: Any, kind: String, id: String, bounds: Rect) { previews[key] = Preview(kind, id, bounds) }
    internal fun remove(key: Any) { previews.remove(key) }
    @JvmStatic fun isConePreviewEntity(id: Int): Boolean = conePlayer?.id == id && mc.screen is FloydSettingsScreen
    fun state(): Map<String, Any?> = mapOf("rendered" to lastRendered, "conePreview" to lastRendered.contains("cone:cone"),
        "espPreview" to lastRendered.contains("esp:player"),
        "mobEspPreview" to lastRendered.contains("mobesp:minecraft:zombie"),
        "mobEspPreviewColor" to gg.floyd.features.impl.render.FloydMobEsp.previewColor(),
        "espBlits" to espBlits,
        "espTextureSize" to espTextureSize,
        "espColor" to gg.floyd.features.impl.render.FloydPlayerEsp.outlineColor(),
        "espColorPicker" to FloydEspColorVisualizer.state(),
        "bounds" to previews.values.map { mapOf("kind" to it.kind, "id" to it.id, "x" to it.bounds.left, "y" to it.bounds.top, "w" to it.bounds.width, "h" to it.bounds.height) })
    fun close() {
        guiRenderer?.close(); guiRenderer = null; lastRendered = emptyList()
        mobs.clear(); conePlayer = null; espPlayer = null; cachedLevel = null
    }
    @JvmStatic fun renderAfterCompose() {
        if (mc.screen !is FloydSettingsScreen) {
            close()
            return
        }
        val renderer = guiRenderer ?: createRenderer().also { guiRenderer = it }
        val graphics = GuiGraphicsExtractor(mc, guiState, 0, 0)
        // The vanilla entity PIP owns one texture. Flush each entity before another can overwrite it.
        try { render(graphics) { flush(renderer) }; flush(renderer) }
        finally { renderer.endFrame() }
    }
    private fun createRenderer(): GuiRenderer {
        //? if >=26.2 {
        /*val entityRenderer = object : GuiEntityRenderer(mc.entityRenderDispatcher) {
        *///?} else {
        val entityRenderer = object : GuiEntityRenderer(mc.renderBuffers().bufferSource(), mc.entityRenderDispatcher) {
        //?}
            override fun blitTexture(state: net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState, gui: GuiRenderState) {
                if (!renderingEsp) { super.blitTexture(state, gui); return }
                val texture = (this as gg.floyd.mixin.accessors.PictureInPictureTextureAccessor).`floydaddons$getTextureView`() ?: return
                espBlits++
                espTextureSize = "${texture.texture().getWidth(0)}x${texture.texture().getHeight(0)}"
                val pipeline = when (gg.floyd.features.impl.render.FloydPlayerEsp.outlineEffect()) {
                    "player_outline_crisp" -> gg.floyd.utils.render.CustomRenderPipelines.ESP_PREVIEW_CRISP
                    "player_outline_glow" -> gg.floyd.utils.render.CustomRenderPipelines.espPreviewGlow(gg.floyd.features.impl.render.FloydPlayerEsp.glowStrength())
                    else -> gg.floyd.utils.render.CustomRenderPipelines.ESP_PREVIEW_SOFT
                }
                gui.addBlitToCurrentLayer(net.minecraft.client.renderer.state.gui.BlitRenderState(
                    pipeline, net.minecraft.client.gui.render.TextureSetup.singleTexture(texture,
                        com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getRepeat(com.mojang.blaze3d.textures.FilterMode.LINEAR)),
                    state.pose(), state.x0(), state.y0(), state.x1(), state.y1(), 0f, 1f, 1f, 0f,
                    (if (renderingMobEsp) gg.floyd.features.impl.render.FloydMobEsp.previewColor() else gg.floyd.features.impl.render.FloydPlayerEsp.outlineColor()), state.scissorArea(), null
                ))
            }
        }
        //? if >=26.2 {
        /*return GuiRenderer(guiState, mc.gameRenderer.featureRenderDispatcher,
            listOf(entityRenderer))
        *///?} else {
        return GuiRenderer(guiState, mc.renderBuffers().bufferSource(), mc.gameRenderer.submitNodeStorage,
            mc.gameRenderer.featureRenderDispatcher, listOf(entityRenderer))
        //?}
    }
    private fun flush(renderer: GuiRenderer) {
        //? if >=26.2 {
        /*renderer.render()
        *///?} else {
        renderer.render((mc.gameRenderer as GameRendererFogAccessor).`floydaddons$getFogRenderer`().getBuffer(FogRenderer.FogMode.NONE))
        //?}
    }
    private fun render(graphics: GuiGraphicsExtractor, flushEntities: () -> Unit) {
        if (cachedLevel !== mc.level) { cachedLevel = mc.level; mobs.clear(); conePlayer = null; espPlayer = null }
        val scale = mc.window.width.toFloat() / mc.window.guiScaledWidth
        val rendered = mutableListOf<String>()
        graphics.nextStratum()
        for (preview in previews.values.toList()) {
            renderingMobEsp = preview.kind == "mobesp"
            renderingEsp = preview.kind == "esp" || renderingMobEsp
            val b = preview.bounds
            if (b.width < 4 || b.height < 4) continue
            val l = (b.left / scale).toInt(); val t = (b.top / scale).toInt()
            val r = (b.right / scale).toInt(); val bottom = (b.bottom / scale).toInt()
            if (r <= l || bottom <= t) continue
            graphics.enableScissor(l, t, r, bottom)
            try {
                when (preview.kind) {
                    "block" -> {
                        val id = Identifier.tryParse(preview.id) ?: continue
                        val block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null) ?: continue
                        val item = block.asItem().takeUnless { it === Items.AIR } ?: when (id.path) {
                            "water" -> Items.WATER_BUCKET; "lava" -> Items.LAVA_BUCKET; else -> Items.BARRIER
                        }
                        val s = min(r-l, bottom-t) / 16f
                        graphics.pose().pushMatrix(); graphics.pose().translate(l.toFloat(), t.toFloat()); graphics.pose().scale(s, s)
                        graphics.item(ItemStack(item), 0, 0); graphics.pose().popMatrix()
                    }
                    "mob", "cone", "esp", "mobesp" -> {
                        val level = mc.level ?: continue
                        val entity = if (preview.kind == "esp") {
                            val player = mc.player ?: continue
                            val clone = espPlayer ?: gg.floyd.utils.ClientPreviewEntities.assignId(RemotePlayer(level, player.gameProfile)).also { espPlayer = it }
                            for (slot in EquipmentSlot.entries) clone.setItemSlot(slot, player.getItemBySlot(slot).copy())
                            clone
                        } else if (preview.kind == "cone") {
                            val player = mc.player ?: continue
                            val clone = conePlayer ?: gg.floyd.utils.ClientPreviewEntities.assignId(RemotePlayer(level, player.gameProfile)).also { conePlayer = it }
                            for (slot in EquipmentSlot.entries) clone.setItemSlot(slot, player.getItemBySlot(slot).copy())
                            clone
                        } else mobs.getOrPut(preview.id) {
                            val id = Identifier.tryParse(preview.id)
                            if (id != null && preview.id.contains(':')) BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null)?.let { gg.floyd.utils.ClientPreviewEntities.create(it, level) } as? LivingEntity
                            else level.entitiesForRendering().filterIsInstance<LivingEntity>().firstOrNull { it.name.string.equals(preview.id, true) }
                        } ?: continue
                        val size = if (preview.kind == "cone" || preview.kind == "esp" || preview.kind == "mobesp") ((bottom-t) / 2.9f).toInt()
                            else (min(r-l, bottom-t) / (maxOf(entity.bbHeight, entity.bbWidth) * 1.35f)).toInt().coerceAtLeast(1)
                        InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, l, t, r, bottom, size, .0625f, (l+r)/2f, (t+bottom)/2f, entity)
                        guiState.forEachPictureInPicture {
                            if (it is net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState) {
                                it.renderState().nameTag = null
                                it.renderState().scoreText = null
                                it.renderState().outlineColor = 0
                            }
                        }
                    }
                }
                rendered += "${preview.kind}:${preview.id}"
            } finally { graphics.disableScissor() }
            if (preview.kind != "block") flushEntities()
        }
        lastRendered = rendered
    }
}

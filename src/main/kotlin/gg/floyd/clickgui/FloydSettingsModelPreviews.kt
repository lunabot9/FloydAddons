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
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import org.joml.Quaternionf
import org.joml.Vector3f

@Composable internal fun FloydModelIcon(id: String, mob: Boolean) = NativePreview(if (mob) "mob" else "block", id, Modifier.size(28.dp))
@Composable internal fun FloydEspModelPreview(modifier: Modifier) = NativePreview("esp", "player", modifier)
@Composable internal fun FloydMobEspModelPreview(modifier: Modifier) = NativePreview("mobesp", "minecraft:zombie", modifier)
@Composable internal fun NativePreview(kind: String, id: String, modifier: Modifier) {
    val key = remember(kind, id) { Any() }
    DisposableEffect(key) { onDispose { FloydSettingsModelPreviews.remove(key) } }
    val window = androidx.compose.ui.platform.LocalWindowInfo.current
    Box(modifier.onGloballyPositioned {
        FloydSettingsModelPreviews.place(key, kind, id, it.boundsInWindow(), window.containerSize)
    })
}

/** Submit native items/entities after Compose, at its clipped on-screen coordinates. */
object FloydSettingsModelPreviews {
    private data class Preview(val kind: String, val id: String, val bounds: Rect, val viewport: androidx.compose.ui.unit.IntSize)
    private val previews = linkedMapOf<Any, Preview>()
    private var visiblePreviews: List<Preview>? = null
    private val mobs = hashMapOf<String, LivingEntity?>()
    private var cachedLevel: Any? = null
    private var previewScale = 0
    private var armorTick = Int.MIN_VALUE
    private var armorShown = false
    private var appearancePlayer: RemotePlayer? = null
    private var espPlayer: RemotePlayer? = null
    private var renderingEsp = false
    private var renderingMobEsp = false
    private var espBlits = 0L
    private var espTextureSize = ""
    private var lastRendered = emptyList<String>()
    private val guiState = GuiRenderState()
    private var guiRenderer: GuiRenderer? = null
    internal fun place(key: Any, kind: String, id: String, bounds: Rect, viewport: androidx.compose.ui.unit.IntSize) {
        val preview = Preview(kind, id, bounds, viewport)
        if (previews[key] == preview) return
        previews[key] = preview
        visiblePreviews = null
    }
    internal fun remove(key: Any) { previews.remove(key); visiblePreviews = null }
    @JvmStatic fun editingCone(id: Int) = isAppearanceEntity(id) && AppearanceEditor.module == "Cone Hat"
    @JvmStatic fun editingBasePlayer(id: Int) = isAppearanceEntity(id) && AppearanceEditor.module != "Player Model"
    @JvmStatic fun isAppearanceEntity(id: Int): Boolean = appearancePlayer?.id == id && mc.screen is FloydSettingsScreen
    fun state(): Map<String, Any?> = mapOf("rendered" to lastRendered, "conePreview" to lastRendered.contains("appearance:Cone Hat"),
        "previewArmor" to appearancePlayer?.let { player ->
            EquipmentSlot.entries.filter { !player.getItemBySlot(it).isEmpty }.map { it.name }
        },
        "previewScale" to previewScale,
        "emptyHands" to appearancePlayer?.let { it.mainHandItem.isEmpty && it.offhandItem.isEmpty },
        "appearance" to AppearanceEditor.state(), "elevation" to AppearanceEditor.elevation,
        "espPreview" to lastRendered.contains("esp:player"),
        "mobEspPreview" to lastRendered.contains("mobesp:minecraft:zombie"),
        "mobEspPreviewColor" to gg.floyd.features.impl.render.FloydMobEsp.previewColor(),
        "espBlits" to espBlits,
        "espTextureSize" to espTextureSize,
        "espColor" to gg.floyd.features.impl.render.FloydPlayerEsp.outlineColor(),
        "espColorPicker" to FloydEspColorVisualizer.state(),
        "bounds" to previews.values.map { mapOf("kind" to it.kind, "id" to it.id, "x" to it.bounds.left, "y" to it.bounds.top, "w" to it.bounds.width, "h" to it.bounds.height) })
    private fun releaseAppearance() {
        appearancePlayer?.let { gg.floyd.features.impl.cosmetic.VanillaMobPlayerModel.releasePreview(it) }
        armorTick = Int.MIN_VALUE
        appearancePlayer = null
    }
    fun close() {
        guiRenderer?.close(); guiRenderer = null; lastRendered = emptyList()
        mobs.clear(); releaseAppearance(); espPlayer = null; cachedLevel = null
    }
    @JvmStatic fun renderAfterCompose() {
        if (mc.screen !is FloydSettingsScreen) {
            if (guiRenderer != null) close()
            return
        }
        if (previews.isEmpty()) {
            lastRendered = emptyList()
            return
        }
        val renderer = guiRenderer ?: createRenderer().also { guiRenderer = it }
        val graphics = GuiGraphicsExtractor(mc, guiState, 0, 0)
        // The vanilla entity PIP owns one texture. Flush each entity before another can overwrite it.
        try { render(graphics) { flush(renderer) } }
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
        if (cachedLevel !== mc.level) { cachedLevel = mc.level; mobs.clear(); releaseAppearance(); espPlayer = null }
        var pendingBlocks = false
        val rendered = mutableListOf<String>()
        graphics.nextStratum()
        val frame = visiblePreviews ?: previews.values.toList().also { visiblePreviews = it }
        for (preview in frame) {
            renderingMobEsp = preview.kind == "mobesp"
            renderingEsp = preview.kind == "esp" || renderingMobEsp
            val b = preview.bounds
            if (b.width < 4 || b.height < 4) continue
            // Compose positions can be in logical points on Retina. Convert each axis
            // from the layout viewport directly to Minecraft GUI coordinates.
            val viewport = preview.viewport
            if (viewport.width <= 0 || viewport.height <= 0) continue
            val sx = mc.window.guiScaledWidth.toFloat() / viewport.width
            val sy = mc.window.guiScaledHeight.toFloat() / viewport.height
            val l = (b.left * sx).toInt(); val t = (b.top * sy).toInt()
            val r = (b.right * sx).toInt(); val bottom = (b.bottom * sy).toInt()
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
                    "mob", "appearance", "esp", "mobesp" -> {
                        val level = mc.level ?: continue
                        val entity = if (preview.kind == "esp") {
                            val player = mc.player ?: continue
                            val clone = espPlayer ?: gg.floyd.utils.ClientPreviewEntities.assignId(RemotePlayer(level, player.gameProfile)).also { espPlayer = it }
                            for (slot in EquipmentSlot.entries) {
                                val stack = player.getItemBySlot(slot)
                                if (!ItemStack.matches(clone.getItemBySlot(slot), stack)) clone.setItemSlot(slot, stack.copy())
                            }
                            clone
                        } else if (preview.kind == "appearance") {
                            val player = mc.player ?: continue
                            val clone = appearancePlayer ?: gg.floyd.utils.ClientPreviewEntities.assignId(RemotePlayer(level, player.gameProfile)).also { appearancePlayer = it }
                            // Keep the preview in its neutral pose, independent of either held item.
                            if (armorTick != player.tickCount || armorShown != AppearanceEditor.showArmor) {
                                armorTick = player.tickCount
                                armorShown = AppearanceEditor.showArmor
                                for (slot in EquipmentSlot.entries) {
                                    if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) continue
                                    val stack = if (armorShown) player.getItemBySlot(slot) else ItemStack.EMPTY
                                    if (!ItemStack.matches(clone.getItemBySlot(slot), stack)) clone.setItemSlot(slot, stack.copy())
                                }
                            }
                            gg.floyd.features.impl.cosmetic.VanillaMobPlayerModel.previewEntityFor(clone)
                        } else mobs.getOrPut(preview.id) {
                            val id = Identifier.tryParse(preview.id)
                            if (id != null && preview.id.contains(':')) BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null)?.let { gg.floyd.utils.ClientPreviewEntities.create(it, level) } as? LivingEntity
                            else level.entitiesForRendering().filterIsInstance<LivingEntity>().firstOrNull { it.name.string.equals(preview.id, true) }
                        } ?: continue
                        var offset = .0625f
                        val size = if (preview.kind == "appearance") {
                            val scales = gg.floyd.features.impl.cosmetic.FloydPlayerSize
                            val scaled = entity === appearancePlayer && scales.shouldScale(entity.id)
                            val y = if (scaled) kotlin.math.abs(scales.scaleY) else 1f
                            val xz = if (scaled) maxOf(kotlin.math.abs(scales.scaleX), kotlin.math.abs(scales.scaleZ)) else 1f
                            val cone = gg.floyd.features.impl.cosmetic.FloydConeHat
                            val extra = if (preview.id == "Player Model") .8f else if (cone.isSharedActiveFor(entity.id)) cone.height - cone.yOffset - .5f else .8f
                            offset = (1.85f + extra.coerceAtLeast(.4f)) * y / 2f - entity.bbHeight / 2f
                            // Use one camera for the player and every replacement, with a common floor.
                            val base = min((bottom-t) / maxOf(3.25f, (1.95f + extra) * y + .2f),
                                (r-l) / maxOf(2.3f, 1.9f * xz))
                            previewScale = (base * AppearanceEditor.zoom).toInt().coerceAtLeast(1)
                            previewScale
                        } else if (preview.kind == "esp" || preview.kind == "mobesp") ((bottom-t) / 2.9f).toInt()
                            else (min(r-l, bottom-t) / (maxOf(entity.bbHeight, entity.bbWidth) * 1.35f)).toInt().coerceAtLeast(1)
                        if (preview.kind == "appearance") {
                            // Vanilla cursor tracking limits pitch to about 31 degrees. Rotate the
                            // entire model around its center instead, keeping the head neutral.
                            val state = mc.entityRenderDispatcher.getRenderer(entity).createRenderState(entity, 1f)
                            state.shadowPieces.clear()
                            if (state is LivingEntityRenderState) {
                                if (entity !== appearancePlayer) {
                                    gg.floyd.features.impl.cosmetic.VanillaMobPlayerModel.onEntityStateExtracted(entity, state)
                                }
                                state.boundingBoxHeight /= state.scale
                                state.boundingBoxWidth /= state.scale
                                state.scale = 1f
                                state.bodyRot = 180f + AppearanceEditor.yaw
                                state.yRot = 0f
                                state.xRot = 0f
                            }
                            val pitch = Quaternionf().rotationX(-Math.toRadians(AppearanceEditor.elevation.toDouble()).toFloat())
                            val rotation = Quaternionf().rotationZ(Math.PI.toFloat()).mul(pitch)
                            val pivot = rotation.transform(Vector3f(0f, -(entity.bbHeight / 2 + offset), 0f))
                            graphics.entity(state, size.toFloat(), pivot,
                                rotation, pitch, l, t, r, bottom)
                        } else {
                            InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, l, t, r, bottom, size, offset, (l+r)/2f, (t+bottom)/2f, entity)
                        }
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
            pendingBlocks = preview.kind == "block"
            if (!pendingBlocks) flushEntities()
        }
        if (pendingBlocks) flushEntities()
        lastRendered = rendered
    }
}

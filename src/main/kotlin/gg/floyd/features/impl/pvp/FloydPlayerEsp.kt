package gg.floyd.features.impl.pvp


import gg.floyd.clickgui.settings.impl.ActionSetting
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.ColorSetting
import gg.floyd.clickgui.settings.impl.NumberSetting
import gg.floyd.clickgui.settings.impl.SelectorSetting
import gg.floyd.events.RenderEvent
import gg.floyd.events.core.on
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.impl.misc.FloydCompatibility
import gg.floyd.features.impl.render.FloydPanelStyle
import gg.floyd.utils.Colors
import gg.floyd.utils.RealPlayerFilter
import gg.floyd.utils.modMessage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import gg.floyd.utils.render.HudPanel
import gg.floyd.utils.render.ItemStateRenderer.Companion.drawItemStack
import gg.floyd.utils.render.ItemStateRenderer.Companion.drawItemWorld
import gg.floyd.utils.ui.rendering.NVGPIPRenderer
import gg.floyd.utils.ui.rendering.NVGRenderer
import gg.floyd.utils.render.RoundRectPIPRenderer
import gg.floyd.utils.render.WorldToScreen
import gg.floyd.utils.render.drawTracerFan
import gg.floyd.utils.render.drawWireFrameBox
import gg.floyd.utils.renderBoundingBox
import gg.floyd.utils.renderPos
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.drawString
import net.minecraft.client.gui.renderItem
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * ESP scoped to other players. Shows health and equipped items either as an
 * over-head world overlay, a movable HUD list, both, or none. "All players" is
 * the natural scope: enabling the module = `/fa stalk all`.
 */
object FloydPlayerEsp : Module(
    name = "Player ESP",
    category = Category.PVP,
    description = "Highlights other players with health and equipped items (world overlay and/or HUD list).",
) {
    // 0 = Overhead, 1 = HUD List, 2 = Both, 3 = None
    private val display by SelectorSetting("Display", "Overhead", listOf("Overhead", "HUD List", "Both", "None"), desc = "How other players are shown.")
    private val color by ColorSetting("Color", Colors.ACCENT.copy(), desc = "ESP color (toggle chroma inside the picker).")
    private val highlight by SelectorSetting("Highlight", "Outline", listOf("Outline", "Box", "None"), desc = "Model silhouette outline, bounding box, or no highlight. Independent of the health/equipment display.")
    val sharedOutlineLook = SelectorSetting("Outline Look", "Glow", listOf("Soft", "Crisp", "Glow"), desc = "Shared Player/Mob ESP outline style. Each target keeps its own ESP color.")
    val sharedGlowStrength = NumberSetting("Glow Strength", 1.0f, 0.0f, 3.0f, 0.1f, desc = "Shared Player/Mob ESP glow brightness and spread.")
    private val outlineLook by sharedOutlineLook
    private val glowStrength by sharedGlowStrength
    private val tracers by BooleanSetting("Tracers", false, desc = "Draws a tracer line to each player.")
    private val showHealth by BooleanSetting("Show Health", true, desc = "Shows each player's health.")
    private val showEquipment by BooleanSetting("Show Equipment", true, desc = "Shows each player's equipped item icons.")
    private val realPlayersOnly by BooleanSetting("Real Players Only", true, desc = "Hides server-faked NPC \"players\" (command holograms, decorated names) that aren't in the tab player list.")

    // Overhead nameplate: a panel pinned a fixed distance above the head that scales with distance
    // exactly like the ESP box (it is a physical, constant-world-size object — like a real nametag).
    // Background, corner radius, border width and padding come from the global FloydPanelStyle; only
    // the optional "Border = ESP Color" override is kept here so the nameplate border can track the
    // ESP color instead of the global panel border.
    private val overheadScale by NumberSetting("Overhead Scale", 1.0f, 0.25f, 5.0f, 0.05f, desc = "Multiplier on the overhead nameplate's world size. It still shrinks with distance like a real nametag.")
    private val borderIsEspColor by BooleanSetting("Border = ESP Color", true, desc = "Use the ESP color for the overhead nameplate border instead of the global panel border.")

    // Helmet, chestplate, leggings, boots, main hand, off hand.
    private val equipmentSlots = arrayOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET,
        EquipmentSlot.MAINHAND,
        EquipmentSlot.OFFHAND,
    )

    private const val HEART = "❤"
    private const val ICON_SIZE = 16
    private const val ICON_SPACING = 18

    // Overhead nameplate tuning (local font-px; the GPU perspective scales the world billboard):
    private const val OVERHEAD_ICON_GAP = 2          // gap between equipment icons on the single row
    private const val OVERHEAD_TEXT_ICON_GAP = 4     // gap between the health text and the first icon
    // World height above the player's bounding box where the plate's bottom edge floats (above the nametag).
    private const val OVERHEAD_ANCHOR_OFFSET = 0.6
    // Fixed world size of one local font-pixel (vanilla nametag 1/40 == 0.025; renderQueuedTexts uses the
    // same). [overheadScale] multiplies it. NO per-frame/per-player scaling, smoothing, quantize or easing —
    // pure GPU perspective sizes the billboard, so it is correct on the FIRST frame a player appears (this
    // is the entire fix for "starts huge then shrinks").
    private const val OVERHEAD_WORLD_PX = 0.025f

    private val stalkAllAction by ActionSetting("Stalk All Players", desc = "Toggles Player ESP for all players (same as /fa stalk all).") {
        val on = stalkAll()
        modMessage(if (on) "Player ESP: stalking all players" else "Player ESP: stopped")
    }

    private val listHud by HUD("Player ESP List", "Movable list of nearby players, their health and gear.", true, 12, 60, 1f) { example ->
        drawPlayerList(example)
    }

    init {
        on<RenderEvent.Extract> {
            if (!enabled) return@on
            if (mc.player == null) return@on
            val others = otherPlayers()
            if (others.isEmpty()) return@on
            for (other in others) {
                val c = color
                if (highlight == 1) drawWireFrameBox(other.renderBoundingBox, c, thickness = 1.5f, depth = false)
            }
            if (tracers) {
                val targets = ArrayList<Vec3>(others.size)
                for (other in others) {
                    targets.add(other.renderPos.add(0.0, other.bbHeight / 2.0, 0.0))
                }
                drawTracerFan(targets, color, thickness = 1.5f, depth = false, mirrorBehindCamera = true)
            }
        }
    }

    private fun otherPlayers(): List<AbstractClientPlayer> {
        val self = mc.player ?: return emptyList()
        return mc.level?.players()?.filter {
            it !== self && !it.isSpectator && (!realPlayersOnly || RealPlayerFilter.isRealPlayer(it))
        } ?: emptyList()
    }

    /** Use the same eligibility for the model mask, boxes, tracers and nameplates. */
    @JvmStatic
    fun shouldOutline(entity: net.minecraft.world.entity.Entity): Boolean =
        enabled && highlight == 0 && entity is AbstractClientPlayer && entity !== mc.player &&
            !entity.isSpectator && (!realPlayersOnly || RealPlayerFilter.isRealPlayer(entity))

    @JvmStatic
    fun outlineColor(): Int = color.rgba

    @JvmStatic
    fun usesOutline(): Boolean = enabled && highlight == 0

    @JvmStatic
    fun outlineEffect(): String = when (outlineLook) { 1 -> "player_outline_crisp"; 2 -> "player_outline_glow"; else -> "player_outline" }

    @JvmStatic fun glowStrength(): Float = glowStrength

    @JvmStatic
    fun replacesNameTag(entity: net.minecraft.world.entity.Entity): Boolean =
        enabled && (display == 0 || display == 2) && (showHealth || showEquipment) &&
            !gg.floyd.features.impl.render.FloydMobEsp.isStarTarget(entity) &&
            entity is AbstractClientPlayer && entity !== mc.player && !entity.isSpectator &&
            (!realPlayersOnly || RealPlayerFilter.isRealPlayer(entity)) &&
            mc.player?.let { entity.distanceToSqr(it) <= 64.0 * 64.0 } == true

    private val skyBlockLevelPrefix = Regex("(?:\\[\\d{1,4}\\]|^\\d{1,4}\\s)")
    internal fun nameSource(display: String, tab: String?): Int =
        if (!skyBlockLevelPrefix.containsMatchIn(display) && tab != null && skyBlockLevelPrefix.containsMatchIn(tab)) 1 else 0

    private fun overheadName(player: AbstractClientPlayer): Component {
        val display = player.displayName
        val tab = mc.connection?.getPlayerInfo(player.uuid)?.tabListDisplayName
        return if (nameSource(display.string, tab?.string) == 1) tab!! else display
    }

    private val overheadNames = linkedSetOf<String>()
    private var overheadQueuedPlayers = 0
    private var overheadQueuedItems = 0
    private var overheadQueuedAt = 0L
    private var overheadPath = "none"

    private fun beginOverhead(path: String) {
        overheadNames.clear()
        overheadQueuedPlayers = 0; overheadQueuedItems = 0
        overheadQueuedAt = System.currentTimeMillis(); overheadPath = path
    }

    private fun equipmentOf(player: net.minecraft.world.entity.LivingEntity): List<ItemStack> =
        equipmentSlots.map { player.getItemBySlot(it) }

    /** Enables/disables the all-players ESP. Returns the new enabled state. */
    fun stalkAll(): Boolean {
        toggle()
        return enabled
    }

    /**
     * WORLD-SPACE billboard overhead, drawn from RenderUtils' RenderEvent.Last (END_MAIN) pass with the
     * world PoseStack + camera + camera rotation — the same basis renderQueuedTexts billboards nametag
     * text with. The plate is a constant-world-size object over each player; pure GPU perspective sizes it,
     * so a freshly-appearing player draws at the steady size on its FIRST frame (no "starts huge"). There is
     * no screen projection, pxPerBlock, smoothing, quantize or easing anywhere — only the fixed world S.
     */
    fun renderOverheadBillboard(pose: PoseStack, camera: Vec3, cameraRotation: Quaternionf, bufferSource: MultiBufferSource.BufferSource) {
        if (FloydCompatibility.shouldUseSafeHudLayer()) return
        beginOverhead(if (mc.screen != null) "hidden by screen" else "world")
        if (mc.screen != null || mc.options.hideGui) return
        if (!enabled) return
        if (display != 0 && display != 2) return
        if (!showHealth && !showEquipment) return
        val self = mc.player ?: return

        // Equipment icons are real item models drawn through the vanilla item path, which depth-tests
        // against the world — so they'd vanish behind any block between you and the player, while the
        // rounded plate (no-depth SDF) and the health text (see-through) sit on top. Clear the main depth
        // once here so the icons composite on top of the plate like the rest of it. Safe: the first-person
        // hand renders after this (END_MAIN) and always draws on top regardless of prior depth.
        if (showEquipment) {
            mc.mainRenderTarget.depthTexture?.let { depth ->
                //? if >=26.2 {
                /*RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(depth, 0.0)
                *///?} else {
                RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(depth, 1.0)
                //?}
            }
        }

        // Farthest-first so a nearer plate composits on top of a farther one when they overlap.
        for (player in otherPlayers().sortedByDescending { it.distanceToSqr(self) }) {
            if (gg.floyd.features.impl.render.FloydMobEsp.isStarTarget(player)) continue
            if (player.distanceToSqr(self) > 64.0 * 64.0) continue
            val anchor = player.renderPos.add(0.0, player.bbHeight + OVERHEAD_ANCHOR_OFFSET, 0.0)
            drawOverheadBillboard(pose, player, anchor, camera, cameraRotation, bufferSource)
            overheadQueuedPlayers++
            if (showEquipment) overheadQueuedItems += equipmentOf(player).count { !it.isEmpty }
        }
    }

    /**
     * Safe-HUD compatibility path for mods like SkyHanni: project the overhead plate into screen space and
     * draw it on the normal HUD layer instead of the shared END_MAIN world-overlay pass.
     */
    fun renderOverheadOnHudLayer(graphics: GuiGraphics) {
        if (!FloydCompatibility.shouldUseSafeHudLayer()) return
        beginOverhead(if (mc.screen != null) "hidden by screen" else "deferred HUD")
        if (mc.screen != null || mc.options.hideGui) return
        if (!enabled) return
        if (display != 0 && display != 2) return
        if (!showHealth && !showEquipment) return
        val self = mc.player ?: return
        for (player in otherPlayers().sortedByDescending { it.distanceToSqr(self) }) {
            if (gg.floyd.features.impl.render.FloydMobEsp.isStarTarget(player)) continue
            if (player.distanceToSqr(self) > 64.0 * 64.0) continue
            val anchor = player.renderPos.add(0.0, player.bbHeight + OVERHEAD_ANCHOR_OFFSET, 0.0)
            val screen = WorldToScreen.project(anchor) ?: continue
            val worldBlockScale = WorldToScreen.screenScale(anchor) ?: continue
            val localPx = worldBlockScale * OVERHEAD_WORLD_PX * overheadScale
            if (!localPx.isFinite() || localPx <= 0f) continue
            drawOverheadProjected(graphics, player, anchor, screen.x, screen.y, localPx)
            overheadQueuedPlayers++
            if (showEquipment) overheadQueuedItems += equipmentOf(player).count { !it.isEmpty }
        }
    }

    private fun drawOverheadBillboard(
        pose: PoseStack, player: AbstractClientPlayer, anchor: Vec3, camera: Vec3, cameraRotation: Quaternionf,
        bufferSource: MultiBufferSource.BufferSource
    ) {
        val target = FloydPanelStyle.PanelTarget.ESP_OVERHEAD
        // The overhead is a COMPACT floating nameplate, not a full HUD panel. The shared panel-style
        // padding/radius are tuned for big screen panels (scoreboard/inventory) and look chunky/over-padded
        // on this small world plate, so halve them here for a tighter nameplate (clamped to a sane minimum).
        val pad = (FloydPanelStyle.paddingFor(target) / 2).coerceAtLeast(1)
        val hpText = if (showHealth) "$HEART ${player.health.toInt()}" else null
        val hpWidth = hpText?.let { mc.font.width(it) } ?: 0
        val items = if (showEquipment) equipmentOf(player).filter { !it.isEmpty } else emptyList()

        val dims = overheadDimensions(hpWidth, items.size, pad, mc.font.lineHeight)
        if (dims.panelWidth <= 0) return
        val name = overheadName(player)
        val nameWidth = mc.font.width(name) + pad * 2
        val nameHeight = mc.font.lineHeight + pad * 2
        val nameGap = 3
        overheadNames.add(name.string)

        val s = OVERHEAD_WORLD_PX * overheadScale

        // Billboard BASIS = world PoseStack (identity model) . translate(anchor-camera) . rotate(camRot)
        // . scale(s,-s,s). After this 1 local unit == 1 font-px, +x screen-right, +y screen-DOWN, origin ==
        // anchor. Identical recipe to RenderUtils.renderQueuedTexts.
        val basis = Matrix4f(pose.last().pose())
            .translate((anchor.x - camera.x).toFloat(), (anchor.y - camera.y).toFloat(), (anchor.z - camera.z).toFloat())
            .rotate(cameraRotation)
            .scale(s, -s, s)

        // The health text below billboards correctly because mc.font bakes `basis` into its vertices and
        // then bufferSource.endBatch() multiplies by RenderSystem.getModelViewMatrix() (the world camera
        // VIEW rotation) at flush time. The rect (drawWorld sets DynamicTransforms.ModelViewMat directly)
        // and the item icons (drawItemWorld pushes the modelview to identity) DON'T get that view matrix
        // applied for free, so they were missing the camera rotation and swam around the camera. Fold the
        // same view matrix into their transforms up front so all three share one world transform: this is
        // the matrix the text's flush applies, captured once here.
        //? if >=26.2 {
        /*val viewBasis = Matrix4f(basis)
        *///?} else {
        val viewBasis = Matrix4f(RenderSystem.getModelViewMatrix()).mul(basis)
        //?}

        // Local panel rect: bottom edge on the anchor -> top-left = (-w/2, -h).
        val left = (-dims.panelWidth / 2).toFloat()
        val top = (-dims.panelHeight).toFloat()

        val fill = FloydPanelStyle.fillColorFor(target)
        // "Border = ESP Color" tints with this player's ESP color (honouring chroma); else the global panel
        // border, seeded by the (stable) world anchor so adjacent plates animate out of phase.
        val border = if (borderIsEspColor) HudPanel.monochrome(outlineColor())
            else HudPanel.panelBorderColors(target, anchor.x.toInt(), anchor.z.toInt())
        val radius = (FloydPanelStyle.cornerRadiusFor(target) / 2f).coerceAtLeast(1f)
        // Thinner border too — the full HUD border width reads as a heavy, chunky outline on the small plate.
        val outline = FloydPanelStyle.borderWidthFor(target).let {
            if (borderIsEspColor) (it / 2f).coerceAtLeast(1f) else if (it <= 0) 0f else (it / 2f).coerceAtLeast(1f)
        }

        // 1) Rounded panel + border (world MVP = view×basis translated to the rect's local top-left).
        RoundRectPIPRenderer.drawWorld(
            Matrix4f(viewBasis).translate(left, top, 0f),
            dims.panelWidth.toFloat(), dims.panelHeight.toFloat(),
            fill, fill, fill, fill,
            radius, radius, radius, radius,
            border.topLeft, border.topRight, border.bottomRight, border.bottomLeft,
            outline
        )

        //? if >=26.2 {
        /*gg.floyd.utils.render.SubmitNodeRenderScope.flush()
        *///?}

        val nameLeft = -nameWidth / 2f
        val nameTop = top - nameHeight - nameGap
        RoundRectPIPRenderer.drawWorld(Matrix4f(viewBasis).translate(nameLeft, nameTop, 0f),
            nameWidth.toFloat(), nameHeight.toFloat(), fill, fill, fill, fill,
            radius, radius, radius, radius, border.topLeft, border.topRight, border.bottomRight, border.bottomLeft, outline)
        //? if >=26.2 {
        /*gg.floyd.utils.render.SubmitNodeRenderScope.flush()
        val namePose = PoseStack()
        namePose.mulPose(basis)
        bufferSource.submitText(namePose, nameLeft + pad, nameTop + pad, name.visualOrderText,
            true, Font.DisplayMode.SEE_THROUGH, LightTexture.FULL_BRIGHT, -1, 0, 0)
        gg.floyd.utils.render.SubmitNodeRenderScope.flush()
        *///?} else {
        mc.font.drawInBatch(name, nameLeft + pad, nameTop + pad, -1, true,
            basis, bufferSource, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT)
        bufferSource.endBatch()
        //?}

        // ---- Content row (font-px local space, +y DOWN; the basis -y flip already matches glyph layout). ----
        val rowHeight = if (items.isNotEmpty()) ICON_SIZE else mc.font.lineHeight
        val rowTop = top + pad

        // 2) Heart + health text — same recipe as renderQueuedTexts. mc.font keeps the heart glyph.
        if (hpText != null) {
            val tyLocal = rowTop + (rowHeight - mc.font.lineHeight) / 2f
            //? if >=26.2 {
            /*val textPose = PoseStack()
            textPose.mulPose(basis)
            bufferSource.submitText(
                textPose, left + pad, tyLocal,
                net.minecraft.network.chat.Component.literal(hpText).visualOrderText,
                true, Font.DisplayMode.SEE_THROUGH, LightTexture.FULL_BRIGHT,
                Colors.MINECRAFT_RED.rgba, 0, 0,
            )
            gg.floyd.utils.render.SubmitNodeRenderScope.flush()
            *///?} else {
            mc.font.drawInBatch(
                hpText, left + pad, tyLocal, Colors.MINECRAFT_RED.rgba, true,
                basis, bufferSource, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT
            )
            bufferSource.endBatch()   // composit this plate's text immediately over its own rect
            //?}
        }

        // 3) Equipment icons — each centered in an ICON_SIZE local box, under the same basis. The
        //    scale(+,-,+) inside drawItemWorld's MVP undoes the basis -y flip so the item is upright.
        if (items.isNotEmpty()) {
            val gapAfterText = if (hpText != null) OVERHEAD_TEXT_ICON_GAP else 0
            var cxLocal = left + pad + hpWidth + gapAfterText
            val iconTopLocal = rowTop + (rowHeight - ICON_SIZE) / 2f
            for (stack in items) {
                val iconMv = Matrix4f(viewBasis)
                    .translate(cxLocal + ICON_SIZE / 2f, iconTopLocal + ICON_SIZE / 2f, 0f)
                    .scale(ICON_SIZE.toFloat(), -ICON_SIZE.toFloat(), ICON_SIZE.toFloat())
                drawItemWorld(stack, iconMv)
                cxLocal += ICON_SIZE + OVERHEAD_ICON_GAP
            }
        }
    }

    internal data class OverheadAppearance(val name: Component, val showHealth: Boolean, val showEquipment: Boolean,
                                            val borderMatches: Boolean, val color: Int)

    internal fun drawOverheadProjected(graphics: GuiGraphics, player: net.minecraft.world.entity.LivingEntity, anchor: Vec3, anchorX: Float, anchorY: Float, requestedScale: Float, appearance: OverheadAppearance? = null) {
        val displayHealth = appearance?.showHealth ?: showHealth
        val displayEquipment = appearance?.showEquipment ?: showEquipment
        val borderMatches = appearance?.borderMatches ?: borderIsEspColor
        val espColor = appearance?.color ?: outlineColor()
        val target = FloydPanelStyle.PanelTarget.ESP_OVERHEAD
        val pad = (FloydPanelStyle.paddingFor(target) / 2).coerceAtLeast(1)
        val hpText = if (displayHealth) "$HEART ${player.health.toInt()}" else null
        val hpWidth = hpText?.let { mc.font.width(it) } ?: 0
        val items = if (displayEquipment) equipmentOf(player).filter { !it.isEmpty } else emptyList()

        val dims = overheadDimensions(hpWidth, items.size, pad, mc.font.lineHeight)
        if (dims.panelWidth <= 0) return
        val name = appearance?.name ?: overheadName(player as AbstractClientPlayer)
        val nameWidth = mc.font.width(name) + pad * 2
        val nameHeight = mc.font.lineHeight + pad * 2
        val nameGap = 3
        if (appearance == null) overheadNames.add(name.string)

        val localPx = projectedOverheadScale(requestedScale, maxOf(dims.panelWidth, nameWidth), mc.window.guiScaledWidth) ?: return
        val left = anchorX - dims.panelWidth * localPx / 2f
        val top = anchorY - dims.panelHeight * localPx
        if (!left.isFinite() || !top.isFinite() || left > mc.window.guiScaledWidth || top - (nameHeight + nameGap) * localPx > mc.window.guiScaledHeight ||
            left + dims.panelWidth * localPx < 0 || top + dims.panelHeight * localPx < 0) return

        val fill = FloydPanelStyle.fillColorFor(target)
        val border = if (borderMatches) HudPanel.monochrome(espColor)
        else HudPanel.panelBorderColors(target, anchor.x.toInt(), anchor.z.toInt())
        val radius = (FloydPanelStyle.cornerRadiusFor(target) / 2f).coerceAtLeast(1f)
        val outline = FloydPanelStyle.borderWidthFor(target).let {
            if (borderMatches) (it / 2f).coerceAtLeast(1f) else if (it <= 0) 0f else (it / 2f).coerceAtLeast(1f)
        }

        // Queue every element into GuiGraphics. Immediate GL draws during extraction are
        // erased by the subsequent world/GUI render, especially with SkyHanni installed.
        graphics.pose().pushMatrix()
        try {
            graphics.pose().translate(left, top)
            graphics.pose().scale(localPx, localPx)
            // Use the regular antialiased NanoVG panel renderer, with the exact same ARGB
            // snapshot supplied to the entity silhouette (including alpha/chroma/fade).
            drawOverheadPanel(graphics, dims.panelWidth, dims.panelHeight, radius, outline, fill, border.topLeft)

            graphics.pose().pushMatrix()
            try {
                graphics.pose().translate((dims.panelWidth - nameWidth) / 2f, -(nameHeight + nameGap).toFloat())
                drawOverheadPanel(graphics, nameWidth, nameHeight, radius, outline, fill, border.topLeft)
                graphics.drawString(mc.font, name, pad, pad, 0xFFFFFFFF.toInt(), true)
            } finally { graphics.pose().popMatrix() }

            val rowHeight = if (items.isNotEmpty()) ICON_SIZE else mc.font.lineHeight
            val rowTop = pad.toFloat()

            if (hpText != null) {
                val tyLocal = rowTop + (rowHeight - mc.font.lineHeight) / 2f
                graphics.drawString(mc.font, hpText, pad, tyLocal.toInt(), Colors.MINECRAFT_RED.rgba, true)
            }

            if (items.isNotEmpty()) {
                val gapAfterText = if (hpText != null) OVERHEAD_TEXT_ICON_GAP else 0
                var cxLocal = pad + hpWidth + gapAfterText
                val iconTopLocal = rowTop + (rowHeight - ICON_SIZE) / 2f
                for (stack in items) {
                    graphics.renderItem(stack, cxLocal, iconTopLocal.toInt())
                    cxLocal += ICON_SIZE + OVERHEAD_ICON_GAP
                }
            }
        } finally { graphics.pose().popMatrix() }
    }

    private fun drawOverheadPanel(graphics: GuiGraphics, width: Int, height: Int, radius: Float,
                                  borderWidth: Float, fill: Int, border: Int) {
        val pixelsPerGuiUnit = mc.window.guiScale.toFloat() / NVGRenderer.devicePixelRatio()
        NVGPIPRenderer.draw(graphics, 0, 0, width, height,
            renderScaleMultiplier = pixelsPerGuiUnit, localCoordinates = true, outerPadding = 1) {
            NVGRenderer.rect(0f, 0f, width.toFloat(), height.toFloat(), fill, radius)
            if (borderWidth > 0f) {
                val inset = borderWidth / 2f
                NVGRenderer.hollowRect(inset, inset, width - borderWidth, height - borderWidth,
                    borderWidth, border, (radius - inset).coerceAtLeast(0f))
            }
        }
    }

    /** A camera-plane crossing must never produce an unbounded HUD texture or item transform. */
    internal fun projectedOverheadScale(requested: Float, width: Int, viewportWidth: Int): Float? {
        if (!requested.isFinite() || requested <= 0f || width <= 0 || viewportWidth <= 0) return null
        return minOf(requested, viewportWidth * .5f / width)
    }

    /** Single-row panel dimensions (local px) for the overhead plate. Pure for layout testing. */
    internal fun overheadDimensions(hpWidth: Int, iconCount: Int, padding: Int, fontLineHeight: Int): OverheadDimensions {
        val gap = if (hpWidth > 0 && iconCount > 0) OVERHEAD_TEXT_ICON_GAP else 0
        val iconsWidth = if (iconCount <= 0) 0 else iconCount * ICON_SIZE + (iconCount - 1) * OVERHEAD_ICON_GAP
        val contentWidth = hpWidth + gap + iconsWidth
        if (contentWidth <= 0) return OverheadDimensions(0, 0)
        val rowHeight = if (iconCount > 0) ICON_SIZE else fontLineHeight
        return OverheadDimensions(contentWidth + padding * 2, rowHeight + padding * 2)
    }

    internal data class OverheadDimensions(val panelWidth: Int, val panelHeight: Int)

    private fun GuiGraphics.drawPlayerList(example: Boolean): Pair<Int, Int> {
        if (!enabled || (display != 1 && display != 2)) return 0 to 0
        val self = mc.player
        val players = if (example || self == null) emptyList()
        else otherPlayers().sortedBy { it.distanceToSqr(self) }.take(12)

        val rowH = 22
        val width = 200
        val rows = if (players.isEmpty()) 1 else players.size
        val height = rows * rowH + 4

        fill(0, 0, width, height, 0x90000000.toInt())
        fill(0, 0, 2, height, color.rgba)

        if (players.isEmpty()) {
            drawString(mc.font, "Player ESP — no players", 6, height / 2 - 4, color.rgba, true)
            return width to height
        }

        var y = 2
        for (p in players) {
            drawString(mc.font, p.name.string, 6, y, 0xFFFFFFFF.toInt(), true)

            // Heart + health number.
            val health = "$HEART ${p.health.toInt()}"
            drawString(mc.font, health, 6, y + 10, Colors.MINECRAFT_RED.rgba, true)

            // The SAME six equipment icons as the overhead entry, right-aligned.
            val items = equipmentOf(p)
            var ax = width - 4 - ICON_SIZE
            for (i in items.indices.reversed()) {
                val piece = items[i]
                if (!piece.isEmpty) {
                    pose().pushMatrix()
                    pose().translate(ax.toFloat(), (y + 2).toFloat())
                    drawItemStack(piece, 0, 0)
                    pose().popMatrix()
                }
                ax -= ICON_SPACING
            }
            y += rowH
        }
        return width to height
    }

    fun state(): Map<String, Any?> = mapOf(
        "enabled" to enabled,
        "display" to display,
        "highlight" to listOf("Outline", "Box", "None")[highlight],
        "outlineLook" to listOf("Soft", "Crisp", "Glow")[outlineLook],
        "glowStrength" to glowStrength,
        "overheadBorderRenderer" to "NanoVG",
        "overheadBorderMatchesEsp" to borderIsEspColor,
        "overheadBorderArgb" to if (borderIsEspColor) outlineColor() else null,
        "outlineArgb" to outlineColor(),
        "showHealth" to showHealth,
        "showEquipment" to showEquipment,
        "overhead" to mapOf("path" to overheadPath, "players" to overheadQueuedPlayers, "items" to overheadQueuedItems, "names" to overheadNames.toList(), "ageMs" to (System.currentTimeMillis() - overheadQueuedAt)),
        "realPlayersOnly" to realPlayersOnly,
        "playerCount" to otherPlayers().size,
        "outlineCount" to (mc.level?.players()?.count { shouldOutline(it) } ?: 0)
    )
}

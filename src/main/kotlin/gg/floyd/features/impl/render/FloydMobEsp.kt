package gg.floyd.features.impl.render

import gg.floyd.clickgui.settings.impl.SelectorSetting
import gg.floyd.clickgui.settings.impl.NumberSetting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.drawString
import net.minecraft.client.gui.renderItem
import net.minecraft.world.entity.EquipmentSlot
import gg.floyd.utils.render.WorldToScreen
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.ColorSetting
import gg.floyd.clickgui.settings.impl.ExtendedSearchableListSetting
import gg.floyd.clickgui.settings.impl.KeybindSetting
import gg.floyd.clickgui.settings.impl.MapSetting
import gg.floyd.events.RenderEvent
import gg.floyd.events.TickEvent
import gg.floyd.events.core.on
import gg.floyd.clickgui.settings.AlwaysActive
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.impl.hiders.FloydHideOthersSlayerBosses
import gg.floyd.features.ModuleManager
import gg.floyd.utils.ChromaCache
import gg.floyd.utils.Color
import gg.floyd.utils.Colors
import gg.floyd.utils.Identifiers
import gg.floyd.utils.render.drawTracerFan
import gg.floyd.utils.render.drawWireFrameBox
import gg.floyd.utils.render.drawText
import gg.floyd.utils.renderBoundingBox
import gg.floyd.utils.renderPos
import gg.floyd.utils.modMessage
import gg.floyd.utils.moduleToggle
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.resources.Identifier
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern
import org.lwjgl.glfw.GLFW

@AlwaysActive
object FloydMobEsp : Module(
    name = "Mob ESP",
    category = Category.RENDER,
    description = "Highlights filtered mobs with silhouettes, tracers, names, health and equipment."
) {
    val tracers by BooleanSetting("Tracers", false, desc = "Draws mob ESP tracers.")
    private val legacyHitboxes by BooleanSetting("Hitboxes", false, desc = "Legacy box preference.").hide()
    private val highlight by SelectorSetting("Highlight", "Outline", listOf("Outline", "Box", "None"), desc = "Highlights the mob silhouette, its bounding box, or neither.")
    val hitboxes get() = highlight == 1
    private val outlineLook by FloydPlayerEsp.sharedOutlineLook
    private val glowStrength by FloydPlayerEsp.sharedGlowStrength
    private val display by SelectorSetting("Display", "Overhead", listOf("Overhead", "HUD List", "Both", "None"), desc = "Where matched mobs' names, health and equipment are shown.")
    private val showHealth by BooleanSetting("Show Health", true, desc = "Shows matched mobs' health.")
    private val showEquipment by BooleanSetting("Show Equipment", true, desc = "Shows equipped armor and held items when the mob has them.")
    private val overheadScale by NumberSetting("Overhead Scale", 1f, .25f, 5f, .05f, desc = "Scale of the overhead name and equipment panels.")
    private val borderIsEspColor by BooleanSetting("Border = ESP Color", true, desc = "Match each mob's panel border to its resolved filter color.")
    private var overheadPlayers = 0
    private var overheadItems = 0
    private val overheadNames = arrayListOf<String>()
    private val listHud by HUD("Mob ESP List", "Movable list of matching mobs, health and gear.", false, 12, 100, 1f) { example -> drawMobList(example) }

    val starMobs by BooleanSetting("Star Mobs", false, desc = "Highlights starred mob labels and nearby mobs.")
    private val toggleKey by KeybindSetting("Toggle Mob ESP", GLFW.GLFW_KEY_UNKNOWN, desc = "Floyd Mob ESP toggle key.").onPress {
        toggle()
        if (ClickGUIModule.enableNotification) moduleToggle(name, enabled)
    }
    private val defaultColor by ColorSetting("Default ESP Color", Colors.ACCENT.copy(), desc = "Default color for silhouettes, tracers, boxes, and matching panel borders.")
    private val stalkColor by ColorSetting("Tracer Color", Colors.ACCENT.copy(), desc = "Color for the stalk tracer (toggle chroma inside the picker).")
    // One searchable multi-select list covering both name and type filters. An option containing
    // ':' is treated as a type id (e.g. "minecraft:zombie"); anything else is a free-text name
    // filter. Selection, colors and persistence stay in the hidden MapSettings below.
    private val mobFilterList by ExtendedSearchableListSetting(
        "Mob Filters",
        optionsProvider = { filterListOptions() },
        selectedProvider = { activeNameFilters() + activeTypeFilters() },
        onToggle = { id -> toggleFilter(id) },
        desc = "Search nearby mobs + every vanilla mob type; click to toggle a filter, right-click to set its color.",
        displayNameProvider = { if (it.contains(':')) Identifiers.friendlyName(it) else it },
        // Mob icons aren't readily available as flat textures; reserve a gray placeholder box.
        iconProvider = null,
        colorProvider = { filterHex(it) },
        onColorChange = { id, hex -> setFilterColor(id, hex) },
        onAltClick = { addLookedAtTypeFilter() },
        onClearAll = {
            clearFilters()
            ModuleManager.saveConfigurations()
        },
        showActionsRow = true,
    )
    private val nameFilters by MapSetting("Name Filters", mutableMapOf<String, Boolean>()).hide()
    private val typeFilters by MapSetting("Type Filters", mutableMapOf<String, Boolean>()).hide()
    private val nameFilterColors by MapSetting("Name Filter Colors", mutableMapOf<String, String>()).hide()
    private val typeFilterColors by MapSetting("Type Filter Colors", mutableMapOf<String, String>()).hide()
    private val rawEntries = mutableListOf<MutableMap<String, String>>()
    private val allEntityTypeIds by lazy { BuiltInRegistries.ENTITY_TYPE.keySet().map { it.toString() }.sorted() }
    // Cache the nearby-entity scan + full registry for the unified list so it isn't rebuilt (with an
    // entity walk) every frame. Unions active name filters so already-selected names stay visible.
    private var cachedFilterOptions: List<String> = emptyList()
    private var cachedFilterOptionsMs = 0L
    private fun filterListOptions(): List<String> {
        val now = System.currentTimeMillis()
        if (cachedFilterOptions.isEmpty() || now - cachedFilterOptionsMs > 500L) {
            cachedFilterOptions = (nameFilterIds() + nearbyNameSuggestions() +
                typeFilterIds() + nearbyTypeSuggestions() + allEntityTypeIds).distinct()
            cachedFilterOptionsMs = now
        }
        return cachedFilterOptions
    }

    /** Adds/removes [id] as a type filter when it looks like a registry id, else as a name filter. */
    private fun toggleFilter(id: String) {
        if (id.contains(':')) {
            if (id in typeFilterIds()) removeTypeFilter(id) else addTypeFilter(id)
        } else {
            if (id.lowercase(Locale.ROOT) in activeNameFilters()) removeNameFilter(id) else addNameFilter(id)
        }
        ModuleManager.saveConfigurations()
    }

    /** The 6-digit hex for [id]'s filter color, or null when it uses the default color (no swatch). */
    private fun filterHex(id: String): String? {
        val encoded = if (id.contains(':')) typeFilterColors[id.lowercase(Locale.ROOT)]
        else nameFilterColors[nameFilterColorKey(id)]
        return encoded?.let(::decodeColor)?.hex
    }

    private fun setFilterColor(id: String, hex: String) {
        runCatching {
            if (id.contains(':')) setTypeFilterColor(id, hex, chroma = false)
            else setNameFilterColor(id, hex, chroma = false)
        }
        ModuleManager.saveConfigurations()
    }

    private val armorStandToMob = mutableMapOf<Int, Int>()
    private val matchedArmorStandIds = mutableSetOf<Int>()
    private val resolvedMobIds = mutableSetOf<Int>()
    private val resolvedMobNames = mutableMapOf<Int, String>()
    private val renderTargetIds = mutableSetOf<Int>()
    private val npcNameCache = mutableMapOf<Int, String>()
    private val npcArmorStandIds = mutableSetOf<Int>()
    @Volatile private var tabListNames: Set<String> = emptySet()
    private var lastTabListRefreshMs = 0L
    private var scanCooldown = 0
    private var stalkTarget = ""
    private val tracerRenderHits = AtomicLong()
    private val hitboxRenderHits = AtomicLong()
    private val matchedRenderHits = AtomicLong()
    private val stalkRenderHits = AtomicLong()
    private var debugLabelsExpireMs = 0L

    init {
        on<TickEvent.ClientEnd> {
            if (enabled && hasFilters() && (mc.level == null || mc.player == null)) reloadRuntimeCaches()
        }

        on<TickEvent.End> {
            if (enabled && hasFilters()) scanNpcNames()
        }

        // Fabric-level (fires regardless of module enabled state): drop everything that pins
        // Entity/Level objects when the world goes away — the reusable renderTargetsScratch
        // otherwise holds the last frame's entities (and through them the dead ClientLevel)
        // until the module next renders in a new world.
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            renderTargetsScratch.clear()
            colorCache.clear()
            clearResolvedTargets()
        }

        on<RenderEvent.Extract> {
            val level = mc.level ?: return@on
            val player = mc.player ?: return@on
            if (player.isRemoved) return@on

            drawStalkTracer()

            if (!enabled) return@on

            if (++scanCooldown >= 10) {
                scanCooldown = 0
                scanTargets()
            }

            if (debugLabelsActive()) drawDebugLabels()

            val tracerTargetsByColor = if (tracers) linkedMapOf<Int, MutableList<net.minecraft.world.phys.Vec3>>() else null
            drawNametagEsp(level, tracerTargetsByColor)
            for (entity in level.entitiesForRendering()) {
                if (!shouldRenderDirectEntity(entity, player)) continue
                matchedRenderHits.incrementAndGet()
                val color = colorFor(entity)
                if (tracers) {
                    tracerRenderHits.incrementAndGet()
                    tracerTargetsByColor?.getOrPut(color.rgba) { ArrayList() }
                        ?.add(entity.renderPos.add(0.0, entity.bbHeight / 2.0, 0.0))
                }
                if (hitboxes) {
                    hitboxRenderHits.incrementAndGet()
                    drawWireFrameBox(entity.renderBoundingBox, color, thickness = 2f, depth = false)
                }
            }
            tracerTargetsByColor?.forEach { (rgba, targets) ->
                drawTracerFan(targets, Color(rgba), thickness = 2f, depth = false, mirrorBehindCamera = true)
            }
        }
    }

    @JvmStatic fun usesOutline(): Boolean = (enabled && highlight == 0) || SvenSolver.active()
    @JvmStatic fun shouldOutline(entity: Entity): Boolean = SvenSolver.marks(entity) ||
        enabled && highlight == 0 && entity is LivingEntity &&
        !entity.isRemoved && !entity.isSpectator && mc.player?.let { shouldRenderDirectEntity(entity, it) } == true
    @JvmStatic fun outlineColor(entity: Entity): Int =
        if (!enabled && SvenSolver.marks(entity)) (filterColorFor(entity)?.toColor() ?: defaultColor).rgba else colorFor(entity).rgba
    @JvmStatic fun previewColor(): Int = defaultColor.rgba
    @JvmStatic fun replacesNameTag(entity: Entity): Boolean {
        if (!enabled || (display != 0 && display != 2) || (!showHealth && !showEquipment)) return false
        val mob = if (entity is ArmorStand) armorStandToMob[entity.id]?.let { mc.level?.getEntity(it) } else entity
        return mob is LivingEntity && !isStarTarget(mob) && mc.player?.let {
            mob.distanceToSqr(it) <= 64.0 * 64.0 && shouldRenderDirectEntity(mob, it)
        } == true
    }

    private fun displayName(entity: LivingEntity): net.minecraft.network.chat.Component =
        armorStandToMob.entries.firstOrNull { it.value == entity.id }?.key?.let { mc.level?.getEntity(it)?.displayName }
            ?: entity.displayName

    private fun matchingMobs(): List<LivingEntity> {
        val player = mc.player ?: return emptyList()
        return mc.level?.entitiesForRendering()?.filterIsInstance<LivingEntity>()?.filter {
            !it.isRemoved && !it.isSpectator && !isStarTarget(it) && it.distanceToSqr(player) <= 64.0 * 64.0 && shouldRenderDirectEntity(it, player)
        }?.sortedByDescending { it.distanceToSqr(player) } ?: emptyList()
    }

    fun renderOverhead(graphics: GuiGraphics) {
        overheadPlayers = 0; overheadItems = 0; overheadNames.clear()
        if (mc.screen != null || mc.options.hideGui) return
        if (!enabled || (display != 0 && display != 2) || (!showHealth && !showEquipment)) return
        for (mob in matchingMobs()) {
            val anchor = mob.renderPos.add(0.0, mob.bbHeight + .6, 0.0)
            val screen = WorldToScreen.project(anchor) ?: continue
            val scale = WorldToScreen.screenScale(anchor)?.times(.025f * overheadScale) ?: continue
            if (!scale.isFinite() || scale <= 0f) continue
            val name = displayName(mob)
            FloydPlayerEsp.drawOverheadProjected(graphics, mob, anchor, screen.x, screen.y, scale,
                FloydPlayerEsp.OverheadAppearance(name, showHealth, showEquipment, borderIsEspColor, colorFor(mob).rgba))
            overheadPlayers++; overheadNames.add(name.string)
            if (showEquipment) overheadItems += equipmentSlots.count { !mob.getItemBySlot(it).isEmpty }
        }
    }

    private val equipmentSlots = arrayOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
        EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)
    private fun GuiGraphics.drawMobList(example: Boolean): Pair<Int, Int> {
        if (!enabled || (display != 1 && display != 2)) return 0 to 0
        val mobs = if (example) emptyList() else matchingMobs().reversed().take(12)
        val height = maxOf(1, mobs.size) * 30 + 6
        fill(0, 0, 230, height, 0x90000000.toInt())
        if (mobs.isEmpty()) drawString(mc.font, "Mob ESP — no matching mobs", 5, 6, defaultColor.rgba, true)
        for ((index, mob) in mobs.withIndex()) {
            val y = 3 + index * 30
            drawString(mc.font, displayName(mob), 5, y, colorFor(mob).rgba, true)
            var x = 5
            if (showHealth) { drawString(mc.font, "❤ ${mob.health.toInt()}", x, y + 12, Colors.MINECRAFT_RED.rgba, true); x += 50 }
            if (showEquipment) for (slot in equipmentSlots) {
                val stack = mob.getItemBySlot(slot)
                if (!stack.isEmpty) { renderItem(stack, x, y + 11); x += 18 }
            }
        }
        return 230 to height
    }

    private fun shouldRenderDirectEntity(entity: Entity, player: Player): Boolean {
        if (FloydHideOthersSlayerBosses.shouldHide(entity)) return false
        if (entity === player || entity is ArmorStand || isRealPlayer(entity)) return false
        return resolvedMobIds.contains(entity.id) || matchesNameFilter(entity) || matchesTypeFilter(entity)
    }

    private fun RenderEvent.Extract.drawNametagEsp(
        level: net.minecraft.client.multiplayer.ClientLevel,
        tracerTargetsByColor: MutableMap<Int, MutableList<net.minecraft.world.phys.Vec3>>?
    ) {
        for (label in level.entitiesForRendering().filterIsInstance<ArmorStand>()) {
            if (FloydHideOthersSlayerBosses.shouldHide(label)) continue
            val isStar = starMobs && (
                isStarMobLabelText(label.name.string) || isStarMobLabelText(label.displayName.string)
                )
            val isFilteredName = matchesNameFilter(label)
            if (!isStar && !isFilteredName) continue
            val color = if (isFilteredName) filterColorFor(label)?.toColor() ?: defaultColor else defaultColor
            val box = starNametagBox(label.x, label.y, label.z)
            matchedRenderHits.incrementAndGet()
            if (tracers) {
                tracerRenderHits.incrementAndGet()
                tracerTargetsByColor?.getOrPut(color.rgba) { ArrayList() }
                    ?.add(box.center)
            }
            if (hitboxes) {
                hitboxRenderHits.incrementAndGet()
                drawWireFrameBox(box, color, thickness = 2f, depth = false)
            }
        }
    }

    internal fun starNametagBox(x: Double, labelY: Double, z: Double): AABB = AABB(
        x - STAR_NAMETAG_BOX_HALF_WIDTH,
        labelY - STAR_NAMETAG_BOX_HEIGHT,
        z - STAR_NAMETAG_BOX_HALF_WIDTH,
        x + STAR_NAMETAG_BOX_HALF_WIDTH,
        labelY,
        z + STAR_NAMETAG_BOX_HALF_WIDTH
    )

    override fun onDisable() {
        // Release entity/level pins and per-entity caches; rebuilt on the first scan after re-enable.
        renderTargetsScratch.clear()
        colorCache.clear()
        clearResolvedTargets()
        super.onDisable()
    }

    private fun scanTargets() {
        // Scan-cadence refresh of the per-frame caches: colors re-resolve at most every 10 frames
        // (covers renames/filter edits), and the filter-set safety net recomputes.
        colorCache.clear()
        filterCachesValid = false
        val level = mc.level ?: return clearResolvedTargets()
        if (!hasFilters()) return clearResolvedTargets()

        // Hypixel spawns a dungeon mob immediately before its nameplate armor stand. In crowded
        // rooms several labels can occupy the same coordinates (and some are offset by a block),
        // so a spatial-only lookup cannot reliably distinguish the owning mobs. Prefer the live
        // base-id -> label-id relationship and use a one-to-one spatial fallback for other servers.
        armorStandToMob.clear()
        resolvedMobIds.clear()
        resolvedMobNames.clear()

        val labels = level.entitiesForRendering()
            .filterIsInstance<ArmorStand>()
            .filter { isStarMobLabel(it) || matchesNameFilter(it) }
            .toList()
        val entities = level.entitiesForRendering()
            .filterIsInstance<LivingEntity>()
            .filterNot { it is ArmorStand || it === mc.player || isRealPlayer(it) }
            .toList()
        val entitiesById = entities.associateBy(Entity::getId)
        val claimedMobIds = mutableSetOf<Int>()
        val unmatchedLabels = ArrayList<ArmorStand>()

        for (label in labels) {
            val direct = entitiesById[starLabelBaseEntityId(label.id)]
            if (direct != null && isNearArmorStandLabel(direct, label) && claimedMobIds.add(direct.id)) {
                pairArmorStandLabel(label, direct)
            } else {
                unmatchedLabels.add(label)
            }
        }

        for (label in unmatchedLabels) {
            val nearest = entities
                .asSequence()
                .filterNot { claimedMobIds.contains(it.id) }
                .filter { isNearArmorStandLabel(it, label) }
                .minByOrNull { horizontalDistanceSqr(it, label) }
                ?: continue
            claimedMobIds.add(nearest.id)
            pairArmorStandLabel(label, nearest)
        }

        matchedArmorStandIds.clear()
        matchedArmorStandIds.addAll(armorStandToMob.keys)

        renderTargetIds.clear()
        for (entity in level.entitiesForRendering()) {
            if (entity === mc.player) continue
            if (matches(entity)) renderTargetIds.add(entity.id)
        }
    }

    private fun hasFilters(): Boolean =
        activeNameFilters().isNotEmpty() || activeTypeFilters().isNotEmpty() || starMobs

    // Reusable per-frame target list — the old mapNotNull/filterNot/mapTo chain allocated three
    // collections + boxed ids EVERY frame. Render-thread-only; consumed within the Extract pass.
    private val renderTargetsScratch = ArrayList<Entity>()

    private fun renderTargets(level: net.minecraft.client.multiplayer.ClientLevel): List<Entity> {
        renderTargetsScratch.clear()
        if (renderTargetIds.isEmpty()) return renderTargetsScratch
        val ids = renderTargetIds.iterator()
        while (ids.hasNext()) {
            val entity = level.getEntity(ids.next())
            if (entity == null || entity.isRemoved) ids.remove() else renderTargetsScratch.add(entity)
        }
        return renderTargetsScratch
    }

    private fun matches(entity: Entity): Boolean {
        if (isRealPlayer(entity)) return false
        if (resolvedMobIds.contains(entity.id)) return true
        if (entity is ArmorStand) return false
        if (entity is Player && starMobs && playerMobNames.contains(strippedName(entity).lowercase(Locale.ROOT))) return true
        return matchesNameFilter(entity) || matchesTypeFilter(entity)
    }

    private fun matchesNameFilter(entity: Entity): Boolean {
        val names = entityNames(entity)
        return activeNameFilters().any { filter -> names.any { it.contains(filter) } }
    }

    private fun matchesTypeFilter(entity: Entity): Boolean {
        val id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString().lowercase(Locale.ROOT)
        return activeTypeFilters().contains(id)
    }

    private fun isStarMobLabel(entity: Entity): Boolean =
        starMobs && (
            isStarMobLabelText(entity.name.string) ||
                isStarMobLabelText(entity.displayName.string) ||
                entity.customName?.string?.let(::isStarMobLabelText) == true
            )

    /** Star-mob ESP only adds geometry; it never adds name, health or equipment panels. */
    fun isStarTarget(entity: Entity): Boolean = starMobs &&
        (isStarMobLabel(entity) || resolvedMobNames[entity.id]?.let(::isStarMobLabelText) == true)

    private fun pairArmorStandLabel(label: ArmorStand, mob: LivingEntity) {
        armorStandToMob[label.id] = mob.id
        resolvedMobIds.add(mob.id)
        resolvedMobNames[mob.id] = strippedName(label).lowercase(Locale.ROOT)
    }

    internal fun isStarMobLabelText(text: String): Boolean {
        val stripped = stripFormatting(text).lowercase(Locale.ROOT)
        return hasStar(stripped) || knownMinibossNames.any { stripped.contains(it) }
    }

    private fun hasStar(text: String): Boolean = text.contains(STAR_MOB_MARKER)

    // Filter sets cached — the rebuild (filterValues + map + toSet = three allocations) used to run
    // per matched entity per frame inside colorFor. Invalidated at the single mutation choke point
    // (reparseRawEntries) and recomputed at scan cadence as a safety net for any missed path.
    private var cachedActiveNameFilters: Set<String> = emptySet()
    private var cachedActiveTypeFilters: Set<String> = emptySet()
    private var filterCachesValid = false

    private fun ensureFilterCaches() {
        if (filterCachesValid) return
        cachedActiveNameFilters = nameFilters.filterValues { it }.keys.map { it.lowercase(Locale.ROOT) }.toSet()
        cachedActiveTypeFilters = typeFilters.filterValues { it }.keys.map { it.lowercase(Locale.ROOT) }.toSet()
        filterCachesValid = true
    }

    private fun activeNameFilters(): Set<String> {
        ensureFilterCaches()
        return cachedActiveNameFilters
    }

    private fun findNameFilterKey(name: String): String? =
        nameFilters.keys.firstOrNull { it.equals(name, ignoreCase = true) }

    private fun nameFilterColorKey(name: String): String =
        name.lowercase(Locale.ROOT)

    private fun activeTypeFilters(): Set<String> {
        ensureFilterCaches()
        return cachedActiveTypeFilters
    }

    fun nameFilterIds(): Set<String> =
        nameFilters.filterValues { it }.keys.toSortedSet(String.CASE_INSENSITIVE_ORDER)

    fun typeFilterIds(): Set<String> = activeTypeFilters().toSortedSet()

    fun nearbyNameSuggestions(): List<String> {
        val suggestions = nearbySuggestions()["names"]
        return (suggestions as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    }

    fun nearbyTypeSuggestions(): List<String> {
        val suggestions = nearbySuggestions()["types"]
        return (suggestions as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    }

    fun addNameFilter(name: String): Boolean {
        rawEntries.add(linkedMapOf("name" to name))
        reparseRawEntries()
        return true
    }

    fun validUserNameFilter(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Name filter cannot be blank.")
        return trimmed
    }

    fun removeNameFilter(name: String): Boolean {
        val removed = rawEntries.removeIf { entry ->
            entry.containsKey("name") && entry["name"]?.equals(name, ignoreCase = true) == true
        }
        if (removed) reparseRawEntries()
        return removed
    }

    fun addTypeFilter(id: String): Boolean {
        rawEntries.add(linkedMapOf("mob" to id.lowercase(Locale.ROOT)))
        reparseRawEntries()
        return true
    }

    fun validTypeFilterId(id: String): String {
        val normalized = id.lowercase(Locale.ROOT)
        return Identifier.tryParse(normalized)?.toString()
            ?: throw IllegalArgumentException("Invalid entity type ID: $id")
    }

    fun removeTypeFilter(id: String): Boolean {
        val key = id.lowercase(Locale.ROOT)
        val removed = rawEntries.removeIf { entry ->
            entry.containsKey("mob") && entry["mob"]?.equals(key, ignoreCase = true) == true
        }
        if (removed) reparseRawEntries()
        return removed
    }

    fun removeUserTypeFilter(id: String): Boolean =
        removeTypeFilter(validTypeFilterId(id))

    fun clearFilters() {
        filterCachesValid = false
        colorCache.clear()
        rawEntries.clear()
        nameFilters.clear()
        typeFilters.clear()
        nameFilterColors.clear()
        typeFilterColors.clear()
        clearResolvedTargets()
        resolvedMobNames.clear()
        npcNameCache.clear()
        npcArmorStandIds.clear()
    }

    // Resolved color per entity id, refreshed at scan cadence (10 frames) — filterColorFor walks
    // Component-flattened names + regex stripping and used to run per matched entity per FRAME.
    private val colorCache = it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Color>()

    private fun colorFor(entity: Entity): Color {
        colorCache.get(entity.id)?.let { return it }
        val resolved = filterColorFor(entity)?.toColor() ?: defaultColor
        colorCache.put(entity.id, resolved)
        return resolved
    }

    fun setNameFilterColor(name: String, hexColor: String, chroma: Boolean): Boolean {
        val key = findNameFilterKey(name) ?: return false
        if (nameFilters[key] != true) return false
        val color = parseHexColor(hexColor) ?: throw IllegalArgumentException("Expected hex color like #55FF55 or 55FF55.")
        for (entry in rawEntries) {
            val value = entry["name"] ?: entry["mob"]
            if (value != null && value.equals(name, ignoreCase = true)) {
                entry["color"] = "#$color"
                entry["chroma"] = chroma.toString()
                break
            }
        }
        reparseRawEntries()
        return true
    }

    fun setTypeFilterColor(id: String, hexColor: String, chroma: Boolean): Boolean {
        val key = id.lowercase(Locale.ROOT)
        if (typeFilters[key] != true) return false
        val color = parseHexColor(hexColor) ?: throw IllegalArgumentException("Expected hex color like #55FF55 or 55FF55.")
        for (entry in rawEntries) {
            val value = entry["mob"] ?: entry["name"]
            if (value != null && value.equals(key, ignoreCase = true)) {
                entry["color"] = "#$color"
                entry["chroma"] = chroma.toString()
                break
            }
        }
        reparseRawEntries()
        return true
    }

    fun setUserTypeFilterColor(id: String, hexColor: String, chroma: Boolean): Boolean =
        setTypeFilterColor(validTypeFilterId(id), hexColor, chroma)

    fun colorSummaryForName(name: String): String = colorSummary(nameFilterColors[nameFilterColorKey(name)])

    fun colorSummaryForType(id: String): String = colorSummary(typeFilterColors[id.lowercase(Locale.ROOT)])

    fun filterListSummary(): String {
        val starMobsState = if (starMobs) "ON" else "OFF"
        return buildString {
            appendLine("--- Mob ESP Filters ---")
            if (nameFilterIds().isEmpty() && typeFilterIds().isEmpty()) {
                appendLine("No filters configured.")
            } else {
                for (name in nameFilterIds()) appendLine("name: $name")
                for (type in typeFilterIds()) appendLine("type: $type")
            }
            append("Star mobs: $starMobsState")
        }
    }

    fun toggleSummary(): String =
        if (enabled) {
            "Mob ESP enabled (${nameFilterIds().size} names, ${typeFilterIds().size} types)"
        } else {
            "Mob ESP disabled"
        }

    fun stalk(name: String) {
        stalkTarget = name.trim()
    }

    fun stopStalk(): String? {
        val previous = stalkTarget.takeIf { it.isNotBlank() }
        stalkTarget = ""
        return previous
    }

    fun stalkEnabled(): Boolean = stalkTarget.isNotBlank()

    fun stalkTarget(): String = stalkTarget

    fun reloadRuntimeCaches() {
        clearResolvedTargets()
        npcNameCache.clear()
        npcArmorStandIds.clear()
        scanCooldown = 0
    }

    private fun clearResolvedTargets() {
        armorStandToMob.clear()
        matchedArmorStandIds.clear()
        resolvedMobIds.clear()
        resolvedMobNames.clear()
        renderTargetIds.clear()
    }

    fun state(): Map<String, Any?> {
        val level = mc.level
        val player = mc.player
        val matchedNearby = if (level != null && player != null) {
            level.entitiesForRendering()
                .filter { it !== player && it.distanceToSqr(player) <= 2500.0 && matches(it) }
                .map(::describeEntityMatch)
                .take(24)
                .toList()
        } else emptyList()

        return mapOf(
            "enabled" to enabled,
            "tracers" to tracers,
            "highlight" to listOf("Outline", "Box", "None")[highlight],
            "outlineLook" to listOf("Soft", "Crisp", "Glow")[outlineLook],
            "glowStrength" to glowStrength,
            "display" to display,
            "showHealth" to showHealth,
            "showEquipment" to showEquipment,
            "overhead" to mapOf("count" to overheadPlayers, "items" to overheadItems, "names" to overheadNames.toList()),
            "outlineCount" to (level?.entitiesForRendering()?.count { shouldOutline(it) } ?: 0),
            "starTargetCount" to (level?.entitiesForRendering()?.count { it !is ArmorStand && isStarTarget(it) } ?: 0),
            "hitboxes" to hitboxes,
            "starMobs" to starMobs,
            "nameFilters" to nameFilterIds().toList(),
            "typeFilters" to typeFilterIds().toList(),
            "filterColors" to mapOf(
                "names" to nameFilterIds().associateWith(::colorSummaryForName),
                "types" to typeFilterIds().associateWith(::colorSummaryForType)
            ),
            "nearbySuggestions" to nearbySuggestions(),
            "resolvedMobCount" to resolvedMobIds.size,
            "matchedArmorStandCount" to matchedArmorStandIds.size,
            "npcCacheCount" to npcNameCache.size,
            "debugLabelsActive" to debugLabelsActive(),
            "stalkEnabled" to stalkEnabled(),
            "stalkTarget" to stalkTarget,
            "settings" to mapOf(
                "defaultChroma" to defaultColor.chroma,
                "stalkChroma" to stalkColor.chroma
            ),
            "nearbyMatched" to matchedNearby,
            "renderHits" to mapOf(
                "matched" to matchedRenderHits.get(),
                "tracers" to tracerRenderHits.get(),
                "hitboxes" to hitboxRenderHits.get(),
                "stalk" to stalkRenderHits.get()
            )
        )
    }

    fun loadSidecarEntries(entries: List<Map<String, String>>) {
        rawEntries.clear()
        rawEntries.addAll(entries.map { LinkedHashMap(it) })
        reparseRawEntries()
    }

    fun sidecarEntries(): List<Map<String, String>> =
        rawEntries.map { LinkedHashMap(it) }

    private fun reparseRawEntries() {
        filterCachesValid = false
        colorCache.clear()
        nameFilters.clear()
        typeFilters.clear()
        nameFilterColors.clear()
        typeFilterColors.clear()

        for (entry in rawEntries) {
            entry["name"]?.let { name ->
                nameFilters[name] = true
                entry["color"]?.let { color ->
                    nameFilterColors[nameFilterColorKey(name)] = sidecarEncodedColor(color, "true".equals(entry["chroma"], ignoreCase = true))
                }
            }
            entry["mob"]?.let { type ->
                val normalized = type.lowercase(Locale.ROOT)
                typeFilters[normalized] = true
                entry["color"]?.let { color ->
                    typeFilterColors[normalized] = sidecarEncodedColor(color, "true".equals(entry["chroma"], ignoreCase = true))
                }
            }
        }
    }

    fun debugSummary(): String {
        val level = runCatching { mc.level }.getOrNull()
        val player = runCatching { mc.player }.getOrNull()
        val nearby = if (level != null && player != null) {
            level.entitiesForRendering().count { it !== player && it.distanceToSqr(player) <= 2500.0 }
        } else 0
        return buildString {
            appendLine("--- Mob ESP Debug --- (in-world labels for 10s)")
            appendLine("Enabled: $enabled HasFilters: ${hasFilters()}")
            appendLine("Names: ${nameFilterIds()} Types: ${typeFilterIds()}")
            appendLine("Resolved mobs: ${resolvedMobIds.size}")
            appendLine("NPC cache: ${npcNameCache.size}")
            append("Nearby entities <=50 blocks: $nearby")
        }
    }

    fun reloadSummary(): String = "Mob ESP config reloaded"

    fun enableDebugLabels(nowMillis: Long = System.currentTimeMillis(), durationMs: Long = 10_000L) {
        debugLabelsExpireMs = nowMillis + durationMs
    }

    fun debugLabelsActive(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val active = debugLabelsExpireMs > nowMillis
        if (!active) debugLabelsExpireMs = 0L
        return active
    }

    fun knownMinibossNameIds(): Set<String> = knownMinibossNames

    fun cachedNpcNameFor(entity: Entity): String? = npcNameCache[entity.id]

    /** Adds a name filter for the entity under the crosshair. Returns the added name, or null. */
    fun addLookedAtNameFilter(): String? {
        val target = lookedAtFilterTarget() ?: return null
        val name = suggestedName(target) ?: return null
        addNameFilter(name)
        ModuleManager.saveConfigurations()
        return name
    }

    /** Adds a type filter for the entity under the crosshair. Returns the added type id, or null. */
    fun addLookedAtTypeFilter(): String? {
        val target = lookedAtFilterTarget() ?: return null
        val type = entityTypeId(target)
        addTypeFilter(type)
        ModuleManager.saveConfigurations()
        return type
    }

    private fun RenderEvent.Extract.drawStalkTracer() {
        val targetName = stalkTarget.takeIf { it.isNotBlank() } ?: return
        val target = mc.level?.players()?.firstOrNull { it.name.string.equals(targetName, ignoreCase = true) } ?: return
        stalkRenderHits.incrementAndGet()
        drawTracerFan(
            listOf(target.renderPos.add(0.0, target.bbHeight / 2.0, 0.0)),
            stalkColor,
            thickness = 2f,
            depth = false,
            mirrorBehindCamera = true
        )
    }

    private fun RenderEvent.Extract.drawDebugLabels() {
        val level = mc.level ?: return
        val player = mc.player ?: return
        if (activeNameFilters().isEmpty() && activeTypeFilters().isEmpty()) return

        for (entity in level.entitiesForRendering()) {
            if (entity === player || entity.distanceToSqr(player) > 2500.0) continue
            val label = debugLabelFor(entity)
            val distance = kotlin.math.sqrt(entity.distanceToSqr(player)).toFloat()
            drawText(label, entity.renderPos.add(0.0, entity.bbHeight + 0.5, 0.0), kotlin.math.max(1.0f, distance / 10f), false)
        }
    }

    private fun describeEntityMatch(entity: Entity): Map<String, Any?> {
        val typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString().lowercase(Locale.ROOT)
        val names = entityNames(entity)
        return mapOf(
            "id" to entity.id,
            "type" to typeId,
            "name" to entity.name.string,
            "displayName" to entity.displayName.string,
            "matchedByType" to activeTypeFilters().contains(typeId),
            "matchedByName" to activeNameFilters().any { filter -> names.any { it.contains(filter) } },
            "resolvedName" to resolvedMobNames[entity.id]
        )
    }

    private fun debugLabelFor(entity: Entity): String {
        val typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString().lowercase(Locale.ROOT)
        return buildString {
            append(typeId)
            append(" | ")
            append(stripFormatting(entity.name.string))
            npcNameCache[entity.id]?.let { append(" | npc=").append(it) }
            if (entity is ArmorStand && matchedArmorStandIds.contains(entity.id)) append(" AS-PAIRED")
            resolvedMobNames[entity.id]?.let { append(" | from=").append(it) }
            if (matches(entity)) append(" MATCH")
        }
    }

    private fun nearbySuggestions(): Map<String, Any?> {
        val level = mc.level
        val player = mc.player
        if (level == null || player == null) return mapOf(
            "names" to emptyList<String>(),
            "types" to emptyList<String>(),
            "lookedAt" to null
        )

        val activeNames = activeNameFilters()
        val activeTypes = activeTypeFilters()
        val names = linkedSetOf<String>()
        val types = linkedSetOf<String>()
        for (entity in level.entitiesForRendering()) {
            if (entity === player || isRealPlayer(entity)) continue
            suggestedName(entity)?.lowercase(Locale.ROOT)?.takeIf { it !in activeNames }?.let(names::add)
            entityTypeId(entity).takeIf { it !in activeTypes }?.let(types::add)
        }

        return mapOf(
            "names" to names.sorted().take(32),
            "types" to types.sorted().take(32),
            "lookedAt" to lookedAtFilterTarget()?.let {
                mapOf(
                    "id" to it.id,
                    "name" to (suggestedName(it) ?: it.name.string),
                    "type" to entityTypeId(it)
                )
            }
        )
    }

    private fun lookedAtFilterTarget(): Entity? {
        val hit = mc.hitResult as? EntityHitResult ?: return null
        val entity = hit.entity
        return entity.takeUnless { it === mc.player || isRealPlayer(it) }
    }

    private fun suggestedName(entity: Entity): String? =
        listOfNotNull(
            entity.customName?.string,
            entity.displayName.string,
            entity.name.string,
            npcNameCache[entity.id]
        )
            .map { stripFormatting(it).trim() }
            .firstOrNull { it.isNotBlank() }

    private fun entityTypeId(entity: Entity): String =
        BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString().lowercase(Locale.ROOT)

    private fun filterColorFor(entity: Entity): FilterColor? {
        // activeNameFilters() rebuilds a Set each call; resolve it once and reuse across both loops.
        val activeNames = activeNameFilters()
        val resolvedName = resolvedMobNames[entity.id]
        if (resolvedName != null) {
            for (filter in activeNames) {
                if (resolvedName.contains(filter)) return nameFilterColors[filter]?.let(::decodeColor)
            }
        }

        val entityNames = entityNames(entity)
        for (filter in activeNames) {
            if (entityNames.any { it.contains(filter) }) return nameFilterColors[filter]?.let(::decodeColor)
        }

        val typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString().lowercase(Locale.ROOT)
        return typeFilterColors[typeId]?.let(::decodeColor)
    }

    private fun entityNames(entity: Entity): List<String> =
        listOfNotNull(entity.displayName.string, entity.customName?.string, npcNameCache[entity.id])
            .map { stripFormatting(it).lowercase(Locale.ROOT) }

    private fun scanNpcNames() {
        val level = mc.level ?: return
        val player = mc.player ?: return
        if (level.gameTime % 10L != 0L) return

        val foundNpcArmorStands = mutableSetOf<Int>()
        for (armorStand in level.entitiesForRendering().filterIsInstance<ArmorStand>()) {
            val name = armorStand.customName?.string?.let(::stripFormatting)?.trim()?.lowercase(Locale.ROOT) ?: continue
            if (name.isEmpty() || ignoredNpcLabels.contains(name) || name.contains("❤") || name.startsWith("[lv")) continue

            val nearestNpc = level.players()
                .asSequence()
                .filter { it !== player && looksLikeNpcName(it.name.string) }
                .filter { isNearNpcLabel(it, armorStand) }
                .minByOrNull { horizontalDistanceSqr(it, armorStand) }
                ?: continue

            npcNameCache[nearestNpc.id] = name
            foundNpcArmorStands.add(armorStand.id)
            markNearbyNpcLabels(armorStand, foundNpcArmorStands)
        }

        npcArmorStandIds.clear()
        npcArmorStandIds.addAll(foundNpcArmorStands)
        npcNameCache.entries.removeIf { (id, _) -> level.getEntity(id) == null }
    }

    private fun markNearbyNpcLabels(origin: ArmorStand, ids: MutableSet<Int>) {
        val level = mc.level ?: return
        for (stand in level.entitiesForRendering().filterIsInstance<ArmorStand>()) {
            if (horizontalDistanceSqr(stand, origin) <= 4.0 && kotlin.math.abs(stand.y - origin.y) <= 4.0) {
                ids.add(stand.id)
            }
        }
    }

    private fun isNearNpcLabel(player: Player, armorStand: ArmorStand): Boolean {
        val dy = player.y - armorStand.y
        return dy <= 1.0 && dy >= -4.0 && horizontalDistanceSqr(player, armorStand) <= 4.0
    }

    private fun horizontalDistanceSqr(first: Entity, second: Entity): Double {
        val dx = first.x - second.x
        val dz = first.z - second.z
        return dx * dx + dz * dz
    }

    private fun looksLikeNpcName(name: String): Boolean = npcNamePattern.matcher(name).matches()

    internal fun starLabelBaseEntityId(labelEntityId: Int): Int = labelEntityId - 1

    private fun isNearArmorStandLabel(entity: Entity, armorStand: ArmorStand): Boolean =
        isNearArmorStandLabel(entity.x, entity.y, entity.z, armorStand.x, armorStand.y, armorStand.z)

    internal fun isNearArmorStandLabel(
        mobX: Double,
        mobY: Double,
        mobZ: Double,
        labelX: Double,
        labelY: Double,
        labelZ: Double
    ): Boolean {
        val dx = mobX - labelX
        val dz = mobZ - labelZ
        if (dx * dx + dz * dz > STAR_LABEL_MAX_HORIZONTAL_DISTANCE_SQR) return false
        val dy = mobY - labelY
        return dy <= 1.0 && dy >= -5.0
    }

    private fun isRealPlayer(entity: Entity): Boolean {
        refreshTabListNames()
        val name = stripFormatting(entity.name.string).lowercase(Locale.ROOT)
        return tabListNames.contains(name)
    }

    private fun refreshTabListNames(nowMillis: Long = System.currentTimeMillis()) {
        if (nowMillis - lastTabListRefreshMs < TAB_LIST_CACHE_MS) return
        lastTabListRefreshMs = nowMillis
        val connection = mc.connection ?: run {
            tabListNames = emptySet()
            return
        }
        tabListNames = connection.listedOnlinePlayers
            .asSequence()
            .mapNotNull { it.profile.name }
            .filter { playerNamePattern.matcher(it).matches() }
            .map { it.lowercase(Locale.ROOT) }
            .toSet()
    }

    private fun strippedName(entity: Entity): String = stripFormatting(entity.displayName.string)

    // Memoized via ChromaCache (same 4000ms cycle) so the per-entity render loop computes HSBtoRGB
    // at most once per frame instead of once per matched entity.
    private fun chromaColor(): Color = Color(0xFF000000.toInt() or ChromaCache.rgbFor(0f))

    private fun encodeColor(hexColor: String, chroma: Boolean): String {
        val normalized = parseHexColor(hexColor) ?: throw IllegalArgumentException("Expected hex color like #55FF55 or 55FF55.")
        return "$normalized|$chroma"
    }

    private fun decodeColor(encoded: String): FilterColor? {
        val parts = encoded.split("|", limit = 2)
        val color = parseHexColor(parts.getOrNull(0) ?: return null) ?: return null
        val chroma = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: false
        return FilterColor(color, chroma)
    }

    private fun sidecarEncodedColor(hexColor: String, chroma: Boolean): String =
        "${parseHexColor(hexColor) ?: "FFFFFF"}|$chroma"

    private fun parseHexColor(raw: String): String? {
        val hex = raw.trim().removePrefix("#")
        if (!Regex("[0-9a-fA-F]{6}").matches(hex)) return null
        return hex.uppercase(Locale.ROOT)
    }

    private fun colorSummary(encoded: String?): String {
        val color = encoded?.let(::decodeColor) ?: return "default"
        return "#${color.hex}${if (color.chroma) " chroma" else ""}"
    }

    private fun sidecarEntry(key: String, value: String, encodedColor: String?): Map<String, String> {
        val color = encodedColor?.let(::decodeColor)
        return buildMap {
            put(key, value)
            if (color != null) {
                put("color", "#${color.hex}")
                put("chroma", color.chroma.toString())
            }
        }
    }

    private fun FilterColor.toColor(): Color {
        // LIVE chroma Color (rgba samples ChromaCache per read), NOT a baked snapshot — the result
        // is cached per entity for 10 frames in colorCache, and a snapshot would quantize the
        // rainbow to ~6Hz steps (it animated per frame before the cache existed).
        if (chroma) return Color(0xFFFFFFFF.toInt()).also { it.chroma = true }
        return Color(hex + "FF")
    }

    private data class FilterColor(val hex: String, val chroma: Boolean)

    private fun stripFormatting(text: String): String = text.replace(FORMATTING_CODE, "")

    private val playerMobNames = setOf(
        "shadow assassin",
        "lost adventurer",
        "diamond guy",
        "king midas"
    )

    private val ignoredNpcLabels = setOf("click", "armor stand")
    // Compiled once and reused: stripFormatting runs per-entity inside per-frame and every-10-frame
    // scans, so compiling a fresh Regex on each call was pure waste.
    private val FORMATTING_CODE = Regex("§.")
    private val npcNamePattern: Pattern = Pattern.compile("^[a-z0-9]{8,12}$")
    private val playerNamePattern: Pattern = Pattern.compile("[a-zA-Z0-9_]{3,16}")
    private const val TAB_LIST_CACHE_MS = 1_000L
    private const val STAR_LABEL_MAX_HORIZONTAL_DISTANCE_SQR = 4.0
    private const val STAR_NAMETAG_BOX_HALF_WIDTH = 0.45
    private const val STAR_NAMETAG_BOX_HEIGHT = 2.0
    private const val STAR_MOB_MARKER = "✯"

    private val knownMinibossNames: Set<String> = setOf(
        "shadow assassin",
        "lost adventurer",
        "frozen adventurer",
        "king midas",
        "angry archaeologist"
    )
}

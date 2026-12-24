package gg.floyd.clickgui

import gg.floyd.features.Module
import gg.floyd.features.impl.camera.FloydF5Customizer
import gg.floyd.features.impl.camera.FloydFreecam
import gg.floyd.features.impl.camera.FloydFreelook
import gg.floyd.features.impl.cosmetic.FloydCape
import gg.floyd.features.impl.cosmetic.FloydConeHat
import gg.floyd.features.impl.cosmetic.FloydPlayerSize
import gg.floyd.features.impl.cosmetic.FloydSkin
import gg.floyd.features.impl.hiders.FloydDisableArrows
import gg.floyd.features.impl.hiders.FloydDisableHungerBar
import gg.floyd.features.impl.hiders.FloydHideEntityFire
import gg.floyd.features.impl.hiders.FloydHidePotionEffects
import gg.floyd.features.impl.hiders.FloydNickHider
import gg.floyd.features.impl.hiders.FloydNoArmor
import gg.floyd.features.impl.hiders.FloydNoHurtCamera
import gg.floyd.features.impl.hiders.FloydProfileIdHider
import gg.floyd.features.impl.hiders.FloydRemoveExplosionParticles
import gg.floyd.features.impl.hiders.FloydRemoveFallingBlocks
import gg.floyd.features.impl.hiders.FloydRemoveFireOverlay
import gg.floyd.features.impl.hiders.FloydRemoveTabPing
import gg.floyd.features.impl.hiders.FloydServerIdHider
import gg.floyd.features.impl.hiders.FloydThirdPersonCrosshair
import gg.floyd.features.impl.misc.FloydWindowModule
import gg.floyd.features.impl.pvp.FloydAutoTotem
import gg.floyd.features.impl.render.FloydAnimations
import gg.floyd.features.impl.render.FloydMobEsp
import gg.floyd.features.impl.render.FloydPlayerEsp
import gg.floyd.features.impl.render.FloydSkyBlockPackDisabler
import gg.floyd.features.impl.render.FloydTimeChanger
import gg.floyd.features.impl.render.FloydXray
import kotlin.math.max
import kotlin.math.roundToInt

/** An on/off button on a hand-laid legacy hub page: [module]'s own switch, shown as [label]. */
internal class HubSwitch(val module: Module, val label: String = module.name) {
    val text: String get() = "$label: ${if (module.enabled) "ON" else "OFF"}"

    fun flip() = module.toggle()
}

/**
 * The switches the legacy hub's hand-laid Render, Hiders, Nick Hider and Cosmetic pages draw. They
 * live apart from [LegacyFloydClickGUI] so they can be held against the module registry: each page
 * switches modules of its own category, always through the module's own on/off.
 */
internal object LegacyHubControls {
    /** Render page buttons, in display order. */
    val render: List<HubSwitch> = listOf(
        FloydXray, FloydMobEsp, FloydPlayerEsp, FloydTimeChanger, FloydThirdPersonCrosshair, FloydSkyBlockPackDisabler,
    ).map(::HubSwitch)

    /** Hiders page buttons, in display order; the No Armor selector follows them. */
    val hiders: List<HubSwitch> = listOf(
        FloydNoHurtCamera, FloydRemoveFireOverlay, FloydHideEntityFire, FloydDisableArrows, FloydRemoveExplosionParticles,
        FloydDisableHungerBar, FloydHidePotionEffects, FloydRemoveFallingBlocks, FloydRemoveTabPing,
        FloydServerIdHider, FloydProfileIdHider,
    ).map(::HubSwitch)

    val nickHider = HubSwitch(FloydNickHider)
    val cape = HubSwitch(FloydCape, "Cape")
    val coneHat = HubSwitch(FloydConeHat)

    fun renderSwitch(module: Module): HubSwitch = render.first { it.module === module }
}

/**
 * The hand-laid Hiders page, relative to its top-left: the [LegacyHubControls.hiders] switches and then
 * the No Armor selector, two to a row, with Done under them. Every control fits 854x480 at GUI scale 2
 * (427x240).
 */
internal object HidersPageLayout {
    const val WIDTH = 320
    const val CONTROL_WIDTH = 150
    const val CONTROL_HEIGHT = 20
    private const val COLUMN_GAP = 10
    private const val ROW_PITCH = 24
    private const val FIRST_ROW_TOP = 28
    private const val DONE_GAP = 10

    /** The switches, then No Armor. */
    val controlCount: Int = LegacyHubControls.hiders.size + 1

    fun controlLeft(index: Int): Int = (WIDTH - 2 * CONTROL_WIDTH - COLUMN_GAP) / 2 + index % 2 * (CONTROL_WIDTH + COLUMN_GAP)

    fun controlTop(index: Int): Int = FIRST_ROW_TOP + index / 2 * ROW_PITCH

    val doneTop: Int = controlTop(controlCount - 1) + CONTROL_HEIGHT + DONE_GAP
    val height: Int = doneTop + CONTROL_HEIGHT + DONE_GAP
}

/**
 * The hand-laid Render page, relative to its top: [ROW_COUNT] rows under the title, one every
 * [ROW_PITCH], and Done near the bottom. The page is taller than 854x480 at GUI scale 2 (427x240)
 * leaves, so a shorter window scrolls it a row per wheel step, controls and click areas alike, as far
 * as it takes to show Done whole.
 */
internal object RenderPageLayout {
    const val HEIGHT = 472
    const val ROW_HEIGHT = 20
    const val ROW_PITCH = 26
    private const val FIRST_ROW_TOP = 26
    /** X-Ray through Instance Title, headers included. */
    const val ROW_COUNT = 16
    /** The 3rd Person Crosshair switch, which moved here from the Hiders page. */
    const val THIRD_PERSON_CROSSHAIR_ROW = 10
    const val DONE_TOP = HEIGHT - 30

    fun rowTop(row: Int): Int = FIRST_ROW_TOP + row * ROW_PITCH

    /** Rows the page scrolls in a window [viewportHeight] tall: none where it fits. */
    fun maxScroll(viewportHeight: Int): Int = (max(0, HEIGHT - viewportHeight) + ROW_PITCH - 1) / ROW_PITCH

    /** [scroll] after [wheel] steps (positive scrolls up), kept within [maxScroll]. */
    fun scrolled(scroll: Int, wheel: Double, viewportHeight: Int): Int =
        (scroll - wheel.roundToInt()).coerceIn(0, maxScroll(viewportHeight))

    /** How far above its place the page draws at [scroll]. */
    fun offset(scroll: Int): Int = scroll * ROW_PITCH
}

/**
 * A module setting a row on a legacy hub page edits, by the name the module registers it under. Rows
 * take these instead of free-form names, so LegacyHubControlsTest holds every one against its module.
 */
internal enum class HubSetting(val module: Module, val settingName: String) {
    AUTO_TOTEM_DELAY(FloydAutoTotem, "Delay"),
    XRAY_OPACITY(FloydXray, "Opacity"),
    TIME_CHANGER_TIME(FloydTimeChanger, "Time"),
    WINDOW_BORDERLESS(FloydWindowModule, "Borderless Window"),
    PLAYER_ESP_DISPLAY(FloydPlayerEsp, "Display"),
    PLAYER_ESP_COLOR(FloydPlayerEsp, "Color"),
    PLAYER_ESP_HIGHLIGHT(FloydPlayerEsp, "Highlight"),
    PLAYER_ESP_OUTLINE_LOOK(FloydPlayerEsp, "Outline Look"),
    PLAYER_ESP_GLOW_STRENGTH(FloydPlayerEsp, "Glow Strength"),
    PLAYER_ESP_TRACERS(FloydPlayerEsp, "Tracers"),
    PLAYER_ESP_SHOW_HEALTH(FloydPlayerEsp, "Show Health"),
    PLAYER_ESP_SHOW_EQUIPMENT(FloydPlayerEsp, "Show Equipment"),
    PLAYER_ESP_REAL_PLAYERS_ONLY(FloydPlayerEsp, "Real Players Only"),
    PLAYER_ESP_STALK_ALL(FloydPlayerEsp, "Stalk All Players"),
    PLAYER_ESP_OVERHEAD_SCALE(FloydPlayerEsp, "Overhead Scale"),
    PLAYER_ESP_BORDER_IS_ESP_COLOR(FloydPlayerEsp, "Border = ESP Color"),
    NO_ARMOR_TARGET(FloydNoArmor, "Target"),
    FREECAM_SPEED(FloydFreecam, "Speed"),
    FREELOOK_DISTANCE(FloydFreelook, "Distance"),
    F5_DISABLE_FRONT(FloydF5Customizer, "Disable Front Cam"),
    F5_DISABLE_BACK(FloydF5Customizer, "Disable Back Cam"),
    F5_NO_CLIPPING(FloydF5Customizer, "No Third-Person Clipping"),
    F5_SCROLL_DISTANCE(FloydF5Customizer, "Scrolling Changes Distance"),
    F5_RESET_SCROLLING(FloydF5Customizer, "Reset F5 Scrolling"),
    F5_DISTANCE(FloydF5Customizer, "Camera Distance"),
    SKIN_CUSTOM(FloydSkin, "Custom Skin"),
    SKIN_OPEN_FOLDER(FloydSkin, "Open Skin Folder"),
    SKIN_SELF(FloydSkin, "Self"),
    SKIN_OTHERS(FloydSkin, "Others"),
    PLAYER_SIZE_TARGET(FloydPlayerSize, "Target"),
    PLAYER_SIZE_X(FloydPlayerSize, "X"),
    PLAYER_SIZE_Y(FloydPlayerSize, "Y"),
    PLAYER_SIZE_Z(FloydPlayerSize, "Z"),
    MOB_ESP_TRACERS(FloydMobEsp, "Tracers"),
    MOB_ESP_HIGHLIGHT(FloydMobEsp, "Highlight"),
    MOB_ESP_STAR_MOBS(FloydMobEsp, "Star Mobs"),
    MOB_ESP_DEFAULT_COLOR(FloydMobEsp, "Default ESP Color"),
    MOB_ESP_TRACER_COLOR(FloydMobEsp, "Tracer Color"),
    ANIMATIONS_POS_X(FloydAnimations, "Pos X"),
    ANIMATIONS_POS_Y(FloydAnimations, "Pos Y"),
    ANIMATIONS_POS_Z(FloydAnimations, "Pos Z"),
    ANIMATIONS_ROT_X(FloydAnimations, "Rot X"),
    ANIMATIONS_ROT_Y(FloydAnimations, "Rot Y"),
    ANIMATIONS_ROT_Z(FloydAnimations, "Rot Z"),
    ANIMATIONS_SCALE(FloydAnimations, "Scale"),
    ANIMATIONS_SWING_DURATION(FloydAnimations, "Swing Duration"),
    ANIMATIONS_NO_SWING(FloydAnimations, "No Swing"),
    ANIMATIONS_ROTATE_ONLY_SWING(FloydAnimations, "Rotate-Only Swing"),
    ANIMATIONS_CANCEL_RE_EQUIP(FloydAnimations, "Cancel Re-Equip"),
    ANIMATIONS_HIDE_HAND(FloydAnimations, "Hide Hand"),
    ANIMATIONS_CLASSIC_CLICK(FloydAnimations, "Classic Click"),
}

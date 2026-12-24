package gg.floyd.features

import gg.floyd.agent.FloydAgent
import gg.floyd.features.impl.camera.FloydF5Customizer
import gg.floyd.features.impl.camera.FloydFreecam
import gg.floyd.features.impl.camera.FloydFreelook
import gg.floyd.features.impl.cosmetic.FloydCape
import gg.floyd.features.impl.cosmetic.FloydChinaHat
import gg.floyd.features.impl.cosmetic.FloydConeHat
import gg.floyd.features.impl.cosmetic.FloydPlayerModel
import gg.floyd.features.impl.cosmetic.FloydPlayerSize
import gg.floyd.features.impl.cosmetic.FloydSharedCosmetics
import gg.floyd.features.impl.cosmetic.FloydSkin
import gg.floyd.features.impl.hiders.FloydDisableArrows
import gg.floyd.features.impl.hiders.FloydDisableHungerBar
import gg.floyd.features.impl.hiders.FloydHideEntityFire
import gg.floyd.features.impl.hiders.FloydHidePotionEffects
import gg.floyd.features.impl.hiders.FloydHideOthersSlayerBosses
import gg.floyd.features.impl.hiders.FloydHideWatchdogMessages
import gg.floyd.features.impl.hiders.FloydModHider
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
import gg.floyd.features.impl.misc.FloydCalculator
import gg.floyd.features.impl.misc.FloydCustomMainMenu
import gg.floyd.features.impl.misc.FloydDiscordPresence
import gg.floyd.features.impl.misc.FloydFocusLossPrevention
import gg.floyd.features.impl.misc.FloydGameplayCapture
import gg.floyd.features.impl.misc.FloydLocalControl
import gg.floyd.features.impl.misc.FloydSpoofClientBrand
import gg.floyd.features.impl.misc.FloydTaskbarIconModule
import gg.floyd.features.impl.misc.FloydUpdateCheckerModule
import gg.floyd.features.impl.misc.FloydWindowModule
import gg.floyd.features.impl.pvp.FloydAutoClicker
import gg.floyd.features.impl.pvp.FloydAutoExperiments
import gg.floyd.features.impl.pvp.FloydAutoTotem
import gg.floyd.features.impl.pvp.FloydLoadoutSwapper
import gg.floyd.features.impl.render.ClickGUIModule
import gg.floyd.features.impl.render.FloydAnimations
import gg.floyd.features.impl.render.FloydBlockSearch
import gg.floyd.features.impl.render.FloydCrosshairChanger
import gg.floyd.features.impl.render.FloydCustomScoreboard
import gg.floyd.features.impl.render.FloydCustomSky
import gg.floyd.features.impl.render.FloydDarkMode
import gg.floyd.features.impl.render.FloydDayTrackerModule
import gg.floyd.features.impl.render.FloydFellNotification
import gg.floyd.features.impl.render.FloydFloorDropEsp
import gg.floyd.features.impl.render.FloydFont
import gg.floyd.features.impl.render.FloydGemstoneTracker
import gg.floyd.features.impl.render.FloydHubMap
import gg.floyd.features.impl.render.FloydHud
import gg.floyd.features.impl.render.FloydInventoryHud
import gg.floyd.features.impl.render.FloydItemSearch
import gg.floyd.features.impl.render.FloydMiningAbilityNotification
import gg.floyd.features.impl.render.FloydMobEsp
import gg.floyd.features.impl.render.FloydMusicOverlay
import gg.floyd.features.impl.render.FloydNotifier
import gg.floyd.features.impl.render.FloydPanelStyle
import gg.floyd.features.impl.render.FloydPlayerEsp
import gg.floyd.features.impl.render.FloydSackTracker
import gg.floyd.features.impl.render.FloydSkyBlockLevel7Guide
import gg.floyd.features.impl.render.FloydSkyBlockPackDisabler
import gg.floyd.features.impl.render.FloydSparklingCritterEsp
import gg.floyd.features.impl.render.FloydTimeChanger
import gg.floyd.features.impl.render.FloydUiTheme
import gg.floyd.features.impl.render.FloydXray
import gg.floyd.features.impl.render.LegacyClickGUIModule
import gg.floyd.features.impl.render.SvenSolver
import gg.floyd.supercraft.SackSupercraft

/**
 * Every built-in module, grouped by [Category] in the order each surface lists them.
 *
 * [ModuleManager] registers exactly this list. It lives apart from the manager so the layout can be
 * inspected without starting the Minecraft-bound manager. A module's config key is its lowercase
 * name, so renaming one needs an alias in `ModuleConfig`; moving it between categories does not.
 */
object ModuleCatalog {
    val modules: List<Module> = listOf(
        // Render: in-world visuals. Every ESP sits together; Pack Disabler/Hub Map are world assets.
        FloydXray, FloydMobEsp, SvenSolver, FloydSparklingCritterEsp, FloydFloorDropEsp, FloydPlayerEsp, FloydBlockSearch,
        FloydCustomSky, FloydTimeChanger, FloydDarkMode, FloydAnimations,
        FloydCrosshairChanger, FloydThirdPersonCrosshair, FloydHubMap, FloydSkyBlockPackDisabler,

        // HUD: movable overlays and notifications.
        FloydHud, FloydInventoryHud, FloydCustomScoreboard, FloydDayTrackerModule, FloydMusicOverlay,
        FloydNotifier, FloydFellNotification, FloydMiningAbilityNotification, FloydSackTracker, FloydGemstoneTracker, FloydSkyBlockLevel7Guide,

        // Theme: how Floyd's own UI looks. UI Theme (edited from its own page) and Legacy Click GUI stay hidden.
        FloydUiTheme, FloydPanelStyle, FloydFont, ClickGUIModule, LegacyClickGUIModule, FloydCustomMainMenu,

        // Hiders: visual hiders first, then the privacy group.
        FloydNoHurtCamera, FloydRemoveFireOverlay, FloydDisableHungerBar, FloydHidePotionEffects, FloydHideEntityFire,
        FloydDisableArrows, FloydRemoveFallingBlocks, FloydRemoveExplosionParticles, FloydRemoveTabPing, FloydNoArmor,
        FloydHideOthersSlayerBosses, FloydServerIdHider, FloydProfileIdHider, FloydNickHider, FloydSpoofClientBrand, FloydModHider, FloydHideWatchdogMessages,

        // Cosmetic: what other players see on you.
        FloydSkin, FloydCape, FloydConeHat, FloydChinaHat, FloydPlayerModel, FloydPlayerSize, FloydSharedCosmetics,

        // Camera.
        FloydFreecam, FloydFreelook, FloydF5Customizer,

        // PvP.
        FloydAutoClicker, FloydAutoTotem, FloydLoadoutSwapper,

        // QoL: SkyBlock helpers.
        FloydAutoExperiments, SackSupercraft, FloydItemSearch,

        // Misc: tools and client integration.
        FloydCalculator, FloydDiscordPresence, FloydLocalControl, FloydGameplayCapture, FloydTaskbarIconModule,
        FloydWindowModule, FloydUpdateCheckerModule, FloydFocusLossPrevention,

        // Agent.
        FloydAgent,
    )
}

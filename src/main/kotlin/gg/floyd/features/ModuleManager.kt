@file:Suppress("unused")

package gg.floyd.features

import gg.floyd.FloydAddonsMod
import gg.floyd.FloydAddonsMod.mc
import gg.floyd.clickgui.HudManager
import gg.floyd.clickgui.settings.impl.HUDSetting
import gg.floyd.clickgui.settings.impl.KeybindSetting
import gg.floyd.config.FloydSidecarConfig
import gg.floyd.config.ModuleConfig
import gg.floyd.config.saveConfigFiles
import gg.floyd.events.InputEvent
import gg.floyd.events.core.on
import gg.floyd.utils.perf.FloydPerf
import gg.floyd.features.ModuleManager.configs
import gg.floyd.features.impl.camera.FloydCamera
import gg.floyd.features.impl.misc.FloydDiscordPresence
import gg.floyd.features.impl.misc.FloydCompatibility
import gg.floyd.features.impl.misc.FloydLocalControl
import gg.floyd.features.impl.render.FloydPlayerEsp
import gg.floyd.features.impl.render.FloydCrosshairChanger
import gg.floyd.features.impl.render.FloydDarkMode
import gg.floyd.features.impl.render.FloydNotifier
import gg.floyd.features.impl.render.FloydMobEsp
import gg.floyd.features.impl.render.ClickGUIModule
import gg.floyd.features.impl.render.LegacyClickGUIModule
import gg.floyd.keybind.KeybindSync
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.DeltaTracker
import net.minecraft.client.gui.*
import net.minecraft.resources.Identifier
import net.minecraft.resources.Identifier.fromNamespaceAndPath
import java.io.File

/**
 * # Module Manager
 *
 * This object stores all [Modules][Module] and provides functionality to [HUDs][Module.HUD]
 */
object ModuleManager {

    /**
     * Map containing all modules in Floyd,
     * where the key is the modules name in lowercase.
     */
    val modules: HashMap<String, Module> = linkedMapOf()

    /**
     * Map containing all modules under their category.
     */
    val modulesByCategory: HashMap<Category, ArrayList<Module>> = hashMapOf()

    /**
     * List of all configurations handled by Floyd.
     */
    val configs: ArrayList<ModuleConfig> = arrayListOf()

    val keybindSettingsCache: ArrayList<KeybindSetting> = arrayListOf()
    val hudSettingsCache: ArrayList<HUDSetting> = arrayListOf()

    private val HUD_LAYER: Identifier = fromNamespaceAndPath(FloydAddonsMod.MOD_ID, "floydaddons_hud")

    init {
        registerModules(
            config = ModuleConfig(file = File(FloydAddonsMod.configFile, "floydaddons-config.json")),
            *ModuleCatalog.modules.toTypedArray(),
        )

        // hashmap, but would need to keep track when setting values change
        on<InputEvent> {
            for (setting in keybindSettingsCache) {
                if (setting.value.value == key.value) setting.onPress?.invoke()
            }
        }

        Module.toggleListener = FloydNotifier::onModuleToggled
        HudElementRegistry.attachElementBefore(VanillaHudElements.SLEEP, HUD_LAYER, ModuleManager::render)
        FloydDarkMode.registerHudTint()
        HudElementRegistry.addLast(fromNamespaceAndPath(FloydAddonsMod.MOD_ID, "companion_foreground")) { graphics, _ ->
            if (mc.level != null && mc.player != null && mc.screen != HudManager && !mc.options.hideGui) {
                graphics.nextStratum()
                gg.floyd.agent.FloydAgent.render(graphics)
            }
        }
    }

    /**
     * Registers modules to the [ModuleManager] and initializes them.
     *
     * @param config the config the [Module] is saved to,
     * it is recommended that each unique mod that uses this has its own config
     */
    fun registerModules(config: ModuleConfig, vararg modules: Module) {
        for (module in modules) {
            val lowercase = module.name.lowercase()
            config.modules[lowercase] = module
            this.modules[lowercase] = module
            this.modulesByCategory.getOrPut(module.category) { arrayListOf() }.add(module)

            module.key?.let { keybind ->
                val setting = KeybindSetting("Keybind", keybind, "Toggles this module.")
                setting.onPress = module::onKeybind
                module.registerSetting(setting)
            }

            for ((_, setting) in module.settings) {
                when (setting) {
                    is KeybindSetting -> {
                        keybindSettingsCache.add(setting)
                        KeybindSync.register(setting, keybindTranslationKey(module, setting))
                    }
                    is HUDSetting -> hudSettingsCache.add(setting)
                }
            }
        }
        configs.add(config)
        config.load()
        ClickGUIModule.migrateMenuKeys()
        normalizeDisabledCompatFeatures()
        // Freecam/Freelook are transient: never persist as active across restarts.
        FloydCamera.resetTransientModes()
        FloydSidecarConfig.loadExistingSidecars()
        FloydDiscordPresence.startIfEnabled()
        FloydLocalControl.startIfEnabled()
        config.save()
        FloydSidecarConfig.saveSidecars()
    }

    /**
     * Loads all [configs] from disk, into the respective modules.
     */
    fun loadConfigurations() {
        for (config in configs) {
            config.load()
        }
        FloydCamera.resetTransientModes()
        FloydSidecarConfig.loadExistingSidecars()
    }

    /**
     * Saves all [configs] and the sidecar files to disk, from the respective modules. Returns whether every file was
     * written.
     */
    fun saveConfigurations(): Boolean = saveConfigFiles(configs, FloydSidecarConfig::saveSidecars)

    /** Compatibility experiments now ship live; preserve the user's saved toggle state. */
    private fun normalizeDisabledCompatFeatures() = Unit

    /** Categories with at least one module the GUIs list, in [Category] declaration order. */
    fun activeCategories(): List<Category> = Category.active(modules.values)

    fun state(): Map<String, Any?> = mapOf(
        "moduleCount" to modules.size,
        "categoryCount" to Category.categories.size,
        "activeCategories" to activeCategories().map { it.name },
        "configCount" to configs.size,
        "configs" to configs.map { it.state() },
        "categories" to Category.categories.values.map { category ->
            val categoryModules = modulesByCategory[category].orEmpty()
            mapOf(
                "name" to category.name,
                "moduleCount" to categoryModules.size,
                "modules" to categoryModules.map { module ->
                    mapOf(
                        "name" to module.name,
                        "enabled" to module.enabled,
                        "visibleInGui" to module.visibleInGui,
                        "settingCount" to module.settings.size
                    )
                }
            )
        }
    )

    /**
     * Resolves the lang translation key used for [setting]'s vanilla [net.minecraft.client.KeyMapping].
     *
     * Known FloydAddons keybinds reuse the pretty lang keys already present in en_us.json; anything
     * else falls back to a generated `key.floydaddons.module.<slug>` key (which simply renders as the
     * raw key if no translation exists).
     */
    private fun keybindTranslationKey(module: Module, setting: KeybindSetting): String {
        when (setting.name) {
            "Open GUI Key" -> return "key.floydaddons.click_gui"
            "Toggle X-Ray" -> return "key.floydaddons.toggle_xray"
            "Toggle Freecam" -> return "key.floydaddons.toggle_freecam"
            "Toggle Freelook" -> return "key.floydaddons.toggle_freelook"
            "Toggle Mob ESP" -> return "key.floydaddons.toggle_mob_esp"
        }
        // The Legacy Click GUI's auto-registered module-toggle keybind is the "click gui" key.
        if (setting.name == "Keybind" && module === LegacyClickGUIModule) return "key.floydaddons.open_gui"
        if (setting.name == "Keybind") return "key.floydaddons.module.${moduleSlug(module)}"
        return "key.floydaddons.module.${moduleSlug(module)}.${settingSlug(setting.name)}"
    }

    private fun moduleSlug(module: Module): String =
        module.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    private fun settingSlug(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    fun render(guiGraphics: GuiGraphics, tickCounter: DeltaTracker) {
        if (mc.level == null || mc.player == null || mc.screen == HudManager || mc.options.hideGui) return

        FloydPerf.section("HudLayer.crosshair") {
            FloydCrosshairChanger.render(guiGraphics)
        }
        FloydNotifier.render(guiGraphics)

        // Submit projected world labels before HUD panels so calculator/inventory/scoreboard UI covers
        // them too, including when no Minecraft screen is open.
        val safeHudLayer = FloydCompatibility.shouldUseSafeHudLayer()
        val savedProjectionMatrix = if (safeHudLayer) com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrixBuffer() else null
        val savedProjectionType = if (safeHudLayer) com.mojang.blaze3d.systems.RenderSystem.getProjectionType() else null
        val savedFog = if (safeHudLayer) com.mojang.blaze3d.systems.RenderSystem.getShaderFog() else null

        try {
            FloydMobEsp.renderOverhead(guiGraphics)
            if (safeHudLayer) {
                FloydPerf.section("HudLayer.playerEspOverhead") {
                    FloydPlayerEsp.renderOverheadOnHudLayer(guiGraphics)
                }
            }
            guiGraphics.nextStratum()
            guiGraphics.pose().pushMatrix()
            try {
                val sf = mc.window.guiScale
                guiGraphics.pose().scale(1f / sf, 1f / sf)
                FloydPerf.section("HudLayer.elements") {
                    for (hudSettings in hudSettingsCache) {
                        if (hudSettings.isEnabled) hudSettings.value.draw(guiGraphics, false)
                    }
                }
            } finally {
                guiGraphics.pose().popMatrix()
            }
        } finally {
            if (safeHudLayer) {
                if (savedProjectionMatrix != null && savedProjectionType != null) {
                    com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(savedProjectionMatrix, savedProjectionType)
                }
                if (savedFog != null) com.mojang.blaze3d.systems.RenderSystem.setShaderFog(savedFog)
                mc.gameRenderer.lighting.setupFor(com.mojang.blaze3d.platform.Lighting.Entry.ENTITY_IN_UI)
            }
        }
    }
}

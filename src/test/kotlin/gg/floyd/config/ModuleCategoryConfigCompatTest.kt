package gg.floyd.config

import com.google.gson.Gson
import com.google.gson.JsonParser
import gg.floyd.Branding
import gg.floyd.clickgui.settings.Saving
import gg.floyd.features.Module
import gg.floyd.features.ModuleCatalog
import gg.floyd.features.impl.cosmetic.FloydSkin
import gg.floyd.features.impl.hiders.FloydNickHider
import gg.floyd.features.impl.hiders.FloydNoArmor
import gg.floyd.features.impl.hiders.FloydNoHurtCamera
import gg.floyd.features.impl.hiders.FloydProfileIdHider
import gg.floyd.features.impl.hiders.FloydServerIdHider
import gg.floyd.features.impl.hiders.FloydThirdPersonCrosshair
import gg.floyd.features.impl.render.ClickGUIModule
import gg.floyd.features.impl.render.FloydCustomScoreboard
import gg.floyd.features.impl.render.FloydInventoryHud
import gg.floyd.features.impl.render.FloydMobEsp
import gg.floyd.features.Category
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Configs written before the category reorganisation must keep restoring every module. */
class ModuleCategoryConfigCompatTest {
    @TempDir
    lateinit var tempDir: Path

    /** Every module name the previous release saved, exactly as it was written. */
    private val previousReleaseModuleNames = listOf(
        "Click GUI", Branding.LEGACY_GUI_NAME, "Sack Supercraft", "Sack Tracker", "Companion", "Font", "Panel Style",
        "UI Theme", "Custom Sky", "Notifier", "X-Ray", "Animations", "HUD", "Inventory HUD", "Day Tracker",
        "Custom Scoreboard", "Music Overlay", "SkyBlock LVL 7 Guide", "Time Changer", "Dark Mode", "Custom Hub Map",
        "Mob ESP", "Sparkling Critter ESP", "Fell Notification", "Mining Ability Ready", "Floor Drop ESP",
        "Block Search", "SkyBlock Pack Disabler", "Crosshair Changer", "China Hat", "No Hurt Camera",
        "Remove Fire Overlay", "Disable Hunger Bar", "Hide Potion Effects", "3rd Person Crosshair", "Hide Entity Fire",
        "Disable Arrows", "Remove Falling Blocks", "No Explosion Particles", "Remove Tab Ping", "Server ID Hider",
        "Profile ID Hider", "Hide Watchdog Messages", "Mod Hider", "No Armor", "Neck Hider", "Player Size", "Freecam",
        "Freelook", "F5 Customizer", "Custom Skin", "Custom Cape", "Cone Hat", "Player Model", "Shared Cosmetics",
        "Loadout Swapper", "Auto Totem", "Auto Experiments", "Player ESP", "Auto Clicker", "Discord Presence",
        "Local Control", "Calculator", "Item Search", "Spoof Client Brand", "Custom Main Menu", "Taskbar Icon",
        "Update Checker", "Window", "Focus Loss Prevention", "Gemstone Tracker", "Hide Others Slayer Bosses",
    )

    /** Modules that did not exist in the previous release, so no saved config can mention them. */
    private val addedSincePreviousRelease = listOf("Gameplay Capture")

    @Test
    fun `every module saved by the previous release still resolves to exactly one current module`() {
        val standIns = ModuleCatalog.modules.associate { module ->
            module.name.lowercase() to object : Module(name = module.name, category = module.category, description = "stand-in") {}
        }
        val entries = previousReleaseModuleNames.joinToString(",", "[", "]") { """{"name":"$it","enabled":true,"settings":{}}""" }
        val file = tempDir.resolve("previous-release.json")
        Files.writeString(file, entries)

        val config = ModuleConfig(file.toFile())
        config.modules.putAll(standIns)
        config.load()

        val missing = standIns.filter { (key, stand) ->
            !stand.enabled && addedSincePreviousRelease.none { it.lowercase() == key }
        }.keys
        assertTrue(missing.isEmpty(), "Saved modules that no longer load anywhere: $missing")
        assertEquals(
            previousReleaseModuleNames.size + addedSincePreviousRelease.size,
            ModuleCatalog.modules.size,
            "A module was added or dropped",
        )
        assertTrue(ModuleCatalog.modules.map { it.name }.containsAll(addedSincePreviousRelease))
    }

    @Test
    fun `config saved under the Neck Hider name restores Nick Hider state and settings`() {
        val previousEnabled = FloydNickHider.enabled
        val previousNick = FloydNickHider.nickname
        val file = tempDir.resolve("neck-hider.json")
        Files.writeString(
            file,
            """[{"name":"Neck Hider","enabled":true,"settings":{"Enabled":true,"Default Nick":"Old Nick","Self Name Chroma":true}}]"""
        )
        try {
            if (FloydNickHider.enabled) FloydNickHider.toggle(notify = false)
            val config = ModuleConfig(file.toFile())
            config.modules["nick hider"] = FloydNickHider
            config.load()

            assertTrue(FloydNickHider.enabled)
            assertEquals("Old Nick", FloydNickHider.nickname)
            assertTrue(FloydNickHider.selfNameChroma)
            assertFalse(config.state()["loadFailed"] as Boolean)
        } finally {
            if (FloydNickHider.enabled != previousEnabled) FloydNickHider.toggle(notify = false)
            FloydNickHider.nickname = previousNick
        }
    }

    @Test
    fun `saving writes the Nick Hider name and the result loads back`() {
        val previousEnabled = FloydNickHider.enabled
        val previousNick = FloydNickHider.nickname
        val file = tempDir.resolve("round-trip.json")
        try {
            if (!FloydNickHider.enabled) FloydNickHider.toggle(notify = false)
            FloydNickHider.nickname = "Round Trip"
            val writer = ModuleConfig(file.toFile())
            writer.modules["nick hider"] = FloydNickHider
            writer.save()

            val saved = Files.readString(file)
            assertTrue("\"Nick Hider\"" in saved)
            assertFalse("Neck Hider" in saved)

            FloydNickHider.toggle(notify = false)
            FloydNickHider.nickname = "Changed"
            val reader = ModuleConfig(file.toFile())
            reader.modules["nick hider"] = FloydNickHider
            reader.load()

            assertTrue(FloydNickHider.enabled)
            assertEquals("Round Trip", FloydNickHider.nickname)
        } finally {
            if (FloydNickHider.enabled != previousEnabled) FloydNickHider.toggle(notify = false)
            FloydNickHider.nickname = previousNick
        }
    }

    @Test
    fun `saved panel positions from the old category layout load and are repaired`() {
        val previousPanels = ClickGUIModule.panelSetting.mapValues { it.value.copy() }
        val file = tempDir.resolve("old-panels.json")
        Files.writeString(
            file,
            """
            [{"name":"Click GUI","enabled":false,"settings":{"Panel Settings":{
              "Render":{"x":40.0,"y":10.0,"extended":true},
              "Hiders":{"x":304.0,"y":10.0,"extended":true},
              "QoL":{"x":1394.0,"y":10.0,"extended":false},
              "Player":{"x":8.0,"y":332.0,"extended":true}
            }}}]
            """.trimIndent()
        )
        try {
            val config = ModuleConfig(file.toFile())
            config.modules["click gui"] = ClickGUIModule
            config.load()

            assertEquals(setOf("Render", "Hiders", "QoL", "Player"), ClickGUIModule.panelSetting.keys)
            assertFalse(ClickGUIModule.panelSetting.getValue("QoL").extended)

            val counts = Category.active(ModuleCatalog.modules).associateWithTo(linkedMapOf()) { category ->
                ModuleCatalog.modules.count { it.category === category && it.visibleInGui }
            }
            ClickGUIModule.ensurePanelPositionsFit(ClickGUIModule.panelSetting, counts, 1920f, 1080f)

            assertEquals(counts.keys.map { it.name }.toSet(), ClickGUIModule.panelSetting.keys)
        } finally {
            ClickGUIModule.panelSetting.clear()
            ClickGUIModule.panelSetting.putAll(previousPanels)
        }
    }

    @Test
    fun `a stale Neck Hider entry after the Nick Hider entry cannot override it`() =
        assertStaleNeckHiderFoldsIntoNickHider(currentFirst = true)

    @Test
    fun `a stale Neck Hider entry before the Nick Hider entry cannot override it`() =
        assertStaleNeckHiderFoldsIntoNickHider(currentFirst = false)

    /**
     * A config holding both names (a downgrade and re-upgrade writes the current entry beside the
     * stale one): the current entry wins whatever the order, the stale one only fills what the
     * current one lacks, and the next save keeps the Nick Hider entry alone.
     */
    private fun assertStaleNeckHiderFoldsIntoNickHider(currentFirst: Boolean) = withModulesRestored(FloydNickHider) {
        if (FloydNickHider.enabled) FloydNickHider.toggle(notify = false)
        FloydNickHider.nickname = "Before"
        FloydNickHider.clearNameMappings()
        val current = """{"name":"Nick Hider","enabled":true,"settings":{"Default Nick":"Current","Name Mappings":{"Alice":"Alpha"}}}"""
        val stale = """{"name":"Neck Hider","enabled":false,"settings":{"Default Nick":"Stale","Self Name Chroma":true,"Name Mappings":{"alice":"Wrong","Bob":"Beta"}}}"""
        val file = tempDir.resolve("both-names.json")
        Files.writeString(file, if (currentFirst) "[$current,$stale]" else "[$stale,$current]")

        val config = ModuleConfig(file.toFile())
        config.modules["nick hider"] = FloydNickHider
        config.load()

        assertTrue(FloydNickHider.enabled)
        assertEquals("Current", FloydNickHider.nickname)
        assertTrue(FloydNickHider.selfNameChroma)
        assertEquals(mapOf("Alice" to "Alpha", "Bob" to "Beta"), FloydNickHider.nameMappings.toMap())

        config.save()
        val saved = JsonParser.parseString(Files.readString(file)).asJsonArray.map { it.asJsonObject }
        assertEquals(listOf("Nick Hider"), saved.map { it.get("name").asString })
        val savedMappings = saved.single().getAsJsonObject("settings").getAsJsonObject("Name Mappings")
        assertEquals(mapOf("Alice" to "Alpha", "Bob" to "Beta"), savedMappings.entrySet().associate { it.key to it.value.asString })
    }

    @Test
    fun `ID hider switches saved inside Neck Hider restore the ID hider modules`() =
        withModulesRestored(FloydNickHider, FloydServerIdHider, FloydProfileIdHider) {
            if (FloydServerIdHider.enabled) FloydServerIdHider.toggle(notify = false)
            if (!FloydProfileIdHider.enabled) FloydProfileIdHider.toggle(notify = false)
            val file = tempDir.resolve("neck-hider-id-switches.json")
            Files.writeString(
                file,
                """[{"name":"Neck Hider","enabled":true,"settings":{"Server ID Hider":true,"Profile ID Hider":false}}]"""
            )

            val config = ModuleConfig(file.toFile())
            for (module in listOf(FloydNickHider, FloydServerIdHider, FloydProfileIdHider)) config.modules[module.name.lowercase()] = module
            config.load()

            assertTrue(FloydServerIdHider.enabled)
            assertFalse(FloydProfileIdHider.enabled)
        }

    /** A config last saved while one Hiders module held every hider as a switch, the ID hiders included. */
    @Test
    fun `ID hider switches saved inside the former Hiders module restore the ID hider modules`() =
        withModulesRestored(FloydServerIdHider, FloydProfileIdHider) {
            if (FloydServerIdHider.enabled) FloydServerIdHider.toggle(notify = false)
            if (!FloydProfileIdHider.enabled) FloydProfileIdHider.toggle(notify = false)
            val file = tempDir.resolve("hiders-id-switches.json")
            Files.writeString(
                file,
                """[{"name":"Hiders","enabled":true,"settings":{"No Hurt Camera":false,"Server ID Hider":true,"Profile ID Hider":false,"Target":"Off"}}]"""
            )

            val config = ModuleConfig(file.toFile())
            for (module in listOf(FloydServerIdHider, FloydProfileIdHider)) config.modules[module.name.lowercase()] = module
            config.load()

            assertTrue(FloydServerIdHider.enabled)
            assertFalse(FloydProfileIdHider.enabled)
            config.save()
            val saved = JsonParser.parseString(Files.readString(file)).asJsonArray
                .associate { it.asJsonObject.get("name").asString to it.asJsonObject.get("enabled").asBoolean }
            assertEquals(mapOf("Server ID Hider" to true, "Profile ID Hider" to false), saved)
        }

    @Test
    fun `an ID hider's own saved state wins over its switch in the former Hiders module`() =
        withModulesRestored(FloydServerIdHider, FloydProfileIdHider) {
            if (!FloydServerIdHider.enabled) FloydServerIdHider.toggle(notify = false)
            if (FloydProfileIdHider.enabled) FloydProfileIdHider.toggle(notify = false)
            val file = tempDir.resolve("hiders-and-id-modules.json")
            Files.writeString(
                file,
                """
                [{"name":"Hiders","enabled":true,"settings":{"Server ID Hider":true,"Profile ID Hider":false}},
                 {"name":"Server ID Hider","enabled":false,"settings":{}},
                 {"name":"Profile ID Hider","enabled":true,"settings":{}}]
                """.trimIndent()
            )

            val config = ModuleConfig(file.toFile())
            for (module in listOf(FloydServerIdHider, FloydProfileIdHider)) config.modules[module.name.lowercase()] = module
            config.load()

            assertFalse(FloydServerIdHider.enabled)
            assertTrue(FloydProfileIdHider.enabled)
        }

    @Test
    fun `hider switches in a legacy main config restore the hider modules`() =
        withModulesRestored(
            FloydNickHider, FloydServerIdHider, FloydProfileIdHider, FloydNoHurtCamera, FloydThirdPersonCrosshair,
            FloydNoArmor, FloydSkin, FloydInventoryHud, FloydCustomScoreboard, FloydMobEsp,
        ) {
            if (FloydServerIdHider.enabled) FloydServerIdHider.toggle(notify = false)
            if (!FloydProfileIdHider.enabled) FloydProfileIdHider.toggle(notify = false)
            if (FloydNoHurtCamera.enabled) FloydNoHurtCamera.toggle(notify = false)
            if (FloydThirdPersonCrosshair.enabled) FloydThirdPersonCrosshair.toggle(notify = false)
            val configDir = tempDir.resolve("legacy-main")
            Files.createDirectories(configDir)
            Files.writeString(
                configDir.resolve("config.json"),
                """
                {
                  "serverIdHiderEnabled": true,
                  "profileIdHiderEnabled": false,
                  "hiderNoHurtCamera": true,
                  "hiderThirdPersonCrosshair": true,
                  "hiderNoArmorMode": "OTHERS"
                }
                """.trimIndent()
            )

            FloydSidecarConfig.withConfigDirForTest(configDir) { FloydSidecarConfig.loadExistingSidecars() }

            assertTrue(FloydServerIdHider.enabled)
            assertFalse(FloydProfileIdHider.enabled)
            assertTrue(FloydNoHurtCamera.enabled)
            assertTrue(FloydThirdPersonCrosshair.enabled)
            assertEquals("Others", FloydNoArmor.modeName())
        }

    @Test
    fun `upgrading without a name mappings sidecar keeps the mappings the main config restored`() =
        withModulesRestored(FloydNickHider) {
            FloydNickHider.clearNameMappings()
            val configDir = tempDir.resolve("no-sidecar")
            Files.createDirectories(configDir)
            val mainConfig = configDir.resolve("floydaddons-config.json")
            Files.writeString(mainConfig, """[{"name":"Neck Hider","enabled":true,"settings":{"Name Mappings":{"Alice":"Alpha"}}}]""")
            val config = ModuleConfig(mainConfig.toFile())
            config.modules["nick hider"] = FloydNickHider

            // ModuleManager's startup order.
            FloydSidecarConfig.withConfigDirForTest(configDir) {
                config.load()
                FloydSidecarConfig.loadExistingSidecars()
                config.save()
                FloydSidecarConfig.saveSidecars()
            }

            val expected = mapOf("Alice" to "Alpha")
            assertEquals(expected, FloydNickHider.nameMappings.toMap())
            val sidecar = JsonParser.parseString(Files.readString(configDir.resolve("name-mappings.json"))).asJsonObject
            assertEquals(expected, sidecar.entrySet().associate { it.key to it.value.asString })
            val saved = JsonParser.parseString(Files.readString(mainConfig)).asJsonArray.single().asJsonObject
            val savedMappings = saved.getAsJsonObject("settings").getAsJsonObject("Name Mappings")
            assertEquals(expected, savedMappings.entrySet().associate { it.key to it.value.asString })
        }

    @Test
    fun `an explicitly empty name mapping map stays empty across restarts without a sidecar`() =
        withModulesRestored(FloydNickHider) {
            FloydNickHider.clearNameMappings()
            val configDir = tempDir.resolve("empty-mappings")
            Files.createDirectories(configDir)
            // Only the name mappings sidecar is missing; an empty Mob ESP sidecar keeps its example out of the run.
            Files.writeString(configDir.resolve("mob-esp.json"), "[]")
            val mainConfig = configDir.resolve("floydaddons-config.json")
            Files.writeString(mainConfig, """[{"name":"Nick Hider","enabled":false,"settings":{"Name Mappings":{}}}]""")
            val config = ModuleConfig(mainConfig.toFile())
            config.modules["nick hider"] = FloydNickHider

            for (startup in 1..2) {
                // Reloading a saved X-Ray sidecar rebuilds world chunks, which needs a running client.
                Files.deleteIfExists(configDir.resolve("xray-opaque.json"))
                // ModuleManager's startup order.
                FloydSidecarConfig.withConfigDirForTest(configDir) {
                    config.load()
                    FloydSidecarConfig.loadExistingSidecars()
                    config.save()
                    FloydSidecarConfig.saveSidecars()
                }

                assertEquals(emptyMap(), FloydNickHider.nameMappings.toMap(), "mappings after startup $startup")
                val sidecar = JsonParser.parseString(Files.readString(configDir.resolve("name-mappings.json"))).asJsonObject
                assertEquals(emptySet(), sidecar.keySet(), "sidecar after startup $startup")
                val saved = JsonParser.parseString(Files.readString(mainConfig)).asJsonArray.single().asJsonObject
                assertEquals(emptySet(), saved.getAsJsonObject("settings").getAsJsonObject("Name Mappings").keySet(), "main config after startup $startup")
            }
        }

    /** Runs [block], then puts [modules] back as they were: on/off state and every saved setting. */
    private fun withModulesRestored(vararg modules: Module, block: () -> Unit) {
        val gson = Gson()
        val saved = modules.associateWith { module ->
            module.enabled to module.settings.mapNotNull { (name, setting) -> (setting as? Saving)?.let { name to it.write(gson) } }
        }
        try {
            block()
        } finally {
            for ((module, state) in saved) {
                if (module.enabled != state.first) module.toggle(notify = false)
                for ((name, json) in state.second) (module.settings.getValue(name) as Saving).read(json, gson)
            }
        }
    }
}

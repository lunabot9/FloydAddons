package gg.floyd.config

import com.google.gson.JsonObject
import gg.floyd.clickgui.settings.impl.StringSetting
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.impl.hiders.FloydNickHider
import gg.floyd.features.impl.misc.ConfigNotSavedException
import gg.floyd.features.impl.misc.FloydLocalControlJson
import gg.floyd.features.impl.render.FloydMobEsp
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloydSidecarConfigTest {
    @TempDir
    lateinit var configDir: Path

    @Test
    fun `fresh Floyd sidecar templates survive first empty save`() {
        val namesPath = configDir.resolve("name-mappings.json")
        val xrayPath = configDir.resolve("xray-opaque.json")
        val mobEspPath = configDir.resolve("mob-esp.json")

        FloydNickHider.clearNameMappings()
        FloydMobEsp.clearFilters()
        try {
            FloydSidecarConfig.withConfigDirForTest(configDir) {
                FloydSidecarConfig.loadExistingSidecars()
                val state = FloydSidecarConfig.state()
                val nameTemplate = Files.readString(namesPath)
                val xrayDefaults = Files.readString(xrayPath)
                val mobEspTemplate = Files.readString(mobEspPath)

                assertEquals(configDir.toString(), state["configDir"])
                assertEquals(true, state["preserveFreshNameTemplate"])
                assertEquals(true, state["preserveFreshMobEspTemplate"])
                assertEquals(namesPath.toString(), (state["nameMappings"] as Map<*, *>)["path"])
                assertEquals(true, (state["nameMappings"] as Map<*, *>)["exists"])
                assertEquals(xrayPath.toString(), (state["xrayOpaque"] as Map<*, *>)["path"])
                assertEquals(true, (state["xrayOpaque"] as Map<*, *>)["exists"])
                assertEquals(mobEspPath.toString(), (state["mobEsp"] as Map<*, *>)["path"])
                assertEquals(true, (state["mobEsp"] as Map<*, *>)["exists"])
                assertTrue(nameTemplate.contains("ExampleIGN"))
                assertTrue(xrayDefaults.contains("minecraft:glass"))
                assertTrue(xrayDefaults.contains("minecraft:black_stained_glass_pane"))
                assertTrue(mobEspTemplate.contains("Vanquisher"))
                assertEquals(emptySet(), FloydNickHider.mappingIds())
                assertEquals(emptySet(), FloydMobEsp.nameFilterIds())
                assertEquals(emptySet(), FloydMobEsp.typeFilterIds())

                FloydSidecarConfig.saveSidecars()

                assertEquals(nameTemplate, Files.readString(namesPath))
                assertEquals(mobEspTemplate, Files.readString(mobEspPath))

                FloydNickHider.addNameMapping("Technoblade", "Pig")
                FloydMobEsp.addNameFilter("Shadow Assassin")
                FloydMobEsp.addTypeFilter("minecraft:ghast")

                FloydSidecarConfig.saveSidecars()

                val savedNames = Files.readString(namesPath)
                val savedMobEsp = Files.readString(mobEspPath)
                assertTrue(savedNames.contains("Technoblade"))
                assertTrue(savedNames.contains("Pig"))
                assertTrue(savedMobEsp.contains("Shadow Assassin"))
                assertTrue(savedMobEsp.contains("minecraft:ghast"))
            }
        } finally {
            FloydNickHider.clearNameMappings()
            FloydMobEsp.clearFilters()
        }
    }

    private class ImageModule : Module(name = "Custom Cape", category = Category.COSMETIC, description = "Save test.") {
        var image by StringSetting("Image", "", 96, desc = "Image.")
    }

    @Test
    fun `a sidecar that cannot be written fails the save and the bridge answers config_not_saved`() {
        FloydNickHider.clearNameMappings()
        FloydMobEsp.clearFilters()
        try {
            // Only name-mappings.json read-only, then both it and the main config.
            for (mainReadOnly in listOf(false, true)) {
                val dir = Files.createDirectories(configDir.resolve(if (mainReadOnly) "both-read-only" else "sidecar-read-only"))
                val mainPath = dir.resolve("floydaddons-config.json")
                val namesPath = dir.resolve("name-mappings.json")
                val module = ImageModule().apply { image = "picked.png" }
                val config = ModuleConfig(mainPath.toFile()).also { it.modules["custom cape"] = module }
                val save = { saveConfigFiles(listOf(config), FloydSidecarConfig::saveSidecars) }
                FloydSidecarConfig.withConfigDirForTest(dir) {
                    FloydSidecarConfig.loadExistingSidecars()
                    FloydNickHider.addNameMapping("Technoblade", "Pig")
                    assertTrue(save())
                    val savedNames = Files.readString(namesPath)
                    val savedMain = Files.readString(mainPath)
                    val readOnly = listOfNotNull(namesPath, mainPath.takeIf { mainReadOnly })
                    readOnly.forEach { it.toFile().setWritable(false) }
                    try {
                        // Permissions do not stop a superuser, whose writes would succeed.
                        assumeFalse(Files.isWritable(namesPath))
                        FloydNickHider.addNameMapping("Dream", "Hidden")
                        module.image = "not-available.png"

                        assertFalse(save())
                        assertEquals(savedNames, Files.readString(namesPath))
                        if (mainReadOnly) assertEquals(savedMain, Files.readString(mainPath))
                        val persist = JsonObject().apply { addProperty("persist", true) }
                        val failure = assertFailsWith<ConfigNotSavedException> { FloydLocalControlJson.persistIfRequested(persist, save) }
                        assertEquals(500 to mapOf("ok" to false, "error" to "config_not_saved"), FloydLocalControlJson.failureResponse(failure))
                    } finally {
                        readOnly.forEach { it.toFile().setWritable(true) }
                    }
                }
            }
        } finally {
            FloydNickHider.clearNameMappings()
            FloydMobEsp.clearFilters()
        }
    }

    @Test
    fun `invalid Floyd sidecars clear stale runtime entries like Floyd loader`() {
        val namesPath = configDir.resolve("name-mappings.json")
        val mobEspPath = configDir.resolve("mob-esp.json")
        Files.createDirectories(configDir)
        Files.writeString(namesPath, "{ invalid")
        Files.writeString(mobEspPath, "{ invalid")

        FloydNickHider.clearNameMappings()
        FloydNickHider.addNameMapping("Technoblade", "Pig")
        FloydMobEsp.clearFilters()
        FloydMobEsp.addNameFilter("Shadow Assassin")
        FloydMobEsp.addTypeFilter("minecraft:zombie")

        try {
            FloydSidecarConfig.withConfigDirForTest(configDir) {
                FloydSidecarConfig.loadExistingSidecars()

                assertEquals(emptySet(), FloydNickHider.mappingIds())
                assertEquals(emptySet(), FloydMobEsp.nameFilterIds())
                assertEquals(emptySet(), FloydMobEsp.typeFilterIds())
            }
        } finally {
            FloydNickHider.clearNameMappings()
            FloydMobEsp.clearFilters()
        }
    }

    @Test
    fun `Floyd name mapping sidecars preserve key casing and remove case-insensitively`() {
        FloydNickHider.clearNameMappings()
        try {
            FloydNickHider.addNameMapping("Technoblade", "Pig")
            assertEquals(setOf("Technoblade"), FloydNickHider.mappingIds())
            assertTrue(FloydNickHider.removeNameMapping("technoblade"))
            assertEquals(emptySet(), FloydNickHider.mappingIds())

            FloydSidecarConfig.withConfigDirForTest(configDir) {
                Files.createDirectories(configDir)
                Files.writeString(configDir.resolve("name-mappings.json"), "{\"SomeIGN\":\"Fake\"}")
                FloydSidecarConfig.loadExistingSidecars()
                assertEquals(setOf("SomeIGN"), FloydNickHider.mappingIds())

                FloydSidecarConfig.saveSidecars()
                assertTrue(Files.readString(configDir.resolve("name-mappings.json")).contains("SomeIGN"))
            }
        } finally {
            FloydNickHider.clearNameMappings()
        }
    }

    @Test
    fun `Floyd name mapping sidecars preserve raw empty and whitespace strings`() {
        FloydNickHider.clearNameMappings()
        try {
            FloydSidecarConfig.withConfigDirForTest(configDir) {
                Files.createDirectories(configDir)
                Files.writeString(configDir.resolve("name-mappings.json"), "{\"\":\"BlankKey\",\"Whitespace\":\"   \",\"   \":\"BlankFind\"}")

                FloydSidecarConfig.loadExistingSidecars()

                assertEquals("BlankKey", FloydNickHider.nameMappings[""])
                assertEquals("   ", FloydNickHider.nameMappings["Whitespace"])
                assertEquals("BlankFind", FloydNickHider.nameMappings["   "])

                FloydSidecarConfig.saveSidecars()
                val saved = Files.readString(configDir.resolve("name-mappings.json"))
                assertTrue(saved.contains("\"\""))
                assertTrue(saved.contains("\"Whitespace\""))
                assertTrue(saved.contains("\"   \""))
            }
        } finally {
            FloydNickHider.clearNameMappings()
        }
    }

}

package gg.floyd.features.impl.render

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import net.minecraft.resources.Identifier
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FloydSkyBlockPackDisablerTest {
    @Test
    fun `custom mob parts keep their models instead of reverting to carrier boots`() {
        for (part in listOf("gold_golem/body", "gold_golem/head", "iron_golem/arm_left", "golemheart_5/cell_1")) {
            assertFalse(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(
                Identifier.parse("hypixel_skyblock:entity/$part"), true, false,
            ))
        }
        assertTrue(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(
            Identifier.parse("hypixel_skyblock:item/armor/some_boots"), true, false,
        ))
    }
    @Test
    fun `matches official SkyBlock packs and leaves other games alone`() {
        assertTrue(FloydSkyBlockPackPolicy.isOfficialSkyBlockPack("https://resourcepacks.hypixel.net/SkyBlock/test/84.zip"))
        assertFalse(FloydSkyBlockPackPolicy.isOfficialSkyBlockPack("https://assets.hypixel.net/bedwars/pack.zip"))
        assertFalse(FloydSkyBlockPackPolicy.isOfficialSkyBlockPack("https://example.com/SkyBlock/pack.zip"))
    }

    @Test
    fun `unknown paper carriers preserve SkyBlock textures while real vanilla items revert`() {
        val current = Identifier.parse("hypixel_skyblock:item/island_relevant/garden/pests/salty_nozzle")
        for (skyBlockId in listOf(null, "SALTY_NOZZLE", "FUTURE_ITEM")) {
            assertEquals(current, FloydSkyBlockItemModelPolicy.resolveBaseModel(
                current, skyBlockId, emptyMap(), vanillaItemModel = Identifier.parse("minecraft:paper"),
            ))
        }
        for (base in listOf("diamond_sword", "bow", "player_head", "leather_chestplate")) {
            val vanilla = Identifier.parse("minecraft:$base")
            assertEquals(vanilla, FloydSkyBlockItemModelPolicy.resolveBaseModel(
                current, "FUTURE_SKINNED_ITEM", emptyMap(), vanillaItemModel = vanilla,
            ))
        }
    }

    @Test
    fun `known legacy item still reverts to its mapped vanilla model`() {
        val current = Identifier.parse("hypixel_skyblock:item/weapon/aspect_of_the_void")
        val vanilla = Identifier.parse("minecraft:diamond_shovel")
        assertEquals(vanilla, FloydSkyBlockItemModelPolicy.resolveBaseModel(
            current, "ASPECT_OF_THE_VOID", mapOf("ASPECT_OF_THE_VOID" to vanilla),
            vanillaItemModel = Identifier.parse("minecraft:paper"),
        ))
    }

    @Test
    fun `quiver arrow reverts even without an item id`() {
        val current = Identifier.parse("hypixel_skyblock:item/quiver_arrow")
        val arrow = Identifier.parse("minecraft:arrow")
        assertEquals(arrow, FloydSkyBlockItemModelPolicy.resolveBaseModel(current, null, emptyMap(), arrow, Identifier.parse("minecraft:paper")))
    }

    @Test
    fun `missing item model passes through for synthetic cross mod HUD previews`() {
        assertFalse(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(null, true, false))
        assertFalse(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(Identifier.parse("minecraft:paper"), true, false))
        assertFalse(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(Identifier.parse("hypixel_skyblock:test"), false, false))
        assertTrue(FloydSkyBlockItemModelPolicy.shouldReplaceCurrentModel(Identifier.parse("hypixel_skyblock:test"), true, false))
    }

    @Test
    fun `Noamm item data does not invent paper or bottle replacements for new nozzle controls`() {
        val data = javaClass.getResourceAsStream("/floyd_skyblock_items.json")!!.reader().use(JsonParser::parseReader).asJsonObject
        for (id in listOf("BASIC_NOZZLE", "JUICY_NOZZLE", "SALTY_NOZZLE", "JUICY_SPRAYONATOR", "SALTY_SPRAYONATOR")) {
            assertFalse(data.has(id), "$id must use its complete original pack model")
        }
        for ((id, model) in mapOf("ASPECT_OF_THE_VOID" to "minecraft:diamond_shovel", "TERMINATOR" to "minecraft:bow", "SUPERBOOM_TNT" to "minecraft:tnt")) {
            assertEquals(model, data[id].asJsonObject["model"].asString)
        }
        assertNotNull(data["SPRAYONATOR"].asJsonObject["texture"])
    }

    @Test
    fun `bundled pack includes base models and every custom model referenced by item definitions`() {
        val entries = bundledEntries()
        assertTrue(entries.keys.count { it.startsWith("assets/hypixel_skyblock/models/") } > 1000)
        for ((path, content) in entries) {
            if (!path.startsWith("assets/hypixel_skyblock/items/") || !path.endsWith(".json")) continue
            val root = JsonParser.parseString(content.toString(Charsets.UTF_8))
            for (model in modelReferences(root)) {
                if (!model.startsWith("hypixel_skyblock:")) continue
                val modelPath = "assets/hypixel_skyblock/models/${model.substringAfter(':')}.json"
                assertTrue(entries.containsKey(modelPath), "$path references absent $modelPath")
            }
        }
    }

    @Test
    fun `bundled fallback retains new salty sprayonator and nozzle definitions with head textures`() {
        val entries = bundledEntries()
        for (name in listOf("basic_nozzle", "juicy_nozzle", "salty_nozzle", "salty_sprayonator")) {
            assertNotNull(entries["assets/hypixel_skyblock/items/item/island_relevant/garden/pests/$name.json"])
            assertNotNull(entries["assets/hypixel_skyblock/textures/entity/uncategorized/$name.png"])
        }
        for (name in listOf("salty_sprayonator_basic_nozzle", "salty_sprayonator_juicy_nozzle")) {
            assertNotNull(entries["assets/hypixel_skyblock/textures/entity/uncategorized/$name.png"])
        }
    }

    @Test
    fun `old legacy-only cached pack is rejected while complete fallback is accepted`() {
        val legacy = Files.createTempFile("floyd-legacy-pack", ".zip")
        val complete = Files.createTempFile("floyd-complete-pack", ".zip")
        try {
            ZipOutputStream(Files.newOutputStream(legacy)).use {
                it.putNextEntry(ZipEntry("assets/hypixel_skyblock/items/test.json"))
                it.write("{}".toByteArray())
                it.closeEntry()
            }
            javaClass.getResourceAsStream("/floyd_skyblock_pack_fallback.zip")!!.use { Files.copy(it, complete, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
            assertFalse(FloydSkyBlockPackContentPolicy.hasCompleteItemAssets(legacy))
            assertTrue(FloydSkyBlockPackContentPolicy.hasCompleteItemAssets(complete))
        } finally {
            Files.deleteIfExists(legacy)
            Files.deleteIfExists(complete)
        }
    }

    @Test
    fun `complete cached server pack receives missing nozzle assets without overriding live files`() {
        val cached = Files.createTempFile("floyd-cached-official", ".zip")
        var merged = cached
        val preserved = "assets/hypixel_skyblock/models/item/live.json"
        val nozzle = "assets/hypixel_skyblock/items/item/island_relevant/garden/pests/salty_nozzle.json"
        val nozzleTexture = "assets/hypixel_skyblock/textures/entity/uncategorized/salty_nozzle.png"
        // Simulate a newer live definition for an existing bundled item: it must take precedence.
        val liveOverride = "assets/hypixel_skyblock/items/item/island_relevant/garden/pests/basic_nozzle.json"
        try {
            ZipOutputStream(Files.newOutputStream(cached)).use { zip ->
                for ((name, body) in mapOf("pack.mcmeta" to "live metadata", preserved to "{}", liveOverride to "live override")) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(body.toByteArray())
                    zip.closeEntry()
                }
            }
            assertTrue(FloydSkyBlockPackContentPolicy.hasCompleteItemAssets(cached))
            merged = FloydSkyBlockPackContentPolicy.supplementMissingAssets(
                cached, javaClass.getResourceAsStream("/floyd_skyblock_pack_fallback.zip")!!,
            )
            ZipFile(merged.toFile()).use { zip ->
                assertNotNull(zip.getEntry(nozzle))
                assertNotNull(zip.getEntry(nozzleTexture))
                assertEquals("live override", zip.getInputStream(zip.getEntry(liveOverride)).reader().readText())
                assertEquals("live metadata", zip.getInputStream(zip.getEntry("pack.mcmeta")).reader().readText())
            }
            // The active cache can remain open during reload; supplementation must not modify it.
            ZipFile(cached.toFile()).use { assertEquals(3, it.size()) }
            assertEquals(merged, FloydSkyBlockPackContentPolicy.supplementMissingAssets(
                merged, javaClass.getResourceAsStream("/floyd_skyblock_pack_fallback.zip")!!,
            ))
        } finally {
            if (merged != cached) Files.deleteIfExists(merged)
            Files.deleteIfExists(cached)
        }
    }

    private fun bundledEntries(): Map<String, ByteArray> = buildMap {
        ZipInputStream(javaClass.getResourceAsStream("/floyd_skyblock_pack_fallback.zip")!!).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) put(entry.name, zip.readBytes())
            }
        }
    }

    private fun modelReferences(element: JsonElement): List<String> = buildList {
        if (element.isJsonObject) {
            for ((key, value) in element.asJsonObject.entrySet()) {
                if (key == "model" && value.isJsonPrimitive) add(value.asString)
                else addAll(modelReferences(value))
            }
        } else if (element.isJsonArray) {
            for (value in element.asJsonArray) addAll(modelReferences(value))
        }
    }

    @Test
    fun `pack heads remain three dimensional skulls`() {
        val head = Identifier.parse("minecraft:player_head")
        assertEquals(head, FloydSkyBlockItemModelPolicy.selectRenderableModel(Identifier.parse("hypixel_skyblock:head"), true, head))
    }

    @Test
    fun `non-head vanilla fallbacks still apply`() {
        val other = Identifier.parse("hypixel_skyblock:sword")
        assertEquals(other, FloydSkyBlockItemModelPolicy.selectRenderableModel(other, false, Identifier.parse("minecraft:player_head")))
    }

    private fun syntheticPack(withHeadTexture: Boolean): Path {
        val path = Files.createTempFile("floyd-live-heads-", ".zip")
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            fun write(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            write("pack.mcmeta", """{"pack":{"pack_format":42,"description":"test"}}""".toByteArray())
            // A regular item def (direct model ref) so the pack has resolvable base models, like a real pack.
            write(
                "assets/hypixel_skyblock/items/item/misc/paper.json",
                """{"model":"minecraft:item/paper"}""".toByteArray(),
            )
            write(
                "assets/hypixel_skyblock/items/item/abiphones/abiphone_basic.json",
                (
                    """{"model":{"type":"minecraft:special","base":"minecraft:item/template_skull",""" +
                        """"model":{"type":"minecraft:head","kind":"player","texture":"hypixel_skyblock:abiphone/abiphone_basic"}}}"""
                ).toByteArray(),
            )
            if (withHeadTexture) {
                write("assets/hypixel_skyblock/textures/abiphone/abiphone_basic.png", byteArrayOf(1, 2, 3, 4))
            }
            write("assets/hypixel_skyblock/textures/gui/irrelevant.png", byteArrayOf(9, 9, 9))
        }
        return path
    }

    @Test
    fun `inspect auto-discovers head skin references from the live pack`() {
        val input = syntheticPack(withHeadTexture = true)
        try {
            val result = FloydSkyBlockLivePackCache.inspect(input)
            assertEquals(
                Identifier.parse("hypixel_skyblock:abiphone/abiphone_basic"),
                result.headSkins[Identifier.parse("hypixel_skyblock:item/abiphones/abiphone_basic")],
            )
        } finally {
            Files.deleteIfExists(input)
        }
    }

    @Test
    fun `sanitize preserves head skin textures while still stripping unrelated textures`() {
        val input = syntheticPack(withHeadTexture = true)
        val output = Files.createTempFile("floyd-live-sanitized-", ".zip")
        try {
            val result = FloydSkyBlockLivePackCache.sanitize(input, output)
            ZipFile(output.toFile()).use { zip ->
                assertNotNull(
                    zip.getEntry("assets/hypixel_skyblock/textures/abiphone/abiphone_basic.png"),
                    "head skin texture must be preserved so new heads render",
                )
                assertNull(
                    zip.getEntry("assets/hypixel_skyblock/textures/gui/irrelevant.png"),
                    "unrelated textures must stay stripped",
                )
            }
            assertNotNull(result.headSkins[Identifier.parse("hypixel_skyblock:item/abiphones/abiphone_basic")])
        } finally {
            Files.deleteIfExists(input)
            Files.deleteIfExists(output)
        }
    }

    @Test
    fun `bundled fallback pack keeps complete abiphone model and texture`() {
        val resource = javaClass.getResourceAsStream("/floyd_skyblock_pack_fallback.zip")
        assertNotNull(resource)
        val tmp = Files.createTempFile("floyd-fallback-", ".zip")
        try {
            Files.copy(resource, tmp, StandardCopyOption.REPLACE_EXISTING)
            val result = FloydSkyBlockLivePackCache.inspect(tmp)
            val item = Identifier.parse("hypixel_skyblock:item/abiphones/abiphone_basic")
            assertEquals(Identifier.parse("minecraft:item/paper"), result.baseModels[item])
            ZipFile(tmp.toFile()).use { zip ->
                assertNotNull(zip.getEntry("assets/hypixel_skyblock/models/item/abiphones/abiphone_basic.json"))
                assertNotNull(zip.getEntry("assets/hypixel_skyblock/textures/item/abiphones/abiphone_basic.png"))
            }
            val vanilla = Identifier.parse("minecraft:paper")
            assertEquals(item, FloydSkyBlockItemModelPolicy.resolveBaseModel(
                item, "UNKNOWN_ABIPHONE", emptyMap(), vanillaItemModel = vanilla,
            ))
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
}

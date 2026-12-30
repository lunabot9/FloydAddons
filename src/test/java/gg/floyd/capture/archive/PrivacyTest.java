package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class PrivacyTest {
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final String REFERENCE_DATA_SHA256 = "daaa8c5e9d6755ea0d576b8fcdd58573aa73d08bda9506921260adf52a6b3fca";

    @Test
    void dimensionsMustBeKnownVanillaIdsNotMerelyWellSpelled() {
        for (String known : new String[] {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"}) {
            assertEquals(known, Privacy.dimension(known));
        }
        // Spelled like a registry ID, so the old character check let each of these through.
        for (String leak : new String[] {"islands:alice_07", "minecraft:alice_07", "hypixel:private_island",
            "mc.hypixel.net:25565", "192.168.0.10:25565", "2001:db8::1", "Notch", "", "minecraft:"}) {
            assertEquals(Privacy.UNKNOWN_DIMENSION, Privacy.dimension(leak), leak);
        }
        assertEquals(Privacy.UNKNOWN_DIMENSION, Privacy.dimension(null));
    }

    @Test
    void registryItemsMustBePublicVanillaItems() {
        assertEquals("minecraft:diamond_pickaxe", Privacy.itemId("minecraft:diamond_pickaxe"));
        assertEquals("minecraft:air", Privacy.itemId("minecraft:air"));
        for (String leak : new String[] {"minecraft:alice_07", "islands:alice_07", "Notch", "minecraft:steve's_house",
            "minecraft:a b", "", null}) {
            assertEquals(Privacy.UNKNOWN_ITEM_ID, Privacy.itemId(leak), String.valueOf(leak));
        }
    }

    @Test
    void skyblockIdsMustBePublicItemConstants() {
        assertEquals("ASPECT_OF_THE_VOID", Privacy.skyblockId("ASPECT_OF_THE_VOID"));
        assertNull(Privacy.skyblockId(null));
        // Well-spelled constants that are not public items, and text that is not a constant at all.
        for (String leak : new String[] {"ALICE_07", "STEVE", "123e4567-e89b-42d3-a456-426614174000", "Purse: 1,234,567",
            "notch", "§6Legendary", "_LEADING", "", "{\"uuid\":\"123e4567-e89b-42d3-a456-426614174000\"}"}) {
            assertEquals(Privacy.UNKNOWN_SKYBLOCK_ID, Privacy.skyblockId(leak), leak);
        }
    }

    /**
     * Schema-1 readers validate every archived string against the reference recorder's allow-list
     * ({@code skycap-allowed-ids.txt} at reference-recorder commit 53b00ae): its 8,767 data lines, in order, hash to
     * {@link #REFERENCE_DATA_SHA256}. Every one of them must stay recordable, Astraea, the item the port once lost,
     * among them.
     */
    @Test
    void theAllowListHoldsEveryReferenceEntry() throws Exception {
        assertEquals("ASTRAEA", Privacy.skyblockId("ASTRAEA"));
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        int lines = 0;
        try (InputStream in = Privacy.class.getResourceAsStream("/floyd_capture_allowed_ids.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isEmpty() || line.charAt(0) == '#') continue;
                digest.update((line + "\n").getBytes(StandardCharsets.UTF_8));
                lines++;
            }
        }
        assertEquals(8767, lines);
        assertEquals(REFERENCE_DATA_SHA256, HexFormat.of().formatHex(digest.digest()));
    }

    @Test
    void posesAreTheClosedVanillaSet() {
        assertEquals("SWIMMING", Privacy.enumName("SWIMMING"));
        assertNull(Privacy.enumName("ALICE_07"));
        assertNull(Privacy.enumName(null));
    }

    @Test
    void entityTypesAndStateNamesKeepOnlyTheVanillaNamespace() {
        assertEquals("minecraft:zombie", Privacy.entityType("minecraft:zombie"));
        assertEquals(Privacy.UNKNOWN_ENTITY, Privacy.entityType("islands:alice_07"));
        assertEquals(Privacy.UNKNOWN_ENTITY, Privacy.entityType("mc.hypixel.net:25565"));
        assertEquals("minecraft:oak_stairs[facing=east,half=bottom]", Privacy.blockStateName("minecraft:oak_stairs[facing=east,half=bottom]"));
        assertEquals(Privacy.UNKNOWN_STATE, Privacy.blockStateName("minecraft:sign[text=Hello Steve]"));
        assertEquals(Privacy.UNKNOWN_STATE, Privacy.blockStateName("hypixel.net:block"));
        assertEquals(Privacy.UNKNOWN_STATE, Privacy.blockStateName("islands:alice_07"));
    }

    @Test
    void toolTagsComeFromItemIdentityOnly() {
        assertEquals(CaptureFormat.TOOL_AOTV, Privacy.toolTag("minecraft:diamond_shovel", "ASPECT_OF_THE_VOID"));
        assertEquals(CaptureFormat.TOOL_AOTE, Privacy.toolTag("minecraft:diamond_sword", "ASPECT_OF_THE_END"));
        assertEquals(CaptureFormat.TOOL_GRAPPLE, Privacy.toolTag("minecraft:fishing_rod", "GRAPPLING_HOOK"));
        assertEquals(CaptureFormat.TOOL_DRILL, Privacy.toolTag("minecraft:prismarine_shard", "TITANIUM_DRILL_4"));
        assertEquals(CaptureFormat.TOOL_HOE, Privacy.toolTag("minecraft:diamond_hoe", "THEORETICAL_HOE_WHEAT_3"));
        assertEquals(CaptureFormat.TOOL_OTHER, Privacy.toolTag("minecraft:leather_boots", "FARMER_SHOES"));
        assertEquals(CaptureFormat.TOOL_PICKAXE, Privacy.toolTag("minecraft:diamond_pickaxe", null));
        assertEquals(CaptureFormat.TOOL_ROD, Privacy.toolTag("minecraft:fishing_rod", "ROD_OF_THE_SEA"));
        assertEquals(CaptureFormat.TOOL_OTHER, Privacy.toolTag("minecraft:blaze_rod", "ENCHANTED_BLAZE_ROD"));
        assertEquals(CaptureFormat.TOOL_NONE, Privacy.toolTag("minecraft:air", null));
    }

    @Test
    void heldItemsDropPersonalDataAndKeepTheEtherwarpFlag() {
        Rec.Held aotv = Privacy.held("minecraft:diamond_shovel", "ASPECT_OF_THE_VOID", true);
        assertEquals(CaptureFormat.TOOL_FLAG_ETHERWARP, aotv.toolFlags());
        Rec.Held pet = Privacy.held("minecraft:player_head", "{\"uuid\":\"123e4567-e89b-42d3-a456-426614174000\"}", false);
        assertEquals(Privacy.UNKNOWN_SKYBLOCK_ID, pet.skyblockId());
        assertEquals(Privacy.UNKNOWN_ITEM_ID, Privacy.held("Steve's sword", null, false).itemId());
        assertEquals(Rec.Held.EMPTY, Privacy.held("minecraft:air", "ANYTHING", true));
    }

    /** A synthetic username as a custom item ID and as a dimension must never reach the bytes of an archive. */
    @Test
    void syntheticUsernamesNeverSurviveRecording() throws Exception {
        Rec.Held held = Privacy.held("minecraft:diamond_sword", "ALICE_07", false);
        assertEquals("minecraft:diamond_sword", held.itemId());
        assertEquals(Privacy.UNKNOWN_SKYBLOCK_ID, held.skyblockId());
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        ArchiveWriter archive = new ArchiveWriter(sink, new FakeStates(), "{}");
        archive.write(new Rec.World(0, 1, Privacy.dimension("islands:alice_07"), CaptureFormat.SERVER_MULTIPLAYER, -4, 24));
        archive.write(new Rec.Tick(1, 2, 1000, 0, 0, 0, 0, 0, 0, 0F, 0F, 0F, 1, "STANDING", 1.62F, 0.1F, Fixture.MODIFIERS, 0, 0,
            0F, 0F, 0, held, CaptureFormat.SCREEN_NONE, 0F, 0, 0, 0));
        archive.finish("{}");
        ArchiveReader decoded = ArchiveReader.read(sink.toByteArray());
        assertTrue(decoded.strings.values().contains(Privacy.UNKNOWN_DIMENSION));
        assertTrue(decoded.strings.values().contains(Privacy.UNKNOWN_SKYBLOCK_ID));
        for (String value : decoded.strings.values()) assertFalse(value.toLowerCase().contains("alice"), value);
        // The writer is the last line of defence if a caller forgets to scrub.
        ArchiveWriter strict = new ArchiveWriter(new ByteArrayOutputStream(), new FakeStates(), "{}");
        assertThrows(IllegalArgumentException.class,
            () -> strict.write(new Rec.World(0, 1, "islands:alice_07", CaptureFormat.SERVER_MULTIPLAYER, -4, 24)));
        assertThrows(IllegalArgumentException.class,
            () -> strict.write(new Rec.Attack(0, 1, CaptureFormat.HIT_NONE, CaptureFormat.TOOL_OTHER, "minecraft:alice_07")));
        Rec.Held leaked = new Rec.Held("minecraft:stick", "ALICE_07", CaptureFormat.TOOL_OTHER, 0);
        assertThrows(IllegalArgumentException.class, () -> strict.write(new Rec.Tick(1, 2, 1000, 0, 0, 0, 0, 0, 0, 0F, 0F, 0F, 1,
            "STANDING", 1.62F, 0.1F, Fixture.MODIFIERS, 0, 0, 0F, 0F, 0, leaked, CaptureFormat.SCREEN_NONE, 0F, 0, 0, 0)));
    }

    @Test
    void headerCarriesOnlyTheRandomSessionIdAndFixedKeys() {
        UUID session = UUID.randomUUID();
        String json = SessionHeader.json("5.8", session, Instant.parse("2026-12-09T12:34:56.789Z"), 42,
            "Windows 11", "amd64", Fixture.SETTINGS, 4, 1 << 16);
        JsonObject header = JsonParser.parseString(json).getAsJsonObject();
        assertEquals(Set.of("format", "schemaVersion", "minecraftVersion", "recorderVersion", "sessionId", "startedUtc",
            "startNanos", "os", "osArch", "worldRadiusChunks", "ringCapacity", "settings", "enums"), header.keySet());
        assertEquals("windows", header.get("os").getAsString());
        assertEquals("x86_64", header.get("osArch").getAsString());
        assertEquals("2026-12-09T12:34:56Z", header.get("startedUtc").getAsString());
        var uuids = UUID_TEXT.matcher(json).results().map(match -> match.group()).toList();
        assertEquals(List.of(session.toString()), uuids);
        assertFalse(json.contains(System.getProperty("user.name")));
        assertEquals("macos", SessionHeader.osFamily("Mac OS X"));
        assertEquals("aarch64", SessionHeader.archFamily("aarch64"));
    }

    /** Well spelled in the vanilla namespace is still not vanilla. */
    @Test
    void entityTypesAndBlockStatesMustBeRealVanillaRegistryEntries() {
        assertEquals(Privacy.UNKNOWN_ENTITY, Privacy.entityType("minecraft:alice_07"));
        assertEquals("minecraft:zombie", Privacy.entityType("minecraft:zombie"));
        for (String leak : new String[] {"minecraft:alice_07", "minecraft:alice_07[owner=alice_07]",
            "minecraft:stone[owner=alice_07]", "minecraft:oak_stairs[facing=alice_07]", "minecraft:oak_stairs[facing=east=west]",
            "minecraft:oak_stairs[facing=east,]", "minecraft:oak_stairs[]"}) {
            assertEquals(Privacy.UNKNOWN_STATE, Privacy.blockStateName(leak), leak);
        }
        assertEquals("minecraft:water[level=0]", Privacy.blockStateName("minecraft:water[level=0]"));
        assertEquals("minecraft:stone", Privacy.blockStateName("minecraft:stone"));
        assertThrows(IllegalArgumentException.class, () -> new ArchiveWriter(new ByteArrayOutputStream(), new FakeStates(), "{}")
            .write(new Rec.Frame(1, 1, 0, 0, 0, 0F, 0, 0, 0, 0, 0, 0F, 0F, 0, 0,
                new Rec.Hit(CaptureFormat.HIT_ENTITY, 0, 0, 0, 0, 0, "minecraft:alice_07", 0, 0, 0, 0))));
    }

    @Test
    void preloadLeavesTheTickThreadWithNothingToRead() {
        Privacy.preload();
        Privacy.preload();
        assertEquals("minecraft:overworld", Privacy.dimension("minecraft:overworld"));
    }
}

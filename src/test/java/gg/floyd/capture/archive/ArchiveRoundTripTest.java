package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ArchiveRoundTripTest {
    @Test
    void fixtureDecodesFieldForField() throws Exception {
        byte[] bytes = Fixture.bytes();
        writeFixtureForExternalReaders(bytes);
        ArchiveReader archive = ArchiveReader.read(bytes);
        assertFalse(archive.truncated);
        assertEquals(CaptureFormat.HEADER, archive.frames.getFirst().type());
        assertEquals(CaptureFormat.FOOTER, archive.frames.getLast().type());

        JsonObject header = JsonParser.parseString(archive.header()).getAsJsonObject();
        assertEquals("skycap", header.get("format").getAsString());
        assertEquals(1, header.get("schemaVersion").getAsInt());
        assertEquals("26.2", header.get("minecraftVersion").getAsString());
        assertEquals(Fixture.SESSION.toString(), header.get("sessionId").getAsString());
        assertEquals("linux", header.get("os").getAsString());
        assertEquals(0.5, header.getAsJsonObject("settings").get("sensitivity").getAsDouble());
        assertTrue(header.getAsJsonObject("settings").get("rawMouseInput").getAsBoolean());

        List<ArchiveReader.Frame> frames = archive.ofType(CaptureFormat.FRAME);
        assertEquals(120, frames.size());
        DataInputStream first = frames.getFirst().data();
        assertEquals(1, first.readLong());
        assertEquals(Fixture.START + Fixture.TICK_NANOS / 3, first.readLong());
        assertEquals(0, first.readLong());
        assertEquals(CaptureFormat.SCREEN_NONE, first.readUnsignedByte());
        assertEquals(CaptureFormat.FRAME_TURNED | CaptureFormat.FRAME_FOCUSED | CaptureFormat.FRAME_MOUSE_GRABBED, first.readUnsignedByte());
        assertEquals(0F, first.readFloat());
        assertEquals(4.0, first.readDouble());
        assertEquals(0.0, first.readDouble());
        assertEquals(0.5 / 0.15, first.readDouble());
        first.readDouble();
        first.readLong();
        assertEquals(0.5F, first.readFloat());
        first.readFloat();
        assertEquals(0.5, first.readDouble());
        first.readDouble();
        assertEquals(CaptureFormat.HIT_BLOCK, first.readUnsignedByte());
        assertEquals(1, first.readInt());
        assertEquals(-61, first.readInt());
        assertEquals(1, first.readInt());
        assertEquals(1, first.readUnsignedByte());
        assertEquals("minecraft:stone", archive.stateNames.get(first.readInt()));
        assertEquals(1.5, first.readDouble());
        first.readDouble();
        first.readDouble();
        assertEquals(2.1, first.readDouble());
        assertEquals(0, first.available());

        DataInputStream entity = frames.get(1).data();
        entity.skipNBytes(8 * 3 + 2 + 4 + 8 * 4 + 8 + 4 * 2 + 8 * 2);
        assertEquals(CaptureFormat.HIT_ENTITY, entity.readUnsignedByte());
        assertEquals("minecraft:zombie", archive.strings.get(entity.readInt()));

        List<ArchiveReader.Frame> ticks = archive.ofType(CaptureFormat.TICK);
        assertEquals(40, ticks.size());
        DataInputStream tick = ticks.get(29).data();
        assertEquals(30, tick.readLong());
        tick.readLong();
        assertEquals(1030, tick.readLong());
        assertEquals(0.5 + 0.25 * 30 + 20, tick.readDouble());
        tick.skipNBytes(8 * 5 + 4 * 3 + 4);
        assertEquals("STANDING", archive.strings.get(tick.readInt()));
        tick.skipNBytes(4 * 2 + 4 * 2 + 8 * 7 + 2 * 9 + 2 + 1 + 4 * 2 + 1);
        assertEquals("minecraft:diamond_shovel", archive.strings.get(tick.readInt()));
        assertEquals("ASPECT_OF_THE_VOID", archive.strings.get(tick.readInt()));
        assertEquals(CaptureFormat.TOOL_AOTV, tick.readUnsignedByte());
        assertEquals(CaptureFormat.TOOL_FLAG_ETHERWARP, tick.readUnsignedByte());

        Set<Integer> kinds = new HashSet<>();
        for (ArchiveReader.Frame event : archive.ofType(CaptureFormat.EVENT)) kinds.add(event.data().readUnsignedByte());
        assertEquals(Set.of(CaptureFormat.EVENT_TELEPORT, CaptureFormat.EVENT_VELOCITY, CaptureFormat.EVENT_MODIFIERS, CaptureFormat.EVENT_BLOCK_BREAK,
            CaptureFormat.EVENT_ATTACK, CaptureFormat.EVENT_USE, CaptureFormat.EVENT_BOOKMARK), kinds);

        JsonObject footer = JsonParser.parseString(archive.frames.getLast().text()).getAsJsonObject();
        assertEquals(120, footer.get("frames").getAsInt());
        assertEquals(40, footer.get("ticks").getAsInt());
        assertEquals("user_toggle", footer.get("closeReason").getAsString());
    }

    @Test
    void definitionsPrecedeEveryReference() throws Exception {
        ArchiveReader archive = ArchiveReader.read(Fixture.bytes());
        Set<Integer> strings = new HashSet<>();
        Set<Integer> states = new HashSet<>();
        for (ArchiveReader.Frame frame : archive.frames) {
            DataInputStream d = frame.data();
            switch (frame.type()) {
                case CaptureFormat.STRING_DEF -> strings.add(d.readInt());
                case CaptureFormat.STATE_DEF -> states.add(d.readInt());
                case CaptureFormat.BLOCK_DELTA -> {
                    d.skipNBytes(8 + 8 + 12);
                    assertTrue(states.contains(d.readInt()));
                    assertTrue(states.contains(d.readInt()));
                }
                case CaptureFormat.WORLD -> {
                    d.skipNBytes(16);
                    assertTrue(strings.contains(d.readInt()));
                }
                default -> {
                }
            }
        }
        assertEquals(Set.of(FakeStates.AIR, FakeStates.STONE, FakeStates.DIRT, FakeStates.WATER), states);
    }

    @Test
    void syncFlushedPrefixIsReadableWithoutFooter() throws Exception {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        ArchiveWriter archive = new ArchiveWriter(sink, new FakeStates(), "{\"format\":\"skycap\"}");
        archive.write(new Rec.World(0, 1, "minecraft:overworld", CaptureFormat.SERVER_SINGLEPLAYER, -4, 24));
        archive.write(new Rec.Bookmark(0, 2, 1, 1, 2, 3));
        archive.flush();
        archive.write(new Rec.Bookmark(0, 3, 2, 1, 2, 3));
        byte[] crashed = sink.toByteArray();
        ArchiveReader prefix = ArchiveReader.read(crashed);
        assertTrue(prefix.truncated);
        assertEquals(List.of(CaptureFormat.HEADER, CaptureFormat.STRING_DEF, CaptureFormat.WORLD, CaptureFormat.EVENT),
            prefix.frames.stream().map(ArchiveReader.Frame::type).toList());
    }

    @Test
    void unsanitizedStringIsRefusedWithoutAPartialFrame() throws Exception {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        ArchiveWriter archive = new ArchiveWriter(sink, new FakeStates(), "{}");
        Rec.Attack leak = new Rec.Attack(0, 1, CaptureFormat.HIT_NONE, CaptureFormat.TOOL_OTHER, "Steve's 1,234 coins");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> archive.write(leak));
        archive.write(new Rec.Attack(0, 2, CaptureFormat.HIT_NONE, CaptureFormat.TOOL_OTHER, "minecraft:stick"));
        archive.finish("{}");
        ArchiveReader decoded = ArchiveReader.read(sink.toByteArray());
        assertEquals(List.of(CaptureFormat.HEADER, CaptureFormat.STRING_DEF, CaptureFormat.EVENT, CaptureFormat.FOOTER),
            decoded.frames.stream().map(ArchiveReader.Frame::type).toList());
        assertEquals(List.of("minecraft:stick"), List.copyOf(decoded.strings.values()));
        assertFalse(new String(sink.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1).contains("Steve"));
    }

    @Test
    void gzipIsStandardAndHasNoTimestampOrName() throws Exception {
        byte[] bytes = Fixture.bytes();
        assertArrayEquals(new byte[] {0x1f, (byte) 0x8b, 8, 0, 0, 0, 0, 0}, Arrays.copyOf(bytes, 8));
    }

    /** The Gradle test task names the per-target build folder; the archive stays out of the source tree. */
    private static void writeFixtureForExternalReaders(byte[] bytes) throws Exception {
        String directory = System.getProperty("floydaddons.capture.fixtureDir");
        if (directory == null) return;
        Path path = Path.of(directory, "gameplay-capture-roundtrip.skycap.gz");
        Files.createDirectories(path.getParent());
        Files.write(path, bytes);
    }
}

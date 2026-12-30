package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

class SectionDedupTest {
    private final ByteArrayOutputStream sink = new ByteArrayOutputStream();

    private ArchiveWriter open() throws Exception {
        return new ArchiveWriter(sink, new FakeStates(), "{}");
    }

    private ArchiveReader close(ArchiveWriter archive) throws Exception {
        archive.finish("{}");
        return ArchiveReader.read(sink.toByteArray());
    }

    private static Rec.SectionSnapshot section(int cx, int sy, int cz, int[] ids) {
        int[] copy = ids.clone();
        return new Rec.SectionSnapshot(0, cx, sy, cz, () -> copy);
    }

    @Test
    void contentIsStoredOncePerHashAndPlacedOncePerPosition() throws Exception {
        ArchiveWriter archive = open();
        int[] mixed = Fixture.mixed();
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(section(0, 0, 0, mixed));
        archive.write(section(0, 0, 0, mixed));
        archive.write(new Rec.Column(0, 1, 0, true));
        archive.write(section(1, 0, 0, mixed));
        ArchiveReader decoded = close(archive);
        assertEquals(1, decoded.ofType(CaptureFormat.SECTION_BLOB).size());
        assertEquals(2, decoded.ofType(CaptureFormat.SECTION_PLACE).size());
        long hash = decoded.ofType(CaptureFormat.SECTION_BLOB).getFirst().data().readLong();
        assertEquals(ArchiveReader.sectionHash(mixed), hash);
    }

    @Test
    void deltasUntrackAndWorldChangesForceAFreshPlacement() throws Exception {
        ArchiveWriter archive = open();
        int[] stone = Fixture.fill(FakeStates.STONE);
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(section(0, 0, 0, stone));
        archive.write(new Rec.BlockDelta(0, 1, 3, 4, 5, FakeStates.STONE, FakeStates.AIR));
        archive.write(section(0, 0, 0, stone));
        archive.write(new Rec.Column(0, 0, 0, false));
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(section(0, 0, 0, stone));
        archive.write(new Rec.World(0, 2, "minecraft:the_end", CaptureFormat.SERVER_SINGLEPLAYER, 0, 16));
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(section(0, 0, 0, stone));
        ArchiveReader decoded = close(archive);
        assertEquals(1, decoded.ofType(CaptureFormat.SECTION_BLOB).size());
        assertEquals(4, decoded.ofType(CaptureFormat.SECTION_PLACE).size());
        assertEquals(FakeStates.STONE, decoded.blockAt(3, 4, 5));
    }

    @Test
    void deltaReplayReconstructsTheGrid() throws Exception {
        ArchiveWriter archive = open();
        archive.write(new Rec.Column(0, -1, 2, true));
        archive.write(section(-1, -4, 2, Fixture.mixed()));
        archive.write(new Rec.BlockDelta(0, 1, -8, -64, 40, FakeStates.DIRT, FakeStates.STONE));
        archive.write(new Rec.BlockDelta(0, 2, -8, -57, 40, FakeStates.DIRT, FakeStates.AIR));
        ArchiveReader decoded = close(archive);
        assertEquals(FakeStates.STONE, decoded.blockAt(-8, -64, 40));
        assertEquals(FakeStates.AIR, decoded.blockAt(-8, -57, 40));
        assertEquals(FakeStates.WATER, decoded.blockAt(-8, -56, 40));
        assertEquals(FakeStates.DIRT, decoded.blockAt(-16, -64, 32));
        assertEquals(FakeStates.AIR, decoded.blockAt(-9, -50, 47));
        assertEquals(-1, decoded.blockAt(0, -64, 40));
    }

    @Test
    void paletteWidthsRoundTrip() throws Exception {
        int[] wide = new int[CaptureFormat.SECTION_VOLUME];
        for (int i = 0; i < wide.length; i++) wide[i] = 100 + (i % 300);
        int[] narrow = new int[CaptureFormat.SECTION_VOLUME];
        for (int i = 0; i < narrow.length; i++) narrow[i] = 100 + (i % 200);
        ArchiveWriter archive = open();
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(section(0, 0, 0, wide));
        archive.write(section(0, 1, 0, narrow));
        archive.write(section(0, 2, 0, Fixture.fill(FakeStates.AIR)));
        ArchiveReader decoded = close(archive);
        assertArrayEquals(wide, decoded.grid.get(List.of(0, 0, 0)));
        assertArrayEquals(narrow, decoded.grid.get(List.of(0, 1, 0)));
        assertArrayEquals(Fixture.fill(FakeStates.AIR), decoded.grid.get(List.of(0, 2, 0)));
        List<ArchiveReader.Frame> blobs = decoded.ofType(CaptureFormat.SECTION_BLOB);
        assertEquals(8 + 2 + 300 * 4 + 4096 * 2, blobs.get(0).payload().length);
        assertEquals(8 + 2 + 200 * 4 + 4096, blobs.get(1).payload().length);
        assertEquals(8 + 2 + 4, blobs.get(2).payload().length);
        DataInputStream single = blobs.get(2).data();
        single.readLong();
        assertEquals(1, single.readUnsignedShort());
    }
}

package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.floyd.capture.archive.ArchiveFile;
import gg.floyd.capture.archive.CaptureFiles;
import gg.floyd.capture.archive.CaptureFormat;
import gg.floyd.capture.archive.ClientSettings;
import gg.floyd.capture.archive.SessionHeader;
import gg.floyd.capture.archive.StateCatalog;
import gg.floyd.capture.archive.WriterThread;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The production path end to end: session hooks, ring, writer thread, header and footer, then the exports listing. */
class CaptureExportTest {
    private static final Object OVERWORLD = new Object();
    private static final Object NETHER = new Object();
    private static final ClientSettings SETTINGS = new ClientSettings(0.5, true, false, 90, 2, false, 12, false, false,
        false, false, 1.0, 120, false, 1920, 1080);

    @TempDir Path game;

    private static CaptureSession.LevelInfo info(String dimension) {
        return new CaptureSession.LevelInfo(dimension, CaptureFormat.SERVER_MULTIPLAYER, -4, 24);
    }

    @Test
    void aStoppedRecordingIsAFinishedArchiveListedNewestFirst() throws Exception {
        Path folder = CaptureFiles.directory(game);
        long start = System.nanoTime();
        Path file = folder.resolve(CaptureFiles.fileName(Instant.parse("2026-12-10T12:00:00.000Z"), UUID.randomUUID()));
        String header = SessionHeader.json("6.1+26.2", UUID.randomUUID(), Instant.now(), start, "Linux", "amd64", SETTINGS,
            WorldTracker.RADIUS, GameplayCapture.RING_CAPACITY);
        StateCatalog noStates = id -> {
            throw new AssertionError("no block state is described in this recording");
        };
        CaptureSession session = new CaptureSession(file, start, SETTINGS, true);
        CompletableFuture<String> closed = new CompletableFuture<>();
        WriterThread writer = new WriterThread(session.ring(), new ArchiveFile(file, noStates, header), start, new WriterThread.Listener() {
            public void closed(WriterThread w, String reason) {
                closed.complete(reason);
            }

            public void failed(WriterThread w, Throwable failure) {
                closed.completeExceptionally(failure);
            }
        });
        session.attach(writer);
        writer.start();
        session.bookmarkIn(OVERWORLD, () -> info("minecraft:overworld"), 1, 64, 2);
        session.velocityIn(OVERWORLD, () -> info("minecraft:overworld"), CaptureFormat.VELOCITY_ENTITY_MOTION,
            new Vec3(0, 0.42, 0), new Vec3(0, 0.42, 0));
        session.bookmarkIn(NETHER, () -> info("minecraft:the_nether"), 8, 70, 8);
        writer.requestStop("user_toggle");
        assertTrue(writer.await(10_000));
        assertEquals("user_toggle", closed.get(1, TimeUnit.SECONDS));

        byte[] bytes = Files.readAllBytes(file);
        assertEquals(List.of(new CaptureFiles.Entry(file, bytes.length)), CaptureFiles.list(folder));
        assertEquals(bytes.length, writer.compressedBytes());
        List<Integer> types = new ArrayList<>();
        String footer = null;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(
            new GZIPInputStream(new ByteArrayInputStream(bytes)).readAllBytes()));
        in.skipNBytes(CaptureFormat.MAGIC.length);
        while (in.available() > 0) {
            int type = in.readUnsignedByte();
            byte[] payload = new byte[in.readInt()];
            in.readFully(payload);
            if (type != CaptureFormat.STRING_DEF) types.add(type);
            if (type == CaptureFormat.FOOTER) footer = new String(payload, StandardCharsets.UTF_8);
        }
        assertEquals(List.of(CaptureFormat.HEADER, CaptureFormat.WORLD, CaptureFormat.EVENT, CaptureFormat.EVENT,
            CaptureFormat.WORLD, CaptureFormat.EVENT, CaptureFormat.FOOTER), types);
        JsonObject summary = JsonParser.parseString(footer).getAsJsonObject();
        assertEquals("user_toggle", summary.get("closeReason").getAsString());
        assertEquals(3, summary.get("events").getAsInt());
        assertEquals(0, summary.get("droppedRecords").getAsInt());
        writeFixtureForExternalReaders(bytes);
    }

    /** The Gradle test task names the per-target build folder; the archive stays out of the source tree. */
    private static void writeFixtureForExternalReaders(byte[] bytes) throws Exception {
        String directory = System.getProperty("floydaddons.capture.fixtureDir");
        if (directory == null) return;
        Path path = Path.of(directory, "gameplay-capture-session.skycap.gz");
        Files.createDirectories(path.getParent());
        Files.write(path, bytes);
    }
}

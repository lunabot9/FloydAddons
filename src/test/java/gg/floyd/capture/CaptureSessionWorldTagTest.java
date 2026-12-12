package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.floyd.capture.archive.ArchiveWriter;
import gg.floyd.capture.archive.ClientSettings;
import gg.floyd.capture.archive.StateCatalog;
import gg.floyd.capture.archive.CaptureFormat;
import gg.floyd.capture.archive.WriterThread;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** The producer side: events captured between ticks are archived under the world they happened in. */
class CaptureSessionWorldTagTest {
    private static final Object OVERWORLD = new Object();
    private static final Object NETHER = new Object();

    private static CaptureSession.LevelInfo info(String dimension) {
        return new CaptureSession.LevelInfo(dimension, CaptureFormat.SERVER_MULTIPLAYER, -4, 24);
    }

    private static CaptureSession session(boolean levelLoaded) {
        ClientSettings settings = new ClientSettings(0.5, true, false, 90, 2, false, 12, false, false, false, false, 1.0, 120,
            false, 1920, 1080);
        return new CaptureSession(Path.of("unused.skycap.gz"), System.nanoTime(), settings, levelLoaded);
    }

    /** Runs the session's ring through the real writer and lists the archive's WORLD/EVENT frames in order. */
    private static List<String> archive(CaptureSession session) throws Exception {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        StateCatalog catalog = id -> new StateCatalog.StateInfo("minecraft:air", 0, 0, 0, 0.6F, 1F, 1F, new double[0]);
        WriterThread writer = new WriterThread(session.ring(), () -> new ArchiveWriter(sink, catalog, "{}"), System.nanoTime(),
            new WriterThread.Listener() {
                public void closed(WriterThread w, String reason) {}

                public void failed(WriterThread w, Exception failure) {}
            });
        writer.start();
        writer.requestStop("user_toggle");
        if (!writer.await(10_000)) throw new IllegalStateException("writer did not finish");
        return describe(sink.toByteArray());
    }

    private static List<String> describe(byte[] gz) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(new GZIPInputStream(new ByteArrayInputStream(gz)).readAllBytes()));
        in.skipNBytes(CaptureFormat.MAGIC.length);
        Map<Integer, String> strings = new HashMap<>();
        List<String> frames = new ArrayList<>();
        while (in.available() > 0) {
            int type = in.readUnsignedByte();
            byte[] payload = new byte[in.readInt()];
            in.readFully(payload);
            DataInputStream d = new DataInputStream(new ByteArrayInputStream(payload));
            switch (type) {
                case CaptureFormat.STRING_DEF -> {
                    int id = d.readInt();
                    byte[] text = new byte[d.readUnsignedShort()];
                    d.readFully(text);
                    strings.put(id, new String(text, StandardCharsets.UTF_8));
                }
                case CaptureFormat.WORLD -> {
                    d.skipNBytes(16);
                    frames.add("WORLD " + strings.get(d.readInt()));
                }
                case CaptureFormat.EVENT -> frames.add("EVENT " + d.readUnsignedByte());
                default -> { }
            }
        }
        return frames;
    }

    /** Level changes Overworld -> Nether and the motion packet arrives before the next tick or frame. */
    @Test
    void aVelocityBetweenTicksAfterALevelChangeFollowsTheNewWorld() throws Exception {
        CaptureSession session = session(true);
        session.bookmarkIn(OVERWORLD, () -> info("minecraft:overworld"), 1, 2, 3);
        session.velocityIn(NETHER, () -> info("minecraft:the_nether"), CaptureFormat.VELOCITY_ENTITY_MOTION, new Vec3(0, 1, 0), Vec3.ZERO);
        assertEquals(List.of("WORLD minecraft:overworld", "EVENT " + CaptureFormat.EVENT_BOOKMARK,
            "WORLD minecraft:the_nether", "EVENT " + CaptureFormat.EVENT_VELOCITY), archive(session));
    }

    /** F9 then F10 before the first recording tick: the bookmark still follows the current WORLD. */
    @Test
    void aBookmarkBeforeTheFirstTickFollowsItsWorld() throws Exception {
        CaptureSession session = session(true);
        assertEquals(1, session.bookmarkIn(OVERWORLD, () -> info("minecraft:overworld"), 10, 64, 20));
        assertEquals(List.of("WORLD minecraft:overworld", "EVENT " + CaptureFormat.EVENT_BOOKMARK), archive(session));
    }

    @Test
    void aBookmarkWithoutALevelStaysUntaggedAndLaterEventsDoNotRepeatTheWorld() throws Exception {
        CaptureSession session = session(false);
        session.bookmarkIn(null, () -> { throw new AssertionError("no level, nothing to read"); }, Double.NaN, Double.NaN, Double.NaN);
        session.bookmarkIn(OVERWORLD, () -> info("minecraft:overworld"), 1, 2, 3);
        session.bookmarkIn(OVERWORLD, () -> { throw new AssertionError("unchanged level must not be re-read"); }, 1, 2, 3);
        assertEquals(List.of("EVENT 7", "WORLD minecraft:overworld", "EVENT 7", "EVENT 7"), archive(session));
    }
}

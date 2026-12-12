package gg.floyd.capture.archive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

/** Archives as the recorder finishes them: a schema-1 header, records, and the footer the writer thread leaves. */
public final class TestArchives {
    private static final ClientSettings SETTINGS = new ClientSettings(0.5, true, false, 90, 2, false, 12, false, false,
        false, false, 1.0, 120, false, 1920, 1080);
    public static final String HEADER = SessionHeader.json("5.9", UUID.fromString("123e4567-e89b-42d3-a456-426614174000"),
        Instant.parse("2026-12-10T12:00:00Z"), 1_000_000_000L, "Linux", "amd64", SETTINGS, 4, 1 << 16);

    private TestArchives() {}

    /** The footer of a recording the player stopped after {@code durationNanos}, for what {@code archive} holds so far. */
    public static String footer(ArchiveWriter archive, long durationNanos) {
        return new Json().put("closeReason", "user_toggle").put("durationNanos", durationNanos)
            .put("frames", archive.count(CaptureFormat.FRAME)).put("ticks", archive.count(CaptureFormat.TICK))
            .put("events", archive.count(CaptureFormat.EVENT)).put("sectionBlobs", archive.count(CaptureFormat.SECTION_BLOB))
            .put("sectionPlacements", archive.count(CaptureFormat.SECTION_PLACE))
            .put("blockDeltas", archive.count(CaptureFormat.BLOCK_DELTA)).put("droppedRecords", 0).put("queueHighWater", 0)
            .put("encodeErrors", 0).put("uncompressedBytes", archive.uncompressedBytes()).toString();
    }

    /** A finished archive holding {@code bookmarks} bookmark events. */
    public static byte[] finished(int bookmarks) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ArchiveWriter archive = new ArchiveWriter(bytes, new FakeStates(), HEADER);
        for (int i = 1; i <= bookmarks; i++) archive.write(new Rec.Bookmark(i, i, i, 0, 0, 0));
        archive.finish(footer(archive, bookmarks));
        return bytes.toByteArray();
    }
}

package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CaptureFilesTest {
    private static final UUID HIGH = UUID.fromString("ffffffff-0000-4000-8000-000000000000");
    private static final UUID LOW = UUID.fromString("00000000-0000-4000-8000-000000000000");
    private static final Instant START = Instant.parse("2026-12-10T22:14:05.100Z");

    @TempDir Path game;

    /** A finished archive with {@code bookmarks} events, as the writer leaves it. */
    private static byte[] archive(int bookmarks) throws IOException {
        return TestArchives.finished(bookmarks);
    }

    /** The latest-capture lookup behind status and export. */
    private static List<CaptureFiles.Entry> latest(Path folder) throws IOException {
        return CaptureFiles.list(folder, 1, () -> false);
    }

    private static Path capture(Path folder, Instant start, UUID id, byte[] content) throws IOException {
        return Files.write(folder.resolve(CaptureFiles.fileName(start, id)), content);
    }

    private static List<Path> files(List<CaptureFiles.Entry> entries) {
        return entries.stream().map(CaptureFiles.Entry::file).toList();
    }

    @Test
    void exportNamesUseUtcMillisecondTimeAndOpaqueIdOnly() {
        UUID session = UUID.fromString("1a2b3c4d-0000-4000-8000-000000000000");
        assertEquals("20261209-070809-042Z-1a2b3c4d.skycap.gz",
            CaptureFiles.fileName(Instant.parse("2026-12-09T07:08:09.042Z"), session));
    }

    @Test
    void capturesLiveInTheFloydAddonsFolderOfTheGameDirectory() {
        assertEquals(game.resolve("floydaddons").resolve("captures"), CaptureFiles.directory(game));
    }

    @Test
    void aFolderThatDoesNotExistYetListsNothing() throws Exception {
        assertEquals(List.of(), CaptureFiles.list(CaptureFiles.directory(game)));
    }

    /** A file where the folder belongs is an error, not an empty folder: saving there fails too. */
    @Test
    void aFileInPlaceOfTheFolderCannotBeListed() throws Exception {
        Path blocked = Files.createDirectories(game.resolve("floydaddons")).resolve("captures");
        Files.write(blocked, new byte[1]);
        assertThrows(IOException.class, () -> CaptureFiles.list(blocked));
    }

    /** Start-time names sort newest first; partial recordings, other files and capture-named folders are skipped. */
    @Test
    void listingKeepsOnlyFinishedCaptureFilesNewestFirstWithTheirSizes() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = Files.write(folder.resolve("20261209-070809-000Z-1a2b3c4d.skycap.gz"), archive(3));
        Path newest = Files.write(folder.resolve("20261210-000000-000Z-00000000.skycap.gz"), archive(5));
        Path sameDay = Files.write(folder.resolve("20261209-235959-999Z-ffffffff.skycap.gz"), archive(0));
        Files.write(folder.resolve("20261211-000000-000Z-00000000.skycap.gz" + ArchiveFile.PARTIAL), archive(1));
        Files.write(folder.resolve("notes.txt"), new byte[1]);
        Files.write(folder.resolve("20261211-000000-000Z-00000000.skycap"), archive(1));
        Files.createDirectories(folder.resolve("20261212-000000-000Z-00000000.skycap.gz"));
        Files.createDirectories(folder.resolve("nested"));
        Files.write(folder.resolve("nested").resolve("20261213-000000-000Z-00000000.skycap.gz"), archive(1));

        assertEquals(List.of(new CaptureFiles.Entry(newest, Files.size(newest)), new CaptureFiles.Entry(sameDay, Files.size(sameDay)),
            new CaptureFiles.Entry(older, Files.size(older))), CaptureFiles.list(folder));
    }

    /**
     * Two captures 400 ms apart in the same second: the older one has the session ID that sorts last, which made a
     * second-resolution name list it as the latest.
     */
    @Test
    void theNewerOfTwoCapturesStartedWithinOneSecondIsListedFirst() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = capture(folder, START, HIGH, archive(2));
        Path newer = capture(folder, START.plusMillis(400), LOW, archive(1));

        assertEquals(List.of(newer, older), files(CaptureFiles.list(folder)));
    }

    /** Recordings begun within one millisecond, or after the clock stepped back, still get later names. */
    @Test
    void startTimesForNamesOnlyMoveForward() throws Exception {
        CaptureFiles.Starts starts = CaptureFiles.Starts.after(CaptureFiles.directory(game));
        Instant now = Instant.now();
        Instant first = starts.next(now);
        Instant sameMillisecond = starts.next(now);
        Instant clockSteppedBack = starts.next(now.minusSeconds(5));
        assertEquals(now.toEpochMilli(), first.toEpochMilli());
        assertTrue(first.isBefore(sameMillisecond) && sameMillisecond.isBefore(clockSteppedBack));

        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path a = capture(folder, first, HIGH, archive(1));
        Path b = capture(folder, sameMillisecond, HIGH, archive(1));
        Path c = capture(folder, clockSteppedBack, LOW, archive(1));
        assertEquals(List.of(c, b, a), files(CaptureFiles.list(folder)));
    }

    /** A capture from an earlier game session, then the clock set back 5 s and the game started again. */
    @Test
    void aNewGameSessionAfterTheClockWentBackNamesItsRecordingAfterTheExistingOne() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path existing = capture(folder, START, LOW, archive(1));
        Files.write(folder.resolve("notes.txt"), new byte[1]);

        Instant start = CaptureFiles.Starts.after(folder).next(START.minusSeconds(5));
        assertEquals(START.plusMillis(1), start);
        Path recorded = capture(folder, start, HIGH, archive(1));
        assertEquals(List.of(recorded, existing), files(CaptureFiles.list(folder)));
    }

    /** An 18-byte copy cut off by a full disk or a failed transfer, under a newer name than the real recording. */
    @Test
    void aTruncatedNewerFileNeverDisplacesTheValidLatestCapture() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        byte[] valid = archive(4);
        Path older = capture(folder, START, HIGH, valid);
        capture(folder, START.plusSeconds(60), LOW, Arrays.copyOf(valid, 18));

        assertEquals(List.of(new CaptureFiles.Entry(older, valid.length)), CaptureFiles.list(folder));
    }

    /** Each one is newer than the valid capture; listing skips every one of them instead of failing. */
    @Test
    void corruptOrIncompleteArchivesAreSkipped() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        byte[] valid = archive(2);
        Path kept = capture(folder, START, HIGH, valid);

        byte[] badTrailer = valid.clone();
        badTrailer[badTrailer.length - 5] ^= 0x55;
        capture(folder, START.plusMillis(1), LOW, badTrailer);
        capture(folder, START.plusMillis(2), LOW, gzip("not a capture".getBytes(StandardCharsets.UTF_8)));
        capture(folder, START.plusMillis(3), LOW, new byte[0]);
        ByteArrayOutputStream noFooter = new ByteArrayOutputStream();
        ArchiveWriter unfinished = new ArchiveWriter(noFooter, new FakeStates(), TestArchives.HEADER);
        unfinished.write(new Rec.Bookmark(1, 1, 1, 0, 0, 0));
        unfinished.flush();
        capture(folder, START.plusMillis(4), LOW, noFooter.toByteArray());
        byte[] afterFooter = archive(0);
        capture(folder, START.plusMillis(5), LOW, concatenated(afterFooter, gzip(new byte[] {(byte) CaptureFormat.EVENT, 0, 0, 0, 0})));

        assertEquals(List.of(kept), files(CaptureFiles.list(folder)));
    }

    /**
     * {@code content} under a newer name than a valid capture: a strict schema-1 reader rejects it, so
     * neither the listing nor the latest-capture lookup behind status and export may offer it.
     */
    private void assertSkippedForTheValidCapture(byte[] content) throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        byte[] valid = archive(3);
        List<CaptureFiles.Entry> kept = List.of(new CaptureFiles.Entry(capture(folder, START, HIGH, valid), valid.length));
        capture(folder, START.plusSeconds(1), LOW, content);

        assertEquals(kept, CaptureFiles.list(folder));
        assertEquals(kept, latest(folder));
    }

    @Test
    void twoBytesAfterTheGzipTrailerMakeACaptureIncomplete() throws Exception {
        assertSkippedForTheValidCapture(concatenated(archive(1), new byte[2]));
    }

    @Test
    void anEmptySecondGzipMemberMakesACaptureIncomplete() throws Exception {
        assertSkippedForTheValidCapture(concatenated(archive(1), gzip(new byte[0])));
    }

    /** Every frame is there once inflated, but in two members, and a finished capture is exactly one. */
    @Test
    void aCaptureSplitAcrossTwoGzipMembersIsIncomplete() throws Exception {
        byte[] data = gunzip(archive(4));
        int half = data.length / 2;
        assertSkippedForTheValidCapture(concatenated(gzip(Arrays.copyOf(data, half)), gzip(Arrays.copyOfRange(data, half, data.length))));
    }

    /** The writer's GZIP header sets no flag; a file name, comment or extra field there is free text, which is refused. */
    @Test
    void aGzipHeaderCarryingAFileNameIsRefused() throws Exception {
        byte[] valid = archive(1);
        byte[] header = Arrays.copyOf(valid, 10);
        header[3] = 0x08; // FNAME: a zero-terminated name follows the fixed header
        assertSkippedForTheValidCapture(concatenated(header, "x\0".getBytes(StandardCharsets.US_ASCII), Arrays.copyOfRange(valid, 10, valid.length)));
    }

    /** Intact framing with {@code {}} as both header and footer, 37 bytes in all: the strict reader rejects it. */
    @Test
    void anArchiveWithEmptyHeaderAndFooterObjectsIsNoFinishedCapture() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new ArchiveWriter(bytes, new FakeStates(), "{}").finish("{}");
        assertSkippedForTheValidCapture(bytes.toByteArray());
    }

    /**
     * Intact framing, but a header or footer the strict schema-1 reader rejects: another schema, a key missing, added
     * or of the wrong type, a value outside its set, and footer counts that do not match the stream before it.
     */
    @Test
    void anArchiveWithASchemaInvalidHeaderOrFooterIsNoFinishedCapture() throws Exception {
        List<Consumer<JsonObject>> headers = List.of(
            header -> header.addProperty("schemaVersion", 2),
            header -> header.addProperty("minecraftVersion", "26.3"),
            header -> header.addProperty("sessionId", "123e4567-e89b-12d3-a456-426614174000"),
            header -> header.addProperty("os", "Linux 6.8"),
            header -> header.addProperty("ringCapacity", 65536.0),
            header -> header.addProperty("player", "Notch"),
            header -> header.remove("enums"),
            header -> header.getAsJsonObject("settings").remove("fov"),
            header -> header.getAsJsonObject("enums").getAsJsonArray("tools").remove(0));
        for (Consumer<JsonObject> header : headers) assertSkippedForTheValidCapture(archiveWith(header, footer -> {}));
        List<Consumer<JsonObject>> footers = List.of(
            footer -> footer.addProperty("closeReason", "crashed"),
            footer -> footer.addProperty("events", footer.get("events").getAsLong() + 1),
            footer -> footer.addProperty("frames", 1),
            footer -> footer.addProperty("uncompressedBytes", footer.get("uncompressedBytes").getAsLong() - 1),
            footer -> footer.addProperty("durationNanos", "1"),
            footer -> footer.remove("encodeErrors"));
        for (Consumer<JsonObject> footer : footers) assertSkippedForTheValidCapture(archiveWith(header -> {}, footer));

        Path untouched = capture(CaptureFiles.directory(game), START.plusSeconds(2), LOW, archiveWith(header -> {}, footer -> {}));
        assertEquals(untouched, latest(CaptureFiles.directory(game)).get(0).file());
    }

    /** A finished one-bookmark archive whose header and footer JSON {@code header} and {@code footer} change first. */
    private static byte[] archiveWith(Consumer<JsonObject> header, Consumer<JsonObject> footer) throws IOException {
        JsonObject headerJson = JsonParser.parseString(TestArchives.HEADER).getAsJsonObject();
        header.accept(headerJson);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ArchiveWriter writer = new ArchiveWriter(bytes, new FakeStates(), headerJson.toString());
        writer.write(new Rec.Bookmark(1, 1, 1, 0, 0, 0));
        JsonObject footerJson = JsonParser.parseString(TestArchives.footer(writer, 1)).getAsJsonObject();
        footer.accept(footerJson);
        writer.finish(footerJson.toString());
        return bytes.toByteArray();
    }

    /**
     * Client close or a cancelled command stops a scan inside the archive it is inflating: the scan throws at the
     * first yes, closes that archive at once and opens no older one.
     */
    @Test
    void aCancelledScanStopsInsideTheArchiveItIsInflating() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        capture(folder, START, HIGH, archive(1));
        Path newest = capture(folder, START.plusSeconds(1), LOW, archive(20_000));
        AtomicInteger asked = new AtomicInteger();

        // Asked once for each of the two folder entries and before the newest archive opens: the 8th ask is inside it.
        assertThrows(CancellationException.class, () -> CaptureFiles.list(folder, Integer.MAX_VALUE, () -> asked.incrementAndGet() >= 8));

        assertEquals(8, asked.get(), "the scan read on after it was cancelled");
        assertFalse(openFiles().contains(newest.toRealPath()), "the cancelled scan left the archive open");
    }

    /** The files this process holds open, where the platform lists them. */
    private static Set<Path> openFiles() throws IOException {
        Path descriptors = Path.of("/proc/self/fd");
        assumeTrue(Files.isDirectory(descriptors), "this platform does not list open files");
        Set<Path> open = new HashSet<>();
        try (Stream<Path> links = Files.list(descriptors)) {
            for (Path link : (Iterable<Path>) links::iterator) {
                try {
                    open.add(Files.readSymbolicLink(link));
                } catch (IOException closedMeanwhile) {
                    // The listing's own descriptor, or one another thread closed.
                }
            }
        }
        return open;
    }

    /**
     * Changes {@code file} with {@code change}, puts back its modification time if that moved, and checks its size
     * held, so only a fresh read of its content can tell the difference.
     */
    private static void keepingSizeAndTime(Path file, IoAction change) throws IOException {
        long size = Files.size(file);
        FileTime modified = Files.getLastModifiedTime(file);
        change.run();
        if (!modified.equals(Files.getLastModifiedTime(file))) Files.setLastModifiedTime(file, modified);
        assertEquals(size, Files.size(file));
        assertEquals(modified, Files.getLastModifiedTime(file));
    }

    private interface IoAction {
        void run() throws IOException;
    }

    private static byte[] badCrc(byte[] archive) {
        byte[] corrupt = archive.clone();
        corrupt[corrupt.length - 8] ^= 0x55;
        return corrupt;
    }

    /** Listed once, then its CRC32 corrupted in place: it drops out of the listing and the latest-capture lookup at once. */
    @Test
    void aCaptureCorruptedInPlaceIsDroppedThoughItsSizeAndTimeStayTheSame() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = capture(folder, START, HIGH, archive(2));
        byte[] valid = archive(3);
        Path newer = capture(folder, START.plusSeconds(1), LOW, valid);
        assertEquals(List.of(newer, older), files(CaptureFiles.list(folder)));

        keepingSizeAndTime(newer, () -> Files.write(newer, badCrc(valid)));
        assertEquals(List.of(older), files(CaptureFiles.list(folder)));
        assertEquals(List.of(older), files(latest(folder)));
    }

    /** Listed once, then atomically replaced by a corrupt copy of the same size and time. */
    @Test
    void aCaptureSwappedForACorruptCopyIsDroppedThoughItsSizeAndTimeStayTheSame() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = capture(folder, START, HIGH, archive(2));
        byte[] valid = archive(3);
        Path newer = capture(folder, START.plusSeconds(1), LOW, valid);
        assertEquals(List.of(newer, older), files(CaptureFiles.list(folder)));

        keepingSizeAndTime(newer, () -> Files.move(Files.write(folder.resolve("swap.tmp"), badCrc(valid)), newer,
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
        assertEquals(List.of(older), files(CaptureFiles.list(folder)));
        assertEquals(List.of(older), files(latest(folder)));
    }

    /** Listed once, then its read permission removed, which changes neither its size nor its modification time. */
    @Test
    void aCaptureThatCanNoLongerBeReadIsDropped() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = capture(folder, START, HIGH, archive(2));
        Path newer = capture(folder, START.plusSeconds(1), LOW, archive(3));
        assertEquals(List.of(newer, older), files(CaptureFiles.list(folder)));

        assumeTrue(Files.getFileStore(newer).supportsFileAttributeView("posix"),
                "this filesystem does not support POSIX permissions");
        keepingSizeAndTime(newer, () -> Files.setPosixFilePermissions(newer, Set.of()));
        assumeFalse(Files.isReadable(newer), "the superuser reads files without read permission");
        assertEquals(List.of(older), files(CaptureFiles.list(folder)));
        assertEquals(List.of(older), files(latest(folder)));
    }

    /** Skipped while corrupt, then repaired in place with its size and time unchanged: it is listed as the latest again. */
    @Test
    void aRepairedCaptureIsListedAgainThoughItsSizeAndTimeStayTheSame() throws Exception {
        Path folder = Files.createDirectories(CaptureFiles.directory(game));
        Path older = capture(folder, START, HIGH, archive(2));
        byte[] valid = archive(3);
        Path newer = capture(folder, START.plusSeconds(1), LOW, badCrc(valid));
        assertEquals(List.of(older), files(CaptureFiles.list(folder)));

        keepingSizeAndTime(newer, () -> Files.write(newer, valid));
        assertEquals(List.of(newer, older), files(CaptureFiles.list(folder)));
        assertEquals(List.of(newer), files(latest(folder)));
    }

    private static byte[] gzip(byte[] content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(bytes)) {
            out.write(content);
        }
        return bytes.toByteArray();
    }

    private static byte[] gunzip(byte[] member) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(member))) {
            return in.readAllBytes();
        }
    }

    private static byte[] concatenated(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.writeBytes(part);
        return all.toByteArray();
    }
}

package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** The exports folder only ever lists an archive whose footer is on disk. */
class ArchiveFileTest {
    @TempDir Path game;

    private record Outcome(CompletableFuture<String> closed, CompletableFuture<Throwable> failed) implements WriterThread.Listener {
        Outcome() {
            this(new CompletableFuture<>(), new CompletableFuture<>());
        }

        @Override
        public void closed(WriterThread writer, String reason) {
            closed.complete(reason);
        }

        @Override
        public void failed(WriterThread writer, Throwable failure) {
            failed.complete(failure);
        }
    }

    /** The real archive file, paused after it opened and again after its footer, just before its final name. */
    private static final class Paused implements WriterThread.Opener {
        final ArchiveFile file;
        final CountDownLatch opened = new CountDownLatch(1);
        final CountDownLatch closedUnpublished = new CountDownLatch(1);
        final CountDownLatch publish = new CountDownLatch(1);

        Paused(ArchiveFile file) {
            this.file = file;
        }

        @Override
        public ArchiveWriter open() throws IOException {
            ArchiveWriter writer = file.open();
            opened.countDown();
            return writer;
        }

        @Override
        public void publish() throws IOException {
            closedUnpublished.countDown();
            try {
                publish.await();
            } catch (InterruptedException interrupted) {
                throw new IOException(interrupted);
            }
            file.publish();
        }

        @Override
        public void discard(Throwable failure) {
            file.discard(failure);
        }
    }

    private Path capture(Path folder) {
        return folder.resolve(CaptureFiles.fileName(Instant.now(), UUID.randomUUID()));
    }

    private static void offerBookmarks(DropOldestRing<Queued> ring, int count) {
        for (int i = 1; i <= count; i++) ring.offer(Queued.untagged(new Rec.Bookmark(i, i, i, 0, 0, 0)));
    }

    @Test
    void anArchiveIsListedOnlyOnceItsFooterIsWrittenAndItIsPublished() throws Exception {
        Path folder = CaptureFiles.directory(game);
        ArchiveFile archive = new ArchiveFile(capture(folder), new FakeStates(), TestArchives.HEADER);
        Paused paused = new Paused(archive);
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, paused, System.nanoTime(), outcome);
        writer.start();
        offerBookmarks(ring, 50);

        assertTrue(paused.opened.await(5, TimeUnit.SECONDS));
        assertTrue(Files.exists(archive.partial()));
        assertEquals(List.of(), CaptureFiles.list(folder), "a recording in progress was listed");

        writer.requestStop("user_toggle");
        assertTrue(paused.closedUnpublished.await(5, TimeUnit.SECONDS));
        assertFalse(ArchiveReader.read(Files.readAllBytes(archive.partial())).truncated);
        assertEquals(List.of(), CaptureFiles.list(folder), "an archive was listed before it was published");
        assertFalse(Files.exists(archive.file()));

        paused.publish.countDown();
        assertTrue(writer.await(5_000));
        assertEquals("user_toggle", outcome.closed().get(1, TimeUnit.SECONDS));
        assertFalse(Files.exists(archive.partial()));
        byte[] bytes = Files.readAllBytes(archive.file());
        assertEquals(List.of(new CaptureFiles.Entry(archive.file(), bytes.length)), CaptureFiles.list(folder));
        ArchiveReader decoded = ArchiveReader.read(bytes);
        assertFalse(decoded.truncated);
        assertEquals(50, decoded.ofType(CaptureFormat.EVENT).size());
    }

    /** The final name is taken by a folder, so the rename fails after the footer: nothing may look finished. */
    @Test
    void aFailedWriteNeverPublishesAndRemovesItsPartialFile() throws Exception {
        Path folder = CaptureFiles.directory(game);
        Path file = capture(folder);
        Files.createDirectories(file.resolve("occupied"));
        ArchiveFile archive = new ArchiveFile(file, new FakeStates(), "{}");
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, archive, System.nanoTime(), outcome);
        writer.start();
        offerBookmarks(ring, 20);
        writer.requestStop("user_toggle");

        assertTrue(writer.await(5_000));
        assertTrue(outcome.failed().get(1, TimeUnit.SECONDS) instanceof IOException);
        assertFalse(outcome.closed().isDone());
        assertFalse(Files.exists(archive.partial()));
        assertFalse(Files.isRegularFile(file));
        assertEquals(List.of(), CaptureFiles.list(folder));
    }

    @Test
    void aWriterErrorStillReportsFailureAndRemovesThePartialFile() throws Exception {
        Path folder = CaptureFiles.directory(game);
        ArchiveFile archive = new ArchiveFile(capture(folder), new FakeStates(), TestArchives.HEADER);
        OutOfMemoryError exhausted = new OutOfMemoryError("fixture");
        DropOldestRing<Queued> ring = new DropOldestRing<>(64);
        ring.offer(Queued.untagged(new Rec.SectionSnapshot(0, 0, 0, 0, () -> { throw exhausted; })));
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, archive, System.nanoTime(), outcome);
        writer.start();
        writer.requestStop("user_toggle");

        assertTrue(writer.await(5_000));
        assertEquals(exhausted, outcome.failed().get(1, TimeUnit.SECONDS));
        assertFalse(Files.exists(archive.partial()));
        assertEquals(List.of(), CaptureFiles.list(folder));
    }

    @Test
    void aFolderThatCannotBeCreatedLeavesNoFile() throws Exception {
        Files.writeString(game.resolve("floydaddons"), "a file where the folder belongs");
        ArchiveFile archive = new ArchiveFile(capture(CaptureFiles.directory(game)), new FakeStates(), "{}");
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(new DropOldestRing<>(64), archive, System.nanoTime(), outcome);
        writer.start();

        assertTrue(writer.await(5_000));
        assertTrue(outcome.failed().get(1, TimeUnit.SECONDS) instanceof IOException);
        assertFalse(Files.exists(archive.partial()) || Files.exists(archive.file()));
    }

    /**
     * The JVM shutdown hook is interrupted while a writer sits between its footer and its final name: shutdown must
     * still return only after the rename, and hand the interrupt back to its caller.
     */
    @Test
    @Timeout(60)
    void anInterruptedShutdownReturnsOnlyAfterThePublishAndKeepsTheInterrupt() throws Exception {
        Path folder = CaptureFiles.directory(game);
        ArchiveFile archive = new ArchiveFile(capture(folder), new FakeStates(), TestArchives.HEADER);
        Paused paused = new Paused(archive);
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        WriterRegistry registry = new WriterRegistry();
        assertTrue(registry.admit(new WriterThread(ring, paused, System.nanoTime(), new Outcome())));
        offerBookmarks(ring, 30);
        assertTrue(paused.opened.await(5, TimeUnit.SECONDS));

        AtomicBoolean publishedOnReturn = new AtomicBoolean();
        AtomicBoolean interruptKept = new AtomicBoolean();
        Thread shutdown = new Thread(() -> {
            registry.close();
            registry.drain("jvm_shutdown");
            interruptKept.set(Thread.currentThread().isInterrupted());
            publishedOnReturn.set(Files.isRegularFile(archive.file()) && !Files.exists(archive.partial()));
        }, "test-shutdown");
        shutdown.start();
        assertTrue(paused.closedUnpublished.await(5, TimeUnit.SECONDS));
        while (shutdown.isAlive() && shutdown.getState() != Thread.State.WAITING) Thread.onSpinWait();
        shutdown.interrupt();
        // Until the interrupt is consumed and shutdown either returned or went back to waiting for the writer.
        while (shutdown.isAlive() && (shutdown.isInterrupted() || shutdown.getState() != Thread.State.WAITING)) Thread.onSpinWait();
        paused.publish.countDown();
        shutdown.join();

        assertTrue(publishedOnReturn.get(), "shutdown returned before the archive got its final name");
        assertTrue(interruptKept.get(), "shutdown swallowed the interrupt");
        assertEquals(List.of(new CaptureFiles.Entry(archive.file(), Files.size(archive.file()))), CaptureFiles.list(folder));
    }
}

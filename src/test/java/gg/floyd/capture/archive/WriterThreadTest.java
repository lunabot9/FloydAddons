package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WriterThreadTest {
    @TempDir Path directory;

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

    @Test
    void stopDrainsQueueAndWritesFooter() throws Exception {
        Path file = directory.resolve("session.skycap.gz");
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> new ArchiveWriter(Files.newOutputStream(file), new FakeStates(), "{}"),
            System.nanoTime(), outcome);
        writer.start();
        for (int i = 1; i <= 500; i++) ring.offer(Queued.untagged(new Rec.Bookmark(i, i, i, 0, 0, 0)));
        writer.requestStop("user_toggle");
        assertTrue(writer.await(5_000));
        assertEquals("user_toggle", outcome.closed().get(1, TimeUnit.SECONDS));
        ArchiveReader decoded = ArchiveReader.read(Files.readAllBytes(file));
        assertFalse(decoded.truncated);
        assertEquals(500, decoded.ofType(CaptureFormat.EVENT).size());
        JsonObject footer = JsonParser.parseString(decoded.frames.getLast().text()).getAsJsonObject();
        assertEquals(500, footer.get("events").getAsInt());
        assertEquals(0, footer.get("droppedRecords").getAsInt());
        assertEquals(Files.size(file), writer.compressedBytes());
    }

    @Test
    void saturationIsReportedInTheFooter() throws Exception {
        Path file = directory.resolve("dropped.skycap.gz");
        DropOldestRing<Queued> ring = new DropOldestRing<>(4);
        for (int i = 1; i <= 10; i++) ring.offer(Queued.untagged(new Rec.Bookmark(i, i, i, 0, 0, 0)));
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> new ArchiveWriter(Files.newOutputStream(file), new FakeStates(), "{}"),
            System.nanoTime(), outcome);
        writer.start();
        writer.requestStop("client_close");
        assertTrue(writer.await(5_000));
        ArchiveReader decoded = ArchiveReader.read(Files.readAllBytes(file));
        JsonObject footer = JsonParser.parseString(decoded.frames.getLast().text()).getAsJsonObject();
        assertEquals(6, footer.get("droppedRecords").getAsInt());
        assertEquals(4, footer.get("queueHighWater").getAsInt());
        assertEquals(4, decoded.ofType(CaptureFormat.EVENT).size());
        assertEquals(7, readBookmarkIndex(decoded.ofType(CaptureFormat.EVENT).getFirst()));
    }

    @Test
    void diskFailureEndsTheSessionThroughTheListener() throws Exception {
        OutputStream broken = new OutputStream() {
            private int written;

            @Override
            public void write(int b) throws IOException {
                if (++written > 64) throw new IOException("disk full");
            }
        };
        DropOldestRing<Queued> ring = new DropOldestRing<>(64);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> new ArchiveWriter(broken, new FakeStates(), "{}"), System.nanoTime(), outcome);
        writer.start();
        for (int i = 0; i < 64; i++) ring.offer(Queued.untagged(new Rec.SectionSnapshot(0, i, 0, 0, () -> Fixture.mixed())));
        writer.requestStop("user_toggle");
        assertEquals("disk full", outcome.failed().get(5, TimeUnit.SECONDS).getMessage());
        assertTrue(writer.isDone());
    }

    /** Records when a GZIP sync flush (ending 00 00 FF FF) reaches the sink, which is what a crash would leave behind. */
    private static final class FlushProbe extends OutputStream {
        final List<Long> flushes = Collections.synchronizedList(new ArrayList<>());
        private int window;

        @Override
        public void write(int b) {
            window = (window << 8) | (b & 0xFF);
            if (window == 0x0000FFFF) flushes.add(System.nanoTime());
        }

        @Override
        public void write(byte[] b, int off, int len) {
            for (int i = 0; i < len; i++) write(b[off + i]);
        }
    }

    /** A producer that outruns the writer keeps the queue non-empty, so the idle path never runs. */
    @Test
    void crashFlushHappensWithinTwoSecondsEvenUnderContinuousBacklog() throws Exception {
        FlushProbe probe = new FlushProbe();
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> new ArchiveWriter(probe, new FakeStates(), "{}"),
            System.nanoTime(), outcome);
        AtomicBoolean producing = new AtomicBoolean(true);
        Thread producer = new Thread(() -> {
            for (long i = 1; producing.get(); i++) ring.offer(Queued.untagged(new Rec.Bookmark(i, i, (int) i, 0, 0, 0)));
        });
        long begin = System.nanoTime();
        writer.start();
        producer.start();
        Thread.sleep(5_000);
        long stopped = System.nanoTime();
        producing.set(false);
        producer.join();
        assertTrue(ring.dropped() > 0, "the producer must have outrun the writer for this to be a backlog");
        List<Long> times = new ArrayList<>();
        times.add(begin);
        synchronized (probe.flushes) {
            for (long flush : probe.flushes) if (flush < stopped) times.add(flush);
        }
        times.add(stopped);
        assertTrue(times.size() >= 4, "expected at least two flushes in 5s, saw " + (times.size() - 2));
        long slack = 750_000_000L;
        for (int i = 1; i < times.size(); i++) {
            assertTrue(times.get(i) - times.get(i - 1) <= WriterThread.FLUSH_NANOS + slack,
                "gap before flush " + i + " was " + (times.get(i) - times.get(i - 1)) / 1_000_000 + " ms");
        }
        writer.requestStop("user_toggle");
        assertTrue(writer.await(10_000));
    }

    @Test
    void archiveIsCreatedOnTheWriterThreadNotTheCaller() throws Exception {
        Path file = directory.resolve("lazy.skycap.gz");
        AtomicReference<String> openedOn = new AtomicReference<>();
        DropOldestRing<Queued> ring = new DropOldestRing<>(64);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> {
            openedOn.set(Thread.currentThread().getName());
            return new ArchiveWriter(Files.newOutputStream(file), new FakeStates(), "{}");
        }, System.nanoTime(), outcome);
        assertEquals(null, openedOn.get());
        assertFalse(Files.exists(file));
        ring.offer(Queued.untagged(new Rec.Bookmark(1, 1, 1, 0, 0, 0)));
        writer.start();
        writer.requestStop("user_toggle");
        assertTrue(writer.await(5_000));
        assertEquals("floydaddons-capture-writer", openedOn.get());
        assertEquals(1, ArchiveReader.read(Files.readAllBytes(file)).ofType(CaptureFormat.EVENT).size());
    }

    @Test
    void failureToCreateTheArchiveEndsTheSessionThroughTheListener() throws Exception {
        DropOldestRing<Queued> ring = new DropOldestRing<>(64);
        Outcome outcome = new Outcome();
        WriterThread writer = new WriterThread(ring, () -> {
            throw new IOException("read-only folder");
        }, System.nanoTime(), outcome);
        writer.start();
        assertEquals("read-only folder", outcome.failed().get(5, TimeUnit.SECONDS).getMessage());
        assertTrue(writer.await(5_000));
        assertEquals(0, writer.compressedBytes());
    }

    @Test
    void anErrorOpeningTheArchiveEndsTheSessionThroughTheListener() throws Exception {
        Outcome outcome = new Outcome();
        OutOfMemoryError exhausted = new OutOfMemoryError("fixture");
        WriterThread writer = new WriterThread(new DropOldestRing<>(64), () -> { throw exhausted; },
            System.nanoTime(), outcome);
        writer.start();
        assertEquals(exhausted, outcome.failed().get(5, TimeUnit.SECONDS));
        assertTrue(writer.await(5_000));
    }

    private static int readBookmarkIndex(ArchiveReader.Frame event) throws IOException {
        var data = event.data();
        data.skipNBytes(1 + 8 + 8);
        return data.readInt();
    }
}

package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class WriterRegistryTest {
    /** Holds every write once armed, like a slow disk that is still flushing when the game quits. */
    private static final class GatedSink extends ByteArrayOutputStream {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        volatile boolean armed;

        @Override
        public synchronized void write(int b) {
            gate();
            super.write(b);
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            gate();
            super.write(b, off, len);
        }

        private void gate() {
            if (!armed) return;
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final class Quiet implements WriterThread.Listener {
        @Override
        public void closed(WriterThread writer, String reason) {}

        @Override
        public void failed(WriterThread writer, Exception failure) {}
    }

    private static WriterThread writer(ByteArrayOutputStream sink, DropOldestRing<Queued> ring) {
        return new WriterThread(ring, () -> new ArchiveWriter(sink, new FakeStates(), "{}"), System.nanoTime(), new Quiet());
    }

    private static Thread shutdownInBackground(WriterRegistry registry, String reason) {
        Thread shutdown = new Thread(() -> {
            registry.close();
            registry.drain(reason);
        }, "test-shutdown");
        shutdown.start();
        return shutdown;
    }

    /**
     * F9 then quit with a slow disk: the session reference is already gone, so only the registry can find the
     * writer, and shutdown waits without a deadline (an untimed wait) until the footer is on disk.
     */
    @Test
    void shutdownWaitsWithoutADeadlineForAWriterThatF9AlreadyStopped() throws Exception {
        GatedSink sink = new GatedSink();
        DropOldestRing<Queued> ring = new DropOldestRing<>(1024);
        WriterRegistry registry = new WriterRegistry();
        WriterThread stopping = writer(sink, ring);
        assertTrue(registry.admit(stopping));
        for (int i = 1; i <= 100; i++) ring.offer(Queued.untagged(new Rec.Bookmark(i, i, i, 0, 0, 0)));
        sink.armed = true;
        stopping.requestStop("user_toggle");
        assertTrue(sink.entered.await(10, TimeUnit.SECONDS));

        Thread shutdown = shutdownInBackground(registry, "jvm_shutdown");
        while (shutdown.getState() != Thread.State.WAITING) {
            assertTrue(shutdown.isAlive(), "shutdown returned while the stopped writer was still writing its footer");
            Thread.onSpinWait();
        }
        assertFalse(stopping.isDone());

        sink.release.countDown();
        shutdown.join();
        assertTrue(stopping.isDone());
        ArchiveReader decoded = ArchiveReader.read(sink.toByteArray());
        assertFalse(decoded.truncated);
        assertEquals(100, decoded.ofType(CaptureFormat.EVENT).size());
        JsonObject footer = JsonParser.parseString(decoded.frames.getLast().text()).getAsJsonObject();
        assertEquals("user_toggle", footer.get("closeReason").getAsString());
    }

    @Test
    void shutdownStopsActiveAndStoppingWritersTogether() throws Exception {
        WriterRegistry registry = new WriterRegistry();
        GatedSink firstSink = new GatedSink();
        GatedSink secondSink = new GatedSink();
        WriterThread first = writer(firstSink, new DropOldestRing<>(64));
        WriterThread second = writer(secondSink, new DropOldestRing<>(64));
        assertTrue(registry.admit(first));
        assertTrue(registry.admit(second));
        first.requestStop("user_toggle");
        registry.close();
        registry.drain("client_close");
        assertTrue(first.isDone() && second.isDone());
        assertEquals("user_toggle", closeReason(firstSink));
        assertEquals("client_close", closeReason(secondSink));
    }

    @Test
    void noWriterIsAdmittedOrStartedOnceShutdownBegan() throws Exception {
        WriterRegistry registry = new WriterRegistry();
        registry.close();
        AtomicBoolean opened = new AtomicBoolean();
        WriterThread late = new WriterThread(new DropOldestRing<>(64), () -> {
            opened.set(true);
            return new ArchiveWriter(new ByteArrayOutputStream(), new FakeStates(), "{}");
        }, System.nanoTime(), new Quiet());

        assertFalse(registry.admit(late));
        assertTrue(registry.unfinished().isEmpty());
        late.join();
        assertFalse(opened.get());
    }

    /**
     * Recordings starting while the JVM shutdown hook runs: whatever the interleaving, a writer is either refused and
     * never opened, or admitted and finished with its footer by the time shutdown returns.
     */
    @Test
    void everyAdmittedWriterHasItsFooterWhenARacingShutdownReturns() throws Exception {
        ExecutorService starters = Executors.newFixedThreadPool(8);
        try {
            for (int round = 0; round < 25; round++) {
                WriterRegistry registry = new WriterRegistry();
                CountDownLatch go = new CountDownLatch(1);
                List<WriterThread> writers = new ArrayList<>();
                List<ByteArrayOutputStream> sinks = new ArrayList<>();
                List<AtomicBoolean> opened = new ArrayList<>();
                List<Future<Boolean>> admitted = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    ByteArrayOutputStream sink = new ByteArrayOutputStream();
                    AtomicBoolean open = new AtomicBoolean();
                    WriterThread writer = new WriterThread(new DropOldestRing<>(64), () -> {
                        open.set(true);
                        return new ArchiveWriter(sink, new FakeStates(), "{}");
                    }, System.nanoTime(), new Quiet());
                    writers.add(writer);
                    sinks.add(sink);
                    opened.add(open);
                    admitted.add(starters.submit(() -> {
                        go.await();
                        return registry.admit(writer);
                    }));
                }
                go.countDown();
                registry.close();
                registry.drain("jvm_shutdown");
                List<Boolean> doneAtShutdown = writers.stream().map(WriterThread::isDone).toList();

                for (int i = 0; i < writers.size(); i++) {
                    if (admitted.get(i).get(10, TimeUnit.SECONDS)) {
                        assertTrue(doneAtShutdown.get(i), "shutdown returned before an admitted writer finished");
                        assertFalse(ArchiveReader.read(sinks.get(i).toByteArray()).truncated);
                        assertEquals("jvm_shutdown", closeReason(sinks.get(i)));
                    } else {
                        writers.get(i).join();
                        assertFalse(opened.get(i).get(), "a writer refused at shutdown still opened its archive");
                    }
                }
            }
        } finally {
            starters.shutdownNow();
        }
    }

    private static String closeReason(ByteArrayOutputStream sink) throws IOException {
        ArchiveReader decoded = ArchiveReader.read(sink.toByteArray());
        return JsonParser.parseString(decoded.frames.getLast().text()).getAsJsonObject().get("closeReason").getAsString();
    }

    @Test
    void finishedWritersLeaveTheRegistryOnSuccessAndOnFailure() throws Exception {
        WriterRegistry registry = new WriterRegistry();
        WriterThread closed = writer(new GatedSink(), new DropOldestRing<>(64));
        WriterThread failed = new WriterThread(new DropOldestRing<>(64), () -> {
            throw new IOException("read-only folder");
        }, System.nanoTime(), new Quiet());
        assertTrue(registry.admit(closed));
        assertTrue(registry.admit(failed));
        assertTrue(failed.await(5_000));
        failed.join();
        assertEquals(List.of(closed), registry.unfinished());
        closed.requestStop("user_toggle");
        closed.join();
        assertTrue(registry.unfinished().isEmpty());
    }
}

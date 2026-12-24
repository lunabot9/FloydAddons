package gg.floyd.capture.archive;

import java.io.IOException;
import java.util.concurrent.locks.LockSupport;

/**
 * The only thread that touches the archive. It opens the file (directory, stream and GZIP setup happen here, never on
 * the client tick thread), drains the ring in bounded batches, sync-flushes every two seconds even while the queue
 * never runs empty, records ring drops, and on stop drains what is left, writes the footer, closes the file and only
 * then publishes it under its final name.
 */
public final class WriterThread {
    static final long FLUSH_NANOS = 2_000_000_000L;
    private static final long IDLE_PARK_NANOS = 2_000_000L;
    /** Records encoded between deadline checks; small enough that a batch never delays a flush noticeably. */
    private static final int BATCH = 256;

    /** Creates the archive on the writer thread; must clean up after itself when it throws. */
    @FunctionalInterface
    public interface Opener {
        ArchiveWriter open() throws IOException;

        /** Runs after the footer is written and the archive closed; only then may it look finished. */
        default void publish() throws IOException {}

        /** Runs when writing failed after {@link #open}: removes the unfinished archive, adding cleanup errors to {@code failure}. */
        default void discard(Throwable failure) {}
    }

    /** Called on the writer thread exactly once. */
    public interface Listener {
        void closed(WriterThread writer, String reason);

        void failed(WriterThread writer, Throwable failure);
    }

    private final DropOldestRing<Queued> ring;
    private volatile Opener opener;
    private volatile Listener listener;
    private volatile Runnable finished;
    private final long startNanos;
    private final Thread thread;
    private volatile ArchiveWriter archive;
    private volatile String stopReason;
    private volatile boolean done;
    private long encodeErrors;
    /** The WORLD most recently written; entries carrying a different one are preceded by theirs. */
    private Rec.World lastWorld;

    public WriterThread(DropOldestRing<Queued> ring, Opener opener, long startNanos, Listener listener) {
        this.ring = ring;
        this.opener = opener;
        this.startNanos = startNanos;
        this.listener = listener;
        thread = new Thread(this::run, "floydaddons-capture-writer");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
    }

    /** Runs on the writer thread as its very last step, whether the archive closed or failed. */
    void whenFinished(Runnable hook) {
        finished = hook;
    }

    public void start() {
        thread.start();
    }

    /** Idempotent; the first reason is kept. Producers must stop offering before calling this. */
    public void requestStop(String reason) {
        if (stopReason == null) stopReason = reason;
        LockSupport.unpark(thread);
    }

    /** Waits up to {@code millis} for the footer and close; true when the archive is settled. */
    public boolean await(long millis) throws InterruptedException {
        thread.join(millis);
        return done;
    }

    /**
     * Waits, without a deadline, until the archive is published or discarded. An interrupt does not end the wait
     * early, so an interrupted shutdown never returns before the archive has its final name; it is set again on return.
     */
    public void join() {
        boolean interrupted = false;
        while (true) {
            try {
                thread.join();
                break;
            } catch (InterruptedException interruption) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    public boolean isDone() {
        return done;
    }

    public long compressedBytes() {
        ArchiveWriter open = archive;
        return open == null ? 0 : open.compressedBytes();
    }

    public DropOldestRing<Queued> ring() {
        return ring;
    }

    private void run() {
        try {
            execute();
        } finally {
            done = true;
            // Drop what could keep the game alive (the session, its level, the opener's captures) once settled.
            opener = null;
            listener = null;
            Runnable hook = finished;
            finished = null;
            if (hook != null) hook.run();
        }
    }

    private void execute() {
        ArchiveWriter open;
        try {
            open = opener.open();
        } catch (Throwable failure) {
            done = true;
            listener.failed(this, failure);
            return;
        }
        archive = open;
        long lastFlush = System.nanoTime();
        long reportedDrops = 0;
        int stopBatches = 0;
        try {
            while (true) {
                String reason = stopReason;
                int batch = 0;
                for (Queued next; batch < BATCH && (next = ring.poll()) != null; batch++) encode(open, next);
                long now = System.nanoTime();
                if (now - lastFlush >= FLUSH_NANOS) {
                    long drops = ring.dropped();
                    if (drops != reportedDrops) {
                        open.stats(now, drops, ring.highWater());
                        reportedDrops = drops;
                    }
                    open.flush();
                    lastFlush = now;
                }
                if (reason != null && (batch < BATCH || ++stopBatches > ring.capacity() / BATCH + 1)) {
                    open.finish(footer(open, reason));
                    opener.publish();
                    done = true;
                    listener.closed(this, reason);
                    return;
                }
                if (batch < BATCH) LockSupport.parkNanos(this, IDLE_PARK_NANOS);
            }
        } catch (Throwable failure) {
            try {
                open.abort();
                opener.discard(failure);
            } finally {
                done = true;
                listener.failed(this, failure);
            }
        }
    }

    /** A record the game handed over in an unexpected shape is skipped and counted in the footer, not fatal. */
    private void encode(ArchiveWriter open, Queued queued) throws IOException {
        try {
            Rec rec = queued.rec();
            if (rec instanceof Rec.World own) {
                if (own != lastWorld) {
                    open.write(own);
                    lastWorld = own;
                }
                return;
            }
            Rec.World world = queued.world();
            if (world != null && world != lastWorld) {
                open.write(world);
                lastWorld = world;
            }
            open.write(rec);
        } catch (RuntimeException skipped) {
            encodeErrors++;
        }
    }

    private String footer(ArchiveWriter open, String reason) {
        return new Json()
            .put("closeReason", reason)
            .put("durationNanos", System.nanoTime() - startNanos)
            .put("frames", open.count(CaptureFormat.FRAME))
            .put("ticks", open.count(CaptureFormat.TICK))
            .put("events", open.count(CaptureFormat.EVENT))
            .put("sectionBlobs", open.count(CaptureFormat.SECTION_BLOB))
            .put("sectionPlacements", open.count(CaptureFormat.SECTION_PLACE))
            .put("blockDeltas", open.count(CaptureFormat.BLOCK_DELTA))
            .put("droppedRecords", ring.dropped())
            .put("queueHighWater", ring.highWater())
            .put("encodeErrors", encodeErrors)
            .put("uncompressedBytes", open.uncompressedBytes())
            .toString();
    }
}

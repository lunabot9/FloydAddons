package gg.floyd.capture.archive;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Every writer that has not finished yet: the active one and any that F9 already told to stop. Stopping the
 * recording drops the session reference immediately, so client close and the JVM shutdown hook need this registry to
 * find a writer that is still encoding its backlog or writing its footer. A writer removes itself the moment its
 * thread ends, so a finished recording is never retained here. Admission and {@link #close} share one lock, so a
 * writer is either admitted before shutdown takes its drain set or never started at all.
 */
public final class WriterRegistry {
    private final Set<WriterThread> unfinished = new HashSet<>();
    private boolean closed;

    /** Registers and starts {@code writer}; false, without starting it, once {@link #close} has run. */
    public synchronized boolean admit(WriterThread writer) {
        if (closed) return false;
        writer.whenFinished(() -> finished(writer));
        writer.start();
        unfinished.add(writer);
        return true;
    }

    private synchronized void finished(WriterThread writer) {
        unfinished.remove(writer);
    }

    /** Writers that have not finished yet. */
    public synchronized List<WriterThread> unfinished() {
        return List.copyOf(unfinished);
    }

    /** Refuses every later {@link #admit}. */
    public synchronized void close() {
        closed = true;
    }

    /**
     * Asks every unfinished writer to stop (a writer already stopping keeps its original reason) and waits, without a
     * deadline and through interrupts, until each has published its archive or discarded it after a write error. Call
     * {@link #close} first so no writer can join while this waits.
     */
    public void drain(String reason) {
        List<WriterThread> writers = unfinished();
        for (WriterThread writer : writers) writer.requestStop(reason);
        for (WriterThread writer : writers) writer.join();
    }
}

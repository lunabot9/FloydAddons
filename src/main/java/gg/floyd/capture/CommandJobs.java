package gg.floyd.capture;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Capture commands working off the client thread: the folder scans behind status, list and export, and folder
 * openings. {@link #close} cancels every scan still running and admits no more. What a command finally hands the player,
 * a chat line inserted or a folder the platform is asked to open, goes through {@link #runIfOpen}, so none reaches a
 * client that is closing and {@link #close} returns only after the last one already under way.
 */
public final class CommandJobs {
    /** Guarded by {@code this}. */
    private final Set<Runnable> running = new HashSet<>();
    /** Shared by each {@link #runIfOpen} delivery; {@link #close} takes it exclusively to wait for them. */
    private final ReentrantReadWriteLock deliveries = new ReentrantReadWriteLock();
    /** Held by a {@link #close} until every cancellation it runs has run, so a close that overlaps it waits for them. */
    private final ReentrantLock cancelling = new ReentrantLock();
    private volatile boolean closed;

    /** Tracks a command, cancelled by {@code cancel}, until {@link #finished}; false, tracking nothing, once closed. */
    public synchronized boolean admit(Runnable cancel) {
        if (closed) return false;
        running.add(cancel);
        return true;
    }

    public synchronized void finished(Runnable cancel) {
        running.remove(cancel);
    }

    /** True from the moment {@link #close} begins: a command's result is no longer delivered. */
    public boolean closed() {
        return closed;
    }

    /**
     * Runs {@code delivery}, a command's last step that reaches the player, unless {@link #close} has begun; false,
     * running nothing, once it has. The check and the delivery are one step for {@link #close}, which does not return
     * while a delivery that found the client open is still running. {@code delivery} must not wait for a thread that
     * calls {@link #close}; a {@link #close} it calls itself throws.
     */
    public boolean runIfOpen(Runnable delivery) {
        Lock shared = deliveries.readLock();
        shared.lock();
        try {
            if (closed) return false;
            delivery.run();
            return true;
        } finally {
            shared.unlock();
        }
    }

    /**
     * Admits no more commands or deliveries and cancels the running commands, each one even when an earlier
     * cancellation throws, an exception or an error, then waits, without a deadline and through interrupts, until no
     * delivery is running. A close that overlaps one already cancelling, on another thread, first waits, the same way,
     * until every one of those cancellations has run. Cancellations run without the lock that admits commands, which
     * they may take to report a command finished, and must not wait for a thread that calls close. Only after the waits
     * is the first cancellation failure thrown, itself, with any later ones other than it suppressed in it.
     *
     * <p>Close must not be called on a thread that is running one of close's cancellations or a {@link #runIfOpen}
     * delivery: that thread cannot wait for the cancellations it is itself running, nor for its own delivery. There
     * close throws {@link IllegalStateException} at once and changes nothing; the close already under way still runs
     * every cancellation and waits for every delivery before it returns.
     *
     * @throws IllegalStateException if called from a cancellation or a delivery on its own thread
     */
    public void close() {
        if (cancelling.isHeldByCurrentThread() || deliveries.getReadHoldCount() > 0) {
            throw new IllegalStateException("CommandJobs.close was called from one of its own cancellations or deliveries");
        }
        Throwable first = null;
        cancelling.lock();
        try {
            List<Runnable> cancels;
            synchronized (this) {
                closed = true;
                cancels = List.copyOf(running);
                running.clear();
            }
            for (Runnable cancel : cancels) {
                try {
                    cancel.run();
                } catch (Throwable failure) {
                    if (first == null) first = failure;
                    else if (failure != first) first.addSuppressed(failure);
                }
            }
        } finally {
            cancelling.unlock();
            Lock exclusive = deliveries.writeLock();
            exclusive.lock();
            exclusive.unlock();
        }
        if (first != null) throw CommandJobs.<RuntimeException>rethrow(first);
    }

    /** Throws {@code failure} unchanged, even a checked exception, which a cancellation written in Kotlin can throw. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T rethrow(Throwable failure) throws T {
        throw (T) failure;
    }
}

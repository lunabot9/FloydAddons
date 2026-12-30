package gg.floyd.capture.archive;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;

/**
 * Bounded lock-free multi-producer/multi-consumer ring (Vyukov sequence slots). {@link #offer} never blocks the
 * game thread and does a bounded amount of work: when the ring is full it discards the oldest queued element; when
 * the slot it needs is still held by a consumer that was descheduled mid-poll it retries a few times and then
 * discards the incoming element instead of evicting unrelated records. Every discarded element is counted in
 * {@link #dropped()} and handed to the drop listener on the producing thread.
 */
public final class DropOldestRing<T> {
    /** Spins a producer may wait for a consumer that is releasing a slot before the incoming element is dropped. */
    static final int HELD_SLOT_RETRIES = 32;
    private static final Consumer<Object> IGNORE = ignored -> {};

    private final int mask;
    private final AtomicReferenceArray<T> items;
    private final AtomicLongArray sequences;
    private final AtomicLong head = new AtomicLong();
    private final AtomicLong tail = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong highWater = new AtomicLong();
    private final Consumer<? super T> dropListener;
    /** Test seam: runs on the consumer between claiming a slot and releasing it. */
    private volatile Runnable claimedHook;

    public DropOldestRing(int capacity) {
        this(capacity, IGNORE);
    }

    public DropOldestRing(int capacity, Consumer<? super T> dropListener) {
        if (capacity < 2 || Integer.bitCount(capacity) != 1) throw new IllegalArgumentException("capacity must be a power of two >= 2");
        mask = capacity - 1;
        items = new AtomicReferenceArray<>(capacity);
        sequences = new AtomicLongArray(capacity);
        for (int i = 0; i < capacity; i++) sequences.set(i, i);
        this.dropListener = dropListener;
    }

    public int capacity() {
        return mask + 1;
    }

    /** Enqueues {@code item}, evicting the oldest element if the ring is full, or dropping {@code item} if no slot frees up. */
    public void offer(T item) {
        if (item == null) throw new NullPointerException("item");
        for (int attempt = 0; attempt <= HELD_SLOT_RETRIES; attempt++) {
            if (tryOffer(item)) {
                long size = tail.get() - head.get();
                if (size > highWater.get()) highWater.accumulateAndGet(size, Math::max);
                return;
            }
            // Evict only when the ring is genuinely full. Otherwise a consumer is mid-poll on the slot we need, and
            // polling again would discard an unrelated record while that slot stays unavailable.
            if (tail.get() - head.get() >= capacity()) {
                T evicted = poll();
                if (evicted != null) {
                    dropped.incrementAndGet();
                    dropListener.accept(evicted);
                }
            } else {
                Thread.onSpinWait();
            }
        }
        dropped.incrementAndGet();
        dropListener.accept(item);
    }

    /** Enqueues without eviction; false when full. */
    public boolean tryOffer(T item) {
        long position = tail.get();
        while (true) {
            int index = (int) position & mask;
            long difference = sequences.get(index) - position;
            if (difference == 0) {
                if (tail.compareAndSet(position, position + 1)) {
                    items.set(index, item);
                    sequences.set(index, position + 1);
                    return true;
                }
                position = tail.get();
            } else if (difference < 0) {
                return false;
            } else {
                position = tail.get();
            }
        }
    }

    /** The oldest element, or null when empty. */
    public T poll() {
        long position = head.get();
        while (true) {
            int index = (int) position & mask;
            long difference = sequences.get(index) - (position + 1);
            if (difference == 0) {
                if (head.compareAndSet(position, position + 1)) {
                    T item = items.getAndSet(index, null);
                    Runnable hook = claimedHook;
                    if (hook != null) hook.run();
                    sequences.set(index, position + mask + 1);
                    return item;
                }
                position = head.get();
            } else if (difference < 0) {
                return null;
            } else {
                position = head.get();
            }
        }
    }

    public long dropped() {
        return dropped.get();
    }

    /** Largest observed queue depth. */
    public long highWater() {
        return highWater.get();
    }

    void onClaimed(Runnable hook) {
        claimedHook = hook;
    }
}

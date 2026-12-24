package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class DropOldestRingTest {
    @Test
    void saturationEvictsOldestAndCountsDrops() {
        DropOldestRing<Integer> ring = new DropOldestRing<>(8);
        for (int i = 1; i <= 11; i++) ring.offer(i);
        assertEquals(3, ring.dropped());
        assertEquals(8, ring.highWater());
        assertFalse(ring.tryOffer(99));
        List<Integer> drained = new ArrayList<>();
        for (Integer next = ring.poll(); next != null; next = ring.poll()) drained.add(next);
        assertEquals(List.of(4, 5, 6, 7, 8, 9, 10, 11), drained);
        assertNull(ring.poll());
        assertTrue(ring.tryOffer(12));
        assertEquals(12, ring.poll());
    }

    @Test
    void evictedElementsReachTheDropListener() {
        List<Integer> lost = new ArrayList<>();
        DropOldestRing<Integer> ring = new DropOldestRing<>(4, lost::add);
        for (int i = 1; i <= 6; i++) ring.offer(i);
        assertEquals(List.of(1, 2), lost);
        assertEquals(2, ring.dropped());
    }

    /**
     * A consumer descheduled between claiming a slot and releasing it must not make the producer spin forever or
     * evict records that have nothing to do with the held slot: the incoming element is dropped instead.
     */
    @Test
    void producerDropsIncomingWhenTheSlotIsHeldByADescheduledConsumer() throws Exception {
        List<Integer> lost = new ArrayList<>();
        DropOldestRing<Integer> ring = new DropOldestRing<>(4, lost::add);
        for (int i = 1; i <= 4; i++) ring.offer(i);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        ring.onClaimed(() -> {
            claimed.countDown();
            try {
                resume.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        AtomicReference<Integer> polled = new AtomicReference<>();
        Thread consumer = new Thread(() -> polled.set(ring.poll()));
        consumer.start();
        assertTrue(claimed.await(5, java.util.concurrent.TimeUnit.SECONDS));

        Thread producer = new Thread(() -> ring.offer(99));
        producer.start();
        producer.join(5_000);
        assertFalse(producer.isAlive(), "offer must give up instead of waiting for the descheduled consumer");
        assertEquals(List.of(99), lost);
        assertEquals(1, ring.dropped());

        ring.onClaimed(null);
        resume.countDown();
        consumer.join();
        assertEquals(1, polled.get());
        List<Integer> remaining = new ArrayList<>();
        for (Integer next = ring.poll(); next != null; next = ring.poll()) remaining.add(next);
        assertEquals(List.of(2, 3, 4), remaining);
        assertTrue(ring.tryOffer(5));
    }

    @Test
    void rejectsNonPowerOfTwoCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new DropOldestRing<>(6));
        assertThrows(IllegalArgumentException.class, () -> new DropOldestRing<>(1));
    }

    /** Producers never block; every item is either consumed once or counted as dropped, in per-producer order. */
    @Test
    void concurrentProducersLoseNothingUncounted() throws Exception {
        int producers = 4, perProducer = 200_000;
        DropOldestRing<long[]> ring = new DropOldestRing<>(1024);
        CountDownLatch start = new CountDownLatch(1);
        AtomicBoolean producing = new AtomicBoolean(true);
        long[] lastSeen = new long[producers];
        java.util.Arrays.fill(lastSeen, -1);
        long[] consumed = new long[1];
        AtomicReference<String> reordered = new AtomicReference<>();
        Thread consumer = new Thread(() -> {
            while (true) {
                long[] item = ring.poll();
                if (item == null) {
                    // Producers have joined before the flag drops, so an empty ring after it means fully drained.
                    if (!producing.get() && (item = ring.poll()) == null) return;
                    if (item == null) {
                        Thread.onSpinWait();
                        continue;
                    }
                }
                int producer = (int) item[0];
                if (item[1] <= lastSeen[producer]) {
                    reordered.set("producer " + producer + " went from " + lastSeen[producer] + " to " + item[1]);
                    return;
                }
                lastSeen[producer] = item[1];
                consumed[0]++;
            }
        });
        List<Thread> threads = new ArrayList<>();
        for (int p = 0; p < producers; p++) {
            int id = p;
            threads.add(new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                for (long i = 0; i < perProducer; i++) ring.offer(new long[] {id, i});
            }));
        }
        consumer.start();
        threads.forEach(Thread::start);
        start.countDown();
        for (Thread thread : threads) thread.join();
        producing.set(false);
        consumer.join();
        assertNull(reordered.get());
        assertEquals((long) producers * perProducer, consumed[0] + ring.dropped());
        assertTrue(ring.highWater() <= 1024);
    }
}

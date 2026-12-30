package gg.floyd.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.floyd.capture.archive.DropOldestRing;
import gg.floyd.capture.archive.Rec;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldTrackerTest {
    private final WorldTracker tracker = new WorldTracker();
    private final DropOldestRing<Rec> ring = new DropOldestRing<>(4, tracker::lost);
    private final WorldTracker.Out out = new WorldTracker.Out() {
        @Override
        public long tick() {
            return 7;
        }

        @Override
        public void offer(Rec rec) {
            ring.offer(rec);
        }
    };

    private List<Rec> drain() {
        List<Rec> records = new ArrayList<>();
        for (Rec next = ring.poll(); next != null; next = ring.poll()) records.add(next);
        return records;
    }

    private static Rec.BlockDelta delta(int x, int z) {
        return new Rec.BlockDelta(7, 1, x, 64, z, 1, 0);
    }

    /** A resent column is replaced wholesale, so it is untracked at once even beyond the four-chunk snapshot radius. */
    @Test
    void resentColumnIsInvalidatedImmediatelyAtAnyDistance() {
        tracker.track(out, 0, 0);
        tracker.track(out, 5, 0);
        drain();
        tracker.reloaded(out, 5, 0);
        assertFalse(tracker.isTracked(5, 0));
        assertTrue(tracker.isTracked(0, 0));
        assertEquals(List.of(new Rec.Column(7, 5, 0, false)), drain());
        tracker.reloaded(out, 9, 9);
        assertEquals(List.of(), drain());
        tracker.track(out, 5, 0);
        assertEquals(List.of(new Rec.Column(7, 5, 0, true)), drain());
    }

    /** A delta the ring dropped leaves the column's archive copy wrong: it must read as unknown until refreshed. */
    @Test
    void columnWithADroppedDeltaIsUnknownUntilItIsSnapshottedAgain() {
        tracker.track(out, 0, 0);
        drain();
        out.offer(delta(1, 1));
        for (int i = 0; i < 4; i++) out.offer(delta(100 + i, 100));
        assertEquals(1, ring.dropped());
        assertFalse(tracker.isTracked(0, 0), "later block changes in this column must no longer be followed");
        drain();
        tracker.flushBroken(out);
        assertEquals(List.of(new Rec.Column(7, 0, 0, false)), drain());
        tracker.flushBroken(out);
        assertEquals(List.of(), drain());
        tracker.track(out, 0, 0);
        assertTrue(tracker.isTracked(0, 0));
        assertEquals(List.of(new Rec.Column(7, 0, 0, true)), drain());
    }

    /** Losing the Column(true) record leaves its later sections unplaceable, so that column is unknown too. */
    @Test
    void droppedTrackRecordInvalidatesItsColumn() {
        tracker.track(out, 2, 3);
        out.offer(new Rec.SectionSnapshot(7, 2, 0, 3, () -> new int[4096]));
        out.offer(delta(100, 100));
        out.offer(delta(101, 100));
        assertTrue(tracker.isTracked(2, 3));
        out.offer(delta(102, 100));
        assertEquals(1, ring.dropped());
        assertFalse(tracker.isTracked(2, 3));
        drain();
        tracker.flushBroken(out);
        assertEquals(List.of(new Rec.Column(7, 2, 3, false)), drain());
    }

    /** Offering an untrack can drop a record of another column; that edits the tracked set mid-iteration. */
    @Test
    void untrackingFarColumnsSurvivesRingSaturation() {
        WorldTracker far = new WorldTracker();
        DropOldestRing<Rec> roomy = new DropOldestRing<>(64, far::lost);
        WorldTracker.Out build = new WorldTracker.Out() {
            public long tick() { return 7; }
            public void offer(Rec rec) { roomy.offer(rec); }
        };
        for (int cx = 10; cx < 16; cx++) far.track(build, cx, 0);
        DropOldestRing<Rec> tiny = new DropOldestRing<>(4, far::lost);
        WorldTracker.Out saturated = new WorldTracker.Out() {
            public long tick() { return 8; }
            public void offer(Rec rec) { tiny.offer(rec); }
        };
        for (int cx = 10; cx < 14; cx++) saturated.offer(new Rec.BlockDelta(8, 1, cx * 16, 64, 0, 1, 0));
        far.untrackFar(saturated, 0, 0);
        far.flushBroken(saturated);
        for (int cx = 10; cx < 16; cx++) assertFalse(far.isTracked(cx, 0), "column " + cx);
    }
}

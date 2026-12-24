package gg.floyd.capture;

import gg.floyd.capture.archive.Rec;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Keeps chunk columns within {@link #RADIUS} of the player mirrored in the archive: a column is snapshotted when it
 * becomes tracked, then followed through block deltas until it leaves the keep radius or unloads. Whenever the mirror
 * can no longer be trusted, the column is untracked at once, so offline tools treat its sections as unknown until a
 * fresh snapshot arrives: when the server re-sends the column (whatever its distance), and when the ring dropped a
 * record that belonged to it. Snapshots are cheap container copies, nearest first and budgeted per tick.
 */
final class WorldTracker {
    static final int RADIUS = 4;
    private static final int KEEP = RADIUS + 1;
    private static final int COLUMNS_PER_TICK = 8;
    private static final int[][] OFFSETS = nearestFirst();

    /** Where tracker records go; the session's ring in the game, a list in tests. */
    interface Out {
        long tick();

        void offer(Rec rec);
    }

    private final LongOpenHashSet tracked = new LongOpenHashSet();
    /** Columns whose archive mirror broke inside a ring drop; their untrack record is written on the next tick. */
    private final LongOpenHashSet broken = new LongOpenHashSet();

    /** A new level: forget every column. */
    void reset() {
        tracked.clear();
        broken.clear();
    }

    boolean isTracked(int cx, int cz) {
        return tracked.contains(key(cx, cz));
    }

    /** The server replaced a column's sections: stop following it now; it is re-snapshotted if still within range. */
    void reloaded(Out out, int cx, int cz) {
        dropped(out, cx, cz);
    }

    void dropped(Out out, int cx, int cz) {
        if (!tracked.remove(key(cx, cz))) return;
        out.offer(new Rec.Column(out.tick(), cx, cz, false));
    }

    /**
     * The ring discarded {@code rec} (called from inside {@code offer}, so it only records state). A lost delta,
     * snapshot or column record leaves that column's archive copy wrong or unplaceable: stop following it immediately
     * and write its untrack record on the next tick.
     */
    void lost(Rec rec) {
        switch (rec) {
            case Rec.BlockDelta delta -> invalidate(delta.x() >> 4, delta.z() >> 4);
            case Rec.SectionSnapshot snapshot -> invalidate(snapshot.cx(), snapshot.cz());
            case Rec.Column column -> invalidate(column.cx(), column.cz());
            default -> { }
        }
    }

    private void invalidate(int cx, int cz) {
        long key = key(cx, cz);
        tracked.remove(key);
        broken.add(key);
    }

    /** Writes the untrack record of every column whose mirror broke inside a ring drop. */
    void flushBroken(Out out) {
        if (broken.isEmpty()) return;
        long[] keys = broken.toLongArray();
        broken.clear();
        for (long key : keys) {
            tracked.remove(key);
            out.offer(new Rec.Column(out.tick(), (int) (key >> 32), (int) key, false));
        }
    }

    /** Starts following a column and announces it; its sections follow as snapshots. */
    void track(Out out, int cx, int cz) {
        if (tracked.add(key(cx, cz))) out.offer(new Rec.Column(out.tick(), cx, cz, true));
    }

    /**
     * Untracks columns beyond the keep radius. Offering can drop records, and a drop edits {@code tracked}, so the
     * offers happen only after the iteration is finished.
     */
    void untrackFar(Out out, int playerCx, int playerCz) {
        List<Rec> untracks = new ArrayList<>();
        LongIterator iterator = tracked.iterator();
        while (iterator.hasNext()) {
            long key = iterator.nextLong();
            int cx = (int) (key >> 32), cz = (int) key;
            if (Math.max(Math.abs(cx - playerCx), Math.abs(cz - playerCz)) <= KEEP) continue;
            iterator.remove();
            untracks.add(new Rec.Column(out.tick(), cx, cz, false));
        }
        for (Rec untrack : untracks) out.offer(untrack);
    }

    void tick(Out out, ClientLevel level, int playerCx, int playerCz) {
        flushBroken(out);
        untrackFar(out, playerCx, playerCz);
        int budget = COLUMNS_PER_TICK;
        for (int[] offset : OFFSETS) {
            int cx = playerCx + offset[0], cz = playerCz + offset[1];
            long key = key(cx, cz);
            if (tracked.contains(key)) continue;
            LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            track(out, cx, cz);
            LevelChunkSection[] sections = chunk.getSections();
            int minSectionY = level.getMinSectionY();
            for (int i = 0; i < sections.length; i++) {
                out.offer(new Rec.SectionSnapshot(out.tick(), cx, minSectionY + i, cz,
                    new ContainerSource(sections[i].getStates().copy())));
            }
            if (--budget == 0) return;
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    private static int[][] nearestFirst() {
        int side = RADIUS * 2 + 1;
        int[][] offsets = new int[side * side][];
        int index = 0;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) offsets[index++] = new int[] {dx, dz};
        }
        Arrays.sort(offsets, Comparator.comparingInt((int[] o) -> o[0] * o[0] + o[1] * o[1]));
        return offsets;
    }
}

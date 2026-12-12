package gg.floyd.capture.archive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Every surviving record is archived under its own world, whatever the ring dropped. */
class WorldOrderingTest {
    private static final List<String> DIMENSIONS = List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end");

    /** What the game thread does: tag each entry with the current world; allocate a fresh WORLD per level change. */
    private static final class Producer {
        final DropOldestRing<Queued> ring;
        Rec.World current;
        long tick;

        Producer(DropOldestRing<Queued> ring) {
            this.ring = ring;
        }

        void offer(Rec rec) {
            ring.offer(new Queued(current, rec));
        }

        void switchTo(String dimension) {
            current = new Rec.World(tick, tick, dimension, CaptureFormat.SERVER_MULTIPLAYER, -4, 24);
            offer(current);
        }

        void tick() {
            tick++;
            offer(new Rec.Tick(tick, tick, 1000 + tick, 0, 0, 0, 0, 0, 0, 0F, 0F, 0F, 1, "STANDING", 1.62F, 0.1F,
                Fixture.MODIFIERS, 0, 0, 0F, 0F, 0, Rec.Held.EMPTY, CaptureFormat.SCREEN_NONE, 0F, 0, 0, 0));
        }

        void frame() {
            offer(new Rec.Frame(tick + 1, tick + 1, tick, CaptureFormat.SCREEN_NONE, 0, 0F, 0, 0, 0, 0, 0, 0F, 0F, 0, 0, Rec.Hit.NONE));
        }

        void column(boolean tracked) {
            offer(new Rec.Column(tick, 0, 0, tracked));
        }

        void section(int state) {
            offer(new Rec.SectionSnapshot(tick, 0, 0, 0, () -> Fixture.fill(state)));
        }
    }

    /** One observation per TICK frame: the dimension and block in force when it was written. */
    private record Seen(long tick, String dimension, Integer block) {}

    private static byte[] write(DropOldestRing<Queued> ring, Runnable beforeStop) throws Exception {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        WriterThread writer = new WriterThread(ring, () -> new ArchiveWriter(sink, new FakeStates(), "{}"), System.nanoTime(),
            new WriterThread.Listener() {
                public void closed(WriterThread w, String reason) {}

                public void failed(WriterThread w, Exception failure) {}
            });
        writer.start();
        beforeStop.run();
        writer.requestStop("user_toggle");
        assertTrue(writer.await(20_000));
        return sink.toByteArray();
    }

    /** Replays frames in stream order, as schema-1 readers do, and reports each TICK's world and block (0,0,0). */
    private static List<Seen> replay(byte[] archive, List<String> worldOrder) throws Exception {
        ArchiveReader reader = ArchiveReader.read(archive);
        String dimension = null;
        Map<Integer, Integer> grid = new HashMap<>();
        List<Seen> seen = new ArrayList<>();
        for (ArchiveReader.Frame frame : reader.frames) {
            DataInputStream d = frame.data();
            switch (frame.type()) {
                case CaptureFormat.WORLD -> {
                    d.skipNBytes(16);
                    dimension = reader.strings.get(d.readInt());
                    worldOrder.add(dimension);
                    grid.clear();
                }
                case CaptureFormat.COLUMN -> {
                    d.skipNBytes(8);
                    int cx = d.readInt(), cz = d.readInt();
                    if (!d.readBoolean()) grid.clear();
                }
                case CaptureFormat.SECTION_PLACE -> {
                    d.skipNBytes(8);
                    int cx = d.readInt(), sy = d.readInt(), cz = d.readInt();
                    grid.put(sy, reader.blobs.get(d.readLong())[0]);
                }
                case CaptureFormat.TICK -> seen.add(new Seen(d.readLong(), dimension, grid.get(0)));
                default -> { }
            }
        }
        return seen;
    }

    private static JsonObject footer(byte[] archive) throws Exception {
        ArchiveReader reader = ArchiveReader.read(archive);
        return JsonParser.parseString(reader.frames.getLast().text()).getAsJsonObject();
    }

    /** Case 1: Overworld -> Nether -> End while full; the standalone Nether WORLD is evicted but its tick survives. */
    @Test
    void secondSwitchWhileFullKeepsTheSurvivingNetherRecordsInTheNether() throws Exception {
        DropOldestRing<Queued> ring = new DropOldestRing<>(4);
        Producer game = new Producer(ring);
        game.switchTo(DIMENSIONS.get(0));
        game.column(true);
        game.section(FakeStates.STONE);
        game.tick();
        game.switchTo(DIMENSIONS.get(1));
        game.column(true);
        game.section(FakeStates.DIRT);
        game.tick();
        game.switchTo(DIMENSIONS.get(2));
        game.tick();
        // The ring now holds only: nether section, nether tick 2, end world, end tick 3.
        assertEquals(6, ring.dropped());
        byte[] archive = write(ring, () -> { });
        List<String> worlds = new ArrayList<>();
        List<Seen> seen = replay(archive, worlds);
        assertEquals(List.of(DIMENSIONS.get(1), DIMENSIONS.get(2)), worlds);
        assertEquals(List.of(new Seen(2, DIMENSIONS.get(1), FakeStates.DIRT), new Seen(3, DIMENSIONS.get(2), null)), seen);
        JsonObject footer = footer(archive);
        assertEquals(2, footer.get("ticks").getAsInt());
        assertEquals(6, footer.get("droppedRecords").getAsInt());
    }

    /** Case 2: the writer drains while the producer evicts; no surviving tick is ever written under another world. */
    @Test
    void aWriterAdvancingDuringEvictionNeverSeparatesATickFromItsWorld() throws Exception {
        DropOldestRing<Queued> ring = new DropOldestRing<>(4);
        Producer game = new Producer(ring);
        AtomicReference<Producer> running = new AtomicReference<>(game);
        byte[] archive = write(ring, () -> {
            for (int visit = 0; visit < 600; visit++) {
                Producer p = running.get();
                p.switchTo(DIMENSIONS.get(visit % 3));
                p.column(true);
                p.section(visit % 3 == 0 ? FakeStates.STONE : FakeStates.DIRT);
                for (int i = 0; i < 5; i++) p.tick();
            }
        });
        List<Seen> seen = replay(archive, new ArrayList<>());
        assertFalse(seen.isEmpty());
        assertTrue(ring.dropped() > 0, "the 4-slot ring must have been saturated");
        for (Seen s : seen) {
            int visit = (int) ((s.tick() - 1) / 5);
            assertEquals(DIMENSIONS.get(visit % 3), s.dimension(), "tick " + s.tick());
            if (s.block() != null) assertEquals(visit % 3 == 0 ? FakeStates.STONE : FakeStates.DIRT, s.block(), "tick " + s.tick());
        }
    }

    /** Case 3: the standalone Nether WORLD is dropped on a held slot; the Nether frame that survives brings it back. */
    @Test
    void worldDroppedOnAHeldSlotIsWrittenBeforeTheSurvivingFrame() throws Exception {
        DropOldestRing<Queued> ring = new DropOldestRing<>(4);
        Producer game = new Producer(ring);
        game.switchTo(DIMENSIONS.get(0));
        game.tick();
        game.tick();
        game.tick();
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
        Thread holder = new Thread(ring::poll);
        holder.start();
        assertTrue(claimed.await(5, TimeUnit.SECONDS));
        game.switchTo(DIMENSIONS.get(1));
        assertEquals(1, ring.dropped(), "the Nether WORLD was dropped on the held slot");
        ring.onClaimed(null);
        resume.countDown();
        holder.join();
        game.frame();
        byte[] archive = write(ring, () -> { });
        ArchiveReader reader = ArchiveReader.read(archive);
        List<Integer> types = reader.frames.stream().map(ArchiveReader.Frame::type).toList();
        int frame = types.indexOf(CaptureFormat.FRAME);
        assertTrue(frame > 0);
        assertEquals(CaptureFormat.WORLD, types.get(frame - 1));
        DataInputStream world = reader.frames.get(frame - 1).data();
        world.skipNBytes(16);
        assertEquals(DIMENSIONS.get(1), reader.strings.get(world.readInt()));
        assertFalse(reader.truncated);
        assertEquals(1, footer(archive).get("frames").getAsInt());
    }
}

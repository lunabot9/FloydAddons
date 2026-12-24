package gg.floyd.capture.archive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.util.UUID;

/**
 * Deterministic session, also written to {@code build/capture-fixtures} for external schema-1 readers:
 * 40 ticks walking +X at 0.25 blocks/tick from (0.5, -60, 0.5), three frames per tick turning 0.5 degrees each,
 * swimming on ticks 20-25, one Etherwarp at tick 30 (+20 X), a stone->air delta at (1, -60, 1) after tick 10,
 * a bookmark after tick 15, and one column (0, 0) with a stone section, a mixed section and 22 air sections.
 */
final class Fixture {
    static final UUID SESSION = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    static final long START = 1_000_000_000L;
    static final long TICK_NANOS = 50_000_000L;
    static final ClientSettings SETTINGS = new ClientSettings(0.5, true, false, 90, 2, false, 12, false, false,
        false, false, 1.0, 120, false, 1920, 1080);
    static final Rec.Modifiers MODIFIERS = new Rec.Modifiers(0.1F, 0.05F, 0.13, 0.42, 0.6, 0.08, 0.3, 0.0, 0.0,
        1, -1, -1, -1, -1, -1, 0, 0, 0);
    static final Rec.Held AOTV = Privacy.held("minecraft:diamond_shovel", "ASPECT_OF_THE_VOID", true);

    static byte[] bytes() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out);
        return out.toByteArray();
    }

    static void write(OutputStream sink) throws IOException {
        String header = SessionHeader.json("5.8", SESSION, Instant.parse("2026-12-09T00:00:00Z"), START,
            "Linux", "amd64", SETTINGS, 4, 1 << 16);
        ArchiveWriter archive = new ArchiveWriter(sink, new FakeStates(), header);
        archive.write(new Rec.World(0, START, "minecraft:overworld", CaptureFormat.SERVER_MULTIPLAYER, -4, 24));
        archive.write(new Rec.Column(0, 0, 0, true));
        archive.write(new Rec.SectionSnapshot(0, 0, -4, 0, () -> fill(FakeStates.STONE)));
        archive.write(new Rec.SectionSnapshot(0, 0, -3, 0, Fixture::mixed));
        for (int sy = -2; sy < 20; sy++) archive.write(new Rec.SectionSnapshot(0, 0, sy, 0, () -> fill(FakeStates.AIR)));
        archive.write(new Rec.ModifiersChanged(0, START, MODIFIERS));
        double x = 0.5;
        float yaw = 0;
        long frame = 0;
        for (long tick = 1; tick <= 40; tick++) {
            long nanos = START + tick * TICK_NANOS;
            for (int f = 0; f < 3; f++) {
                long frameNanos = nanos - TICK_NANOS + (f + 1) * (TICK_NANOS / 3);
                yaw += 0.5F;
                frame++;
                Rec.Hit hit = f == 0 ? new Rec.Hit(CaptureFormat.HIT_BLOCK, 1, -61, 1, 1, FakeStates.STONE, null, 1.5, -60, 1.5, 2.1)
                    : f == 1 ? new Rec.Hit(CaptureFormat.HIT_ENTITY, 0, 0, 0, 0, 0, "minecraft:zombie", 3, -59, 1, 3.2) : Rec.Hit.NONE;
                archive.write(new Rec.Frame(frame, frameNanos, tick - 1, CaptureFormat.SCREEN_NONE,
                    CaptureFormat.FRAME_TURNED | CaptureFormat.FRAME_FOCUSED | CaptureFormat.FRAME_MOUSE_GRABBED, f / 3F, 4.0, 0.0,
                    0.5 / 0.15, 0.0, frameNanos - 1000, yaw, 0F, yaw, 0.0, hit));
            }
            if (tick == 30) {
                archive.write(new Rec.Use(tick - 1, nanos - 2_000_000, CaptureFormat.HIT_NONE, AOTV.toolTag(), AOTV.itemId(), true));
                archive.write(new Rec.Teleport(tick - 1, nanos - 1_000_000, CaptureFormat.TELEPORT_ETHERWARP, 7, 0, x, -60, 0.5,
                    yaw, 0F, x + 20, -60, 0.5, yaw, 0F, 0, 0, 0, 1, AOTV.toolTag(), true));
                x += 20;
            }
            x += 0.25;
            boolean swimming = tick >= 20 && tick <= 25;
            int flags = (swimming ? CaptureFormat.TICK_SWIMMING | (1 << 7) : 1) | (1 << 4);
            archive.write(new Rec.Tick(tick, nanos, 1000 + tick, x, -60, 0.5, 0.25, 0, 0, yaw, 0F, yaw, flags,
                swimming ? "SWIMMING" : "STANDING", swimming ? 0.4F : 1.62F, 0.13F, MODIFIERS, 0b1000001, 0b1000001,
                0F, 1F, 0, tick >= 30 ? AOTV : Rec.Held.EMPTY, CaptureFormat.SCREEN_NONE, 0F, 0, 0, 0));
            if (tick == 10) {
                archive.write(new Rec.BlockBreak(tick, nanos + 1000, CaptureFormat.BREAK_START, 1, -60, 1, 1, FakeStates.STONE, 0F));
                archive.write(new Rec.BlockDelta(tick, nanos + 2000, 1, -60, 1, FakeStates.STONE, FakeStates.AIR));
                archive.write(new Rec.BlockBreak(tick, nanos + 3000, CaptureFormat.BREAK_DONE, 1, -60, 1, 255, FakeStates.STONE, 1F));
                archive.write(new Rec.Attack(tick, nanos + 500, CaptureFormat.HIT_BLOCK, CaptureFormat.TOOL_NONE, "minecraft:air"));
            }
            if (tick == 15) archive.write(new Rec.Bookmark(tick, nanos + 1000, 1, x, -60, 0.5));
            if (tick == 35) archive.write(new Rec.Velocity(tick, nanos + 1000, CaptureFormat.VELOCITY_ENTITY_MOTION, 0, 0.42, 0, 0, 0.42, 0));
        }
        archive.write(new Rec.Settings(40, START + 40 * TICK_NANOS, new ClientSettings(0.6, true, false, 90, 2, false,
            12, false, false, false, false, 1.0, 120, false, 1920, 1080)));
        archive.finish(TestArchives.footer(archive, 40 * TICK_NANOS));
    }

    static int[] fill(int state) {
        int[] ids = new int[CaptureFormat.SECTION_VOLUME];
        java.util.Arrays.fill(ids, state);
        return ids;
    }

    /** Lower half dirt, a water column at x=z=8, the rest air. */
    static int[] mixed() {
        int[] ids = new int[CaptureFormat.SECTION_VOLUME];
        for (int i = 0; i < ids.length; i++) {
            int y = i >> 8, z = (i >> 4) & 15, x = i & 15;
            ids[i] = y < 8 ? FakeStates.DIRT : x == 8 && z == 8 ? FakeStates.WATER : FakeStates.AIR;
        }
        return ids;
    }

    private Fixture() {}
}

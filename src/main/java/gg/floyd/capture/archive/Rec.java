package gg.floyd.capture.archive;

/**
 * Immutable capture structs. Client hooks build one and enqueue it; only the writer thread encodes.
 * {@code tick} is the recorder's client-tick ordinal: records emitted after TICK n and before TICK n+1 carry n.
 */
public sealed interface Rec {
    /** Client options that change how input maps to rotation and view; JSON is built by {@link ClientSettings}. */
    record Settings(long tick, long nanos, ClientSettings settings) implements Rec {}

    /** A new client level. Offline grids reset here. */
    record World(long tick, long nanos, String dimension, int serverKind, int minSectionY, int sectionCount) implements Rec {}

    /** One completed render frame: the mouse turn applied before it and the crosshair target it picked. */
    record Frame(long frame, long nanos, long tick, int screen, int flags, float partialTick,
                 double rawDx, double rawDy, double turnDx, double turnDy, long turnNanos,
                 float yaw, float pitch, double yawD, double pitchD, Hit hit) implements Rec {}

    /** Crosshair target. Entities are identified by registry type only. */
    record Hit(int type, int x, int y, int z, int face, int state, String entityType,
               double hx, double hy, double hz, double distance) {
        public static final Hit NONE = new Hit(CaptureFormat.HIT_NONE, 0, 0, 0, 0, 0, null, 0, 0, 0, 0);
    }

    /** Movement-relevant multipliers; record equality drives MODIFIERS change events. Amplifier -1 = absent. */
    record Modifiers(float walkSpeed, float flySpeed, double movementSpeed, double jumpStrength, double stepHeight,
                     double gravity, double sneakingSpeed, double waterMovementEfficiency, double movementEfficiency,
                     int speed, int slowness, int jumpBoost, int dolphinsGrace, int levitation, int slowFalling,
                     int depthStrider, int soulSpeed, int swiftSneak) {}

    /** Held item reduced to a registry ID, an optional SkyBlock item-type ID and a movement-tool tag. */
    record Held(String itemId, String skyblockId, int toolTag, int toolFlags) {
        public static final Held EMPTY = new Held("minecraft:air", null, CaptureFormat.TOOL_NONE, 0);
    }

    /** Player physics and input state at the end of a client tick. */
    record Tick(long tick, long nanos, long gameTime, double x, double y, double z, double vx, double vy, double vz,
                float yaw, float pitch, float headYaw, int flags, String pose, float eyeHeight, float speed,
                Modifiers modifiers, int keys, int input, float moveX, float moveZ, int hotbarSlot, Held held,
                int screen, float destroyProgress, int destroyX, int destroyY, int destroyZ) implements Rec {}

    record Teleport(long tick, long nanos, int kind, int teleportId, int relativeMask,
                    double fromX, double fromY, double fromZ, float fromYaw, float fromPitch,
                    double toX, double toY, double toZ, float toYaw, float toPitch,
                    double vx, double vy, double vz, int sinceUseMs, int toolTag, boolean sneaking) implements Rec {}

    record Velocity(long tick, long nanos, int source, double ix, double iy, double iz,
                    double vx, double vy, double vz) implements Rec {}

    record ModifiersChanged(long tick, long nanos, Modifiers modifiers) implements Rec {}

    record BlockBreak(long tick, long nanos, int phase, int x, int y, int z, int face, int state, float progress) implements Rec {}

    record Attack(long tick, long nanos, int hitType, int toolTag, String itemId) implements Rec {}

    record Use(long tick, long nanos, int hitType, int toolTag, String itemId, boolean sneaking) implements Rec {}

    record Bookmark(long tick, long nanos, int index, double x, double y, double z) implements Rec {}

    /** A chunk column entering (true) or leaving (false) the tracked radius. Offline grids drop untracked columns. */
    record Column(long tick, int cx, int cz, boolean tracked) implements Rec {}

    /** A copied 16x16x16 section; the writer resolves IDs, hashes and deduplicates off the client thread. */
    record SectionSnapshot(long tick, int cx, int sy, int cz, SectionSource source) implements Rec {}

    record BlockDelta(long tick, long nanos, int x, int y, int z, int oldState, int newState) implements Rec {}
}

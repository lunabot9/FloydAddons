package gg.floyd.capture;

import com.mojang.logging.LogUtils;
import gg.floyd.capture.archive.ArchiveFile;
import gg.floyd.capture.archive.CaptureFiles;
import gg.floyd.capture.archive.ClientSettings;
import gg.floyd.capture.archive.Privacy;
import gg.floyd.capture.archive.SessionHeader;
import gg.floyd.capture.archive.WriterRegistry;
import gg.floyd.capture.archive.WriterThread;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;

/**
 * Gameplay Capture: a passive, local-only recorder. Hooks only read game state and enqueue immutable records; one
 * daemon thread per recording writes the archive into the local exports folder. Nothing here sends packets, presses
 * or consumes keys, moves the player, changes game state or opens a network connection.
 */
public final class GameplayCapture {
    static final Logger LOGGER = LogUtils.getLogger();
    static final int RING_CAPACITY = 1 << 16;
    private static final WriterRegistry WRITERS = new WriterRegistry();
    private static final CommandJobs COMMANDS = new CommandJobs();
    private static volatile CaptureSession session;
    private static final CaptureStartup STARTUP = new CaptureStartup(
        directory -> {
            Privacy.preload();
            return CaptureFiles.Starts.after(directory);
        },
        () -> Runtime.getRuntime().addShutdownHook(new Thread(() -> shutdown("jvm_shutdown"), "floydaddons-capture-shutdown")));

    /** How a finished recording is reported; called on the writer thread exactly once per recording. */
    public interface Listener {
        /** The archive is complete. {@code reason} is the schema close reason. */
        void saved(Path file, long compressedBytes, String reason);

        void failed(Path file, Exception failure);
    }

    /**
     * Capture commands working off the client thread and the gate for their chat lines and folder openings;
     * {@link #shutdown} closes them.
     */
    public static CommandJobs commands() {
        return COMMANDS;
    }

    private GameplayCapture() {}

    /**
     * Loads the allow-lists and the start times of the captures already in {@code directory}, so neither F9 nor the
     * client tick reads files, and from then on drains writers on JVM exit. It reads files: call it off the client
     * thread. Recording is refused until a call has returned; one that throws leaves it refused, and the next call
     * tries again.
     */
    public static void initialize(Path directory) {
        STARTUP.load(directory);
    }

    /** Whether {@link #initialize} has succeeded, so {@link #start} may record. */
    public static boolean ready() {
        return STARTUP.starts() != null;
    }

    /** Cheap guard for hot hooks, including ones that also run on the integrated server thread. */
    public static boolean recording() {
        return session != null;
    }

    /** The archive being written, or null when idle. */
    public static Path activeFile() {
        CaptureSession active = session;
        return active == null ? null : active.file();
    }

    /** Nanoseconds since the active recording started, or -1 when idle. */
    public static long elapsedNanos() {
        CaptureSession active = session;
        return active == null ? -1 : System.nanoTime() - active.startNanos();
    }

    /** Compressed bytes the active recording has written so far, or 0 when idle. */
    public static long compressedBytes() {
        CaptureSession active = session;
        return active == null ? 0 : active.writer().compressedBytes();
    }

    /**
     * Starts a recording into {@code directory}, the folder given to {@link #initialize}. Client-thread work is limited
     * to cheap reads: the directory, file and GZIP stream are made by the writer thread. Returns the archive path, or
     * null when already recording, before {@link #initialize} has succeeded or once {@link #shutdown} has begun.
     * Synchronized with {@link #shutdown}, so a recording is either admitted before shutdown takes its drain set or
     * never begins.
     */
    public static synchronized Path start(Minecraft client, Path directory, String recorderVersion, Listener listener) {
        CaptureFiles.Starts starts = STARTUP.starts();
        if (session != null || starts == null) return null;
        UUID id = UUID.randomUUID();
        Instant started = Instant.now();
        Path file = directory.resolve(CaptureFiles.fileName(starts.next(started), id));
        long startNanos = System.nanoTime();
        ClientSettings settings = CaptureSession.settings(client);
        String header = SessionHeader.json(recorderVersion, id, started, startNanos, System.getProperty("os.name"),
            System.getProperty("os.arch"), settings, WorldTracker.RADIUS, RING_CAPACITY);
        CaptureSession created = new CaptureSession(file, startNanos, settings, client.level != null);
        WriterThread writer = new WriterThread(created.ring(), new ArchiveFile(file, McStates.INSTANCE, header), startNanos,
            new Outcome(created, listener));
        created.attach(writer);
        if (!WRITERS.admit(writer)) return null;
        session = created;
        LOGGER.info("Gameplay capture recording to {}", file);
        return file;
    }

    /** Stops the active recording; its writer drains the queue and writes the footer. False when idle. */
    public static boolean stop(String reason) {
        CaptureSession active = session;
        if (active == null) return false;
        session = null;
        active.writer().requestStop(reason);
        return true;
    }

    /** Drops a bookmark and returns its 1-based index, or 0 when idle. */
    public static int bookmark(Minecraft client) {
        CaptureSession active = session;
        return active == null ? 0 : active.bookmark(client);
    }

    /**
     * Client close or JVM exit: stop accepting records and refuse new recordings, cancel capture commands still reading
     * the captures folder and wait for a capture chat line or folder opening already under way, so none reaches the
     * player afterwards, then wait, without a deadline and through interrupts, for every admitted writer, including ones
     * already told to stop, to publish its archive or discard it after a write error, so no archive is cut off before
     * its footer.
     */
    public static void shutdown(String reason) {
        synchronized (GameplayCapture.class) {
            session = null;
            WRITERS.close();
        }
        try {
            COMMANDS.close();
        } finally {
            WRITERS.drain(reason);
        }
    }

    public static void clientTick(Minecraft client) {
        CaptureSession active = session;
        if (active != null) active.tick(client);
    }

    public static void frame(Minecraft client) {
        CaptureSession active = session;
        if (active != null) active.frame(client);
    }

    public static void mouseTurn(double rawDx, double rawDy) {
        CaptureSession active = session;
        if (active != null) active.mouseTurn(rawDx, rawDy);
    }

    public static void entityTurn(Entity entity, double xo, double yo) {
        CaptureSession active = session;
        if (active != null && entity == Minecraft.getInstance().player) active.playerTurn(entity, xo, yo);
    }

    public static void entityTurned(Entity entity) {
        CaptureSession active = session;
        if (active != null && entity == Minecraft.getInstance().player) active.playerTurned(entity);
    }

    /** Packet handlers first run on the network thread and re-queue; only the client-thread pass is observed. */
    public static void teleportBefore() {
        CaptureSession active = session;
        Minecraft client = Minecraft.getInstance();
        if (active != null && client.isSameThread()) active.teleportBefore(client);
    }

    public static void teleportAfter(ClientboundPlayerPositionPacket packet) {
        CaptureSession active = session;
        Minecraft client = Minecraft.getInstance();
        if (active != null && client.isSameThread()) active.teleportAfter(client, packet);
    }

    public static void entityMotion(ClientboundSetEntityMotionPacket packet) {
        CaptureSession active = session;
        Minecraft client = Minecraft.getInstance();
        if (active != null && client.isSameThread()) active.entityMotion(client, packet);
    }

    public static void explosion(ClientboundExplodePacket packet) {
        CaptureSession active = session;
        Minecraft client = Minecraft.getInstance();
        if (active != null && client.isSameThread()) active.explosion(client, packet);
    }

    /** {@code previous} is null when the chunk reported no change. Server-side chunks are ignored. */
    public static void blockChanged(LevelChunk chunk, BlockPos pos, BlockState state, BlockState previous) {
        CaptureSession active = session;
        if (active == null || previous == null || !chunk.getLevel().isClientSide()) return;
        active.blockChanged(chunk.getLevel(), pos, previous, state);
    }

    public static void chunkLoaded(ClientChunkCache cache, int cx, int cz) {
        CaptureSession active = session;
        if (active != null) active.chunkLoaded(cache, cx, cz);
    }

    public static void chunkDropped(ClientChunkCache cache, int cx, int cz) {
        CaptureSession active = session;
        if (active != null) active.chunkDropped(cache, cx, cz);
    }

    public static void attack(Minecraft client) {
        CaptureSession active = session;
        if (active != null) active.attack(client);
    }

    public static void use(Minecraft client) {
        CaptureSession active = session;
        if (active != null) active.use(client);
    }

    public static void breakStart(BlockPos pos, Direction face) {
        CaptureSession active = session;
        if (active != null) active.breakStart(Minecraft.getInstance(), pos, face);
    }

    public static void breakAbort(MultiPlayerGameMode gameMode) {
        CaptureSession active = session;
        if (active != null && gameMode.isDestroying()) active.breakAbort(Minecraft.getInstance(), gameMode);
    }

    /** Entry of {@code destroyBlock}; the outcome is reported by {@link #breakDoneEnd}. */
    public static void breakDoneBegin(MultiPlayerGameMode gameMode, BlockPos pos) {
        CaptureSession active = session;
        if (active != null) active.breakDoneBegin(Minecraft.getInstance(), gameMode, pos);
    }

    /** Return of {@code destroyBlock}: {@code destroyed} is vanilla's own return value. */
    public static void breakDoneEnd(boolean destroyed) {
        CaptureSession active = session;
        if (active != null) active.breakDoneEnd(destroyed);
    }

    /** Runs on the writer thread; a failed recording is released on the client thread. */
    private record Outcome(CaptureSession owner, Listener listener) implements WriterThread.Listener {
        @Override
        public void closed(WriterThread writer, String reason) {
            long bytes = writer.compressedBytes();
            LOGGER.info("Gameplay capture saved reason={} bytes={} dropped={} path={}", reason, bytes,
                writer.ring().dropped(), owner.file());
            listener.saved(owner.file(), bytes, reason);
        }

        @Override
        public void failed(WriterThread writer, Exception failure) {
            LOGGER.error("Gameplay capture could not write {}", owner.file(), failure);
            Minecraft.getInstance().execute(() -> {
                if (session == owner) session = null;
            });
            listener.failed(owner.file(), failure);
        }
    }
}

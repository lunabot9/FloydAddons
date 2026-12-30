package gg.floyd.capture.archive;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.zip.GZIPOutputStream;

/**
 * Single-threaded encoder for one archive. Strings and block states are interned into definition frames on first
 * use, section contents are content-addressed by SHA-256/64 and placed once per (cx, sy, cz, hash) while that
 * placement is current. Every record is fully encoded into memory before any byte is framed, so an encoding
 * failure never leaves a partial frame behind.
 */
public final class ArchiveWriter {
    private static final int BUFFER = 1 << 16;
    private final Counting counted;
    private final GZIPOutputStream gzip;
    private final DataOutputStream out;
    private final Payload body = new Payload();
    private final Payload aux = new Payload();
    private final StateCatalog catalog;
    private final HashMap<String, Integer> strings = new HashMap<>();
    private final BitSet definedStates = new BitSet();
    private final HashSet<Long> blobs = new HashSet<>();
    /** Column key -> (section Y -> placed hash). A delta, untrack or world change invalidates entries. */
    private final HashMap<Long, HashMap<Integer, Long>> placed = new HashMap<>();
    private final MessageDigest sha256;
    private final byte[] hashInput = new byte[CaptureFormat.SECTION_VOLUME * 4];
    private final short[] indices = new short[CaptureFormat.SECTION_VOLUME];
    private int[] paletteSlot = new int[0];
    private final long[] counts = new long[256];
    private long frames;
    private long uncompressed;

    public ArchiveWriter(OutputStream sink, StateCatalog catalog, String headerJson) throws IOException {
        this.catalog = catalog;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        counted = new Counting(sink);
        gzip = new GZIPOutputStream(counted, BUFFER, true);
        out = new DataOutputStream(new BufferedOutputStream(gzip, BUFFER));
        out.write(CaptureFormat.MAGIC);
        uncompressed += CaptureFormat.MAGIC.length;
        body.reset();
        body.data.write(headerJson.getBytes(StandardCharsets.UTF_8));
        frame(CaptureFormat.HEADER, body);
    }

    public void write(Rec rec) throws IOException {
        body.reset();
        DataOutputStream d = body.data;
        switch (rec) {
            case Rec.Settings s -> {
                d.writeLong(s.tick());
                d.writeLong(s.nanos());
                d.write(s.settings().toJson().toString().getBytes(StandardCharsets.UTF_8));
                frame(CaptureFormat.SETTINGS, body);
            }
            case Rec.World w -> {
                int dimension = ref(Privacy.Field.DIMENSION, w.dimension());
                d.writeLong(w.tick());
                d.writeLong(w.nanos());
                d.writeInt(dimension);
                d.writeByte(w.serverKind());
                d.writeInt(w.minSectionY());
                d.writeInt(w.sectionCount());
                placed.clear();
                frame(CaptureFormat.WORLD, body);
            }
            case Rec.Frame f -> encodeFrame(f, d);
            case Rec.Tick t -> encodeTick(t, d);
            case Rec.Teleport t -> {
                event(d, CaptureFormat.EVENT_TELEPORT, t.tick(), t.nanos());
                d.writeByte(t.kind());
                d.writeInt(t.teleportId());
                d.writeShort(t.relativeMask());
                d.writeDouble(t.fromX());
                d.writeDouble(t.fromY());
                d.writeDouble(t.fromZ());
                d.writeFloat(t.fromYaw());
                d.writeFloat(t.fromPitch());
                d.writeDouble(t.toX());
                d.writeDouble(t.toY());
                d.writeDouble(t.toZ());
                d.writeFloat(t.toYaw());
                d.writeFloat(t.toPitch());
                d.writeDouble(t.vx());
                d.writeDouble(t.vy());
                d.writeDouble(t.vz());
                d.writeInt(t.sinceUseMs());
                d.writeByte(t.toolTag());
                d.writeBoolean(t.sneaking());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.Velocity v -> {
                event(d, CaptureFormat.EVENT_VELOCITY, v.tick(), v.nanos());
                d.writeByte(v.source());
                d.writeDouble(v.ix());
                d.writeDouble(v.iy());
                d.writeDouble(v.iz());
                d.writeDouble(v.vx());
                d.writeDouble(v.vy());
                d.writeDouble(v.vz());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.ModifiersChanged m -> {
                event(d, CaptureFormat.EVENT_MODIFIERS, m.tick(), m.nanos());
                modifiers(d, m.modifiers());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.BlockBreak b -> {
                int state = state(b.state());
                event(d, CaptureFormat.EVENT_BLOCK_BREAK, b.tick(), b.nanos());
                d.writeByte(b.phase());
                d.writeInt(b.x());
                d.writeInt(b.y());
                d.writeInt(b.z());
                d.writeByte(b.face());
                d.writeInt(state);
                d.writeFloat(b.progress());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.Attack a -> {
                int item = ref(Privacy.Field.ITEM, a.itemId());
                event(d, CaptureFormat.EVENT_ATTACK, a.tick(), a.nanos());
                d.writeByte(a.hitType());
                d.writeByte(a.toolTag());
                d.writeInt(item);
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.Use u -> {
                int item = ref(Privacy.Field.ITEM, u.itemId());
                event(d, CaptureFormat.EVENT_USE, u.tick(), u.nanos());
                d.writeByte(u.hitType());
                d.writeByte(u.toolTag());
                d.writeInt(item);
                d.writeBoolean(u.sneaking());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.Bookmark b -> {
                event(d, CaptureFormat.EVENT_BOOKMARK, b.tick(), b.nanos());
                d.writeInt(b.index());
                d.writeDouble(b.x());
                d.writeDouble(b.y());
                d.writeDouble(b.z());
                frame(CaptureFormat.EVENT, body);
            }
            case Rec.Column c -> {
                if (!c.tracked()) placed.remove(columnKey(c.cx(), c.cz()));
                d.writeLong(c.tick());
                d.writeInt(c.cx());
                d.writeInt(c.cz());
                d.writeBoolean(c.tracked());
                frame(CaptureFormat.COLUMN, body);
            }
            case Rec.SectionSnapshot s -> encodeSection(s);
            case Rec.BlockDelta b -> {
                int oldState = state(b.oldState());
                int newState = state(b.newState());
                HashMap<Integer, Long> column = placed.get(columnKey(b.x() >> 4, b.z() >> 4));
                if (column != null) column.remove(b.y() >> 4);
                d.writeLong(b.tick());
                d.writeLong(b.nanos());
                d.writeInt(b.x());
                d.writeInt(b.y());
                d.writeInt(b.z());
                d.writeInt(oldState);
                d.writeInt(newState);
                frame(CaptureFormat.BLOCK_DELTA, body);
            }
        }
    }

    /** Ring health; emitted by the writer thread when the drop counter changes. */
    public void stats(long nanos, long dropped, long highWater) throws IOException {
        body.reset();
        body.data.writeLong(nanos);
        body.data.writeLong(dropped);
        body.data.writeLong(highWater);
        body.data.writeLong(frames);
        frame(CaptureFormat.STATS, body);
    }

    /** Pushes everything written so far through a GZIP sync flush, so a crash leaves a readable prefix. */
    public void flush() throws IOException {
        out.flush();
    }

    public void finish(String footerJson) throws IOException {
        body.reset();
        body.data.write(footerJson.getBytes(StandardCharsets.UTF_8));
        frame(CaptureFormat.FOOTER, body);
        out.flush();
        gzip.finish();
        out.close();
    }

    /** Closes the sink after a failure without writing more frames. */
    public void abort() {
        try {
            counted.close();
        } catch (IOException ignored) {
            // The archive is already incomplete; the failure that led here is reported by the caller.
        }
    }

    public long compressedBytes() {
        return counted.count;
    }

    public long uncompressedBytes() {
        return uncompressed;
    }

    public long count(int type) {
        return counts[type];
    }

    /** Frames written, including definitions. */
    public long frames() {
        return frames;
    }

    private void encodeFrame(Rec.Frame f, DataOutputStream d) throws IOException {
        Rec.Hit hit = f.hit();
        int hitState = hit.type() == CaptureFormat.HIT_BLOCK ? state(hit.state()) : 0;
        int entity = hit.type() == CaptureFormat.HIT_ENTITY ? ref(Privacy.Field.ENTITY, hit.entityType()) : 0;
        d.writeLong(f.frame());
        d.writeLong(f.nanos());
        d.writeLong(f.tick());
        d.writeByte(f.screen());
        d.writeByte(f.flags());
        d.writeFloat(f.partialTick());
        d.writeDouble(f.rawDx());
        d.writeDouble(f.rawDy());
        d.writeDouble(f.turnDx());
        d.writeDouble(f.turnDy());
        d.writeLong(f.turnNanos());
        d.writeFloat(f.yaw());
        d.writeFloat(f.pitch());
        d.writeDouble(f.yawD());
        d.writeDouble(f.pitchD());
        d.writeByte(hit.type());
        if (hit.type() == CaptureFormat.HIT_BLOCK) {
            d.writeInt(hit.x());
            d.writeInt(hit.y());
            d.writeInt(hit.z());
            d.writeByte(hit.face());
            d.writeInt(hitState);
        } else if (hit.type() == CaptureFormat.HIT_ENTITY) {
            d.writeInt(entity);
        }
        if (hit.type() != CaptureFormat.HIT_NONE) {
            d.writeDouble(hit.hx());
            d.writeDouble(hit.hy());
            d.writeDouble(hit.hz());
            d.writeDouble(hit.distance());
        }
        frame(CaptureFormat.FRAME, body);
    }

    private void encodeTick(Rec.Tick t, DataOutputStream d) throws IOException {
        int pose = ref(Privacy.Field.POSE, t.pose());
        Rec.Held held = t.held();
        int item = ref(Privacy.Field.ITEM, held.itemId());
        int skyblock = ref(Privacy.Field.SKYBLOCK, held.skyblockId());
        d.writeLong(t.tick());
        d.writeLong(t.nanos());
        d.writeLong(t.gameTime());
        d.writeDouble(t.x());
        d.writeDouble(t.y());
        d.writeDouble(t.z());
        d.writeDouble(t.vx());
        d.writeDouble(t.vy());
        d.writeDouble(t.vz());
        d.writeFloat(t.yaw());
        d.writeFloat(t.pitch());
        d.writeFloat(t.headYaw());
        d.writeInt(t.flags());
        d.writeInt(pose);
        d.writeFloat(t.eyeHeight());
        d.writeFloat(t.speed());
        modifiers(d, t.modifiers());
        d.writeShort(t.keys());
        d.writeByte(t.input());
        d.writeFloat(t.moveX());
        d.writeFloat(t.moveZ());
        d.writeByte(t.hotbarSlot());
        d.writeInt(item);
        d.writeInt(skyblock);
        d.writeByte(held.toolTag());
        d.writeByte(held.toolFlags());
        d.writeByte(t.screen());
        d.writeFloat(t.destroyProgress());
        d.writeInt(t.destroyX());
        d.writeInt(t.destroyY());
        d.writeInt(t.destroyZ());
        frame(CaptureFormat.TICK, body);
    }

    private static void modifiers(DataOutputStream d, Rec.Modifiers m) throws IOException {
        d.writeFloat(m.walkSpeed());
        d.writeFloat(m.flySpeed());
        d.writeDouble(m.movementSpeed());
        d.writeDouble(m.jumpStrength());
        d.writeDouble(m.stepHeight());
        d.writeDouble(m.gravity());
        d.writeDouble(m.sneakingSpeed());
        d.writeDouble(m.waterMovementEfficiency());
        d.writeDouble(m.movementEfficiency());
        d.writeShort(m.speed());
        d.writeShort(m.slowness());
        d.writeShort(m.jumpBoost());
        d.writeShort(m.dolphinsGrace());
        d.writeShort(m.levitation());
        d.writeShort(m.slowFalling());
        d.writeShort(m.depthStrider());
        d.writeShort(m.soulSpeed());
        d.writeShort(m.swiftSneak());
    }

    private static void event(DataOutputStream d, int kind, long tick, long nanos) throws IOException {
        d.writeByte(kind);
        d.writeLong(tick);
        d.writeLong(nanos);
    }

    private void encodeSection(Rec.SectionSnapshot s) throws IOException {
        int[] ids = s.source().globalIds();
        if (ids.length != CaptureFormat.SECTION_VOLUME) throw new IllegalArgumentException("section must hold 4096 states");
        ByteBuffer.wrap(hashInput).asIntBuffer().put(ids);
        byte[] digest = sha256.digest(hashInput);
        long hash = ByteBuffer.wrap(digest, 0, 8).getLong();
        if (!blobs.contains(hash)) {
            writeBlob(hash, ids);
            blobs.add(hash);
        }
        HashMap<Integer, Long> column = placed.computeIfAbsent(columnKey(s.cx(), s.cz()), key -> new HashMap<>());
        Long current = column.get(s.sy());
        if (current != null && current == hash) return;
        column.put(s.sy(), hash);
        body.reset();
        DataOutputStream d = body.data;
        d.writeLong(s.tick());
        d.writeInt(s.cx());
        d.writeInt(s.sy());
        d.writeInt(s.cz());
        d.writeLong(hash);
        frame(CaptureFormat.SECTION_PLACE, body);
    }

    private void writeBlob(long hash, int[] ids) throws IOException {
        int max = 0;
        for (int id : ids) {
            if (id < 0) throw new IllegalArgumentException("negative block-state ID");
            if (id > max) max = id;
        }
        if (paletteSlot.length <= max) paletteSlot = Arrays.copyOf(paletteSlot, Math.max(max + 1, paletteSlot.length * 2));
        // paletteSlot holds index + 1 for IDs seen in this section; reset only those entries afterwards.
        int[] palette = new int[CaptureFormat.SECTION_VOLUME];
        int size = 0;
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            int slot = paletteSlot[id];
            if (slot == 0) {
                palette[size] = id;
                slot = ++size;
                paletteSlot[id] = slot;
            }
            indices[i] = (short) (slot - 1);
        }
        for (int i = 0; i < size; i++) paletteSlot[palette[i]] = 0;
        for (int i = 0; i < size; i++) state(palette[i]);
        body.reset();
        DataOutputStream d = body.data;
        d.writeLong(hash);
        d.writeShort(size);
        for (int i = 0; i < size; i++) d.writeInt(palette[i]);
        if (size > 1 && size <= 256) {
            for (short index : indices) d.writeByte(index);
        } else if (size > 256) {
            for (short index : indices) d.writeShort(index);
        }
        frame(CaptureFormat.SECTION_BLOB, body);
    }

    /** The value must be valid for the field it is used in, every time: one spelling can be a vanilla entity but not an item. */
    private int ref(Privacy.Field field, String value) throws IOException {
        if (value == null) return 0;
        if (!Privacy.archivable(field, value)) throw new IllegalArgumentException("refusing to archive an unsanitized string");
        Integer known = strings.get(value);
        if (known != null) return known;
        int id = strings.size() + 1;
        aux.reset();
        aux.data.writeInt(id);
        str16(aux.data, value);
        frame(CaptureFormat.STRING_DEF, aux);
        strings.put(value, id);
        return id;
    }

    private int state(int id) throws IOException {
        if (id < 0) throw new IllegalArgumentException("negative block-state ID");
        if (definedStates.get(id)) return id;
        StateCatalog.StateInfo info = catalog.describe(id);
        aux.reset();
        DataOutputStream d = aux.data;
        d.writeInt(id);
        str16(d, Privacy.blockStateName(info.name()));
        d.writeShort(info.flags());
        d.writeByte(info.fluid());
        d.writeByte(info.fluidAmount());
        d.writeFloat(info.friction());
        d.writeFloat(info.speedFactor());
        d.writeFloat(info.jumpFactor());
        double[] boxes = info.boxes();
        if (boxes.length % 6 != 0) throw new IllegalArgumentException("collision boxes must be sextets");
        d.writeShort(boxes.length / 6);
        for (double value : boxes) d.writeDouble(value);
        frame(CaptureFormat.STATE_DEF, aux);
        definedStates.set(id);
        return id;
    }

    private static void str16(DataOutputStream d, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 0xFFFF) throw new IllegalArgumentException("string too long");
        d.writeShort(bytes.length);
        d.write(bytes);
    }

    private void frame(int type, Payload payload) throws IOException {
        out.writeByte(type);
        out.writeInt(payload.size());
        payload.writeTo(out);
        counts[type]++;
        frames++;
        uncompressed += 5L + payload.size();
    }

    static long columnKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    private static final class Payload extends ByteArrayOutputStream {
        final DataOutputStream data = new DataOutputStream(this);

        Payload() {
            super(512);
        }
    }

    /** Compressed byte count for the HUD; written by the writer thread only. */
    private static final class Counting extends FilterOutputStream {
        volatile long count;

        Counting(OutputStream sink) {
            super(sink);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }
    }
}

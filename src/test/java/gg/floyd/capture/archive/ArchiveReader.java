package gg.floyd.capture.archive;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Test-side decoder: frames, dictionaries and a section grid replay, mirroring the schema-1 reader rules. */
final class ArchiveReader {
    record Frame(int type, byte[] payload) {
        DataInputStream data() {
            return new DataInputStream(new ByteArrayInputStream(payload));
        }

        String text() {
            return new String(payload, StandardCharsets.UTF_8);
        }
    }

    final List<Frame> frames = new ArrayList<>();
    final Map<Integer, String> strings = new HashMap<>();
    final Map<Integer, String> stateNames = new HashMap<>();
    final Map<Long, int[]> blobs = new HashMap<>();
    /** (cx, sy, cz) -> mutable ids for tracked sections, replayed in stream order. */
    final Map<List<Integer>, int[]> grid = new HashMap<>();
    boolean truncated;

    static ArchiveReader read(byte[] archive) throws IOException {
        ArchiveReader reader = new ArchiveReader();
        byte[] raw = inflate(archive, reader);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw));
        byte[] magic = new byte[CaptureFormat.MAGIC.length];
        in.readFully(magic);
        if (!Arrays.equals(magic, CaptureFormat.MAGIC)) throw new IOException("bad magic");
        while (in.available() > 0) {
            int type;
            byte[] payload;
            try {
                type = in.readUnsignedByte();
                int length = in.readInt();
                payload = new byte[length];
                in.readFully(payload);
            } catch (EOFException partial) {
                reader.truncated = true;
                break;
            }
            Frame frame = new Frame(type, payload);
            reader.frames.add(frame);
            reader.apply(frame);
        }
        return reader;
    }

    /** Inflates a whole or sync-flushed GZIP member; a missing trailer marks the archive truncated. */
    private static byte[] inflate(byte[] archive, ArchiveReader reader) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(archive))) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        } catch (EOFException missingTrailer) {
            reader.truncated = true;
        }
        return out.toByteArray();
    }

    private void apply(Frame frame) throws IOException {
        DataInputStream d = frame.data();
        switch (frame.type()) {
            case CaptureFormat.STRING_DEF -> strings.put(d.readInt(), str16(d));
            case CaptureFormat.STATE_DEF -> stateNames.put(d.readInt(), str16(d));
            case CaptureFormat.WORLD -> grid.clear();
            case CaptureFormat.SECTION_BLOB -> {
                long hash = d.readLong();
                int size = d.readUnsignedShort();
                int[] palette = new int[size];
                for (int i = 0; i < size; i++) palette[i] = d.readInt();
                int[] ids = new int[CaptureFormat.SECTION_VOLUME];
                for (int i = 0; i < ids.length; i++) {
                    int index = size == 1 ? 0 : size <= 256 ? d.readUnsignedByte() : d.readUnsignedShort();
                    ids[i] = palette[index];
                }
                blobs.put(hash, ids);
            }
            case CaptureFormat.SECTION_PLACE -> {
                d.readLong();
                int cx = d.readInt(), sy = d.readInt(), cz = d.readInt();
                long hash = d.readLong();
                grid.put(List.of(cx, sy, cz), blobs.get(hash).clone());
            }
            case CaptureFormat.COLUMN -> {
                d.readLong();
                int cx = d.readInt(), cz = d.readInt();
                if (!d.readBoolean()) grid.keySet().removeIf(key -> key.get(0) == cx && key.get(2) == cz);
            }
            case CaptureFormat.BLOCK_DELTA -> {
                d.readLong();
                d.readLong();
                int x = d.readInt(), y = d.readInt(), z = d.readInt();
                d.readInt();
                int state = d.readInt();
                int[] section = grid.get(List.of(x >> 4, y >> 4, z >> 4));
                if (section != null) section[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = state;
            }
            default -> {
            }
        }
    }

    int blockAt(int x, int y, int z) {
        int[] section = grid.get(List.of(x >> 4, y >> 4, z >> 4));
        return section == null ? -1 : section[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)];
    }

    List<Frame> ofType(int type) {
        return frames.stream().filter(frame -> frame.type() == type).toList();
    }

    String header() {
        return frames.getFirst().text();
    }

    static String str16(DataInputStream d) throws IOException {
        byte[] bytes = new byte[d.readUnsignedShort()];
        d.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static long sectionHash(int[] ids) throws Exception {
        ByteBuffer buffer = ByteBuffer.allocate(ids.length * 4);
        buffer.asIntBuffer().put(ids);
        return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(buffer.array()), 0, 8).getLong();
    }
}

package gg.floyd.capture.archive;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipException;

/**
 * The local exports folder, {@code <game directory>/floydaddons/captures}, and its file names:
 * {@code <yyyyMMdd-HHmmss-SSS>Z-<first 8 hex of the session ID>.skycap.gz}. The stamp is the UTC start time to the
 * millisecond, so name order is start order, unaffected by daylight saving or time zone changes.
 */
public final class CaptureFiles {
    public static final String SUFFIX = ".skycap.gz";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS'Z'").withZone(ZoneOffset.UTC);
    private static final int STAMP_LENGTH = "yyyyMMdd-HHmmss-SSSZ".length();
    private static final int READ_BUFFER = 64 * 1024;

    private CaptureFiles() {}

    public static Path directory(Path gameDirectory) {
        return gameDirectory.resolve("floydaddons").resolve("captures");
    }

    public static String fileName(Instant start, UUID sessionId) {
        return STAMP.format(start) + "-" + sessionId.toString().substring(0, 8) + SUFFIX;
    }

    /**
     * Start times for new recordings in one captures folder: each is later than every capture already there and every
     * start handed out before, so recordings begun within one millisecond, or after the clock was set back, in this
     * game session or since an earlier one, are never named as older than an existing capture.
     */
    public static final class Starts {
        private final AtomicLong last;

        private Starts(long last) {
            this.last = new AtomicLong(last);
        }

        /** Reads the names in {@code directory} once. */
        public static Starts after(Path directory) {
            long latest = Long.MIN_VALUE;
            try (Stream<Path> children = Files.list(directory)) {
                for (Path child : (Iterable<Path>) children::iterator) latest = Math.max(latest, startMillis(child));
            } catch (IOException | UncheckedIOException unreadable) {
                // No floor: a recording into a folder that cannot be read fails to open and reports that itself.
            }
            return new Starts(latest);
        }

        public Instant next(Instant now) {
            return Instant.ofEpochMilli(last.accumulateAndGet(now.toEpochMilli(), (previous, clock) -> Math.max(previous + 1, clock)));
        }
    }

    /** The start time in a capture's name, or {@link Long#MIN_VALUE} for any other file. */
    private static long startMillis(Path file) {
        String name = file.getFileName().toString();
        if (!name.endsWith(SUFFIX) || name.length() < STAMP_LENGTH) return Long.MIN_VALUE;
        try {
            return STAMP.parse(name.substring(0, STAMP_LENGTH), Instant::from).toEpochMilli();
        } catch (DateTimeParseException otherName) {
            return Long.MIN_VALUE;
        }
    }

    /** One capture file in the exports folder. */
    public record Entry(Path file, long bytes) {}

    /**
     * Finished captures directly inside {@code directory}, newest first by the start time in their names: archives a
     * strict schema-1 reader accepts as a finished recording, see {@link FinishedCapture}. A recording still being
     * written, or left unfinished by a failed write or crash, is a {@code .part} file and is never listed; a file
     * under a capture name that is truncated, corrupt, unreadable or no finished schema-1 recording is skipped, as are
     * other files and folders. Every call reads each archive again, so a file changed, replaced or made unreadable
     * since an earlier call is judged by what it holds now, whatever its size and modification time. Checking an
     * archive inflates it, so call this off the client thread. A folder that does not exist yet lists nothing.
     */
    public static List<Entry> list(Path directory) throws IOException {
        return list(directory, Integer.MAX_VALUE, () -> false);
    }

    /**
     * The first {@code limit} entries of {@link #list(Path)}. Archives are checked newest first and checking stops
     * once {@code limit} finished ones are found, so finding the latest capture reads one archive while it is
     * finished. {@code cancelled} is asked for each folder entry, before each archive is opened and while one is
     * inflated; once it answers true the scan closes the archive it is reading, opens no other and throws
     * {@link CancellationException}.
     */
    public static List<Entry> list(Path directory, int limit, BooleanSupplier cancelled) throws IOException {
        List<Path> named = new ArrayList<>();
        try (Stream<Path> children = Files.list(directory)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                stopIf(cancelled);
                if (child.getFileName().toString().endsWith(SUFFIX)) named.add(child);
            }
        } catch (NoSuchFileException missing) {
            return List.of();
        }
        named.sort(Comparator.comparing((Path file) -> file.getFileName().toString()).reversed());
        List<Entry> captures = new ArrayList<>();
        for (Path file : named) {
            if (captures.size() >= limit) break;
            stopIf(cancelled);
            long bytes = finishedBytes(file, cancelled);
            if (bytes >= 0) captures.add(new Entry(file, bytes));
        }
        return captures;
    }

    private static void stopIf(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) throw new CancellationException("the captures folder scan was cancelled");
    }

    /** The size of {@code file}, as just read, when it is a finished archive, else -1. */
    private static long finishedBytes(Path file, BooleanSupplier cancelled) {
        if (!Files.isRegularFile(file)) return -1; // opening a pipe or device named like a capture could block
        try (InputStream raw = Files.newInputStream(file); Member member = Member.open(raw, cancelled)) {
            return FinishedCapture.holds(member) ? member.fileBytes : -1;
        } catch (IOException truncatedCorruptOrUnreadable) {
            return -1;
        }
    }

    /**
     * The data of a file holding exactly one GZIP member, read the way a strict schema-1 reader checks a finished
     * recording: the flag-free header the writer makes, deflate data, a CRC32 and length trailer matching what was
     * inflated, and the physical end of the file right after that trailer. The end of the data is reported only once
     * all of that holds; a file cut short, a wrong trailer, and any byte after the trailer, a second member, even an
     * empty one, included, throw instead.
     */
    private static final class Member extends InputStream {
        private static final int HEADER_BYTES = 10;
        private static final int TRAILER_BYTES = 8;
        private final InputStream file;
        private final BooleanSupplier cancelled;
        private final Inflater inflater = new Inflater(true);
        private final CRC32 crc = new CRC32();
        private final byte[] input = new byte[READ_BUFFER];
        private final byte[] single = new byte[1];
        /** Bytes last handed to the inflater, from the start of {@link #input}. */
        private int filled;
        private long inflated;
        private long fileBytes = HEADER_BYTES;
        private boolean ended;

        private Member(InputStream file, BooleanSupplier cancelled) {
            this.file = file;
            this.cancelled = cancelled;
        }

        /**
         * Reads the header: ID1, ID2, CM deflate and FLG with no flag set; the time, XFL and OS bytes may be anything.
         * Each inflating step asks {@code cancelled} first, see {@link CaptureFiles#list(Path, int, BooleanSupplier)}.
         */
        static Member open(InputStream file, BooleanSupplier cancelled) throws IOException {
            byte[] header = file.readNBytes(HEADER_BYTES);
            if (header.length < HEADER_BYTES || header[0] != (byte) 0x1f || header[1] != (byte) 0x8b
                || header[2] != Deflater.DEFLATED || header[3] != 0) {
                throw new ZipException("not a flag-free GZIP member header");
            }
            return new Member(file, cancelled);
        }

        @Override
        public int read() throws IOException {
            return read(single, 0, 1) < 0 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, buffer.length);
            if (length == 0) return 0;
            while (!ended) {
                stopIf(cancelled);
                int count;
                try {
                    count = inflater.inflate(buffer, offset, length);
                } catch (DataFormatException corrupt) {
                    throw new ZipException("corrupt deflate data");
                }
                if (count > 0) {
                    crc.update(buffer, offset, count);
                    inflated += count;
                    return count;
                }
                if (inflater.finished()) trailer();
                else if (inflater.needsDictionary()) throw new ZipException("deflate data that needs a preset dictionary");
                else if (inflater.needsInput()) fill();
            }
            return -1;
        }

        private void fill() throws IOException {
            filled = file.read(input);
            if (filled < 0) throw new EOFException("the GZIP member is cut short");
            fileBytes += filled;
            inflater.setInput(input, 0, filled);
        }

        /** The deflate data ended: its trailer must follow, match what was inflated, and end the file. */
        private void trailer() throws IOException {
            int left = inflater.getRemaining();
            if (left > TRAILER_BYTES) throw new ZipException("bytes follow the GZIP member");
            byte[] trailer = new byte[TRAILER_BYTES];
            System.arraycopy(input, filled - left, trailer, 0, left);
            int missing = TRAILER_BYTES - left;
            if (file.readNBytes(trailer, left, missing) < missing) throw new EOFException("the GZIP trailer is cut short");
            fileBytes += missing;
            if (file.read() >= 0) throw new ZipException("bytes follow the GZIP member");
            ByteBuffer little = ByteBuffer.wrap(trailer).order(ByteOrder.LITTLE_ENDIAN);
            if (Integer.toUnsignedLong(little.getInt()) != crc.getValue() || little.getInt() != (int) inflated) {
                throw new ZipException("the GZIP trailer's CRC32 or length does not match the data");
            }
            ended = true;
        }

        @Override
        public void close() {
            inflater.end();
        }
    }
}

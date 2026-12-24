package gg.floyd.capture.archive;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a strict schema-1 reader ({@code inspect_skycap.py validate --require-footer}) requires of the inflated data of
 * a finished recording, short of decoding every frame: the magic; a HEADER first and nowhere else, whose JSON has
 * exactly the schema-1 keys with their types, values and enum tables; frames of known types and plausible lengths;
 * and a FOOTER last, whose JSON has exactly the footer keys with their types, a known close reason, frame counts that
 * match the frames before it and an uncompressed size that matches the bytes before it. Other frames are skipped
 * unread: their payloads are the recorder's own encoding of allow-listed values.
 */
final class FinishedCapture {
    private static final int BUFFER = 64 * 1024;
    /** A longer frame is corrupt to schema-1 readers. */
    private static final long MAX_FRAME_BYTES = 1 << 24;
    private static final Set<Integer> TYPES = Set.of(CaptureFormat.HEADER, CaptureFormat.SETTINGS, CaptureFormat.WORLD,
        CaptureFormat.FRAME, CaptureFormat.TICK, CaptureFormat.EVENT, CaptureFormat.COLUMN, CaptureFormat.SECTION_BLOB,
        CaptureFormat.SECTION_PLACE, CaptureFormat.BLOCK_DELTA, CaptureFormat.STATE_DEF, CaptureFormat.STRING_DEF,
        CaptureFormat.STATS, CaptureFormat.FOOTER);

    private static final Map<String, Kind> HEADER_KEYS = Map.ofEntries(Map.entry("format", Kind.STRING),
        Map.entry("schemaVersion", Kind.INTEGER), Map.entry("minecraftVersion", Kind.STRING),
        Map.entry("recorderVersion", Kind.STRING), Map.entry("sessionId", Kind.STRING), Map.entry("startedUtc", Kind.STRING),
        Map.entry("startNanos", Kind.INTEGER), Map.entry("os", Kind.STRING), Map.entry("osArch", Kind.STRING),
        Map.entry("worldRadiusChunks", Kind.INTEGER), Map.entry("ringCapacity", Kind.INTEGER),
        Map.entry("settings", Kind.OBJECT), Map.entry("enums", Kind.OBJECT));
    private static final Map<String, Kind> SETTINGS_KEYS = Map.ofEntries(Map.entry("sensitivity", Kind.NUMBER),
        Map.entry("rawMouseInput", Kind.BOOLEAN), Map.entry("smoothCamera", Kind.BOOLEAN), Map.entry("fov", Kind.INTEGER),
        Map.entry("guiScale", Kind.INTEGER), Map.entry("autoJump", Kind.BOOLEAN), Map.entry("renderDistance", Kind.INTEGER),
        Map.entry("invertMouseX", Kind.BOOLEAN), Map.entry("invertMouseY", Kind.BOOLEAN),
        Map.entry("toggleCrouch", Kind.BOOLEAN), Map.entry("toggleSprint", Kind.BOOLEAN),
        Map.entry("fovEffectScale", Kind.NUMBER), Map.entry("framerateLimit", Kind.INTEGER),
        Map.entry("enableVsync", Kind.BOOLEAN), Map.entry("windowWidth", Kind.INTEGER),
        Map.entry("windowHeight", Kind.INTEGER));
    private static final Map<String, Kind> FOOTER_KEYS = Map.ofEntries(Map.entry("closeReason", Kind.STRING),
        Map.entry("durationNanos", Kind.INTEGER), Map.entry("frames", Kind.INTEGER), Map.entry("ticks", Kind.INTEGER),
        Map.entry("events", Kind.INTEGER), Map.entry("sectionBlobs", Kind.INTEGER),
        Map.entry("sectionPlacements", Kind.INTEGER), Map.entry("blockDeltas", Kind.INTEGER),
        Map.entry("droppedRecords", Kind.INTEGER), Map.entry("queueHighWater", Kind.INTEGER),
        Map.entry("encodeErrors", Kind.INTEGER), Map.entry("uncompressedBytes", Kind.INTEGER));
    /** Footer counter to the frame type whose number of frames it must equal. */
    private static final Map<String, Integer> COUNTED = Map.of("frames", CaptureFormat.FRAME, "ticks", CaptureFormat.TICK,
        "events", CaptureFormat.EVENT, "sectionBlobs", CaptureFormat.SECTION_BLOB,
        "sectionPlacements", CaptureFormat.SECTION_PLACE, "blockDeltas", CaptureFormat.BLOCK_DELTA);
    private static final Set<String> CLOSE_REASONS = Set.of("user_toggle", "client_close", "jvm_shutdown");
    private static final Set<String> OS_FAMILIES = Set.of("windows", "macos", "linux", "other");
    private static final Set<String> ARCH_FAMILIES = Set.of("x86_64", "aarch64", "other");
    private static final JsonElement ENUMS = JsonParser.parseString(SessionHeader.enums().toString());
    private static final Pattern RANDOM_UUID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z.+-]{1,32}");
    private static final Pattern STARTED_UTC = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
    /** A JSON number without fraction or exponent, which schema-1 readers take as an integer. */
    private static final Pattern INTEGER_TEXT = Pattern.compile("-?(0|[1-9][0-9]*)");

    private FinishedCapture() {}

    /** Whether {@code inflated}, read to its end, is a finished schema-1 recording as described above. */
    static boolean holds(InputStream inflated) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(inflated, BUFFER));
        byte[] magic = new byte[CaptureFormat.MAGIC.length];
        in.readFully(magic);
        if (!Arrays.equals(magic, CaptureFormat.MAGIC)) return false;
        long offset = magic.length;
        long[] counts = new long[256];
        for (boolean first = true; ; first = false) {
            int type = in.read();
            if (type < 0) return false;
            long length = Integer.toUnsignedLong(in.readInt());
            if (length > MAX_FRAME_BYTES || !TYPES.contains(type) || first != (type == CaptureFormat.HEADER)) return false;
            if (type == CaptureFormat.FOOTER) return footer(json(in, (int) length), counts, offset) && in.read() < 0;
            if (type == CaptureFormat.HEADER) {
                if (!header(json(in, (int) length))) return false;
            } else {
                in.skipNBytes(length);
            }
            counts[type]++;
            offset += 5 + length;
        }
    }

    private static boolean header(JsonElement value) {
        if (!shaped(value, HEADER_KEYS)) return false;
        JsonObject header = value.getAsJsonObject();
        return "skycap".equals(header.get("format").getAsString())
            && is(header, "schemaVersion", CaptureFormat.SCHEMA_VERSION)
            && CaptureFormat.MINECRAFT_VERSION.equals(header.get("minecraftVersion").getAsString())
            && VERSION.matcher(header.get("recorderVersion").getAsString()).matches()
            && RANDOM_UUID.matcher(header.get("sessionId").getAsString()).matches()
            && STARTED_UTC.matcher(header.get("startedUtc").getAsString()).matches()
            && OS_FAMILIES.contains(header.get("os").getAsString())
            && ARCH_FAMILIES.contains(header.get("osArch").getAsString())
            && shaped(header.get("settings"), SETTINGS_KEYS)
            && ENUMS.equals(header.get("enums"));
    }

    /** {@code offset} is where the FOOTER frame begins in the inflated data, {@code counts} the frames before it by type. */
    private static boolean footer(JsonElement value, long[] counts, long offset) {
        if (!shaped(value, FOOTER_KEYS)) return false;
        JsonObject footer = value.getAsJsonObject();
        if (!CLOSE_REASONS.contains(footer.get("closeReason").getAsString())) return false;
        for (Map.Entry<String, Integer> counted : COUNTED.entrySet()) {
            if (!is(footer, counted.getKey(), counts[counted.getValue()])) return false;
        }
        return is(footer, "uncompressedBytes", offset);
    }

    /** One complete JSON value in strict UTF-8 and strict JSON, or null. */
    private static JsonElement json(DataInputStream in, int length) throws IOException {
        byte[] payload = new byte[length];
        in.readFully(payload);
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(payload)).toString();
            JsonReader reader = new JsonReader(new StringReader(text));
            reader.setStrictness(Strictness.STRICT);
            JsonElement value = JsonParser.parseReader(reader);
            return reader.peek() == JsonToken.END_DOCUMENT ? value : null;
        } catch (IOException | JsonParseException malformed) {
            return null;
        }
    }

    /** Whether {@code value} is an object with exactly the keys of {@code keys}, each holding its kind of value. */
    private static boolean shaped(JsonElement value, Map<String, Kind> keys) {
        if (value == null || !value.isJsonObject()) return false;
        JsonObject object = value.getAsJsonObject();
        if (!object.keySet().equals(keys.keySet())) return false;
        for (Map.Entry<String, Kind> key : keys.entrySet()) {
            if (!key.getValue().holds(object.get(key.getKey()))) return false;
        }
        return true;
    }

    /** Whether the integer under {@code key}, already checked to be one, equals {@code expected}. */
    private static boolean is(JsonObject object, String key, long expected) {
        return object.get(key).getAsBigInteger().equals(BigInteger.valueOf(expected));
    }

    private enum Kind {
        STRING, INTEGER, NUMBER, BOOLEAN, OBJECT;

        boolean holds(JsonElement value) {
            if (this == OBJECT) return value.isJsonObject();
            if (!value.isJsonPrimitive()) return false;
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            return switch (this) {
                case STRING -> primitive.isString();
                case BOOLEAN -> primitive.isBoolean();
                case NUMBER -> primitive.isNumber();
                case INTEGER -> primitive.isNumber() && INTEGER_TEXT.matcher(primitive.getAsString()).matches();
                case OBJECT -> false;
            };
        }
    }
}

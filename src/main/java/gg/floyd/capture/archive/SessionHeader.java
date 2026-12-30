package gg.floyd.capture.archive;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

/** Builds the HEADER JSON. The session ID is random per recording and unrelated to any account. */
public final class SessionHeader {
    private SessionHeader() {}

    public static String json(String recorderVersion, UUID sessionId, Instant started, long startNanos,
                              String osName, String osArch, ClientSettings settings, int worldRadius, int ringCapacity) {
        return new Json()
            .put("format", "skycap")
            .put("schemaVersion", CaptureFormat.SCHEMA_VERSION)
            .put("minecraftVersion", CaptureFormat.MINECRAFT_VERSION)
            .put("recorderVersion", recorderVersion)
            .put("sessionId", sessionId.toString())
            .put("startedUtc", started.truncatedTo(ChronoUnit.SECONDS).toString())
            .put("startNanos", startNanos)
            .put("os", osFamily(osName))
            .put("osArch", archFamily(osArch))
            .put("worldRadiusChunks", worldRadius)
            .put("ringCapacity", ringCapacity)
            .put("settings", settings.toJson())
            .put("enums", enums())
            .toString();
    }

    /** The header's {@code enums}: every schema-1 enum table, which readers require exactly. */
    static Json enums() {
        return new Json()
            .put("screens", CaptureFormat.SCREENS)
            .put("hitTypes", CaptureFormat.HIT_TYPES)
            .put("tools", CaptureFormat.TOOLS)
            .put("eventKinds", CaptureFormat.EVENT_KINDS)
            .put("teleportKinds", CaptureFormat.TELEPORT_KINDS)
            .put("velocitySources", CaptureFormat.VELOCITY_SOURCES)
            .put("breakPhases", CaptureFormat.BREAK_PHASES)
            .put("serverKinds", CaptureFormat.SERVER_KINDS)
            .put("frameFlags", CaptureFormat.FRAME_FLAGS)
            .put("tickFlags", CaptureFormat.TICK_FLAGS)
            .put("keyBits", CaptureFormat.KEY_BITS)
            .put("inputBits", CaptureFormat.INPUT_BITS)
            .put("attributes", CaptureFormat.ATTRIBUTES)
            .put("effects", CaptureFormat.EFFECTS)
            .put("enchantments", CaptureFormat.ENCHANTMENTS)
            .put("stateFlags", CaptureFormat.STATE_FLAGS)
            .put("fluids", CaptureFormat.FLUIDS);
    }

    /** OS family only, never a machine or user name. */
    static String osFamily(String osName) {
        String name = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (name.startsWith("windows")) return "windows";
        if (name.startsWith("mac") || name.startsWith("darwin")) return "macos";
        if (name.startsWith("linux")) return "linux";
        return "other";
    }

    static String archFamily(String osArch) {
        String arch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        return switch (arch) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> "other";
        };
    }
}

package gg.floyd.capture.archive;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Strict allow-list scrubbing for every string that can reach an archive. Spelling is never enough: dimensions,
 * item IDs and SkyBlock item IDs must be members of the public lists in {@code floyd_capture_allowed_ids.txt}, the
 * schema-1 allow-list every reader validates against, and anything else is replaced by a fixed sentinel before it is
 * enqueued.
 */
public final class Privacy {
    /** A block-state name: {@code namespace:block} with an optional {@code [name=value,...]} suffix. */
    private static final Pattern STATE_NAME = Pattern.compile("([a-z0-9_:/-]{1,200})(?:\\[([a-z0-9_=,]{1,600})])?");
    private static final Pattern HOE = Pattern.compile("(^|_)HOE(_|$)");
    private static final Pattern DRILL = Pattern.compile("(^|_)DRILL(_|$)");
    /** Every {@code net.minecraft.world.entity.Pose} constant of 26.2. */
    private static final Set<String> POSES = Set.of("STANDING", "FALL_FLYING", "SLEEPING", "SWIMMING", "SPIN_ATTACK",
        "CROUCHING", "LONG_JUMPING", "DYING", "CROAKING", "USING_TONGUE", "SITTING", "ROARING", "SNIFFING", "EMERGING",
        "DIGGING", "SLIDING", "SHOOTING", "INHALING");

    /** Replacement for an unrepresentable block-state name; keeps the ID resolvable without leaking text. */
    public static final String UNKNOWN_STATE = "skycap:unknown";
    public static final String UNKNOWN_DIMENSION = "unknown:dimension";
    /** Registry item ID that is not a public vanilla item. */
    public static final String UNKNOWN_ITEM_ID = "skycap:unknown_item";
    /** SkyBlock item-type ID that is not in the public item list. */
    public static final String UNKNOWN_SKYBLOCK_ID = "UNKNOWN_ITEM";
    public static final String UNKNOWN_ENTITY = "skycap:unknown_entity";

    private static final class Lists {
        static final Set<String> DIMENSIONS = new HashSet<>();
        static final Set<String> ITEMS = new HashSet<>();
        static final Set<String> SKYBLOCK = new HashSet<>();
        static final Set<String> ENTITIES = new HashSet<>();
        static final Set<String> BLOCKS = new HashSet<>();
        /** Block-state property name to its possible values, over every vanilla block. */
        static final Map<String, Set<String>> PROPERTIES = new HashMap<>();

        static {
            try (InputStream in = Privacy.class.getResourceAsStream("/floyd_capture_allowed_ids.txt")) {
                if (in == null) throw new IllegalStateException("floyd_capture_allowed_ids.txt is missing from the jar");
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    if (line.isEmpty() || line.charAt(0) == '#') continue;
                    String value = line.substring(2);
                    switch (line.charAt(0)) {
                        case 'E' -> ENTITIES.add(value);
                        case 'B' -> BLOCKS.add(value);
                        case 'P' -> {
                            int space = value.indexOf(' ');
                            PROPERTIES.put(value.substring(0, space), Set.of(value.substring(space + 1).split(",")));
                        }
                        case 'D' -> DIMENSIONS.add(value);
                        case 'I' -> ITEMS.add(value);
                        case 'S' -> SKYBLOCK.add(value);
                        default -> throw new IllegalStateException("bad allow-list line: " + line);
                    }
                }
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            if (DIMENSIONS.isEmpty() || ITEMS.isEmpty() || SKYBLOCK.isEmpty() || ENTITIES.isEmpty() || BLOCKS.isEmpty() || PROPERTIES.isEmpty()) throw new IllegalStateException("empty allow-list");
        }
    }

    private Privacy() {}

    /** Loads the allow-lists now, off the client thread when recording is set up, so the client tick never reads the file. */
    public static void preload() {
        if (Lists.ITEMS.isEmpty()) throw new IllegalStateException("allow-list failed to load");
    }

    /** A public vanilla dimension ID, else {@link #UNKNOWN_DIMENSION}. */
    public static String dimension(String value) {
        return value != null && Lists.DIMENSIONS.contains(value) ? value : UNKNOWN_DIMENSION;
    }

    /** A public vanilla item ID such as {@code minecraft:diamond_pickaxe}, else {@link #UNKNOWN_ITEM_ID}. */
    public static String itemId(String value) {
        return value != null && Lists.ITEMS.contains(value) ? value : UNKNOWN_ITEM_ID;
    }

    /**
     * A public SkyBlock item-type constant such as {@code ASPECT_OF_THE_VOID}. Null means the item has none; a value
     * that is not on the public list, such as a name, UUID or custom ID, becomes {@link #UNKNOWN_SKYBLOCK_ID}.
     */
    public static String skyblockId(String value) {
        if (value == null) return null;
        return Lists.SKYBLOCK.contains(value) ? value : UNKNOWN_SKYBLOCK_ID;
    }

    /** A vanilla entity-type registry ID, else {@link #UNKNOWN_ENTITY}. */
    public static String entityType(String value) {
        return value != null && Lists.ENTITIES.contains(value) ? value : UNKNOWN_ENTITY;
    }

    /** A player pose name, or null. */
    public static String enumName(String value) {
        return value != null && POSES.contains(value) ? value : null;
    }

    /** A vanilla block ID whose every {@code [property=value]} pair is a real vanilla property, else {@link #UNKNOWN_STATE}. */
    public static String blockStateName(String value) {
        if (value == null) return UNKNOWN_STATE;
        var match = STATE_NAME.matcher(value);
        if (!match.matches() || !Lists.BLOCKS.contains(match.group(1))) return UNKNOWN_STATE;
        String properties = match.group(2);
        if (properties == null) return value;
        for (String pair : properties.split(",", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0 || pair.indexOf('=', equals + 1) >= 0) return UNKNOWN_STATE;
            Set<String> values = Lists.PROPERTIES.get(pair.substring(0, equals));
            if (values == null || !values.contains(pair.substring(equals + 1))) return UNKNOWN_STATE;
        }
        return value;
    }

    /** Where an archived string is used; each field has its own allow-list. */
    public enum Field { DIMENSION, ITEM, SKYBLOCK, POSE, ENTITY }

    /** The archive writer's last line of defence: true only for values the scrubbers above produce for {@code field}. */
    static boolean archivable(Field field, String value) {
        return switch (field) {
            case DIMENSION -> Lists.DIMENSIONS.contains(value) || value.equals(UNKNOWN_DIMENSION);
            case ITEM -> Lists.ITEMS.contains(value) || value.equals(UNKNOWN_ITEM_ID);
            case SKYBLOCK -> Lists.SKYBLOCK.contains(value) || value.equals(UNKNOWN_SKYBLOCK_ID);
            case POSE -> POSES.contains(value);
            case ENTITY -> value.equals(UNKNOWN_ENTITY) || Lists.ENTITIES.contains(value);
        };
    }

    /** Classifies a held item using only its registry ID and SkyBlock item-type ID. */
    public static int toolTag(String itemId, String skyblockId) {
        if (itemId == null || itemId.equals("minecraft:air")) return CaptureFormat.TOOL_NONE;
        if (skyblockId != null) {
            if (skyblockId.startsWith("ASPECT_OF_THE_VOID")) return CaptureFormat.TOOL_AOTV;
            if (skyblockId.startsWith("ASPECT_OF_THE_END")) return CaptureFormat.TOOL_AOTE;
            if (skyblockId.contains("GRAPPLING_HOOK")) return CaptureFormat.TOOL_GRAPPLE;
            if (DRILL.matcher(skyblockId).find()) return CaptureFormat.TOOL_DRILL;
            if (HOE.matcher(skyblockId).find()) return CaptureFormat.TOOL_HOE;
        }
        String path = itemId.substring(itemId.indexOf(':') + 1);
        if (path.endsWith("_pickaxe")) return CaptureFormat.TOOL_PICKAXE;
        if (path.endsWith("_hoe")) return CaptureFormat.TOOL_HOE;
        if (path.equals("fishing_rod")) return CaptureFormat.TOOL_ROD;
        if (path.endsWith("_axe")) return CaptureFormat.TOOL_AXE;
        if (path.endsWith("_shovel")) return CaptureFormat.TOOL_SHOVEL;
        if (path.endsWith("_sword")) return CaptureFormat.TOOL_SWORD;
        if (path.equals("bow") || path.equals("crossbow")) return CaptureFormat.TOOL_BOW;
        return CaptureFormat.TOOL_OTHER;
    }

    /** Reduces raw item identity to the archived form; every ID that is not on the public lists becomes a sentinel. */
    public static Rec.Held held(String rawItemId, String rawSkyblockId, boolean ethermerge) {
        String itemId = itemId(rawItemId);
        if (itemId.equals("minecraft:air")) return Rec.Held.EMPTY;
        String skyblockId = skyblockId(rawSkyblockId);
        return new Rec.Held(itemId, skyblockId, toolTag(itemId, skyblockId), ethermerge ? CaptureFormat.TOOL_FLAG_ETHERWARP : 0);
    }
}

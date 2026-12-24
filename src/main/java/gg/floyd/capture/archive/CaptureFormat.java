package gg.floyd.capture.archive;

import java.util.List;

/**
 * Wire constants for the {@code .skycap.gz} capture schema 1. The archive is one GZIP member whose payload is
 * {@link #MAGIC} followed by frames of {@code u8 type, u32 length, payload}; every number is big-endian.
 * Schema-1 readers check every constant here, the header keys and the close reasons exactly.
 */
public final class CaptureFormat {
    public static final int SCHEMA_VERSION = 1;
    /**
     * The registry baseline of schema 1: the allow-list and enum tables describe Minecraft 26.2, and schema-1 readers
     * require this exact value. Every supported game version writes the same wire format; block states are
     * self-described by STATE_DEF frames. The actual running game version is part of recorderVersion in the header.
     */
    public static final String MINECRAFT_VERSION = "26.2";
    public static final byte[] MAGIC = {'S', 'K', 'Y', 'C', 'A', 'P', 0, 1};

    public static final int HEADER = 1;
    public static final int SETTINGS = 2;
    public static final int WORLD = 3;
    public static final int FRAME = 10;
    public static final int TICK = 11;
    public static final int EVENT = 12;
    public static final int COLUMN = 20;
    public static final int SECTION_BLOB = 21;
    public static final int SECTION_PLACE = 22;
    public static final int BLOCK_DELTA = 23;
    public static final int STATE_DEF = 24;
    public static final int STRING_DEF = 25;
    public static final int STATS = 30;
    public static final int FOOTER = 255;

    // Screen category: never a title or class name.
    public static final int SCREEN_NONE = 0;
    public static final int SCREEN_INVENTORY = 1;
    public static final int SCREEN_CONTAINER = 2;
    public static final int SCREEN_CHAT = 3;
    public static final int SCREEN_PAUSE = 4;
    public static final int SCREEN_OTHER = 5;
    public static final List<String> SCREENS = List.of("NONE", "INVENTORY", "CONTAINER", "CHAT", "PAUSE", "OTHER");

    public static final int HIT_NONE = 0;
    public static final int HIT_BLOCK = 1;
    public static final int HIT_ENTITY = 2;
    public static final List<String> HIT_TYPES = List.of("NONE", "BLOCK", "ENTITY");

    public static final int TOOL_NONE = 0;
    public static final int TOOL_OTHER = 1;
    public static final int TOOL_AOTV = 2;
    public static final int TOOL_AOTE = 3;
    public static final int TOOL_GRAPPLE = 4;
    public static final int TOOL_PICKAXE = 5;
    public static final int TOOL_DRILL = 6;
    public static final int TOOL_HOE = 7;
    public static final int TOOL_ROD = 8;
    public static final int TOOL_AXE = 9;
    public static final int TOOL_SHOVEL = 10;
    public static final int TOOL_SWORD = 11;
    public static final int TOOL_BOW = 12;
    public static final List<String> TOOLS = List.of("NONE", "OTHER", "AOTV", "AOTE", "GRAPPLE", "PICKAXE", "DRILL",
        "HOE", "ROD", "AXE", "SHOVEL", "SWORD", "BOW");
    /** Tool flag bit: the held item carries the Etherwarp merge key. */
    public static final int TOOL_FLAG_ETHERWARP = 1;

    public static final int EVENT_TELEPORT = 1;
    public static final int EVENT_VELOCITY = 2;
    public static final int EVENT_MODIFIERS = 3;
    public static final int EVENT_BLOCK_BREAK = 4;
    public static final int EVENT_ATTACK = 5;
    public static final int EVENT_USE = 6;
    public static final int EVENT_BOOKMARK = 7;
    public static final List<String> EVENT_KINDS = List.of("", "TELEPORT", "VELOCITY", "MODIFIERS", "BLOCK_BREAK",
        "ATTACK", "USE", "BOOKMARK");

    public static final int TELEPORT_SERVER = 0;
    public static final int TELEPORT_ETHERWARP = 1;
    public static final int TELEPORT_INSTANT_TRANSMISSION = 2;
    public static final int TELEPORT_LAGBACK = 3;
    public static final int TELEPORT_JOIN = 4;
    public static final List<String> TELEPORT_KINDS = List.of("SERVER", "ETHERWARP", "INSTANT_TRANSMISSION", "LAGBACK", "JOIN");

    public static final int VELOCITY_ENTITY_MOTION = 0;
    public static final int VELOCITY_EXPLOSION = 1;
    public static final List<String> VELOCITY_SOURCES = List.of("ENTITY_MOTION", "EXPLOSION");

    public static final int BREAK_START = 0;
    public static final int BREAK_ABORT = 1;
    public static final int BREAK_DONE = 2;
    public static final List<String> BREAK_PHASES = List.of("START", "ABORT", "DONE");

    public static final int SERVER_NONE = 0;
    public static final int SERVER_SINGLEPLAYER = 1;
    public static final int SERVER_MULTIPLAYER = 2;
    public static final List<String> SERVER_KINDS = List.of("NONE", "SINGLEPLAYER", "MULTIPLAYER");

    public static final List<String> FRAME_FLAGS = List.of("TURNED", "FOCUSED", "PAUSED", "MOUSE_GRABBED", "ANGLE_REANCHORED");
    public static final int FRAME_TURNED = 1;
    public static final int FRAME_FOCUSED = 1 << 1;
    public static final int FRAME_PAUSED = 1 << 2;
    public static final int FRAME_MOUSE_GRABBED = 1 << 3;
    public static final int FRAME_ANGLE_REANCHORED = 1 << 4;

    public static final List<String> TICK_FLAGS = List.of("ON_GROUND", "HORIZONTAL_COLLISION", "VERTICAL_COLLISION",
        "MINOR_HORIZONTAL_COLLISION", "SPRINTING", "CROUCHING", "SWIMMING", "IN_WATER", "UNDER_WATER", "IN_LAVA",
        "FALL_FLYING", "FLYING", "SHIFT_DOWN", "USING_ITEM", "PASSENGER", "AUTO_SPIN_ATTACK", "IN_POWDER_SNOW",
        "DESTROYING", "VERTICAL_COLLISION_BELOW", "MAY_FLY");
    public static final int TICK_SWIMMING = 1 << 6;
    public static final int TICK_DESTROYING = 1 << 17;

    /** Held key-binding bits, read with {@code isDown()} so the player's input is never consumed. */
    public static final List<String> KEY_BITS = List.of("FORWARD", "BACK", "LEFT", "RIGHT", "JUMP", "SNEAK", "SPRINT",
        "ATTACK", "USE", "PICK_ITEM", "DROP", "SWAP_OFFHAND");
    /** Processed movement input after toggles and screens, which can differ from held bindings. */
    public static final List<String> INPUT_BITS = List.of("FORWARD", "BACK", "LEFT", "RIGHT", "JUMP", "SNEAK", "SPRINT");

    public static final List<String> ATTRIBUTES = List.of("movement_speed", "jump_strength", "step_height", "gravity",
        "sneaking_speed", "water_movement_efficiency", "movement_efficiency");
    public static final List<String> EFFECTS = List.of("speed", "slowness", "jump_boost", "dolphins_grace", "levitation",
        "slow_falling");
    public static final List<String> ENCHANTMENTS = List.of("depth_strider", "soul_speed", "swift_sneak");

    public static final int STATE_AIR = 1;
    public static final int STATE_HAS_OFFSET = 1 << 1;
    public static final int STATE_COLLISION_UNKNOWN = 1 << 2;
    public static final int STATE_FLUID_SOURCE = 1 << 3;
    public static final List<String> STATE_FLAGS = List.of("AIR", "HAS_OFFSET", "COLLISION_UNKNOWN", "FLUID_SOURCE");
    public static final List<String> FLUIDS = List.of("NONE", "WATER", "LAVA", "OTHER");

    public static final int SECTION_VOLUME = 4096;

    private CaptureFormat() {}
}

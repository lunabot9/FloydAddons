package gg.floyd.capture;

import gg.floyd.capture.archive.ClientSettings;
import gg.floyd.capture.archive.DropOldestRing;
import gg.floyd.capture.archive.Privacy;
import gg.floyd.capture.archive.Queued;
import gg.floyd.capture.archive.Rec;
import gg.floyd.capture.archive.CaptureFormat;
import gg.floyd.capture.archive.WriterThread;
import gg.floyd.mixin.accessors.CaptureGameModeAccessor;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Capture state for one recording, confined to the client thread. Each hook reads game state and offers one
 * immutable record to the ring; the client never waits on disk.
 */
final class CaptureSession {
    private static final long NO_USE = -1;

    private final Path file;
    private final DropOldestRing<Queued> ring;
    /** The WORLD record of the level being recorded; every queued entry carries it. */
    private Rec.World currentWorld;
    private final long startNanos;
    private final WorldTracker world = new WorldTracker();
    private WriterThread writer;
    private long tick;
    private long frame;
    private int bookmarks;
    private ClientLevel level;
    /** Identity of the level the recorded WORLD describes; the game's level object in play. */
    private Object levelKey;
    private final WorldJoin join;
    private final WorldTracker.Out out;
    private final BreakAttempt breakAttempt = new BreakAttempt();
    private ClientSettings settings;
    private Rec.Modifiers modifiers;

    private ItemStack heldStack;
    private Rec.Held held = Rec.Held.EMPTY;
    private ItemStack feetStack;
    private int depthStrider;
    private int soulSpeed;
    private ItemStack legsStack;
    private int swiftSneak;

    // Mouse turn applied before the coming frame.
    private boolean turned;
    private boolean reanchored;
    private double rawDx;
    private double rawDy;
    private double turnDx;
    private double turnDy;
    private long turnNanos;
    // Unwrapped double-precision view angles, re-anchored whenever the game's float angles change outside a turn.
    private boolean anchored;
    private double yawD;
    private double pitchD;
    private float lastYaw;
    private float lastPitch;

    private boolean teleportPending;
    private double fromX;
    private double fromY;
    private double fromZ;
    private float fromYaw;
    private float fromPitch;

    private long lastUseNanos;
    private Rec.Held lastUseHeld = Rec.Held.EMPTY;
    private boolean lastUseSneaking;

    CaptureSession(Path file, long startNanos, ClientSettings settings, boolean levelLoaded) {
        this.file = file;
        this.ring = new DropOldestRing<>(GameplayCapture.RING_CAPACITY, queued -> world.lost(queued.rec()));
        this.startNanos = startNanos;
        this.settings = settings;
        this.join = new WorldJoin(levelLoaded);
        this.out = new WorldTracker.Out() {
            @Override
            public long tick() {
                return CaptureSession.this.tick;
            }

            @Override
            public void offer(Rec rec) {
                CaptureSession.this.offer(rec);
            }
        };
    }

    DropOldestRing<Queued> ring() {
        return ring;
    }

    void attach(WriterThread value) {
        writer = value;
    }

    WriterThread writer() {
        return writer;
    }

    Path file() {
        return file;
    }

    long startNanos() {
        return startNanos;
    }

    long tick() {
        return tick;
    }

    void offer(Rec rec) {
        ring.offer(new Queued(currentWorld, rec));
    }

    void tick(Minecraft client) {
        syncWorld(client);
        LocalPlayer player = client.player;
        if (player == null || level == null) return;
        long now = System.nanoTime();
        world.tick(out, level, player.getBlockX() >> 4, player.getBlockZ() >> 4);
        Rec.Modifiers current = modifiers(player);
        if (!current.equals(modifiers)) {
            modifiers = current;
            offer(new Rec.ModifiersChanged(tick, now, current));
        }
        Vec3 velocity = player.getDeltaMovement();
        Abilities abilities = player.getAbilities();
        MultiPlayerGameMode gameMode = client.gameMode;
        boolean destroying = gameMode != null && gameMode.isDestroying();
        float progress = 0;
        int destroyX = 0, destroyY = 0, destroyZ = 0;
        if (destroying) {
            CaptureGameModeAccessor view = (CaptureGameModeAccessor) gameMode;
            progress = view.floydaddons$captureDestroyProgress();
            BlockPos pos = view.floydaddons$captureDestroyBlockPos();
            destroyX = pos.getX();
            destroyY = pos.getY();
            destroyZ = pos.getZ();
        }
        int flags = bit(player.onGround(), 0) | bit(player.horizontalCollision, 1) | bit(player.verticalCollision, 2)
            | bit(player.minorHorizontalCollision, 3) | bit(player.isSprinting(), 4) | bit(player.isCrouching(), 5)
            | bit(player.isSwimming(), 6) | bit(player.isInWater(), 7) | bit(player.isUnderWater(), 8)
            | bit(player.isInLava(), 9) | bit(player.isFallFlying(), 10) | bit(abilities.flying, 11)
            | bit(player.isShiftKeyDown(), 12) | bit(player.isUsingItem(), 13) | bit(player.isPassenger(), 14)
            | bit(player.isAutoSpinAttack(), 15) | bit(player.isInPowderSnow, 16) | bit(destroying, 17)
            | bit(player.verticalCollisionBelow, 18) | bit(abilities.mayfly, 19);
        Vec2 move = player.input.getMoveVector();
        tick++;
        offer(new Rec.Tick(tick, now, level.getLevelData().getGameTime(), player.getX(), player.getY(), player.getZ(),
            velocity.x, velocity.y, velocity.z, player.getYRot(), player.getXRot(), player.getYHeadRot(), flags,
            Privacy.enumName(player.getPose().name()), player.getEyeHeight(), player.getSpeed(), current,
            bindingKeys(client.options), inputBits(player.input.keyPresses), move.x, move.y,
            player.getInventory().getSelectedSlot(), held(player), screen(client), progress, destroyX, destroyY, destroyZ));
        if (tick % 20 == 0) {
            ClientSettings latest = settings(client);
            if (!latest.equals(settings)) {
                settings = latest;
                offer(new Rec.Settings(tick, now, latest));
            }
        }
    }

    void frame(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            clearTurn();
            return;
        }
        syncWorld(client);
        long now = System.nanoTime();
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        if (!turned) reanchorIfMoved(yaw, pitch);
        int flags = (turned ? CaptureFormat.FRAME_TURNED : 0) | (reanchored ? CaptureFormat.FRAME_ANGLE_REANCHORED : 0)
            | (client.isWindowActive() ? CaptureFormat.FRAME_FOCUSED : 0) | (client.isPaused() ? CaptureFormat.FRAME_PAUSED : 0)
            | (client.mouseHandler.isMouseGrabbed() ? CaptureFormat.FRAME_MOUSE_GRABBED : 0);
        float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        frame++;
        offer(new Rec.Frame(frame, now, tick, screen(client), flags, partialTick, rawDx, rawDy, turnDx, turnDy, turnNanos,
            yaw, pitch, yawD, pitchD, hit(client, player, partialTick)));
        clearTurn();
    }

    void mouseTurn(double dx, double dy) {
        turned = true;
        rawDx = dx;
        rawDy = dy;
        turnNanos = System.nanoTime();
    }

    void playerTurn(Entity player, double xo, double yo) {
        reanchorIfMoved(player.getYRot(), player.getXRot());
        // Entity.turn applies (float) delta * 0.15F; keep the exact double increment alongside the float result.
        yawD += xo * 0.15;
        pitchD = Math.clamp(pitchD + yo * 0.15, -90.0, 90.0);
        turnDx += xo;
        turnDy += yo;
    }

    void playerTurned(Entity player) {
        lastYaw = player.getYRot();
        lastPitch = player.getXRot();
    }

    void teleportBefore(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        syncWorld(client);
        teleportPending = true;
        fromX = player.getX();
        fromY = player.getY();
        fromZ = player.getZ();
        fromYaw = player.getYRot();
        fromPitch = player.getXRot();
    }

    void teleportAfter(Minecraft client, ClientboundPlayerPositionPacket packet) {
        LocalPlayer player = client.player;
        if (!teleportPending || player == null) return;
        teleportPending = false;
        syncWorld(client);
        long now = System.nanoTime();
        double dx = player.getX() - fromX, dy = player.getY() - fromY, dz = player.getZ() - fromZ;
        long sinceUse = lastUseNanos == 0 ? NO_USE : (now - lastUseNanos) / 1_000_000L;
        int useTool = lastUseHeld.toolTag();
        int kind = TeleportKinds.classify(join.consume(), sinceUse, useTool, lastUseSneaking, lastUseHeld.toolFlags(),
            Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (TeleportKinds.consumesUse(kind)) lastUseNanos = 0;
        int relative = 0;
        for (Relative flag : packet.relatives()) relative |= 1 << flag.ordinal();
        Vec3 velocity = player.getDeltaMovement();
        offer(new Rec.Teleport(tick, now, kind, packet.id(), relative, fromX, fromY, fromZ, fromYaw, fromPitch,
            player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), velocity.x, velocity.y,
            velocity.z, (int) Math.min(Integer.MAX_VALUE, sinceUse), useTool, lastUseSneaking));
    }

    void entityMotion(Minecraft client, ClientboundSetEntityMotionPacket packet) {
        LocalPlayer player = client.player;
        if (player == null || packet.id() != player.getId()) return;
        Vec3 impulse = packet.movement();
        Vec3 velocity = player.getDeltaMovement();
        velocityIn(client.level, () -> levelInfo(client), CaptureFormat.VELOCITY_ENTITY_MOTION, impulse, velocity);
    }

    /** Captures a velocity event; the level is synced first so the event is archived under its own world. */
    void velocityIn(Object levelNow, Supplier<LevelInfo> info, int source, Vec3 impulse, Vec3 velocity) {
        syncLevel(levelNow, info);
        offer(new Rec.Velocity(tick, System.nanoTime(), source, impulse.x, impulse.y, impulse.z,
            velocity.x, velocity.y, velocity.z));
    }

    void explosion(Minecraft client, ClientboundExplodePacket packet) {
        LocalPlayer player = client.player;
        Optional<Vec3> knockback = packet.playerKnockback();
        if (player == null || knockback.isEmpty()) return;
        Vec3 impulse = knockback.get();
        Vec3 velocity = player.getDeltaMovement();
        velocityIn(client.level, () -> levelInfo(client), CaptureFormat.VELOCITY_EXPLOSION, impulse, velocity);
    }

    void blockChanged(Level changed, BlockPos pos, BlockState previous, BlockState state) {
        if (changed != level || !world.isTracked(pos.getX() >> 4, pos.getZ() >> 4)) return;
        offer(new Rec.BlockDelta(tick, System.nanoTime(), pos.getX(), pos.getY(), pos.getZ(), Block.getId(previous),
            Block.getId(state)));
    }

    void chunkLoaded(ClientChunkCache cache, int cx, int cz) {
        if (level != null && level.getChunkSource() == cache) world.reloaded(out, cx, cz);
    }

    void chunkDropped(ClientChunkCache cache, int cx, int cz) {
        if (level != null && level.getChunkSource() == cache) world.dropped(out, cx, cz);
    }

    void attack(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        syncWorld(client);
        Rec.Held current = held(player);
        offer(new Rec.Attack(tick, System.nanoTime(), hitType(client.hitResult), current.toolTag(), current.itemId()));
    }

    void use(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) return;
        syncWorld(client);
        long now = System.nanoTime();
        Rec.Held current = held(player);
        boolean sneaking = player.isShiftKeyDown();
        lastUseNanos = now;
        lastUseHeld = current;
        lastUseSneaking = sneaking;
        offer(new Rec.Use(tick, now, hitType(client.hitResult), current.toolTag(), current.itemId(), sneaking));
    }

    void breakStart(Minecraft client, BlockPos pos, Direction face) {
        if (client.level == null) return;
        syncWorld(client);
        offer(new Rec.BlockBreak(tick, System.nanoTime(), CaptureFormat.BREAK_START, pos.getX(), pos.getY(), pos.getZ(),
            face.get3DDataValue(), Block.getId(client.level.getBlockState(pos)), 0));
    }

    void breakAbort(Minecraft client, MultiPlayerGameMode gameMode) {
        if (client.level == null) return;
        syncWorld(client);
        CaptureGameModeAccessor view = (CaptureGameModeAccessor) gameMode;
        BlockPos pos = view.floydaddons$captureDestroyBlockPos();
        offer(new Rec.BlockBreak(tick, System.nanoTime(), CaptureFormat.BREAK_ABORT, pos.getX(), pos.getY(), pos.getZ(), 255,
            Block.getId(client.level.getBlockState(pos)), view.floydaddons$captureDestroyProgress()));
    }

    /** Entry of {@code destroyBlock}: remember the block and progress; whether it breaks is only known on return. */
    void breakDoneBegin(Minecraft client, MultiPlayerGameMode gameMode, BlockPos pos) {
        if (client.level == null) return;
        syncWorld(client);
        float progress = ((CaptureGameModeAccessor) gameMode).floydaddons$captureDestroyProgress();
        breakAttempt.begin(pos.getX(), pos.getY(), pos.getZ(), Block.getId(client.level.getBlockState(pos)), progress);
    }

    /** Return of {@code destroyBlock}: DONE is recorded only when vanilla reports the block was destroyed. */
    void breakDoneEnd(boolean destroyed) {
        Rec.BlockBreak done = breakAttempt.finish(destroyed, tick, System.nanoTime());
        if (done != null) offer(done);
    }

    int bookmark(Minecraft client) {
        LocalPlayer player = client.player;
        return bookmarkIn(client.level, () -> levelInfo(client), player == null ? Double.NaN : player.getX(),
            player == null ? Double.NaN : player.getY(), player == null ? Double.NaN : player.getZ());
    }

    /** Drops a bookmark; the level is synced first, so a bookmark before the first tick still follows its WORLD. */
    int bookmarkIn(Object levelNow, Supplier<LevelInfo> info, double x, double y, double z) {
        syncLevel(levelNow, info);
        bookmarks++;
        offer(new Rec.Bookmark(tick, System.nanoTime(), bookmarks, x, y, z));
        return bookmarks;
    }

    static ClientSettings settings(Minecraft client) {
        Options options = client.options;
        //? if >=26.3 {
        /*// The SDL backend has no Raw Input option: its relative mouse mode always reports unaccelerated motion.
        boolean rawMouseInput = true;
        *///?} else {
        boolean rawMouseInput = options.rawMouseInput().get();
        //?}
        return new ClientSettings(options.sensitivity().get(), rawMouseInput, options.smoothCamera,
            options.fov().get(), options.guiScale().get(), options.autoJump().get(), options.renderDistance().get(),
            options.invertMouseX().get(), options.invertMouseY().get(), options.toggleCrouch().get(),
            options.toggleSprint().get(), options.fovEffectScale().get(), options.framerateLimit().get(),
            options.enableVsync().get(), client.getWindow().getScreenWidth(), client.getWindow().getScreenHeight());
    }

    /** The facts a WORLD record needs, read from the game only when the level actually changed. */
    record LevelInfo(String dimension, int serverKind, int minSectionY, int sectionCount) {}

    private static LevelInfo levelInfo(Minecraft client) {
        ClientLevel current = client.level;
        int serverKind = client.hasSingleplayerServer() ? CaptureFormat.SERVER_SINGLEPLAYER
            : client.getConnection() != null ? CaptureFormat.SERVER_MULTIPLAYER : CaptureFormat.SERVER_NONE;
        return new LevelInfo(current.dimension().identifier().toString(), serverKind, current.getMinSectionY(),
            current.getSectionsCount());
    }

    private void syncWorld(Minecraft client) {
        ClientLevel current = client.level;
        if (current == level) return;
        level = current;
        syncLevel(current, () -> levelInfo(client));
    }

    /**
     * Adopts {@code levelNow}. A new level gets a fresh WORLD instance that every later entry carries, so an event
     * captured before the next tick or frame is still archived under the world it happened in.
     */
    void syncLevel(Object levelNow, Supplier<LevelInfo> info) {
        if (levelNow == levelKey) return;
        levelKey = levelNow;
        anchored = false;
        teleportPending = false;
        world.reset();
        if (levelNow == null) {
            currentWorld = null;
            return;
        }
        join.levelObserved();
        LevelInfo facts = info.get();
        Rec.World record = new Rec.World(tick, System.nanoTime(), Privacy.dimension(facts.dimension()),
            facts.serverKind(), facts.minSectionY(), facts.sectionCount());
        currentWorld = record;
        offer(record);
    }

    private void reanchorIfMoved(float yaw, float pitch) {
        if (anchored && yaw == lastYaw && pitch == lastPitch) return;
        anchored = true;
        reanchored = true;
        yawD = yaw;
        pitchD = pitch;
        lastYaw = yaw;
        lastPitch = pitch;
    }

    private void clearTurn() {
        turned = false;
        reanchored = false;
        rawDx = 0;
        rawDy = 0;
        turnDx = 0;
        turnDy = 0;
        turnNanos = 0;
    }

    private Rec.Held held(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (stack == heldStack) return held;
        heldStack = stack;
        if (stack.isEmpty()) {
            held = Rec.Held.EMPTY;
            return held;
        }
        String skyblockId = null;
        boolean ethermerge = false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && !data.isEmpty()) {
            // Only the item-type key and the Etherwarp merge flag are read; the copy is dropped immediately.
            CompoundTag tag = data.copyTag();
            skyblockId = tag.getString("id").orElse(null);
            ethermerge = tag.contains("ethermerge");
        }
        held = Privacy.held(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), skyblockId, ethermerge);
        return held;
    }

    private Rec.Modifiers modifiers(LocalPlayer player) {
        ItemStack feet = player.getItemBySlot(EquipmentSlot.FEET);
        if (feet != feetStack) {
            feetStack = feet;
            depthStrider = enchantment(feet, Enchantments.DEPTH_STRIDER);
            soulSpeed = enchantment(feet, Enchantments.SOUL_SPEED);
        }
        ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS);
        if (legs != legsStack) {
            legsStack = legs;
            swiftSneak = enchantment(legs, Enchantments.SWIFT_SNEAK);
        }
        Abilities abilities = player.getAbilities();
        return new Rec.Modifiers(abilities.getWalkingSpeed(), abilities.getFlyingSpeed(),
            attribute(player, Attributes.MOVEMENT_SPEED), attribute(player, Attributes.JUMP_STRENGTH),
            attribute(player, Attributes.STEP_HEIGHT), attribute(player, Attributes.GRAVITY),
            attribute(player, Attributes.SNEAKING_SPEED), attribute(player, Attributes.WATER_MOVEMENT_EFFICIENCY),
            attribute(player, Attributes.MOVEMENT_EFFICIENCY), amplifier(player, MobEffects.SPEED),
            amplifier(player, MobEffects.SLOWNESS), amplifier(player, MobEffects.JUMP_BOOST),
            amplifier(player, MobEffects.DOLPHINS_GRACE), amplifier(player, MobEffects.LEVITATION),
            amplifier(player, MobEffects.SLOW_FALLING), depthStrider, soulSpeed, swiftSneak);
    }

    private static double attribute(LocalPlayer player, Holder<Attribute> attribute) {
        AttributeInstance instance = player.getAttribute(attribute);
        return instance == null ? Double.NaN : instance.getValue();
    }

    private static int amplifier(LocalPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance instance = player.getEffect(effect);
        return instance == null ? -1 : instance.getAmplifier();
    }

    private static int enchantment(ItemStack stack, ResourceKey<Enchantment> key) {
        ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
        if (enchantments == null || enchantments.isEmpty()) return 0;
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(key)) return enchantments.getLevel(holder);
        }
        return 0;
    }

    private static Rec.Hit hit(Minecraft client, LocalPlayer player, float partialTick) {
        HitResult result = client.hitResult;
        if (result == null || result.getType() == HitResult.Type.MISS) return Rec.Hit.NONE;
        Vec3 location = result.getLocation();
        double distance = player.getEyePosition(partialTick).distanceTo(location);
        if (result instanceof BlockHitResult block) {
            BlockPos pos = block.getBlockPos();
            return new Rec.Hit(CaptureFormat.HIT_BLOCK, pos.getX(), pos.getY(), pos.getZ(), block.getDirection().get3DDataValue(),
                Block.getId(client.level.getBlockState(pos)), null, location.x, location.y, location.z, distance);
        }
        if (result instanceof EntityHitResult entity) {
            String type = Privacy.entityType(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getEntity().getType()).toString());
            return new Rec.Hit(CaptureFormat.HIT_ENTITY, 0, 0, 0, 0, 0, type,
                location.x, location.y, location.z, distance);
        }
        return Rec.Hit.NONE;
    }

    private static int hitType(HitResult result) {
        if (result == null) return CaptureFormat.HIT_NONE;
        return switch (result.getType()) {
            case BLOCK -> CaptureFormat.HIT_BLOCK;
            case ENTITY -> CaptureFormat.HIT_ENTITY;
            case MISS -> CaptureFormat.HIT_NONE;
        };
    }

    /** Category only; screen titles can contain player or container names and are never read. */
    private static int screen(Minecraft client) {
        Screen screen = client.screen;
        if (screen == null) return CaptureFormat.SCREEN_NONE;
        if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) return CaptureFormat.SCREEN_INVENTORY;
        if (screen instanceof AbstractContainerScreen<?>) return CaptureFormat.SCREEN_CONTAINER;
        if (screen instanceof ChatScreen) return CaptureFormat.SCREEN_CHAT;
        if (screen instanceof PauseScreen) return CaptureFormat.SCREEN_PAUSE;
        return CaptureFormat.SCREEN_OTHER;
    }

    /** Held binding state via isDown(); never consumeClick(), which would eat the player's input. */
    private static int bindingKeys(Options options) {
        return bit(options.keyUp.isDown(), 0) | bit(options.keyDown.isDown(), 1) | bit(options.keyLeft.isDown(), 2)
            | bit(options.keyRight.isDown(), 3) | bit(options.keyJump.isDown(), 4) | bit(options.keyShift.isDown(), 5)
            | bit(options.keySprint.isDown(), 6) | bit(options.keyAttack.isDown(), 7) | bit(options.keyUse.isDown(), 8)
            | bit(options.keyPickItem.isDown(), 9) | bit(options.keyDrop.isDown(), 10)
            | bit(options.keySwapOffhand.isDown(), 11);
    }

    private static int inputBits(Input input) {
        return bit(input.forward(), 0) | bit(input.backward(), 1) | bit(input.left(), 2) | bit(input.right(), 3)
            | bit(input.jump(), 4) | bit(input.shift(), 5) | bit(input.sprint(), 6);
    }

    private static int bit(boolean value, int index) {
        return value ? 1 << index : 0;
    }
}

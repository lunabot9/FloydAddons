package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gameplay Capture learns when the server (re)sends or unloads a chunk column, so tracked columns stay exact. */
@Mixin(ClientChunkCache.class)
public abstract class CaptureChunkCacheMixin {
    /**
     * Every return site is observed; the out-of-range one returns null and is ignored. The column comes from the
     * returned chunk, because the packet-data parameters differ between Minecraft versions.
     */
    @Inject(method = "replaceWithPacketData", at = @At("RETURN"), require = 1)
    private void floydaddons$captureLoaded(CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk chunk = cir.getReturnValue();
        if (chunk == null) return;
        ChunkPos pos = chunk.getPos();
        GameplayCapture.chunkLoaded((ClientChunkCache) (Object) this, pos.x(), pos.z());
    }

    @Inject(method = "drop(Lnet/minecraft/world/level/ChunkPos;)V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureDropped(ChunkPos pos, CallbackInfo ci) {
        GameplayCapture.chunkDropped((ClientChunkCache) (Object) this, pos.x(), pos.z());
    }
}

package gg.floyd.mixin.mixins;

import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import gg.floyd.utils.render.WorldToScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the live world-render matrices so screen-space overlays (e.g. Player ESP overhead
 * icons/health) can project world positions exactly where the GPU renders them. In 26.1.x the
 * world pass receives the camera rotation matrix directly while the bobbed projection has to be
 * reconstructed from CameraRenderState plus the bob transform captured in GameRendererMixin.
 * require=0 so a future mapping change degrades gracefully instead of crashing.
 */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    //? if >=26.2 {
    /*@ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShaderManager;getPostChain(Lnet/minecraft/resources/Identifier;Ljava/util/Set;)Lnet/minecraft/client/renderer/PostChain;"), index = 0)
    *///?} else {
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShaderManager;getPostChain(Lnet/minecraft/resources/Identifier;Ljava/util/Set;)Lnet/minecraft/client/renderer/PostChain;"), index = 0)
    //?}
    private net.minecraft.resources.Identifier floydaddons$cleanPlayerOutline(net.minecraft.resources.Identifier id) {
        if (id.equals(net.minecraft.resources.Identifier.withDefaultNamespace("entity_outline"))
            && (gg.floyd.features.impl.render.FloydPlayerEsp.usesOutline() || gg.floyd.features.impl.render.FloydMobEsp.usesOutline())) {
            return net.minecraft.resources.Identifier.fromNamespaceAndPath("floydaddons", gg.floyd.features.impl.render.FloydPlayerEsp.outlineEffect());
        }
        return id;
    }

    //? if >=26.2 {
    /*@Inject(method = "render", at = @At("HEAD"))
    *///?} else {
    @Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
    //?}
    private void floydaddons$captureRenderMatrices(
        GraphicsResourceAllocator allocator,
        //? if <26.3 {
        DeltaTracker deltaTracker,
        //?}
        boolean renderBlockOutline,
        CameraRenderState cameraRenderState,
        //? if <26.3 {
        Matrix4fc viewRotationMatrix,
        //?}
        com.mojang.blaze3d.buffers.GpuBufferSlice fogBuffer,
        Vector4f fogColor,
        boolean renderSky,
        //? if >=26.3 {
        /*boolean renderClouds,
        *///?}
        //? if <26.2 {
        ChunkSectionsToRender chunkSectionsToRender,
        //?}
        CallbackInfo ci
    ) {
        //? if >=26.3 {
        /*WorldToScreen.capture(cameraRenderState, cameraRenderState.viewRotationMatrix);
        *///?} else {
        WorldToScreen.capture(cameraRenderState, viewRotationMatrix);
        //?}
    }
}

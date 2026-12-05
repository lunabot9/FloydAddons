package gg.floyd.mixin.mixins;

import gg.floyd.features.impl.render.FloydXray;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public class XrayLightTextureMixin {
    @Inject(method = "extract", at = @At("RETURN"))
    private void floydaddons$fullBrightGamma(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        if (FloydXray.isActive()) {
            state.brightness = 15.0F;
            state.needsUpdate = true;
        }
        FloydXray.recordLightmapBrightness(state.brightness);
    }
}

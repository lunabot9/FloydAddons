package gg.floyd.mixin.mixins;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import gg.floyd.features.impl.render.FloydPlayerEsp;
import net.minecraft.client.renderer.PostPass;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Map;

/** Updates only Floyd's explicitly named glow uniform; vanilla post effects are untouched. */
@Mixin(PostPass.class)
public class PostPassMixin {
    @Shadow @Final private Map<String, GpuBuffer> customUniforms;
    @Unique private float floydaddons$lastStrength = Float.NaN;

    @Inject(method = "addToFrame", at = @At("HEAD"))
    private void floydaddons$glowStrength(CallbackInfo ci) {
        GpuBuffer buffer = customUniforms.get("GlowControl");
        if (buffer == null) return;
        float strength = FloydPlayerEsp.glowStrength();
        if (strength == floydaddons$lastStrength) return;
        if (Float.isNaN(floydaddons$lastStrength)) {
            GpuBuffer mutable = RenderSystem.getDevice().createBuffer(() -> "Floyd ESP glow strength",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);
            customUniforms.put("GlowControl", mutable);
            buffer.close();
            buffer = mutable;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var data = stack.malloc(16);
            data.putFloat(strength).putFloat(0).putFloat(0).putFloat(0).flip();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), data);
        }
        floydaddons$lastStrength = strength;
    }
}

package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay Capture reads the raw cursor delta that turnPlayer is about to apply; the accumulators are never written. */
@Mixin(MouseHandler.class)
public abstract class CaptureMouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer(D)V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureTurn(double mouseTime, CallbackInfo ci) {
        GameplayCapture.mouseTurn(accumulatedDX, accumulatedDY);
    }
}

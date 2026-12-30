package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gameplay Capture observes completed render frames, client ticks, clicks and close; it never cancels or modifies them. */
@Mixin(Minecraft.class)
public abstract class CaptureMinecraftMixin {
    @Inject(method = "renderFrame(Z)V", at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureFrame(boolean renderLevel, CallbackInfo ci) {
        GameplayCapture.frame((Minecraft) (Object) this);
    }

    @Inject(method = "tick()V", at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureTick(CallbackInfo ci) {
        GameplayCapture.clientTick((Minecraft) (Object) this);
    }

    /** Client close: stop recording and wait for every unfinished archive to write its footer. */
    @Inject(method = "close()V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureClose(CallbackInfo ci) {
        GameplayCapture.shutdown("client_close");
    }

    @Inject(method = "startAttack()Z", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureAttack(CallbackInfoReturnable<Boolean> cir) {
        GameplayCapture.attack((Minecraft) (Object) this);
    }

    @Inject(method = "startUseItem()V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureUse(CallbackInfo ci) {
        GameplayCapture.use((Minecraft) (Object) this);
    }
}

package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay Capture reads the sensitivity-scaled turn and the resulting angles of the local player only. */
@Mixin(Entity.class)
public abstract class CaptureEntityTurnMixin {
    @Inject(method = "turn(DD)V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureTurn(double xo, double yo, CallbackInfo ci) {
        GameplayCapture.entityTurn((Entity) (Object) this, xo, yo);
    }

    @Inject(method = "turn(DD)V", at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureTurned(double xo, double yo, CallbackInfo ci) {
        GameplayCapture.entityTurned((Entity) (Object) this);
    }
}

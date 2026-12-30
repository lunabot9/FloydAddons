package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gameplay Capture observes the player's own block-break lifecycle; the game mode's behaviour is untouched. */
@Mixin(MultiPlayerGameMode.class)
public abstract class CaptureGameModeMixin {
    @Inject(method = "startDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
        at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureBreakStart(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
        GameplayCapture.breakStart(pos, face);
    }

    @Inject(method = "stopDestroyBlock()V", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureBreakAbort(CallbackInfo ci) {
        GameplayCapture.breakAbort((MultiPlayerGameMode) (Object) this);
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureBreakDoneBegin(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        GameplayCapture.breakDoneBegin((MultiPlayerGameMode) (Object) this, pos);
    }

    /** destroyBlock has several return sites; each reports vanilla's own result and DONE needs {@code true}. */
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;)Z", at = @At("RETURN"), require = 1)
    private void floydaddons$captureBreakDoneEnd(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        GameplayCapture.breakDoneEnd(Boolean.TRUE.equals(cir.getReturnValue()));
    }
}

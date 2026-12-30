package gg.floyd.mixin.mixins;

import gg.floyd.capture.GameplayCapture;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gameplay Capture observes position corrections and knockback after vanilla handles them. Packets are only read:
 * nothing is cancelled, altered, delayed or sent from here.
 */
@Mixin(ClientPacketListener.class)
public abstract class CapturePacketListenerMixin {
    @Inject(method = "handleMovePlayer(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V",
        at = @At("HEAD"), require = 1, allow = 1)
    private void floydaddons$captureTeleportBefore(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        GameplayCapture.teleportBefore();
    }

    @Inject(method = "handleMovePlayer(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V",
        at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureTeleportAfter(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        GameplayCapture.teleportAfter(packet);
    }

    @Inject(method = "handleSetEntityMotion(Lnet/minecraft/network/protocol/game/ClientboundSetEntityMotionPacket;)V",
        at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureMotion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        GameplayCapture.entityMotion(packet);
    }

    @Inject(method = "handleExplosion(Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;)V",
        at = @At("TAIL"), require = 1, allow = 1)
    private void floydaddons$captureExplosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        GameplayCapture.explosion(packet);
    }
}

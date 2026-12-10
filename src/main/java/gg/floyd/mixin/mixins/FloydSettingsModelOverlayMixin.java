package gg.floyd.mixin.mixins;

import gg.floyd.clickgui.FloydSettingsModelPreviews;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PolyCompose extracts the settings scene into the vanilla GUI; native previews must follow that pass. */
@Mixin(GameRenderer.class)
public abstract class FloydSettingsModelOverlayMixin {
    //? if >=26.2 {
    /*@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    *///?} else {
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V", shift = At.Shift.AFTER))
    //?}
    private void floydaddons$drawModelsAfterGui(CallbackInfo ci) {
        FloydSettingsModelPreviews.renderAfterCompose();
    }
}

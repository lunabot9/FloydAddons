package gg.floyd.mixin.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import gg.floyd.keybind.KeyRepeat;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Tells keybinds that act once per press whether a click is a held key's auto-repeat; vanilla still gets every click. */
@Mixin(KeyboardHandler.class)
public abstract class KeyRepeatMixin {
    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
    private void floydaddons$markRepeat(InputConstants.Key key, Operation<Void> click, @Local(argsOnly = true) int action) {
        KeyRepeat.during(action, () -> click.call(key));
    }
}

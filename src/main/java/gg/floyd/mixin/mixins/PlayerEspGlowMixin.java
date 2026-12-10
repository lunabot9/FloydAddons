package gg.floyd.mixin.mixins;

import gg.floyd.features.impl.render.FloydPlayerEsp;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Opt eligible players into vanilla's entity-model mask and outline post-process. */
@Mixin(Minecraft.class)
public class PlayerEspGlowMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void floydaddons$playerOutline(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (FloydPlayerEsp.shouldOutline(entity) || gg.floyd.features.impl.render.FloydMobEsp.shouldOutline(entity)) cir.setReturnValue(true);
    }
}

package gg.floyd.mixin.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.floyd.features.impl.render.FloydSkyBlockItemFallbacks;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Mixin shells use Java so Compose cannot add fields that Mixin rejects.
@Mixin(ItemModelResolver.class)
public abstract class SkyBlockItemModelMixin {
    @WrapOperation(method = "appendItemLayers", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
    private Object replaceSkyBlockItemModel(ItemStack stack, DataComponentType<?> componentType, Operation<Identifier> original) {
        var current = original.call(stack, componentType);
        return FloydSkyBlockItemFallbacks.INSTANCE.resolveModel(stack, current);
    }
}

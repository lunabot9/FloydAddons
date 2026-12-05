package gg.floyd.mixin.accessors;

//? if >=26.3 {
/*import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccessor {
    @Accessor("currentSwing") LivingEntity.SwingDescription floyd$getSwing();
    @Accessor("currentSwing") void floyd$setSwing(LivingEntity.SwingDescription value);
    @Accessor("ticks") int floyd$getTicks();
    @Accessor("ticks") void floyd$setTicks(int value);
    @Accessor("animation") float floyd$getAnimation();
    @Accessor("animation") void floyd$setAnimation(float value);
    @Accessor("oldAnimation") float floyd$getOldAnimation();
    @Accessor("oldAnimation") void floyd$setOldAnimation(float value);

}
*///?}

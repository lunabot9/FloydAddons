package gg.floyd.mixin.accessors;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only getters for Gameplay Capture's break progress; no setters are generated. */
@Mixin(MultiPlayerGameMode.class)
public interface CaptureGameModeAccessor {
    @Accessor("destroyProgress")
    float floydaddons$captureDestroyProgress();

    @Accessor("destroyBlockPos")
    BlockPos floydaddons$captureDestroyBlockPos();
}

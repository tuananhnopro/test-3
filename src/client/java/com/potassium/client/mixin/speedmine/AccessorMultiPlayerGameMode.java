package com.potassium.client.mixin.speedmine;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Truy cập độ trễ giữa 2 block và tiến độ phá block hiện tại cho Speed Mine. */
@Environment(EnvType.CLIENT)
@Mixin(MultiPlayerGameMode.class)
public interface AccessorMultiPlayerGameMode {
    @Accessor("destroyDelay")
    int potassium$getDestroyDelay();

    @Accessor("destroyDelay")
    void potassium$setDestroyDelay(int value);

    @Accessor("destroyProgress")
    float potassium$getDestroyProgress();

    @Accessor("destroyProgress")
    void potassium$setDestroyProgress(float value);
}

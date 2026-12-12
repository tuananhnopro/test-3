package com.potassium.client.mixin.trident;

import com.potassium.client.module.misc.TridentUtilModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.TridentItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;

@Environment(EnvType.CLIENT)
@Mixin(TridentItem.class)
public abstract class MixinTridentItem {
    // use(...) và releaseUsing(...) đều kiểm tra player.isInWaterOrRain() trước khi riptide.
    @Redirect(
            method = {"use", "releaseUsing"},
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;isInWaterOrRain()Z"),
            require = 0)
    private boolean potassium$allowOutOfWater(Player player) {
        return player.isInWaterOrRain() || TridentUtilModule.allowOutOfWater();
    }

    // releaseUsing(...) yêu cầu đã nạp tối thiểu 10 tick.
    @ModifyConstant(
            method = "releaseUsing",
            constant = @Constant(intValue = 10),
            require = 0)
    private int potassium$scaleMinCharge(int original) {
        return TridentUtilModule.minChargeTicks(original);
    }
}

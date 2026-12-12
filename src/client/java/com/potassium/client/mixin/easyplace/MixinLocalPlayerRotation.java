package com.potassium.client.mixin.easyplace;

import com.potassium.client.feature.combat.ServerRotation;
import com.potassium.client.feature.easyplace.placement.PlacementManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Xoay cam ngầm: trong tick của người chơi, hướng nhìn được đổi tạm sang hướng mục tiêu để gói tin
 * di chuyển gửi hướng đó lên server, rồi trả về hướng camera thật ngay sau khi gửi.
 */
@Environment(EnvType.CLIENT)
@Mixin(LocalPlayer.class)
public abstract class MixinLocalPlayerRotation {
    @Inject(method = "tick", at = @At("HEAD"))
    private void potassium$applyRotation(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (Minecraft.getInstance().player == self) {
            ServerRotation.applyForMovement(self);
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void potassium$finishRotation(CallbackInfo ci) {
        ServerRotation.finishTick((LocalPlayer) (Object) this);
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void potassium$swapOutRotation(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (Minecraft.getInstance().player == self) {
            ServerRotation.afterSend(self);
            // Chế độ Sync: chạy lệnh đặt đã hoãn ngay sau gói di chuyển của tick này.
            PlacementManager.afterMovementPacket();
        }
    }
}

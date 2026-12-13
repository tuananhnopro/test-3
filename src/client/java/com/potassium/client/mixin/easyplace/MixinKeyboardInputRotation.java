package com.potassium.client.mixin.easyplace;

import com.potassium.client.feature.combat.ServerRotation;
import com.potassium.client.feature.easyplace.placement.PlacementManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Khi hướng nhìn bị đổi ngầm, chỉnh phím di chuyển để bạn vẫn đi đúng hướng camera thật. */
@Environment(EnvType.CLIENT)
@Mixin(KeyboardInput.class)
public abstract class MixinKeyboardInputRotation {
    @Inject(method = "tick", at = @At("TAIL"))
    private void potassium$correctInput(CallbackInfo ci) {
        ClientInput input = (ClientInput) (Object) this;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.input == input) {
            Input keys = input.keyPresses;
            if (PlacementManager.freezeInput()) {
                // Đang ngắm/đặt: tắt phím di chuyển và nhảy (giữ nguyên ngồi/chạy do người chơi), tránh đặt khi đang di chuyển.
                input.keyPresses = new Input(false, false, false, false, false, keys.shift(), false);
                ((AccessorClientInput) input).potassium$setMoveVector(Vec2.ZERO);
                return;
            }

            Input corrected = ServerRotation.correctInput(keys);
            if (corrected != keys) {
                input.keyPresses = corrected;
                ((AccessorClientInput) input).potassium$setMoveVector(new Vec2(
                        potassium$impulse(corrected.left(), corrected.right()),
                        potassium$impulse(corrected.forward(), corrected.backward())).normalized());
            }
        }
    }

    private static float potassium$impulse(boolean positive, boolean negative) {
        return positive == negative ? 0.0F : (positive ? 1.0F : -1.0F);
    }
}

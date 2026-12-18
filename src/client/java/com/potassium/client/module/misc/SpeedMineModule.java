package com.potassium.client.module.misc;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.mixin.speedmine.AccessorMultiPlayerGameMode;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;

/**
 * Speed Mine: đào nhanh hơn.
 * - No delay: bỏ khoảng nghỉ ~5 tick giữa hai block liên tiếp khi giữ chuột trái.
 * - Boost: mỗi tick cộng thêm một ít tiến độ phá block.
 * Boost cao quá có thể bị server (anti-cheat) trả block về, nên tăng từ từ.
 */
public class SpeedMineModule extends Module {
    public final BoolSetting noDelay = add(new BoolSetting(
            "No delay", "Bỏ độ trễ giữa các block khi giữ chuột trái", true));
    public final NumberSetting boost = add(new NumberSetting(
            "Boost (%)", "Tiến độ cộng thêm mỗi tick (% của 1 block). 0 = tắt", 5, 0, 50, 1));

    public SpeedMineModule() {
        super("Speed Mine", "Đào block nhanh hơn", ModuleCategory.MISC);
    }

    @Override
    protected void onTick(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null || mc.player.isCreative()) return;

        AccessorMultiPlayerGameMode access = (AccessorMultiPlayerGameMode) mc.gameMode;

        if (noDelay.get() && access.potassium$getDestroyDelay() > 0) {
            access.potassium$setDestroyDelay(0);
        }

        if (boost.getInt() > 0 && mc.gameMode.isDestroying()) {
            float progress = access.potassium$getDestroyProgress() + boost.getInt() / 100f;
            access.potassium$setDestroyProgress(Math.min(progress, 0.99f)); // để game tự hoàn tất block
        }
    }
}

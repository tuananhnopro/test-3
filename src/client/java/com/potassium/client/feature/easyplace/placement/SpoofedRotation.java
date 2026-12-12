package com.potassium.client.feature.easyplace.placement;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.LocalPlayer;

/**
 * Góc nhìn "giả" gửi lên server qua chính gói di chuyển của game (LocalPlayer.sendPosition),
 * giống cách mod easyredstone làm: góc được đổi tạm ngay trước khi game gửi gói di chuyển của tick
 * rồi trả lại ngay sau đó. Nhờ vậy server nhận đúng 1 gói xoay theo đúng thứ tự thường lệ,
 * và game tự gửi lại góc thật ở tick kế tiếp (yRotLast đã khớp với server).
 * Việc đặt block được làm SAU khi gói này đã đi (cuối tick), nên server luôn đặt theo đúng góc.
 */
@Environment(EnvType.CLIENT)
public final class SpoofedRotation {
    private static boolean active;
    private static float yaw;
    private static float pitch;
    private static boolean applied;
    private static float realYaw;
    private static float realPitch;

    private SpoofedRotation() {
    }

    public static void set(float newYaw, float newPitch) {
        yaw = newYaw;
        pitch = newPitch;
        active = true;
    }

    public static void clear() {
        active = false;
    }

    public static boolean isActive() {
        return active;
    }

    /** Gọi ở đầu LocalPlayer.sendPosition. */
    public static void begin(LocalPlayer player) {
        if (!active || applied) {
            return;
        }

        realYaw = player.getYRot();
        realPitch = player.getXRot();
        player.setYRot(yaw);
        player.setXRot(pitch);
        applied = true;
    }

    /** Gọi ở cuối LocalPlayer.sendPosition. */
    public static void end(LocalPlayer player) {
        if (!applied) {
            return;
        }

        player.setYRot(realYaw);
        player.setXRot(realPitch);
        applied = false;
    }
}

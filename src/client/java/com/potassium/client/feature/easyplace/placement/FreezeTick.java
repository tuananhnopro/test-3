package com.potassium.client.feature.easyplace.placement;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.LocalPlayer;

/**
 * Freeze tick: tính năng chạy ngầm của Easy Place ở chế độ Sync (không có nút bật tắt).
 *
 * Gom các hành vi trước đây là nút riêng và đều mặc định bật:
 *  - Pipeline: lệnh đặt khối hiện tại bắn ở đầu gói di chuyển bằng góc server đang giữ, gói di chuyển cùng tick đã
 *    mang góc ngắm khối kế tiếp (tới 1 khối mỗi tick với khối thường; khối cần đảo facing vẫn 2 tick).
 *  - Freeze movement + place tick only: tắt phím di chuyển và nhảy đúng ở tick đặt (tick ngắm đi bình thường).
 *  - Only when still: chỉ bắn lệnh đặt khi nhân vật gần như đứng yên trong tick đặt.
 *  - Aim after place: khối xoay hướng đặt xong thì gửi thêm 1 gói quay đầu về điểm ngắm trong cùng tick,
 *    nên góc facing giả chỉ tồn tại giữa hai gói.
 */
@Environment(EnvType.CLIENT)
public final class FreezeTick {
    /** Ngưỡng "đứng yên" (block mỗi tick) ở tick đặt; nới hơn mức thường vì phím đã bị tắt ở tick này. */
    private static final double STILL_LIMIT = 0.13;

    private static boolean frozen;

    private FreezeTick() {
    }

    /** PlacementManager đặt mỗi tick: tick này có phải tick đang ngắm/đặt cần đóng băng phím không. */
    static void set(boolean value) {
        frozen = value;
    }

    /** Mixin bàn phím hỏi: có tắt phím di chuyển và nhảy ở tick này không. */
    public static boolean inputFrozen() {
        return frozen;
    }

    /** Tick này nhân vật gần như không di chuyển (ghost trong log tập trung ở các tick đang đi). */
    static boolean isStill(LocalPlayer player) {
        return player.distanceToSqr(player.xo, player.yo, player.zo) <= STILL_LIMIT * STILL_LIMIT;
    }
}

package com.potassium.client.feature.easyplace.placement;

import com.potassium.client.feature.combat.Rotation;
import com.potassium.client.feature.combat.ServerRotation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

/**
 * Cổng hướng nhìn cho mọi hành động đặt/click của Easy Place.
 *
 * Chế độ silent (mặc định): hướng nhìn được gửi bằng chính gói di chuyển bình thường của tick
 * (qua ServerRotation, giống CrystalMacro và Rotations của Meteor), và chỉ hành động khi server
 * đã biết hướng đó. Không gửi thêm gói di chuyển nào, nên không bị coi là gói thừa.
 *
 * Chế độ manual (cũ): tự gửi gói hướng giả ngay trước lệnh đặt rồi gửi gói trả hướng thật.
 */
public final class RotationGate {
    private static final float TOLERANCE = 1.0F;
    private static final float CAMERA_TOLERANCE = 0.5F;
    private static final float SMALL_YAW = 45.0F;
    private static final float SMALL_PITCH = 15.0F;
    private static RotationMode mode = RotationMode.CAMERA;

    private RotationGate() {
    }

    public static void setMode(RotationMode value) {
        mode = value == null ? RotationMode.CAMERA : value;
    }

    /** Có đang dùng đường xoay qua gói di chuyển bình thường không. */
    public static boolean useSilent(LocalPlayer player) {
        return (mode == RotationMode.SILENT || mode == RotationMode.SYNC) && ServerRotation.canRotate(player);
    }

    /** Chế độ Sync đang hoạt động: lệnh đặt được hoãn tới ngay sau gói di chuyển của tick. */
    public static boolean isSync(LocalPlayer player) {
        return mode == RotationMode.SYNC && ServerRotation.canRotate(player);
    }

    /**
     * Sync: đặt đúng góc này vào gói di chuyển của tick hiện tại (chính xác, không chia bước 25 độ, không làm tròn
     * theo chuột) - giống Rotations.rotate của Meteor. Lệnh đặt chạy ngay sau gói đó nên server luôn có đúng góc.
     */
    public static void snap(float yaw, float pitch) {
        SpoofedRotation.set(yaw, pitch);
    }

    public static void clearSnap() {
        SpoofedRotation.clear();
    }

    /** Gói di chuyển vừa gửi mang đúng góc này (sai số cực nhỏ). */
    public static boolean sentExactly(float yaw, float pitch) {
        Rotation sent = ServerRotation.sent();
        return sent != null
            && Math.abs(Mth.wrapDegrees(sent.yaw() - yaw)) <= 0.01F
            && Math.abs(sent.pitch() - pitch) <= 0.01F;
    }

    /** Yêu cầu hướng nhìn này cho gói di chuyển của tick hiện tại. */
    public static void request(float yaw, float pitch) {
        ServerRotation.request(new Rotation(yaw, pitch));
    }

    /** Như request nhưng quay ngoắt tới hướng đó ngay trong 1 tick (không chia bước 25 độ). */
    public static void requestFlick(float yaw, float pitch) {
        ServerRotation.request(new Rotation(yaw, pitch), -1.0F);
    }

    /** Server đã biết hướng nhìn này chưa (theo gói di chuyển cuối cùng đã gửi). */
    public static boolean sentMatches(float yaw, float pitch) {
        Rotation sent = ServerRotation.sent();
        return sent != null
            && Math.abs(Mth.wrapDegrees(sent.yaw() - yaw)) <= TOLERANCE
            && Math.abs(sent.pitch() - pitch) <= TOLERANCE;
    }

    /** Chế độ cũ: người gọi phải tự gửi gói hướng giả và gói trả hướng thật. */
    public static boolean manualActive(LocalPlayer player) {
        return mode == RotationMode.MANUAL || (mode == RotationMode.SILENT || mode == RotationMode.SYNC) && !ServerRotation.canRotate(player);
    }

    /**
     * Silent: yêu cầu hướng nhìn này và cho biết server đã biết nó chưa (chưa thì tick sau thử lại).
     * Manual: luôn sẵn sàng.
     */
    public static boolean ready(LocalPlayer player, float yaw, float pitch) {
        if (mode == RotationMode.CAMERA) {
            // Như Anubis gốc: xoay camera thật tới hướng cần. Xoay nhỏ thì đặt luôn, xoay lớn thì chờ 1 tick
            // để gói di chuyển mang hướng mới đi trước lệnh đặt.
            float deltaYaw = Mth.wrapDegrees(yaw - player.getYRot());
            float deltaPitch = pitch - player.getXRot();
            if (Math.abs(deltaYaw) <= CAMERA_TOLERANCE && Math.abs(deltaPitch) <= CAMERA_TOLERANCE) {
                return true;
            }

            player.setYRot(player.getYRot() + deltaYaw);
            player.setXRot(Mth.clamp(pitch, -90.0F, 90.0F));
            return Math.abs(deltaYaw) <= SMALL_YAW && Math.abs(deltaPitch) <= SMALL_PITCH;
        }

        if (!useSilent(player)) {
            return true;
        }

        request(yaw, pitch);
        return sentMatches(yaw, pitch);
    }

    /**
     * Gửi ngay một gói hướng nhìn (cùng vị trí hiện tại). Sync dùng nó sau lệnh đặt để đầu nhân vật quay về
     * điểm đang đặt trong cùng tick, server/người khác không thấy đầu kẹt ở hướng facing giả.
     */
    public static void sendNow(LocalPlayer player, float yaw, float pitch) {
        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }

    /** Manual: gửi gói hướng giả ngay. Silent: không gửi gì (hướng đã đi cùng gói di chuyển thường). */
    public static void sendManual(LocalPlayer player, float yaw, float pitch) {
        if (!manualActive(player)) {
            return;
        }

        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }
}

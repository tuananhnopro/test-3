package com.potassium.client.feature.easyplace.placement;

import com.potassium.client.feature.combat.Rotation;
import com.potassium.client.feature.combat.ServerRotation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

/**
 * Cổng hướng nhìn cho mọi hành động đặt/click của Easy Place. Có hai chế độ, cả hai đều để camera của bạn đứng yên
 * và đưa hướng nhìn lên server bằng chính gói di chuyển bình thường của tick (qua ServerRotation, giống
 * Rotations của Meteor):
 *  - Sync: tick 1 ngắm đúng điểm click, tick 2 đặt ngay sau gói di chuyển (kèm Freeze tick chạy ngầm).
 *  - Silent: yêu cầu hướng nhìn, tick sau khi server đã biết hướng đó mới đặt.
 * Không còn đường dự phòng gửi gói hướng giả: không xoay giả được (elytra, bơi...) thì tạm thời không đặt.
 */
public final class RotationGate {
    private static final float TOLERANCE = 1.0F;
    private static RotationMode mode = RotationMode.SYNC;

    private RotationGate() {
    }

    public static void setMode(RotationMode value) {
        mode = value == null ? RotationMode.SYNC : value;
    }

    /** Có xoay giả được ở thời điểm này không (không phải lúc bay elytra, bơi, cưỡi...). */
    public static boolean canRotate(LocalPlayer player) {
        return ServerRotation.canRotate(player);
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

    /**
     * Silent: yêu cầu hướng nhìn này và cho biết server đã biết nó chưa (chưa thì tick sau thử lại).
     * Cũng dùng cho nước/dung nham và chỉnh repeater/comparator. Không xoay giả được thì không làm gì.
     */
    public static boolean ready(LocalPlayer player, float yaw, float pitch) {
        if (!canRotate(player)) {
            return false;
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
}

package com.potassium.client.feature.combat;

import com.mojang.blaze3d.platform.InputConstants;
import com.potassium.client.mixin.easyplace.AccessorKeyMapping;
import com.potassium.client.mixin.easyplace.AccessorMinecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Các hàm phụ trợ về chuột/phím cho macro chiến đấu (tách từ MeleeAttacks của Anubis). */
public final class CombatInput {
    private static int actorId;
    private static int actionTick = -1;

    private CombatInput() {}

    /** Ghi nhận người chơi vừa thực hiện một hành động (click đặt/dùng) trong tick này. */
    public static void noteAction(Player player) {
        actorId = player.getId();
        actionTick = player.tickCount;
    }

    public static boolean actedThisTick(Player player) {
        return actionTick == player.tickCount && actorId == player.getId();
    }

    public static boolean handsFree(Minecraft mc, LocalPlayer player) {
        return !player.isUsingItem()
                && !player.isHandsBusy()
                && !mc.gameMode.isDestroying()
                && !clickPending(mc.options.keySwapOffhand)
                && !clickPending(mc.options.keyDrop);
    }

    /** Có click đang chờ xử lý (đã bấm nhưng game chưa tiêu thụ) hay không. */
    public static boolean clickPending(KeyMapping key) {
        return ((AccessorKeyMapping) key).potassium$clickCount() > 0;
    }

    public static boolean rightClickComing(Minecraft mc) {
        return mc.options.keyUse.isDown() || clickPending(mc.options.keyUse);
    }

    public static void takeAttackClicks(Minecraft mc) {
        KeyMapping attack = mc.options.keyAttack;
        while (attack.consumeClick()) {
            // nuốt hết click chuột trái đang chờ
        }
    }

    public static void suppressUse(Minecraft mc) {
        KeyMapping use = mc.options.keyUse;
        use.setDown(false);
        while (use.consumeClick()) {
            // nuốt hết click chuột phải đang chờ
        }
    }

    /** Chiếm tick hiện tại: game không tự đánh/dùng thêm và có độ trễ nhỏ trước click kế tiếp. */
    public static void claimTick(Minecraft mc, Player player) {
        noteAction(player);
        takeAttackClicks(mc);
        KeyMapping use = mc.options.keyUse;
        while (use.consumeClick()) {
            // nuốt click phải
        }
        mc.missTime = Math.max(mc.missTime, 1);
        AccessorMinecraft access = (AccessorMinecraft) mc;
        access.potassium$setRightClickDelay(Math.max(access.potassium$getRightClickDelay(), 2));
    }

    /** Phím vật lý đang giữ (không bị ảnh hưởng khi module tự setDown(false)). */
    public static boolean isPhysicallyDown(Minecraft mc, KeyMapping mapping) {
        InputConstants.Key key;
        try {
            key = InputConstants.getKey(mapping.saveString());
        } catch (IllegalArgumentException unknown) {
            return false;
        }

        int value = key.getValue();
        if (value < 0) return false;

        long handle = mc.getWindow().handle();
        return switch (key.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(handle, value) == GLFW.GLFW_PRESS;
            case KEYSYM -> GLFW.glfwGetKey(handle, value) == GLFW.GLFW_PRESS;
            default -> false;
        };
    }

    /** Không có block chắn giữa hai điểm. */
    public static boolean lineIsClear(LocalPlayer player, Vec3 from, Vec3 to) {
        BlockHitResult block = player.level().clip(
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return block.getType() == HitResult.Type.MISS
                || block.getLocation().distanceToSqr(from) >= from.distanceToSqr(to) - 0.001;
    }
}

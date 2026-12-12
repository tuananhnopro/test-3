package com.potassium.client.feature.combat;

import com.potassium.client.module.Module;

/**
 * Khoá dùng chung: tại một thời điểm chỉ một macro chiến đấu được điều khiển hotbar/chuột.
 * Module tự nhả khoá khi bị tắt.
 */
public final class CombatMacroLock {
    private static Object holder;

    private CombatMacroLock() {}

    public static boolean tryAcquire(Object owner) {
        dropIfDisabled();
        if (holder != null && holder != owner) return false;
        holder = owner;
        return true;
    }

    public static void release(Object owner) {
        if (holder == owner) holder = null;
    }

    public static boolean heldByOther(Object owner) {
        dropIfDisabled();
        return holder != null && holder != owner;
    }

    private static void dropIfDisabled() {
        if (holder instanceof Module module && !module.isEnabled()) holder = null;
    }
}

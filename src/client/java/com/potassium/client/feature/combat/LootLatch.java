package com.potassium.client.feature.combat;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Khi vừa hạ một người chơi gần đó lúc đang giữ chuột phải, "khoá" chuột phải cho tới khi
 * nhả/bấm lại, để không lỡ tay đặt/nổ anchor lên đống đồ vừa rơi.
 */
public final class LootLatch {
    private static final double RANGE_SQR = 100.0;
    private static final int GRACE_TICKS = 10;
    private static final Int2IntOpenHashMap DEAD = new Int2IntOpenHashMap();
    private static LocalPlayer self;
    private static int selfTick = -1;
    private static int clock;
    private static boolean latched;
    private static boolean killed;

    private LootLatch() {}

    public static void update(Minecraft mc, LocalPlayer player) {
        if (player == self && player.tickCount == selfTick) return;

        self = player;
        selfTick = player.tickCount;
        KeyMapping use = mc.options.keyUse;
        evaluate(mc.level, player, CombatInput.isPhysicallyDown(mc, use), CombatInput.clickPending(use));
    }

    public static boolean latched() { return latched; }

    public static boolean killedNow() { return killed; }

    private static void evaluate(ClientLevel level, LocalPlayer player, boolean down, boolean newPress) {
        int now = ++clock;
        DEAD.int2IntEntrySet().removeIf(entry -> now - entry.getIntValue() > GRACE_TICKS
                && !(level.getEntity(entry.getIntKey()) instanceof Player other && other.isDeadOrDying()));

        boolean fresh = false;
        for (Player other : level.players()) {
            if (other != player && other.isDeadOrDying() && !DEAD.containsKey(other.getId())) {
                DEAD.put(other.getId(), now);
                if (other.distanceToSqr(player) <= RANGE_SQR) fresh = true;
            }
        }

        killed = fresh;
        if (fresh && down) {
            latched = true;
        } else if (!down || latched && newPress) {
            latched = false;
        }
    }
}

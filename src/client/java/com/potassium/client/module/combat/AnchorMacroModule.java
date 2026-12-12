package com.potassium.client.module.combat;

import com.potassium.client.feature.combat.AnchorGuard;
import com.potassium.client.feature.combat.CombatInput;
import com.potassium.client.feature.combat.CombatMacroLock;
import com.potassium.client.feature.combat.CrystalDamage;
import com.potassium.client.feature.combat.LootGuard;
import com.potassium.client.feature.combat.LootLatch;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.EnumSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Anchor Macro (từ Anubis): giữ chuột phải với Respawn Anchor / Glowstone để tự động
 * đặt (hoặc dùng anchor có sẵn) -> chắn block bảo vệ -> nạp glowstone -> nổ bằng totem/vũ khí.
 *
 * Khác bản Anubis: không xoay camera "ngầm" phía server. Mọi click dùng hit result tính từ hình học
 * (điểm đang nhìn, hoặc tia từ mắt tới mặt anchor/mặt block), nên macro không đổi hướng nhìn của bạn.
 */
public class AnchorMacroModule extends Module {
    public enum Mode {
        SINGLE("Single"),
        DOUBLE("Double");

        private final String label;

        Mode(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    public enum Unguarded {
        DETONATE("Detonate"),
        CANCEL("Cancel");

        private final String label;

        Unguarded(String label) { this.label = label; }

        @Override public String toString() { return label; }
    }

    private enum Step { IDLE, GUARD, AWAIT_GUARD, CHARGE, DETONATE, REPLACE, SWITCH_BACK }

    private static final int MAX_STEPS_PER_TICK = 4;
    private static final int GUARD_TRIES = 2;
    private static final float BLAST_PROOF = 600.0F;

    public final EnumSetting<Mode> mode = add(new EnumSetting<>(
            "Mode", "Single: nạp 1 lần rồi nổ. Double: nổ xong đặt lại anchor và nạp thêm một lần", Mode.SINGLE));
    public final NumberSetting delay = add(new NumberSetting(
            "Delay", "Nghỉ giữa các bước (tick)", 0, 0, 5, 1));
    public final BoolSetting blastGuard = add(new BoolSetting(
            "Safe anchor", "Đặt block chắn giữa bạn và anchor trước khi nổ", true));
    public final EnumSetting<Unguarded> withoutGuard = add(new EnumSetting<>(
            "If unguarded", "Khi không chắn được: Detonate = vẫn nổ, Cancel = huỷ", Unguarded.DETONATE));
    public final BoolSetting switchBack = add(new BoolSetting(
            "Switch back", "Quay lại ô hotbar ban đầu khi xong", false));
    public final BoolSetting protectLoot = add(new BoolSetting(
            "Protect loot", "Không nổ anchor gần đống đồ người chơi vừa chết", true));

    private Step step = Step.IDLE;
    private int tick;
    private int readyAt;
    private int deadline;
    private int previousSlot = -1;
    private int ownSlot = -1;
    private boolean refilled;
    private BlockPos anchorPos;
    private Vec3 sightline;
    private BlockHitResult replaceHit;
    private ClientLevel activeLevel;
    private AnchorGuard.Spot guard;
    private Block guardBlock;
    private int guardTries;
    private int guardCheckAt;

    public AnchorMacroModule() {
        super("Anchor Macro", "Giữ chuột phải: tự đặt, nạp và nổ Respawn Anchor", ModuleCategory.COMBAT);
        withoutGuard.showIf(() -> blastGuard.get());
    }

    @Override
    protected void onEnable() {
        stop();
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (step != Step.IDLE && mc.player != null && !(mc.screen instanceof AbstractContainerScreen)) {
            Inventory inventory = mc.player.getInventory();
            if (switchBackDue(inventory)) {
                inventory.setSelectedSlot(previousSlot);
            }
        }
        stop();
    }

    /** Chạy ở ĐẦU tick để chặn click chuột phải trước khi game tự đặt/dùng item. */
    @Override
    protected void onPreTick(Minecraft mc) {
        tick++;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || player.isDeadOrDying()) {
            stop();
            return;
        }

        LootLatch.update(mc, player);
        LootGuard.update(mc.level, player);
        Inventory inventory = player.getInventory();

        if (mc.screen != null) {
            if (step != Step.IDLE && step != Step.SWITCH_BACK) wrapUp(inventory);
            return;
        }

        if (step != Step.IDLE && (hotbarMovedByPlayer(inventory) || mc.level != activeLevel)) {
            stop();
        }

        if ((LootLatch.latched() || LootLatch.killedNow()) && step != Step.IDLE && step != Step.SWITCH_BACK) {
            wrapUp(inventory);
        }

        if (LootLatch.latched() && step == Step.IDLE) {
            if (!player.isUsingItem() && anchorInPlay(mc, player)) {
                CombatInput.suppressUse(mc);
            }
            return;
        }

        if (step == Step.IDLE && !tryStart(mc, player)) return;

        swallowClicks(mc);

        if (step == Step.SWITCH_BACK) {
            if (!CombatInput.actedThisTick(player)) {
                if (switchBackDue(inventory)) inventory.setSelectedSlot(previousSlot);
                stop();
            }
            return;
        }

        for (int i = 0; i < MAX_STEPS_PER_TICK
                && tick >= readyAt
                && step != Step.IDLE
                && step != Step.SWITCH_BACK; i++) {
            if (tick >= deadline) {
                expire(inventory);
            } else {
                if (CombatInput.actedThisTick(player) || !CombatInput.handsFree(mc, player)) break;
                runStep(mc, player);
            }
        }
    }

    // ------------------------------------------------------------------ khởi động

    private boolean tryStart(Minecraft mc, LocalPlayer player) {
        if (!CombatInput.rightClickComing(mc) || CombatMacroLock.heldByOther(this)) return false;
        if (player.isSpectator() || !canClick(player) || CombatInput.actedThisTick(player)
                || !CombatInput.handsFree(mc, player) || player.getOffhandItem().is(Items.GLOWSTONE)) {
            return false;
        }

        if (!(player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        ClientLevel level = mc.level;
        BlockState clicked = level.getBlockState(hit.getBlockPos());
        boolean onAnchor = clicked.is(Blocks.RESPAWN_ANCHOR);
        BlockPos target;
        if (onAnchor) {
            target = hit.getBlockPos().immutable();
        } else {
            if (!player.getMainHandItem().is(Items.RESPAWN_ANCHOR)) return false;
            target = AnchorGuard.placedObsidian(level, player, hit, clicked);
        }

        // Anchor chỉ nổ ngoài Nether.
        if (target == null || level.dimension() == Level.NETHER) return false;
        if (protectLoot.get() && LootGuard.near(Vec3.atCenterOf(target))) return false;

        Inventory inventory = player.getInventory();
        boolean charged = chargeOf(clicked) > 0;
        if (!charged && findHotbar(inventory, Items.GLOWSTONE) == -1) return false;
        if (AnchorGuard.detonatorSlot(inventory) == -1) return false;
        if (blastGuard.get() && withoutGuard.get() == Unguarded.CANCEL
                && guardSlot(inventory, glowstoneNeeded(charged)) == -1) {
            return false;
        }
        if (!CombatMacroLock.tryAcquire(this)) return false;

        previousSlot = inventory.getSelectedSlot();
        activeLevel = level;
        anchorPos = target;
        sightline = hit.getLocation();
        Step first = blastGuard.get() ? Step.GUARD : Step.CHARGE;
        if (onAnchor) {
            scheduleNow(first);
        } else {
            AnchorGuard.click(mc, player, hit); // đặt anchor
            schedule(first);
        }
        return true;
    }

    private static void swallowClicks(Minecraft mc) {
        CombatInput.takeAttackClicks(mc);
        CombatInput.suppressUse(mc);
    }

    private static boolean anchorInPlay(Minecraft mc, LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.is(Items.RESPAWN_ANCHOR) || main.is(Items.GLOWSTONE)) return true;
        return mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR);
    }

    // ------------------------------------------------------------------ các bước

    private void runStep(Minecraft mc, LocalPlayer player) {
        switch (step) {
            case GUARD -> placeGuard(mc, player);
            case AWAIT_GUARD -> awaitGuard(mc, player);
            case CHARGE -> charge(mc, player);
            case DETONATE -> detonate(mc, player);
            case REPLACE -> replace(mc, player);
            default -> { }
        }
    }

    private void expire(Inventory inventory) {
        if (step == Step.GUARD || step == Step.AWAIT_GUARD) {
            skipGuard(inventory);
        } else {
            wrapUp(inventory);
        }
    }

    private void placeGuard(Minecraft mc, LocalPlayer player) {
        Inventory inventory = player.getInventory();
        BlockState anchor = mc.level.getBlockState(anchorPos);
        if (!anchor.is(Blocks.RESPAWN_ANCHOR)) {
            wrapUp(inventory);
            return;
        }

        AnchorGuard.Spot spot = AnchorGuard.find(mc.level, player, anchorPos, sightline);
        if (spot != null && spot.standing()) { // đã có vật che sẵn
            guarded();
            return;
        }

        int slot = guardSlot(inventory, glowstoneNeeded(chargeOf(anchor) > 0));
        BlockHitResult hit = spot == null ? null
                : AnchorGuard.hitAlong(mc.level, player, AnchorGuard.fromTo(player.getEyePosition(), spot.aim()), spot);
        if (spot == null || slot == -1 || hit == null) {
            skipGuard(inventory);
            return;
        }

        guard = spot;
        guardBlock = Block.byItem(inventory.getItem(slot).getItem());
        select(inventory, slot);
        AnchorGuard.click(mc, player, hit);
        guardTries++;
        if (withoutGuard.get() == Unguarded.CANCEL) {
            schedule(Step.AWAIT_GUARD);
            int window = AnchorGuard.confirmWindow(mc, player);
            guardCheckAt = readyAt + window;
            deadline = guardCheckAt + 3;
        } else {
            schedule(Step.CHARGE);
        }
    }

    /**
     * Chờ tới khi server kịp phản hồi rồi kiểm tra block chắn còn đó không
     * (nếu server từ chối, client sẽ bị trả về trạng thái cũ).
     */
    private void awaitGuard(Minecraft mc, LocalPlayer player) {
        if (tick < guardCheckAt) {
            readyAt = tick + 1;
            return;
        }

        boolean shown = guard != null && mc.level.getBlockState(guard.pos()).is(guardBlock);
        if (shown) {
            guarded();
        } else if (guardTries < GUARD_TRIES) {
            scheduleNow(Step.GUARD);
        } else {
            skipGuard(player.getInventory());
        }
    }

    private void guarded() {
        guard = null;
        scheduleNow(Step.CHARGE);
    }

    private void skipGuard(Inventory inventory) {
        guard = null;
        if (withoutGuard.get() == Unguarded.CANCEL) {
            wrapUp(inventory);
        } else {
            scheduleNow(Step.CHARGE);
        }
    }

    private void charge(Minecraft mc, LocalPlayer player) {
        Inventory inventory = player.getInventory();
        BlockState state = mc.level.getBlockState(anchorPos);
        if (!state.is(Blocks.RESPAWN_ANCHOR)) {
            wrapUp(inventory);
        } else if (chargeOf(state) > 0 && !refilled) {
            scheduleNow(Step.DETONATE);
        } else {
            int glowstone = findHotbar(inventory, Items.GLOWSTONE);
            if (glowstone != -1 && canClick(player)) {
                BlockHitResult hit = AnchorGuard.anchorHit(mc.level, player, anchorPos);
                if (hit == null) {
                    readyAt = tick + 1;
                } else {
                    select(inventory, glowstone);
                    AnchorGuard.click(mc, player, hit);
                    schedule(Step.DETONATE);
                }
            } else {
                wrapUp(inventory);
            }
        }
    }

    private void detonate(Minecraft mc, LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (chargeOf(mc.level.getBlockState(anchorPos)) == 0 || !canClick(player)
                || player.getOffhandItem().is(Items.GLOWSTONE)) {
            wrapUp(inventory);
            return;
        }

        BlockHitResult hit = AnchorGuard.anchorHit(mc.level, player, anchorPos);
        if (hit == null) {
            readyAt = tick + 1;
            return;
        }

        int refillSlot = mode.get() == Mode.DOUBLE
                && !refilled
                && hit.getDirection() == Direction.UP
                && anchorPos.getY() >= player.getBlockY()
                && findHotbar(inventory, Items.GLOWSTONE) != -1
                ? findHotbar(inventory, Items.RESPAWN_ANCHOR)
                : -1;
        int slot = refillSlot != -1 ? refillSlot : AnchorGuard.detonatorSlot(inventory);
        if (slot == -1 || lethal(player, inventory.getItem(slot))) {
            wrapUp(inventory);
            return;
        }

        select(inventory, slot);
        AnchorGuard.click(mc, player, hit);
        if (slot == refillSlot) {
            // Double: click bằng anchor lên mặt trên để thay thế ngay khi nổ.
            refilled = true;
            replaceHit = hit;
            schedule(Step.REPLACE);
        } else {
            wrapUp(inventory);
        }
    }

    private void replace(Minecraft mc, LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (replaceHit != null && player.getMainHandItem().is(Items.RESPAWN_ANCHOR) && canClick(player)) {
            AnchorGuard.click(mc, player, replaceHit);
            replaceHit = null;
            schedule(Step.CHARGE);
        } else {
            wrapUp(inventory);
        }
    }

    /** Không nổ nếu vụ nổ đủ giết bạn (trừ khi đang cầm / giữ totem). */
    private boolean lethal(LocalPlayer player, ItemStack held) {
        if (held.is(Items.TOTEM_OF_UNDYING) || player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            return false;
        }
        float damage = CrystalDamage.estimate(Vec3.atCenterOf(anchorPos), player, AnchorGuard.BLAST_POWER, anchorPos);
        return CrystalDamage.endangers(player, damage);
    }

    // ------------------------------------------------------------------ kết thúc / tiện ích

    private void wrapUp(Inventory inventory) {
        if (switchBackDue(inventory)) {
            step = Step.SWITCH_BACK;
        } else {
            stop();
        }
    }

    private boolean switchBackDue(Inventory inventory) {
        return switchBack.get()
                && Inventory.isHotbarSlot(previousSlot)
                && ownSlot != -1
                && ownSlot != previousSlot
                && inventory.getSelectedSlot() == ownSlot;
    }

    private boolean hotbarMovedByPlayer(Inventory inventory) {
        return inventory.getSelectedSlot() != (ownSlot != -1 ? ownSlot : previousSlot);
    }

    private void stop() {
        step = Step.IDLE;
        anchorPos = null;
        sightline = null;
        replaceHit = null;
        activeLevel = null;
        previousSlot = -1;
        ownSlot = -1;
        refilled = false;
        guard = null;
        guardBlock = null;
        guardTries = 0;
        guardCheckAt = 0;
        CombatMacroLock.release(this);
    }

    private void schedule(Step next) {
        step = next;
        readyAt = tick + 1 + delay.getInt();
        deadline = readyAt + 5;
    }

    private void scheduleNow(Step next) {
        step = next;
        readyAt = tick;
        deadline = tick + 5;
    }

    private void select(Inventory inventory, int slot) {
        if (inventory.getSelectedSlot() != slot) {
            inventory.setSelectedSlot(slot);
            ownSlot = slot;
        }
    }

    private static boolean canClick(LocalPlayer player) {
        return !player.isSecondaryUseActive();
    }

    private static int chargeOf(BlockState state) {
        return state.is(Blocks.RESPAWN_ANCHOR) ? state.getValue(RespawnAnchorBlock.CHARGE) : 0;
    }

    private int glowstoneNeeded(boolean charged) {
        int needed = charged ? 0 : 1;
        return mode.get() == Mode.DOUBLE ? needed + 1 : needed;
    }

    /** Ô hotbar chứa block dùng để chắn (ưu tiên block chịu nổ tốt); glowstone chỉ dùng nếu còn dư. */
    private static int guardSlot(Inventory inventory, int glowstoneNeeded) {
        int weaker = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(Items.GLOWSTONE) && AnchorGuard.isGuardBlock(stack)) {
                if (Block.byItem(stack.getItem()).getExplosionResistance() >= BLAST_PROOF) return i;
                if (weaker == -1) weaker = i;
            }
        }
        if (weaker != -1) return weaker;

        int glowstone = findHotbar(inventory, Items.GLOWSTONE);
        return glowstone != -1 && countHotbar(inventory, Items.GLOWSTONE) > glowstoneNeeded ? glowstone : -1;
    }

    private static int findHotbar(Inventory inventory, Item item) {
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(item)) return i;
        }
        return -1;
    }

    private static int countHotbar(Inventory inventory, Item item) {
        int count = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }
}

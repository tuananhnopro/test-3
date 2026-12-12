package com.potassium.client.feature.easyplace.placement;

import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.HashMap;
import java.util.Map;
import com.potassium.client.feature.easyplace.inventory.InventoryManager;
import com.potassium.client.feature.easyplace.inventory.InventoryPickResult;
import com.potassium.client.feature.easyplace.schematic.SchematicManager;
import com.potassium.client.feature.easyplace.util.BlockStateUtil;
import com.potassium.client.feature.easyplace.util.PlacementUtil;
import com.potassium.client.feature.easyplace.util.StateRules;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Logic tìm mục tiêu / chọn item / tính góc lấy từ PlacementManager của Anubis.
 * Khác bản gốc: không Baritone, không chờ server ACK, không thông báo,
 * xoay bằng packet (camera của bạn đứng yên) và đặt nhiều block mỗi tick.
 */
@Environment(EnvType.CLIENT)
public final class PlacementManager {
    private static final double MAX_YAW_CHANGE = 180.0;

    private enum Step { NONE, SKIPPED, PLACED }

    private final Minecraft mc;
    private final SchematicManager schematicManager;
    private final InventoryManager inventoryManager;
    private final DependencyManager dependencyManager;
    private final WaterPlacer waterPlacer;
    private final RedstoneTuner redstoneTuner;
    private final PlacementAudit audit;
    private static PlacementManager active;
    private Pending pending;
    private double maxReach = 4.5;
    private boolean aimAfterPlace = true;

    /** Lệnh đặt hoãn tới ngay sau gói di chuyển của tick (chế độ Sync). */
    private record Pending(
        PlacementTarget found, BlockPos targetPos, BlockState expected, BlockHitResult hit, float yaw, float pitch, boolean tempSneak, long tick) {
    }
    private final Map<Long, Long> blockedUntil = new HashMap<>();
    private final Map<Long, Long> lastPlaced = new HashMap<>();
    private final Map<Long, Integer> repeats = new HashMap<>();
    private long tick;
    private long lastPlacementTick = -1000L;
    private long placedCount;
    private boolean spoofSent;

    public PlacementManager(Minecraft mc) {
        this.mc = mc;
        this.schematicManager = new SchematicManager(mc);
        this.inventoryManager = new InventoryManager(mc);
        this.dependencyManager = new DependencyManager(mc);
        this.waterPlacer = new WaterPlacer(mc);
        this.redstoneTuner = new RedstoneTuner(mc);
        this.audit = new PlacementAudit(mc);
        active = this;
    }

    public long placedCount() {
        return this.placedCount;
    }

    public void reset() {
        this.blockedUntil.clear();
        this.lastPlaced.clear();
        this.repeats.clear();
        this.inventoryManager.reset();
        this.waterPlacer.reset();
        this.redstoneTuner.reset();
        this.audit.clear();
        this.pending = null;
        RotationGate.clearSnap();
        this.schematicManager.clear();
        this.lastPlacementTick = -1000L;
    }

    /** Gọi 1 lần mỗi client tick (đầu tick). */
    public void tick(PlacementConfig config) {
        this.tick++;
        this.pending = null;
        RotationGate.clearSnap();
        this.maxReach = config.maxReach();
        this.aimAfterPlace = config.aimAfterPlace();
        RotationGate.setMode(config.rotationMode());
        this.audit.setLogging(config.debugPlacement());
        this.audit.tick(this.tick);
        // Ô bị server từ chối (ghost): nghỉ lâu hơn để không dội lệnh đặt liên tục lên server.
        for (BlockPos failed : this.audit.drainFailures()) {
            this.block(failed, 40L);
        }
        LocalPlayer player = this.mc.player;
        if (player == null || this.mc.level == null || this.mc.gameMode == null) {
            this.schematicManager.clear();
            return;
        }

        this.blockedUntil.entrySet().removeIf(entry -> entry.getValue() <= this.tick);
        if (this.tick % 100L == 0L) {
            this.lastPlaced.values().removeIf(t -> this.tick - t > 100L);
            this.repeats.keySet().retainAll(this.lastPlaced.keySet());
        }

        if (this.tick - this.lastPlacementTick <= config.tickDelay() + Math.min(20, this.audit.streak() * 2)) {
            return;
        }

        if (!this.schematicManager.hasActiveSchematic()) {
            return;
        }

        WorldSchematic world = this.schematicManager.getSchematicWorld();
        if (world == null) {
            return;
        }

        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        this.spoofSent = false;
        // Chỉ đặt tiếp khi các lệnh trước đã được server trả lời (mặc định lần lượt từng lệnh, như Anubis gốc).
        int budget = Math.min(Math.max(1, config.placesPerTick()), Math.max(0, config.maxInFlight() - this.audit.inFlight()));
        for (int i = 0; i < budget; i++) {
            Step step = this.placeOne(config, world, player);
            if (step == Step.NONE) {
                break;
            }

            if (step == Step.PLACED) {
                this.lastPlacementTick = this.tick;
            }
        }

        // Nước/dung nham theo schematic (xô): đặt nguồn và làm ngập lá/rễ cây, tối đa 1 lần mỗi tick.
        if ((config.placeWater() || config.placeLava() || config.waterlogBlocks())
            && this.waterPlacer.tryPlace(
                world, player, this.inventoryManager, config.inventoryPickSource(), this.tick,
                config.placeWater(), config.placeLava(), config.waterlogBlocks())) {
            this.spoofSent = true;
            this.lastPlacementTick = this.tick;
        }

        // Chỉnh tick repeater / chế độ comparator theo schematic (click chuột phải), tối đa 1 lần mỗi tick.
        if ((config.tuneRepeaters() || config.tuneComparators())
            && this.redstoneTuner.tryTune(world, player, this.tick, config.tuneRepeaters(), config.tuneComparators())) {
            this.spoofSent = true;
            this.lastPlacementTick = this.tick;
        }

        if (this.spoofSent && RotationGate.manualActive(player)) {
            // trả góc nhìn thật lên server để server không bị "kẹt" ở góc giả
            this.sendRotation(player, ownYaw, ownPitch);
        }
    }

    private Step placeOne(PlacementConfig config, WorldSchematic world, LocalPlayer player) {
        this.dependencyManager.setSmartFacing(config.smartFacing());
        this.dependencyManager.setMaxReach(config.maxReach());
        PlacementTarget found = this.dependencyManager
            .searchForPlaceables(
                world,
                config.hopperForceFacing(),
                config.fovFilter(),
                (float)config.fovDegrees(),
                MAX_YAW_CHANGE,
                0.0F,
                null,
                this.blockedUntil::containsKey
            );
        if (found == null) {
            return Step.NONE;
        }

        BlockPos targetPos = found.targetPos();
        BlockState expected = world.getBlockState(targetPos);
        Item required = BlockStateUtil.requiredItem(expected);
        if (required == null) {
            this.block(targetPos, 40L);
            return Step.SKIPPED;
        }

        InventoryPickResult pick = this.inventoryManager.prepare(config.inventoryPickSource(), required, this.tick, false);
        if (pick.status() == InventoryPickResult.Status.WAITING) {
            return Step.NONE;
        }

        if (pick.status() == InventoryPickResult.Status.MISSING) {
            this.block(targetPos, 20L);
            return Step.SKIPPED;
        }

        boolean needsSneak = Clicks.usesClick(this.mc.level, found.neighborPos(), false) || found.sneak();
        // Không bắt người chơi giữ Shift: tự ngồi đúng 1 nhịp quanh lệnh đặt rồi đứng lại.
        boolean tempSneak = needsSneak && !player.isShiftKeyDown();

        if (player.getBoundingBox().intersects(new AABB(targetPos))) {
            this.block(targetPos, 2L);
            return Step.SKIPPED;
        }

        if (player.getInventory().getSelectedSlot() != found.hotbarSlot()) {
            player.getInventory().setSelectedSlot(found.hotbarSlot());
        }

        float yaw = found.yaw();
        float pitch = found.pitch();
        double reach = Math.min(player.blockInteractionRange(), config.maxReach());
        BlockHitResult hit;
        if (found.lookOverride() && found.hitCursor() != null) {
            // Xoay giả để block ra đúng hướng; tia nhìn thật vẫn phải nhắm trúng điểm đặt.
            Vec3 eyeNow = PlacementUtil.getEyePos(player);
            float[] aimRot = PlacementUtil.calcRotation(eyeNow, found.hitCursor());
            hit = PlacementUtil.rayTraceTowards(player, aimRot[0], aimRot[1], reach);
            if (!this.hitsTarget(hit, found)) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }
        } else {
            hit = PlacementUtil.rayTraceTowards(player, yaw, pitch, reach);
        }

        if (!found.lookOverride() && !this.hitsTarget(hit, found)) {
            Vec3 eye = PlacementUtil.getEyePos(player);
            if (!PlacementUtil.isFaceVisibleToEye(found.neighborPos(), found.clickedFace(), eye)) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }

            Vec3 cursor = found.hitCursor() != null
                ? found.hitCursor()
                : PlacementUtil.faceCenterCursor(found.neighborPos(), found.clickedFace());
            float[] rot = PlacementUtil.calcRotation(eye, cursor);
            yaw = rot[0];
            pitch = rot[1];
            hit = PlacementUtil.rayTraceTowards(player, yaw, pitch, reach);
            if (!this.hitsTarget(hit, found)) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }
        }

        if (RotationGate.isSync(player)) {
            // Sync: yêu cầu hướng nhìn cho gói di chuyển của tick này, rồi đặt ngay sau gói đó (cùng tick).
            RotationGate.snap(yaw, pitch);
            this.pending = new Pending(found, targetPos, expected, hit, yaw, pitch, tempSneak, this.tick);
            return Step.NONE;
        }

        // Silent: hướng nhìn đi cùng gói di chuyển thường; chưa tới lượt thì đợi tick sau rồi đặt.
        if (!RotationGate.ready(player, yaw, pitch)) {
            return Step.NONE;
        }

        return this.execute(player, found, targetPos, expected, hit, yaw, pitch, tempSneak);
    }

    /** Gọi từ mixin ngay sau khi LocalPlayer gửi gói di chuyển của tick (chế độ Sync). */
    public static void afterMovementPacket() {
        PlacementManager manager = active;
        if (manager != null) {
            manager.runPending();
        }
    }

    private void runPending() {
        Pending pending = this.pending;
        this.pending = null;
        LocalPlayer player = this.mc.player;
        if (pending == null || player == null || this.mc.level == null || this.mc.gameMode == null || pending.tick() != this.tick) {
            return;
        }

        RotationGate.clearSnap();
        // Gói di chuyển của tick phải mang đúng góc đã chọn (nếu game không gửi gói thì bỏ lượt, tick sau thử lại).
        if (!RotationGate.sentExactly(pending.yaw(), pending.pitch())) {
            return;
        }

        // Từ lúc chọn mục tiêu (đầu tick) tới giờ người chơi đã di chuyển 1 lần: kiểm tra lại với vị trí server vừa nhận.
        double reach = Math.min(player.blockInteractionRange(), this.maxReach);
        if (PlacementUtil.getEyePos(player).distanceTo(pending.hit().getLocation()) > reach + 0.25) {
            this.block(pending.targetPos(), 3L);
            return;
        }

        BlockState current = this.mc.level.getBlockState(pending.targetPos());
        if (!current.isAir() && !current.canBeReplaced() && !StateRules.slabHalf(current, pending.expected())) {
            return;
        }

        // Đối chiếu lần cuối bằng đúng góc server đang có: sai hướng thì không đặt (tốt hơn đặt sai rồi phải phá).
        if (!this.dependencyManager.verify(
                pending.expected(), pending.targetPos(), pending.hit(), pending.yaw(), pending.pitch(),
                pending.found().hotbarSlot(), pending.tempSneak() || player.isShiftKeyDown())) {
            this.block(pending.targetPos(), 3L);
            return;
        }

        Step step = this.execute(
            player, pending.found(), pending.targetPos(), pending.expected(), pending.hit(), pending.yaw(), pending.pitch(), pending.tempSneak());
        if (step == Step.PLACED) {
            this.lastPlacementTick = this.tick;
        }

        // Đặt xong (cùng tick): quay đầu về đúng điểm đang đặt. Góc facing giả chỉ tồn tại giữa 2 gói, nên server và
        // người chơi khác chỉ thấy đầu nhìn vào chỗ đặt, không bị kẹt ở hướng của khối.
        if (!this.aimAfterPlace) {
            return;
        }

        float[] aim = PlacementUtil.calcRotation(PlacementUtil.getEyePos(player), pending.hit().getLocation());
        if (Math.abs(Mth.wrapDegrees(aim[0] - pending.yaw())) > 0.01F || Math.abs(aim[1] - pending.pitch()) > 0.01F) {
            RotationGate.sendNow(player, aim[0], aim[1]);
        }
    }

    private Step execute(
        LocalPlayer player, PlacementTarget found, BlockPos targetPos, BlockState expected, BlockHitResult hit, float yaw, float pitch, boolean tempSneak) {
        // Xoay âm thầm: đổi góc tạm thời, gửi packet góc cho server, đặt block, rồi trả lại góc cũ.
        // Camera của bạn không bao giờ bị kéo vì mọi thứ xảy ra trong cùng một tick, trước khi vẽ khung hình.
        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        InteractionResult result;
        Input realKeys = player.input.keyPresses;
        boolean wasShift = player.isShiftKeyDown();
        try {
            if (tempSneak) {
                Input sneakKeys = new Input(realKeys.forward(), realKeys.backward(), realKeys.left(),
                    realKeys.right(), realKeys.jump(), true, realKeys.sprint());
                player.input.keyPresses = sneakKeys;
                player.setShiftKeyDown(true);
                player.connection.send(new ServerboundPlayerInputPacket(sneakKeys));
            }

            player.setYRot(yaw);
            player.setXRot(pitch);
            RotationGate.sendManual(player, yaw, pitch);
            this.spoofSent = true;
            result = this.mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
            if (tempSneak) {
                player.input.keyPresses = realKeys;
                player.setShiftKeyDown(wasShift);
                player.connection.send(new ServerboundPlayerInputPacket(realKeys));
            }
        }

        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
            this.placedCount++;
            this.markPlaced(targetPos);
            this.audit.record(expected, found, tempSneak, this.tick);
            this.schematicManager.invalidate();
            this.inventoryManager.reset();
        } else {
            this.block(targetPos, 5L);
        }

        return Step.PLACED;
    }

    private boolean hitsTarget(BlockHitResult hit, PlacementTarget found) {
        return hit != null
            && hit.getType() == HitResult.Type.BLOCK
            && hit.getBlockPos().equals(found.neighborPos())
            && hit.getDirection() == found.clickedFace();
    }

    /** Nếu cùng 1 ô bị đặt lại liên tục (server từ chối), tăng dần thời gian nghỉ. */
    private void markPlaced(BlockPos pos) {
        long key = pos.asLong();
        Long previous = this.lastPlaced.put(key, this.tick);
        if (previous != null && this.tick - previous <= 40L) {
            int n = this.repeats.merge(key, 1, Integer::sum);
            this.block(pos, Math.min(200L, 4L << Math.min(5, n)));
        } else {
            this.repeats.remove(key);
            this.block(pos, 2L);
        }
    }

    private void block(BlockPos pos, long ticks) {
        this.blockedUntil.put(pos.asLong(), this.tick + ticks);
    }

    private void sendRotation(LocalPlayer player, float yaw, float pitch) {
        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }
}
